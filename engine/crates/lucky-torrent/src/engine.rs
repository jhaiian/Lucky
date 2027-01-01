use std::collections::HashSet;
use std::io;
use std::path::Path;
use std::str::FromStr;
use std::sync::atomic::{AtomicU64, Ordering};
use std::sync::{Arc, Mutex, MutexGuard, OnceLock, Weak};
use std::thread;
use std::time::{Duration, Instant};

use librqbit_core::Id20;
use serde::Serialize;
use tokio::runtime::{Builder, Runtime};

use crate::Failure;
use crate::details::{Details, Magnet};
use crate::library::{Library, Saved};
use crate::reader::TorrentReader;
use crate::session;
use crate::torrent::{Choice, Connection, Status, Torrent};

const WORKERS: usize = 3;
const RELEASE_TIMEOUT: Duration = Duration::from_secs(5);
const RELEASE_POLL: Duration = Duration::from_millis(50);

static TORRENTS: OnceLock<Torrents> = OnceLock::new();
static PREPARING: Mutex<()> = Mutex::new(());

pub struct Torrents {
    runtime: Runtime,
    library: Arc<Library>,
    current: Mutex<Option<Arc<Torrent>>>,
    opened: Mutex<Vec<Weak<Torrent>>>,
    busy: Arc<Mutex<HashSet<String>>>,
    turn: Arc<tokio::sync::Mutex<()>>,
    links: AtomicU64,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Entry {
    pub index: usize,
    pub path: String,
    pub length: u64,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Listing {
    pub hash: String,
    pub name: String,
    pub private: bool,
    pub trackers: Vec<String>,
    pub files: Vec<Entry>,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Opened {
    pub hash: String,
    pub name: Option<String>,
    pub trackers: Vec<String>,
}

fn lock<T>(mutex: &Mutex<T>) -> MutexGuard<'_, T> {
    mutex.lock().unwrap_or_else(|e| e.into_inner())
}

pub fn prepare(root: &Path) -> io::Result<()> {
    let _preparing = lock(&PREPARING);
    if TORRENTS.get().is_none() {
        let _ = TORRENTS.set(Torrents::new(root)?);
    }
    Ok(())
}

pub fn get() -> Option<&'static Torrents> {
    TORRENTS.get()
}

impl Torrents {
    fn new(root: &Path) -> io::Result<Self> {
        Ok(Self {
            runtime: Builder::new_multi_thread().worker_threads(WORKERS).thread_name("lucky-torrent").enable_all().build()?,
            library: Arc::new(Library::new(root)?),
            current: Mutex::new(None),
            opened: Mutex::new(Vec::new()),
            busy: Arc::new(Mutex::new(HashSet::new())),
            turn: Arc::new(tokio::sync::Mutex::new(())),
            links: AtomicU64::new(1),
        })
    }

    fn current(&self) -> Option<Arc<Torrent>> {
        lock(&self.current).clone()
    }

    fn reuse_or_create(&self, id: Id20, trackers: Vec<String>) -> Arc<Torrent> {
        let mut opened = lock(&self.opened);
        opened.retain(|torrent| torrent.strong_count() > 0);
        if let Some(torrent) = opened.iter().filter_map(Weak::upgrade).find(|torrent| torrent.id == id) {
            return torrent;
        }
        let torrent = Arc::new(Torrent::new(id, trackers));
        opened.push(Arc::downgrade(&torrent));
        torrent
    }

    fn switch_to(&self, id: Id20, trackers: Vec<String>, details: Option<Details>) {
        let mut current = lock(&self.current);
        if let Some(previous) = current.take_if(|torrent| torrent.id != id) {
            previous.disconnect();
        }
        let torrent = current.get_or_insert_with(|| self.reuse_or_create(id, trackers));
        if let Some(details) = details {
            self.library.touch(&details.hash());
            torrent.set_details(details, &self.library);
        }
    }

    pub fn open_magnet(&self, link: &str) -> Result<Opened, Failure> {
        let magnet = Magnet::parse(link)?;
        let hash = magnet.id.as_string();
        self.switch_to(magnet.id, magnet.trackers.clone(), self.library.details(&hash));
        Ok(Opened { hash, name: magnet.name, trackers: magnet.trackers })
    }

    pub fn open_file(&self, bytes: &[u8]) -> Result<Opened, Failure> {
        let details = Details::parse(bytes)?;
        self.library.save_details(&details).map_err(|_| Failure::StorageFull)?;
        let opened = Opened { hash: details.hash(), name: Some(details.name.clone()), trackers: details.trackers.clone() };
        self.switch_to(details.id, details.trackers.clone(), Some(details));
        Ok(opened)
    }

    pub fn details(&self) -> Option<Listing> {
        let details = self.current()?.details()?;
        Some(Listing {
            hash: details.hash(),
            name: details.name.clone(),
            private: details.private,
            trackers: details.trackers.clone(),
            files: details
                .files
                .iter()
                .enumerate()
                .filter(|(_, file)| !file.padding)
                .map(|(index, file)| Entry { index, path: file.path.to_string_lossy().into_owned(), length: file.length })
                .collect(),
        })
    }

    pub fn connect(&self, options: Connection) {
        let Some(torrent) = self.current() else {
            return;
        };
        let link = self.links.fetch_add(1, Ordering::Relaxed);
        let Some(token) = torrent.begin(link) else {
            return;
        };
        let hash = torrent.hash();
        let library = self.library.clone();
        let busy = self.busy.clone();
        let turn = self.turn.clone();
        self.runtime.spawn(async move {
            let _turn = turn.lock().await;
            if token.is_cancelled() {
                return;
            }
            lock(&busy).insert(hash.clone());
            let outcome = session::run(&torrent, &library, &options, &token, link).await;
            lock(&busy).remove(&hash);
            torrent.finish(link, outcome.err());
        });
    }

    pub fn choose(&self, files: Vec<usize>, ahead: Option<u64>) {
        if let Some(torrent) = self.current() {
            torrent.choose(Choice { files, ahead });
        }
    }

    pub fn status(&self, file: usize) -> Option<Status> {
        Some(self.current()?.status(file))
    }

    pub fn disconnect(&self) {
        if let Some(torrent) = self.current() {
            torrent.disconnect();
        }
    }

    pub fn is_idle(&self) -> bool {
        lock(&self.busy).is_empty()
    }

    pub fn close(&self) {
        if let Some(torrent) = lock(&self.current).take() {
            torrent.disconnect();
        }
    }

    pub fn reader(&self, hash: &str, file: usize) -> Option<TorrentReader> {
        let torrent = self.current().filter(|torrent| torrent.hash() == hash)?;
        let details = torrent.details()?;
        let entry = details.files.get(file)?;
        let path = self.library.data(hash).join(&entry.path);
        let length = entry.length;
        Some(TorrentReader::new(torrent, file, path, length))
    }

    pub fn saved(&self) -> Vec<Saved> {
        self.library.saved()
    }

    fn released(&self, hash: &str) -> bool {
        if self.current().is_some_and(|torrent| torrent.hash() == hash && torrent.is_online()) {
            return false;
        }
        let started = Instant::now();
        while lock(&self.busy).contains(hash) {
            if started.elapsed() > RELEASE_TIMEOUT {
                return false;
            }
            thread::sleep(RELEASE_POLL);
        }
        true
    }

    pub fn forget_files(&self, hash: &str, files: &[usize]) -> bool {
        if !self.released(hash) {
            return false;
        }
        let Some(details) = self.library.details(hash) else {
            return false;
        };
        let forgotten = self.library.forget_files(&details, files);
        self.reload(hash);
        forgotten.is_ok()
    }

    pub fn remove(&self, hash: &str, keep_details: bool) -> bool {
        if Id20::from_str(hash).is_err() || !self.released(hash) {
            return false;
        }
        self.library.remove(hash, keep_details);
        self.reload(hash);
        true
    }

    fn reload(&self, hash: &str) {
        if let Some(torrent) = self.current().filter(|torrent| torrent.hash() == hash) {
            torrent.load_pieces(&self.library);
        }
    }
}

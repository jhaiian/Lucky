use std::sync::atomic::{AtomicBool, AtomicU64, Ordering};
use std::sync::{Arc, Mutex, MutexGuard, OnceLock, RwLock};

use librqbit::{ManagedTorrent, Session, TorrentStatsState};
use librqbit_core::Id20;
use serde::Serialize;
use tokio::sync::{Notify, watch};
use tokio_util::sync::CancellationToken;

use crate::Failure;
use crate::details::{Details, TorrentFile};
use crate::library::Library;
use crate::pieces;

const HINT_SPAN: u64 = 32 << 20;
const TAIL_SPAN: u64 = 2 << 20;
const MIN_BUFFER: u64 = 4 << 20;
const MAX_HINTS: usize = 6;

pub(crate) struct Cursor {
    pub file: usize,
    pub position: AtomicU64,
    pub waiting: AtomicBool,
}

#[derive(Clone, PartialEq, Eq)]
pub(crate) struct Choice {
    pub files: Vec<usize>,
    pub subtitles: Vec<usize>,
    pub ahead: Option<u64>,
}

pub struct Connection {
    pub trackers: Vec<String>,
    pub relay: Option<String>,
}

struct Link {
    id: u64,
    token: CancellationToken,
    session: Option<Arc<Session>>,
    handle: Option<Arc<ManagedTorrent>>,
}

pub struct Torrent {
    pub(crate) id: Id20,
    pub(crate) trackers: Vec<String>,
    pub(crate) moved: Notify,
    details: OnceLock<Arc<Details>>,
    bits: RwLock<Vec<u8>>,
    cursors: Mutex<Vec<Arc<Cursor>>>,
    choice: watch::Sender<Option<Choice>>,
    link: Mutex<Option<Link>>,
    failure: Mutex<Option<Failure>>,
    unchecked_mark: AtomicU64,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Default, Serialize)]
#[serde(rename_all = "camelCase")]
pub enum Phase {
    #[default]
    Offline,
    Searching,
    Details,
    Checking,
    Live,
    Failed,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct FileStatus {
    pub index: usize,
    pub have: u64,
    pub length: u64,
}

#[derive(Default, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Status {
    pub hash: String,
    pub phase: Phase,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub failure: Option<Failure>,
    pub peers: u32,
    pub seeders: u32,
    pub download: u64,
    pub upload: u64,
    pub received: u64,
    pub sent: u64,
    pub checked: f32,
    pub waiting: bool,
    pub buffered: f32,
    pub ahead: u64,
    pub files: Vec<FileStatus>,
}

fn lock<T>(mutex: &Mutex<T>) -> MutexGuard<'_, T> {
    mutex.lock().unwrap_or_else(|e| e.into_inner())
}

impl Torrent {
    pub(crate) fn new(id: Id20, trackers: Vec<String>) -> Self {
        Self {
            id,
            trackers,
            moved: Notify::new(),
            details: OnceLock::new(),
            bits: RwLock::new(Vec::new()),
            cursors: Mutex::new(Vec::new()),
            choice: watch::Sender::new(None),
            link: Mutex::new(None),
            failure: Mutex::new(None),
            unchecked_mark: AtomicU64::new(0),
        }
    }

    pub(crate) fn hash(&self) -> String {
        self.id.as_string()
    }

    pub(crate) fn details(&self) -> Option<Arc<Details>> {
        self.details.get().cloned()
    }

    pub(crate) fn set_details(&self, details: Details, library: &Library) {
        if self.details.set(Arc::new(details)).is_ok() {
            self.load_pieces(library);
        }
    }

    pub(crate) fn load_pieces(&self, library: &Library) {
        self.set_bits(library.pieces(&self.hash()));
    }

    pub(crate) fn set_bits(&self, bits: Vec<u8>) {
        *self.bits.write().unwrap_or_else(|e| e.into_inner()) = bits;
    }

    pub(crate) fn bits(&self) -> Vec<u8> {
        self.bits.read().unwrap_or_else(|e| e.into_inner()).clone()
    }

    pub(crate) fn ready(&self, file: usize, position: u64, limit: u64) -> u64 {
        let Some(details) = self.details.get() else {
            return 0;
        };
        let bits = self.bits.read().unwrap_or_else(|e| e.into_inner());
        details.files.get(file).map_or(0, |file| pieces::ready(details, &bits, file, position, limit))
    }

    pub(crate) fn add_cursor(&self, file: usize) -> Arc<Cursor> {
        let cursor = Arc::new(Cursor { file, position: AtomicU64::new(0), waiting: AtomicBool::new(false) });
        lock(&self.cursors).push(cursor.clone());
        self.wake();
        cursor
    }

    pub(crate) fn remove_cursor(&self, cursor: &Arc<Cursor>) {
        lock(&self.cursors).retain(|known| !Arc::ptr_eq(known, cursor));
        self.wake();
    }

    pub(crate) fn wake(&self) {
        self.moved.notify_one();
    }

    pub(crate) fn is_waiting(&self) -> bool {
        lock(&self.cursors).iter().any(|cursor| cursor.waiting.load(Ordering::Acquire))
    }

    pub(crate) fn mark_unchecked(&self, bytes: u64) {
        self.unchecked_mark.store(bytes, Ordering::Release);
    }

    pub(crate) fn choose(&self, choice: Choice) {
        self.choice.send_replace(Some(choice));
    }

    pub(crate) fn choices(&self) -> watch::Receiver<Option<Choice>> {
        self.choice.subscribe()
    }

    pub(crate) fn hints(&self, choice: &Choice) -> Vec<(usize, u64)> {
        let Some(details) = self.details.get() else {
            return Vec::new();
        };
        let bits = self.bits();
        let gap = |file: &TorrentFile, from: u64| {
            let at = from + pieces::ready(details, &bits, file, from, u64::MAX);
            (at < file.length).then_some(at)
        };
        let mut hints = Vec::new();
        for cursor in lock(&self.cursors).iter().rev() {
            let Some(file) = details.files.get(cursor.file) else {
                continue;
            };
            let position = cursor.position.load(Ordering::Acquire);
            if let Some(at) = gap(file, position).filter(|at| choice.ahead.is_none_or(|ahead| at - position < ahead)) {
                hints.push((cursor.file, at));
            }
            let tail = file.length.saturating_sub(TAIL_SPAN);
            if let Some(at) = gap(file, tail).filter(|_| tail > position + HINT_SPAN) {
                hints.push((cursor.file, at));
            }
        }
        if !self.is_waiting() {
            let missing = |index: &usize| details.files.get(*index).and_then(|file| gap(file, 0)).map(|at| (*index, at));
            hints.extend(choice.subtitles.iter().filter_map(missing));
        }
        hints.truncate(MAX_HINTS);
        hints
    }

    pub(crate) fn begin(&self, id: u64) -> Option<CancellationToken> {
        let mut link = lock(&self.link);
        if link.is_some() {
            return None;
        }
        let token = CancellationToken::new();
        *link = Some(Link { id, token: token.clone(), session: None, handle: None });
        *lock(&self.failure) = None;
        Some(token)
    }

    fn with_link(&self, id: u64, action: impl FnOnce(&mut Link)) {
        if let Some(link) = lock(&self.link).as_mut().filter(|link| link.id == id) {
            action(link);
        }
    }

    pub(crate) fn attach_session(&self, id: u64, session: Arc<Session>) {
        self.with_link(id, |link| link.session = Some(session));
    }

    pub(crate) fn attach_handle(&self, id: u64, handle: Arc<ManagedTorrent>) {
        self.with_link(id, |link| link.handle = Some(handle));
    }

    pub(crate) fn finish(&self, id: u64, failure: Option<Failure>) {
        let mut link = lock(&self.link);
        if link.as_ref().is_some_and(|link| link.id == id) {
            *link = None;
            *lock(&self.failure) = failure;
        }
    }

    pub(crate) fn disconnect(&self) {
        if let Some(link) = lock(&self.link).take() {
            link.token.cancel();
        }
        *lock(&self.failure) = None;
    }

    pub(crate) fn is_online(&self) -> bool {
        lock(&self.link).is_some()
    }

    pub(crate) fn status(&self, file: usize) -> Status {
        let mut status = Status { hash: self.hash(), failure: *lock(&self.failure), ..Status::default() };
        if status.failure.is_some() {
            status.phase = Phase::Failed;
        }
        let (online, session, handle) = match lock(&self.link).as_ref() {
            Some(link) => (true, link.session.clone(), link.handle.clone()),
            None => (false, None, None),
        };
        let mut unchecked = 0;
        if let Some(handle) = handle {
            let stats = handle.stats();
            status.phase = match stats.state {
                TorrentStatsState::Initializing { .. } => Phase::Checking,
                TorrentStatsState::Live | TorrentStatsState::Paused => Phase::Live,
                TorrentStatsState::Error => Phase::Failed,
            };
            if status.phase == Phase::Checking && stats.total_bytes > 0 {
                status.checked = (stats.progress_bytes as f64 / stats.total_bytes as f64) as f32;
            }
            if let Some(live) = stats.live {
                status.peers = live.snapshot.peer_stats.live;
                status.seeders = live.snapshot.peer_stats.live_seeders;
                status.download = live.download_speed.as_bytes();
                status.upload = live.upload_speed.as_bytes();
                status.received = live.snapshot.fetched_bytes;
                status.sent = live.snapshot.uploaded_bytes;
                unchecked = unchecked_bytes(live.snapshot.fetched_bytes, live.snapshot.downloaded_and_checked_bytes);
            }
        } else if let Some(session) = session {
            let connections = session.stats_snapshot().connections;
            let attempts = connections.tcp.v4.attempts + connections.tcp.v6.attempts + connections.utp.v4.attempts + connections.utp.v6.attempts;
            status.phase = if attempts > 0 { Phase::Details } else { Phase::Searching };
        } else if online {
            status.phase = Phase::Searching;
        }
        if let Some(details) = self.details.get() {
            self.describe_files(details, file, unchecked, &mut status);
        }
        status
    }

    fn describe_files(&self, details: &Details, file: usize, unchecked: u64, status: &mut Status) {
        let bits = self.bits();
        let cursors = lock(&self.cursors).clone();
        let chosen = self.choice.borrow().clone();
        let mut shown: Vec<usize> = chosen.map(|choice| [choice.files, choice.subtitles].concat()).unwrap_or_default();
        shown.push(file);
        shown.extend(cursors.iter().map(|cursor| cursor.file));
        shown.sort_unstable();
        shown.dedup();
        status.files = shown
            .into_iter()
            .filter_map(|index| {
                let entry = details.files.get(index)?;
                Some(FileStatus { index, have: pieces::held(details, &bits, entry, 0, entry.length), length: entry.length })
            })
            .collect();
        let Some(entry) = details.files.get(file) else {
            return;
        };
        let cursor = cursors.iter().rev().find(|cursor| cursor.file == file);
        let position = cursor.map_or(0, |cursor| cursor.position.load(Ordering::Acquire));
        status.waiting = cursor.is_some_and(|cursor| cursor.waiting.load(Ordering::Acquire));
        status.ahead = pieces::ready(details, &bits, entry, position, u64::MAX);
        let window = (details.piece_length * 2).max(MIN_BUFFER).min(entry.length.saturating_sub(position));
        let held = pieces::held(details, &bits, entry, position, window);
        status.buffered = if held >= window {
            1.0
        } else {
            let pending = unchecked.saturating_sub(self.unchecked_mark.load(Ordering::Acquire));
            ((held + pending) as f64 / window as f64).min(0.99) as f32
        };
    }
}

pub(crate) fn unchecked_bytes(fetched: u64, checked: u64) -> u64 {
    fetched.saturating_sub(checked)
}

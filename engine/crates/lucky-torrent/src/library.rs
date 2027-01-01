use std::fs;
use std::io;
use std::os::unix::fs::MetadataExt;
use std::path::{Path, PathBuf};
use std::time::{SystemTime, UNIX_EPOCH};

use serde::Serialize;

use crate::details::Details;
use crate::pieces;

const BLOCK: u64 = 512;

pub struct Library {
    details: PathBuf,
    data: PathBuf,
    state: PathBuf,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Saved {
    pub hash: String,
    pub bytes: u64,
    pub used_at: u64,
}

fn replace(path: &Path, bytes: &[u8]) -> io::Result<()> {
    let draft = path.with_extension("draft");
    fs::write(&draft, bytes)?;
    fs::rename(&draft, path)
}

fn size_on_disk(path: &Path) -> u64 {
    let Ok(meta) = fs::symlink_metadata(path) else {
        return 0;
    };
    if !meta.is_dir() {
        return meta.blocks() * BLOCK;
    }
    let Ok(entries) = fs::read_dir(path) else {
        return 0;
    };
    entries.flatten().map(|entry| size_on_disk(&entry.path())).sum()
}

impl Library {
    pub fn new(root: &Path) -> io::Result<Self> {
        let library = Self { details: root.join("details"), data: root.join("data"), state: root.join("state") };
        for folder in [&library.details, &library.data, &library.state] {
            fs::create_dir_all(folder)?;
        }
        Ok(library)
    }

    pub fn data_root(&self) -> &Path {
        &self.data
    }

    pub fn data(&self, hash: &str) -> PathBuf {
        self.data.join(hash)
    }

    pub fn state(&self) -> &Path {
        &self.state
    }

    fn details_file(&self, hash: &str) -> PathBuf {
        self.details.join(format!("{hash}.torrent"))
    }

    fn pieces_file(&self, hash: &str) -> PathBuf {
        self.state.join(format!("{hash}.bitv"))
    }

    pub fn details(&self, hash: &str) -> Option<Details> {
        let details = Details::parse(&fs::read(self.details_file(hash)).ok()?).ok()?;
        (details.hash() == hash).then_some(details)
    }

    pub fn save_details(&self, details: &Details) -> io::Result<()> {
        replace(&self.details_file(&details.hash()), &details.encode(&details.trackers))
    }

    pub fn touch(&self, hash: &str) {
        let touched = fs::File::options()
            .write(true)
            .open(self.details_file(hash))
            .and_then(|file| file.set_modified(SystemTime::now()));
        if let Err(error) = touched {
            log::warn!("cannot mark the torrent as used: {error}");
        }
    }

    fn used_at(&self, hash: &str) -> u64 {
        fs::metadata(self.details_file(hash))
            .and_then(|meta| meta.modified())
            .ok()
            .and_then(|time| time.duration_since(UNIX_EPOCH).ok())
            .map_or(0, |elapsed| elapsed.as_secs())
    }

    pub fn pieces(&self, hash: &str) -> Vec<u8> {
        if self.data(hash).is_dir() { fs::read(self.pieces_file(hash)).unwrap_or_default() } else { Vec::new() }
    }

    pub fn save_pieces(&self, hash: &str, bits: &[u8]) -> io::Result<()> {
        replace(&self.pieces_file(hash), bits)
    }

    pub fn forget_files(&self, details: &Details, files: &[usize]) -> io::Result<()> {
        let hash = details.hash();
        let mut bits = self.pieces(&hash);
        let folder = self.data(&hash);
        let wanted = || files.iter().filter_map(|index| details.files.get(*index)).filter(|file| !file.padding);
        for file in wanted() {
            pieces::span(details, file).for_each(|piece| pieces::clear(&mut bits, piece));
        }
        self.save_pieces(&hash, &bits)?;
        for file in wanted() {
            match fs::remove_file(folder.join(&file.path)) {
                Err(error) if error.kind() != io::ErrorKind::NotFound => return Err(error),
                _ => {}
            }
        }
        Ok(())
    }

    pub fn remove(&self, hash: &str, keep_details: bool) {
        let _ = fs::remove_file(self.pieces_file(hash));
        let _ = fs::remove_file(self.state.join(format!("{hash}.torrent")));
        let _ = fs::remove_dir_all(self.data(hash));
        if !keep_details {
            let _ = fs::remove_file(self.details_file(hash));
        }
    }

    pub fn saved(&self) -> Vec<Saved> {
        let Ok(entries) = fs::read_dir(&self.data) else {
            return Vec::new();
        };
        entries
            .flatten()
            .filter_map(|entry| {
                let hash = entry.file_name().into_string().ok()?;
                Some(Saved { bytes: size_on_disk(&entry.path()), used_at: self.used_at(&hash), hash })
            })
            .collect()
    }
}

use std::fs::File;
use std::io;
use std::os::unix::fs::FileExt;
use std::path::PathBuf;
use std::sync::Arc;
use std::sync::atomic::Ordering;
use std::thread;
use std::time::Duration;

use lucky_ffmpeg::MediaReader;

use crate::torrent::{Cursor, Torrent};

const POLL: Duration = Duration::from_millis(20);

pub struct TorrentReader {
    torrent: Arc<Torrent>,
    cursor: Arc<Cursor>,
    path: PathBuf,
    length: u64,
    data: Option<File>,
}

impl TorrentReader {
    pub(crate) fn new(torrent: Arc<Torrent>, file: usize, path: PathBuf, length: u64) -> Self {
        let cursor = torrent.add_cursor(file);
        Self { torrent, cursor, path, length, data: None }
    }

    fn read_file(&mut self, position: u64, buffer: &mut [u8]) -> io::Result<usize> {
        if self.data.is_none() {
            self.data = Some(File::open(&self.path)?);
        }
        match &self.data {
            Some(data) => data.read_at(buffer, position),
            None => Ok(0),
        }
    }

    fn set_waiting(&self, waiting: bool) {
        if self.cursor.waiting.swap(waiting, Ordering::AcqRel) != waiting && waiting {
            self.torrent.wake();
        }
    }
}

impl MediaReader for TorrentReader {
    fn size(&self) -> u64 {
        self.length
    }

    fn read_at(&mut self, position: u64, buffer: &mut [u8], cancelled: &dyn Fn() -> bool) -> io::Result<usize> {
        if position >= self.length || buffer.is_empty() {
            return Ok(0);
        }
        self.cursor.position.store(position, Ordering::Release);
        loop {
            if cancelled() {
                self.set_waiting(false);
                return Err(io::ErrorKind::Interrupted.into());
            }
            let ready = self.torrent.ready(self.cursor.file, position, buffer.len() as u64).min(buffer.len() as u64) as usize;
            if ready > 0 {
                match self.read_file(position, &mut buffer[..ready]) {
                    Ok(count) if count > 0 => {
                        self.set_waiting(false);
                        return Ok(count);
                    }
                    _ => self.data = None,
                }
            }
            self.set_waiting(true);
            thread::sleep(POLL);
        }
    }
}

impl Drop for TorrentReader {
    fn drop(&mut self) {
        self.torrent.remove_cursor(&self.cursor);
    }
}

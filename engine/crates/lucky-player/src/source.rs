use std::os::fd::OwnedFd;
use std::sync::Arc;
use std::sync::atomic::AtomicBool;

use lucky_ffmpeg::{Input, MediaReader, NetworkSource};

use crate::preroll::duplicate_fd;

pub enum MediaSource {
    File(OwnedFd),
    Network(NetworkSource),
    Reader(Box<dyn MediaReader>),
}

impl From<OwnedFd> for MediaSource {
    fn from(fd: OwnedFd) -> Self {
        MediaSource::File(fd)
    }
}

impl From<NetworkSource> for MediaSource {
    fn from(source: NetworkSource) -> Self {
        MediaSource::Network(source)
    }
}

impl MediaSource {
    pub(crate) fn spare(&self) -> Option<OwnedFd> {
        match self {
            MediaSource::File(fd) => duplicate_fd(fd),
            MediaSource::Network(_) | MediaSource::Reader(_) => None,
        }
    }

    pub(crate) fn open(self, interrupt: Arc<AtomicBool>) -> lucky_ffmpeg::Result<Input> {
        match self {
            MediaSource::File(fd) => Input::open_fd_with_interrupt(fd, interrupt),
            MediaSource::Network(source) => Input::open_network(&source, interrupt),
            MediaSource::Reader(reader) => Input::open_reader(reader, interrupt),
        }
    }
}

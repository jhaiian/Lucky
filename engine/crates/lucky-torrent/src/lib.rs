mod details;
mod engine;
mod library;
mod pieces;
mod reader;
mod session;
mod torrent;

use serde::Serialize;

pub use engine::{Entry, Listing, Opened, Torrents, get, prepare};
pub use library::Saved;
pub use reader::TorrentReader;
pub use torrent::{Connection, FileStatus, Phase, Status};

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize)]
#[serde(rename_all = "camelCase")]
pub enum Failure {
    Invalid,
    NewerFormat,
    StorageFull,
    Broken,
}

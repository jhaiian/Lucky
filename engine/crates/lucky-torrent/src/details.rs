use std::path::PathBuf;
use std::str::FromStr;

use librqbit_core::Id20;
use librqbit_core::torrent_metainfo::torrent_from_bytes;
use url::Url;

use crate::Failure;

const NEWER_FORMAT_MARK: &[u8] = b"12:meta versioni2e";
const BASE32_HASH_LENGTH: usize = 32;

pub struct TorrentFile {
    pub path: PathBuf,
    pub length: u64,
    pub offset: u64,
    pub padding: bool,
}

pub struct Details {
    pub id: Id20,
    pub name: String,
    pub private: bool,
    pub trackers: Vec<String>,
    pub files: Vec<TorrentFile>,
    pub piece_length: u64,
    pub total_length: u64,
    info: Vec<u8>,
}

pub struct Magnet {
    pub id: Id20,
    pub name: Option<String>,
    pub trackers: Vec<String>,
}

fn unreadable(bytes: &[u8]) -> Failure {
    if bytes.windows(NEWER_FORMAT_MARK.len()).any(|part| part == NEWER_FORMAT_MARK) {
        Failure::NewerFormat
    } else {
        Failure::Invalid
    }
}

fn push_text(out: &mut Vec<u8>, text: &str) {
    out.extend_from_slice(text.len().to_string().as_bytes());
    out.push(b':');
    out.extend_from_slice(text.as_bytes());
}

impl Details {
    pub fn parse(bytes: &[u8]) -> Result<Self, Failure> {
        let meta = torrent_from_bytes(bytes).map_err(|_| unreadable(bytes))?;
        let mut trackers = Vec::<String>::new();
        for tracker in meta.iter_announce() {
            if let Ok(address) = std::str::from_utf8(tracker.0) {
                if !trackers.iter().any(|known| known == address) {
                    trackers.push(address.to_owned());
                }
            }
        }
        let id = meta.info_hash;
        let info = meta.info.raw_bytes.0.to_vec();
        let private = meta.info.data.private;
        if meta.info.data.piece_length == 0 {
            return Err(Failure::Invalid);
        }
        let valid = meta.info.data.validate().map_err(|_| Failure::Invalid)?;
        let mut files = Vec::new();
        let mut offset = 0;
        for file in valid.iter_file_details() {
            files.push(TorrentFile { path: file.filename.to_pathbuf(), length: file.len, offset, padding: file.attrs().padding });
            offset += file.len;
        }
        Ok(Self {
            id,
            name: valid.name().map(|name| name.into_owned()).unwrap_or_default(),
            private,
            trackers,
            files,
            piece_length: valid.lengths().default_piece_length() as u64,
            total_length: valid.lengths().total_length(),
            info,
        })
    }

    pub fn encode(&self, trackers: &[String]) -> Vec<u8> {
        let mut out = Vec::with_capacity(self.info.len() + 512);
        out.push(b'd');
        if !trackers.is_empty() {
            push_text(&mut out, "announce-list");
            out.push(b'l');
            for tracker in trackers {
                out.push(b'l');
                push_text(&mut out, tracker);
                out.push(b'e');
            }
            out.push(b'e');
        }
        push_text(&mut out, "info");
        out.extend_from_slice(&self.info);
        out.push(b'e');
        out
    }

    pub fn hash(&self) -> String {
        self.id.as_string()
    }
}

impl Magnet {
    pub fn parse(link: &str) -> Result<Self, Failure> {
        let url = Url::parse(link.trim()).map_err(|_| Failure::Invalid)?;
        if url.scheme() != "magnet" {
            return Err(Failure::Invalid);
        }
        let mut id = None;
        let mut name = None;
        let mut trackers = Vec::<String>::new();
        let mut newer = false;
        for (key, value) in url.query_pairs() {
            match key.split('.').next().unwrap_or_default() {
                "xt" => {
                    let topic = value.to_ascii_lowercase();
                    if let Some(hash) = topic.strip_prefix("urn:btih:") {
                        let hash = if hash.len() == BASE32_HASH_LENGTH { hash.to_ascii_uppercase() } else { hash.to_owned() };
                        id = id.or_else(|| Id20::from_str(&hash).ok());
                    } else if topic.starts_with("urn:btmh:") {
                        newer = true;
                    }
                }
                "dn" if !value.is_empty() => name = Some(value.into_owned()),
                "tr" if !trackers.iter().any(|known| *known == value) => trackers.push(value.into_owned()),
                _ => {}
            }
        }
        match id {
            Some(id) => Ok(Self { id, name, trackers }),
            None if newer => Err(Failure::NewerFormat),
            None => Err(Failure::Invalid),
        }
    }
}

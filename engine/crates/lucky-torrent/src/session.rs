use std::collections::HashSet;
use std::io::SeekFrom;
use std::net::SocketAddr;
use std::pin::Pin;
use std::sync::Arc;
use std::time::Duration;

use librqbit::dht::DhtPersistenceConfig;
use librqbit::{
    AddTorrent, AddTorrentOptions, AddTorrentResponse, Api, DhtSessionConfig, ListenerMode, ListenerOptions, ManagedTorrent, ManagedTorrentState,
    Session, SessionOptions, SessionPersistenceConfig,
};
use tokio::io::AsyncSeek;
use tokio_util::sync::CancellationToken;
use url::Url;
use url::form_urlencoded::byte_serialize;

use crate::Failure;
use crate::details::Details;
use crate::library::Library;
use crate::torrent::{Choice, Connection, Torrent, unchecked_bytes};

const PEER_LIMIT: usize = 80;
const DISK_WORKERS: usize = 16;
const DHT_SAVE_INTERVAL: Duration = Duration::from_secs(30);
const RETRY_DELAY: Duration = Duration::from_secs(3);
const BUSY_INTERVAL: Duration = Duration::from_millis(80);
const IDLE_INTERVAL: Duration = Duration::from_millis(500);

#[derive(Clone, Copy)]
enum Listening {
    Everywhere,
    OnlyIpv4,
    Off,
}

struct Hint {
    file: usize,
    position: u64,
    stream: Pin<Box<dyn AsyncSeek + Send>>,
}

fn reachable(trackers: &[String], relay: Option<&str>) -> Vec<String> {
    trackers
        .iter()
        .filter_map(|tracker| {
            let secure = tracker.get(..8).is_some_and(|scheme| scheme.eq_ignore_ascii_case("https://"));
            if !secure {
                return Some(tracker.clone());
            }
            let mut address = relay?.to_owned();
            address.extend(byte_serialize(tracker.as_bytes()));
            Some(address)
        })
        .collect()
}

fn magnet_link(torrent: &Torrent, trackers: &[String]) -> String {
    let mut link = format!("magnet:?xt=urn:btih:{}", torrent.hash());
    for tracker in trackers {
        link.push_str("&tr=");
        link.extend(byte_serialize(tracker.as_bytes()));
    }
    link
}

fn classify(message: &str) -> Failure {
    if message.contains("os error 28") || message.contains("No space left") { Failure::StorageFull } else { Failure::Broken }
}

fn session_options(library: &Library, options: &Connection, listening: Listening, token: CancellationToken) -> SessionOptions {
    let only_ipv4 = matches!(listening, Listening::OnlyIpv4);
    let listen = match listening {
        Listening::Off => None,
        _ => Some(ListenerOptions { mode: ListenerMode::TcpAndUtp, ipv4_only: only_ipv4, ..ListenerOptions::default() }),
    };
    SessionOptions {
        dht: Some(DhtSessionConfig {
            bootstrap_addrs: None,
            port: None,
            persistence: Some(DhtPersistenceConfig {
                dump_interval: Some(DHT_SAVE_INTERVAL),
                config_filename: Some(library.state().join("dht.json")),
            }),
        }),
        fastresume: true,
        persistence: Some(SessionPersistenceConfig::Json { folder: Some(library.state().to_path_buf()) }),
        listen,
        cancellation_token: Some(token),
        runtime_worker_threads: Some(DISK_WORKERS),
        trackers: reachable(&options.trackers, options.relay.as_deref()).iter().filter_map(|tracker| Url::parse(tracker).ok()).collect(),
        peer_limit: Some(PEER_LIMIT),
        disable_local_service_discovery: true,
        ipv4_only: only_ipv4,
        ..SessionOptions::default()
    }
}

async fn open_session(library: &Library, options: &Connection, token: &CancellationToken) -> Result<Arc<Session>, Failure> {
    for listening in [Listening::Everywhere, Listening::OnlyIpv4, Listening::Off] {
        let _ = std::fs::remove_file(library.state().join("session.json"));
        let attempt = token.child_token();
        match Session::new_with_opts(library.data_root().to_path_buf(), session_options(library, options, listening, attempt.clone())).await {
            Ok(session) => return Ok(session),
            Err(error) => {
                log::warn!("cannot start the torrent session: {error:#}");
                attempt.cancel();
                let _ = std::fs::remove_file(library.state().join("dht.json"));
            }
        }
    }
    Err(Failure::Broken)
}

async fn resolve(torrent: &Torrent, options: &Connection, session: &Arc<Session>) -> (Details, Vec<SocketAddr>) {
    let link = magnet_link(torrent, &reachable(&torrent.trackers, options.relay.as_deref()));
    loop {
        let listing = AddTorrentOptions { list_only: true, ..AddTorrentOptions::default() };
        match session.add_torrent(AddTorrent::from_url(link.as_str()), Some(listing)).await {
            Ok(AddTorrentResponse::ListOnly(listed)) => {
                if let Ok(mut details) = Details::parse(&listed.torrent_bytes) {
                    details.trackers = torrent.trackers.clone();
                    return (details, listed.seen_peers);
                }
            }
            Ok(_) => {}
            Err(error) => log::warn!("cannot read the torrent details yet: {error:#}"),
        }
        tokio::time::sleep(RETRY_DELAY).await;
    }
}

async fn add(
    library: &Library,
    options: &Connection,
    session: &Arc<Session>,
    details: &Details,
    files: Vec<usize>,
    peers: Vec<SocketAddr>,
) -> Result<Arc<ManagedTorrent>, Failure> {
    let bytes = details.encode(&reachable(&details.trackers, options.relay.as_deref()));
    let folder = library.data(&details.hash());
    let adding = AddTorrentOptions {
        only_files: Some(files),
        overwrite: true,
        output_folder: Some(folder.to_string_lossy().into_owned()),
        initial_peers: Some(peers),
        ..AddTorrentOptions::default()
    };
    session
        .add_torrent(AddTorrent::from_bytes(bytes), Some(adding))
        .await
        .map_err(|error| {
            log::warn!("cannot start the torrent: {error:#}");
            classify(&format!("{error:#}"))
        })?
        .into_handle()
        .ok_or(Failure::Broken)
}

async fn steer(torrent: &Torrent, handle: &Arc<ManagedTorrent>, choice: &Choice, hints: &mut Vec<Hint>) {
    let wanted = torrent.hints(choice);
    hints.truncate(wanted.len());
    for (slot, (file, position)) in wanted.into_iter().enumerate() {
        if hints.get(slot).is_none_or(|hint| hint.file != file) {
            let Ok(stream) = handle.clone().stream(file).await else {
                return;
            };
            let hint = Hint { file, position: 0, stream: Box::pin(stream) };
            if slot < hints.len() {
                hints[slot] = hint;
            } else {
                hints.push(hint);
            }
        }
        let hint = &mut hints[slot];
        if hint.position != position && hint.stream.as_mut().start_seek(SeekFrom::Start(position)).is_ok() {
            hint.position = position;
        }
    }
}

fn refresh(torrent: &Torrent, api: &Api, handle: &ManagedTorrent) {
    if let Ok((bits, _)) = api.api_dump_haves(handle.id().into()) {
        torrent.set_bits(bits.as_raw_slice().to_vec());
    }
}

fn mark_unchecked(torrent: &Torrent, handle: &ManagedTorrent) {
    if let Some(live) = handle.stats().live {
        torrent.mark_unchecked(unchecked_bytes(live.snapshot.fetched_bytes, live.snapshot.downloaded_and_checked_bytes));
    }
}

fn fatal(handle: &ManagedTorrent) -> Option<Failure> {
    handle.with_state(|state| match state {
        ManagedTorrentState::Error(error) => Some(classify(&format!("{error:#}"))),
        _ => None,
    })
}

async fn follow(torrent: &Torrent, library: &Library, options: &Connection, session: &Arc<Session>, link: u64) -> Result<(), Failure> {
    let mut peers = Vec::new();
    if torrent.details().is_none() {
        let (details, seen) = resolve(torrent, options, session).await;
        library.save_details(&details).map_err(|error| classify(&error.to_string()))?;
        torrent.set_details(details, library);
        peers = seen;
    }
    let details = torrent.details().ok_or(Failure::Invalid)?;
    let mut choices = torrent.choices();
    let mut choice = loop {
        let current = choices.borrow_and_update().clone();
        if let Some(choice) = current {
            break choice;
        }
        if choices.changed().await.is_err() {
            return Ok(());
        }
    };
    let handle = add(library, options, session, &details, choice.files.clone(), peers).await?;
    torrent.attach_handle(link, handle.clone());
    if handle.wait_until_initialized().await.is_err() {
        return Err(fatal(&handle).unwrap_or(Failure::Broken));
    }
    let api = Api::new(session.clone(), None);
    let mut hints = Vec::new();
    let mut was_waiting = false;
    loop {
        if let Some(failure) = fatal(&handle) {
            return Err(failure);
        }
        refresh(torrent, &api, &handle);
        steer(torrent, &handle, &choice, &mut hints).await;
        let waiting = torrent.is_waiting();
        if waiting && !was_waiting {
            mark_unchecked(torrent, &handle);
        }
        was_waiting = waiting;
        tokio::select! {
            changed = choices.changed() => {
                if changed.is_err() {
                    return Ok(());
                }
                let next = choices.borrow_and_update().clone();
                if let Some(next) = next {
                    if next.files != choice.files {
                        let files: HashSet<usize> = next.files.iter().copied().collect();
                        if let Err(error) = session.update_only_files(&handle, &files).await {
                            log::warn!("cannot change the files to fetch: {error:#}");
                        }
                    }
                    choice = next;
                }
            }
            _ = torrent.moved.notified() => {}
            _ = tokio::time::sleep(if waiting { BUSY_INTERVAL } else { IDLE_INTERVAL }) => {}
        }
    }
}

pub(crate) async fn run(
    torrent: &Torrent,
    library: &Library,
    options: &Connection,
    token: &CancellationToken,
    link: u64,
) -> Result<(), Failure> {
    let scope = CancellationToken::new();
    let _guard = scope.clone().drop_guard();
    let session = tokio::select! {
        _ = token.cancelled() => return Ok(()),
        opened = open_session(library, options, &scope) => opened?,
    };
    torrent.attach_session(link, session.clone());
    let outcome = tokio::select! {
        _ = token.cancelled() => Ok(()),
        outcome = follow(torrent, library, options, &session, link) => outcome,
    };
    let handle = session.get(torrent.id.into());
    session.stop().await;
    if let Some(handle) = handle {
        refresh(torrent, &Api::new(session.clone(), None), &handle);
        let bits = torrent.bits();
        if !bits.is_empty() {
            if let Err(error) = library.save_pieces(&torrent.hash(), &bits) {
                log::warn!("cannot save the torrent progress: {error}");
            }
        }
    }
    outcome
}

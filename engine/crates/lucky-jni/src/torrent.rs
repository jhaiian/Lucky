use std::path::Path;

use jni::EnvUnowned;
use jni::errors::ThrowRuntimeExAndDefault;
use jni::objects::{JByteArray, JIntArray, JObject, JString};
use jni::sys::{jboolean, jint, jlong};
use lucky_torrent::{Connection, Failure, Opened};
use serde::Serialize;

#[derive(Serialize)]
struct Refused {
    failure: Failure,
}

fn to_json<T: Serialize>(value: Option<T>) -> String {
    value.and_then(|value| serde_json::to_string(&value).ok()).unwrap_or_default()
}

fn opened_json(result: Option<Result<Opened, Failure>>) -> String {
    match result {
        Some(Ok(opened)) => to_json(Some(opened)),
        Some(Err(failure)) => to_json(Some(Refused { failure })),
        None => String::new(),
    }
}

fn indices(env: &jni::Env<'_>, files: &JIntArray<'_>) -> jni::errors::Result<Vec<usize>> {
    let mut values = vec![0i32; files.len(env)?];
    files.get_region(env, 0, &mut values)?;
    Ok(values.into_iter().filter_map(|value| usize::try_from(value).ok()).collect())
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativeTorrentPrepare<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    root: JString<'caller>,
) -> jboolean {
    unowned_env
        .with_env(|env| -> jni::errors::Result<_> {
            crate::init();
            let root = root.try_to_string(env)?;
            Ok(match lucky_torrent::prepare(Path::new(&root)) {
                Ok(()) => true,
                Err(error) => {
                    log::error!("cannot prepare torrents: {error}");
                    false
                }
            })
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativeTorrentOpenMagnet<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    link: JString<'caller>,
) -> JString<'caller> {
    unowned_env
        .with_env(|env| -> jni::errors::Result<_> {
            let link = link.try_to_string(env)?;
            env.new_string(opened_json(lucky_torrent::get().map(|torrents| torrents.open_magnet(&link))))
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativeTorrentOpenFile<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    content: JByteArray<'caller>,
) -> JString<'caller> {
    unowned_env
        .with_env(|env| -> jni::errors::Result<_> {
            let bytes = env.convert_byte_array(&content)?;
            env.new_string(opened_json(lucky_torrent::get().map(|torrents| torrents.open_file(&bytes))))
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativeTorrentDetails<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
) -> JString<'caller> {
    unowned_env
        .with_env(|env| -> jni::errors::Result<_> { env.new_string(to_json(lucky_torrent::get().and_then(|torrents| torrents.details()))) })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativeTorrentConnect<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    trackers: JString<'caller>,
    relay: JString<'caller>,
) {
    unowned_env
        .with_env(|env| -> jni::errors::Result<_> {
            let trackers = trackers.try_to_string(env)?.lines().map(str::to_owned).collect();
            let relay = if relay.as_raw().is_null() { None } else { Some(relay.try_to_string(env)?) };
            if let Some(torrents) = lucky_torrent::get() {
                torrents.connect(Connection { trackers, relay });
            }
            Ok(())
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativeTorrentChoose<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    files: JIntArray<'caller>,
    ahead: jlong,
) {
    unowned_env
        .with_env(|env| -> jni::errors::Result<_> {
            let files = indices(env, &files)?;
            if let Some(torrents) = lucky_torrent::get() {
                torrents.choose(files, u64::try_from(ahead).ok());
            }
            Ok(())
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativeTorrentStatus<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    file: jint,
) -> JString<'caller> {
    unowned_env
        .with_env(|env| -> jni::errors::Result<_> {
            let file = usize::try_from(file).unwrap_or(usize::MAX);
            env.new_string(to_json(lucky_torrent::get().and_then(|torrents| torrents.status(file))))
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativeTorrentDisconnect<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
) {
    unowned_env
        .with_env(|_env| -> jni::errors::Result<_> {
            if let Some(torrents) = lucky_torrent::get() {
                torrents.disconnect();
            }
            Ok(())
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativeTorrentClose<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
) {
    unowned_env
        .with_env(|_env| -> jni::errors::Result<_> {
            if let Some(torrents) = lucky_torrent::get() {
                torrents.close();
            }
            Ok(())
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativeTorrentPath<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    hash: JString<'caller>,
    file: jint,
) -> JString<'caller> {
    unowned_env
        .with_env(|env| -> jni::errors::Result<_> {
            let hash = hash.try_to_string(env)?;
            let path = usize::try_from(file).ok().and_then(|file| lucky_torrent::get()?.path(&hash, file));
            env.new_string(path.unwrap_or_default())
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativeTorrentSaved<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
) -> JString<'caller> {
    unowned_env
        .with_env(|env| -> jni::errors::Result<_> { env.new_string(to_json(lucky_torrent::get().map(|torrents| torrents.saved()))) })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativeTorrentForget<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    hash: JString<'caller>,
    files: JIntArray<'caller>,
) -> jboolean {
    unowned_env
        .with_env(|env| -> jni::errors::Result<_> {
            let hash = hash.try_to_string(env)?;
            let files = indices(env, &files)?;
            Ok(lucky_torrent::get().is_some_and(|torrents| torrents.forget_files(&hash, &files)))
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativeTorrentRemove<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    hash: JString<'caller>,
    keep_details: jboolean,
) -> jboolean {
    unowned_env
        .with_env(|env| -> jni::errors::Result<_> {
            let hash = hash.try_to_string(env)?;
            Ok(lucky_torrent::get().is_some_and(|torrents| torrents.remove(&hash, keep_details)))
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

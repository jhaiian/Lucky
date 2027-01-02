use std::ffi::c_void;
use std::os::fd::{FromRawFd, OwnedFd};

use jni::EnvUnowned;
use jni::errors::ThrowRuntimeExAndDefault;
use jni::objects::{JFloatArray, JIntArray, JObject, JString};
use jni::sys::{jboolean, jfloat, jint, jlong};
use lucky_android::MediaCodecFactory;
use lucky_player::{
    AudioEffects, AudioOutput, DisplayLuminance, DisplayOptions, DownscalerMode, EQ_BANDS, Fingerprinter, FitMode, HardwareDecoderFactory, MediaSource,
    MotionSettings, NetworkSource, Player, RenderOutcome, ScalerMode, ScreenshotPoll, ScriptReader, SpeechListener, SubtitleStyle, Thumbnailer,
    ViewTransform, shared_run,
};

use crate::audio_sink::JniAudioOutput;
use lucky_render::{AutoPresenter, NativeWindow, RendererPreference};

type AndroidPlayer = Player<NativeWindow>;

const MAX_USER_FONT_BYTES: usize = 32 * 1024 * 1024;

fn with_player<T: Default>(handle: jlong, action: impl FnOnce(&AndroidPlayer) -> T) -> T {
    if handle == 0 {
        return T::default();
    }
    let player = unsafe { &*(handle as *const AndroidPlayer) };
    action(player)
}

fn launch_player(
    source: MediaSource,
    audio: Option<Box<dyn AudioOutput>>,
    prefer_hardware: bool,
    renderer: jint,
    autoplay: bool,
    preload: bool,
) -> jlong {
    let hardware: Option<Box<dyn HardwareDecoderFactory>> = if prefer_hardware { Some(Box::new(MediaCodecFactory::default())) } else { None };
    let preference = if renderer == 1 { RendererPreference::Vulkan } else { RendererPreference::OpenGl };
    let created = if preload {
        Player::preload(source, AutoPresenter::new(preference), audio, hardware)
    } else {
        Player::open(source, AutoPresenter::new(preference), audio, hardware, autoplay)
    };
    match created {
        Ok(player) => Box::into_raw(Box::new(player)) as jlong,
        Err(error) => {
            log::error!("cannot start the player: {error}");
            0
        }
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativePlayerCreate<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    fd: jint,
    sink: JObject<'caller>,
    prefer_hardware: jboolean,
    renderer: jint,
    autoplay: jboolean,
    preload: jboolean,
) -> jlong {
    unowned_env
        .with_env(|env| -> jni::errors::Result<_> {
            crate::init();
            if fd < 0 {
                return Ok(0);
            }
            let owned = unsafe { OwnedFd::from_raw_fd(fd) };
            let audio: Option<Box<dyn AudioOutput>> = if sink.as_raw().is_null() {
                None
            } else {
                let vm = env.get_java_vm()?;
                let global = env.new_global_ref(&sink)?;
                Some(Box::new(JniAudioOutput::new(vm, global)))
            };
            Ok(launch_player(MediaSource::from(owned), audio, prefer_hardware, renderer, autoplay, preload))
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
#[allow(clippy::too_many_arguments)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativePlayerCreateStream<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    url: JString<'caller>,
    user_agent: JString<'caller>,
    referer: JString<'caller>,
    headers: JString<'caller>,
    ca_file: JString<'caller>,
    sink: JObject<'caller>,
    prefer_hardware: jboolean,
    renderer: jint,
    autoplay: jboolean,
    preload: jboolean,
) -> jlong {
    unowned_env
        .with_env(|env| -> jni::errors::Result<_> {
            crate::init();
            if url.as_raw().is_null() {
                return Ok(0);
            }
            let address = url.try_to_string(env)?;
            if !NetworkSource::is_network_url(&address) {
                return Ok(0);
            }
            let mut source = NetworkSource::new(address.trim());
            if !user_agent.as_raw().is_null() {
                source.user_agent = Some(user_agent.try_to_string(env)?);
            }
            if !referer.as_raw().is_null() {
                source.referer = Some(referer.try_to_string(env)?);
            }
            if !headers.as_raw().is_null() {
                source.headers = NetworkSource::parse_headers(&headers.try_to_string(env)?);
            }
            if !ca_file.as_raw().is_null() {
                source.ca_file = Some(ca_file.try_to_string(env)?);
            }
            let audio: Option<Box<dyn AudioOutput>> = if sink.as_raw().is_null() {
                None
            } else {
                let vm = env.get_java_vm()?;
                let global = env.new_global_ref(&sink)?;
                Some(Box::new(JniAudioOutput::new(vm, global)))
            };
            Ok(launch_player(MediaSource::Network(source), audio, prefer_hardware, renderer, autoplay, preload))
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
#[allow(clippy::too_many_arguments)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativePlayerCreateTorrent<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    hash: JString<'caller>,
    file: jint,
    sink: JObject<'caller>,
    prefer_hardware: jboolean,
    renderer: jint,
    autoplay: jboolean,
    preload: jboolean,
) -> jlong {
    unowned_env
        .with_env(|env| -> jni::errors::Result<_> {
            crate::init();
            let hash = hash.try_to_string(env)?;
            let reader = usize::try_from(file).ok().and_then(|file| lucky_torrent::get()?.reader(&hash, file));
            let Some(reader) = reader else {
                return Ok(0);
            };
            let audio: Option<Box<dyn AudioOutput>> = if sink.as_raw().is_null() {
                None
            } else {
                let vm = env.get_java_vm()?;
                let global = env.new_global_ref(&sink)?;
                Some(Box::new(JniAudioOutput::new(vm, global)))
            };
            Ok(launch_player(MediaSource::Reader(Box::new(reader)), audio, prefer_hardware, renderer, autoplay, preload))
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativePlayerPlay<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    handle: jlong,
) {
    unowned_env
        .with_env(|_env| -> jni::errors::Result<_> {
            with_player(handle, |player| player.play());
            Ok(())
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativePlayerActivate<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    handle: jlong,
) {
    unowned_env
        .with_env(|_env| -> jni::errors::Result<_> {
            with_player(handle, |player| player.activate());
            Ok(())
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativePlayerPause<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    handle: jlong,
) {
    unowned_env
        .with_env(|_env| -> jni::errors::Result<_> {
            with_player(handle, |player| player.pause());
            Ok(())
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativePlayerSeek<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    handle: jlong,
    position_ms: jlong,
    exact: jboolean,
) {
    unowned_env
        .with_env(|_env| -> jni::errors::Result<_> {
            with_player(handle, |player| player.seek(position_ms, exact));
            Ok(())
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativePlayerStepFrame<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    handle: jlong,
    forward: jboolean,
) {
    unowned_env
        .with_env(|_env| -> jni::errors::Result<_> {
            with_player(handle, |player| player.step_frame(forward));
            Ok(())
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativePlayerRequestScreenshot<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    handle: jlong,
) -> jlong {
    unowned_env
        .with_env(|_env| -> jni::errors::Result<_> { Ok(with_player(handle, |player| player.request_screenshot() as jlong)) })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativePlayerPollScreenshot<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    handle: jlong,
    ticket: jlong,
) -> JIntArray<'caller> {
    unowned_env
        .with_env(|env| -> jni::errors::Result<_> {
            let poll = with_player(handle, |player| Some(player.poll_screenshot(ticket.max(0) as u64)));
            let data: Vec<i32> = match poll {
                Some(ScreenshotPoll::Pending) => vec![0],
                Some(ScreenshotPoll::Done(Some(shot))) => {
                    let mut data = Vec::with_capacity(shot.rgba.len() / 4 + 3);
                    data.extend([1, shot.width, shot.height]);
                    data.extend(shot.rgba.chunks_exact(4).map(|p| i32::from_be_bytes([p[3], p[0], p[1], p[2]])));
                    data
                }
                _ => vec![2],
            };
            let array = env.new_int_array(data.len())?;
            array.set_region(env, 0, &data)?;
            Ok(array)
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativePlayerSetLoopRange<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    handle: jlong,
    start_ms: jlong,
    end_ms: jlong,
) {
    unowned_env
        .with_env(|_env| -> jni::errors::Result<_> {
            with_player(handle, |player| player.set_loop_range(start_ms, end_ms));
            Ok(())
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativePlayerClearLoopRange<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    handle: jlong,
) {
    unowned_env
        .with_env(|_env| -> jni::errors::Result<_> {
            with_player(handle, |player| player.clear_loop_range());
            Ok(())
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativePlayerSetSurface<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    handle: jlong,
    surface: JObject<'caller>,
) {
    unowned_env
        .with_env(|env| -> jni::errors::Result<_> {
            let window = if surface.as_raw().is_null() {
                None
            } else {
                unsafe { NativeWindow::from_surface(env.get_raw() as *mut c_void, surface.as_raw() as *mut c_void) }
            };
            with_player(handle, |player| player.set_window(window));
            Ok(())
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativePlayerRedraw<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    handle: jlong,
) {
    unowned_env
        .with_env(|_env| -> jni::errors::Result<_> {
            with_player(handle, |player| player.redraw());
            Ok(())
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativePlayerStatus<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    handle: jlong,
) -> JString<'caller> {
    unowned_env
        .with_env(|env| -> jni::errors::Result<_> {
            let json = with_player(handle, |player| serde_json::to_string(&player.status()).unwrap_or_default());
            env.new_string(if json.is_empty() { "{}".to_string() } else { json })
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativePlayerMedia<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    handle: jlong,
) -> JString<'caller> {
    unowned_env
        .with_env(|env| -> jni::errors::Result<_> {
            let json = with_player(handle, |player| {
                player.media().and_then(|media| serde_json::to_string(&media).ok()).unwrap_or_default()
            });
            env.new_string(json)
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativePlayerRelease<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    handle: jlong,
) {
    unowned_env
        .with_env(|_env| -> jni::errors::Result<_> {
            if handle != 0 {
                drop(unsafe { Box::from_raw(handle as *mut AndroidPlayer) });
            }
            Ok(())
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativePlayerSelectAudio<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    handle: jlong,
    index: jint,
) {
    unowned_env
        .with_env(|_env| -> jni::errors::Result<_> {
            with_player(handle, |player| player.select_audio(Some(index)));
            Ok(())
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativePlayerSelectSubtitle<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    handle: jlong,
    index: jint,
) {
    unowned_env
        .with_env(|_env| -> jni::errors::Result<_> {
            with_player(handle, |player| player.select_subtitle(Some(index)));
            Ok(())
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativePlayerSubtitles<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    handle: jlong,
    after_id: jlong,
) -> JString<'caller> {
    unowned_env
        .with_env(|env| -> jni::errors::Result<_> {
            let json = with_player(handle, |player| {
                serde_json::to_string(&player.subtitles_since(after_id.max(0) as u64)).unwrap_or_default()
            });
            env.new_string(if json.is_empty() { "{}".to_string() } else { json })
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativePlayerSubtitleBitmap<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    handle: jlong,
    id: jlong,
    rect: jint,
) -> JIntArray<'caller> {
    unowned_env
        .with_env(|env| -> jni::errors::Result<_> {
            let bitmap = with_player(handle, |player| player.subtitle_bitmap(id.max(0) as u64, rect.max(0) as usize));
            let Some((width, height, pixels)) = bitmap else {
                return Ok(JIntArray::default());
            };
            let mut data = Vec::with_capacity(pixels.len() + 2);
            data.push(width);
            data.push(height);
            data.extend(pixels.iter().map(|p| *p as i32));
            let array = env.new_int_array(data.len())?;
            array.set_region(env, 0, &data)?;
            Ok(array)
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
#[allow(clippy::too_many_arguments)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativePlayerSetViewTransform<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    handle: jlong,
    fit: jint,
    aspect: jfloat,
    zoom: jfloat,
    zoom_x: jfloat,
    zoom_y: jfloat,
    pan_x: jfloat,
    pan_y: jfloat,
    turns: jint,
    mirror: jboolean,
) {
    unowned_env
        .with_env(|_env| -> jni::errors::Result<_> {
            let transform = ViewTransform {
                fit: FitMode::from_code(fit),
                aspect,
                zoom,
                zoom_x,
                zoom_y,
                pan_x,
                pan_y,
                turns,
                mirror,
            };
            with_player(handle, |player| player.set_view_transform(transform));
            Ok(())
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativePlayerSetSpeed<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    handle: jlong,
    speed: jfloat,
) {
    unowned_env
        .with_env(|_env| -> jni::errors::Result<_> {
            with_player(handle, |player| player.set_speed(speed as f64));
            Ok(())
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativePlayerSetScaler<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    handle: jlong,
    mode: jint,
) {
    unowned_env
        .with_env(|_env| -> jni::errors::Result<_> {
            with_player(handle, |player| player.set_scaler(ScalerMode::from_code(mode)));
            Ok(())
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativePlayerSetDownscaler<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    handle: jlong,
    mode: jint,
) {
    unowned_env
        .with_env(|_env| -> jni::errors::Result<_> {
            with_player(handle, |player| player.set_downscaler(DownscalerMode::from_code(mode)));
            Ok(())
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativePlayerSetSmoothMotion<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    handle: jlong,
    mode: jint,
) {
    unowned_env
        .with_env(|_env| -> jni::errors::Result<_> {
            with_player(handle, |player| player.set_smooth_motion(mode.clamp(0, 3) as u8));
            Ok(())
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
#[allow(clippy::too_many_arguments)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativePlayerSetAudioEffects<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    handle: jlong,
    delay_ms: jint,
    gain: jfloat,
    night: jboolean,
    dialogue: jboolean,
    channels: jint,
    balance: jfloat,
    normalize: jboolean,
    bands: JFloatArray<'caller>,
) {
    unowned_env
        .with_env(|env| -> jni::errors::Result<_> {
            let mut eq = [0f32; EQ_BANDS];
            if !bands.is_null() {
                let length = bands.len(env)?;
                let mut values = vec![0f32; length];
                bands.get_region(env, 0, &mut values)?;
                for (slot, value) in eq.iter_mut().zip(values) {
                    *slot = value;
                }
            }
            let effects = AudioEffects {
                delay_ms,
                gain,
                night,
                dialogue,
                channels: channels.clamp(0, 2) as u8,
                balance,
                normalize,
                eq,
            };
            with_player(handle, |player| player.set_audio_effects(effects));
            Ok(())
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativePlayerSetAudioOutput<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    handle: jlong,
    mode: jint,
    passthrough: jint,
) {
    unowned_env
        .with_env(|_env| -> jni::errors::Result<_> {
            with_player(handle, |player| {
                player.set_audio_output(mode.clamp(0, 1) as u8, passthrough.clamp(0, 0x1F) as u8)
            });
            Ok(())
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativePlayerBeginAudio<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    handle: jlong,
) {
    unowned_env
        .with_env(|_env| -> jni::errors::Result<_> {
            with_player(handle, |player| player.begin_audio());
            Ok(())
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativePlayerAudioRouteChanged<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    handle: jlong,
) {
    unowned_env
        .with_env(|_env| -> jni::errors::Result<_> {
            with_player(handle, |player| player.audio_route_changed());
            Ok(())
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
#[allow(clippy::too_many_arguments)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativePlayerSetMotion<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    handle: jlong,
    level: jint,
    target: jint,
    fps: jint,
    anime: jboolean,
    low_fps_only: jboolean,
    learned: jint,
) {
    unowned_env
        .with_env(|_env| -> jni::errors::Result<_> {
            let settings = MotionSettings {
                level: level.clamp(0, 3) as u8,
                target: target.clamp(0, 5) as u8,
                fps: fps.clamp(0, 1000) as u16,
                anime,
                low_fps_only,
                learned: learned.clamp(0, 3) as u8,
            };
            with_player(handle, |player| player.set_motion(settings));
            Ok(())
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativePlayerSetAntiring<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    handle: jlong,
    strength: jfloat,
) {
    unowned_env
        .with_env(|_env| -> jni::errors::Result<_> {
            with_player(handle, |player| player.set_antiring(strength));
            Ok(())
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativePlayerSetPerformance<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    handle: jlong,
    auto_quality: jboolean,
    fast_decode: jboolean,
    software_fallback: jboolean,
    learned_cost: jfloat,
) {
    unowned_env
        .with_env(|_env| -> jni::errors::Result<_> {
            with_player(handle, |player| player.set_performance(auto_quality, fast_decode, software_fallback, learned_cost));
            Ok(())
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativePlayerSetDeinterlace<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    handle: jlong,
    mode: jint,
) {
    unowned_env
        .with_env(|_env| -> jni::errors::Result<_> {
            with_player(handle, |player| player.set_deinterlace(mode.clamp(0, 2) as u8));
            Ok(())
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativePlayerSetDisplay<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    handle: jlong,
    hdr: jboolean,
    wide_color: jboolean,
    adaptive: jboolean,
    sdr_boost: jint,
    hdr_lift: jint,
    sdr_lift: jint,
    tone_style: jint,
    max_nits: jfloat,
    average_nits: jfloat,
    min_nits: jfloat,
    headroom: jfloat,
    calibration_black: jfloat,
    calibration_white: jfloat,
    calibration_gamma: jfloat,
) {
    unowned_env
        .with_env(|_env| -> jni::errors::Result<_> {
            let finite = |value: f32| if value.is_finite() && value > 0.0 { value } else { 0.0 };
            let bounded = |value: f32, low: f32, high: f32| if value.is_finite() { value.clamp(low, high) } else { 0.0 };
            let calibration = [bounded(calibration_black, -0.9, 4.0), bounded(calibration_white, -0.9, 4.0), bounded(calibration_gamma, -0.5, 0.5)];
            let luminance = DisplayLuminance {
                max_nits: finite(max_nits),
                average_nits: finite(average_nits),
                min_nits: finite(min_nits),
                headroom: finite(headroom),
            };
            let options = DisplayOptions {
                hdr,
                wide_color,
                adaptive,
                sdr_boost: sdr_boost.clamp(0, 3) as u8,
                hdr_lift: hdr_lift.clamp(0, 3) as u8,
                sdr_lift: sdr_lift.clamp(0, 3) as u8,
                tone_style: tone_style.clamp(0, 5) as u8,
                luminance,
                calibration,
            };
            with_player(handle, |player| player.set_display(options));
            Ok(())
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativePlayerAddSubtitle<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    handle: jlong,
    fd: jint,
    name: JString<'caller>,
) -> jint {
    unowned_env
        .with_env(|env| -> jni::errors::Result<_> {
            if fd < 0 {
                return Ok(-1);
            }
            let owned = unsafe { OwnedFd::from_raw_fd(fd) };
            let label = if name.as_raw().is_null() { String::new() } else { name.try_to_string(env)? };
            Ok(with_player(handle, |player| player.add_external_subtitle(owned, &label)).unwrap_or(-1))
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativePlayerSubtitleLines<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    handle: jlong,
    id: jint,
) -> JIntArray<'caller> {
    unowned_env
        .with_env(|env| -> jni::errors::Result<_> {
            let lines = with_player(handle, |player| player.subtitle_lines(id));
            let data: Vec<i32> = lines.into_iter().flat_map(|(start_ms, end_ms)| [start_ms as i32, end_ms as i32]).collect();
            let array = env.new_int_array(data.len())?;
            array.set_region(env, 0, &data)?;
            Ok(array)
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativePlayerSubtitleScript<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    handle: jlong,
    id: jint,
) -> JString<'caller> {
    unowned_env
        .with_env(|env| -> jni::errors::Result<_> {
            let lines = with_player(handle, |player| player.subtitle_script(id));
            env.new_string(serde_json::to_string(&lines).unwrap_or_else(|_| "[]".to_string()))
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
#[allow(clippy::too_many_arguments)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativePlayerRenderSubtitles<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    handle: jlong,
    time_ms: jlong,
    width: jint,
    height: jint,
    scale: jfloat,
    lift: jfloat,
    force: jboolean,
) -> JIntArray<'caller> {
    unowned_env
        .with_env(|env| -> jni::errors::Result<_> {
            let outcome =
                with_player(handle, |player| Some(player.render_subtitles(time_ms, width, height, scale as f64, lift as f64, force)));
            let data: Vec<i32> = match outcome {
                Some(RenderOutcome::Image(image)) => {
                    let mut data = Vec::with_capacity(image.argb.len() + 5);
                    data.extend([1, image.x, image.y, image.width, image.height]);
                    data.extend(image.argb.iter().map(|p| *p as i32));
                    data
                }
                Some(RenderOutcome::Empty) => vec![2],
                _ => vec![0],
            };
            let array = env.new_int_array(data.len())?;
            array.set_region(env, 0, &data)?;
            Ok(array)
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
#[allow(clippy::too_many_arguments)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativePlayerSetSubtitleStyle<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    handle: jlong,
    font: JString<'caller>,
    size: jfloat,
    primary: jint,
    outline: jint,
    back: jint,
    bold: jboolean,
    outline_width: jfloat,
    shadow: jfloat,
    margin: jfloat,
    boxed: jboolean,
    line_spacing: jfloat,
) {
    unowned_env
        .with_env(|env| -> jni::errors::Result<_> {
            let mut style = SubtitleStyle {
                size: size as f64,
                primary: primary as u32,
                outline: outline as u32,
                back: back as u32,
                bold,
                outline_width: outline_width as f64,
                shadow: shadow as f64,
                margin: margin as f64,
                boxed,
                line_spacing: line_spacing as f64,
                ..SubtitleStyle::default()
            };
            if !font.as_raw().is_null() {
                style.font = font.try_to_string(env)?;
            }
            with_player(handle, |player| player.set_subtitle_style(style));
            Ok(())
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativePlayerAddSubtitleFont<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    handle: jlong,
    name: JString<'caller>,
    path: JString<'caller>,
) -> jboolean {
    unowned_env
        .with_env(|env| -> jni::errors::Result<_> {
            if name.as_raw().is_null() || path.as_raw().is_null() {
                return Ok(false);
            }
            let name = name.try_to_string(env)?;
            let path = path.try_to_string(env)?;
            let Ok(data) = std::fs::read(&path) else {
                return Ok(false);
            };
            if data.is_empty() || data.len() > MAX_USER_FONT_BYTES {
                return Ok(false);
            }
            with_player(handle, |player| player.add_subtitle_font(name, data));
            Ok(true)
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativePlayerSetTextSubtitles<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    handle: jlong,
    libass: jboolean,
) {
    unowned_env
        .with_env(|_env| -> jni::errors::Result<_> {
            with_player(handle, |player| player.set_text_subtitles(libass));
            Ok(())
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativeThumbnailerCreate<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    fd: jint,
) -> jlong {
    unowned_env
        .with_env(|_env| -> jni::errors::Result<_> {
            crate::init();
            if fd < 0 {
                return Ok(0);
            }
            let owned = unsafe { OwnedFd::from_raw_fd(fd) };
            match Thumbnailer::open(owned) {
                Ok(thumbnailer) => Ok(Box::into_raw(Box::new(thumbnailer)) as jlong),
                Err(error) => {
                    log::info!("seek previews are unavailable: {error}");
                    Ok(0)
                }
            }
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativeThumbnailerFrame<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    handle: jlong,
    position_ms: jlong,
    max_width: jint,
    max_height: jint,
) -> JIntArray<'caller> {
    unowned_env
        .with_env(|env| -> jni::errors::Result<_> {
            if handle == 0 {
                return Ok(JIntArray::default());
            }
            let thumbnailer = unsafe { &mut *(handle as *mut Thumbnailer) };
            let Some(thumbnail) = thumbnailer.frame(position_ms, max_width, max_height) else {
                return Ok(JIntArray::default());
            };
            let mut data = Vec::with_capacity(thumbnail.pixels.len() + 2);
            data.push(thumbnail.width);
            data.push(thumbnail.height);
            data.extend_from_slice(&thumbnail.pixels);
            let array = env.new_int_array(data.len())?;
            array.set_region(env, 0, &data)?;
            Ok(array)
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativeThumbnailerRelease<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    handle: jlong,
) {
    unowned_env
        .with_env(|_env| -> jni::errors::Result<_> {
            if handle != 0 {
                drop(unsafe { Box::from_raw(handle as *mut Thumbnailer) });
            }
            Ok(())
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativeFingerprinterCreate<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    fd: jint,
) -> jlong {
    unowned_env
        .with_env(|_env| -> jni::errors::Result<_> {
            crate::init();
            if fd < 0 {
                return Ok(0);
            }
            let owned = unsafe { OwnedFd::from_raw_fd(fd) };
            match Fingerprinter::open(owned) {
                Ok(fingerprinter) => Ok(Box::into_raw(Box::new(fingerprinter)) as jlong),
                Err(error) => {
                    log::info!("audio fingerprints are unavailable: {error}");
                    Ok(0)
                }
            }
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativeFingerprinterSeek<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    handle: jlong,
    position_ms: jlong,
) -> jlong {
    unowned_env
        .with_env(|_env| -> jni::errors::Result<_> {
            if handle == 0 {
                return Ok(-1);
            }
            let fingerprinter = unsafe { &mut *(handle as *mut Fingerprinter) };
            Ok(fingerprinter.seek(position_ms).unwrap_or(-1))
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativeFingerprinterRead<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    handle: jlong,
    duration_ms: jlong,
) -> JIntArray<'caller> {
    unowned_env
        .with_env(|env| -> jni::errors::Result<_> {
            if handle == 0 {
                return Ok(JIntArray::default());
            }
            let fingerprinter = unsafe { &mut *(handle as *mut Fingerprinter) };
            let data: Vec<i32> = fingerprinter.read(duration_ms).into_iter().map(|hash| hash as i32).collect();
            let array = env.new_int_array(data.len())?;
            array.set_region(env, 0, &data)?;
            Ok(array)
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativeFingerprinterRelease<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    handle: jlong,
) {
    unowned_env
        .with_env(|_env| -> jni::errors::Result<_> {
            if handle != 0 {
                drop(unsafe { Box::from_raw(handle as *mut Fingerprinter) });
            }
            Ok(())
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativeSharedRun<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    first: JIntArray<'caller>,
    second: JIntArray<'caller>,
) -> JIntArray<'caller> {
    unowned_env
        .with_env(|env| -> jni::errors::Result<_> {
            let mut first_values = vec![0i32; first.len(env)?];
            first.get_region(env, 0, &mut first_values)?;
            let mut second_values = vec![0i32; second.len(env)?];
            second.get_region(env, 0, &mut second_values)?;
            let first_hashes: Vec<u32> = first_values.into_iter().map(|value| value as u32).collect();
            let second_hashes: Vec<u32> = second_values.into_iter().map(|value| value as u32).collect();
            let Some(run) = shared_run(&first_hashes, &second_hashes) else {
                return Ok(JIntArray::default());
            };
            let data = [run.first_start_ms, run.first_end_ms, run.second_start_ms, run.second_end_ms].map(|value| value as i32);
            let array = env.new_int_array(data.len())?;
            array.set_region(env, 0, &data)?;
            Ok(array)
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativeSpeechListenerCreate<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    fd: jint,
    track: jint,
) -> jlong {
    unowned_env
        .with_env(|_env| -> jni::errors::Result<_> {
            crate::init();
            if fd < 0 {
                return Ok(0);
            }
            let owned = unsafe { OwnedFd::from_raw_fd(fd) };
            match SpeechListener::open(owned, usize::try_from(track).ok()) {
                Ok(listener) => Ok(Box::into_raw(Box::new(listener)) as jlong),
                Err(error) => {
                    log::info!("the audio cannot be matched to subtitles: {error}");
                    Ok(0)
                }
            }
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativeSpeechListenerListen<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    handle: jlong,
    position_ms: jlong,
) {
    unowned_env
        .with_env(|_env| -> jni::errors::Result<_> {
            if handle != 0 {
                let listener = unsafe { &mut *(handle as *mut SpeechListener) };
                listener.listen(position_ms);
            }
            Ok(())
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativeSpeechListenerAlign<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    handle: jlong,
    lines: JIntArray<'caller>,
) -> JIntArray<'caller> {
    unowned_env
        .with_env(|env| -> jni::errors::Result<_> {
            if handle == 0 {
                return Ok(JIntArray::default());
            }
            let mut values = vec![0i32; lines.len(env)?];
            lines.get_region(env, 0, &mut values)?;
            let lines: Vec<(i64, i64)> = values.chunks_exact(2).map(|line| (i64::from(line[0]), i64::from(line[1]))).collect();
            let listener = unsafe { &*(handle as *const SpeechListener) };
            let Some(alignment) = listener.align(&lines) else {
                return Ok(JIntArray::default());
            };
            let data = [alignment.offset_ms as i32, alignment.speed.0, alignment.speed.1];
            let array = env.new_int_array(data.len())?;
            array.set_region(env, 0, &data)?;
            Ok(array)
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativeSpeechListenerRelease<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    handle: jlong,
) {
    unowned_env
        .with_env(|_env| -> jni::errors::Result<_> {
            if handle != 0 {
                drop(unsafe { Box::from_raw(handle as *mut SpeechListener) });
            }
            Ok(())
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativeScriptReaderCreate<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    fd: jint,
    track: jint,
    position_ms: jlong,
) -> jlong {
    unowned_env
        .with_env(|_env| -> jni::errors::Result<_> {
            crate::init();
            if fd < 0 {
                return Ok(0);
            }
            let owned = unsafe { OwnedFd::from_raw_fd(fd) };
            let Ok(track) = usize::try_from(track) else {
                return Ok(0);
            };
            match ScriptReader::open(owned, track, position_ms) {
                Ok(reader) => Ok(Box::into_raw(Box::new(reader)) as jlong),
                Err(error) => {
                    log::info!("the subtitle lines cannot be listed: {error}");
                    Ok(0)
                }
            }
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativeScriptReaderRead<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    handle: jlong,
) -> JString<'caller> {
    unowned_env
        .with_env(|env| -> jni::errors::Result<_> {
            if handle == 0 {
                return Ok(JString::default());
            }
            let reader = unsafe { &*(handle as *const ScriptReader) };
            match reader.read().and_then(|batch| serde_json::to_string(&batch).ok()) {
                Some(json) => env.new_string(json),
                None => Ok(JString::default()),
            }
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativeScriptReaderStop<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    handle: jlong,
) {
    unowned_env
        .with_env(|_env| -> jni::errors::Result<_> {
            if handle != 0 {
                let reader = unsafe { &*(handle as *const ScriptReader) };
                reader.stop();
            }
            Ok(())
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_jhaiian_lucky_engine_LuckyEngine_nativeScriptReaderRelease<'caller>(
    mut unowned_env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    handle: jlong,
) {
    unowned_env
        .with_env(|_env| -> jni::errors::Result<_> {
            if handle != 0 {
                drop(unsafe { Box::from_raw(handle as *mut ScriptReader) });
            }
            Ok(())
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

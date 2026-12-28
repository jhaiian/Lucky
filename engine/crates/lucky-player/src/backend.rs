use std::ops::RangeInclusive;
use std::sync::Arc;
use std::thread;

use lucky_ffmpeg::{CodecParameters, DecodeStatus, Decoder, Packet, PictureSource, sys};

use crate::frame::FrameData;

const MAX_THREADS: i32 = 16;
const FULL_HD_PIXELS: usize = 1920 * 1088;
const QUAD_HD_PIXELS: usize = 2560 * 1440;
const DEMANDING_CATCH_UP: u8 = 3;
const PICTURE_BYTES_PER_PIXEL: usize = 3;
const PICTURE_MEMORY_SHARE: usize = 12;
const MAX_FRAMES_IN_FLIGHT: i32 = 24;
const READY_FRAMES: RangeInclusive<usize> = 4..=8;

pub enum BackendOutput {
    Frame { data: FrameData, pts_us: Option<i64>, duration_us: Option<i64>, sample_aspect: Option<(i32, i32)> },
    NeedsInput,
    Finished,
}

pub trait VideoBackend: Send {
    fn name(&self) -> String;
    fn hardware(&self) -> bool;
    fn send(&mut self, packet: Option<&Packet>) -> Result<bool, String>;
    fn receive(&mut self, wait: bool) -> Result<BackendOutput, String>;
    fn flush(&mut self);
    fn set_catch_up(&mut self, _level: u8) {}
    fn starting_catch_up(&self) -> u8 {
        0
    }
    fn ready_frames(&self) -> usize {
        *READY_FRAMES.start()
    }
}

pub struct VideoStreamInfo {
    pub params: CodecParameters,
    pub time_base: sys::AVRational,
    pub frame_rate: Option<f64>,
}

pub trait HardwareDecoderFactory: Send + 'static {
    fn create(&self, stream: &VideoStreamInfo) -> Option<Box<dyn VideoBackend>>;
}

pub fn cores() -> i32 {
    thread::available_parallelism().map(|n| n.get().min(MAX_THREADS as usize) as i32).unwrap_or(4)
}

fn physical_memory() -> usize {
    let (pages, page_size) = unsafe { (libc::sysconf(libc::_SC_PHYS_PAGES), libc::sysconf(libc::_SC_PAGESIZE)) };
    pages.max(0) as usize * page_size.max(0) as usize
}

fn pixels(params: &sys::AVCodecParameters) -> usize {
    params.width.max(1) as usize * params.height.max(1) as usize
}

fn is_hevc_above(params: &sys::AVCodecParameters, limit: usize) -> bool {
    params.codec_id == sys::AVCodecID::AV_CODEC_ID_HEVC && pixels(params) > limit
}

fn affordable_pictures(params: &sys::AVCodecParameters) -> usize {
    if cfg!(target_pointer_width = "32") {
        return 0;
    }
    physical_memory() / PICTURE_MEMORY_SHARE / (pixels(params) * PICTURE_BYTES_PER_PIXEL)
}

fn decoder_threads(params: &sys::AVCodecParameters, affordable: usize) -> i32 {
    let cores = cores();
    if !is_hevc_above(params, FULL_HD_PIXELS) {
        return cores;
    }
    (cores * 3).min(MAX_FRAMES_IN_FLIGHT).min(affordable as i32).max(cores)
}

pub struct SoftwareBackend {
    decoder: Decoder,
    ready_frames: usize,
    demanding: bool,
}

impl SoftwareBackend {
    pub fn open(stream: &VideoStreamInfo, pictures: Arc<PictureSource>) -> Result<Self, String> {
        let params = stream.params.raw();
        let affordable = affordable_pictures(params);
        let demanding = is_hevc_above(params, QUAD_HD_PIXELS);
        let ready_frames = (affordable / 3).clamp(*READY_FRAMES.start(), *READY_FRAMES.end());
        Decoder::open_with_pictures(stream.params.as_ptr(), stream.time_base, decoder_threads(params, affordable), pictures)
            .map(|decoder| Self { decoder, ready_frames, demanding })
            .map_err(|error| error.to_string())
    }

    fn rescale(&self, value: i64) -> i64 {
        let tb = self.decoder.time_base();
        if tb.den == 0 {
            return 0;
        }
        (value as i128 * tb.num as i128 * 1_000_000 / tb.den as i128) as i64
    }
}

impl VideoBackend for SoftwareBackend {
    fn name(&self) -> String {
        self.decoder.name().to_string()
    }

    fn hardware(&self) -> bool {
        false
    }

    fn send(&mut self, packet: Option<&Packet>) -> Result<bool, String> {
        self.decoder.send(packet).map_err(|error| error.to_string())
    }

    fn receive(&mut self, _wait: bool) -> Result<BackendOutput, String> {
        match self.decoder.receive().map_err(|error| error.to_string())? {
            DecodeStatus::Frame(frame) => {
                let pts_us = frame.timestamp().map(|ts| self.rescale(ts));
                let duration_us = Some(frame.duration()).filter(|d| *d > 0).map(|d| self.rescale(d));
                let raw = frame.raw();
                let sample_aspect = (raw.sample_aspect_ratio.num > 0 && raw.sample_aspect_ratio.den > 0)
                    .then_some((raw.sample_aspect_ratio.num, raw.sample_aspect_ratio.den));
                Ok(BackendOutput::Frame { data: FrameData::Software(frame), pts_us, duration_us, sample_aspect })
            }
            DecodeStatus::NeedsInput => Ok(BackendOutput::NeedsInput),
            DecodeStatus::Finished => Ok(BackendOutput::Finished),
        }
    }

    fn flush(&mut self) {
        self.decoder.flush();
    }

    fn ready_frames(&self) -> usize {
        self.ready_frames
    }

    fn starting_catch_up(&self) -> u8 {
        if self.demanding { DEMANDING_CATCH_UP } else { 0 }
    }

    fn set_catch_up(&mut self, level: u8) {
        let context = self.decoder.as_ptr();
        if context.is_null() {
            return;
        }
        unsafe {
            (*context).skip_loop_filter = match level {
                0 => sys::AVDiscard::AVDISCARD_DEFAULT,
                1 => sys::AVDiscard::AVDISCARD_NONREF,
                _ => sys::AVDiscard::AVDISCARD_ALL,
            };
            let shortcuts = sys::AV_CODEC_FLAG2_FAST as i32;
            if level >= 3 {
                (*context).flags2 |= shortcuts;
            } else {
                (*context).flags2 &= !shortcuts;
            }
            (*context).skip_frame = if level >= 4 { sys::AVDiscard::AVDISCARD_NONREF } else { sys::AVDiscard::AVDISCARD_DEFAULT };
        }
    }
}

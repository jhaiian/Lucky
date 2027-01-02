use std::os::fd::OwnedFd;
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{Arc, Mutex};
use std::time::{Duration, Instant};

use lucky_ffmpeg::{CodecParameters, DecodedSubtitle, Input, Packet, SubtitleContent, SubtitleDecoder, sys};
use serde::Serialize;

const LEAD_US: i64 = 10_000_000;
const BATCH_TIME: Duration = Duration::from_millis(250);
const DRAWN_TAGS: [&str; 4] = ["\\p1", "\\p2", "\\p3", "\\p4"];
const PLACED_TAGS: [&str; 2] = ["\\pos(", "\\move("];

#[derive(Debug, Clone, PartialEq, Eq, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct ScriptLine {
    pub start_ms: i64,
    pub end_ms: Option<i64>,
    pub text: String,
    pub placed: bool,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct ScriptBatch {
    pub lines: Vec<ScriptLine>,
    pub progress: f64,
}

pub struct ScriptReader {
    stopped: Arc<AtomicBool>,
    scan: Mutex<Scan>,
}

#[derive(Clone, Copy, PartialEq, Eq)]
enum Pass {
    Ahead,
    Behind,
    Done,
}

struct Scan {
    input: Input,
    decoder: SubtitleDecoder,
    packet: Packet,
    stream: usize,
    styled: bool,
    pass: Pass,
    from_us: i64,
    here_us: i64,
    first_us: Option<i64>,
}

impl ScriptReader {
    pub fn open(fd: OwnedFd, stream: usize, position_ms: i64) -> Result<Self, String> {
        let mut input = Input::open_fd(fd).map_err(|error| error.to_string())?;
        if !input.seekable() {
            return Err("the media cannot be seeked".into());
        }
        let info = input.stream(stream).filter(|info| !info.is_null()).ok_or_else(|| "no such subtitle track".to_string())?;
        let info = unsafe { &*info };
        if info.codecpar.is_null() || unsafe { (*info.codecpar).codec_type } != sys::AVMediaType::AVMEDIA_TYPE_SUBTITLE {
            return Err("no such subtitle track".into());
        }
        let codec = unsafe { (*info.codecpar).codec_id };
        let decoder = CodecParameters::copy_from(info.codecpar)
            .and_then(|params| SubtitleDecoder::open(&params, info.time_base))
            .map_err(|error| error.to_string())?;
        if !decoder.is_text() {
            return Err("the subtitles are pictures".into());
        }
        let stopped = Arc::new(AtomicBool::new(false));
        let abort = stopped.clone();
        input.set_abort_check(Some(Box::new(move || abort.load(Ordering::Acquire))));
        let mut scan = Scan {
            input,
            decoder,
            packet: Packet::new().map_err(|error| error.to_string())?,
            stream,
            styled: codec == sys::AVCodecID::AV_CODEC_ID_ASS || codec == sys::AVCodecID::AV_CODEC_ID_SSA,
            pass: Pass::Ahead,
            from_us: 0,
            here_us: 0,
            first_us: None,
        };
        let from_us = position_ms.saturating_mul(1000).saturating_sub(LEAD_US).max(0);
        if scan.move_to(from_us) {
            scan.from_us = from_us;
        }
        Ok(Self { stopped, scan: Mutex::new(scan) })
    }

    pub fn read(&self) -> Option<ScriptBatch> {
        self.scan.lock().unwrap_or_else(|e| e.into_inner()).read()
    }

    pub fn stop(&self) {
        self.stopped.store(true, Ordering::Release);
    }
}

impl Scan {
    fn move_to(&mut self, target_us: i64) -> bool {
        let all: Vec<usize> = (0..self.input.streams().len()).collect();
        self.input.keep_only_streams(&all);
        let moved = self.input.seek(target_us).is_ok();
        self.input.keep_only_streams(&[self.stream]);
        self.decoder.flush();
        self.here_us = target_us;
        moved
    }

    fn read(&mut self) -> Option<ScriptBatch> {
        if self.pass == Pass::Done {
            return None;
        }
        let started = Instant::now();
        let offset_us = self.input.start_time_us();
        let mut lines = Vec::new();
        while self.pass != Pass::Done && started.elapsed() < BATCH_TIME {
            match self.input.read(&mut self.packet) {
                Ok(()) => {}
                Err(error) if error.is_again() => continue,
                Err(_) => {
                    self.pass = self.after_end();
                    continue;
                }
            }
            if self.packet.stream_index() as usize != self.stream {
                continue;
            }
            let Some(decoded) = self.decoder.decode(&self.packet) else {
                continue;
            };
            self.here_us = decoded.start_us - offset_us;
            match self.pass {
                Pass::Ahead => {
                    self.first_us.get_or_insert(decoded.start_us);
                }
                _ if self.first_us.is_some_and(|first_us| decoded.start_us >= first_us) => {
                    self.pass = Pass::Done;
                    continue;
                }
                _ => {}
            }
            lines.extend(script_line(&decoded, offset_us, self.styled));
        }
        Some(ScriptBatch { lines, progress: self.progress() })
    }

    fn after_end(&mut self) -> Pass {
        if self.pass == Pass::Ahead && self.from_us > 0 && self.move_to(0) { Pass::Behind } else { Pass::Done }
    }

    fn progress(&self) -> f64 {
        let Some(duration_us) = self.input.duration_us() else {
            return 0.0;
        };
        let covered_us = match self.pass {
            Pass::Ahead => self.here_us - self.from_us,
            Pass::Behind => duration_us - self.from_us + self.here_us,
            Pass::Done => duration_us,
        };
        (covered_us as f64 / duration_us as f64).clamp(0.0, 1.0)
    }
}

pub fn script_line(decoded: &DecodedSubtitle, offset_us: i64, styled: bool) -> Option<ScriptLine> {
    let SubtitleContent::Text(raw) = &decoded.content else {
        return None;
    };
    if styled && DRAWN_TAGS.iter().any(|tag| raw.contains(tag)) {
        return None;
    }
    let text = readable(raw);
    if text.is_empty() {
        return None;
    }
    Some(ScriptLine {
        start_ms: (decoded.start_us - offset_us) / 1000,
        end_ms: decoded.end_us.filter(|end_us| *end_us > decoded.start_us).map(|end_us| (end_us - offset_us) / 1000),
        text,
        placed: styled && PLACED_TAGS.iter().any(|tag| raw.contains(tag)),
    })
}

pub fn without_tags(text: &str) -> String {
    let mut tagged = false;
    text.chars()
        .filter(|&letter| {
            let shown = !tagged && letter != '{';
            tagged = letter == '{' || (tagged && letter != '}');
            shown
        })
        .collect()
}

fn readable(raw: &str) -> String {
    let spaced = without_tags(raw).replace("\\h", " ").replace("\\N", "\n").replace("\\n", "\n");
    spaced.lines().map(str::trim).filter(|row| !row.is_empty()).collect::<Vec<_>>().join("\n")
}

#[cfg(test)]
mod tests {
    use super::{readable, script_line};
    use lucky_ffmpeg::{DecodedSubtitle, SubtitleContent};

    fn decoded(text: &str) -> DecodedSubtitle {
        DecodedSubtitle { start_us: 3_000_000, end_us: Some(5_500_000), content: SubtitleContent::Text(text.into()), ass_events: Vec::new() }
    }

    #[test]
    fn strips_tags_and_keeps_the_rows() {
        assert_eq!(readable("{\\i1}Where are you?{\\i0}\\NOver\\hhere."), "Where are you?\nOver here.");
        assert_eq!(readable("{\\an8}\\N  \\N"), "");
    }

    #[test]
    fn lines_follow_the_start_of_the_media() {
        let line = script_line(&decoded("Hello"), 1_000_000, false).unwrap();
        assert_eq!((line.start_ms, line.end_ms), (2_000, Some(4_500)));
    }

    #[test]
    fn only_styled_subtitles_have_signs_and_drawings() {
        assert!(script_line(&decoded("{\\pos(320,40)}Bakery"), 0, true).unwrap().placed);
        assert!(!script_line(&decoded("{\\pos(320,40)}Bakery"), 0, false).unwrap().placed);
        assert_eq!(script_line(&decoded("{\\p1}m 0 0 l 10 10"), 0, true), None);
    }
}

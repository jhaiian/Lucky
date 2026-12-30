use std::collections::VecDeque;
use std::f32::consts::PI;
use std::os::fd::OwnedFd;

use lucky_ffmpeg::{ChannelLayout, DecodeStatus, Decoder, Frame, Input, Packet, Resampler, sys};

use crate::audio::rescale_us;

const SAMPLE_RATE: i32 = 5_512;
const WINDOW: usize = 2_048;
const HOP: usize = 256;
const SPAN: usize = 4;
const BANDS: usize = 33;
const LOW_HZ: f32 = 300.0;
const HIGH_HZ: f32 = 2_000.0;
const QUIET_POWER: f32 = 1e-6;
const ENERGY_FLOOR: f32 = 1e-6;
const QUIET: u32 = 0;
const MAX_READ_BYTES: u64 = 1024 * 1024 * 1024;

const BLOCK: usize = 8;
const QUIET_ERRORS: u32 = 16;
const MATCH_ERRORS: i32 = 90;
const MAX_MEAN_ERRORS: i32 = 64;
const MAX_DROP: i32 = 512;
const MIN_RUN_MS: i64 = 15_000;
const MAX_RUN_MS: i64 = 150_000;

type Bands = [f32; BANDS];

struct Spectrum {
    window: Vec<f32>,
    cosines: Vec<f32>,
    sines: Vec<f32>,
    order: Vec<usize>,
    edges: [usize; BANDS + 1],
    real: Vec<f32>,
    imaginary: Vec<f32>,
}

impl Spectrum {
    fn new() -> Self {
        let turn = 2.0 * PI / WINDOW as f32;
        let shift = usize::BITS - WINDOW.trailing_zeros();
        Self {
            window: (0..WINDOW).map(|i| 0.5 - 0.5 * (turn * i as f32).cos()).collect(),
            cosines: (0..WINDOW / 2).map(|i| (turn * i as f32).cos()).collect(),
            sines: (0..WINDOW / 2).map(|i| -(turn * i as f32).sin()).collect(),
            order: (0..WINDOW).map(|i| i.reverse_bits() >> shift).collect(),
            edges: std::array::from_fn(|edge| {
                let hz = LOW_HZ * (HIGH_HZ / LOW_HZ).powf(edge as f32 / BANDS as f32);
                (hz * WINDOW as f32 / SAMPLE_RATE as f32).round() as usize
            }),
            real: vec![0.0; WINDOW],
            imaginary: vec![0.0; WINDOW],
        }
    }

    fn bands(&mut self, samples: &[f32]) -> Option<Bands> {
        let power = samples.iter().map(|sample| sample * sample).sum::<f32>() / WINDOW as f32;
        if power < QUIET_POWER {
            return None;
        }
        for (slot, &source) in self.order.iter().enumerate() {
            self.real[slot] = samples[source] * self.window[source];
        }
        self.imaginary.fill(0.0);
        self.transform();
        Some(std::array::from_fn(|band| {
            let energy: f32 =
                (self.edges[band]..self.edges[band + 1]).map(|bin| self.real[bin].powi(2) + self.imaginary[bin].powi(2)).sum();
            (energy + ENERGY_FLOOR).ln()
        }))
    }

    fn transform(&mut self) {
        let mut half = 1;
        while half < WINDOW {
            let stride = WINDOW / (half * 2);
            for start in (0..WINDOW).step_by(half * 2) {
                for offset in 0..half {
                    let (cosine, sine) = (self.cosines[offset * stride], self.sines[offset * stride]);
                    let (upper, lower) = (start + offset, start + offset + half);
                    let real = self.real[lower] * cosine - self.imaginary[lower] * sine;
                    let imaginary = self.real[lower] * sine + self.imaginary[lower] * cosine;
                    self.real[lower] = self.real[upper] - real;
                    self.imaginary[lower] = self.imaginary[upper] - imaginary;
                    self.real[upper] += real;
                    self.imaginary[upper] += imaginary;
                }
            }
            half *= 2;
        }
    }
}

struct Hasher {
    spectrum: Spectrum,
    samples: Vec<f32>,
    recent: VecDeque<Option<Bands>>,
}

impl Hasher {
    fn new() -> Self {
        Self { spectrum: Spectrum::new(), samples: Vec::new(), recent: VecDeque::new() }
    }

    fn reset(&mut self) {
        self.samples.clear();
        self.recent.clear();
    }

    fn drain(&mut self, hashes: &mut Vec<u32>) {
        let mut start = 0;
        while start + WINDOW <= self.samples.len() {
            let later = self.spectrum.bands(&self.samples[start..start + WINDOW]);
            start += HOP;
            self.recent.push_back(later);
            if self.recent.len() > SPAN {
                let earlier = self.recent.pop_front().flatten();
                hashes.push(hash(earlier, later));
            }
        }
        self.samples.drain(..start);
    }
}

fn hash(earlier: Option<Bands>, later: Option<Bands>) -> u32 {
    let (Some(earlier), Some(later)) = (earlier, later) else {
        return QUIET;
    };
    let mut bits = 0u32;
    for band in 0..BANDS - 1 {
        let change = (later[band] - later[band + 1]) - (earlier[band] - earlier[band + 1]);
        bits |= u32::from(change > 0.0) << band;
    }
    bits.max(1)
}

pub struct Fingerprinter {
    input: Input,
    decoder: Decoder,
    resampler: Resampler,
    hasher: Hasher,
    packet: Packet,
    audio: usize,
    seek_streams: Vec<usize>,
    time_base: sys::AVRational,
}

impl Fingerprinter {
    pub fn open(fd: OwnedFd) -> Result<Self, String> {
        let input = Input::open_fd(fd).map_err(|error| error.to_string())?;
        if !input.seekable() {
            return Err("the media cannot be seeked".into());
        }
        let audio = input.best_stream(sys::AVMediaType::AVMEDIA_TYPE_AUDIO).ok_or_else(|| "no audio stream".to_string())?;
        let stream = input.stream(audio).ok_or_else(|| "no audio stream".to_string())?;
        let time_base = unsafe { (*stream).time_base };
        let decoder = Decoder::open(stream, 1).map_err(|error| error.to_string())?;
        let packet = Packet::new().map_err(|error| error.to_string())?;
        let mut seek_streams = vec![audio];
        seek_streams.extend(input.best_stream(sys::AVMediaType::AVMEDIA_TYPE_VIDEO));
        Ok(Self {
            input,
            decoder,
            resampler: Resampler::new(SAMPLE_RATE, ChannelLayout::MONO),
            hasher: Hasher::new(),
            packet,
            audio,
            seek_streams,
            time_base,
        })
    }

    pub fn seek(&mut self, position_ms: i64) -> Option<i64> {
        self.input.set_read_budget(Some(MAX_READ_BYTES));
        self.input.keep_only_streams(&self.seek_streams);
        let moved = self.input.seek(position_ms.max(0).saturating_mul(1000)).is_ok();
        if !moved && position_ms > 0 {
            return None;
        }
        self.input.keep_only_streams(&[self.audio]);
        self.decoder.flush();
        self.resampler.reset();
        self.hasher.reset();
        let first = self.next_frame()?;
        let started_ms = match first.timestamp() {
            Some(timestamp) => (rescale_us(timestamp, self.time_base) - self.input.start_time_us()) / 1000,
            None => position_ms,
        };
        self.append(&first);
        Some(started_ms.max(0))
    }

    pub fn read(&mut self, duration_ms: i64) -> Vec<u32> {
        let wanted = (duration_ms.max(0) * SAMPLE_RATE as i64 / 1000) as usize;
        let mut taken = 0;
        let mut hashes = Vec::new();
        while taken < wanted {
            let Some(frame) = self.next_frame() else {
                break;
            };
            taken += self.append(&frame);
            self.hasher.drain(&mut hashes);
        }
        hashes
    }

    fn append(&mut self, frame: &Frame) -> usize {
        match self.resampler.convert(frame, &mut self.hasher.samples) {
            Ok(count) => count,
            Err(error) => {
                log::debug!("skipped audio while fingerprinting: {error}");
                0
            }
        }
    }

    fn next_frame(&mut self) -> Option<Frame> {
        loop {
            match self.decoder.receive() {
                Ok(DecodeStatus::Frame(frame)) => return Some(frame),
                Ok(DecodeStatus::Finished) => return None,
                Ok(DecodeStatus::NeedsInput) => {}
                Err(error) => log::debug!("skipped audio while fingerprinting: {error}"),
            }
            loop {
                self.input.read(&mut self.packet).ok()?;
                if self.packet.stream_index() as usize == self.audio {
                    break;
                }
            }
            if let Err(error) = self.decoder.send(Some(&self.packet)) {
                log::debug!("skipped audio while fingerprinting: {error}");
            }
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct SharedRun {
    pub first_start_ms: i64,
    pub first_end_ms: i64,
    pub second_start_ms: i64,
    pub second_end_ms: i64,
}

#[derive(Default)]
struct Run {
    score: i32,
    first: usize,
    second: usize,
    blocks: usize,
}

fn to_ms(samples: usize) -> i64 {
    samples as i64 * 1000 / SAMPLE_RATE as i64
}

fn errors(first: &[u32], second: &[u32]) -> i32 {
    let total: u32 = first
        .iter()
        .zip(second)
        .map(|(&a, &b)| if a == QUIET || b == QUIET { QUIET_ERRORS } else { (a ^ b).count_ones() })
        .sum();
    total as i32
}

fn improve(best: &mut Run, first: &[u32], second: &[u32], first_offset: usize, second_offset: usize) {
    let blocks = first[first_offset..].chunks_exact(BLOCK).zip(second[second_offset..].chunks_exact(BLOCK));
    let mut score = 0;
    let mut peak = 0;
    let mut start = 0;
    for (index, (a, b)) in blocks.enumerate() {
        score += MATCH_ERRORS - errors(a, b);
        if score > peak {
            peak = score;
            if peak > best.score {
                *best = Run {
                    score: peak,
                    first: first_offset + start * BLOCK,
                    second: second_offset + start * BLOCK,
                    blocks: index + 1 - start,
                };
            }
        } else if score <= 0 || peak - score > MAX_DROP {
            score = 0;
            peak = 0;
            start = index + 1;
        }
    }
}

pub fn shared_run(first: &[u32], second: &[u32]) -> Option<SharedRun> {
    let shortest = (MIN_RUN_MS * SAMPLE_RATE as i64 / 1000) as usize / HOP;
    if first.len() < shortest || second.len() < shortest {
        return None;
    }
    let mut best = Run::default();
    for offset in 0..=first.len() - shortest {
        improve(&mut best, first, second, offset, 0);
    }
    for offset in 1..=second.len() - shortest {
        improve(&mut best, first, second, 0, offset);
    }
    let length_ms = to_ms(best.blocks * BLOCK * HOP);
    let clean = best.score >= (MATCH_ERRORS - MAX_MEAN_ERRORS) * best.blocks as i32;
    if !clean || !(MIN_RUN_MS..=MAX_RUN_MS).contains(&length_ms) {
        return None;
    }
    let center = (SPAN * HOP + WINDOW) / 2;
    let first_start_ms = to_ms(best.first * HOP + center);
    let second_start_ms = to_ms(best.second * HOP + center);
    Some(SharedRun {
        first_start_ms,
        first_end_ms: first_start_ms + length_ms,
        second_start_ms,
        second_end_ms: second_start_ms + length_ms,
    })
}

#[cfg(test)]
mod tests {
    use super::*;

    fn noise(seed: u32, length: usize) -> Vec<u32> {
        let mut state = seed;
        (0..length)
            .map(|_| {
                state ^= state << 13;
                state ^= state >> 17;
                state ^= state << 5;
                state.max(1)
            })
            .collect()
    }

    fn episode(seed: u32, before: usize, theme: &[u32], after: usize) -> Vec<u32> {
        [noise(seed, before), theme.to_vec(), noise(seed + 1, after)].concat()
    }

    #[test]
    fn a_shared_theme_is_found_at_different_positions() {
        let theme = noise(77, 1_600);
        let first = episode(11, 400, &theme, 3_000);
        let second = episode(21, 1_300, &theme, 2_000);
        let run = shared_run(&first, &second).expect("the theme should be found");
        assert!((run.first_end_ms - run.first_start_ms - to_ms(1_600 * HOP)).abs() < 1_000);
        assert!((run.second_start_ms - run.first_start_ms - to_ms(900 * HOP)).abs() < 1_000);
    }

    #[test]
    fn unrelated_and_quiet_audio_never_matches() {
        assert_eq!(shared_run(&noise(1, 4_000), &noise(2, 4_000)), None);
        assert_eq!(shared_run(&[QUIET; 4_000], &[QUIET; 4_000]), None);
    }

    #[test]
    fn two_copies_of_one_episode_are_not_an_intro() {
        let whole = noise(5, 6_000);
        assert_eq!(shared_run(&whole, &whole), None);
    }

    #[test]
    fn a_steady_tone_lands_in_its_own_band() {
        let mut spectrum = Spectrum::new();
        let tone: Vec<f32> = (0..WINDOW).map(|i| (2.0 * PI * 1_000.0 * i as f32 / SAMPLE_RATE as f32).sin() * 0.5).collect();
        let bands = spectrum.bands(&tone).expect("the tone is loud enough");
        let loudest = (0..BANDS).max_by(|a, b| bands[*a].total_cmp(&bands[*b])).unwrap_or_default();
        let bin = (1_000.0 * WINDOW as f32 / SAMPLE_RATE as f32).round() as usize;
        assert!((spectrum.edges[loudest]..spectrum.edges[loudest + 1]).contains(&bin));
    }
}

use std::os::fd::OwnedFd;

use crate::audio_reader::AudioReader;
use crate::spectrum::{Spectrum, band_edges};

const SAMPLE_RATE: i32 = 8_000;
const WINDOW: usize = 512;
const HOP: usize = 160;
const BANDS: usize = 12;
const LOW_HZ: f32 = 200.0;
const HIGH_HZ: f32 = 3_400.0;
const ENERGY_FLOOR: f32 = 1e-7;
const SYLLABLE_REACH: usize = 2;
const WORD_REACH: usize = 12;
const PHRASE_REACH: usize = 25;
const SCENE_REACH: usize = 250;

const CLIP_MS: i64 = 60_000;
const FRAME_MS: i64 = 100;
const HOPS_PER_FRAME: usize = 5;
const MIN_CLIP_FRAMES: usize = 100;
const MIN_CLIPS: usize = 6;
const MIN_LINES: usize = 20;
const LOUDNESS_WEIGHT: f32 = 0.6;
const ACTIVITY_LIMIT: f32 = 2.5;
const LEVEL_FLOOR: f32 = 1e-6;

const MAX_SHIFT: usize = 1_200;
const SPEEDS: [(i32, i32); 7] = [(1, 1), (1_001, 1_000), (1_000, 1_001), (25, 24), (24, 25), (1_001, 960), (960, 1_001)];
const MIN_VARIANCE: f64 = 0.02;
const PEAK_REACH: f64 = 50.0;
const TWIN_REACH: f64 = 15.0;
const TWIN_SHARE: f32 = 0.92;
const CLEAR_MARGIN: f32 = 2.5;
const MIN_SPOKEN_FRAMES: f64 = 10.0;

pub type Line = (i64, i64);

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct Alignment {
    pub offset_ms: i64,
    pub speed: (i32, i32),
}

struct Clip {
    first: usize,
    syllables: Vec<f32>,
    loudness: Vec<f32>,
}

struct Activity {
    first: usize,
    frames: Vec<f32>,
}

pub struct SpeechListener {
    reader: AudioReader,
    spectrum: Spectrum,
    edges: [usize; BANDS + 1],
    samples: Vec<f32>,
    clips: Vec<Clip>,
}

impl SpeechListener {
    pub fn open(fd: OwnedFd, track: Option<usize>) -> Result<Self, String> {
        Ok(Self {
            reader: AudioReader::open(fd, track, SAMPLE_RATE)?,
            spectrum: Spectrum::new(WINDOW),
            edges: band_edges(LOW_HZ, HIGH_HZ, WINDOW, SAMPLE_RATE),
            samples: Vec::new(),
            clips: Vec::new(),
        })
    }

    pub fn listen(&mut self, position_ms: i64) {
        let Some(started_ms) = self.reader.seek(position_ms, &mut self.samples) else {
            return;
        };
        let wanted = (CLIP_MS * SAMPLE_RATE as i64 / 1000) as usize;
        while self.samples.len() < wanted {
            if self.reader.read(&mut self.samples).is_none() {
                break;
            }
        }
        let early_ms = (-started_ms).rem_euclid(FRAME_MS);
        let early = (early_ms * SAMPLE_RATE as i64 / 1000) as usize;
        let samples = self.samples.get(early..).unwrap_or_default();
        let frames = samples.len().saturating_sub(WINDOW - HOP) / HOP / HOPS_PER_FRAME;
        if frames < MIN_CLIP_FRAMES {
            return;
        }
        let mut levels: [Vec<f32>; BANDS] = std::array::from_fn(|_| Vec::with_capacity(frames * HOPS_PER_FRAME));
        for hop in 0..frames * HOPS_PER_FRAME {
            self.spectrum.load(&samples[hop * HOP..hop * HOP + WINDOW]);
            for (band, level) in levels.iter_mut().enumerate() {
                level.push((self.spectrum.energy(self.edges[band]..self.edges[band + 1]) + ENERGY_FLOOR).ln());
            }
        }
        self.clips.push(clip_from(((started_ms + early_ms) / FRAME_MS) as usize, &levels));
    }

    pub fn align(&self, lines: &[Line]) -> Option<Alignment> {
        align(&self.clips, lines)
    }
}

fn clip_from(first: usize, levels: &[Vec<f32>; BANDS]) -> Clip {
    let hops = levels[0].len();
    let mut changes = vec![0.0f32; hops];
    let mut loudness = vec![0.0f32; hops];
    for level in levels {
        let quick = smoothed(level, SYLLABLE_REACH);
        let slow = smoothed(level, WORD_REACH);
        for (hop, value) in level.iter().enumerate() {
            changes[hop] += (quick[hop] - slow[hop]).powi(2) / BANDS as f32;
            loudness[hop] += value / BANDS as f32;
        }
    }
    let syllables: Vec<f32> = smoothed(&changes, PHRASE_REACH).into_iter().map(f32::sqrt).collect();
    Clip { first, syllables: centered(&syllables), loudness: centered(&loudness) }
}

fn sums(values: impl Iterator<Item = f64>) -> Vec<f64> {
    let mut total = 0.0;
    let mut sums = vec![total];
    for value in values {
        total += value;
        sums.push(total);
    }
    sums
}

fn smoothed(values: &[f32], reach: usize) -> Vec<f32> {
    let sums = sums(values.iter().map(|&value| f64::from(value)));
    (0..values.len())
        .map(|index| {
            let from = index.saturating_sub(reach);
            let to = (index + reach + 1).min(values.len());
            ((sums[to] - sums[from]) / (to - from) as f64) as f32
        })
        .collect()
}

fn centered(values: &[f32]) -> Vec<f32> {
    values.iter().zip(smoothed(values, SCENE_REACH)).map(|(value, around)| value - around).collect()
}

fn level<'a>(values: impl Iterator<Item = &'a f32>) -> f32 {
    let (count, power) = values.fold((0usize, 0.0f64), |(count, power), &value| (count + 1, power + f64::from(value).powi(2)));
    ((power / count.max(1) as f64).sqrt() as f32).max(LEVEL_FLOOR)
}

fn activity(clips: &[Clip]) -> Vec<Activity> {
    let syllable_level = level(clips.iter().flat_map(|clip| &clip.syllables));
    let loudness_level = level(clips.iter().flat_map(|clip| &clip.loudness));
    let mut heard: Vec<Activity> = clips
        .iter()
        .map(|clip| {
            let hops: Vec<f32> = clip
                .syllables
                .iter()
                .zip(&clip.loudness)
                .map(|(syllable, loud)| {
                    let syllable = (syllable / syllable_level).clamp(-ACTIVITY_LIMIT, ACTIVITY_LIMIT);
                    let loud = (loud / loudness_level).clamp(-ACTIVITY_LIMIT, ACTIVITY_LIMIT);
                    syllable + LOUDNESS_WEIGHT * loud
                })
                .collect();
            let frames = hops.chunks_exact(HOPS_PER_FRAME).map(|frame| frame.iter().sum::<f32>() / HOPS_PER_FRAME as f32).collect();
            Activity { first: clip.first, frames }
        })
        .collect();
    let count: usize = heard.iter().map(|part| part.frames.len()).sum();
    let mean = heard.iter().flat_map(|part| &part.frames).sum::<f32>() / count.max(1) as f32;
    heard.iter_mut().flat_map(|part| &mut part.frames).for_each(|value| *value -= mean);
    let spread = level(heard.iter().flat_map(|part| &part.frames));
    heard.iter_mut().flat_map(|part| &mut part.frames).for_each(|value| *value /= spread);
    heard
}

fn coverage(lines: &[Line], speed: f64, length: usize) -> Vec<f32> {
    let mut changes = vec![0.0f64; length + 2];
    for &(start_ms, end_ms) in lines {
        for (time_ms, change) in [(start_ms, 1.0), (end_ms, -1.0)] {
            let at = (MAX_SHIFT as f64 + time_ms as f64 * speed / FRAME_MS as f64).clamp(0.0, length as f64);
            let frame = at as usize;
            let part = at - frame as f64;
            changes[frame] += change * (1.0 - part);
            changes[frame + 1] += change * part;
        }
    }
    let mut total = 0.0f64;
    changes[..length]
        .iter()
        .map(|change| {
            total += change;
            total.clamp(0.0, 1.0) as f32
        })
        .collect()
}

fn product(first: &[f32], second: &[f32]) -> f32 {
    const LANES: usize = 8;
    let mut totals = [0.0f32; LANES];
    let (first_lanes, second_lanes) = (first.chunks_exact(LANES), second.chunks_exact(LANES));
    let rest: f32 = first_lanes.remainder().iter().zip(second_lanes.remainder()).map(|(a, b)| a * b).sum();
    for (a, b) in first_lanes.zip(second_lanes) {
        for (total, (a, b)) in totals.iter_mut().zip(a.iter().zip(b)) {
            *total += a * b;
        }
    }
    totals.iter().sum::<f32>() + rest
}

fn scores(heard: &[Activity], covered: &[f32]) -> Vec<f32> {
    let count = heard.iter().map(|part| part.frames.len()).sum::<usize>().max(1) as f64;
    let shares = sums(covered.iter().map(|&share| f64::from(share)));
    let squares = sums(covered.iter().map(|&share| f64::from(share).powi(2)));
    (0..=2 * MAX_SHIFT)
        .map(|shift| {
            let (mut agreement, mut share, mut square) = (0.0f64, 0.0f64, 0.0f64);
            for part in heard {
                let from = part.first + 2 * MAX_SHIFT - shift;
                let to = from + part.frames.len();
                agreement += f64::from(product(&part.frames, &covered[from..to]));
                share += shares[to] - shares[from];
                square += squares[to] - squares[from];
            }
            let variance = (square / count - (share / count).powi(2)).max(MIN_VARIANCE);
            (agreement / count / variance.sqrt()) as f32
        })
        .collect()
}

fn offset_of(shift: usize) -> f64 {
    shift as f64 - MAX_SHIFT as f64
}

fn best_of(scores: impl Iterator<Item = (usize, f32)>) -> Option<(usize, f32)> {
    scores.max_by(|a, b| a.1.total_cmp(&b.1))
}

fn align(clips: &[Clip], lines: &[Line]) -> Option<Alignment> {
    if clips.len() < MIN_CLIPS || lines.len() < MIN_LINES {
        return None;
    }
    let heard = activity(clips);
    let begin = heard.iter().map(|part| part.first).min()?;
    let end = heard.iter().map(|part| part.first + part.frames.len()).max()?;
    let speeds = SPEEDS.map(|(numerator, denominator)| f64::from(numerator) / f64::from(denominator));
    let covered = speeds.map(|speed| coverage(lines, speed, end + 2 * MAX_SHIFT));
    let tables = covered.each_ref().map(|covered| scores(&heard, covered));

    let (mut chosen, mut shift, score) = tables
        .iter()
        .enumerate()
        .filter_map(|(index, table)| best_of(table.iter().copied().enumerate()).map(|(shift, score)| (index, shift, score)))
        .max_by(|a, b| a.2.total_cmp(&b.2))?;
    let speed = speeds[chosen];
    let middle = ((begin + end) as f64 / 2.0 - offset_of(shift)) / speed;
    let twin = |other: usize| offset_of(shift) + (speed - speeds[other]) * middle;
    let twins: [f64; SPEEDS.len()] = std::array::from_fn(twin);

    let rivals: Vec<f32> = tables
        .iter()
        .zip(twins)
        .flat_map(|(table, twin)| table.iter().enumerate().filter(move |(shift, _)| (offset_of(*shift) - twin).abs() > PEAK_REACH))
        .map(|(_, score)| *score)
        .collect();
    let mean = rivals.iter().sum::<f32>() / rivals.len().max(1) as f32;
    let spread = level(rivals.iter().map(|rival| rival - mean).collect::<Vec<_>>().iter());
    let strongest = rivals.iter().copied().fold(f32::MIN, f32::max);
    if score < strongest + CLEAR_MARGIN * spread {
        return None;
    }

    let nearby = tables[0].iter().copied().enumerate().filter(|(shift, _)| (offset_of(*shift) - twins[0]).abs() <= TWIN_REACH);
    if let Some((plain, _)) = best_of(nearby).filter(|(_, plain)| *plain >= score * TWIN_SHARE) {
        chosen = 0;
        shift = plain;
    }

    let spoken = heard
        .iter()
        .filter(|part| {
            let from = part.first + 2 * MAX_SHIFT - shift;
            covered[chosen][from..from + part.frames.len()].iter().map(|&share| f64::from(share)).sum::<f64>() >= MIN_SPOKEN_FRAMES
        })
        .count();
    if spoken * 2 < heard.len() {
        return None;
    }
    Some(Alignment { offset_ms: (shift as i64 - MAX_SHIFT as i64) * FRAME_MS, speed: SPEEDS[chosen] })
}

#[cfg(test)]
mod tests {
    use super::*;

    const CLIP_FRAMES: usize = 600;

    fn talk(seed: u32, count: usize) -> Vec<Line> {
        let mut state = seed;
        let mut next = |limit: u32| {
            state ^= state << 13;
            state ^= state >> 17;
            state ^= state << 5;
            i64::from(state % limit)
        };
        let mut at = 5_000;
        (0..count)
            .map(|_| {
                let start = at + 300 + next(6_000);
                let end = start + 900 + next(3_000);
                at = end;
                (start, end)
            })
            .collect()
    }

    fn heard(lines: &[Line], clips: usize) -> Vec<Clip> {
        (0..clips)
            .map(|index| {
                let first = 300 + index * 1_400;
                let covered = coverage(lines, 1.0, first + MAX_SHIFT + CLIP_FRAMES);
                let hops: Vec<f32> =
                    covered[first + MAX_SHIFT..].iter().flat_map(|share| std::iter::repeat_n(share - 0.4, HOPS_PER_FRAME)).collect();
                Clip { first, syllables: hops.clone(), loudness: hops }
            })
            .collect()
    }

    fn moved(lines: &[Line], offset_ms: i64, speed: f64) -> Vec<Line> {
        let back = |time_ms: i64| ((time_ms - offset_ms) as f64 / speed) as i64;
        lines.iter().map(|&(start, end)| (back(start), back(end))).collect()
    }

    #[test]
    fn a_plain_delay_is_found() {
        let lines = talk(7, 400);
        let found = align(&heard(&lines, 12), &moved(&lines, 4_300, 1.0));
        assert_eq!(found, Some(Alignment { offset_ms: 4_300, speed: (1, 1) }));
    }

    #[test]
    fn a_different_frame_rate_is_found() {
        let lines = talk(19, 400);
        let found = align(&heard(&lines, 12), &moved(&lines, -2_000, 25.0 / 24.0)).expect("the speed should be found");
        assert_eq!(found.speed, (25, 24));
        assert!((found.offset_ms + 2_000).abs() <= FRAME_MS);
    }

    #[test]
    fn lines_from_another_video_are_refused() {
        assert_eq!(align(&heard(&talk(7, 400), 12), &talk(91, 400)), None);
    }

    #[test]
    fn silence_and_short_files_are_refused() {
        let lines = talk(7, 400);
        let silence: Vec<Clip> = (0..12)
            .map(|index| Clip {
                first: index * CLIP_FRAMES,
                syllables: vec![0.0; CLIP_FRAMES * HOPS_PER_FRAME],
                loudness: vec![0.0; CLIP_FRAMES * HOPS_PER_FRAME],
            })
            .collect();
        assert_eq!(align(&silence, &lines), None);
        assert_eq!(align(&heard(&lines, 12), &lines[..10]), None);
    }
}

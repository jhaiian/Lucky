use std::collections::VecDeque;
use std::os::fd::OwnedFd;

use crate::audio_reader::AudioReader;
use crate::spectrum::{Spectrum, band_edges};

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

const BLOCK: usize = 8;
const QUIET_ERRORS: u32 = 16;
const MATCH_ERRORS: i32 = 90;
const MAX_MEAN_ERRORS: i32 = 64;
const MAX_DROP: i32 = 512;
const MIN_RUN_MS: i64 = 15_000;
const MAX_RUN_MS: i64 = 150_000;

type Bands = [f32; BANDS];

struct Hasher {
    spectrum: Spectrum,
    edges: [usize; BANDS + 1],
    samples: Vec<f32>,
    recent: VecDeque<Option<Bands>>,
}

impl Hasher {
    fn new() -> Self {
        Self {
            spectrum: Spectrum::new(WINDOW),
            edges: band_edges(LOW_HZ, HIGH_HZ, WINDOW, SAMPLE_RATE),
            samples: Vec::new(),
            recent: VecDeque::new(),
        }
    }

    fn bands(&mut self, start: usize) -> Option<Bands> {
        let samples = &self.samples[start..start + WINDOW];
        let power = samples.iter().map(|sample| sample * sample).sum::<f32>() / WINDOW as f32;
        if power < QUIET_POWER {
            return None;
        }
        self.spectrum.load(samples);
        Some(std::array::from_fn(|band| (self.spectrum.energy(self.edges[band]..self.edges[band + 1]) + ENERGY_FLOOR).ln()))
    }

    fn drain(&mut self, hashes: &mut Vec<u32>) {
        let mut start = 0;
        while start + WINDOW <= self.samples.len() {
            let later = self.bands(start);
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
    reader: AudioReader,
    hasher: Hasher,
}

impl Fingerprinter {
    pub fn open(fd: OwnedFd) -> Result<Self, String> {
        Ok(Self { reader: AudioReader::open(fd, None, SAMPLE_RATE)?, hasher: Hasher::new() })
    }

    pub fn seek(&mut self, position_ms: i64) -> Option<i64> {
        self.hasher.recent.clear();
        self.reader.seek(position_ms, &mut self.hasher.samples)
    }

    pub fn read(&mut self, duration_ms: i64) -> Vec<u32> {
        let wanted = (duration_ms.max(0) * SAMPLE_RATE as i64 / 1000) as usize;
        let mut taken = 0;
        let mut hashes = Vec::new();
        while taken < wanted {
            let Some(count) = self.reader.read(&mut self.hasher.samples) else {
                break;
            };
            taken += count;
            self.hasher.drain(&mut hashes);
        }
        hashes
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
}

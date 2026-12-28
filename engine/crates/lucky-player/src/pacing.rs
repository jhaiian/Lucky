use crate::ladder::Ladder;

const TOP_LEVEL: u8 = 3;
const STRAINED_WINDOWS: u32 = 2;
const STRAINED_LOAD: f64 = 0.95;
const RELAXED_LOAD: f64 = 0.8;

pub struct Pacing {
    ladder: Ladder,
    strained: u32,
}

impl Default for Pacing {
    fn default() -> Self {
        Self { ladder: Ladder::new(TOP_LEVEL), strained: 0 }
    }
}

impl Pacing {
    pub fn skips(&self, gap_us: i64, duration_us: i64) -> bool {
        let level = self.ladder.level() as i64;
        level > 0 && gap_us > 0 && gap_us * 2 < duration_us * (level * 2 + 1)
    }

    pub fn observe(&mut self, render_us: f64, frame_interval_us: f64) {
        let level = self.ladder.level() as f64;
        if render_us > frame_interval_us * (level + 1.0) * STRAINED_LOAD {
            self.strained += 1;
            if self.strained >= STRAINED_WINDOWS {
                self.strained = 0;
                if self.ladder.raise(1) {
                    log::info!("showing one of every {} frames to keep motion even", self.ladder.level() + 1);
                }
            }
            return;
        }
        self.strained = 0;
        if render_us < frame_interval_us * level.max(1.0) * RELAXED_LOAD {
            self.ladder.settle();
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    const FRAME: i64 = 41_708;

    fn observe(pacing: &mut Pacing, load: f64, windows: u32) {
        for _ in 0..windows {
            pacing.observe(FRAME as f64 * load, FRAME as f64);
        }
    }

    #[test]
    fn every_frame_is_shown_while_drawing_keeps_up() {
        let mut pacing = Pacing::default();
        observe(&mut pacing, 0.5, 10);
        assert!(!pacing.skips(FRAME, FRAME));
    }

    #[test]
    fn one_slow_second_does_not_lower_the_frame_rate() {
        let mut pacing = Pacing::default();
        observe(&mut pacing, 1.5, 1);
        observe(&mut pacing, 0.5, 1);
        observe(&mut pacing, 1.5, 1);
        assert!(!pacing.skips(FRAME, FRAME));
    }

    #[test]
    fn slow_drawing_only_skips_as_much_as_it_needs() {
        let mut pacing = Pacing::default();
        observe(&mut pacing, 1.5, 20);
        assert!(pacing.skips(FRAME, FRAME));
        assert!(!pacing.skips(FRAME * 2, FRAME));
    }
}

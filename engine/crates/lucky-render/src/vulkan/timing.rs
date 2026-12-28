use std::time::{Duration, Instant};

const REPORT_INTERVAL: Duration = Duration::from_secs(5);
const SLOW_DRAW_MS: f32 = 20.0;

#[derive(Clone, Copy)]
pub(super) enum Stage {
    Gpu,
    Acquire,
    Upload,
    Submit,
}

pub(super) struct DrawTimes {
    since: Instant,
    mark: Instant,
    spent: [Duration; 4],
    frames: u32,
}

impl DrawTimes {
    pub(super) fn new() -> Self {
        let now = Instant::now();
        Self { since: now, mark: now, spent: [Duration::ZERO; 4], frames: 0 }
    }

    pub(super) fn begin(&mut self) {
        self.mark = Instant::now();
    }

    pub(super) fn end(&mut self, stage: Stage) {
        let now = Instant::now();
        self.spent[stage as usize] += now - self.mark;
        self.mark = now;
    }

    pub(super) fn finish_frame(&mut self) {
        self.frames += 1;
        if self.since.elapsed() < REPORT_INTERVAL {
            return;
        }
        let frames = self.frames as f32;
        let [gpu, acquire, upload, submit] = self.spent.map(|spent| spent.as_secs_f32() * 1000.0 / frames);
        if gpu + acquire + upload + submit > SLOW_DRAW_MS {
            log::info!(
                "slow drawing: gpu wait {gpu:.1} ms, screen wait {acquire:.1} ms, upload {upload:.1} ms, submit {submit:.1} ms over {} frames",
                self.frames
            );
        }
        *self = Self::new();
    }
}

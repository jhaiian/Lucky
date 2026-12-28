use std::sync::Mutex;
use std::time::Instant;

struct ClockState {
    anchor_us: i64,
    anchor_time: Instant,
    running: bool,
    valid: bool,
    speed: f64,
    stretch: f64,
}

impl ClockState {
    fn rate(&self) -> f64 {
        self.speed * self.stretch
    }

    fn position_us(&self) -> i64 {
        if self.running {
            self.anchor_us + (self.anchor_time.elapsed().as_micros() as f64 * self.rate()) as i64
        } else {
            self.anchor_us
        }
    }

    fn anchor(&mut self) {
        self.anchor_us = self.position_us();
        self.anchor_time = Instant::now();
    }
}

pub struct Clock {
    state: Mutex<ClockState>,
}

impl Default for Clock {
    fn default() -> Self {
        Self::new()
    }
}

impl Clock {
    pub fn new() -> Self {
        Self {
            state: Mutex::new(ClockState {
                anchor_us: 0,
                anchor_time: Instant::now(),
                running: false,
                valid: false,
                speed: 1.0,
                stretch: 1.0,
            }),
        }
    }

    fn lock(&self) -> std::sync::MutexGuard<'_, ClockState> {
        self.state.lock().unwrap_or_else(|e| e.into_inner())
    }

    pub fn now_us(&self) -> Option<i64> {
        let state = self.lock();
        state.valid.then(|| state.position_us())
    }

    pub fn set(&self, position_us: i64, running: bool) {
        let mut state = self.lock();
        state.anchor_us = position_us;
        state.anchor_time = Instant::now();
        state.running = running;
        state.valid = true;
    }

    pub fn pause(&self) {
        let mut state = self.lock();
        if state.running {
            state.anchor();
            state.running = false;
        }
    }

    pub fn rate(&self) -> f64 {
        self.lock().rate()
    }

    pub fn speed(&self) -> f64 {
        self.lock().speed
    }

    pub fn set_speed(&self, speed: f64) {
        let mut state = self.lock();
        state.anchor();
        state.speed = speed;
    }

    pub fn stretch(&self) -> f64 {
        self.lock().stretch
    }

    pub fn set_stretch(&self, stretch: f64) {
        let mut state = self.lock();
        state.anchor();
        state.stretch = stretch;
    }

    pub fn resume(&self) {
        let mut state = self.lock();
        if !state.running {
            state.anchor_time = Instant::now();
            state.running = true;
        }
    }

    pub fn invalidate(&self) {
        self.lock().valid = false;
    }
}

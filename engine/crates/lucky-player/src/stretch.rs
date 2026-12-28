pub const SLOWEST: f64 = 0.9;
const LARGEST_CHANGE: f64 = 0.03;
const RECOVERY_US: f64 = 2_000_000.0;

pub fn next_stretch(current: f64, lag_us: i64, lead_us: i64) -> f64 {
    let target = 1.0 - ((lag_us + lead_us) as f64 / RECOVERY_US).clamp(0.0, 1.0 - SLOWEST);
    let next = target.clamp(current - LARGEST_CHANGE, current + LARGEST_CHANGE);
    (next * 100.0).round() / 100.0
}

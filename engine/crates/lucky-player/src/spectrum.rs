use std::f32::consts::PI;
use std::ops::Range;

pub struct Spectrum {
    window: Vec<f32>,
    cosines: Vec<f32>,
    sines: Vec<f32>,
    order: Vec<usize>,
    real: Vec<f32>,
    imaginary: Vec<f32>,
}

pub fn band_edges<const EDGES: usize>(low_hz: f32, high_hz: f32, size: usize, sample_rate: i32) -> [usize; EDGES] {
    std::array::from_fn(|edge| {
        let hz = low_hz * (high_hz / low_hz).powf(edge as f32 / (EDGES - 1) as f32);
        (hz * size as f32 / sample_rate as f32).round() as usize
    })
}

impl Spectrum {
    pub fn new(size: usize) -> Self {
        let turn = 2.0 * PI / size as f32;
        let shift = usize::BITS - size.trailing_zeros();
        Self {
            window: (0..size).map(|i| 0.5 - 0.5 * (turn * i as f32).cos()).collect(),
            cosines: (0..size / 2).map(|i| (turn * i as f32).cos()).collect(),
            sines: (0..size / 2).map(|i| -(turn * i as f32).sin()).collect(),
            order: (0..size).map(|i| i.reverse_bits() >> shift).collect(),
            real: vec![0.0; size],
            imaginary: vec![0.0; size],
        }
    }

    pub fn load(&mut self, samples: &[f32]) {
        for (slot, &source) in self.order.iter().enumerate() {
            self.real[slot] = samples[source] * self.window[source];
        }
        self.imaginary.fill(0.0);
        self.transform();
    }

    pub fn energy(&self, bins: Range<usize>) -> f32 {
        bins.map(|bin| self.real[bin].powi(2) + self.imaginary[bin].powi(2)).sum()
    }

    fn transform(&mut self) {
        let size = self.real.len();
        let mut half = 1;
        while half < size {
            let stride = size / (half * 2);
            for start in (0..size).step_by(half * 2) {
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

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn a_steady_tone_lands_in_its_own_band() {
        const SIZE: usize = 2_048;
        const RATE: i32 = 5_512;
        let edges: [usize; 34] = band_edges(300.0, 2_000.0, SIZE, RATE);
        let mut spectrum = Spectrum::new(SIZE);
        let tone: Vec<f32> = (0..SIZE).map(|i| (2.0 * PI * 1_000.0 * i as f32 / RATE as f32).sin() * 0.5).collect();
        spectrum.load(&tone);
        let energies: Vec<f32> = edges.windows(2).map(|pair| spectrum.energy(pair[0]..pair[1])).collect();
        let loudest = (0..energies.len()).max_by(|a, b| energies[*a].total_cmp(&energies[*b])).unwrap_or_default();
        let bin = (1_000.0 * SIZE as f32 / RATE as f32).round() as usize;
        assert!((edges[loudest]..edges[loudest + 1]).contains(&bin));
    }
}

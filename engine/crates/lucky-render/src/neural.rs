use lucky_player::{ScalerMode, UpscalerLimit};

const RAVU_LITE: i32 = 21;
const ANIME4K: i32 = 22;
const RESAMPLE_COST: f32 = 16.0;
const MAX_SOURCE_PIXELS: i64 = 2560 * 1440;

pub(crate) const FALLBACK_KERNEL: i32 = 6;
const EXTRACT_COLOR: i32 = 5;
const EXTRACT_LUMA: i32 = 6;

pub(crate) const WEIGHTS: &[u8] = include_bytes!("../models/ravu-lite/weights_r3.bin");
pub(crate) const WEIGHTS_WIDTH: i32 = 13;
pub(crate) const WEIGHTS_HEIGHT: i32 = 288;

pub(crate) const SOURCE: usize = 0;
pub(crate) const DETAIL: usize = 1;
const FEATURES: usize = 2;
const NEXT_FEATURES: usize = 3;

#[derive(Clone, Copy, Debug, PartialEq, Eq, Hash)]
pub enum Model {
    RavuLite,
    Anime4k,
}

#[derive(Clone, Copy)]
pub(crate) enum Aux {
    None,
    Weights,
    Source,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, Hash)]
pub(crate) enum Texels {
    Color,
    Luma,
    Features,
}

#[derive(Clone, Copy)]
pub(crate) struct Pass {
    pub(crate) input: usize,
    pub(crate) aux: Aux,
    pub(crate) output: usize,
}

impl Model {
    pub(crate) fn from_kernel(kernel: i32) -> Option<Self> {
        match kernel {
            RAVU_LITE => Some(Model::RavuLite),
            ANIME4K => Some(Model::Anime4k),
            _ => None,
        }
    }

    pub(crate) fn passes(self) -> &'static [Pass] {
        match self {
            Model::RavuLite => &[Pass { input: SOURCE, aux: Aux::Weights, output: DETAIL }],
            Model::Anime4k => &[
                Pass { input: SOURCE, aux: Aux::None, output: FEATURES },
                Pass { input: FEATURES, aux: Aux::None, output: NEXT_FEATURES },
                Pass { input: NEXT_FEATURES, aux: Aux::None, output: FEATURES },
                Pass { input: FEATURES, aux: Aux::Source, output: DETAIL },
            ],
        }
    }

    pub(crate) fn targets(self) -> &'static [Texels] {
        match self {
            Model::RavuLite => &[Texels::Luma, Texels::Color],
            Model::Anime4k => &[Texels::Color, Texels::Color, Texels::Features, Texels::Features],
        }
    }

    pub(crate) fn extract_output(self) -> i32 {
        match self {
            Model::RavuLite => EXTRACT_LUMA,
            Model::Anime4k => EXTRACT_COLOR,
        }
    }

    fn cost_per_source_pixel(self) -> f32 {
        match self {
            Model::RavuLite => 50.0,
            Model::Anime4k => 80.0,
        }
    }
}

pub(crate) fn is_neural(kernel: i32) -> bool {
    Model::from_kernel(kernel).is_some()
}

pub(crate) fn cost(model: Model, ratio: [f32; 2]) -> f32 {
    RESAMPLE_COST + model.cost_per_source_pixel() * ratio[0] * ratio[1]
}

pub(crate) fn limit(mode: ScalerMode, failed: bool, width: i32, height: i32) -> UpscalerLimit {
    if !is_neural(mode.code()) {
        UpscalerLimit::None
    } else if failed {
        UpscalerLimit::Unsupported
    } else if width as i64 * height as i64 > MAX_SOURCE_PIXELS {
        UpscalerLimit::LargeVideo
    } else {
        UpscalerLimit::None
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn models_need_a_small_source_and_a_capable_gpu() {
        let ravu = ScalerMode::from_code(RAVU_LITE);
        let bicubic = ScalerMode::from_code(FALLBACK_KERNEL);
        assert_eq!(limit(ravu, false, 1920, 1080), UpscalerLimit::None);
        assert_eq!(limit(ravu, false, 3840, 2160), UpscalerLimit::LargeVideo);
        assert_eq!(limit(ravu, true, 1920, 1080), UpscalerLimit::Unsupported);
        assert_eq!(limit(bicubic, true, 3840, 2160), UpscalerLimit::None);
    }

    #[test]
    fn the_weights_fill_their_texture() {
        assert_eq!(WEIGHTS.len(), (WEIGHTS_WIDTH * WEIGHTS_HEIGHT * 8) as usize);
    }
}

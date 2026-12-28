use std::collections::HashMap;

use glow::HasContext;

use super::link;
use crate::neural::{Aux, DETAIL, Model, SOURCE, Texels, WEIGHTS, WEIGHTS_HEIGHT, WEIGHTS_WIDTH};
use crate::shaders;

pub(super) const DETAIL_UNIT: u32 = 4;
const AUX_UNIT: u32 = 5;

struct Target {
    texture: glow::Texture,
    framebuffer: glow::Framebuffer,
}

struct Stage {
    program: glow::Program,
    gain: Option<glow::UniformLocation>,
}

#[derive(Clone, Copy)]
pub(super) struct Request {
    pub(super) model: Model,
    pub(super) frame: (u64, i64),
    pub(super) size: (i32, i32),
    pub(super) gain: f32,
}

#[derive(Default)]
pub(super) struct Neural {
    stages: HashMap<Model, Vec<Stage>>,
    weights: Option<glow::Texture>,
    targets: Vec<Target>,
    held: Option<(Model, (i32, i32))>,
    rendered: Option<(u64, i64)>,
}

fn internal_format(texels: Texels) -> u32 {
    match texels {
        Texels::Color => glow::RGBA16F,
        Texels::Luma => glow::R16F,
        Texels::Features => glow::RGBA8,
    }
}

unsafe fn create_texture(gl: &glow::Context, texels: Texels, width: i32, height: i32, filter: u32) -> Result<glow::Texture, String> {
    unsafe {
        let texture = gl.create_texture()?;
        gl.active_texture(glow::TEXTURE0 + DETAIL_UNIT);
        gl.bind_texture(glow::TEXTURE_2D, Some(texture));
        gl.tex_storage_2d(glow::TEXTURE_2D, 1, internal_format(texels), width, height);
        gl.tex_parameter_i32(glow::TEXTURE_2D, glow::TEXTURE_MIN_FILTER, filter as i32);
        gl.tex_parameter_i32(glow::TEXTURE_2D, glow::TEXTURE_MAG_FILTER, filter as i32);
        gl.tex_parameter_i32(glow::TEXTURE_2D, glow::TEXTURE_WRAP_S, glow::CLAMP_TO_EDGE as i32);
        gl.tex_parameter_i32(glow::TEXTURE_2D, glow::TEXTURE_WRAP_T, glow::CLAMP_TO_EDGE as i32);
        Ok(texture)
    }
}

unsafe fn upload_weights(gl: &glow::Context) -> Result<glow::Texture, String> {
    unsafe {
        let texture = create_texture(gl, Texels::Color, WEIGHTS_WIDTH, WEIGHTS_HEIGHT, glow::NEAREST)?;
        gl.pixel_store_i32(glow::UNPACK_ALIGNMENT, 4);
        gl.tex_sub_image_2d(
            glow::TEXTURE_2D,
            0,
            0,
            0,
            WEIGHTS_WIDTH,
            WEIGHTS_HEIGHT,
            glow::RGBA,
            glow::HALF_FLOAT,
            glow::PixelUnpackData::Slice(Some(WEIGHTS)),
        );
        Ok(texture)
    }
}

impl Target {
    unsafe fn new(gl: &glow::Context, texels: Texels, width: i32, height: i32) -> Result<Self, String> {
        unsafe {
            let texture = create_texture(gl, texels, width, height, glow::LINEAR)?;
            let framebuffer = match gl.create_framebuffer() {
                Ok(framebuffer) => framebuffer,
                Err(error) => {
                    gl.delete_texture(texture);
                    return Err(error);
                }
            };
            let target = Self { texture, framebuffer };
            gl.bind_framebuffer(glow::FRAMEBUFFER, Some(framebuffer));
            gl.framebuffer_texture_2d(glow::FRAMEBUFFER, glow::COLOR_ATTACHMENT0, glow::TEXTURE_2D, Some(texture), 0);
            let complete = gl.check_framebuffer_status(glow::FRAMEBUFFER) == glow::FRAMEBUFFER_COMPLETE;
            gl.bind_framebuffer(glow::FRAMEBUFFER, None);
            if !complete {
                target.delete(gl);
                return Err("the GPU cannot render to half float textures".into());
            }
            Ok(target)
        }
    }

    unsafe fn delete(&self, gl: &glow::Context) {
        unsafe {
            gl.delete_framebuffer(self.framebuffer);
            gl.delete_texture(self.texture);
        }
    }

    unsafe fn begin(&self, gl: &glow::Context) {
        unsafe {
            gl.bind_framebuffer(glow::FRAMEBUFFER, Some(self.framebuffer));
            gl.invalidate_framebuffer(glow::FRAMEBUFFER, &[glow::COLOR_ATTACHMENT0]);
        }
    }
}

impl Stage {
    unsafe fn new(gl: &glow::Context, model: Model, pass: usize) -> Result<Self, String> {
        unsafe {
            let program = link(gl, shaders::FULLSCREEN_VERTEX, &shaders::neural_pass(model, pass))?;
            gl.use_program(Some(program));
            for (name, unit) in [("u_source", DETAIL_UNIT), ("u_aux", AUX_UNIT)] {
                let location = gl.get_uniform_location(program, name);
                gl.uniform_1_i32(location.as_ref(), unit as i32);
            }
            Ok(Self { program, gain: gl.get_uniform_location(program, "u_gain") })
        }
    }
}

impl Neural {
    pub(super) unsafe fn release(&mut self, gl: &glow::Context) {
        for target in self.targets.drain(..) {
            unsafe { target.delete(gl) };
        }
        self.held = None;
        self.rendered = None;
    }

    unsafe fn prepare(&mut self, gl: &glow::Context, model: Model, size: (i32, i32)) -> Result<(), String> {
        unsafe {
            if !self.stages.contains_key(&model) {
                let stages = (0..model.passes().len()).map(|pass| Stage::new(gl, model, pass)).collect::<Result<Vec<_>, _>>()?;
                self.stages.insert(model, stages);
            }
            if self.weights.is_none() {
                self.weights = Some(upload_weights(gl)?);
            }
            if self.held != Some((model, size)) {
                self.release(gl);
                for texels in model.targets() {
                    self.targets.push(Target::new(gl, *texels, size.0, size.1)?);
                }
                self.held = Some((model, size));
            }
            Ok(())
        }
    }

    pub(super) unsafe fn render(&mut self, gl: &glow::Context, request: Request, extract: impl FnOnce()) -> Result<(), String> {
        unsafe {
            if let Err(error) = self.prepare(gl, request.model, request.size) {
                self.release(gl);
                gl.active_texture(glow::TEXTURE0);
                return Err(error);
            }
            if self.rendered != Some(request.frame) {
                gl.viewport(0, 0, request.size.0, request.size.1);
                self.targets[SOURCE].begin(gl);
                extract();
                for (pass, stage) in request.model.passes().iter().zip(&self.stages[&request.model]) {
                    self.targets[pass.output].begin(gl);
                    gl.use_program(Some(stage.program));
                    gl.uniform_1_f32(stage.gain.as_ref(), request.gain);
                    let aux = match pass.aux {
                        Aux::None => None,
                        Aux::Weights => self.weights,
                        Aux::Source => Some(self.targets[SOURCE].texture),
                    };
                    gl.active_texture(glow::TEXTURE0 + AUX_UNIT);
                    gl.bind_texture(glow::TEXTURE_2D, aux);
                    gl.active_texture(glow::TEXTURE0 + DETAIL_UNIT);
                    gl.bind_texture(glow::TEXTURE_2D, Some(self.targets[pass.input].texture));
                    gl.draw_arrays(glow::TRIANGLES, 0, 3);
                }
                self.rendered = Some(request.frame);
            }
            gl.active_texture(glow::TEXTURE0 + DETAIL_UNIT);
            gl.bind_texture(glow::TEXTURE_2D, Some(self.targets[DETAIL].texture));
            gl.active_texture(glow::TEXTURE0);
            Ok(())
        }
    }
}

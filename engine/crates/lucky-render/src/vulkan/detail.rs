use std::collections::HashMap;

use ash::vk;

use super::smooth::{Draw, FULLSCREEN_VERT, Rt, black, bytes_of, fullscreen_pipeline, offscreen_pass, record_draw};
use super::{Core, ExternalKey, HostBuffer, Params, color_range, create_host_buffer, spirv};
use crate::neural::{Aux, DETAIL, Model, SOURCE, Texels, WEIGHTS, WEIGHTS_HEIGHT, WEIGHTS_WIDTH};

const BINDINGS: u32 = 2;

const RAVU_LITE: [&[u8]; 1] = [include_bytes!(concat!(env!("OUT_DIR"), "/ravu_lite.frag.spv"))];
const ANIME4K: [&[u8]; 4] = [
    include_bytes!(concat!(env!("OUT_DIR"), "/anime4k_0.frag.spv")),
    include_bytes!(concat!(env!("OUT_DIR"), "/anime4k_1.frag.spv")),
    include_bytes!(concat!(env!("OUT_DIR"), "/anime4k_2.frag.spv")),
    include_bytes!(concat!(env!("OUT_DIR"), "/anime4k_3.frag.spv")),
];

fn format_of(texels: Texels) -> vk::Format {
    match texels {
        Texels::Color => vk::Format::R16G16B16A16_SFLOAT,
        Texels::Luma => vk::Format::R16_SFLOAT,
        Texels::Features => vk::Format::R8G8B8A8_UNORM,
    }
}

type RenderPasses = HashMap<Texels, vk::RenderPass>;

fn fragments(model: Model) -> &'static [&'static [u8]] {
    match model {
        Model::RavuLite => &RAVU_LITE,
        Model::Anime4k => &ANIME4K,
    }
}

fn source_fragment(core: &Core, key: Option<ExternalKey>) -> vk::ShaderModule {
    if key.is_some() { core.external_fragment } else { core.yuv_fragment }
}

unsafe fn write_images(core: &Core, set: vk::DescriptorSet, images: &[(u32, vk::ImageView)]) {
    unsafe {
        let infos: Vec<[vk::DescriptorImageInfo; 1]> = images
            .iter()
            .map(|(_, view)| {
                [vk::DescriptorImageInfo::default()
                    .sampler(core.sampler)
                    .image_view(*view)
                    .image_layout(vk::ImageLayout::SHADER_READ_ONLY_OPTIMAL)]
            })
            .collect();
        let writes: Vec<vk::WriteDescriptorSet> = images
            .iter()
            .zip(&infos)
            .map(|((binding, _), info)| {
                vk::WriteDescriptorSet::default()
                    .dst_set(set)
                    .dst_binding(*binding)
                    .descriptor_type(vk::DescriptorType::COMBINED_IMAGE_SAMPLER)
                    .image_info(info)
            })
            .collect();
        core.device.update_descriptor_sets(&writes, &[]);
    }
}

pub(super) struct Request<'a> {
    pub(super) model: Model,
    pub(super) frame: (u64, i64),
    pub(super) size: (i32, i32),
    pub(super) gain: f32,
    pub(super) params: &'a Params,
    pub(super) layout: vk::PipelineLayout,
    pub(super) set: vk::DescriptorSet,
    pub(super) key: Option<ExternalKey>,
}

struct Weights {
    image: Rt,
    staging: HostBuffer,
    recorded_at: Option<u64>,
}

impl Weights {
    unsafe fn new(core: &Core, render_pass: vk::RenderPass) -> Result<Self, String> {
        unsafe {
            let staging = create_host_buffer(
                &core.device,
                &core.memory,
                WEIGHTS.len() as u64,
                vk::BufferUsageFlags::TRANSFER_SRC,
                &[vk::MemoryPropertyFlags::HOST_VISIBLE | vk::MemoryPropertyFlags::HOST_COHERENT],
            )?;
            std::ptr::copy_nonoverlapping(WEIGHTS.as_ptr(), staging.mapped, WEIGHTS.len());
            match Rt::new(core, render_pass, format_of(Texels::Color), WEIGHTS_WIDTH, WEIGHTS_HEIGHT, vk::ImageUsageFlags::TRANSFER_DST) {
                Ok(image) => Ok(Self { image, staging, recorded_at: None }),
                Err(error) => {
                    destroy_staging(core, &staging);
                    Err(error)
                }
            }
        }
    }

    unsafe fn upload(&mut self, core: &Core, submitted: u64) {
        if self.recorded_at.is_some() {
            return;
        }
        let barrier = |from: vk::ImageLayout, to: vk::ImageLayout, written: vk::AccessFlags, read: vk::AccessFlags| {
            vk::ImageMemoryBarrier::default()
                .src_access_mask(written)
                .dst_access_mask(read)
                .old_layout(from)
                .new_layout(to)
                .src_queue_family_index(vk::QUEUE_FAMILY_IGNORED)
                .dst_queue_family_index(vk::QUEUE_FAMILY_IGNORED)
                .image(self.image.image)
                .subresource_range(color_range())
        };
        let to_transfer = barrier(
            vk::ImageLayout::UNDEFINED,
            vk::ImageLayout::TRANSFER_DST_OPTIMAL,
            vk::AccessFlags::empty(),
            vk::AccessFlags::TRANSFER_WRITE,
        );
        let to_shader = barrier(
            vk::ImageLayout::TRANSFER_DST_OPTIMAL,
            vk::ImageLayout::SHADER_READ_ONLY_OPTIMAL,
            vk::AccessFlags::TRANSFER_WRITE,
            vk::AccessFlags::SHADER_READ,
        );
        let region = vk::BufferImageCopy::default()
            .image_subresource(vk::ImageSubresourceLayers::default().aspect_mask(vk::ImageAspectFlags::COLOR).layer_count(1))
            .image_extent(vk::Extent3D { width: WEIGHTS_WIDTH as u32, height: WEIGHTS_HEIGHT as u32, depth: 1 });
        let command = core.command_buffer;
        unsafe {
            core.device.cmd_pipeline_barrier(
                command,
                vk::PipelineStageFlags::TOP_OF_PIPE,
                vk::PipelineStageFlags::TRANSFER,
                vk::DependencyFlags::empty(),
                &[],
                &[],
                &[to_transfer],
            );
            core.device.cmd_copy_buffer_to_image(
                command,
                self.staging.buffer,
                self.image.image,
                vk::ImageLayout::TRANSFER_DST_OPTIMAL,
                &[region],
            );
            core.device.cmd_pipeline_barrier(
                command,
                vk::PipelineStageFlags::TRANSFER,
                vk::PipelineStageFlags::FRAGMENT_SHADER,
                vk::DependencyFlags::empty(),
                &[],
                &[],
                &[to_shader],
            );
        }
        self.recorded_at = Some(submitted);
    }
}

unsafe fn destroy_staging(core: &Core, staging: &HostBuffer) {
    unsafe {
        core.device.unmap_memory(staging.memory);
        core.device.destroy_buffer(staging.buffer, None);
        core.device.free_memory(staging.memory, None);
    }
}

struct Chain {
    model: Model,
    size: (i32, i32),
    pool: vk::DescriptorPool,
    targets: Vec<Rt>,
    sets: Vec<vk::DescriptorSet>,
    rendered: Option<((u64, i64), u64)>,
}

impl Chain {
    unsafe fn new(
        core: &Core,
        render_passes: &RenderPasses,
        set_layout: vk::DescriptorSetLayout,
        weights: vk::ImageView,
        model: Model,
        size: (i32, i32),
    ) -> Result<Self, String> {
        unsafe {
            let mut chain =
                Self { model, size, pool: vk::DescriptorPool::null(), targets: Vec::new(), sets: Vec::new(), rendered: None };
            match chain.build(core, render_passes, set_layout, weights) {
                Ok(()) => Ok(chain),
                Err(error) => {
                    chain.destroy(core);
                    Err(error)
                }
            }
        }
    }

    unsafe fn build(
        &mut self,
        core: &Core,
        render_passes: &RenderPasses,
        set_layout: vk::DescriptorSetLayout,
        weights: vk::ImageView,
    ) -> Result<(), String> {
        unsafe {
            for texels in self.model.targets() {
                self.targets.push(Rt::new(core, render_passes[texels], format_of(*texels), self.size.0, self.size.1, vk::ImageUsageFlags::empty())?);
            }
            let passes = self.model.passes();
            let count = passes.len() as u32;
            let sizes = [vk::DescriptorPoolSize::default()
                .ty(vk::DescriptorType::COMBINED_IMAGE_SAMPLER)
                .descriptor_count(count * BINDINGS)];
            self.pool = core
                .device
                .create_descriptor_pool(&vk::DescriptorPoolCreateInfo::default().max_sets(count).pool_sizes(&sizes), None)
                .map_err(|e| format!("upscaler descriptor pool: {e}"))?;
            let layouts = vec![set_layout; passes.len()];
            self.sets = core
                .device
                .allocate_descriptor_sets(&vk::DescriptorSetAllocateInfo::default().descriptor_pool(self.pool).set_layouts(&layouts))
                .map_err(|e| format!("upscaler descriptor sets: {e}"))?;
            for (pass, set) in passes.iter().zip(&self.sets) {
                let input = self.targets[pass.input].view;
                let aux = match pass.aux {
                    Aux::None => input,
                    Aux::Weights => weights,
                    Aux::Source => self.targets[SOURCE].view,
                };
                write_images(core, *set, &[(0, input), (1, aux)]);
            }
            Ok(())
        }
    }

    unsafe fn destroy(&self, core: &Core) {
        unsafe {
            core.device.destroy_descriptor_pool(self.pool, None);
            for target in &self.targets {
                target.destroy(core);
            }
        }
    }
}

#[derive(Default)]
pub(super) struct Neural {
    render_passes: RenderPasses,
    set_layout: vk::DescriptorSetLayout,
    layout: vk::PipelineLayout,
    extract: HashMap<(Option<ExternalKey>, Texels), vk::Pipeline>,
    passes: HashMap<Model, Vec<vk::Pipeline>>,
    weights: Option<Weights>,
    chain: Option<Chain>,
    retired: Vec<Chain>,
}

impl Neural {
    unsafe fn ensure_layout(&mut self, core: &Core) -> Result<(), String> {
        unsafe {
            for texels in [Texels::Color, Texels::Luma, Texels::Features] {
                if !self.render_passes.contains_key(&texels) {
                    let render_pass = offscreen_pass(core, format_of(texels)).map_err(|e| format!("upscaler render pass: {e}"))?;
                    self.render_passes.insert(texels, render_pass);
                }
            }
            if self.set_layout == vk::DescriptorSetLayout::null() {
                let bindings: Vec<_> = (0..BINDINGS)
                    .map(|binding| {
                        vk::DescriptorSetLayoutBinding::default()
                            .binding(binding)
                            .descriptor_type(vk::DescriptorType::COMBINED_IMAGE_SAMPLER)
                            .descriptor_count(1)
                            .stage_flags(vk::ShaderStageFlags::FRAGMENT)
                    })
                    .collect();
                self.set_layout = core
                    .device
                    .create_descriptor_set_layout(&vk::DescriptorSetLayoutCreateInfo::default().bindings(&bindings), None)
                    .map_err(|e| format!("upscaler set layout: {e}"))?;
            }
            if self.layout == vk::PipelineLayout::null() {
                let set_layouts = [self.set_layout];
                let ranges = [vk::PushConstantRange::default()
                    .stage_flags(vk::ShaderStageFlags::FRAGMENT)
                    .size(std::mem::size_of::<f32>() as u32)];
                self.layout = core
                    .device
                    .create_pipeline_layout(
                        &vk::PipelineLayoutCreateInfo::default().set_layouts(&set_layouts).push_constant_ranges(&ranges),
                        None,
                    )
                    .map_err(|e| format!("upscaler pipeline layout: {e}"))?;
            }
            Ok(())
        }
    }

    unsafe fn build_passes(&self, core: &Core, model: Model, pipelines: &mut Vec<vk::Pipeline>) -> Result<(), vk::Result> {
        unsafe {
            let module = |bytes: &[u8]| {
                let code = spirv(bytes);
                core.device.create_shader_module(&vk::ShaderModuleCreateInfo::default().code(&code), None)
            };
            let vertex = module(FULLSCREEN_VERT)?;
            let built: Result<(), vk::Result> = fragments(model).iter().zip(model.passes()).try_for_each(|(bytes, pass)| {
                let fragment = module(bytes)?;
                let render_pass = self.render_passes[&model.targets()[pass.output]];
                let pipeline = fullscreen_pipeline(core, render_pass, self.layout, vertex, fragment);
                core.device.destroy_shader_module(fragment, None);
                pipelines.push(pipeline?);
                Ok(())
            });
            core.device.destroy_shader_module(vertex, None);
            built
        }
    }

    unsafe fn ensure_pipelines(&mut self, core: &Core, request: &Request) -> Result<(), String> {
        unsafe {
            let source = request.model.targets()[SOURCE];
            if !self.extract.contains_key(&(request.key, source)) {
                let pipeline = core
                    .create_pipeline(self.render_passes[&source], request.layout, source_fragment(core, request.key), 0)
                    .map_err(|e| format!("upscaler source pipeline: {e}"))?;
                self.extract.insert((request.key, source), pipeline);
            }
            if !self.passes.contains_key(&request.model) {
                let mut pipelines = Vec::new();
                if let Err(error) = self.build_passes(core, request.model, &mut pipelines) {
                    for pipeline in pipelines {
                        core.device.destroy_pipeline(pipeline, None);
                    }
                    return Err(format!("upscaler pipeline: {error}"));
                }
                self.passes.insert(request.model, pipelines);
            }
            Ok(())
        }
    }

    unsafe fn ensure_chain(&mut self, core: &Core, request: &Request) -> Result<(), String> {
        unsafe {
            if self.chain.as_ref().is_some_and(|chain| chain.model == request.model && chain.size == request.size) {
                return Ok(());
            }
            self.release();
            if self.weights.is_none() {
                self.weights = Some(Weights::new(core, self.render_passes[&Texels::Color])?);
            }
            let weights = self.weights.as_ref().ok_or("no upscaler weights")?.image.view;
            self.chain = Some(Chain::new(core, &self.render_passes, self.set_layout, weights, request.model, request.size)?);
            Ok(())
        }
    }

    pub(super) unsafe fn render(&mut self, core: &Core, submitted: u64, request: &Request) -> Result<(), String> {
        unsafe {
            self.ensure_layout(core)?;
            self.ensure_pipelines(core, request)?;
            self.ensure_chain(core, request)?;
            let chain = self.chain.as_mut().ok_or("no upscaler targets")?;
            let weights = self.weights.as_mut().ok_or("no upscaler weights")?;
            let binding = if request.key.is_some() { 1 } else { 3 };
            write_images(core, request.set, &[(binding, chain.targets[DETAIL].view)]);
            if chain.rendered.is_some_and(|(frame, _)| frame == request.frame) {
                return Ok(());
            }
            weights.upload(core, submitted);
            let targets = request.model.targets();
            let extent = vk::Extent2D { width: request.size.0 as u32, height: request.size.1 as u32 };
            record_draw(
                core,
                core.command_buffer,
                &Draw {
                    render_pass: self.render_passes[&targets[SOURCE]],
                    framebuffer: chain.targets[SOURCE].framebuffer,
                    extent,
                    clear: black(),
                    pipeline: self.extract[&(request.key, targets[SOURCE])],
                    layout: request.layout,
                    set: request.set,
                    stages: vk::ShaderStageFlags::VERTEX | vk::ShaderStageFlags::FRAGMENT,
                    push: request.params.whole_source(request.model.extract_output()).bytes(),
                    vertices: 4,
                },
            );
            for ((pass, pipeline), set) in request.model.passes().iter().zip(&self.passes[&request.model]).zip(&chain.sets) {
                record_draw(
                    core,
                    core.command_buffer,
                    &Draw {
                        render_pass: self.render_passes[&targets[pass.output]],
                        framebuffer: chain.targets[pass.output].framebuffer,
                        extent,
                        clear: black(),
                        pipeline: *pipeline,
                        layout: self.layout,
                        set: *set,
                        stages: vk::ShaderStageFlags::FRAGMENT,
                        push: bytes_of(&request.gain),
                        vertices: 3,
                    },
                );
            }
            chain.rendered = Some((request.frame, submitted));
            Ok(())
        }
    }

    pub(super) fn release(&mut self) {
        self.retired.extend(self.chain.take());
    }

    pub(super) fn discard_unsubmitted(&mut self, submitted: u64) {
        if let Some(chain) = self.chain.as_mut() {
            chain.rendered = chain.rendered.filter(|(_, at)| *at < submitted);
        }
        if let Some(weights) = self.weights.as_mut() {
            weights.recorded_at = weights.recorded_at.filter(|at| *at < submitted);
        }
    }

    pub(super) unsafe fn release_retired(&mut self, core: &Core) {
        for chain in self.retired.drain(..) {
            unsafe { chain.destroy(core) };
        }
    }

    pub(super) unsafe fn destroy(&mut self, core: &Core) {
        unsafe {
            self.release();
            self.release_retired(core);
            if let Some(weights) = self.weights.take() {
                weights.image.destroy(core);
                destroy_staging(core, &weights.staging);
            }
            for pipeline in self.extract.drain().map(|(_, pipeline)| pipeline).chain(self.passes.drain().flat_map(|(_, pipelines)| pipelines)) {
                core.device.destroy_pipeline(pipeline, None);
            }
            core.device.destroy_pipeline_layout(self.layout, None);
            core.device.destroy_descriptor_set_layout(self.set_layout, None);
            for render_pass in self.render_passes.values() {
                core.device.destroy_render_pass(*render_pass, None);
            }
        }
        *self = Self::default();
    }
}

use std::sync::{Mutex, MutexGuard};

use ash::vk;

static SAVED: Mutex<Vec<u8>> = Mutex::new(Vec::new());

fn saved() -> MutexGuard<'static, Vec<u8>> {
    SAVED.lock().unwrap_or_else(|e| e.into_inner())
}

pub(super) unsafe fn open_cache(device: &ash::Device) -> vk::PipelineCache {
    let data = saved();
    unsafe { device.create_pipeline_cache(&vk::PipelineCacheCreateInfo::default().initial_data(&data), None) }.unwrap_or_else(|error| {
        log::warn!("shaders are rebuilt every time: {error}");
        vk::PipelineCache::null()
    })
}

pub(super) unsafe fn close_cache(device: &ash::Device, cache: vk::PipelineCache) {
    if cache == vk::PipelineCache::null() {
        return;
    }
    unsafe {
        match device.get_pipeline_cache_data(cache) {
            Ok(data) => *saved() = data,
            Err(error) => log::warn!("cannot keep the built shaders: {error}"),
        }
        device.destroy_pipeline_cache(cache, None);
    }
}

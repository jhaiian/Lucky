use std::collections::HashMap;
use std::sync::{Arc, Mutex, MutexGuard};

use ash::vk;
use lucky_ffmpeg::{Frame, PictureMemory};

use super::{Core, DeviceOwner, HostBuffer, create_host_buffer, find_memory};

const CACHED: vk::MemoryPropertyFlags =
    vk::MemoryPropertyFlags::from_raw(vk::MemoryPropertyFlags::HOST_VISIBLE.as_raw() | vk::MemoryPropertyFlags::HOST_CACHED.as_raw());

#[derive(Clone, Copy)]
pub(super) struct DirectBuffer {
    pub(super) buffer: vk::Buffer,
    pub(super) base: usize,
    memory: vk::DeviceMemory,
    coherent: bool,
}

pub(super) struct DirectMemory {
    owner: Arc<DeviceOwner>,
    properties: vk::PhysicalDeviceMemoryProperties,
    buffers: Mutex<HashMap<usize, DirectBuffer>>,
}

impl DirectMemory {
    pub(super) fn new(core: &Core) -> Option<Arc<Self>> {
        if find_memory(&core.memory, u32::MAX, CACHED).is_none() {
            log::info!("the GPU has no cached host memory, software frames are copied");
            return None;
        }
        Some(Arc::new(Self { owner: core.owner.clone(), properties: core.memory, buffers: Mutex::new(HashMap::new()) }))
    }

    fn buffers(&self) -> MutexGuard<'_, HashMap<usize, DirectBuffer>> {
        self.buffers.lock().unwrap_or_else(|e| e.into_inner())
    }

    pub(super) fn allocate(self: &Arc<Self>, size: usize) -> Option<Box<dyn PictureMemory>> {
        let created = unsafe {
            create_host_buffer(
                &self.owner.device,
                &self.properties,
                size as u64,
                vk::BufferUsageFlags::TRANSFER_SRC,
                &[CACHED | vk::MemoryPropertyFlags::HOST_COHERENT, CACHED],
            )
        };
        let HostBuffer { buffer, memory, mapped, flags } = match created {
            Ok(created) => created,
            Err(error) => {
                log::warn!("decoding into regular memory: {error}");
                return None;
            }
        };
        let coherent = flags.contains(vk::MemoryPropertyFlags::HOST_COHERENT);
        let direct = DirectBuffer { buffer, base: mapped as usize, memory, coherent };
        self.buffers().insert(direct.base, direct);
        Some(Box::new(DirectPicture { owner: self.clone(), direct }))
    }

    pub(super) fn locate(&self, frame: &Frame) -> Option<DirectBuffer> {
        let base = frame.backing()? as usize;
        self.buffers().get(&base).copied()
    }

    pub(super) fn flush(&self, direct: &DirectBuffer) -> Result<(), vk::Result> {
        if direct.coherent {
            return Ok(());
        }
        let range = vk::MappedMemoryRange::default().memory(direct.memory).size(vk::WHOLE_SIZE);
        unsafe { self.owner.device.flush_mapped_memory_ranges(&[range]) }
    }
}

struct DirectPicture {
    owner: Arc<DirectMemory>,
    direct: DirectBuffer,
}

impl PictureMemory for DirectPicture {
    fn data(&self) -> *mut u8 {
        self.direct.base as *mut u8
    }
}

impl Drop for DirectPicture {
    fn drop(&mut self) {
        self.owner.buffers().remove(&self.direct.base);
        let device = &self.owner.owner.device;
        unsafe {
            device.unmap_memory(self.direct.memory);
            device.destroy_buffer(self.direct.buffer, None);
            device.free_memory(self.direct.memory, None);
        }
    }
}

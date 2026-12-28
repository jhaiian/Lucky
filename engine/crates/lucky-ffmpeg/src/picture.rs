use std::ffi::{c_int, c_void};
use std::ptr;
use std::sync::{Arc, Mutex, MutexGuard, Weak};

use lucky_ffmpeg_sys as sys;

const PLANES: usize = 4;
const ALIGNMENT: usize = 64;
const PADDING: usize = 16 + ALIGNMENT - 1;

pub trait PictureMemory: Send {
    fn data(&self) -> *mut u8;
}

pub type AllocatePicture = Box<dyn Fn(usize) -> Option<Box<dyn PictureMemory>> + Send + Sync>;

struct HeapMemory(*mut u8);

unsafe impl Send for HeapMemory {}

impl HeapMemory {
    fn allocate(size: usize) -> Option<Box<dyn PictureMemory>> {
        let data = unsafe { sys::av_mallocz(size) } as *mut u8;
        if data.is_null() {
            return None;
        }
        Some(Box::new(Self(data)))
    }
}

impl PictureMemory for HeapMemory {
    fn data(&self) -> *mut u8 {
        self.0
    }
}

impl Drop for HeapMemory {
    fn drop(&mut self) {
        unsafe { sys::av_free(self.0.cast()) };
    }
}

struct Picture {
    memory: Box<dyn PictureMemory>,
    size: usize,
}

struct Pool {
    allocate: AllocatePicture,
    idle: Mutex<Vec<Picture>>,
}

impl Pool {
    fn new(allocate: AllocatePicture) -> Arc<Self> {
        Arc::new(Self { allocate, idle: Mutex::new(Vec::new()) })
    }

    fn heap() -> Arc<Self> {
        Self::new(Box::new(HeapMemory::allocate))
    }

    fn idle(&self) -> MutexGuard<'_, Vec<Picture>> {
        self.idle.lock().unwrap_or_else(|e| e.into_inner())
    }

    fn reuse(&self, size: usize) -> Option<Picture> {
        let mut idle = self.idle();
        idle.retain(|picture| picture.size == size);
        idle.pop()
    }

    fn take(&self, size: usize) -> Option<Picture> {
        if let Some(picture) = self.reuse(size) {
            return Some(picture);
        }
        let memory = (self.allocate)(size).or_else(|| HeapMemory::allocate(size))?;
        Some(Picture { memory, size })
    }
}

struct Lease {
    picture: Picture,
    pool: Weak<Pool>,
}

unsafe extern "C" fn release(lease: *mut c_void, _data: *mut u8) {
    let Lease { picture, pool } = *unsafe { Box::from_raw(lease as *mut Lease) };
    if let Some(pool) = pool.upgrade() {
        pool.idle().push(picture);
    }
}

struct Layout {
    linesizes: [c_int; PLANES],
    offsets: [usize; PLANES],
    planes: usize,
    size: usize,
}

impl Layout {
    unsafe fn of(context: *mut sys::AVCodecContext, frame: &sys::AVFrame) -> Option<Self> {
        let format = sys::AVPixelFormat(frame.format);
        let (mut width, mut height) = (frame.width, frame.height);
        let mut aligns = [1 as c_int; sys::AV_NUM_DATA_POINTERS as usize];
        let mut linesizes = [0 as c_int; PLANES];
        let mut sizes = [0usize; PLANES];
        unsafe {
            sys::avcodec_align_dimensions2(context, &mut width, &mut height, aligns.as_mut_ptr());
            loop {
                if sys::av_image_fill_linesizes(linesizes.as_mut_ptr(), format, width) < 0 {
                    return None;
                }
                if linesizes.iter().zip(&aligns).all(|(linesize, align)| linesize % align == 0) {
                    break;
                }
                width += width & !(width - 1);
            }
            let strides = linesizes.map(|linesize| linesize as isize);
            if sys::av_image_fill_plane_sizes(sizes.as_mut_ptr(), format, height, strides.as_ptr().cast()) < 0 {
                return None;
            }
        }
        let planes = sizes.iter().take_while(|size| **size > 0).count();
        if planes == 0 {
            return None;
        }
        let mut offsets = [0; PLANES];
        let mut size = 0;
        for index in 0..planes {
            offsets[index] = size;
            size = (size + sizes[index] + PADDING).next_multiple_of(ALIGNMENT);
        }
        Some(Self { linesizes, offsets, planes, size })
    }
}

pub struct PictureSource {
    pool: Mutex<Arc<Pool>>,
}

impl Default for PictureSource {
    fn default() -> Self {
        Self { pool: Mutex::new(Pool::heap()) }
    }
}

impl PictureSource {
    pub fn publish(&self, allocate: AllocatePicture) {
        self.replace(Pool::new(allocate));
    }

    pub fn withdraw(&self) {
        self.replace(Pool::heap());
    }

    fn replace(&self, pool: Arc<Pool>) {
        *self.pool.lock().unwrap_or_else(|e| e.into_inner()) = pool;
    }

    fn pool(&self) -> Arc<Pool> {
        self.pool.lock().unwrap_or_else(|e| e.into_inner()).clone()
    }

    unsafe fn fill(&self, context: *mut sys::AVCodecContext, frame: &mut sys::AVFrame) -> Option<()> {
        let layout = unsafe { Layout::of(context, frame) }?;
        let pool = self.pool();
        let picture = pool.take(layout.size)?;
        let data = picture.memory.data();
        let lease = Box::into_raw(Box::new(Lease { picture, pool: Arc::downgrade(&pool) }));
        let buffer = unsafe { sys::av_buffer_create(data, layout.size, Some(release), lease.cast(), 0) };
        if buffer.is_null() {
            drop(unsafe { Box::from_raw(lease) });
            return None;
        }
        frame.buf[0] = buffer;
        frame.data = [ptr::null_mut(); sys::AV_NUM_DATA_POINTERS as usize];
        frame.linesize = [0; sys::AV_NUM_DATA_POINTERS as usize];
        for index in 0..layout.planes {
            frame.data[index] = unsafe { data.add(layout.offsets[index]) };
            frame.linesize[index] = layout.linesizes[index];
        }
        frame.extended_data = frame.data.as_mut_ptr();
        Some(())
    }
}

pub(crate) unsafe extern "C" fn get_picture(context: *mut sys::AVCodecContext, frame: *mut sys::AVFrame, flags: c_int) -> c_int {
    unsafe {
        let source = &*((*context).opaque as *const PictureSource);
        match source.fill(context, &mut *frame) {
            Some(()) => 0,
            None => sys::avcodec_default_get_buffer2(context, frame, flags),
        }
    }
}

use std::io;
use std::os::fd::{AsRawFd, OwnedFd};
use std::os::raw::{c_int, c_void};

use lucky_ffmpeg_sys as sys;

pub trait MediaReader: Send {
    fn size(&self) -> u64;

    fn read_at(&mut self, position: u64, buffer: &mut [u8], cancelled: &dyn Fn() -> bool) -> io::Result<usize>;
}

enum Backing {
    File(OwnedFd),
    Reader(Box<dyn MediaReader>),
}

pub struct ByteSource {
    backing: Backing,
    position: i64,
    size: Option<i64>,
    seekable: bool,
    budget: Option<u64>,
    abort: Option<Box<dyn Fn() -> bool + Send>>,
}

fn read_file(fd: &OwnedFd, buffer: &mut [u8], position: Option<i64>) -> io::Result<usize> {
    loop {
        let result = unsafe {
            match position {
                Some(position) => {
                    libc::pread64(fd.as_raw_fd(), buffer.as_mut_ptr() as *mut c_void, buffer.len(), position as libc::off64_t)
                }
                None => libc::read(fd.as_raw_fd(), buffer.as_mut_ptr() as *mut c_void, buffer.len()),
            }
        };
        if result >= 0 {
            return Ok(result as usize);
        }
        let error = io::Error::last_os_error();
        if error.kind() != io::ErrorKind::Interrupted {
            return Err(error);
        }
    }
}

impl ByteSource {
    pub fn from_fd(fd: OwnedFd) -> io::Result<Self> {
        let mut stat: libc::stat64 = unsafe { std::mem::zeroed() };
        if unsafe { libc::fstat64(fd.as_raw_fd(), &mut stat) } != 0 {
            return Err(io::Error::last_os_error());
        }
        let regular = (stat.st_mode as u32 & libc::S_IFMT as u32) == libc::S_IFREG as u32;
        let start = if regular { unsafe { libc::lseek64(fd.as_raw_fd(), 0, libc::SEEK_CUR) } } else { 0 };
        Ok(Self {
            backing: Backing::File(fd),
            position: start.max(0),
            size: if regular { Some(stat.st_size as i64) } else { None },
            seekable: regular,
            budget: None,
            abort: None,
        })
    }

    pub fn from_reader(reader: Box<dyn MediaReader>) -> Self {
        let size = reader.size() as i64;
        Self { backing: Backing::Reader(reader), position: 0, size: Some(size), seekable: true, budget: None, abort: None }
    }

    pub fn is_reader(&self) -> bool {
        matches!(self.backing, Backing::Reader(_))
    }

    pub fn set_budget(&mut self, budget: Option<u64>) {
        self.budget = budget;
    }

    pub fn set_abort(&mut self, abort: Option<Box<dyn Fn() -> bool + Send>>) {
        self.abort = abort;
    }

    pub fn size(&self) -> Option<i64> {
        self.size
    }

    pub fn seekable(&self) -> bool {
        self.seekable
    }

    fn read_into(&mut self, buffer: &mut [u8]) -> c_int {
        let cancelled = || self.abort.as_ref().is_some_and(|abort| abort());
        if cancelled() {
            return if self.is_reader() { sys::AVERROR_EXIT } else { sys::AVERROR_EOF };
        }
        let mut length = buffer.len();
        if let Some(left) = self.budget {
            if left == 0 {
                return sys::AVERROR_EOF;
            }
            length = length.min(usize::try_from(left).unwrap_or(usize::MAX));
        }
        let buffer = &mut buffer[..length];
        let result = match &mut self.backing {
            Backing::File(fd) => read_file(fd, buffer, self.seekable.then_some(self.position)),
            Backing::Reader(reader) => reader.read_at(self.position as u64, buffer, &cancelled),
        };
        match result {
            Ok(0) => sys::AVERROR_EOF,
            Ok(count) => {
                self.position += count as i64;
                if let Some(left) = self.budget.as_mut() {
                    *left = left.saturating_sub(count as u64);
                }
                count as c_int
            }
            Err(error) if error.kind() == io::ErrorKind::Interrupted => sys::AVERROR_EXIT,
            Err(error) => sys::AVERROR(error.raw_os_error().unwrap_or(libc::EIO)),
        }
    }

    fn seek_to(&mut self, offset: i64, whence: c_int) -> i64 {
        if whence & sys::AVSEEK_SIZE as c_int != 0 {
            return self.size.unwrap_or(sys::AVERROR(libc::ENOSYS) as i64);
        }
        if !self.seekable {
            return sys::AVERROR(libc::ESPIPE) as i64;
        }
        let target = match whence & !(sys::AVSEEK_FORCE as c_int) {
            libc::SEEK_SET => offset,
            libc::SEEK_CUR => self.position + offset,
            libc::SEEK_END => match self.size {
                Some(size) => size + offset,
                None => return sys::AVERROR(libc::ENOSYS) as i64,
            },
            _ => return sys::AVERROR(libc::EINVAL) as i64,
        };
        if target < 0 {
            return sys::AVERROR(libc::EINVAL) as i64;
        }
        self.position = target;
        target
    }
}

pub(crate) unsafe extern "C" fn read_packet(opaque: *mut c_void, buffer: *mut u8, size: c_int) -> c_int {
    if opaque.is_null() || buffer.is_null() || size <= 0 {
        return sys::AVERROR(libc::EINVAL);
    }
    let source = unsafe { &mut *(opaque as *mut ByteSource) };
    let slice = unsafe { std::slice::from_raw_parts_mut(buffer, size as usize) };
    source.read_into(slice)
}

pub(crate) unsafe extern "C" fn seek(opaque: *mut c_void, offset: i64, whence: c_int) -> i64 {
    if opaque.is_null() {
        return sys::AVERROR(libc::EINVAL) as i64;
    }
    let source = unsafe { &mut *(opaque as *mut ByteSource) };
    source.seek_to(offset, whence)
}

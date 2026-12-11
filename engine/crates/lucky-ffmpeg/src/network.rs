use std::ffi::{CStr, CString};
use std::os::raw::{c_char, c_int};
use std::ptr;
use std::sync::Once;

use lucky_ffmpeg_sys as sys;

const RW_TIMEOUT_US: &str = "20000000";
const RECONNECT_DELAY_MAX_S: &str = "8";

static NETWORK_INIT: Once = Once::new();

pub(crate) fn init() {
    NETWORK_INIT.call_once(|| unsafe {
        sys::avformat_network_init();
    });
}

#[derive(Debug, Clone, Default)]
pub struct NetworkSource {
    pub url: String,
    pub user_agent: Option<String>,
    pub referer: Option<String>,
    pub headers: Vec<(String, String)>,
    pub ca_file: Option<String>,
}

fn clean(value: &str) -> Option<&str> {
    let value = value.trim();
    (!value.is_empty() && !value.contains(['\r', '\n', '\0'])).then_some(value)
}

impl NetworkSource {
    pub fn new(url: impl Into<String>) -> Self {
        Self { url: url.into(), ..Self::default() }
    }

    pub fn is_network_url(url: &str) -> bool {
        let lower = url.trim_start().to_ascii_lowercase();
        lower.starts_with("http://") || lower.starts_with("https://")
    }

    pub fn parse_headers(text: &str) -> Vec<(String, String)> {
        text.lines()
            .filter_map(|line| {
                let (name, value) = line.split_once(':')?;
                let name = clean(name)?;
                let value = clean(value)?;
                name.bytes().all(|b| b.is_ascii_graphic()).then(|| (name.to_string(), value.to_string()))
            })
            .collect()
    }

    fn header_block(&self) -> Option<String> {
        let block: String = self
            .headers
            .iter()
            .filter_map(|(name, value)| Some(format!("{}: {}\r\n", clean(name)?, clean(value)?)))
            .collect();
        (!block.is_empty()).then_some(block)
    }

    pub(crate) fn options(&self) -> Dictionary {
        let mut options = Dictionary::new();
        if let Some(agent) = self.user_agent.as_deref().and_then(clean) {
            options.set(c"user_agent", agent);
        }
        if let Some(referer) = self.referer.as_deref().and_then(clean) {
            options.set(c"referer", referer);
        }
        if let Some(block) = self.header_block() {
            options.set(c"headers", &block);
        }
        if let Some(ca_file) = self.ca_file.as_deref().and_then(clean) {
            options.set(c"ca_file", ca_file);
        }
        options.set(c"tls_verify", "1");
        options.set(c"reconnect", "1");
        options.set(c"reconnect_streamed", "1");
        options.set(c"reconnect_on_network_error", "1");
        options.set(c"reconnect_delay_max", RECONNECT_DELAY_MAX_S);
        options.set(c"rw_timeout", RW_TIMEOUT_US);
        options.set(c"extension_picky", "0");
        options
    }
}

pub(crate) struct Dictionary(*mut sys::AVDictionary);

impl Dictionary {
    pub(crate) fn new() -> Self {
        Self(ptr::null_mut())
    }

    pub(crate) fn set(&mut self, key: &CStr, value: &str) {
        let Ok(value) = CString::new(value) else {
            return;
        };
        unsafe {
            sys::av_dict_set(&mut self.0, key.as_ptr(), value.as_ptr(), 0);
        }
    }

    pub(crate) fn as_mut_ptr(&mut self) -> *mut *mut sys::AVDictionary {
        &mut self.0
    }
}

impl Drop for Dictionary {
    fn drop(&mut self) {
        if !self.0.is_null() {
            unsafe { sys::av_dict_free(&mut self.0) };
        }
    }
}

type IoOpen = unsafe extern "C" fn(
    *mut sys::AVFormatContext,
    *mut *mut sys::AVIOContext,
    *const c_char,
    c_int,
    *mut *mut sys::AVDictionary,
) -> c_int;

pub(crate) struct NetworkHook {
    pub(crate) original: Option<IoOpen>,
    ca_file: Option<CString>,
}

impl NetworkHook {
    pub(crate) fn new(ca_file: Option<&str>) -> Self {
        Self { original: None, ca_file: ca_file.and_then(clean).and_then(|path| CString::new(path).ok()) }
    }
}

pub(crate) unsafe extern "C" fn hooked_io_open(
    context: *mut sys::AVFormatContext,
    pb: *mut *mut sys::AVIOContext,
    url: *const c_char,
    flags: c_int,
    options: *mut *mut sys::AVDictionary,
) -> c_int {
    if context.is_null() {
        return sys::AVERROR(libc::EINVAL);
    }
    let hook = unsafe { (*context).opaque } as *const NetworkHook;
    if hook.is_null() {
        return sys::AVERROR(libc::EINVAL);
    }
    let hook = unsafe { &*hook };
    let Some(original) = hook.original else {
        return sys::AVERROR(libc::ENOSYS);
    };
    let mut local: *mut sys::AVDictionary = ptr::null_mut();
    let target = if options.is_null() { &mut local as *mut *mut sys::AVDictionary } else { options };
    if let Some(ca_file) = hook.ca_file.as_ref() {
        unsafe { sys::av_dict_set(target, c"ca_file".as_ptr(), ca_file.as_ptr(), sys::AV_DICT_DONT_OVERWRITE as c_int) };
    }
    let code = unsafe { original(context, pb, url, flags, target) };
    if !local.is_null() {
        unsafe { sys::av_dict_free(&mut local) };
    }
    code
}

use std::ffi::{CStr, c_void};
use std::sync::OnceLock;
use std::time::Duration;

type GetManagerFn = unsafe extern "C" fn() -> *mut c_void;
type CreateSessionFn = unsafe extern "C" fn(*mut c_void, *const i32, usize, i64) -> *mut c_void;
type ReportFn = unsafe extern "C" fn(*mut c_void, i64) -> i32;
type CloseSessionFn = unsafe extern "C" fn(*mut c_void);

#[derive(Clone, Copy)]
struct Functions {
    get_manager: GetManagerFn,
    create_session: CreateSessionFn,
    report: ReportFn,
    close_session: CloseSessionFn,
}

fn functions() -> Option<Functions> {
    static FUNCTIONS: OnceLock<Option<Functions>> = OnceLock::new();
    *FUNCTIONS.get_or_init(|| unsafe {
        let library = libc::dlopen(c"libandroid.so".as_ptr(), libc::RTLD_NOW | libc::RTLD_NOLOAD);
        if library.is_null() {
            return None;
        }
        let symbol = |name: &CStr| {
            let address = libc::dlsym(library, name.as_ptr());
            (!address.is_null()).then_some(address)
        };
        Some(Functions {
            get_manager: std::mem::transmute::<*mut c_void, GetManagerFn>(symbol(c"APerformanceHint_getManager")?),
            create_session: std::mem::transmute::<*mut c_void, CreateSessionFn>(symbol(c"APerformanceHint_createSession")?),
            report: std::mem::transmute::<*mut c_void, ReportFn>(symbol(c"APerformanceHint_reportActualWorkDuration")?),
            close_session: std::mem::transmute::<*mut c_void, CloseSessionFn>(symbol(c"APerformanceHint_closeSession")?),
        })
    })
}

pub struct PerformanceHint {
    functions: Functions,
    session: *mut c_void,
}

impl PerformanceHint {
    pub fn new(threads: &[i32], target: Duration) -> Option<Self> {
        let functions = functions()?;
        let session = unsafe {
            let manager = (functions.get_manager)();
            if manager.is_null() {
                return None;
            }
            (functions.create_session)(manager, threads.as_ptr(), threads.len(), target.as_nanos() as i64)
        };
        (!session.is_null()).then_some(Self { functions, session })
    }

    pub fn report(&self, worked: Duration) {
        unsafe { (self.functions.report)(self.session, worked.as_nanos().max(1) as i64) };
    }
}

impl Drop for PerformanceHint {
    fn drop(&mut self) {
        unsafe { (self.functions.close_session)(self.session) };
    }
}

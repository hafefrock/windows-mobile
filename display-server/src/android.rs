//! Jembatan JNI untuk `com.example.data.WaylandNative` dan sink `ANativeWindow`.

use std::{
    ffi::c_void,
    panic::{catch_unwind, AssertUnwindSafe},
    path::PathBuf,
    sync::Mutex,
};

use jni::{
    objects::{JClass, JObject, JString},
    sys::{jboolean, jdouble, jint, jlong, jstring, JNI_FALSE, JNI_TRUE},
    JNIEnv,
};

use crate::{input, render::argb_to_rgba_bytes, Command, Config, DisplayServer, FrameSink};

#[repr(C)]
struct ANativeWindowBuffer {
    width: i32,
    height: i32,
    stride: i32,
    format: i32,
    bits: *mut c_void,
    reserved: [u32; 6],
}

#[cfg_attr(target_os = "android", link(name = "android"))]
extern "C" {
    fn ANativeWindow_fromSurface(env: *mut jni::sys::JNIEnv, surface: jni::sys::jobject) -> *mut c_void;
    fn ANativeWindow_release(window: *mut c_void);
    fn ANativeWindow_setBuffersGeometry(window: *mut c_void, width: i32, height: i32, format: i32) -> i32;
    fn ANativeWindow_lock(window: *mut c_void, out: *mut ANativeWindowBuffer, bounds: *mut c_void) -> i32;
    fn ANativeWindow_unlockAndPost(window: *mut c_void) -> i32;
}

/// `WINDOW_FORMAT_RGBX_8888`
const FORMAT_RGBX_8888: i32 = 2;

struct AndroidSink {
    window: *mut c_void,
}

// SAFETY: ANativeWindow aman dipakai dari thread lain selama referensinya dipegang (acquire/release).
unsafe impl Send for AndroidSink {}

impl AndroidSink {
    fn from_surface(env: &JNIEnv, surface: &JObject) -> Option<Self> {
        // SAFETY: env dan surface valid selama pemanggilan JNI ini.
        let window = unsafe { ANativeWindow_fromSurface(env.get_raw(), surface.as_raw()) };
        if window.is_null() {
            return None;
        }
        // 0,0 = pertahankan ukuran bawaan Surface; hanya format piksel yang diatur.
        unsafe { ANativeWindow_setBuffersGeometry(window, 0, 0, FORMAT_RGBX_8888) };
        Some(AndroidSink { window })
    }
}

impl Drop for AndroidSink {
    fn drop(&mut self) {
        // SAFETY: window diperoleh dari ANativeWindow_fromSurface (sudah di-acquire).
        unsafe { ANativeWindow_release(self.window) };
    }
}

impl FrameSink for AndroidSink {
    fn present(&mut self, pixels: &[u32], width: u32, height: u32) {
        let mut buf = ANativeWindowBuffer {
            width: 0,
            height: 0,
            stride: 0,
            format: 0,
            bits: std::ptr::null_mut(),
            reserved: [0; 6],
        };
        // SAFETY: window valid; buf diisi oleh sistem selama terkunci.
        unsafe {
            if ANativeWindow_lock(self.window, &mut buf, std::ptr::null_mut()) != 0 {
                return;
            }
            let rows = (height as usize).min(buf.height.max(0) as usize);
            let cols = (width as usize).min(buf.width.max(0) as usize);
            let stride = buf.stride.max(0) as usize;
            let dst = buf.bits as *mut u32;
            if !dst.is_null() {
                for y in 0..rows {
                    let src = &pixels[y * width as usize..y * width as usize + cols];
                    let drow = dst.add(y * stride);
                    for (x, &p) in src.iter().enumerate() {
                        *drow.add(x) = argb_to_rgba_bytes(p);
                    }
                }
            }
            ANativeWindow_unlockAndPost(self.window);
        }
    }
}

static SERVER: Mutex<Option<DisplayServer>> = Mutex::new(None);
static LAST_ERROR: Mutex<String> = Mutex::new(String::new());

fn set_err(msg: impl Into<String>) {
    if let Ok(mut e) = LAST_ERROR.lock() {
        *e = msg.into();
    }
}

fn with_server<R>(default: R, f: impl FnOnce(&DisplayServer) -> R) -> R {
    match SERVER.lock() {
        Ok(g) => match g.as_ref() {
            Some(s) => f(s),
            None => default,
        },
        Err(_) => default,
    }
}

fn guard<R>(default: R, f: impl FnOnce() -> R) -> R {
    catch_unwind(AssertUnwindSafe(f)).unwrap_or_else(|_| {
        set_err("panic di thread JNI");
        default
    })
}

fn jstr(env: &mut JNIEnv, s: &JString) -> String {
    env.get_string(s).map(|v| v.into()).unwrap_or_default()
}

fn ret_str(env: &mut JNIEnv, s: &str) -> jstring {
    env.new_string(s).map(|j| j.into_raw()).unwrap_or(std::ptr::null_mut())
}

/// Mulai compositor. Mengembalikan string kosong bila sukses, atau pesan galat.
#[no_mangle]
pub extern "system" fn Java_com_example_data_WaylandNative_nativeStart(
    mut env: JNIEnv,
    _class: JClass,
    runtime_dir: JString,
    socket_name: JString,
    xkb_root: JString,
    width: jint,
    height: jint,
    scale: jint,
) -> jstring {
    let dir = jstr(&mut env, &runtime_dir);
    let name = jstr(&mut env, &socket_name);
    let xkb = jstr(&mut env, &xkb_root);
    let msg = guard("panic".to_string(), move || {
        let mut g = match SERVER.lock() {
            Ok(g) => g,
            Err(_) => return "mutex rusak".to_string(),
        };
        if g.is_some() {
            return String::new();
        }
        if !xkb.is_empty() {
            std::env::set_var("XKB_CONFIG_ROOT", &xkb);
        }
        match DisplayServer::start(Config {
            runtime_dir: PathBuf::from(dir),
            socket_name: name,
            width,
            height,
            scale,
        }) {
            Ok(s) => {
                *g = Some(s);
                String::new()
            }
            Err(e) => {
                set_err(e.clone());
                e
            }
        }
    });
    ret_str(&mut env, &msg)
}

#[no_mangle]
pub extern "system" fn Java_com_example_data_WaylandNative_nativeStop(_env: JNIEnv, _class: JClass) {
    guard((), || {
        if let Ok(mut g) = SERVER.lock() {
            if let Some(mut s) = g.take() {
                s.stop();
            }
        }
    });
}

#[no_mangle]
pub extern "system" fn Java_com_example_data_WaylandNative_nativeIsRunning(_env: JNIEnv, _class: JClass) -> jboolean {
    guard(JNI_FALSE, || with_server(JNI_FALSE, |_| JNI_TRUE))
}

/// JSON: `{"version":N,"windows":[{"id":1,"title":"..","app_id":"..","width":..,"height":..}]}`
#[no_mangle]
pub extern "system" fn Java_com_example_data_WaylandNative_nativeWindows(mut env: JNIEnv, _class: JClass) -> jstring {
    let json = guard(String::from("{\"version\":0,\"windows\":[]}"), || {
        with_server(String::from("{\"version\":0,\"windows\":[]}"), |s| {
            serde_json::json!({ "version": s.windows_version(), "windows": s.windows() }).to_string()
        })
    });
    ret_str(&mut env, &json)
}

/// Pasang `Surface` sebagai tujuan gambar jendela `id` (atau lepas bila `surface` null).
#[no_mangle]
pub extern "system" fn Java_com_example_data_WaylandNative_nativeAttachSurface(
    env: JNIEnv,
    _class: JClass,
    id: jint,
    surface: JObject,
) -> jboolean {
    guard(JNI_FALSE, || {
        let sink: Option<Box<dyn FrameSink>> = if surface.as_raw().is_null() {
            None
        } else {
            match AndroidSink::from_surface(&env, &surface) {
                Some(s) => Some(Box::new(s)),
                None => {
                    set_err("ANativeWindow_fromSurface gagal");
                    return JNI_FALSE;
                }
            }
        };
        with_server(JNI_FALSE, |s| {
            s.send(Command::SetSink(id as u32, sink));
            JNI_TRUE
        })
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_data_WaylandNative_nativeResize(
    _env: JNIEnv,
    _class: JClass,
    id: jint,
    width: jint,
    height: jint,
) {
    guard((), || with_server((), |s| s.send(Command::Resize(id as u32, width, height))));
}

#[no_mangle]
pub extern "system" fn Java_com_example_data_WaylandNative_nativePointerMotion(
    _env: JNIEnv,
    _class: JClass,
    id: jint,
    x: jdouble,
    y: jdouble,
) {
    guard((), || with_server((), |s| s.send(Command::PointerMotion(id as u32, x, y))));
}

#[no_mangle]
pub extern "system" fn Java_com_example_data_WaylandNative_nativePointerRelative(
    _env: JNIEnv,
    _class: JClass,
    dx: jdouble,
    dy: jdouble,
) {
    guard((), || with_server((), |s| s.send(Command::PointerRelative(dx, dy))));
}

/// `button`: 0 = kiri, 1 = kanan, 2 = tengah.
#[no_mangle]
pub extern "system" fn Java_com_example_data_WaylandNative_nativePointerButton(
    _env: JNIEnv,
    _class: JClass,
    button: jint,
    pressed: jboolean,
) {
    let code = match button {
        1 => input::BTN_RIGHT,
        2 => input::BTN_MIDDLE,
        _ => input::BTN_LEFT,
    };
    guard((), || with_server((), |s| s.send(Command::PointerButton(code, pressed != JNI_FALSE))));
}

#[no_mangle]
pub extern "system" fn Java_com_example_data_WaylandNative_nativePointerAxis(
    _env: JNIEnv,
    _class: JClass,
    dx: jdouble,
    dy: jdouble,
) {
    guard((), || with_server((), |s| s.send(Command::PointerAxis(dx, dy))));
}

/// Tombol dari `KeyEvent.getKeyCode()`. Mengembalikan true bila dikenali.
#[no_mangle]
pub extern "system" fn Java_com_example_data_WaylandNative_nativeKey(
    _env: JNIEnv,
    _class: JClass,
    android_key: jint,
    pressed: jboolean,
) -> jboolean {
    guard(JNI_FALSE, || match input::android_to_evdev(android_key) {
        Some(code) => with_server(JNI_FALSE, |s| {
            s.send(Command::Key(code, pressed != JNI_FALSE));
            JNI_TRUE
        }),
        None => JNI_FALSE,
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_data_WaylandNative_nativeText(
    mut env: JNIEnv,
    _class: JClass,
    text: JString,
) {
    let t = jstr(&mut env, &text);
    guard((), || with_server((), |s| s.send(Command::Text(t))));
}

#[no_mangle]
pub extern "system" fn Java_com_example_data_WaylandNative_nativeFocus(_env: JNIEnv, _class: JClass, id: jint) {
    guard((), || with_server((), |s| s.send(Command::Focus(id as u32))));
}

#[no_mangle]
pub extern "system" fn Java_com_example_data_WaylandNative_nativeClose(_env: JNIEnv, _class: JClass, id: jint) {
    guard((), || with_server((), |s| s.send(Command::Close(id as u32))));
}

#[no_mangle]
pub extern "system" fn Java_com_example_data_WaylandNative_nativeSetClipboard(
    mut env: JNIEnv,
    _class: JClass,
    text: JString,
) {
    let t = jstr(&mut env, &text);
    guard((), || with_server((), |s| s.send(Command::SetClipboard(t))));
}

/// Teks clipboard terakhir dari klien Linux (atau null).
#[no_mangle]
pub extern "system" fn Java_com_example_data_WaylandNative_nativeClipboard(mut env: JNIEnv, _class: JClass) -> jstring {
    let text = guard(None, || {
        with_server(None, |s| s.shared.clipboard.lock().ok().and_then(|g| g.clone()))
    });
    match text {
        Some(t) => ret_str(&mut env, &t),
        None => std::ptr::null_mut(),
    }
}

#[no_mangle]
pub extern "system" fn Java_com_example_data_WaylandNative_nativeClipboardVersion(
    _env: JNIEnv,
    _class: JClass,
) -> jlong {
    guard(0, || {
        with_server(0, |s| s.shared.clipboard_version.load(std::sync::atomic::Ordering::SeqCst) as jlong)
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_data_WaylandNative_nativeLastError(mut env: JNIEnv, _class: JClass) -> jstring {
    let mut msg = LAST_ERROR.lock().map(|g| g.clone()).unwrap_or_default();
    if msg.is_empty() {
        msg = with_server(String::new(), |s| s.shared.last_error.lock().map(|g| g.clone()).unwrap_or_default());
    }
    ret_str(&mut env, &msg)
}

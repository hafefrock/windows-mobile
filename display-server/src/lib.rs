//! Display server Wayland Windows Mobile (Phase 6).
//!
//! Compositor perangkat lunak berbasis Smithay: klien Linux (di dalam PRoot/chroot) terhubung lewat
//! socket Wayland, tiap `xdg_toplevel` menjadi jendela terpisah yang digambar ke sebuah [`FrameSink`]
//! (di Android: `ANativeWindow` milik `SurfaceView` jendela itu).

pub mod input;
mod pointer;
pub mod render;
pub mod server;
pub mod state;
mod unicode;

#[cfg(feature = "android-api")]
mod android;

pub use server::{Command, Config, DisplayServer};
pub use state::{FrameSink, Shared, WindowInfo};

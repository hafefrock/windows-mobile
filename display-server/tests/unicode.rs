//! Teks non-ASCII: klien menerjemahkan tombol memakai keymap yang dikirim compositor.
use std::{io::Read, os::unix::net::UnixStream, thread::sleep, time::Duration};

use smithay::input::keyboard::xkb;
use wayland_client::{
    globals::{registry_queue_init, GlobalListContents},
    protocol::{wl_compositor::WlCompositor, wl_keyboard::{self, WlKeyboard}, wl_registry::WlRegistry, wl_seat::WlSeat, wl_surface::WlSurface},
    Connection, Dispatch, QueueHandle, WEnum,
};
use wayland_protocols::xdg::shell::client::{xdg_surface::{self, XdgSurface}, xdg_toplevel::XdgToplevel, xdg_wm_base::XdgWmBase};
use winmobile_display::{Command, Config, DisplayServer};

#[derive(Default)]
struct App {
    state: Option<xkb::State>,
    typed: String,
}

impl Dispatch<WlRegistry, GlobalListContents> for App {
    fn event(_: &mut Self, _: &WlRegistry, _: wayland_client::protocol::wl_registry::Event, _: &GlobalListContents, _: &Connection, _: &QueueHandle<Self>) {}
}
macro_rules! noop {
    ($($t:ty),*) => {$( impl Dispatch<$t, ()> for App {
        fn event(_: &mut Self, _: &$t, _: <$t as wayland_client::Proxy>::Event, _: &(), _: &Connection, _: &QueueHandle<Self>) {}
    } )*};
}
noop!(WlCompositor, WlSurface, XdgWmBase, XdgToplevel, WlSeat);
impl Dispatch<XdgSurface, ()> for App {
    fn event(_: &mut Self, s: &XdgSurface, e: xdg_surface::Event, _: &(), _: &Connection, _: &QueueHandle<Self>) {
        if let xdg_surface::Event::Configure { serial } = e { s.ack_configure(serial); }
    }
}
impl Dispatch<WlKeyboard, ()> for App {
    fn event(app: &mut Self, _: &WlKeyboard, e: wl_keyboard::Event, _: &(), _: &Connection, _: &QueueHandle<Self>) {
        match e {
            wl_keyboard::Event::Keymap { fd, size, .. } => {
                let mut buf = vec![0; size as usize];
                let mut file = std::fs::File::from(fd);
                use std::os::unix::fs::FileExt;
                if file.read_exact_at(&mut buf, 0).is_err() { let _ = file.read_exact(&mut buf); }
                while buf.last() == Some(&0) { buf.pop(); }
                let ctx = xkb::Context::new(xkb::CONTEXT_NO_FLAGS);
                let map = xkb::Keymap::new_from_string(&ctx, String::from_utf8(buf).unwrap(), xkb::KEYMAP_FORMAT_TEXT_V1, xkb::KEYMAP_COMPILE_NO_FLAGS).unwrap();
                app.state = Some(xkb::State::new(&map));
            }
            wl_keyboard::Event::Modifiers { mods_depressed, mods_latched, mods_locked, group, .. } => {
                if let Some(s) = app.state.as_mut() { s.update_mask(mods_depressed, mods_latched, mods_locked, 0, 0, group); }
            }
            wl_keyboard::Event::Key { key, state: WEnum::Value(wl_keyboard::KeyState::Pressed), .. } => {
                if let Some(s) = app.state.as_ref() { app.typed.push_str(&s.key_get_utf8(xkb::Keycode::new(key + 8))); }
            }
            _ => {}
        }
    }
}

#[test]
fn unicode_text_reaches_client() {
    let dir = tempfile::tempdir().unwrap();
    let srv = DisplayServer::start(Config { runtime_dir: dir.path().into(), socket_name: "wayland-u".into(), width: 200, height: 100, scale: 1 }).unwrap();
    let conn = Connection::from_socket(UnixStream::connect(&srv.socket_path).unwrap()).unwrap();
    let (globals, mut queue) = registry_queue_init::<App>(&conn).unwrap();
    let qh = queue.handle();
    let compositor: WlCompositor = globals.bind(&qh, 1..=6, ()).unwrap();
    let base: XdgWmBase = globals.bind(&qh, 1..=6, ()).unwrap();
    let seat: WlSeat = globals.bind(&qh, 1..=7, ()).unwrap();
    seat.get_keyboard(&qh, ());
    let surface = compositor.create_surface(&qh, ());
    let _toplevel = base.get_xdg_surface(&surface, &qh, ()).get_toplevel(&qh, ());
    surface.commit();
    let mut app = App::default();
    for _ in 0..3 { queue.roundtrip(&mut app).unwrap(); sleep(Duration::from_millis(50)); }

    let text = "Aé ñ 日本 😀 ok é";
    srv.send(Command::Text(text.into()));
    for _ in 0..50 {
        queue.roundtrip(&mut app).unwrap();
        if app.typed.chars().count() >= text.chars().count() { break; }
        sleep(Duration::from_millis(20));
    }
    assert_eq!(app.typed, text);
}

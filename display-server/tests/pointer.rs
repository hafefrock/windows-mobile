//! Kunci kursor + gerakan relatif, seperti yang dipakai game.
use std::{io::Write, os::fd::AsFd, os::unix::net::UnixStream, thread::sleep, time::Duration};

use wayland_client::{
    globals::{registry_queue_init, GlobalListContents},
    protocol::{wl_buffer::WlBuffer, wl_compositor::WlCompositor, wl_pointer::{self, WlPointer}, wl_region::WlRegion, wl_registry::WlRegistry, wl_seat::WlSeat, wl_shm::{Format, WlShm}, wl_shm_pool::WlShmPool, wl_surface::WlSurface},
    Connection, Dispatch, QueueHandle,
};
use wayland_protocols::{
    wp::{
        pointer_constraints::zv1::client::{zwp_locked_pointer_v1::{self, ZwpLockedPointerV1}, zwp_pointer_constraints_v1::{Lifetime, ZwpPointerConstraintsV1}},
        relative_pointer::zv1::client::{zwp_relative_pointer_manager_v1::ZwpRelativePointerManagerV1, zwp_relative_pointer_v1::{self, ZwpRelativePointerV1}},
    },
    xdg::shell::client::{xdg_surface::{self, XdgSurface}, xdg_toplevel::XdgToplevel, xdg_wm_base::XdgWmBase},
};
use winmobile_display::{Command, Config, DisplayServer};

#[derive(Default)]
struct App {
    locked: bool,
    relative: Vec<(f64, f64)>,
    motions: usize,
}

impl Dispatch<WlRegistry, GlobalListContents> for App {
    fn event(_: &mut Self, _: &WlRegistry, _: wayland_client::protocol::wl_registry::Event, _: &GlobalListContents, _: &Connection, _: &QueueHandle<Self>) {}
}
macro_rules! noop {
    ($($t:ty),*) => {$( impl Dispatch<$t, ()> for App {
        fn event(_: &mut Self, _: &$t, _: <$t as wayland_client::Proxy>::Event, _: &(), _: &Connection, _: &QueueHandle<Self>) {}
    } )*};
}
noop!(WlCompositor, WlSurface, XdgWmBase, XdgToplevel, WlSeat, WlShm, WlShmPool, WlBuffer, WlRegion, ZwpPointerConstraintsV1, ZwpRelativePointerManagerV1);
impl Dispatch<XdgSurface, ()> for App {
    fn event(_: &mut Self, s: &XdgSurface, e: xdg_surface::Event, _: &(), _: &Connection, _: &QueueHandle<Self>) {
        if let xdg_surface::Event::Configure { serial } = e { s.ack_configure(serial); }
    }
}
impl Dispatch<WlPointer, ()> for App {
    fn event(app: &mut Self, _: &WlPointer, e: wl_pointer::Event, _: &(), _: &Connection, _: &QueueHandle<Self>) {
        if let wl_pointer::Event::Motion { .. } = e { app.motions += 1; }
    }
}
impl Dispatch<ZwpLockedPointerV1, ()> for App {
    fn event(app: &mut Self, _: &ZwpLockedPointerV1, e: zwp_locked_pointer_v1::Event, _: &(), _: &Connection, _: &QueueHandle<Self>) {
        if let zwp_locked_pointer_v1::Event::Locked = e { app.locked = true; }
    }
}
impl Dispatch<ZwpRelativePointerV1, ()> for App {
    fn event(app: &mut Self, _: &ZwpRelativePointerV1, e: zwp_relative_pointer_v1::Event, _: &(), _: &Connection, _: &QueueHandle<Self>) {
        if let zwp_relative_pointer_v1::Event::RelativeMotion { dx, dy, .. } = e { app.relative.push((dx, dy)); }
    }
}

#[test]
fn lock_and_relative_motion() {
    let dir = tempfile::tempdir().unwrap();
    let srv = DisplayServer::start(Config { runtime_dir: dir.path().into(), socket_name: "wayland-p".into(), width: 200, height: 100, scale: 1 }).unwrap();
    let conn = Connection::from_socket(UnixStream::connect(&srv.socket_path).unwrap()).unwrap();
    let (globals, mut queue) = registry_queue_init::<App>(&conn).unwrap();
    let qh = queue.handle();
    let compositor: WlCompositor = globals.bind(&qh, 1..=6, ()).unwrap();
    let shm: WlShm = globals.bind(&qh, 1..=1, ()).unwrap();
    let base: XdgWmBase = globals.bind(&qh, 1..=6, ()).unwrap();
    let seat: WlSeat = globals.bind(&qh, 1..=7, ()).unwrap();
    let constraints: ZwpPointerConstraintsV1 = globals.bind(&qh, 1..=1, ()).unwrap();
    let relative: ZwpRelativePointerManagerV1 = globals.bind(&qh, 1..=1, ()).unwrap();
    let pointer = seat.get_pointer(&qh, ());
    relative.get_relative_pointer(&pointer, &qh, ());
    let surface = compositor.create_surface(&qh, ());
    let _toplevel = base.get_xdg_surface(&surface, &qh, ()).get_toplevel(&qh, ());
    surface.commit();
    let mut app = App::default();
    queue.roundtrip(&mut app).unwrap();

    let mut file = tempfile::tempfile().unwrap();
    file.write_all(&vec![0xffu8; 200 * 100 * 4]).unwrap();
    let pool = shm.create_pool(file.as_fd(), 200 * 100 * 4, &qh, ());
    let buf = pool.create_buffer(0, 200, 100, 800, Format::Argb8888, &qh, ());
    surface.attach(Some(&buf), 0, 0);
    surface.commit();
    queue.roundtrip(&mut app).unwrap();
    sleep(Duration::from_millis(100));
    let id = srv.windows()[0].id;

    let mut pump = |app: &mut App| {
        for _ in 0..5 {
            sleep(Duration::from_millis(20));
            queue.roundtrip(app).unwrap();
        }
    };
    srv.send(Command::PointerMotion(id, 10.0, 10.0));
    srv.send(Command::PointerMotion(id, 20.0, 20.0));
    pump(&mut app);
    constraints.lock_pointer(&surface, &pointer, None, Lifetime::Persistent, &qh, ());
    pump(&mut app);
    assert!(app.locked, "kursor harus terkunci");

    let before = app.motions;
    srv.send(Command::PointerMotion(id, 50.0, 50.0));
    srv.send(Command::PointerRelative(7.0, -3.0));
    pump(&mut app);
    assert_eq!(app.motions, before, "posisi mutlak tidak dikirim saat terkunci");
    assert_eq!(app.relative.last(), Some(&(7.0, -3.0)));
}

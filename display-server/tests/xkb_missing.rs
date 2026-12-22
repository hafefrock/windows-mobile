//! Proses terpisah: mengubah XKB_CONFIG_ROOT tidak boleh memengaruhi tes lain.
use winmobile_display::{Config, DisplayServer};

#[test]
fn start_fails_gracefully_without_xkb_data() {
    std::env::set_var("XKB_CONFIG_ROOT", "/tidak/ada/xkb");
    let dir = tempfile::tempdir().unwrap();
    let r = DisplayServer::start(Config {
        runtime_dir: dir.path().to_path_buf(),
        socket_name: "wayland-x".into(),
        width: 100,
        height: 100,
        scale: 1,
    });
    let err = r.err().expect("harus gagal, bukan crash");
    assert!(err.contains("XKB"), "{err}");
}

//! Pointer relatif (`zwp_relative_pointer_v1`) dan kunci/kurung kursor (`zwp_pointer_constraints_v1`),
//! dipakai game 3D: saat kursor terkunci, hanya gerakan relatif yang dikirim.

use smithay::{
    delegate_pointer_constraints, delegate_relative_pointer,
    input::pointer::{PointerHandle, RelativeMotionEvent},
    reexports::wayland_server::{protocol::wl_surface::WlSurface, DisplayHandle},
    utils::{Logical, Point},
    wayland::{
        pointer_constraints::{
            with_pointer_constraint, PointerConstraint, PointerConstraintsHandler, PointerConstraintsState,
        },
        relative_pointer::RelativePointerManagerState,
    },
};

use crate::state::State;

/// Daftarkan global kedua protokol.
pub fn register(dh: &DisplayHandle) {
    let _ = RelativePointerManagerState::new::<State>(dh);
    let _ = PointerConstraintsState::new::<State>(dh);
}

impl State {
    /// Aktifkan constraint milik permukaan yang sedang ditunjuk; kembalikan true bila kursor terkunci.
    fn pointer_locked(&mut self) -> bool {
        let Some(pointer) = self.seat.get_pointer() else { return false };
        let Some(surface) = pointer.current_focus() else { return false };
        with_pointer_constraint(&surface, &pointer, |constraint| match constraint {
            Some(c) => {
                if !c.is_active() {
                    c.activate();
                }
                matches!(&*c, PointerConstraint::Locked(_))
            }
            None => false,
        })
    }

    /// Posisi mutlak dari UI. Diabaikan selama kursor terkunci.
    pub fn pointer_absolute(&mut self, id: u32, x_px: f64, y_px: f64) {
        if self.pointer_locked() {
            return;
        }
        self.pointer_motion(id, x_px, y_px);
        self.pointer_locked();
    }

    /// Gerakan relatif (piksel fisik) untuk klien yang memintanya.
    pub fn pointer_relative(&mut self, dx_px: f64, dy_px: f64) {
        let Some(pointer) = self.seat.get_pointer() else { return };
        let Some(surface) = pointer.current_focus() else { return };
        let delta: Point<f64, Logical> = (dx_px / self.scale as f64, dy_px / self.scale as f64).into();
        let utime = self.start.elapsed().as_micros() as u64;
        pointer.relative_motion(
            self,
            Some((surface, Point::from((0.0, 0.0)))),
            &RelativeMotionEvent { delta, delta_unaccel: delta, utime },
        );
        pointer.frame(self);
    }
}

impl PointerConstraintsHandler for State {
    fn new_constraint(&mut self, surface: &WlSurface, pointer: &PointerHandle<State>) {
        if pointer.current_focus().as_ref() == Some(surface) {
            with_pointer_constraint(surface, pointer, |c| {
                if let Some(c) = c {
                    c.activate();
                }
            });
        }
    }

    fn cursor_position_hint(
        &mut self,
        _surface: &WlSurface,
        _pointer: &PointerHandle<State>,
        _location: Point<f64, Logical>,
    ) {
    }
}

delegate_relative_pointer!(State);
delegate_pointer_constraints!(State);

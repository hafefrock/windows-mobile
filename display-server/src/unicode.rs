//! Mengetik teks non-ASCII (é, ñ, aksara lain, emoji): pasang sementara keymap XKB yang tombolnya
//! menghasilkan karakter-karakter itu, tekan, lalu kembalikan keymap US.

use smithay::input::keyboard::XkbConfig;

use crate::state::State;

/// Jumlah karakter per keymap sementara (keycode XKB 9..=208).
const BATCH: usize = 200;

/// Keymap minimal mandiri (tanpa `include`): tombol ke-i menghasilkan `chars[i]`.
fn keymap_for(chars: &[char]) -> String {
    let mut codes = String::new();
    let mut symbols = String::new();
    for (i, c) in chars.iter().enumerate() {
        codes.push_str(&format!("<U{i:03}> = {};\n", i + 9));
        symbols.push_str(&format!("key <U{i:03}> {{ [ U{:04X} ] }};\n", *c as u32));
    }
    format!(
        "xkb_keymap {{\n\
         xkb_keycodes \"wm\" {{\nminimum = 8;\nmaximum = 255;\n{codes}}};\n\
         xkb_types \"wm\" {{\ntype \"ONE_LEVEL\" {{ modifiers = none; level_name[Level1] = \"Any\"; }};\n}};\n\
         xkb_compatibility \"wm\" {{ }};\n\
         xkb_symbols \"wm\" {{\n{symbols}}};\n\
         }};\n"
    )
}

impl State {
    /// Ketik teks apa pun. ASCII lewat tombol US biasa, sisanya lewat keymap sementara.
    pub fn type_unicode(&mut self, text: &str) {
        let mut pending: Vec<char> = Vec::new();
        for c in text.chars() {
            if crate::input::char_to_evdev(c).is_some() {
                self.flush_unicode(&mut pending);
                self.type_text(c.encode_utf8(&mut [0; 4]));
            } else if !c.is_control() {
                pending.push(c);
                if pending.len() == BATCH {
                    self.flush_unicode(&mut pending);
                }
            }
        }
        self.flush_unicode(&mut pending);
    }

    fn flush_unicode(&mut self, chars: &mut Vec<char>) {
        if chars.is_empty() {
            return;
        }
        let Some(keyboard) = self.seat.get_keyboard() else {
            chars.clear();
            return;
        };
        match keyboard.set_keymap_from_string(self, keymap_for(chars)) {
            Ok(()) => {
                for i in 0..chars.len() as u32 {
                    // key_evdev menambah 8, jadi evdev 1 = keycode XKB 9.
                    self.key_evdev(i + 1, true);
                    self.key_evdev(i + 1, false);
                }
                if keyboard.set_xkb_config(self, XkbConfig::default()).is_err() {
                    self.shared.set_error("gagal mengembalikan keymap US");
                }
            }
            Err(e) => self.shared.set_error(format!("keymap unicode gagal: {e:?}")),
        }
        chars.clear();
    }
}

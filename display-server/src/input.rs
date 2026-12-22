//! Pemetaan tombol Android → kode evdev (`linux/input-event-codes.h`) dan teks → tombol (layout US).

pub const BTN_LEFT: u32 = 0x110;
pub const BTN_RIGHT: u32 = 0x111;
pub const BTN_MIDDLE: u32 = 0x112;

pub const KEY_LEFTSHIFT: u32 = 42;

/// Kode `KeyEvent.KEYCODE_*` Android → kode evdev. `None` bila tidak dikenal.
pub fn android_to_evdev(code: i32) -> Option<u32> {
    // Huruf A..Z (Android 29..54).
    const LETTERS: [u32; 26] = [
        30, 48, 46, 32, 18, 33, 34, 35, 23, 36, 37, 38, 50, 49, 24, 25, 16, 19, 31, 20, 22, 47, 17, 45, 21, 44,
    ];
    Some(match code {
        29..=54 => LETTERS[(code - 29) as usize],
        // Angka 0..9 (Android 7..16) → evdev: 1=2 ... 9=10, 0=11
        7 => 11,
        8..=16 => (code - 8 + 2) as u32,
        4 => 1,       // BACK → ESC
        111 => 1,     // ESCAPE
        66 => 28,     // ENTER
        160 => 96,    // NUMPAD_ENTER
        67 => 14,     // DEL (backspace)
        112 => 111,   // FORWARD_DEL
        61 => 15,     // TAB
        62 => 57,     // SPACE
        69 => 12,     // MINUS
        70 => 13,     // EQUALS
        71 => 26,     // LEFT_BRACKET
        72 => 27,     // RIGHT_BRACKET
        73 => 43,     // BACKSLASH
        74 => 39,     // SEMICOLON
        75 => 40,     // APOSTROPHE
        76 => 53,     // SLASH
        68 => 41,     // GRAVE
        55 => 51,     // COMMA
        56 => 52,     // PERIOD
        59 => 42,     // SHIFT_LEFT
        60 => 54,     // SHIFT_RIGHT
        113 => 29,    // CTRL_LEFT
        114 => 97,    // CTRL_RIGHT
        57 => 56,     // ALT_LEFT
        58 => 100,    // ALT_RIGHT
        117 => 125,   // META_LEFT
        118 => 126,   // META_RIGHT
        115 => 58,    // CAPS_LOCK
        82 => 127,    // MENU
        19 => 103,    // DPAD_UP
        20 => 108,    // DPAD_DOWN
        21 => 105,    // DPAD_LEFT
        22 => 106,    // DPAD_RIGHT
        122 => 102,   // MOVE_HOME
        123 => 107,   // MOVE_END
        92 => 104,    // PAGE_UP
        93 => 109,    // PAGE_DOWN
        124 => 110,   // INSERT
        131..=140 => (code - 131 + 59) as u32, // F1..F10
        141 => 87,    // F11
        142 => 88,    // F12
        143 => 69,    // NUM_LOCK
        // Numpad 0..9 (Android 144..153)
        144 => 82,
        145 => 79,
        146 => 80,
        147 => 81,
        148 => 75,
        149 => 76,
        150 => 77,
        151 => 71,
        152 => 72,
        153 => 73,
        154 => 98,    // NUMPAD_DIVIDE
        155 => 55,    // NUMPAD_MULTIPLY
        156 => 74,    // NUMPAD_SUBTRACT
        157 => 78,    // NUMPAD_ADD
        158 => 83,    // NUMPAD_DOT
        _ => return None,
    })
}

/// Karakter ASCII → (kode evdev, perlu Shift) pada layout US. `None` untuk karakter di luar ASCII cetak.
pub fn char_to_evdev(c: char) -> Option<(u32, bool)> {
    const ROW_NUM: [u32; 10] = [11, 2, 3, 4, 5, 6, 7, 8, 9, 10]; // '0'..'9'
    const LETTERS: [u32; 26] = [
        30, 48, 46, 32, 18, 33, 34, 35, 23, 36, 37, 38, 50, 49, 24, 25, 16, 19, 31, 20, 22, 47, 17, 45, 21, 44,
    ];
    Some(match c {
        'a'..='z' => (LETTERS[(c as u8 - b'a') as usize], false),
        'A'..='Z' => (LETTERS[(c as u8 - b'A') as usize], true),
        '0'..='9' => (ROW_NUM[(c as u8 - b'0') as usize], false),
        ' ' => (57, false),
        '\n' | '\r' => (28, false),
        '\t' => (15, false),
        '-' => (12, false),
        '_' => (12, true),
        '=' => (13, false),
        '+' => (13, true),
        '[' => (26, false),
        '{' => (26, true),
        ']' => (27, false),
        '}' => (27, true),
        '\\' => (43, false),
        '|' => (43, true),
        ';' => (39, false),
        ':' => (39, true),
        '\'' => (40, false),
        '"' => (40, true),
        '`' => (41, false),
        '~' => (41, true),
        ',' => (51, false),
        '<' => (51, true),
        '.' => (52, false),
        '>' => (52, true),
        '/' => (53, false),
        '?' => (53, true),
        '!' => (2, true),
        '@' => (3, true),
        '#' => (4, true),
        '$' => (5, true),
        '%' => (6, true),
        '^' => (7, true),
        '&' => (8, true),
        '*' => (9, true),
        '(' => (10, true),
        ')' => (11, true),
        _ => return None,
    })
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn letters_map() {
        assert_eq!(android_to_evdev(29), Some(30)); // A
        assert_eq!(android_to_evdev(54), Some(44)); // Z
        assert_eq!(android_to_evdev(46), Some(19)); // R (Android 46) → KEY_R
    }

    #[test]
    fn digits_map() {
        assert_eq!(android_to_evdev(7), Some(11)); // 0
        assert_eq!(android_to_evdev(8), Some(2)); // 1
        assert_eq!(android_to_evdev(16), Some(10)); // 9
    }

    #[test]
    fn fkeys_and_misc() {
        assert_eq!(android_to_evdev(131), Some(59)); // F1
        assert_eq!(android_to_evdev(140), Some(68)); // F10
        assert_eq!(android_to_evdev(141), Some(87)); // F11
        assert_eq!(android_to_evdev(66), Some(28));
        assert_eq!(android_to_evdev(9999), None);
    }

    #[test]
    fn text_mapping() {
        assert_eq!(char_to_evdev('a'), Some((30, false)));
        assert_eq!(char_to_evdev('A'), Some((30, true)));
        assert_eq!(char_to_evdev('!'), Some((2, true)));
        assert_eq!(char_to_evdev('0'), Some((11, false)));
        assert_eq!(char_to_evdev('é'), None);
    }
}

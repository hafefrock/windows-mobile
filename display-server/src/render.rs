//! Komposisi piksel perangkat lunak (CPU). Semua piksel berformat ARGB8888 *premultiplied*
//! (`0xAARRGGBB`), sama dengan `wl_shm` `argb8888` pada mesin little-endian.

/// Tekstur satu permukaan Wayland (hasil salinan isi `wl_buffer`).
#[derive(Clone, Default)]
pub struct Tex {
    pub w: usize,
    pub h: usize,
    pub px: Vec<u32>,
}

impl Tex {
    pub fn is_empty(&self) -> bool {
        self.w == 0 || self.h == 0 || self.px.len() < self.w * self.h
    }
}

/// Kanvas tujuan satu jendela.
pub struct Canvas {
    pub w: usize,
    pub h: usize,
    pub px: Vec<u32>,
}

#[inline]
fn blend(src: u32, dst: u32) -> u32 {
    let sa = src >> 24;
    if sa == 255 {
        return src;
    }
    if sa == 0 {
        return dst;
    }
    let inv = 255 - sa;
    let ch = |shift: u32| -> u32 {
        let s = (src >> shift) & 0xff;
        let d = (dst >> shift) & 0xff;
        (s + (d * inv + 127) / 255).min(255)
    };
    (ch(24) << 24) | (ch(16) << 16) | (ch(8) << 8) | ch(0)
}

impl Canvas {
    pub fn new(w: usize, h: usize, bg: u32) -> Self {
        Canvas { w, h, px: vec![bg; w * h] }
    }

    /// Gambar `src` pada (dx, dy) piksel kanvas. Ukuran tujuan = ukuran sumber * num / den
    /// (mis. skala keluaran 2 dan skala buffer 1 → num=2, den=1). Pengambilan sampel *nearest*.
    pub fn blit(&mut self, src: &Tex, dx: i32, dy: i32, num: i32, den: i32) {
        if src.is_empty() || num <= 0 || den <= 0 {
            return;
        }
        let dw = (src.w as i64 * num as i64 / den as i64) as i32;
        let dh = (src.h as i64 * num as i64 / den as i64) as i32;
        let x0 = dx.max(0);
        let y0 = dy.max(0);
        let x1 = (dx + dw).min(self.w as i32);
        let y1 = (dy + dh).min(self.h as i32);
        if x0 >= x1 || y0 >= y1 {
            return;
        }
        for y in y0..y1 {
            let sy = (((y - dy) as i64 * den as i64) / num as i64) as usize;
            let sy = sy.min(src.h - 1);
            let srow = &src.px[sy * src.w..sy * src.w + src.w];
            let drow = &mut self.px[y as usize * self.w..y as usize * self.w + self.w];
            if num == den {
                for x in x0..x1 {
                    let sx = (x - dx) as usize;
                    drow[x as usize] = blend(srow[sx], drow[x as usize]);
                }
            } else {
                for x in x0..x1 {
                    let sx = (((x - dx) as i64 * den as i64) / num as i64) as usize;
                    let sx = sx.min(src.w - 1);
                    drow[x as usize] = blend(srow[sx], drow[x as usize]);
                }
            }
        }
    }
}

/// Konversi satu baris dari format shm ke ARGB premultiplied. `format` adalah
/// salah satu dari: 0 = ARGB8888, 1 = XRGB8888, 2 = ABGR8888, 3 = XBGR8888.
pub fn convert_row(src: &[u8], format: u8, out: &mut [u32]) {
    for (i, o) in out.iter_mut().enumerate() {
        let b = &src[i * 4..i * 4 + 4];
        let v = u32::from_le_bytes([b[0], b[1], b[2], b[3]]);
        *o = match format {
            0 => v,
            1 => v | 0xff00_0000,
            2 => swap_rb(v),
            _ => swap_rb(v) | 0xff00_0000,
        };
    }
}

#[inline]
fn swap_rb(v: u32) -> u32 {
    (v & 0xff00_ff00) | ((v & 0x00ff_0000) >> 16) | ((v & 0x0000_00ff) << 16)
}

/// Susun ulang ARGB (0xAARRGGBB) ke urutan byte R,G,B,A untuk `ANativeWindow` RGBA_8888/RGBX_8888.
#[inline]
pub fn argb_to_rgba_bytes(v: u32) -> u32 {
    // Little-endian: byte0=R, byte1=G, byte2=B, byte3=A  →  u32 = A<<24 | B<<16 | G<<8 | R
    (v & 0xff00_ff00) | ((v >> 16) & 0xff) | ((v & 0xff) << 16)
}

#[cfg(test)]
mod tests {
    use super::*;

    fn tex(w: usize, h: usize, v: u32) -> Tex {
        Tex { w, h, px: vec![v; w * h] }
    }

    #[test]
    fn opaque_copy() {
        let mut c = Canvas::new(4, 4, 0xff00_0000);
        c.blit(&tex(2, 2, 0xffff_0000), 1, 1, 1, 1);
        assert_eq!(c.px[1 * 4 + 1], 0xffff_0000);
        assert_eq!(c.px[0], 0xff00_0000);
        assert_eq!(c.px[3 * 4 + 3], 0xff00_0000);
    }

    #[test]
    fn clipped_negative_offset() {
        let mut c = Canvas::new(3, 3, 0);
        c.blit(&tex(4, 4, 0xff11_2233), -2, -2, 1, 1);
        assert_eq!(c.px[0], 0xff11_2233);
        assert_eq!(c.px[1], 0xff11_2233);
        assert_eq!(c.px[2], 0);
    }

    #[test]
    fn half_transparent_blends() {
        let mut c = Canvas::new(1, 1, 0xff00_00ff);
        // putih 50% premultiplied: a=128, rgb=128
        c.blit(&tex(1, 1, 0x8080_8080), 0, 0, 1, 1);
        let v = c.px[0];
        assert_eq!(v >> 24, 255);
        assert!(((v >> 16) & 0xff) >= 127 && ((v >> 16) & 0xff) <= 129);
        assert!(((v >> 0) & 0xff) >= 254);
    }

    #[test]
    fn upscale_two_times() {
        let mut c = Canvas::new(4, 4, 0);
        let mut t = tex(2, 2, 0);
        t.px[0] = 0xff00_00ff;
        t.px[3] = 0xffff_0000;
        c.blit(&t, 0, 0, 2, 1);
        assert_eq!(c.px[0], 0xff00_00ff);
        assert_eq!(c.px[1], 0xff00_00ff);
        assert_eq!(c.px[4 + 1], 0xff00_00ff);
        assert_eq!(c.px[3 * 4 + 3], 0xffff_0000);
    }

    #[test]
    fn downscale_half() {
        let mut c = Canvas::new(2, 2, 0);
        c.blit(&tex(4, 4, 0xff01_0203), 0, 0, 1, 2);
        assert!(c.px.iter().all(|&p| p == 0xff01_0203));
    }

    #[test]
    fn rows_convert() {
        let src = [0x11, 0x22, 0x33, 0x44];
        let mut o = [0u32; 1];
        convert_row(&src, 0, &mut o);
        assert_eq!(o[0], 0x4433_2211);
        convert_row(&src, 1, &mut o);
        assert_eq!(o[0], 0xff33_2211);
        convert_row(&src, 2, &mut o);
        assert_eq!(o[0], 0x4411_2233);
    }

    #[test]
    fn rgba_swizzle() {
        assert_eq!(argb_to_rgba_bytes(0xff11_2233), 0xff33_2211);
    }
}

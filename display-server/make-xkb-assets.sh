#!/usr/bin/env bash
# Salin data XKB (keymap) dari paket xkb-data ke direktori aset aplikasi.
# libxkbcommon membaca data ini lewat XKB_CONFIG_ROOT saat compositor membuat keymap.
#
# Pemakaian: bash display-server/make-xkb-assets.sh [sumber=/usr/share/X11/xkb] [tujuan=app/src/main/assets/xkb]
set -euo pipefail

SRC="${1:-/usr/share/X11/xkb}"
ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
DST="${2:-$ROOT_DIR/app/src/main/assets/xkb}"

[ -d "$SRC/symbols" ] || { echo "Data XKB tidak ditemukan di $SRC (pasang paket xkb-data)" >&2; exit 1; }

rm -rf "$DST"
mkdir -p "$DST/rules"
# rules/evdev (resolusi path real bila symlink).
cp -L "$SRC/rules/evdev" "$DST/rules/evdev"
for d in keycodes types compat symbols; do
  mkdir -p "$DST/$d"
  cp -rL "$SRC/$d/." "$DST/$d/"
done
# Seluruh layout ikut disalin (±3 MB, terkompresi di APK) supaya pemilih layout bisa ditambah nanti.
echo "XKB siap di $DST ($(du -sh "$DST" | cut -f1))"

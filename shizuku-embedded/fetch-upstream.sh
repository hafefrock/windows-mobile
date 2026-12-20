#!/usr/bin/env bash
# Mengunduh sumber Shizuku (Apache-2.0) pada commit yang DIKUNCI, ke shizuku-embedded/upstream/.
# Dipakai oleh Gradle (task fetchShizukuUpstream) dan CI. Tidak perlu PC: cukup jaringan ke codeload.github.com.
#
# Dua repo upstream:
#   - RikkaApps/Shizuku      : server, starter, common, manager, shell
#   - RikkaApps/Shizuku-API  : aidl, shared, server-shared, rish, provider, api
# SHA Shizuku-API di bawah = gitlink submodule `api` milik Shizuku pada SHIZUKU_SHA
# (supaya pasangannya persis sama dengan yang dibangun upstream).
set -euo pipefail
cd "$(dirname "$0")"

SHIZUKU_SHA="b844bc491f1790c72328e1a8e5b2349f8978f0ea"
API_SHA="a27f6e4151ba7b39965ca47edb2bf0aeed7102e5"
DEST="upstream"

fetch() { # repo sha dir
  local repo="$1" sha="$2" dir="$3"
  if [ -f "$dir/.pinned-$sha" ]; then
    echo "[shizuku-embedded] $repo @ ${sha:0:7} sudah ada"
    return 0
  fi
  echo "[shizuku-embedded] unduh $repo @ ${sha:0:7}"
  rm -rf "$dir"
  mkdir -p "$dir"
  curl -fsSL --retry 3 "https://codeload.github.com/RikkaApps/$repo/tar.gz/$sha" \
    | tar -xz --strip-components=1 -C "$dir"
  touch "$dir/.pinned-$sha"
}

fetch Shizuku "$SHIZUKU_SHA" "$DEST/shizuku"
fetch Shizuku-API "$API_SHA" "$DEST/api"
echo "[shizuku-embedded] selesai"

#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ZIG="${ZIG:-zig}"
CXX="${CXX:-g++}"
OUT="${1:-$ROOT/dist/ADB-Clipboard-Sync.exe}"
BUILD="$ROOT/build/native"

mkdir -p "$BUILD" "$(dirname "$OUT")"
cd "$ROOT"

# The parser tests are host-side and do not require Windows or an Android device.
"$CXX" -std=c++17 -Wall -Wextra -pedantic \
  tests/parcel_reader_test.cpp -o "$BUILD/parcel_reader_test"
"$BUILD/parcel_reader_test"

"$ZIG" rc resources.rc "$BUILD/resources.obj"
"$ZIG" c++ -std=c++17 -target x86_64-windows-gnu -municode \
  src/main.cpp "$BUILD/resources.obj" -o "$OUT" \
  -Wl,/subsystem:windows \
  -luser32 -lgdi32 -lgdiplus -ldwmapi -lcomctl32 -lshell32 -lole32 -ladvapi32 -lcomdlg32
rm -f "${OUT%.exe}.pdb"

printf 'Built %s\n' "$OUT"

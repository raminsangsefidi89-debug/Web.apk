#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
MAKENSIS="${MAKENSIS:-makensis}"
APP_EXE="${APP_EXE:-$ROOT/dist/ADB-Clipboard-Sync.exe}"
OUTPUT="${1:-$ROOT/releases/Setup ADB Clipboard Sync.exe}"

if [[ ! -f "$APP_EXE" ]]; then
  printf 'Application executable not found: %s\nRun build-windows.sh first or set APP_EXE.\n' "$APP_EXE" >&2
  exit 1
fi
if [[ -n "${NSISDIR:-}" ]]; then
  export NSISDIR
fi

mkdir -p "$(dirname "$OUTPUT")"
"$MAKENSIS" -NOCONFIG -WX \
  "-DAPP_EXE=$APP_EXE" \
  "-DAPP_ROOT=$ROOT" \
  "-DSETUP_OUTPUT=$OUTPUT" \
  "$ROOT/installer.nsi"

(
  cd "$(dirname "$OUTPUT")"
  sha256sum "$(basename "$OUTPUT")" > "$(basename "$OUTPUT").sha256"
)
printf 'Built %s\n' "$OUTPUT"

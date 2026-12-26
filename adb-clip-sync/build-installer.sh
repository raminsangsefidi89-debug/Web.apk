#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
MAKENSIS="${MAKENSIS:-makensis}"
APP_EXE="${APP_EXE:-$ROOT/dist/ADB-Clipboard-Sync.exe}"
APP_VERSION="${APP_VERSION:-1.0.0}"
if [[ $# -gt 0 ]]; then
  OUTPUT="$1"
elif [[ "${UPGRADE:-0}" == "1" ]]; then
  OUTPUT="$ROOT/releases/Upgrade ADB Clipboard Sync.exe"
else
  OUTPUT="$ROOT/releases/Setup ADB Clipboard Sync.exe"
fi

if [[ ! -f "$APP_EXE" ]]; then
  printf 'Application executable not found: %s\nRun build-windows.sh first or set APP_EXE.\n' "$APP_EXE" >&2
  exit 1
fi
if [[ -n "${NSISDIR:-}" ]]; then
  export NSISDIR
fi

mkdir -p "$(dirname "$OUTPUT")"
NSIS_DEFINES=(
  "-DAPP_EXE=$APP_EXE"
  "-DAPP_ROOT=$ROOT"
  "-DAPP_VERSION=$APP_VERSION"
  "-DSETUP_OUTPUT=$OUTPUT"
)
if [[ "${UPGRADE:-0}" == "1" ]]; then
  NSIS_DEFINES+=("-DUPGRADE_MODE=1")
fi
"$MAKENSIS" -NOCONFIG -WX \
  "${NSIS_DEFINES[@]}" \
  "$ROOT/installer.nsi"

(
  cd "$(dirname "$OUTPUT")"
  sha256sum "$(basename "$OUTPUT")" > "$(basename "$OUTPUT").sha256"
)
printf 'Built %s\n' "$OUTPUT"

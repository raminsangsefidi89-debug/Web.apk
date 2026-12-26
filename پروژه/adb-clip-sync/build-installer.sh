#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
MAKENSIS="${MAKENSIS:-makensis}"
APP_VERSION="${APP_VERSION:-1.5.0}"
APP_EXE_INPUT="${APP_EXE:-$ROOT/dist/ADB-Clipboard-Sync.exe}"
if [[ $# -gt 0 ]]; then
  OUTPUT="$1"
else
  # One installer handles both fresh installations and upgrades.
  OUTPUT="$ROOT/releases/ADB Clipboard Sync Installer.exe"
fi

if [[ ! -f "$APP_EXE_INPUT" ]]; then
  printf 'Application executable not found: %s\nRun build-windows.sh first or set APP_EXE.\n' "$APP_EXE_INPUT" >&2
  exit 1
fi
if [[ -n "${NSISDIR:-}" ]]; then
  export NSISDIR
fi

mkdir -p "$(dirname "$OUTPUT")"
OUTPUT_ABS="$(cd "$(dirname "$OUTPUT")" && pwd)/$(basename "$OUTPUT")"

run_makensis() {
  local root="$1"
  local app_exe="$2"
  local output="$3"
  local nsis_defines=(
    "-DAPP_EXE=$app_exe"
    "-DAPP_ROOT=$root"
    "-DAPP_VERSION=$APP_VERSION"
    "-DSETUP_OUTPUT=$output"
  )
  "$MAKENSIS" -NOCONFIG -WX \
    "${nsis_defines[@]}" \
    "$root/installer.nsi"
  (
    cd "$(dirname "$output")"
    sha256sum "$(basename "$output")" > "$(basename "$output").sha256"
  )
}

# Some Linux NSIS builds cannot convert a Unicode working directory/argument.
# Stage only in that case, leaving the repository and output locations unchanged.
if printf '%s' "$ROOT" | LC_ALL=C grep -q '[^ -~]'; then
  WORK="$(mktemp -d "${TMPDIR:-/tmp}/adb-clip-installer.XXXXXX")"
  trap 'rm -rf "$WORK"' EXIT
  cp -a "$ROOT" "$WORK/project"
  if [[ "$APP_EXE_INPUT" == "$ROOT/dist/ADB-Clipboard-Sync.exe" ]]; then
    STAGED_APP_EXE="$WORK/project/dist/ADB-Clipboard-Sync.exe"
  else
    cp "$APP_EXE_INPUT" "$WORK/input.exe"
    STAGED_APP_EXE="$WORK/input.exe"
  fi
  STAGED_OUTPUT="$WORK/project/releases/$(basename "$OUTPUT_ABS")"
  run_makensis "$WORK/project" "$STAGED_APP_EXE" "$STAGED_OUTPUT"
  cp "$STAGED_OUTPUT" "$OUTPUT_ABS"
  cp "$STAGED_OUTPUT.sha256" "$OUTPUT_ABS.sha256"
else
  run_makensis "$ROOT" "$APP_EXE_INPUT" "$OUTPUT_ABS"
fi

printf 'Built %s\n' "$OUTPUT_ABS"

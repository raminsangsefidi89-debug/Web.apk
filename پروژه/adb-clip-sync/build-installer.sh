#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
MAKENSIS="${MAKENSIS:-makensis}"
APP_VERSION="${APP_VERSION:-2.0.0}"
APP_PUBLISH_INPUT="${APP_PUBLISH:-$ROOT/dist/wpf-publish}"
if [[ $# -gt 0 ]]; then
  OUTPUT="$1"
else
  OUTPUT="$ROOT/releases/ADB Clipboard Sync Installer.exe"
fi

if [[ ! -f "$APP_PUBLISH_INPUT/ADB-Clipboard-Sync.exe" ]]; then
  printf 'WPF publish folder not found: %s\nRun build-windows.sh first or set APP_PUBLISH.\n' "$APP_PUBLISH_INPUT" >&2
  exit 1
fi
if [[ -n "${NSISDIR:-}" ]]; then export NSISDIR; fi

mkdir -p "$(dirname "$OUTPUT")"
OUTPUT_ABS="$(cd "$(dirname "$OUTPUT")" && pwd)/$(basename "$OUTPUT")"
APP_PUBLISH_INPUT="$(cd "$APP_PUBLISH_INPUT" && pwd)"

run_makensis() {
  local project_root="$1"
  local publish="$2"
  local output="$3"
  local publish_arg="$publish"
  local output_arg="$output"
  if [[ "$publish" == "$project_root/"* ]]; then
    publish_arg="${publish#"$project_root"/}"
  fi
  if [[ "$output" == "$project_root/"* ]]; then
    output_arg="${output#"$project_root"/}"
  fi
  local notice_file="tools/windows-x64/NOTICE.txt"
  local clip_license_file="tools/windows-x64/CLIP-LICENSE.txt"
  local nsis_license_file="tools/windows-x64/NSIS-LICENSE.txt"
  if [[ "${OSTYPE:-}" == msys* || "${OSTYPE:-}" == cygwin* ]]; then
    notice_file='tools\windows-x64\NOTICE.txt'
    clip_license_file='tools\windows-x64\CLIP-LICENSE.txt'
    nsis_license_file='tools\windows-x64\NSIS-LICENSE.txt'
  fi
  (
    cd "$project_root"
    "$MAKENSIS" -NOCONFIG -WX \
      "-DAPP_PUBLISH=$publish_arg" \
      "-DAPP_ROOT=." \
      "-DAPP_VERSION=$APP_VERSION" \
      "-DSETUP_OUTPUT=$output_arg" \
      "-DNOTICE_FILE=$notice_file" \
      "-DCLIP_LICENSE_FILE=$clip_license_file" \
      "-DNSIS_LICENSE_FILE=$nsis_license_file" \
      "installer.nsi"
  )
  (cd "$(dirname "$output")" && sha256sum "$(basename "$output")" > "$(basename "$output").sha256")
}

# Some Linux NSIS builds cannot convert a Unicode working directory/argument.
# Stage only the files needed by the installer in that case.
if printf '%s' "$ROOT" | LC_ALL=C grep -q '[^ -~]'; then
  # Git Bash on Windows may expose TMPDIR as C:/...; use a POSIX path so
  # cp and the Windows makensis executable see the same staged files.
  TMP_BASE=/tmp
  if [[ ! -d "$TMP_BASE" ]]; then TMP_BASE="${TMPDIR:-/tmp}"; fi
  WORK="$(mktemp -d "$TMP_BASE/adb-clip-installer.XXXXXX")"
  trap 'rm -rf "$WORK"' EXIT
  mkdir -p "$WORK/project/dist"
  cp -a "$ROOT/wpf" "$ROOT/tools" "$ROOT/assets" "$ROOT/README.md" "$ROOT/installer.nsi" "$WORK/project/"
  for required in README.md installer.nsi tools/windows-x64/NOTICE.txt tools/windows-x64/CLIP-LICENSE.txt tools/windows-x64/NSIS-LICENSE.txt; do
    if [[ ! -f "$WORK/project/$required" ]]; then
      printf 'Missing staged installer input: %s\n' "$required" >&2
      ls -la "$WORK/project" >&2 || true
      exit 1
    fi
  done
  if [[ "$APP_PUBLISH_INPUT" == "$ROOT/dist/"* ]]; then
    cp -a "$APP_PUBLISH_INPUT" "$WORK/project/dist/wpf-publish"
    STAGED_PUBLISH="$WORK/project/dist/wpf-publish"
  else
    cp -a "$APP_PUBLISH_INPUT" "$WORK/input-publish"
    STAGED_PUBLISH="$WORK/input-publish"
  fi
  STAGED_OUTPUT="$WORK/project/releases/$(basename "$OUTPUT_ABS")"
  mkdir -p "$(dirname "$STAGED_OUTPUT")"
  run_makensis "$WORK/project" "$STAGED_PUBLISH" "$STAGED_OUTPUT"
  cp "$STAGED_OUTPUT" "$OUTPUT_ABS"
  cp "$STAGED_OUTPUT.sha256" "$OUTPUT_ABS.sha256"
else
  run_makensis "$ROOT" "$APP_PUBLISH_INPUT" "$OUTPUT_ABS"
fi

printf 'Built %s\n' "$OUTPUT_ABS"

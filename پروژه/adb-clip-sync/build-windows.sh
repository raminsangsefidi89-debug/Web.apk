#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
DOTNET="${DOTNET:-dotnet}"
PROJECT="$ROOT/wpf/ADBClipboardSync.csproj"
TEST_PROJECT="$ROOT/tests-csharp/ADBClipboardSync.CoreTests.csproj"
PUBLISH="${1:-$ROOT/dist/wpf-publish}"

if ! command -v "$DOTNET" >/dev/null 2>&1; then
  printf 'The .NET 8 SDK is required. Install it or set DOTNET to its executable.\n' >&2
  exit 1
fi

mkdir -p "$PUBLISH" "$ROOT/dist"
PUBLISH="$(cd "$PUBLISH" && pwd)"
cd "$ROOT"

# Core protocol and synchronization tests are host-side and do not require
# Windows or an Android device. Runtime USB/image tests still require hardware.
"$DOTNET" run --project "$TEST_PROJECT" -c Release
"$DOTNET" publish "$PROJECT" -c Release -r win-x64 --self-contained true \
  -o "$PUBLISH" -p:EnableWindowsTargeting=true

if [[ ! -f "$PUBLISH/ADB-Clipboard-Sync.exe" ]]; then
  printf 'Expected WPF apphost was not produced: %s\n' "$PUBLISH/ADB-Clipboard-Sync.exe" >&2
  exit 1
fi

PYTHONIOENCODING=utf-8 python3 - "$ROOT" "$PUBLISH" <<'PY'
from pathlib import Path
import hashlib
import sys
import zipfile

root = Path(sys.argv[1])
publish = Path(sys.argv[2])
dist = root / "dist"
zip_path = dist / "ADB-Clipboard-Sync-Windows-x64.zip"
with zipfile.ZipFile(zip_path, "w", compression=zipfile.ZIP_DEFLATED, compresslevel=6) as archive:
    for file in sorted(publish.rglob("*")):
        if file.is_file():
            archive.write(file, file.relative_to(publish).as_posix())

lines = []
for file in sorted(publish.rglob("*")):
    if file.is_file():
        digest = hashlib.sha256(file.read_bytes()).hexdigest()
        lines.append(f"{digest}  wpf-publish/{file.relative_to(publish).as_posix()}")
digest = hashlib.sha256(zip_path.read_bytes()).hexdigest()
lines.append(f"{digest}  {zip_path.name}")
(dist / "SHA256SUMS.txt").write_text("\n".join(lines) + "\n", encoding="utf-8")
print(f"Packaged {zip_path}")
print(f"Checksums: {dist / 'SHA256SUMS.txt'}")
PY

printf 'Built WPF publish folder: %s\n' "$PUBLISH"

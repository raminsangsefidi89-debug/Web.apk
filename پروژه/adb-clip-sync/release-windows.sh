#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
VERSION="${1:-${APP_VERSION:-2.0.0}}"
if [[ ! "$VERSION" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]]; then
  printf 'Invalid version: %s\n' "$VERSION" >&2
  exit 2
fi
TAG="adb-clip-sync-v${VERSION}"
ZIP="$ROOT/dist/ADB-Clipboard-Sync-Windows-x64.zip"
INSTALLER="$ROOT/releases/ADB Clipboard Sync Installer.exe"
SIDECAR="$INSTALLER.sha256"
RELEASE_SIDECAR="$ROOT/releases/ADB.Clipboard.Sync.Installer.exe.sha256"

for required in "$ZIP" "$INSTALLER" "$SIDECAR"; do
  if [[ ! -f "$required" ]]; then
    printf 'Required release input is missing: %s\n' "$required" >&2
    exit 1
  fi
done

PYTHONIOENCODING=utf-8 python3 - "$ROOT" "$VERSION" "$TAG" <<'PY'
from pathlib import Path
from urllib.parse import quote
import hashlib
import os
import sys

root = Path(sys.argv[1])
version = sys.argv[2]
tag = sys.argv[3]
releases = root / "releases"
dist = root / "dist"
zip_path = dist / "ADB-Clipboard-Sync-Windows-x64.zip"
installer = releases / "ADB Clipboard Sync Installer.exe"
sidecar = Path(str(installer) + ".sha256")
installer_release_name = "ADB.Clipboard.Sync.Installer.exe"
release_sidecar = releases / f"{installer_release_name}.sha256"
notes_path = releases / "RELEASE-NOTES.md"
sums_path = releases / "SHA256SUMS.txt"

server = os.environ.get("GITHUB_SERVER_URL", "https://github.com")
repository = os.environ.get("GITHUB_REPOSITORY", "raminsangsefidi89-debug/Web.apk")
repo_url = f"{server}/{repository}"
guide_url = f"{repo_url}/blob/{tag}/" + quote("پروژه/adb-clip-sync/README.md")
license_url = f"{repo_url}/blob/{tag}/LICENSE"
run_id = os.environ.get("GITHUB_RUN_ID", "")
ci_url = f"{repo_url}/actions/runs/{run_id}" if run_id else repo_url + "/actions"


def digest(path: Path) -> str:
    value = hashlib.sha256()
    with path.open("rb") as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            value.update(chunk)
    return value.hexdigest()


installer_digest = digest(installer)
sidecar_fields = sidecar.read_text(encoding="utf-8").split()
if not sidecar_fields or sidecar_fields[0] != installer_digest:
    raise SystemExit("Installer sidecar does not match the installer payload")

# GitHub normalizes spaces in release asset names to dots. Keep the local
# sidecar unchanged, but generate the sidecar and checksums with download names.
release_sidecar.write_text(
    f"{installer_digest}  {installer_release_name}\n", encoding="utf-8"
)

notes = f"""# ADB Clipboard Sync {version}

C# + WPF / MVVM release for Windows 10/11 x64.

## Download assets

- `ADB.Clipboard.Sync.Installer.exe` — per-user NSIS installer
- `ADB-Clipboard-Sync-Windows-x64.zip` — portable self-contained application
- `ADB.Clipboard.Sync.Installer.exe.sha256` — installer checksum sidecar
- `SHA256SUMS.txt` — checksums for the release assets
- `RELEASE-NOTES.md` — this file

GitHub normalizes spaces in asset names to dots. The local build output is named
`ADB Clipboard Sync Installer.exe`; use the asset names above after download.

## Verification

The GitHub Actions run passed core protocol/sync tests, self-contained publish,
ZIP integrity/payload checks, SHA-256 verification, and silent installer payload
smoke testing. Physical Windows rendering, USB discovery, and bidirectional
text/image writes have not been validated on real hardware.

CI: {ci_url}

## Guide and license

- Guide: {guide_url}
- License: {license_url}
"""
notes_path.write_text(notes, encoding="utf-8")

# (local path, name used by the downloaded GitHub asset)
assets = [
    (zip_path, zip_path.name),
    (installer, installer_release_name),
    (release_sidecar, release_sidecar.name),
    (notes_path, notes_path.name),
]
lines = [
    f"# ADB Clipboard Sync {version}",
    f"# Guide: {guide_url}",
    f"# License: {license_url}",
    "# Paths are relative to the directory containing the downloaded assets.",
]
for path, download_name in assets:
    lines.append(f"{digest(path)}  {download_name}")
with sums_path.open("w", encoding="utf-8", newline="\n") as stream:
    stream.write("\n".join(lines) + "\n")

expected = {download_name: digest(path) for path, download_name in assets}
for line in sums_path.read_text(encoding="utf-8").splitlines():
    if not line or line.startswith("#"):
        continue
    expected_digest, name = line.split("  ", 1)
    if name not in expected or expected[name] != expected_digest:
        raise SystemExit(f"Release checksum verification failed for {name}")
print("Release checksum verification passed.")

print(f"Prepared {sums_path}")
print(f"Prepared {notes_path}")
PY

if [[ "${PUBLISH_RELEASE:-0}" == "1" ]]; then
  : "${GITHUB_REPOSITORY:?GITHUB_REPOSITORY is required}"
  : "${GH_TOKEN:?GH_TOKEN is required}"
  assets=(
    "$ZIP"
    "$RELEASE_SIDECAR"
    "$ROOT/releases/SHA256SUMS.txt"
    "$ROOT/releases/RELEASE-NOTES.md"
    "$INSTALLER"
  )
  title="ADB Clipboard Sync — نسخه $VERSION"
  if gh release view "$TAG" --repo "$GITHUB_REPOSITORY" >/dev/null 2>&1; then
    gh release edit "$TAG" --repo "$GITHUB_REPOSITORY" \
      --title "$title" --notes-file "$ROOT/releases/RELEASE-NOTES.md" \
      --prerelease=false
    gh release upload "$TAG" "${assets[@]}" --repo "$GITHUB_REPOSITORY" --clobber
  else
    gh release create "$TAG" "${assets[@]}" --repo "$GITHUB_REPOSITORY" \
      --title "$title" --notes-file "$ROOT/releases/RELEASE-NOTES.md" \
      --prerelease=false --verify-tag
  fi
  gh release view "$TAG" --repo "$GITHUB_REPOSITORY" --json url --jq '.url'
fi

#!/usr/bin/env python3
"""Stage, build, and verify the Rust + Slint Windows release payload."""

from __future__ import annotations

import argparse
import hashlib
import shutil
import subprocess
import sys
import zipfile
from pathlib import Path

VERSION = "3.0.0"
INSTALLER_NAME = f"ADB-Clipboard-Sync-{VERSION}-Windows-x64-Setup.exe"
TOOL_FILES = (
    "adb.exe",
    "AdbWinApi.dll",
    "AdbWinUsbApi.dll",
    "libwinpthread-1.dll",
    "clip.jar",
    "clip",
    "NOTICE.txt",
    "CLIP-LICENSE.txt",
)


def sha256(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def require_file(path: Path) -> None:
    if not path.is_file() or path.stat().st_size == 0:
        raise ValueError(f"Required payload file is missing or empty: {path}")


def payload_sources(project: Path, build: Path) -> list[tuple[Path, Path]]:
    """Return (source, installed-relative-path) pairs for the complete payload."""
    sources: list[tuple[Path, Path]] = [
        (build / "ADB-Clipboard-Sync.exe", Path("ADB-Clipboard-Sync.exe")),
        (
            project / "rust/packaging/README.txt",
            Path("README.txt"),
        ),
        (
            project / "rust/packaging/THIRD-PARTY-NOTICES.txt",
            Path("THIRD-PARTY-NOTICES.txt"),
        ),
        (
            project / "tools/windows-x64/NSIS-LICENSE.txt",
            Path("licenses/NSIS-LICENSE.txt"),
        ),
    ]
    sources.extend(
        (
            project / "tools/windows-x64" / name,
            Path("tools/windows-x64") / name,
        )
        for name in TOOL_FILES
    )
    return sources


def check_cargo_version(project: Path) -> None:
    cargo = project / "rust/Cargo.toml"
    require_file(cargo)
    expected = f'version = "{VERSION}"'
    if expected not in cargo.read_text(encoding="utf-8"):
        raise ValueError(f"{cargo} must declare version {VERSION}")


def stage(args: argparse.Namespace) -> None:
    project = args.project_dir.resolve()
    build = args.build_dir.resolve()
    stage_dir = args.stage_dir.resolve()
    check_cargo_version(project)
    if stage_dir.exists():
        raise ValueError(f"Staging directory already exists: {stage_dir}")

    sources = payload_sources(project, build)
    for source, _ in sources:
        require_file(source)
    require_file(build / "ADB-Clipboard-Sync.exe")
    if (build / "ADB-Clipboard-Sync.exe").read_bytes()[:2] != b"MZ":
        raise ValueError("The release executable is not a Windows PE file")
    if not zipfile.is_zipfile(project / "tools/windows-x64/clip.jar"):
        raise ValueError("The bundled clip.jar is not a valid JAR/ZIP archive")

    stage_dir.mkdir(parents=True)
    for source, relative in sources:
        destination = stage_dir / relative
        destination.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(source, destination)
    print(f"Staged {len(sources)} payload files in {stage_dir}")


def build(args: argparse.Namespace) -> None:
    project = args.project_dir.resolve()
    stage_dir = args.stage_dir.resolve()
    output_dir = args.output_dir.resolve()
    if not stage_dir.is_dir():
        raise ValueError(f"Staging directory does not exist: {stage_dir}")
    output_dir.mkdir(parents=True, exist_ok=True)
    installer = output_dir / INSTALLER_NAME
    sidecar = output_dir / f"{INSTALLER_NAME}.sha256"
    if installer.exists():
        installer.unlink()
    if sidecar.exists():
        sidecar.unlink()

    command = [
        args.makensis,
        "-NOCONFIG",
        "-WX",
        f"-DAPP_VERSION={VERSION}",
        f"-DAPP_PUBLISH={stage_dir}",
        f"-DSETUP_OUTPUT={installer}",
        str(project / "rust/packaging/installer.nsi"),
    ]
    print("Running makensis for the Rust + Slint installer")
    subprocess.run(command, check=True)
    require_file(installer)
    if installer.read_bytes()[:2] != b"MZ":
        raise ValueError("The generated NSIS installer is not a Windows PE file")
    sidecar.write_text(f"{sha256(installer)}  {INSTALLER_NAME}\n", encoding="utf-8")
    print(f"Built {installer}")
    print(f"Wrote {sidecar}")


def verify_installed(args: argparse.Namespace) -> None:
    stage_dir = args.stage_dir.resolve()
    install_dir = args.install_dir.resolve()
    if not stage_dir.is_dir() or not install_dir.is_dir():
        raise ValueError("Both staging and installed directories must exist")
    expected = sorted(path for path in stage_dir.rglob("*") if path.is_file())
    if not expected:
        raise ValueError("The staging directory contains no payload files")
    expected_relative = {path.relative_to(stage_dir) for path in expected}
    required = {Path("ADB-Clipboard-Sync.exe"), Path("README.txt")}
    required.update(Path("tools/windows-x64") / name for name in TOOL_FILES)
    required.add(Path("licenses/NSIS-LICENSE.txt"))
    missing_from_stage = required - expected_relative
    if missing_from_stage:
        raise ValueError(f"Staged payload is incomplete: {sorted(map(str, missing_from_stage))}")

    for source in expected:
        relative = source.relative_to(stage_dir)
        installed = install_dir / relative
        require_file(installed)
        if sha256(source) != sha256(installed):
            raise ValueError(f"Installed payload hash mismatch: {relative}")
    print(f"Verified {len(expected)} installed payload files by SHA256")


def parser() -> argparse.ArgumentParser:
    default_project = Path(__file__).resolve().parents[2]
    result = argparse.ArgumentParser(description=__doc__)
    subparsers = result.add_subparsers(dest="command", required=True)

    stage_parser = subparsers.add_parser("stage", help="stage the exact installer payload")
    stage_parser.add_argument("--project-dir", type=Path, default=default_project)
    stage_parser.add_argument("--build-dir", type=Path)
    stage_parser.add_argument("--stage-dir", type=Path, required=True)
    stage_parser.set_defaults(func=stage)

    build_parser = subparsers.add_parser("build", help="build NSIS and its SHA256 sidecar")
    build_parser.add_argument("--project-dir", type=Path, default=default_project)
    build_parser.add_argument("--stage-dir", type=Path, required=True)
    build_parser.add_argument("--output-dir", type=Path, required=True)
    build_parser.add_argument("--makensis", default="makensis")
    build_parser.set_defaults(func=build)

    verify_parser = subparsers.add_parser(
        "verify-installed", help="compare every installed file with the staged payload"
    )
    verify_parser.add_argument("--stage-dir", type=Path, required=True)
    verify_parser.add_argument("--install-dir", type=Path, required=True)
    verify_parser.set_defaults(func=verify_installed)
    return result


def main() -> int:
    args = parser().parse_args()
    if args.command == "stage" and args.build_dir is None:
        args.build_dir = args.project_dir / "rust/target/release"
    try:
        args.func(args)
    except (OSError, ValueError, subprocess.CalledProcessError) as error:
        print(f"error: {error}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())

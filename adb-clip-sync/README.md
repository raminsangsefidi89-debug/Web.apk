# ADB Clipboard Sync for Windows

A native Win32 x64 graphical application that watches **all online ADB devices** and copies changed, non-empty Android clipboard text to the Windows clipboard.

## Run

1. Download and run `releases/Setup ADB Clipboard Sync.exe` on Windows 10/11 x64 for a fresh installation, or run `releases/Upgrade ADB Clipboard Sync.exe` to install version 1.1.1 over an existing per-user installation. Both are full setup packages and do not require Administrator access; they create Start Menu and Desktop shortcuts plus an Uninstall entry. The upgrade closes an existing app instance before replacing files and preserves `settings.ini`. For a portable alternative, extract `releases/ADB-Clipboard-Sync-Windows-x64.zip` and run `ADB-Clipboard-Sync.exe`; a local build produces the executable at `dist/ADB-Clipboard-Sync.exe`.
2. On each phone, enable **USB debugging** and authorize this computer when prompted.
3. Keep the phone screen on and unlocked when using the bundled helper on newer Android versions.
4. The application extracts its bundled ADB files to `%LOCALAPPDATA%\ADBClipSync\tools`. No separate SDK installation is required. **Settings** can select another `adb.exe`, change the polling interval, enable Windows startup, or disable helper installation.

USB arrival/removal notifications request an immediate scan; polling also detects devices that appear after the application starts. Every online device is read. Windows has only one clipboard, so changed non-empty clips are copied in device-list order and the last successful device wins. Empty clips, failed reads, permission denials, and malformed responses **never clear or overwrite the Windows clipboard**.

Version 1.1.0 adds a dark graphical interface, the selected application icon, a system-tray icon, and a notification after a clipboard value is successfully copied to Windows. Notifications are not shown for empty or failed reads. The ten logo concepts and the selected concept are documented in `assets/logo-concepts.md`.

Version 1.1.1 fixes ADB process startup when the Windows `TEMP` directory is unavailable. Temporary output files now use a dedicated writable directory under `%LOCALAPPDATA%\ADBClipSync\tools\temp`, and temp-file errors include the Windows error code.

## Android helper and fallback

The app pushes the bundled helper to `/data/local/tmp/clip.jar` and its launcher to `/data/local/tmp/adb_clip_sync` on each new device, retrying after a failed read. The helper is from [polygraphene/adb-clip v0.0.3](https://github.com/polygraphene/adb-clip/releases/tag/v0.0.3), MIT licensed; its SHA-256 is `59cb16fabeddcb7a0b5835ce4b8223d4520057334acd2e19b06994342db65fd1`.

Android may deny clipboard access to ADB shell, especially on Android 10 and later or when the device is locked. The direct `service call` fallback is read-only and uses the SDK-specific `IClipboard` signatures, but it is not a bypass for Android permissions. If both methods fail, the app reports the error and leaves the Windows clipboard unchanged. Device-screen/lock requirements and vendor behavior must be validated on the target phone.

## Build and test

Install Zig 0.17.x and a host C++17 compiler, then run:

```sh
cd adb-clip-sync
ZIG=/path/to/zig ./build-windows.sh
```

The script runs the host parser and SDK-signature tests and produces `dist/ADB-Clipboard-Sync.exe`. The release archive in `releases/` contains the executable, this README, and the redistribution notices. To build the NSIS installer after building the application, set `MAKENSIS` to `makensis` (or `makensis.exe`) and optionally `NSISDIR` to the NSIS data directory, then run:

```sh
MAKENSIS=/path/to/makensis NSISDIR=/path/to/nsis ./build-installer.sh
```

The fresh installer is written to `releases/Setup ADB Clipboard Sync.exe`, with a SHA-256 checksum beside it. To build the version 1.1.1 upgrade package instead:

```sh
UPGRADE=1 APP_VERSION=1.1.1 MAKENSIS=/path/to/makensis NSISDIR=/path/to/nsis ./build-installer.sh
```

This writes `releases/Upgrade ADB Clipboard Sync.exe` and its checksum. The upgrade is a complete per-user installer (including bundled ADB and helper files), not a delta package. To run only the host tests:

```sh
g++ -std=c++17 -Wall -Wextra -pedantic tests/parcel_reader_test.cpp -o /tmp/parcel_reader_test
/tmp/parcel_reader_test
```

The tests cover plain and modified-UTF-8 text, metadata separation, empty clips, Binder errors, truncated input, non-text clips, malformed dumps, and the SDK-specific read-only ADB transaction signatures. A physical/emulated Android device is still required to validate end-to-end clipboard and USB behavior.

## Notices

- `tools/windows-x64/NOTICE.txt` contains the Android platform-tools/ADB notices and Apache License 2.0 text.
- `tools/windows-x64/CLIP-LICENSE.txt` and `helper/LICENSE.txt` contain the helper's MIT license.
- `tools/windows-x64/NSIS-LICENSE.txt` contains the NSIS license notices for the installer stub.
- `helper/Clip.java` and `helper/clip` are the corresponding helper source and launcher for reference/rebuilds.

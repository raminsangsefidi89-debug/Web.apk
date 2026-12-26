# ADB Clipboard Sync for Windows

A native Win32 x64 graphical application that watches **all online ADB devices** and copies changed, non-empty Android clipboard text to the Windows clipboard.

## Run

1. Download and extract `releases/ADB-Clipboard-Sync-Windows-x64.zip`, then run `ADB-Clipboard-Sync.exe` on Windows 10/11 x64. A local build produces the same executable at `dist/ADB-Clipboard-Sync.exe`.
2. On each phone, enable **USB debugging** and authorize this computer when prompted.
3. Keep the phone screen on and unlocked when using the bundled helper on newer Android versions.
4. The application extracts its bundled ADB files to `%LOCALAPPDATA%\ADBClipSync\tools`. No separate SDK installation is required. **Settings** can select another `adb.exe`, change the polling interval, enable Windows startup, or disable helper installation.

USB arrival/removal notifications request an immediate scan; polling also detects devices that appear after the application starts. Every online device is read. Windows has only one clipboard, so changed non-empty clips are copied in device-list order and the last successful device wins. Empty clips, failed reads, permission denials, and malformed responses **never clear or overwrite the Windows clipboard**.

## Android helper and fallback

The app pushes the bundled helper to `/data/local/tmp/clip.jar` and its launcher to `/data/local/tmp/adb_clip_sync` on each new device, retrying after a failed read. The helper is from [polygraphene/adb-clip v0.0.3](https://github.com/polygraphene/adb-clip/releases/tag/v0.0.3), MIT licensed; its SHA-256 is `59cb16fabeddcb7a0b5835ce4b8223d4520057334acd2e19b06994342db65fd1`.

Android may deny clipboard access to ADB shell, especially on Android 10 and later or when the device is locked. The direct `service call` fallback is read-only and uses the SDK-specific `IClipboard` signatures, but it is not a bypass for Android permissions. If both methods fail, the app reports the error and leaves the Windows clipboard unchanged. Device-screen/lock requirements and vendor behavior must be validated on the target phone.

## Build and test

Install Zig 0.17.x and a host C++17 compiler, then run:

```sh
cd adb-clip-sync
ZIG=/path/to/zig ./build-windows.sh
```

The script runs the host parser and SDK-signature tests and produces `dist/ADB-Clipboard-Sync.exe`. The release archive in `releases/` contains the executable, this README, and the redistribution notices. To run only the host tests:

```sh
g++ -std=c++17 -Wall -Wextra -pedantic tests/parcel_reader_test.cpp -o /tmp/parcel_reader_test
/tmp/parcel_reader_test
```

The tests cover plain and modified-UTF-8 text, metadata separation, empty clips, Binder errors, truncated input, non-text clips, malformed dumps, and the SDK-specific read-only ADB transaction signatures. A physical/emulated Android device is still required to validate end-to-end clipboard and USB behavior.

## Notices

- `tools/windows-x64/NOTICE.txt` contains the Android platform-tools/ADB notices and Apache License 2.0 text.
- `tools/windows-x64/CLIP-LICENSE.txt` and `helper/LICENSE.txt` contain the helper's MIT license.
- `helper/Clip.java` and `helper/clip` are the corresponding helper source and launcher for reference/rebuilds.

ADB Clipboard Sync 3.1.0 — Rust + Slint
========================================

Windows x64 application and per-user NSIS installer.

Install location:
  %LOCALAPPDATA%\Programs\ADB Clipboard Sync

Settings and cached helper data:
  %LOCALAPPDATA%\ADBClipSync

The installer keeps application files separate from settings and cached helper
data. Upgrading does not delete settings.ini. Uninstall removes only files owned
by this installer and leaves the separate settings/data directory intact.

Bundled payload:
  ADB-Clipboard-Sync.exe
  tools\windows-x64\adb.exe and its required DLLs
  tools\windows-x64\clip.jar and the Android clip launcher
  ADB, clipboard-helper, and NSIS license/notice files

Usage:
  1. Enable USB debugging on the Android device and authorize the computer.
  2. Start ADB Clipboard Sync from the Start Menu or desktop shortcut.
  3. Select an online device, then use Push Windows → Android or
     Copy Android → Windows. Monitoring can be enabled in the Devices tab.
  4. Open History to search the last 20 unique clips and restore an item to
     Windows or Android. History is memory-only and is cleared on exit; it is
     never saved to settings.ini or another disk file.

Validation scope:
  The release workflow runs Rust tests, builds the Windows executable and NSIS
  installer, checks the SHA256 sidecar, silently installs into a test directory,
  compares every installed payload file by hash, and runs bundled adb.exe
  version. Interactive Windows UI rendering and physical Android device
  synchronization still require validation on a Windows PC and Android device;
  this package does not claim that those device tests have been performed.

Source and notices:
  https://github.com/raminsangsefidi89-debug/Web.apk
  See THIRD-PARTY-NOTICES.txt and the bundled license files.

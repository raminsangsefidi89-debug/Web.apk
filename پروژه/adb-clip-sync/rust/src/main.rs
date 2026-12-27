#![cfg_attr(windows, windows_subsystem = "windows")]

#[cfg(windows)]
fn main() {
    if let Err(error) = adb_clipboard_sync::ui::run() {
        eprintln!("ADB Clipboard Sync: {error}");
    }
}

#[cfg(not(windows))]
fn main() {
    eprintln!("ADB Clipboard Sync 3.0.0 is a Windows x64 application. Build it with the Windows MSVC Rust target.");
}

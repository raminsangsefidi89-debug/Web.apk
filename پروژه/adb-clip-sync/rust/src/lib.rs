//! Core implementation for ADB Clipboard Sync 3.1.0.
//!
//! The UI is deliberately kept out of this crate's core modules. ADB processes,
//! image conversion and synchronization rules can therefore be tested without a
//! window system or an Android device.

pub mod adb;
pub mod image_codec;
pub mod model;
pub mod runtime;
pub mod settings;

#[cfg(windows)]
pub mod platform;
#[cfg(windows)]
pub mod ui;

pub const APP_NAME: &str = "ADB Clipboard Sync";
pub const VERSION: &str = env!("CARGO_PKG_VERSION");

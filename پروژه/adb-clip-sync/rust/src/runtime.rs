use crate::adb::AdbService;
use crate::model::{ClipboardBackend, Clip, DeviceInfo, SyncAction, SyncBaseline, SyncPlanner};
use crate::settings::Settings;
use std::collections::HashMap;
use std::io;
use std::sync::mpsc::{Receiver, RecvTimeoutError};
use std::thread::{self, JoinHandle};
use std::time::Duration;

#[derive(Clone, Debug)]
pub enum Command {
    RefreshDevices,
    SyncNow(String),
    CopyToWindows(String),
    SaveSettings(Settings),
    SetMonitoring(bool),
    SelectDevice(String),
    Exit,
}

#[derive(Clone, Debug)]
pub enum UiEvent {
    Status(String),
    Devices(Vec<DeviceInfo>),
    WindowsClip(Clip),
    AndroidClip(Clip),
    Settings(Settings),
    Monitoring(bool),
    SelectedDevice(String),
    Log(String),
    Quit,
}

pub struct Runtime<F> {
    receiver: Receiver<Command>,
    clipboard: Box<dyn ClipboardBackend>,
    adb: AdbService,
    settings: Settings,
    event: F,
    baselines: HashMap<String, SyncBaseline>,
    devices: Vec<DeviceInfo>,
    selected_serial: String,
    monitoring: bool,
    last_windows: Option<Clip>,
    last_android: Option<Clip>,
    last_status: String,
    poll_count: u64,
}

impl<F> Runtime<F>
where
    F: Fn(UiEvent) + Send + 'static,
{
    pub fn spawn(
        settings: Settings,
        clipboard: Box<dyn ClipboardBackend>,
        adb: AdbService,
        receiver: Receiver<Command>,
        event: F,
    ) -> io::Result<JoinHandle<()>> {
        thread::Builder::new()
            .name("adb-clip-runtime".into())
            .spawn(move || {
                let mut runtime = Self {
                    receiver,
                    clipboard,
                    adb,
                    settings,
                    event,
                    baselines: HashMap::new(),
                    devices: Vec::new(),
                    selected_serial: String::new(),
                    monitoring: true,
                    last_windows: None,
                    last_android: None,
                    last_status: String::new(),
                    poll_count: 0,
                };
                runtime.run();
            })
    }

    fn run(&mut self) {
        self.emit(UiEvent::Settings(self.settings.clone()));
        self.emit(UiEvent::Monitoring(self.monitoring));
        self.refresh_devices();
        self.poll_once();
        loop {
            let timeout = if self.monitoring {
                Duration::from_millis(self.settings.interval_ms as u64)
            } else {
                Duration::from_millis(250)
            };
            match self.receiver.recv_timeout(timeout) {
                Ok(command) => {
                    if !self.handle_command(command) {
                        break;
                    }
                }
                Err(RecvTimeoutError::Timeout) => {
                    if self.monitoring {
                        self.poll_once();
                    }
                }
                Err(RecvTimeoutError::Disconnected) => break,
            }
        }
    }

    fn handle_command(&mut self, command: Command) -> bool {
        match command {
            Command::RefreshDevices => self.refresh_devices(),
            Command::SyncNow(serial) => self.manual_push(&serial),
            Command::CopyToWindows(serial) => self.manual_pull(&serial),
            Command::SaveSettings(settings) => {
                let mut settings = settings;
                settings.normalize();
                match settings.save() {
                    Ok(()) => {
                        self.settings = settings;
                        self.adb.set_adb_path(&self.settings.adb_path);
                        self.emit(UiEvent::Settings(self.settings.clone()));
                        self.emit(UiEvent::Status("Settings saved.".into()));
                        self.refresh_devices();
                    }
                    Err(error) => self.emit(UiEvent::Status(format!("Could not save settings: {error}"))),
                }
            }
            Command::SetMonitoring(enabled) => {
                self.monitoring = enabled;
                self.emit(UiEvent::Monitoring(enabled));
                self.emit(UiEvent::Status(if enabled {
                    "Monitoring started.".into()
                } else {
                    "Monitoring paused.".into()
                }));
                if enabled {
                    self.poll_once();
                }
            }
            Command::SelectDevice(serial) => {
                self.selected_serial = serial;
                self.emit(UiEvent::SelectedDevice(self.selected_serial.clone()));
                self.poll_once();
            }
            Command::Exit => {
                self.emit(UiEvent::Quit);
                return false;
            }
        }
        true
    }

    fn refresh_devices(&mut self) {
        match self.adb.get_devices() {
            Ok(devices) => {
                if self.selected_serial.is_empty()
                    || !devices.iter().any(|device| device.serial == self.selected_serial)
                {
                    self.selected_serial = devices
                        .iter()
                        .find(|device| device.is_online())
                        .map(|device| device.serial.clone())
                        .unwrap_or_default();
                    self.emit(UiEvent::SelectedDevice(self.selected_serial.clone()));
                }
                self.devices = devices;
                self.emit(UiEvent::Devices(self.devices.clone()));
                self.emit(UiEvent::Status(if self.devices.is_empty() {
                    "No ADB devices found. Connect a phone and enable USB debugging.".into()
                } else {
                    format!("Found {} ADB device(s).", self.devices.len())
                }));
            }
            Err(error) => self.emit(UiEvent::Status(error)),
        }
    }

    fn poll_once(&mut self) {
        self.poll_count += 1;
        if self.poll_count % 5 == 1 && self.poll_count > 1 {
            self.refresh_devices();
        }
        let windows = match self.clipboard.read() {
            Ok(clip) => clip,
            Err(error) => {
                self.emit(UiEvent::Status(format!("Windows clipboard: {error}")));
                return;
            }
        };
        self.emit_windows(windows.clone());
        let serial = if self.selected_serial.is_empty() {
            self.devices
                .iter()
                .find(|device| device.is_online())
                .map(|device| device.serial.clone())
                .unwrap_or_default()
        } else {
            self.selected_serial.clone()
        };
        if serial.is_empty() {
            self.set_status("Select an online Android device to synchronize.");
            return;
        }
        let android = match self
            .adb
            .read_clipboard(&serial, self.settings.install_helper, self.settings.sync_images)
        {
            Ok(clip) => clip,
            Err(error) => {
                self.set_status(format!("Android clipboard ({serial}): {error}"));
                return;
            }
        };
        self.emit_android(android.clone());
        let mut baseline = self.baselines.get(&serial).cloned().unwrap_or_default();
        let changes = SyncPlanner::get_changes(&baseline, &windows, &android);
        let action = SyncPlanner::choose_action(
            changes,
            &baseline,
            &windows,
            &android,
            false,
            false,
        );
        match action {
            SyncAction::PushWindows if windows.has_content() => {
                match self
                    .adb
                    .write_clipboard(&serial, &windows, self.settings.install_helper)
                {
                    Ok(()) => {
                        baseline.windows = windows.clone();
                        baseline.android = windows.clone();
                        baseline.has_windows = true;
                        baseline.has_android = true;
                        baseline.retry_windows = false;
                        baseline.retry_android = false;
                        self.emit_android(windows);
                        self.set_status(format!("Pushed Windows clipboard to {serial}."));
                    }
                    Err(error) => {
                        baseline.retry_windows = true;
                        self.set_status(format!("Could not push to {serial}: {error}"));
                    }
                }
            }
            SyncAction::PullAndroid if android.has_content() => {
                match self.clipboard.write(&android) {
                    Ok(()) => {
                        baseline.windows = android.clone();
                        baseline.android = android.clone();
                        baseline.has_windows = true;
                        baseline.has_android = true;
                        baseline.retry_windows = false;
                        baseline.retry_android = false;
                        self.emit_windows(android);
                        self.set_status(format!("Copied Android clipboard from {serial} to Windows."));
                    }
                    Err(error) => {
                        baseline.retry_android = true;
                        self.set_status(format!("Could not copy from {serial} to Windows: {error}"));
                    }
                }
            }
            _ => {
                // Acknowledge only successful reads. Empty values never clear a
                // clipboard automatically, and a failed read leaves the baseline intact.
                baseline.windows = windows;
                baseline.android = android;
                baseline.has_windows = true;
                baseline.has_android = true;
                baseline.suppress_next_android_change = false;
                self.set_status(format!("Synchronized with {serial}."));
            }
        }
        self.baselines.insert(serial, baseline);
    }

    fn manual_push(&mut self, serial: &str) {
        if serial.is_empty() {
            self.set_status("Select a device first.");
            return;
        }
        self.selected_serial = serial.to_string();
        self.emit(UiEvent::SelectedDevice(serial.to_string()));
        match self.clipboard.read() {
            Ok(windows) if windows.has_content() => {
                match self
                    .adb
                    .write_clipboard(serial, &windows, self.settings.install_helper)
                {
                    Ok(()) => {
                        let baseline = SyncBaseline {
                            windows: windows.clone(),
                            android: windows.clone(),
                            has_windows: true,
                            has_android: true,
                            ..SyncBaseline::default()
                        };
                        self.baselines.insert(serial.to_string(), baseline);
                        self.emit_android(windows);
                        self.set_status(format!("Pushed Windows clipboard to {serial}."));
                    }
                    Err(error) => self.set_status(format!("Could not push to {serial}: {error}")),
                }
            }
            Ok(_) => self.set_status("The Windows clipboard is empty; nothing was sent."),
            Err(error) => self.set_status(format!("Windows clipboard: {error}")),
        }
    }

    fn manual_pull(&mut self, serial: &str) {
        if serial.is_empty() {
            self.set_status("Select a device first.");
            return;
        }
        self.selected_serial = serial.to_string();
        self.emit(UiEvent::SelectedDevice(serial.to_string()));
        match self
            .adb
            .read_clipboard(serial, self.settings.install_helper, self.settings.sync_images)
        {
            Ok(android) if android.has_content() => match self.clipboard.write(&android) {
                Ok(()) => {
                    let baseline = SyncBaseline {
                        windows: android.clone(),
                        android: android.clone(),
                        has_windows: true,
                        has_android: true,
                        ..SyncBaseline::default()
                    };
                    self.baselines.insert(serial.to_string(), baseline);
                    self.emit_windows(android);
                    self.set_status(format!("Copied Android clipboard from {serial} to Windows."));
                }
                Err(error) => self.set_status(format!("Could not copy to Windows: {error}")),
            },
            Ok(_) => self.set_status("The Android clipboard is empty; Windows was not cleared."),
            Err(error) => self.set_status(format!("Android clipboard: {error}")),
        }
    }

    fn emit_windows(&mut self, clip: Clip) {
        let changed = self
            .last_windows
            .as_ref()
            .map_or(true, |previous| !previous.same_content(&clip));
        if changed {
            self.last_windows = Some(clip.clone());
            self.emit(UiEvent::WindowsClip(clip));
        }
    }

    fn emit_android(&mut self, clip: Clip) {
        let changed = self
            .last_android
            .as_ref()
            .map_or(true, |previous| !previous.same_content(&clip));
        if changed {
            self.last_android = Some(clip.clone());
            self.emit(UiEvent::AndroidClip(clip));
        }
    }

    fn set_status(&mut self, status: impl Into<String>) {
        let status = status.into();
        if self.last_status != status {
            self.last_status = status.clone();
            self.emit(UiEvent::Status(status));
        }
    }

    fn emit(&self, event: UiEvent) {
        (self.event)(event);
    }
}

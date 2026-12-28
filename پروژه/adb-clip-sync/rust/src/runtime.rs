use crate::adb::AdbService;
use crate::model::{
    ClipboardBackend, ClipboardHistory, ClipSource, Clip, DeviceInfo, HistoryItem, SyncAction,
    SyncBaseline, SyncPlanner,
};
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
    SearchHistory(String),
    ClearHistory,
    CopyHistoryToWindows(String),
    SendHistoryToAndroid(String),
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
    History(Vec<HistoryItem>),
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
    history: ClipboardHistory,
    history_query: String,
    defer_sync: Option<String>,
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
                    history: ClipboardHistory::default(),
                    history_query: String::new(),
                    defer_sync: None,
                };
                runtime.run();
            })
    }

    fn run(&mut self) {
        self.emit(UiEvent::Settings(self.settings.clone()));
        self.emit(UiEvent::Monitoring(self.monitoring));
        self.emit_history();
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
                self.defer_sync = None;
                self.emit(UiEvent::SelectedDevice(self.selected_serial.clone()));
                self.poll_once();
            }
            Command::SearchHistory(query) => {
                self.history_query = query;
                self.emit_history();
            }
            Command::ClearHistory => {
                self.history.clear();
                self.emit_history();
                self.set_status("Clipboard history cleared. Existing clipboards were not changed.");
            }
            Command::CopyHistoryToWindows(id) => self.restore_history(&id, false),
            Command::SendHistoryToAndroid(id) => self.restore_history(&id, true),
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
                    self.defer_sync = None;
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
        if self.defer_sync.is_some() {
            self.refresh_history_baseline();
            return;
        }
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

    fn restore_history(&mut self, id: &str, to_android: bool) {
        let Some(clip) = self.history.get(id).cloned() else {
            self.set_status("Select a clipboard history item first.");
            return;
        };
        if clip.is_empty() {
            self.set_status("This history item is empty.");
            return;
        }
        if to_android {
            if self.selected_serial.is_empty() {
                self.set_status("Select an online Android device first.");
                return;
            }
            let serial = self.selected_serial.clone();
            match self
                .adb
                .write_clipboard(&serial, &clip, self.settings.install_helper)
            {
                Ok(()) => {
                    // Do not let the next poll mistake the other side's old
                    // value for a new change and undo this explicit restore.
                    self.defer_sync = Some(serial.clone());
                    self.emit_android(clip);
                    self.set_status(format!("History item sent to {serial}."));
                }
                Err(error) => {
                    self.set_status(format!("Could not send history item to {serial}: {error}"));
                }
            }
        } else {
            match self.clipboard.write(&clip) {
                Ok(()) => {
                    let serial = self.selected_serial.clone();
                    if !serial.is_empty() {
                        self.defer_sync = Some(serial);
                    }
                    self.emit_windows(clip);
                    self.set_status("History item copied to the Windows clipboard.");
                }
                Err(error) => {
                    self.set_status(format!("Could not copy history item to Windows: {error}"));
                }
            }
        }
    }

    /// Re-read both sides after a history restore, but do not choose a sync
    /// action during this pass. Once both reads succeed, the baseline matches
    /// reality and normal monitoring can continue without an echo.
    fn refresh_history_baseline(&mut self) {
        let serial = self.defer_sync.clone().unwrap_or_default();
        if serial.is_empty() {
            self.defer_sync = None;
            return;
        }
        let windows = match self.clipboard.read() {
            Ok(clip) => clip,
            Err(error) => {
                self.set_status(format!("Windows clipboard: {error}"));
                return;
            }
        };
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
        self.emit_windows(windows.clone());
        self.emit_android(android.clone());
        let mut baseline = self.baselines.get(&serial).cloned().unwrap_or_default();
        baseline.windows = windows;
        baseline.android = android;
        baseline.has_windows = true;
        baseline.has_android = true;
        baseline.retry_windows = false;
        baseline.retry_android = false;
        baseline.suppress_next_android_change = false;
        self.baselines.insert(serial, baseline);
        self.defer_sync = None;
        self.set_status("History restore applied; synchronization baseline refreshed.");
    }

    fn emit_history(&self) {
        let items = self.history.items_matching(&self.history_query);
        self.emit(UiEvent::History(items));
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
            self.history.push(ClipSource::Windows, clip.clone());
            self.emit(UiEvent::WindowsClip(clip));
            self.emit_history();
        }
    }

    fn emit_android(&mut self, clip: Clip) {
        let changed = self
            .last_android
            .as_ref()
            .map_or(true, |previous| !previous.same_content(&clip));
        if changed {
            self.last_android = Some(clip.clone());
            self.history.push(ClipSource::Android, clip.clone());
            self.emit(UiEvent::AndroidClip(clip));
            self.emit_history();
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

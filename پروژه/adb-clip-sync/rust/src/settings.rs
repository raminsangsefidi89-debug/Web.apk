use std::env;
use std::fs;
use std::io;
use std::path::{Path, PathBuf};

#[derive(Clone, Debug, PartialEq, Eq)]
pub struct Settings {
    pub adb_path: String,
    pub interval_ms: u32,
    pub auto_start: bool,
    pub install_helper: bool,
    pub sync_images: bool,
}

impl Default for Settings {
    fn default() -> Self {
        Self {
            adb_path: String::new(),
            interval_ms: 2000,
            auto_start: false,
            install_helper: true,
            sync_images: true,
        }
    }
}

impl Settings {
    pub fn normalize(&mut self) {
        self.adb_path = self.adb_path.trim().to_string();
        self.interval_ms = self.interval_ms.clamp(500, 30_000);
    }

    pub fn load() -> Self {
        Self::load_from(&settings_path()).unwrap_or_default()
    }

    pub fn load_from(path: &Path) -> io::Result<Self> {
        let text = fs::read_to_string(path)?;
        let mut settings = Self::default();
        for raw in text.lines() {
            let line = raw.trim();
            if line.is_empty()
                || line.starts_with(';')
                || line.starts_with('#')
                || line.starts_with('[')
            {
                continue;
            }
            let Some((key, value)) = line.split_once('=') else {
                continue;
            };
            let key = key.trim().to_ascii_lowercase();
            let value = value.trim();
            match key.as_str() {
                "adbpath" => settings.adb_path = value.to_string(),
                "intervalms" => {
                    if let Ok(parsed) = value.parse::<u32>() {
                        settings.interval_ms = parsed;
                    }
                }
                "autostart" => settings.auto_start = read_bool(value),
                "installhelper" => settings.install_helper = read_bool(value),
                "syncimages" => settings.sync_images = read_bool(value),
                _ => {}
            }
        }
        settings.normalize();
        Ok(settings)
    }

    pub fn save(&self) -> io::Result<()> {
        self.save_to(&settings_path())
    }

    pub fn save_to(&self, path: &Path) -> io::Result<()> {
        let mut settings = self.clone();
        settings.normalize();
        if let Some(parent) = path.parent() {
            fs::create_dir_all(parent)?;
        }
        let text = format!(
            "[General]\nADBPath={}\nIntervalMs={}\nAutoStart={}\nInstallHelper={}\nSyncImages={}\n",
            settings.adb_path,
            settings.interval_ms,
            settings.auto_start as u8,
            settings.install_helper as u8,
            settings.sync_images as u8,
        );
        fs::write(path, text)
    }
}

fn read_bool(value: &str) -> bool {
    matches!(value, "1" | "true" | "True" | "yes" | "Yes")
}

pub fn data_directory() -> PathBuf {
    if let Some(value) = env::var_os("LOCALAPPDATA") {
        return PathBuf::from(value).join("ADBClipSync");
    }
    if let Some(value) = env::var_os("HOME") {
        return PathBuf::from(value).join(".adb-clip-sync");
    }
    env::temp_dir().join("ADBClipSync")
}

pub fn settings_path() -> PathBuf {
    data_directory().join("settings.ini")
}

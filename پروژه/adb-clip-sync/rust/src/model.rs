use std::sync::Arc;

/// The Android helper and the transfer format use the same bounded payload.
pub const MAX_PAYLOAD_BYTES: usize = 16 * 1024 * 1024;
/// Prevent a malicious or corrupt image header from causing an huge allocation.
pub const MAX_DECODED_PIXELS: usize = 16 * 1024 * 1024;

/// An image keeps both its original transfer representation and normalized
/// RGBA pixels. Arc makes baseline clones cheap during polling.
#[derive(Clone, Debug)]
pub struct Image {
    pub width: u32,
    pub height: u32,
    pub rgba: Arc<[u8]>,
    pub encoded: Arc<[u8]>,
}

impl Image {
    pub fn new(width: u32, height: u32, rgba: Vec<u8>, encoded: Vec<u8>) -> Result<Self, String> {
        if width == 0 || height == 0 {
            return Err("Image dimensions must be non-zero.".into());
        }
        let pixels = (width as usize)
            .checked_mul(height as usize)
            .ok_or_else(|| "Image dimensions overflow.".to_string())?;
        if pixels > MAX_DECODED_PIXELS {
            return Err("Image dimensions exceed the safety limit.".into());
        }
        let expected = pixels
            .checked_mul(4)
            .ok_or_else(|| "Image buffer size overflow.".to_string())?;
        if rgba.len() != expected {
            return Err(format!(
                "RGBA buffer has {} bytes; expected {expected}.",
                rgba.len()
            ));
        }
        if encoded.len() > MAX_PAYLOAD_BYTES {
            return Err("Encoded image exceeds the 16 MiB payload limit.".into());
        }
        Ok(Self {
            width,
            height,
            rgba: Arc::from(rgba),
            encoded: Arc::from(encoded),
        })
    }

    pub fn encoded_bytes(&self) -> &[u8] {
        self.encoded.as_ref()
    }

    pub fn rgba_bytes(&self) -> &[u8] {
        self.rgba.as_ref()
    }
}

/// A clipboard value can contain text and an image at the same time.
#[derive(Clone, Debug, Default)]
pub struct Clip {
    pub text: Option<Arc<str>>,
    pub image: Option<Image>,
}

impl Clip {
    pub fn empty() -> Self {
        Self::default()
    }

    pub fn from_text(text: impl Into<String>) -> Self {
        let text = text.into();
        Self {
            text: (!text.is_empty()).then(|| Arc::from(text)),
            image: None,
        }
    }

    pub fn with_image(mut self, image: Image) -> Self {
        self.image = Some(image);
        self
    }

    pub fn text(&self) -> &str {
        self.text.as_deref().unwrap_or("")
    }

    pub fn has_text(&self) -> bool {
        self.text.as_deref().is_some_and(|value| !value.is_empty())
    }

    pub fn has_image(&self) -> bool {
        self.image.is_some()
    }

    pub fn has_content(&self) -> bool {
        self.has_text() || self.has_image()
    }

    pub fn is_empty(&self) -> bool {
        !self.has_content()
    }

    /// Compare user-visible content, not a particular PNG/JPEG encoding.
    pub fn same_content(&self, other: &Self) -> bool {
        if self.is_empty() || other.is_empty() {
            return self.is_empty() == other.is_empty();
        }
        if self.text() != other.text() || self.has_image() != other.has_image() {
            return false;
        }
        match (&self.image, &other.image) {
            (None, None) => true,
            (Some(left), Some(right)) => {
                left.width == right.width
                    && left.height == right.height
                    && left.rgba == right.rgba
            }
            _ => false,
        }
    }

    pub fn filtered(mut self, sync_images: bool) -> Self {
        if !sync_images {
            self.image = None;
        }
        self
    }

    pub fn preview(&self) -> String {
        match (&self.text, &self.image) {
            (Some(text), Some(image)) if !text.is_empty() => format!(
                "Text + image ({} × {}, {} bytes)",
                image.width,
                image.height,
                image.encoded.len()
            ),
            (None, Some(image)) | (Some(_), Some(image)) => format!(
                "Image ({} × {}, {} bytes)",
                image.width,
                image.height,
                image.encoded.len()
            ),
            (Some(text), None) if !text.is_empty() => {
                let single_line: String = text.replace(['\r', '\n'], " ");
                let mut chars = single_line.chars();
                let prefix: String = chars.by_ref().take(100).collect();
                if chars.next().is_some() {
                    format!("{prefix}...")
                } else {
                    prefix
                }
            }
            _ => "Empty clipboard".into(),
        }
    }
}

/// A backend is called only from the runtime worker thread.
pub trait ClipboardBackend: Send {
    fn read(&mut self) -> Result<Clip, String>;
    fn write(&mut self, clip: &Clip) -> Result<(), String>;
}

/// Clipboard history is deliberately memory-only. Clipboard contents can be
/// sensitive, so they are never written to settings.ini or another disk file.
pub const CLIPBOARD_HISTORY_LIMIT: usize = 20;

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum ClipSource {
    Windows,
    Android,
}

impl ClipSource {
    pub fn label(self) -> &'static str {
        match self {
            Self::Windows => "Windows",
            Self::Android => "Android",
        }
    }
}

#[derive(Clone, Debug)]
struct HistoryEntry {
    id: u64,
    source: ClipSource,
    clip: Clip,
}

/// A lightweight, UI-friendly representation of a history entry.
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct HistoryItem {
    pub id: String,
    pub label: String,
    pub source: String,
}

#[derive(Clone, Debug, Default)]
pub struct ClipboardHistory {
    entries: Vec<HistoryEntry>,
    next_id: u64,
}

impl ClipboardHistory {
    /// Add a non-empty clip, de-duplicating equal content and keeping the
    /// newest entries first. Re-observing a clip moves its existing entry up
    /// without changing its identity or source.
    pub fn push(&mut self, source: ClipSource, clip: Clip) {
        if clip.is_empty() {
            return;
        }
        if let Some(index) = self
            .entries
            .iter()
            .position(|entry| entry.clip.same_content(&clip))
        {
            let entry = self.entries.remove(index);
            self.entries.insert(0, entry);
            return;
        }
        self.next_id = self.next_id.saturating_add(1);
        self.entries.insert(
            0,
            HistoryEntry {
                id: self.next_id,
                source,
                clip,
            },
        );
        self.entries.truncate(CLIPBOARD_HISTORY_LIMIT);
    }

    pub fn get(&self, id: &str) -> Option<&Clip> {
        let id = id.parse::<u64>().ok()?;
        self.entries
            .iter()
            .find(|entry| entry.id == id)
            .map(|entry| &entry.clip)
    }

    pub fn items(&self) -> Vec<HistoryItem> {
        self.entries.iter().map(Self::item).collect()
    }

    pub fn items_matching(&self, query: &str) -> Vec<HistoryItem> {
        let query = query.trim().to_lowercase();
        if query.is_empty() {
            return self.items();
        }
        self.entries
            .iter()
            .filter(|entry| {
                let clip = &entry.clip;
                clip.text().to_lowercase().contains(&query)
                    || clip.preview().to_lowercase().contains(&query)
                    || entry.source.label().to_lowercase().contains(&query)
            })
            .map(Self::item)
            .collect()
    }

    pub fn clear(&mut self) {
        self.entries.clear();
        // Keep next_id monotonic so a cleared entry can never be restored by
        // reusing an ID from the previous history.
    }

    pub fn len(&self) -> usize {
        self.entries.len()
    }

    pub fn is_empty(&self) -> bool {
        self.entries.is_empty()
    }

    fn item(entry: &HistoryEntry) -> HistoryItem {
        let kind = match (entry.clip.has_text(), entry.clip.has_image()) {
            (true, true) => "text + image",
            (true, false) => "text",
            (false, true) => "image",
            (false, false) => "empty",
        };
        HistoryItem {
            id: entry.id.to_string(),
            label: entry.clip.preview(),
            source: format!("{} · {kind}", entry.source.label()),
        }
    }
}

#[derive(Clone, Debug, PartialEq, Eq)]
pub struct DeviceInfo {
    pub serial: String,
    pub state: String,
    pub model: String,
    pub product: String,
}

impl DeviceInfo {
    pub fn is_online(&self) -> bool {
        self.state == "device"
    }

    pub fn display_name(&self) -> &str {
        if self.model.is_empty() {
            &self.serial
        } else {
            &self.model
        }
    }
}

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum SyncAction {
    None,
    PushWindows,
    PullAndroid,
}

#[derive(Clone, Debug, Default)]
pub struct SyncBaseline {
    pub windows: Clip,
    pub android: Clip,
    pub has_windows: bool,
    pub has_android: bool,
    pub retry_windows: bool,
    pub retry_android: bool,
    pub suppress_next_android_change: bool,
}

#[derive(Clone, Copy, Debug, Default, PartialEq, Eq)]
pub struct SyncChanges {
    pub windows: bool,
    pub android: bool,
    pub first_sight: bool,
}

pub struct SyncPlanner;

impl SyncPlanner {
    pub fn get_changes(
        baseline: &SyncBaseline,
        windows: &Clip,
        android: &Clip,
    ) -> SyncChanges {
        SyncChanges {
            first_sight: !baseline.has_android,
            windows: baseline.has_windows && !windows.same_content(&baseline.windows),
            android: baseline.has_android
                && !baseline.suppress_next_android_change
                && !android.same_content(&baseline.android),
        }
    }

    #[allow(clippy::too_many_arguments)]
    pub fn choose_action(
        changes: SyncChanges,
        baseline: &SyncBaseline,
        windows: &Clip,
        android: &Clip,
        windows_requested: bool,
        android_requested: bool,
    ) -> SyncAction {
        if windows_requested {
            return if windows.has_content() {
                SyncAction::PushWindows
            } else {
                SyncAction::None
            };
        }
        if android_requested {
            return if android.has_content() {
                SyncAction::PullAndroid
            } else {
                SyncAction::None
            };
        }
        if changes.windows && changes.android {
            return if windows.has_content() {
                SyncAction::PushWindows
            } else {
                SyncAction::None
            };
        }
        if changes.windows {
            return if windows.has_content() {
                SyncAction::PushWindows
            } else {
                SyncAction::None
            };
        }
        if changes.android {
            return if android.has_content() {
                SyncAction::PullAndroid
            } else {
                SyncAction::None
            };
        }
        if baseline.retry_windows && windows.has_content() {
            return SyncAction::PushWindows;
        }
        if baseline.retry_android && android.has_content() {
            return SyncAction::PullAndroid;
        }
        if changes.first_sight {
            if android.has_content() && (!windows.has_content() || !android.same_content(windows)) {
                return SyncAction::PullAndroid;
            }
            if windows.has_content() && !android.has_content() {
                return SyncAction::PushWindows;
            }
        }
        SyncAction::None
    }

    pub fn should_preserve_baseline_for_manual_request(
        android_request: bool,
        target_available: bool,
        is_target: bool,
        read_success: bool,
    ) -> bool {
        android_request && read_success && (!target_available || !is_target)
    }
}

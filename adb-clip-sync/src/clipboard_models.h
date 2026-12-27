#ifndef ADB_CLIP_SYNC_CLIPBOARD_MODELS_H_
#define ADB_CLIP_SYNC_CLIPBOARD_MODELS_H_

#include <algorithm>
#include <cstddef>
#include <cstdint>
#include <string>
#include <vector>

namespace adb_clip_sync {

enum class ImageEncoding { None, Encoded, Dib };

// UTF-8 text and image bytes are kept together so a clip with both
// representations is never accidentally reduced to text-only synchronization.
// Encoded images are PNG/JPEG/etc.; Dib images are Windows CF_DIB payloads.
struct ClipboardClip {
  bool hasText = false;
  std::string textUtf8;
  bool hasImage = false;
  ImageEncoding imageEncoding = ImageEncoding::None;
  std::vector<uint8_t> imageBytes;

  bool HasContent() const {
    return hasImage || (hasText && !textUtf8.empty());
  }
  bool IsEmpty() const { return !HasContent(); }
};

inline bool SameClipboardClip(const ClipboardClip& left,
                              const ClipboardClip& right) {
  if (left.IsEmpty() || right.IsEmpty()) return left.IsEmpty() == right.IsEmpty();
  return left.hasText == right.hasText && left.textUtf8 == right.textUtf8 &&
         left.hasImage == right.hasImage &&
         left.imageEncoding == right.imageEncoding &&
         left.imageBytes == right.imageBytes;
}

// A cheap change hint.  Equality of clips above remains authoritative; the
// hash is only used to avoid copying large buffers during ordinary polling.
inline uint64_t ClipboardHash(const ClipboardClip& clip) {
  uint64_t hash = 1469598103934665603ULL;
  auto add = [&hash](uint8_t value) {
    hash ^= value;
    hash *= 1099511628211ULL;
  };
  add(clip.hasText ? 1 : 0);
  add(clip.hasImage ? 2 : 0);
  add(static_cast<uint8_t>(clip.imageEncoding));
  for (unsigned char ch : clip.textUtf8) add(ch);
  for (uint8_t value : clip.imageBytes) add(value);
  return hash;
}

enum class SyncAction { None, PushWindows, PullAndroid };

// Baselines are retained per device, including while that device is disconnected.
// This is what lets a reconnect distinguish a new Android clip from a new Windows clip.
struct SyncBaseline {
  ClipboardClip windows;
  ClipboardClip android;
  bool hasWindows = false;
  bool hasAndroid = false;
  bool retryWindows = false;
  bool retryAndroid = false;
  bool suppressNextAndroidChange = false;
};

struct SyncChanges {
  bool windows = false;
  bool android = false;
  bool firstSight = false;
};

inline SyncChanges GetSyncChanges(const SyncBaseline& baseline,
                                  const ClipboardClip& windows,
                                  const ClipboardClip& android) {
  SyncChanges changes;
  changes.firstSight = !baseline.hasAndroid;
  changes.windows = baseline.hasWindows &&
      !SameClipboardClip(windows, baseline.windows);
  changes.android = baseline.hasAndroid && !baseline.suppressNextAndroidChange &&
      !SameClipboardClip(android, baseline.android);
  return changes;
}

// Explicit requests are always honored.  Automatic changes are directional;
// if both sides changed since the last observation, Windows wins rather than
// causing an echo loop.  Empty clips are observed but never automatically cleared.
inline SyncAction ChooseSyncAction(const SyncChanges& changes,
                                   const SyncBaseline& baseline,
                                   const ClipboardClip& windows,
                                   const ClipboardClip& android,
                                   bool windowsRequested,
                                   bool androidRequested) {
  if (windowsRequested) return windows.HasContent() ? SyncAction::PushWindows : SyncAction::None;
  if (androidRequested) return android.HasContent() ? SyncAction::PullAndroid : SyncAction::None;
  if (changes.windows && changes.android) {
    return windows.HasContent() ? SyncAction::PushWindows : SyncAction::None;
  }
  if (changes.windows) return windows.HasContent() ? SyncAction::PushWindows : SyncAction::None;
  if (changes.android) return android.HasContent() ? SyncAction::PullAndroid : SyncAction::None;
  if (baseline.retryWindows && windows.HasContent()) return SyncAction::PushWindows;
  if (baseline.retryAndroid && android.HasContent()) return SyncAction::PullAndroid;
  if (changes.firstSight) {
    if (android.HasContent() &&
        (!windows.HasContent() || !SameClipboardClip(android, windows))) {
      return SyncAction::PullAndroid;
    }
    if (windows.HasContent() && !android.HasContent()) return SyncAction::PushWindows;
  }
  return SyncAction::None;
}

// A manual Android -> Windows request must not acknowledge clipboard changes
// on any other device.  If the requested target cannot be read, preserve every
// readable device's baseline; if it can be read, preserve every non-target's.
inline bool ShouldPreserveBaselineForManualRequest(
    bool androidRequest, bool targetAvailable, bool isTarget, bool readSuccess) {
  return androidRequest && readSuccess && (!targetAvailable || !isTarget);
}

inline void RestoreBaselineForManualRequest(bool preserve,
                                             const SyncBaseline& preserved,
                                             SyncBaseline* current) {
  if (preserve && current) *current = preserved;
}

enum class HelperRecordType { Text, Image, Empty, Error, Ok, Version };

struct HelperRecord {
  HelperRecordType type = HelperRecordType::Empty;
  uint64_t size = 0;
  std::string message;
};

struct HelperProtocolResult {
  bool valid = false;
  bool hasError = false;
  std::string error;
  std::vector<HelperRecord> records;
};

inline bool ParseUnsigned(const std::string& value, uint64_t* result) {
  if (value.empty()) return false;
  uint64_t number = 0;
  for (char ch : value) {
    if (ch < '0' || ch > '9') return false;
    const unsigned digit = static_cast<unsigned>(ch - '0');
    if (number > (UINT64_MAX - digit) / 10) return false;
    number = number * 10 + digit;
  }
  *result = number;
  return true;
}

// Parse only the explicit v2 wire format.  Arbitrary clipboard text is never
// interpreted as a command or as an error, which is important for multiline
// Unicode clips and for images whose bytes are transferred separately.
inline HelperProtocolResult ParseHelperProtocol(const std::string& output) {
  HelperProtocolResult result;
  const std::string prefix = "ADB_CLIP_V2 ";
  size_t start = 0;
  while (start <= output.size()) {
    const size_t end = output.find('\n', start);
    std::string line = output.substr(
        start, end == std::string::npos ? std::string::npos : end - start);
    start = end == std::string::npos ? output.size() + 1 : end + 1;
    if (!line.empty() && line.back() == '\r') line.pop_back();
    if (line.empty()) continue;
    if (line.compare(0, prefix.size(), prefix) != 0) return result;
    const std::string body = line.substr(prefix.size());
    HelperRecord record;
    if (body == "EMPTY") {
      record.type = HelperRecordType::Empty;
    } else if (body == "OK TEXT" || body == "OK IMAGE" || body == "OK BOTH") {
      record.type = HelperRecordType::Ok;
      record.message = body;
    } else if (body == "VERSION 2") {
      record.type = HelperRecordType::Version;
    } else if (body.compare(0, 6, "ERROR ") == 0) {
      record.type = HelperRecordType::Error;
      record.message = body.substr(6);
      result.hasError = true;
      result.error = record.message;
    } else {
      const size_t space = body.find(' ');
      if (space == std::string::npos) return result;
      const std::string kind = body.substr(0, space);
      if (kind == "TEXT") record.type = HelperRecordType::Text;
      else if (kind == "IMAGE") record.type = HelperRecordType::Image;
      else return result;
      if (!ParseUnsigned(body.substr(space + 1), &record.size) ||
          record.size > 16 * 1024 * 1024ULL) {
        return result;
      }
    }
    result.records.push_back(record);
  }
  result.valid = !result.records.empty() && !result.hasError;
  return result;
}

// A read response describes exactly one clipboard value.  In particular, do
// not accept a stale EMPTY record alongside a TEXT/IMAGE record, or accept an
// OK/VERSION record as though it were clipboard data.
inline bool IsReadResponse(const HelperProtocolResult& result) {
  if (!result.valid || result.hasError || result.records.empty()) return false;
  int valueRecords = 0;
  bool sawEmpty = false;
  bool sawText = false;
  bool sawImage = false;
  for (const HelperRecord& record : result.records) {
    if (record.type == HelperRecordType::Empty) {
      sawEmpty = true;
      continue;
    }
    if (record.type != HelperRecordType::Text &&
        record.type != HelperRecordType::Image) return false;
    ++valueRecords;
    if (record.type == HelperRecordType::Text) {
      if (sawText) return false;
      sawText = true;
    } else {
      if (sawImage) return false;
      sawImage = true;
    }
  }
  if (sawEmpty) return result.records.size() == 1 && valueRecords == 0;
  return valueRecords == static_cast<int>(result.records.size()) &&
         valueRecords >= 1 && valueRecords <= 2 && (sawText || sawImage);
}

inline bool IsWriteResponse(const HelperProtocolResult& result,
                            const std::string& expected) {
  if (!result.valid || result.hasError || result.records.size() != 1) return false;
  const HelperRecord& record = result.records.front();
  return record.type == HelperRecordType::Ok && record.message == expected;
}

}  // namespace adb_clip_sync

#endif  // ADB_CLIP_SYNC_CLIPBOARD_MODELS_H_

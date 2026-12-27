#ifndef ADB_CLIP_SYNC_SOURCE_APP_H_
#define ADB_CLIP_SYNC_SOURCE_APP_H_

#include <cctype>
#include <string>

namespace adb_clip_sync {

inline bool IsPackageName(const std::string& value) {
  if (value.size() < 3 || value.front() == '.' || value.back() == '.') return false;
  bool hasDot = false;
  size_t segmentStart = 0;
  for (size_t i = 0; i <= value.size(); ++i) {
    if (i != value.size() && value[i] != '.') continue;
    if (i == segmentStart) return false;
    const unsigned char first = static_cast<unsigned char>(value[segmentStart]);
    if (!std::isalpha(first) && first != '_') return false;
    for (size_t j = segmentStart; j < i; ++j) {
      const unsigned char ch = static_cast<unsigned char>(value[j]);
      if (!std::isalnum(ch) && ch != '_') return false;
    }
    if (i != value.size()) {
      hasDot = true;
      segmentStart = i + 1;
    }
  }
  return hasDot;
}

// Extract a package from activity records such as
// "u0 com.example.app/com.example.app.Main" or "u0 com.example.app/.Main".
inline std::string PackageFromActivityLine(const std::string& line) {
  size_t slash = line.find('/');
  while (slash != std::string::npos) {
    size_t start = slash;
    while (start > 0) {
      const unsigned char ch = static_cast<unsigned char>(line[start - 1]);
      if (!std::isalnum(ch) && ch != '_' && ch != '.' && ch != '$') break;
      --start;
    }
    const std::string candidate = line.substr(start, slash - start);
    if (IsPackageName(candidate)) return candidate;
    slash = line.find('/', slash + 1);
  }
  return "";
}

// Android does not expose a reliable clipboard-owner API. These activity and
// window records provide a best-effort foreground package name instead.
inline std::string ExtractForegroundPackage(const std::string& output) {
  const char* const markers[] = {
      "mResumedActivity", "topResumedActivity", "mFocusedApp",
      "mCurrentFocus", "mFocusedActivity", "mLastPausedActivity"};
  for (const char* marker : markers) {
    const std::string needle(marker);
    size_t at = output.find(needle);
    while (at != std::string::npos) {
      const size_t end = output.find('\n', at);
      const std::string line = output.substr(
          at, end == std::string::npos ? std::string::npos : end - at);
      const std::string package = PackageFromActivityLine(line);
      if (!package.empty()) return package;
      at = output.find(needle, at + needle.size());
    }
  }
  return "";
}

}  // namespace adb_clip_sync

#endif  // ADB_CLIP_SYNC_SOURCE_APP_H_

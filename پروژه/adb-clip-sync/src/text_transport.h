#ifndef ADB_CLIP_SYNC_TEXT_TRANSPORT_H_
#define ADB_CLIP_SYNC_TEXT_TRANSPORT_H_

#include <string>

namespace adb_clip_sync {

// Quote one argument for the Android shell used by `adb shell`. Literal
// newlines are allowed inside single quotes, so multiline clipboard text is
// preserved without asking the helper to decode another format.
inline std::wstring ShellSingleQuote(const std::wstring& value) {
  std::wstring result = L"'";
  for (wchar_t ch : value) {
    if (ch == L'\'') result += L"'\\''";
    else result += ch;
  }
  result += L"'";
  return result;
}

inline std::wstring MakeHelperWriteCommand(const std::wstring& text) {
  return L"/data/local/tmp/adb_clip_sync " + ShellSingleQuote(text);
}

}  // namespace adb_clip_sync

#endif  // ADB_CLIP_SYNC_TEXT_TRANSPORT_H_

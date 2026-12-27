#pragma once

#include <string>
#include <vector>

namespace adb_clip_sync {

// Build only read-only IClipboard.getPrimaryClip transactions. Transaction
// numbers and arguments differ between Android releases; these layouts were
// checked against the corresponding AOSP IClipboard.aidl files.
inline std::vector<std::wstring> MakeClipboardServiceCall(int sdk) {
  if (sdk <= 0) return {};
  std::vector<std::wstring> call = {L"service", L"call", L"clipboard"};
  if (sdk <= 8) {
    call.insert(call.end(), {L"2", L"s16", L"com.android.shell"});
  } else if (sdk == 9) {
    call.insert(call.end(), {L"3", L"s16", L"com.android.shell"});
  } else if (sdk <= 11) {
    // Android 10 and 11 added the userId argument to transaction 3.
    call.insert(call.end(), {L"3", L"s16", L"com.android.shell", L"i32", L"0"});
  } else if (sdk <= 13) {
    call.insert(call.end(), {L"4", L"s16", L"com.android.shell", L"i32", L"0"});
  } else {
    call.insert(call.end(), {L"4", L"s16", L"com.android.shell", L"s16", L"",
                             L"i32", L"0", L"i32", L"0"});
  }
  return call;
}

}  // namespace adb_clip_sync

#ifndef ADB_CLIP_SYNC_EMERALD_THEME_H_
#define ADB_CLIP_SYNC_EMERALD_THEME_H_

#ifndef UNICODE
#define UNICODE
#endif
#ifndef _UNICODE
#define _UNICODE
#endif
#include <windows.h>

// Emerald Neon (style 7): one accent, dark glass surfaces and mint text.
namespace adb_clip_emerald {

inline const COLORREF kWindowColor = RGB(4, 15, 11);
inline const COLORREF kPanelColor = RGB(8, 30, 22);
inline const COLORREF kButtonColor = RGB(12, 48, 35);
inline const COLORREF kEditColor = RGB(5, 24, 17);
inline const COLORREF kTextColor = RGB(220, 255, 236);
inline const COLORREF kMutedTextColor = RGB(135, 180, 158);
inline const COLORREF kAccentColor = RGB(52, 211, 153);
inline const COLORREF kAccentStrong = RGB(16, 185, 129);
inline const COLORREF kAccentDark = RGB(6, 78, 59);
inline const COLORREF kBorderColor = RGB(45, 212, 191);

// SetWindowCompositionAttribute expects ABGR rather than COLORREF's BGR.
inline DWORD Abgr(BYTE alpha, COLORREF color) {
  return (static_cast<DWORD>(alpha) << 24) |
         (static_cast<DWORD>(GetBValue(color)) << 16) |
         (static_cast<DWORD>(GetGValue(color)) << 8) |
         static_cast<DWORD>(GetRValue(color));
}

}  // namespace adb_clip_emerald

#endif  // ADB_CLIP_SYNC_EMERALD_THEME_H_

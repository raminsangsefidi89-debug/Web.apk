#ifndef ADB_CLIP_SYNC_EMERALD_THEME_H_
#define ADB_CLIP_SYNC_EMERALD_THEME_H_

#ifndef UNICODE
#define UNICODE
#endif
#ifndef _UNICODE
#define _UNICODE
#endif
#include <windows.h>

// Clay Mint: the light, rounded palette used by the supplied UI reference.
// The historical namespace name is kept so existing rendering code remains
// source-compatible while the actual colors are now clay/mint rather than neon.
namespace adb_clip_emerald {

inline const COLORREF kWindowColor = RGB(247, 250, 246);
inline const COLORREF kPanelColor = RGB(255, 255, 255);
inline const COLORREF kButtonColor = RGB(232, 244, 231);
inline const COLORREF kEditColor = RGB(255, 255, 255);
inline const COLORREF kTextColor = RGB(35, 55, 43);
inline const COLORREF kMutedTextColor = RGB(105, 125, 113);
inline const COLORREF kAccentColor = RGB(122, 196, 132);
inline const COLORREF kAccentStrong = RGB(91, 174, 104);
inline const COLORREF kAccentDark = RGB(218, 239, 216);
inline const COLORREF kBorderColor = RGB(198, 222, 195);

// SetWindowCompositionAttribute expects ABGR rather than COLORREF's BGR.
inline DWORD Abgr(BYTE alpha, COLORREF color) {
  return (static_cast<DWORD>(alpha) << 24) |
         (static_cast<DWORD>(GetBValue(color)) << 16) |
         (static_cast<DWORD>(GetGValue(color)) << 8) |
         static_cast<DWORD>(GetRValue(color));
}

}  // namespace adb_clip_emerald

#endif  // ADB_CLIP_SYNC_EMERALD_THEME_H_

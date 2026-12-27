#ifndef ADB_CLIP_SYNC_EMERALD_UI_H_
#define ADB_CLIP_SYNC_EMERALD_UI_H_

#ifndef UNICODE
#define UNICODE
#endif
#ifndef _UNICODE
#define _UNICODE
#endif
#include <windows.h>
#include <dwmapi.h>

#include "emerald_theme.h"

namespace adb_clip_emerald {

// These two composition structures are not part of the public Windows SDK
// headers on every toolchain. Their layouts are stable Win32 ABI structures.
struct AccentPolicy {
  DWORD AccentState;
  DWORD AccentFlags;
  DWORD GradientColor;
  DWORD AnimationId;
};
struct CompositionData {
  DWORD Attribute;
  PVOID Data;
  SIZE_T SizeOfData;
};
using SetWindowCompositionAttributeFn =
    BOOL(WINAPI*)(HWND, CompositionData*);

inline const wchar_t* const kGlassProperty = L"ADBClipSyncEmeraldGlass";

inline void SetGlassState(HWND window, bool enabled) {
  if (!window) return;
  if (enabled) {
    SetPropW(window, kGlassProperty, reinterpret_cast<HANDLE>(1));
  } else {
    RemovePropW(window, kGlassProperty);
  }
}

inline bool IsGlass(HWND window) {
  // Child controls inherit the material from their top-level parent. Do not
  // walk an owner chain: a dialog is its own material layer.
  for (HWND current = window; current;) {
    if (GetPropW(current, kGlassProperty)) return true;
    if ((GetWindowLongW(current, GWL_STYLE) & WS_CHILD) == 0) break;
    current = GetParent(current);
  }
  return false;
}

inline bool ApplyAcrylic(HWND window) {
  const HMODULE user32 = GetModuleHandleW(L"user32.dll");
  if (!user32) return false;
  const auto setComposition = reinterpret_cast<SetWindowCompositionAttributeFn>(
      GetProcAddress(user32, "SetWindowCompositionAttribute"));
  if (!setComposition) return false;

  AccentPolicy policy = {};
  policy.AccentState = 4;  // ACCENT_ENABLE_ACRYLICBLURBEHIND
  policy.AccentFlags = 0;
  policy.GradientColor = Abgr(168, kWindowColor);
  policy.AnimationId = 0;
  CompositionData data = {};
  data.Attribute = 19;  // WCA_ACCENT_POLICY
  data.Data = &policy;
  data.SizeOfData = sizeof(policy);
  return setComposition(window, &data) != FALSE;
}

inline bool ApplyDwmChrome(HWND window) {
  if ((GetWindowLongW(window, GWL_STYLE) & WS_CAPTION) != 0) {
    MARGINS margins = {-1, -1, -1, -1};
    DwmExtendFrameIntoClientArea(window, &margins);
  }
  BOOL dark = FALSE;  // Clay Mint uses a light caption and client area.
  DwmSetWindowAttribute(window, DWMWA_USE_IMMERSIVE_DARK_MODE, &dark,
                        sizeof(dark));
  DWORD corner = DWMWCP_ROUND;
  const HRESULT cornerResult = DwmSetWindowAttribute(
      window, DWMWA_WINDOW_CORNER_PREFERENCE, &corner, sizeof(corner));
  COLORREF border = kBorderColor;
  DwmSetWindowAttribute(window, DWMWA_BORDER_COLOR, &border, sizeof(border));
  COLORREF caption = kWindowColor;
  DwmSetWindowAttribute(window, DWMWA_CAPTION_COLOR, &caption, sizeof(caption));
  COLORREF text = kTextColor;
  DwmSetWindowAttribute(window, DWMWA_TEXT_COLOR, &text, sizeof(text));
  return SUCCEEDED(cornerResult);
}

inline bool ApplyGlass(HWND window) {
  if (!window) return false;
  ApplyDwmChrome(window);
  // Acrylic gives the Clay Mint tint on Windows 10. On Windows 11, use the
  // system transient backdrop when the composition API is unavailable.
  bool glass = ApplyAcrylic(window);
  if (!glass) {
    DWORD backdrop = DWMSBT_TRANSIENTWINDOW;
    glass = SUCCEEDED(DwmSetWindowAttribute(
        window, DWMWA_SYSTEMBACKDROP_TYPE, &backdrop, sizeof(backdrop)));
  }
  SetGlassState(window, glass);
  return glass;
}

inline void EraseFallback(HWND window, HDC dc, HBRUSH fallback) {
  if (!dc || IsGlass(window)) return;
  RECT client = {};
  GetClientRect(window, &client);
  FillRect(dc, &client, fallback);
}

inline HBRUSH TransparentBrush() {
  return static_cast<HBRUSH>(GetStockObject(HOLLOW_BRUSH));
}

}  // namespace adb_clip_emerald

#endif  // ADB_CLIP_SYNC_EMERALD_UI_H_

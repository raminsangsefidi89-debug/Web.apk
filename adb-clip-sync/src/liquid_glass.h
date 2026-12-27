#ifndef ADB_CLIP_SYNC_LIQUID_GLASS_H_
#define ADB_CLIP_SYNC_LIQUID_GLASS_H_

#ifndef UNICODE
#define UNICODE
#endif
#ifndef _UNICODE
#define _UNICODE
#endif
#include <windows.h>
#include <gdiplus.h>

#include "emerald_theme.h"

#include <algorithm>
#include <cmath>
#include <cstdint>
#include <cstring>
#include <string>
#include <vector>

namespace adb_clip_liquid_glass {
namespace gp = Gdiplus;

inline gp::Color EmeraldColor(COLORREF color, BYTE alpha = 255) {
  return gp::Color(alpha, GetRValue(color), GetGValue(color), GetBValue(color));
}

inline constexpr int kMargin = 18;

// Notification layout is shared by the GDI fallback and the GDI+ renderer so
// measuring text and drawing it cannot drift apart.
inline constexpr int kNotificationMinContentWidth = 400;
inline constexpr int kNotificationMaxContentWidth = 680;
inline constexpr int kNotificationMinContentHeight = 150;
inline constexpr int kNotificationMaxContentHeight = 420;
inline constexpr int kNotificationTextX = 76;
inline constexpr int kNotificationTitleY = 18;
inline constexpr int kNotificationBodyY = 58;
inline constexpr int kNotificationBodyRight = 16;
inline constexpr int kNotificationBodyBottom = 18;

struct NotificationLayout {
  int width = 0;
  int height = 0;
  int contentWidth = 0;
  int contentHeight = 0;
  std::wstring title;
  std::wstring body;
};

inline int CALLBACK NotificationFontEnumProc(const LOGFONTW*,
                                              const TEXTMETRICW*, DWORD,
                                              LPARAM lParam) {
  *reinterpret_cast<bool*>(lParam) = true;
  return 0;
}

inline bool NotificationFontExists(HDC dc, const wchar_t* family) {
  if (!dc || !family) return false;
  bool found = false;
  EnumFontFamiliesW(dc, family, NotificationFontEnumProc,
                    reinterpret_cast<LPARAM>(&found));
  return found;
}

inline const wchar_t* NotificationFontFamily() {
  HDC dc = GetDC(nullptr);
  if (!dc) return L"Segoe UI";
  const wchar_t* const candidates[] = {
      L"Segoe UI Variable Text", L"Segoe UI Variable", L"Segoe UI", L"Tahoma"};
  const wchar_t* selected = L"Segoe UI";
  for (const wchar_t* candidate : candidates) {
    if (NotificationFontExists(dc, candidate)) {
      selected = candidate;
      break;
    }
  }
  ReleaseDC(nullptr, dc);
  return selected;
}

inline ULONG_PTR& Token() {
  static ULONG_PTR token = 0;
  return token;
}
inline bool& Initialized() {
  static bool initialized = false;
  return initialized;
}
inline bool& Ready() {
  static bool ready = false;
  return ready;
}

inline bool Initialize() {
  if (Initialized()) return Ready();
  gp::GdiplusStartupInput input;
  Ready() = gp::GdiplusStartup(&Token(), &input, nullptr) == gp::Ok;
  Initialized() = true;
  return Ready();
}

inline void Shutdown() {
  if (Initialized() && Ready()) gp::GdiplusShutdown(Token());
  Ready() = false;
  Initialized() = false;
  Token() = 0;
}

inline void BlurChannel(BYTE* pixels, std::vector<BYTE>* temporary,
                        int width, int height, int channel, int radius) {
  std::vector<int> prefix(static_cast<size_t>(std::max(width, height) + 1));
  for (int y = 0; y < height; ++y) {
    prefix[0] = 0;
    for (int x = 0; x < width; ++x) {
      prefix[x + 1] = prefix[x] + pixels[(y * width + x) * 4 + channel];
    }
    for (int x = 0; x < width; ++x) {
      const int left = std::max(0, x - radius);
      const int right = std::min(width - 1, x + radius);
      const int sum = prefix[right + 1] - prefix[left];
      (*temporary)[(y * width + x) * 4 + channel] =
          static_cast<BYTE>(sum / (right - left + 1));
    }
  }
  for (int x = 0; x < width; ++x) {
    prefix[0] = 0;
    for (int y = 0; y < height; ++y) {
      prefix[y + 1] = prefix[y] + (*temporary)[(y * width + x) * 4 + channel];
    }
    for (int y = 0; y < height; ++y) {
      const int top = std::max(0, y - radius);
      const int bottom = std::min(height - 1, y + radius);
      const int sum = prefix[bottom + 1] - prefix[top];
      pixels[(y * width + x) * 4 + channel] =
          static_cast<BYTE>(sum / (bottom - top + 1));
    }
  }
}

inline void Blur(BYTE* pixels, int width, int height, int radius) {
  if (!pixels || width <= 0 || height <= 0) return;
  radius = std::max(1, radius);
  std::vector<BYTE> temporary(static_cast<size_t>(width) * height * 4);
  for (int channel = 0; channel < 3; ++channel) {
    BlurChannel(pixels, &temporary, width, height, channel, radius);
  }
  for (int i = 0; i < width * height; ++i) pixels[i * 4 + 3] = 255;
}

inline BYTE SampleChannel(const std::vector<BYTE>& source, int width, int height,
                          int x, int y, int channel) {
  x = std::max(0, std::min(width - 1, x));
  y = std::max(0, std::min(height - 1, y));
  return source[(y * width + x) * 4 + channel];
}

// A restrained lens pass inspired by the refraction/dispersion demos in the
// reference projects. It is deliberately subtle so clipboard text remains
// readable: edge pixels bend slightly and RGB channels separate by one pixel.
inline void Refract(BYTE* pixels, int width, int height, int contentX,
                    int contentY, int contentWidth, int contentHeight) {
  if (!pixels || width <= 0 || height <= 0 || contentWidth <= 0 ||
      contentHeight <= 0) return;
  const std::vector<BYTE> source(pixels, pixels + width * height * 4);
  const float centerX = contentX + contentWidth * 0.5f;
  const float centerY = contentY + contentHeight * 0.5f;
  for (int y = contentY; y < contentY + contentHeight && y < height; ++y) {
    for (int x = contentX; x < contentX + contentWidth && x < width; ++x) {
      const float edgeX = std::min(x - contentX,
                                   contentX + contentWidth - 1 - x);
      const float edgeY = std::min(y - contentY,
                                   contentY + contentHeight - 1 - y);
      const float edgeDistance = std::max(0.0f, std::min(edgeX, edgeY));
      const float edge = std::max(0.0f, 1.0f - edgeDistance / 22.0f);
      const float lens = edge * edge * 0.055f;
      const int offsetX = static_cast<int>((x - centerX) * lens);
      const int offsetY = static_cast<int>((y - centerY) * lens);
      const int index = (y * width + x) * 4;
      // DIB pixels are BGRA. Offset each channel slightly for dispersion.
      pixels[index] = SampleChannel(source, width, height,
                                    x + offsetX - 1, y + offsetY, 0);
      pixels[index + 1] = SampleChannel(source, width, height,
                                        x + offsetX, y + offsetY, 1);
      pixels[index + 2] = SampleChannel(source, width, height,
                                        x + offsetX + 1, y + offsetY, 2);
    }
  }
}

struct ScreenCapture {
  HBITMAP bitmap = nullptr;
  BITMAPINFO info = {};
  BYTE* pixels = nullptr;
  int width = 0;
  int height = 0;
};

inline void ReleaseCapture(ScreenCapture* capture) {
  if (capture->bitmap) DeleteObject(capture->bitmap);
  capture->bitmap = nullptr;
  capture->pixels = nullptr;
}

inline bool CaptureScreen(int x, int y, int width, int height,
                          ScreenCapture* capture) {
  if (width <= 0 || height <= 0) return false;
  HDC screen = GetDC(nullptr);
  if (!screen) return false;
  HDC memory = CreateCompatibleDC(screen);
  if (!memory) {
    ReleaseDC(nullptr, screen);
    return false;
  }
  BITMAPINFO info = {};
  info.bmiHeader.biSize = sizeof(info.bmiHeader);
  info.bmiHeader.biWidth = width;
  info.bmiHeader.biHeight = -height;  // top-down DIB
  info.bmiHeader.biPlanes = 1;
  info.bmiHeader.biBitCount = 32;
  info.bmiHeader.biCompression = BI_RGB;
  void* pixels = nullptr;
  HBITMAP bitmap = CreateDIBSection(memory, &info, DIB_RGB_COLORS, &pixels,
                                    nullptr, 0);
  if (!bitmap || !pixels) {
    if (bitmap) DeleteObject(bitmap);
    DeleteDC(memory);
    ReleaseDC(nullptr, screen);
    return false;
  }
  HGDIOBJ old = SelectObject(memory, bitmap);
  const BOOL copied = BitBlt(memory, 0, 0, width, height, screen, x, y, SRCCOPY);
  SelectObject(memory, old);
  DeleteDC(memory);
  ReleaseDC(nullptr, screen);
  if (!copied) {
    DeleteObject(bitmap);
    return false;
  }
  capture->bitmap = bitmap;
  capture->info = info;
  capture->pixels = static_cast<BYTE*>(pixels);
  capture->width = width;
  capture->height = height;
  Blur(capture->pixels, width, height, 9);
  return true;
}

inline bool CaptureHasLightBackdrop(const ScreenCapture& capture) {
  if (!capture.pixels || capture.width <= 0 || capture.height <= 0) return false;
  unsigned long long total = 0;
  int samples = 0;
  // Clay Mint uses dark text on a light panel.  Only capture a bright desktop;
  // a dark desktop gets the deterministic light gradient fallback instead of
  // making the notification text unreadable.
  for (int y = 0; y < capture.height; y += 4) {
    for (int x = 0; x < capture.width; x += 4) {
      const BYTE* pixel = capture.pixels + (y * capture.width + x) * 4;
      total += (static_cast<unsigned int>(pixel[0]) +
                static_cast<unsigned int>(pixel[1]) +
                static_cast<unsigned int>(pixel[2])) / 3;
      ++samples;
    }
  }
  return samples > 0 && total / static_cast<unsigned int>(samples) >= 160;
}

// Keep the rendered DIB alive while a notification fades. Re-capturing the
// desktop on every timer tick would both flicker and capture the notification
// itself; SourceConstantAlpha provides a smooth fade without redrawing.
struct LayeredSurface {
  HBITMAP bitmap = nullptr;
  HDC dc = nullptr;
  HGDIOBJ previousBitmap = nullptr;
  int width = 0;
  int height = 0;
  POINT destination = {};
};

inline void ReleaseLayeredSurface(LayeredSurface* surface) {
  if (!surface) return;
  if (surface->dc) {
    if (surface->previousBitmap) {
      SelectObject(surface->dc, surface->previousBitmap);
    }
    DeleteDC(surface->dc);
  }
  if (surface->bitmap) DeleteObject(surface->bitmap);
  *surface = LayeredSurface{};
}

inline bool UpdateLayeredSurface(HWND window, const LayeredSurface& surface,
                                 BYTE opacity) {
  if (!window || !surface.dc || !surface.bitmap) return false;
  HDC screen = GetDC(nullptr);
  if (!screen) return false;
  SIZE size = {surface.width, surface.height};
  POINT source = {0, 0};
  POINT destination = surface.destination;
  BLENDFUNCTION blend = {};
  blend.BlendOp = AC_SRC_OVER;
  blend.SourceConstantAlpha = opacity;
  blend.AlphaFormat = AC_SRC_ALPHA;
  const BOOL updated = UpdateLayeredWindow(
      window, screen, &destination, &size, surface.dc, &source, 0, &blend,
      ULW_ALPHA);
  ReleaseDC(nullptr, screen);
  return updated != FALSE;
}

inline void AddRoundedRect(gp::GraphicsPath* path, gp::REAL x, gp::REAL y,
                           gp::REAL width, gp::REAL height, gp::REAL radius) {
  const gp::REAL maximum = std::min(width, height) / 2;
  radius = std::max<gp::REAL>(0, std::min(radius, maximum));
  const gp::REAL diameter = radius * 2;
  path->AddArc(x, y, diameter, diameter, 180, 90);
  path->AddArc(x + width - diameter, y, diameter, diameter, 270, 90);
  path->AddArc(x + width - diameter, y + height - diameter,
               diameter, diameter, 0, 90);
  path->AddArc(x, y + height - diameter, diameter, diameter, 90, 90);
  path->CloseFigure();
}

inline std::wstring FitNotificationBody(gp::Graphics* graphics,
                                        const gp::Font& font,
                                        const gp::StringFormat& format,
                                        const std::wstring& text, float width,
                                        float maximumHeight) {
  if (text.empty()) return std::wstring();
  auto fits = [&](const std::wstring& candidate) {
    if (candidate.empty()) return true;
    gp::RectF bounds;
    const gp::Status status = graphics->MeasureString(
        candidate.c_str(), static_cast<INT>(candidate.size()), &font,
        gp::RectF(0, 0, width, 10000), &format, &bounds);
    return status == gp::Ok && bounds.Height <= maximumHeight;
  };
  if (fits(text)) return text;
  const std::wstring ellipsis = L"\u2026";
  if (!fits(ellipsis)) return std::wstring();
  size_t low = 0;
  size_t high = text.size();
  while (low < high) {
    const size_t middle = low + (high - low + 1) / 2;
    if (fits(text.substr(0, middle) + ellipsis)) {
      low = middle;
    } else {
      high = middle - 1;
    }
  }
  // Do not leave half of a surrogate pair at the truncation boundary.
  if (low > 0 && low < text.size() &&
      text[low - 1] >= 0xD800 && text[low - 1] <= 0xDBFF &&
      text[low] >= 0xDC00 && text[low] <= 0xDFFF) {
    --low;
  }
  return text.substr(0, low) + ellipsis;
}

inline bool MeasureNotification(const std::wstring& source,
                                const std::wstring& text,
                                NotificationLayout* layout) {
  if (!layout || !Initialize()) return false;
  *layout = NotificationLayout{};
  layout->title = source.empty() ? L"Unknown app" : source;
  std::replace(layout->title.begin(), layout->title.end(), L'\r', L' ');
  std::replace(layout->title.begin(), layout->title.end(), L'\n', L' ');
  layout->body = text;

  HDC dc = GetDC(nullptr);
  if (!dc) return false;
  auto fail = [&]() {
    ReleaseDC(nullptr, dc);
    return false;
  };
  gp::Graphics graphics(dc);
  if (graphics.GetLastStatus() != gp::Ok) return fail();
  graphics.SetTextRenderingHint(gp::TextRenderingHintAntiAliasGridFit);
  const wchar_t* const family = NotificationFontFamily();
  gp::Font titleFont(family, 16.0f, gp::FontStyleBold, gp::UnitPixel);
  gp::Font bodyFont(family, 18.0f, gp::FontStyleRegular, gp::UnitPixel);
  if (titleFont.GetLastStatus() != gp::Ok ||
      bodyFont.GetLastStatus() != gp::Ok) {
    return fail();
  }

  gp::StringFormat titleFormat;
  titleFormat.SetFormatFlags(gp::StringFormatFlagsNoWrap);
  titleFormat.SetTrimming(gp::StringTrimmingEllipsisCharacter);
  titleFormat.SetHotkeyPrefix(gp::HotkeyPrefixNone);
  gp::StringFormat bodyFormat;
  bodyFormat.SetTrimming(gp::StringTrimmingEllipsisCharacter);
  bodyFormat.SetHotkeyPrefix(gp::HotkeyPrefixNone);
  gp::StringFormat noWrapFormat;
  noWrapFormat.SetFormatFlags(gp::StringFormatFlagsNoWrap);
  noWrapFormat.SetHotkeyPrefix(gp::HotkeyPrefixNone);

  auto measureWidth = [&](const std::wstring& value, const gp::Font& font,
                          const gp::StringFormat& format, float* width) {
    if (value.empty()) {
      *width = 0;
      return true;
    }
    gp::RectF bounds;
    const gp::Status status = graphics.MeasureString(
        value.c_str(), static_cast<INT>(value.size()), &font,
        gp::RectF(0, 0, 10000, 1000), &format, &bounds);
    if (status != gp::Ok) return false;
    *width = bounds.Width;
    return true;
  };

  float titleWidth = 0;
  if (!measureWidth(layout->title, titleFont, titleFormat, &titleWidth)) {
    return fail();
  }
  float bodyWidth = 0;
  size_t lineStart = 0;
  for (;;) {
    const size_t lineEnd = text.find_first_of(L"\r\n", lineStart);
    const std::wstring line = text.substr(lineStart, lineEnd - lineStart);
    float lineWidth = 0;
    if (!measureWidth(line, bodyFont, noWrapFormat, &lineWidth)) return fail();
    bodyWidth = std::max(bodyWidth, lineWidth);
    if (lineEnd == std::wstring::npos) break;
    lineStart = lineEnd + 1;
    if (text[lineEnd] == L'\r' && lineStart < text.size() &&
        text[lineStart] == L'\n') {
      ++lineStart;
    }
  }

  const int desiredWidth = static_cast<int>(std::ceil(
      std::max(titleWidth, bodyWidth) + kNotificationTextX +
      kNotificationBodyRight + 4));
  layout->contentWidth = std::max(
      kNotificationMinContentWidth,
      std::min(kNotificationMaxContentWidth, desiredWidth));
  const float wrappedWidth = static_cast<float>(
      layout->contentWidth - kNotificationTextX - kNotificationBodyRight);
  float wrappedHeight = 24.0f;
  if (!text.empty()) {
    gp::RectF bounds;
    const gp::Status status = graphics.MeasureString(
        text.c_str(), static_cast<INT>(text.size()), &bodyFont,
        gp::RectF(0, 0, wrappedWidth, 10000), &bodyFormat, &bounds);
    if (status != gp::Ok) return fail();
    wrappedHeight = bounds.Height;
  }
  const int bodyHeight = static_cast<int>(std::ceil(wrappedHeight)) + 4;
  const int maximumBodyHeight =
      kNotificationMaxContentHeight - kNotificationBodyY -
      kNotificationBodyBottom;
  if (bodyHeight > maximumBodyHeight) {
    layout->body = FitNotificationBody(&graphics, bodyFont, bodyFormat, text,
                                       wrappedWidth,
                                       static_cast<float>(maximumBodyHeight));
  }
  layout->contentHeight = std::max(
      kNotificationMinContentHeight,
      std::min(kNotificationMaxContentHeight,
               kNotificationBodyY + bodyHeight + kNotificationBodyBottom));
  layout->width = layout->contentWidth + 2 * kMargin;
  layout->height = layout->contentHeight + 2 * kMargin;
  ReleaseDC(nullptr, dc);
  return layout->width > 0 && layout->height > 0;
}

inline bool PublishLayeredSurface(HWND window, gp::Bitmap* glass,
                                  const RECT& windowRect,
                                  LayeredSurface* surface, BYTE opacity) {
  if (!glass || !surface) return false;
  const int width = windowRect.right - windowRect.left;
  const int height = windowRect.bottom - windowRect.top;
  if (width <= 0 || height <= 0) return false;
  HDC screen = GetDC(nullptr);
  if (!screen) return false;
  HDC memory = CreateCompatibleDC(screen);
  if (!memory) {
    ReleaseDC(nullptr, screen);
    return false;
  }
  BITMAPINFO info = {};
  info.bmiHeader.biSize = sizeof(info.bmiHeader);
  info.bmiHeader.biWidth = width;
  info.bmiHeader.biHeight = -height;
  info.bmiHeader.biPlanes = 1;
  info.bmiHeader.biBitCount = 32;
  info.bmiHeader.biCompression = BI_RGB;
  void* pixels = nullptr;
  HBITMAP bitmap = CreateDIBSection(memory, &info, DIB_RGB_COLORS, &pixels,
                                    nullptr, 0);
  if (!bitmap || !pixels) {
    if (bitmap) DeleteObject(bitmap);
    DeleteDC(memory);
    ReleaseDC(nullptr, screen);
    return false;
  }
  HGDIOBJ previous = SelectObject(memory, bitmap);
  gp::BitmapData data = {};
  gp::Rect lockRect(0, 0, width, height);
  const gp::Status lockStatus = glass->LockBits(
      &lockRect, gp::ImageLockModeRead, PixelFormat32bppPARGB, &data);
  if (lockStatus != gp::Ok || !data.Scan0) {
    if (lockStatus == gp::Ok) glass->UnlockBits(&data);
    SelectObject(memory, previous);
    DeleteObject(bitmap);
    DeleteDC(memory);
    ReleaseDC(nullptr, screen);
    return false;
  }
  for (int y = 0; y < height; ++y) {
    std::memcpy(static_cast<BYTE*>(pixels) + y * width * 4,
                static_cast<BYTE*>(data.Scan0) + y * data.Stride,
                static_cast<size_t>(width) * 4);
  }
  glass->UnlockBits(&data);
  surface->bitmap = bitmap;
  surface->dc = memory;
  surface->previousBitmap = previous;
  surface->width = width;
  surface->height = height;
  surface->destination.x = windowRect.left;
  surface->destination.y = windowRect.top;
  if (!UpdateLayeredSurface(window, *surface, opacity)) {
    ReleaseLayeredSurface(surface);
    return false;
  }
  return true;
}

inline bool Render(HWND window, HICON icon, const NotificationLayout& layout,
                   LayeredSurface* surface, bool useBackdrop = true,
                   BYTE opacity = 255) {
  if (!Initialize() || !surface || layout.width <= 0 || layout.height <= 0) {
    return false;
  }
  ReleaseLayeredSurface(surface);
  RECT windowRect = {};
  if (!GetWindowRect(window, &windowRect)) return false;
  const int bitmapWidth = layout.width;
  const int bitmapHeight = layout.height;
  const int contentWidth = layout.contentWidth;
  const int contentHeight = layout.contentHeight;
  if (contentWidth <= 0 || contentHeight <= 0 ||
      bitmapWidth != windowRect.right - windowRect.left ||
      bitmapHeight != windowRect.bottom - windowRect.top) {
    return false;
  }

  ScreenCapture capture;
  const bool captured = useBackdrop &&
      CaptureScreen(windowRect.left, windowRect.top, bitmapWidth, bitmapHeight,
                    &capture) &&
      CaptureHasLightBackdrop(capture);
  if (captured) {
    Refract(capture.pixels, bitmapWidth, bitmapHeight, kMargin, kMargin,
            contentWidth, contentHeight);
  }
  gp::Bitmap* backdrop = captured
      ? gp::Bitmap::FromHBITMAP(capture.bitmap, nullptr) : nullptr;

  // UpdateLayeredWindow expects premultiplied BGRA pixels.
  gp::Bitmap glass(bitmapWidth, bitmapHeight, PixelFormat32bppPARGB);
  if (glass.GetLastStatus() != gp::Ok) {
    delete backdrop;
    ReleaseCapture(&capture);
    return false;
  }
  gp::Graphics graphics(&glass);
  graphics.SetSmoothingMode(gp::SmoothingModeAntiAlias);
  graphics.SetInterpolationMode(gp::InterpolationModeHighQualityBicubic);
  graphics.SetTextRenderingHint(gp::TextRenderingHintAntiAliasGridFit);
  graphics.Clear(gp::Color(0, 0, 0, 0));

  // Layered translucent rounded shadows make the panel float above the desktop.
  for (int i = 10; i >= 1; --i) {
    gp::GraphicsPath shadow;
    AddRoundedRect(&shadow, kMargin - i, kMargin - i + 4,
                   contentWidth + 2 * i, contentHeight + 2 * i, 28 + 2 * i);
    gp::SolidBrush shadowBrush(gp::Color(9, 0, 0, 0));
    graphics.FillPath(&shadowBrush, &shadow);
  }

  gp::GraphicsPath glassPath;
  AddRoundedRect(&glassPath, kMargin, kMargin, contentWidth, contentHeight, 28);
  graphics.SetClip(&glassPath);
  // Establish an opaque Clay base before adding the translucent backdrop.
  // Some GDI+ DIB/layered-window combinations discard or misinterpret the
  // alpha channel; without this base a clipboard notification can appear as
  // a white rectangle instead of a mint panel.
  gp::SolidBrush baseBrush(
      EmeraldColor(adb_clip_emerald::kWindowColor));
  graphics.FillPath(&baseBrush, &glassPath);
  if (backdrop) {
    gp::ColorMatrix matrix = {};
    matrix.m[0][0] = 1.0f;
    matrix.m[1][1] = 1.0f;
    matrix.m[2][2] = 1.0f;
    matrix.m[3][3] = 0.62f;
    matrix.m[4][4] = 1.0f;
    gp::ImageAttributes attributes;
    attributes.SetColorMatrix(&matrix);
    graphics.DrawImage(backdrop, gp::Rect(0, 0, bitmapWidth, bitmapHeight),
                       0, 0, bitmapWidth, bitmapHeight, gp::UnitPixel, &attributes);
  } else {
    gp::LinearGradientBrush backdropBrush(
        gp::Rect(0, 0, bitmapWidth, bitmapHeight),
        EmeraldColor(adb_clip_emerald::kPanelColor),
        EmeraldColor(adb_clip_emerald::kWindowColor),
        gp::LinearGradientModeVertical);
    graphics.FillRectangle(&backdropBrush, 0, 0, bitmapWidth, bitmapHeight);
  }
  gp::LinearGradientBrush tint(
      gp::Rect(kMargin, kMargin, contentWidth, contentHeight),
      EmeraldColor(adb_clip_emerald::kPanelColor, 142),
      EmeraldColor(adb_clip_emerald::kWindowColor, 142),
      gp::LinearGradientModeVertical);
  graphics.FillPath(&tint, &glassPath);
  graphics.ResetClip();

  // A soft top reflection without an inner stroke. The old inner rounded
  // outline could look like a scrollbar/separator across short notifications.
  graphics.SetClip(&glassPath);
  gp::LinearGradientBrush reflectionBrush(
      gp::Rect(kMargin, kMargin, contentWidth, contentHeight * 0.34f),
      gp::Color(70, 255, 255, 255), gp::Color(0, 255, 255, 255),
      gp::LinearGradientModeVertical);
  graphics.FillRectangle(
      &reflectionBrush,
      gp::RectF(kMargin, kMargin, contentWidth, contentHeight * 0.34f));
  graphics.ResetClip();
  gp::Pen glow(EmeraldColor(adb_clip_emerald::kAccentColor, 42), 5.0f);
  graphics.DrawPath(&glow, &glassPath);
  gp::Pen border(EmeraldColor(adb_clip_emerald::kAccentColor, 210), 1.4f);
  graphics.DrawPath(&border, &glassPath);

  gp::GraphicsPath iconWell;
  AddRoundedRect(&iconWell, kMargin + 16, kMargin + 16, 48, 48, 14);
  gp::LinearGradientBrush iconBrush(
      gp::Rect(kMargin + 16, kMargin + 16, 48, 48),
      EmeraldColor(adb_clip_emerald::kAccentStrong, 235),
      EmeraldColor(adb_clip_emerald::kAccentColor, 235),
      gp::LinearGradientModeVertical);
  graphics.FillPath(&iconBrush, &iconWell);
  if (icon) {
    gp::Bitmap* iconBitmap = gp::Bitmap::FromHICON(icon);
    if (iconBitmap) {
      graphics.DrawImage(iconBitmap, gp::Rect(kMargin + 24, kMargin + 24, 32, 32));
      delete iconBitmap;
    }
  }

  const gp::REAL statusX = kMargin + contentWidth - 30.0f;
  const gp::REAL statusY = kMargin + 24.0f;
  gp::SolidBrush statusGlow(EmeraldColor(adb_clip_emerald::kAccentColor, 48));
  graphics.FillEllipse(&statusGlow,
                       gp::RectF(statusX - 3, statusY - 3, 12, 12));
  gp::SolidBrush statusDot(EmeraldColor(adb_clip_emerald::kAccentColor));
  graphics.FillEllipse(&statusDot, gp::RectF(statusX, statusY, 6, 6));

  const wchar_t* const fontFamily = NotificationFontFamily();
  gp::Font titleFont(fontFamily, 16.0f, gp::FontStyleBold, gp::UnitPixel);
  gp::SolidBrush titleBrush(EmeraldColor(adb_clip_emerald::kTextColor));
  gp::StringFormat titleFormat;
  titleFormat.SetFormatFlags(gp::StringFormatFlagsNoWrap);
  titleFormat.SetTrimming(gp::StringTrimmingEllipsisCharacter);
  titleFormat.SetHotkeyPrefix(gp::HotkeyPrefixNone);
  titleFormat.SetLineAlignment(gp::StringAlignmentNear);
  graphics.DrawString(layout.title.c_str(),
                      static_cast<INT>(layout.title.size()), &titleFont,
                      gp::RectF(kMargin + kNotificationTextX,
                                kMargin + kNotificationTitleY,
                                contentWidth - kNotificationTextX -
                                    kNotificationBodyRight,
                                30),
                      &titleFormat, &titleBrush);
  gp::Font bodyFont(fontFamily, 18.0f, gp::FontStyleRegular, gp::UnitPixel);
  gp::SolidBrush bodyBrush(EmeraldColor(adb_clip_emerald::kTextColor, 245));
  gp::StringFormat bodyFormat;
  bodyFormat.SetTrimming(gp::StringTrimmingEllipsisCharacter);
  bodyFormat.SetHotkeyPrefix(gp::HotkeyPrefixNone);
  bodyFormat.SetLineAlignment(gp::StringAlignmentNear);
  graphics.DrawString(layout.body.c_str(),
                      static_cast<INT>(layout.body.size()), &bodyFont,
                      gp::RectF(kMargin + kNotificationTextX,
                                kMargin + kNotificationBodyY,
                                contentWidth - kNotificationTextX -
                                    kNotificationBodyRight,
                                contentHeight - kNotificationBodyY -
                                    kNotificationBodyBottom),
                      &bodyFormat, &bodyBrush);

  const bool published = PublishLayeredSurface(window, &glass, windowRect,
                                                surface, opacity);
  delete backdrop;
  ReleaseCapture(&capture);
  return published;
}

}  // namespace adb_clip_liquid_glass

#endif  // ADB_CLIP_SYNC_LIQUID_GLASS_H_

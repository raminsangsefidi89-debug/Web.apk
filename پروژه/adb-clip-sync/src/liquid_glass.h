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
#include <cstdint>
#include <string>
#include <vector>

namespace adb_clip_liquid_glass {
namespace gp = Gdiplus;

inline gp::Color EmeraldColor(COLORREF color, BYTE alpha = 255) {
  return gp::Color(alpha, GetRValue(color), GetGValue(color), GetBValue(color));
}

inline constexpr int kMargin = 18;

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

inline bool Render(HWND window, HICON icon, const std::wstring& source,
                   const std::wstring& text) {
  if (!Initialize()) return false;
  RECT windowRect = {};
  if (!GetWindowRect(window, &windowRect)) return false;
  const int bitmapWidth = windowRect.right - windowRect.left;
  const int bitmapHeight = windowRect.bottom - windowRect.top;
  const int contentWidth = bitmapWidth - 2 * kMargin;
  const int contentHeight = bitmapHeight - 2 * kMargin;
  if (contentWidth <= 0 || contentHeight <= 0) return false;

  ScreenCapture capture;
  const bool captured = CaptureScreen(windowRect.left, windowRect.top,
                                      bitmapWidth, bitmapHeight, &capture);
  if (captured) {
    Refract(capture.pixels, bitmapWidth, bitmapHeight, kMargin, kMargin,
            contentWidth, contentHeight);
  }
  gp::Bitmap* backdrop = captured
      ? gp::Bitmap::FromHBITMAP(capture.bitmap, nullptr) : nullptr;

  gp::Bitmap glass(bitmapWidth, bitmapHeight, PixelFormat32bppARGB);
  if (glass.GetLastStatus() != gp::Ok) {
    delete backdrop;
    ReleaseCapture(&capture);
    return false;
  }
  gp::Graphics graphics(&glass);
  graphics.SetSmoothingMode(gp::SmoothingModeAntiAlias);
  graphics.SetInterpolationMode(gp::InterpolationModeHighQualityBicubic);
  graphics.SetTextRenderingHint(gp::TextRenderingHintClearTypeGridFit);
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

  // A soft top reflection and a fine luminous border complete the glass look.
  graphics.SetClip(&glassPath);
  gp::GraphicsPath reflection;
  AddRoundedRect(&reflection, kMargin + 2, kMargin + 2,
                 contentWidth - 4, contentHeight * 0.48f, 24);
  gp::LinearGradientBrush reflectionBrush(
      gp::Rect(kMargin, kMargin, contentWidth, contentHeight * 0.48f),
      gp::Color(48, 220, 255, 220), gp::Color(0, 220, 255, 220),
      gp::LinearGradientModeVertical);
  graphics.FillPath(&reflectionBrush, &reflection);
  graphics.ResetClip();
  gp::Pen glow(EmeraldColor(adb_clip_emerald::kAccentColor, 42), 5.0f);
  graphics.DrawPath(&glow, &glassPath);
  gp::Pen border(EmeraldColor(adb_clip_emerald::kAccentColor, 210), 1.4f);
  graphics.DrawPath(&border, &glassPath);
  gp::Pen innerHighlight(gp::Color(90, 220, 255, 190), 1.0f);
  gp::GraphicsPath inner;
  AddRoundedRect(&inner, kMargin + 2, kMargin + 2,
                 contentWidth - 4, contentHeight - 4, 26);
  graphics.DrawPath(&innerHighlight, &inner);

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

  gp::Font titleFont(L"Segoe UI", 12.0f, gp::FontStyleBold, gp::UnitPixel);
  gp::SolidBrush titleBrush(EmeraldColor(adb_clip_emerald::kTextColor));
  gp::StringFormat titleFormat;
  titleFormat.SetTrimming(gp::StringTrimmingEllipsisCharacter);
  titleFormat.SetLineAlignment(gp::StringAlignmentNear);
  graphics.DrawString(source.c_str(), -1, &titleFont,
                      gp::RectF(kMargin + 76, kMargin + 18,
                                contentWidth - 112, 28),
                      &titleFormat, &titleBrush);
  gp::Font bodyFont(L"Segoe UI", 13.0f, gp::FontStyleRegular, gp::UnitPixel);
  gp::SolidBrush bodyBrush(EmeraldColor(adb_clip_emerald::kMutedTextColor, 245));
  gp::StringFormat bodyFormat;
  bodyFormat.SetTrimming(gp::StringTrimmingEllipsisCharacter);
  bodyFormat.SetLineAlignment(gp::StringAlignmentNear);
  graphics.DrawString(text.c_str(), -1, &bodyFont,
                      gp::RectF(kMargin + 76, kMargin + 54,
                                contentWidth - 92, contentHeight - 70),
                      &bodyFormat, &bodyBrush);

  HBITMAP bitmapHandle = nullptr;
  if (glass.GetHBITMAP(gp::Color(0, 0, 0, 0), &bitmapHandle) != gp::Ok ||
      !bitmapHandle) {
    delete backdrop;
    ReleaseCapture(&capture);
    return false;
  }
  HDC screen = GetDC(nullptr);
  HDC memory = screen ? CreateCompatibleDC(screen) : nullptr;
  if (!memory) {
    if (screen) ReleaseDC(nullptr, screen);
    DeleteObject(bitmapHandle);
    delete backdrop;
    ReleaseCapture(&capture);
    return false;
  }
  HGDIOBJ oldBitmap = SelectObject(memory, bitmapHandle);
  SIZE size = {bitmapWidth, bitmapHeight};
  POINT sourcePoint = {0, 0};
  POINT destination = {windowRect.left, windowRect.top};
  BLENDFUNCTION blend = {};
  blend.BlendOp = AC_SRC_OVER;
  blend.SourceConstantAlpha = 255;
  blend.AlphaFormat = AC_SRC_ALPHA;
  const BOOL updated = UpdateLayeredWindow(
      window, screen, &destination, &size, memory, &sourcePoint, 0, &blend,
      ULW_ALPHA);
  SelectObject(memory, oldBitmap);
  DeleteDC(memory);
  if (screen) ReleaseDC(nullptr, screen);
  DeleteObject(bitmapHandle);
  delete backdrop;
  ReleaseCapture(&capture);
  return updated != FALSE;
}

}  // namespace adb_clip_liquid_glass

#endif  // ADB_CLIP_SYNC_LIQUID_GLASS_H_

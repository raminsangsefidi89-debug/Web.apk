#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""Emerald/Liquid-Glass SVG previews for ADB Clipboard Sync.

Run through ``python3 tools/readme_assets.py`` so all repository artwork is
regenerated from one entry point.  These are design previews based on the
Win32 layout, not claims of a device screenshot.
"""
import os
import readme_assets as ra

EMERALD = "#34D399"
MINT = "#9AF2C8"
DEEP = "#071A17"
BLUE = "#37B6FF"
VIOLET = "#7C6BFF"
ADOCS = os.path.join(ra.ROOT, "پروژه", "adb-clip-sync", "docs")


def clipboard(x, y, size, color=EMERALD):
    """Small original clipboard/sync mark; no bitmap dependency."""
    s = size / 64.0
    return (
        '<g transform="translate(%s,%s) scale(%s)">'
        '<rect x="12" y="8" width="40" height="48" rx="8" fill="#0B2822" stroke="%s" stroke-width="2"/>'
        '<rect x="23" y="3" width="18" height="10" rx="4" fill="%s" fill-opacity="0.35" stroke="%s" stroke-width="2"/>'
        '<path d="M22 29h20M22 39h14M22 49h18" stroke="%s" stroke-width="3" stroke-linecap="round"/>'
        '<path d="M7 25c-5 8-4 18 3 24M57 39c5-8 4-18-3-24" fill="none" stroke="%s" stroke-width="2.5" stroke-linecap="round"/>'
        '<path d="m5 20 2 6 6-2M59 44l-2-6-6 2" fill="none" stroke="%s" stroke-width="2.5" stroke-linecap="round" stroke-linejoin="round"/>'
        '</g>' % (x, y, s, color, color, color, color, color, color)
    )


def phone(x, y, w, h, color=EMERALD):
    return (
        '<rect x="%s" y="%s" width="%s" height="%s" rx="%s" fill="#071411" stroke="%s" stroke-opacity="0.65" stroke-width="2"/>'
        '<rect x="%s" y="%s" width="%s" height="%s" rx="%s" fill="#0D2922" stroke="#ffffff" stroke-opacity="0.12"/>'
        '<circle cx="%s" cy="%s" r="%s" fill="%s" fill-opacity="0.22"/>'
        '<path d="M%s %s h%s M%s %s h%s" stroke="%s" stroke-width="3" stroke-linecap="round"/>'
        % (x, y, w, h, w * .12, color, x + w * .08, y + h * .08, w * .84, h * .84, w * .08,
           x + w * .5, y + h * .28, w * .18, color,
           x + w * .22, y + h * .52, w * .56, x + w * .22, y + h * .65, w * .40, color)
    )


def monitor(x, y, w, h, color=BLUE):
    return (
        '<rect x="%s" y="%s" width="%s" height="%s" rx="18" fill="#08131B" stroke="%s" stroke-opacity="0.7" stroke-width="2"/>'
        '<rect x="%s" y="%s" width="%s" height="%s" rx="10" fill="#102A2A" stroke="#ffffff" stroke-opacity="0.12"/>'
        '<path d="M%s %s v%s M%s %s h%s" stroke="%s" stroke-width="5" stroke-linecap="round"/>'
        % (x, y, w, h, color, x + w * .06, y + h * .07, w * .88, h * .72,
           x + w * .5, y + h, h * .16, x + w * .32, y + h + h * .16, w * .36, color)
    )


def card_art(x, y, w, h):
    cid = "adb-card-clip"
    b = ['<clipPath id="%s"><rect x="%s" y="%s" width="%s" height="%s" rx="24"/></clipPath>' % (cid, x, y, w, h),
         '<g clip-path="url(#%s)">' % cid,
         '<rect x="%s" y="%s" width="%s" height="%s" fill="#06120F"/>' % (x, y, w, h),
         ra.glow(x + w * .78, y + h * .18, w * .46, h * .48, EMERALD, .34),
         ra.glow(x + w * .18, y + h * .85, w * .44, h * .40, BLUE, .22),
         phone(x + 42, y + 48, 112, 174),
         monitor(x + 244, y + 62, 122, 92),
         '<path d="M%s %s C%s %s %s %s %s %s" fill="none" stroke="%s" stroke-width="4" stroke-linecap="round"/>' %
         (x + 164, y + 100, x + 198, y + 52, x + 218, y + 52, x + 244, y + 92, EMERALD),
         '<path d="m%s %s 12-2-5 11M%s %s C%s %s %s %s %s %s" fill="none" stroke="%s" stroke-width="3" stroke-linecap="round" stroke-linejoin="round"/>' %
         (x + 238, y + 86, x + 164, y + 142, x + 198, y + 190, x + 218, y + 190, x + 154, y + 150, BLUE),
         clipboard(x + 174, y + 102, 54, MINT),
         '</g>']
    return ''.join(b)


def window_shell(b, x, y, w, h, title="ADB Clipboard Sync"):
    b.append(ra.glass(x, y, w, h, 28, EMERALD))
    b.append('<rect x="%s" y="%s" width="%s" height="58" rx="28" fill="#0B211C" fill-opacity="0.92"/>' % (x, y, w))
    b.append('<rect x="%s" y="%s" width="%s" height="30" fill="#0B211C"/>' % (x, y + 28, w))
    b.append(clipboard(x + 24, y + 10, 38, MINT))
    b.append(ra.text(x + w - 82, y + 36, title, 19, ra.INK, 700, "end", rtl=False))
    for i, col in enumerate((EMERALD, "#F5C76A", "#FF7B72")):
        b.append('<circle cx="%s" cy="%s" r="6" fill="%s"/>' % (x + 28 + i * 22, y + 29, col))


def adb_hero():
    w, h = 1200, 560
    b = [ra.aurora(w, h, ((.82, .14, EMERALD, .40), (.20, .82, BLUE, .25), (.52, .02, VIOLET, .12)))]
    b.append(card_art(40, 104, 540, 400))
    b.append(ra.glass(40, 104, 540, 400, 26, EMERALD, .24, shadow=False))
    b.append(ra.chip_s(1160, 54, "Windows 10/11 · x64", EMERALD, 38, 14, rtl=False))
    b.append(ra.text(1160, 176, "ADB Clipboard Sync", 42, ra.INK, 800, "end", rtl=False))
    b.append(ra.text(1160, 220, "هم‌زمان‌سازی کلیپ‌بورد اندروید و ویندوز", 20, ra.INK2, 500))
    b.append(ra.text_multi(1160, 268, ["Emerald Neon + Liquid Glass", "دوطرفه، فقط کلیپ‌های متن تغییرکرده"], 16, ra.INK2, 500, 30))
    b.append(ra.chip_row(1160, 334, ["Win32", "ADB", "v1.5.0", "Emerald"], EMERALD, 9, 34, 13))
    stats = [("۲", "جهت هم‌گام‌سازی"), ("28px", "ردیف‌های لیست"), ("۱٫۵", "نسخهٔ کاندید")]
    x = 1160
    for i, (value, label) in enumerate(stats):
        bx = x - 178
        b.append(ra.glass(bx, 404, 178, 86, 22, (EMERALD, BLUE, VIOLET)[i], shadow=False))
        b.append(ra.text(x - 22, 448, value, 24, ra.INK, 800, "end", rtl=False))
        b.append(ra.text(x - 22, 472, label, 11.5, ra.INK2, 500))
        x -= 188
    ra.save(os.path.join(ADOCS, "hero.svg"), ra.doc(w, h, ''.join(b)))


def adb_main():
    w, h = 1120, 700
    b = [ra.aurora(w, h, ((.82, .12, EMERALD, .32), (.18, .88, BLUE, .22)))]
    window_shell(b, 70, 54, 980, 592)
    b.append(ra.text(1010, 142, "Connected ADB devices  |  Auto-detect: ON", 14, ra.INK2, 500, "end", rtl=False))
    b.append(ra.glass(100, 166, 650, 174, 18, None, shadow=False))
    devices = [("Pixel 8  ·  0A1B2C3D", "Clipboard updated", EMERALD),
               ("Galaxy S23  ·  4E5F6A7B", "Monitoring", BLUE)]
    for i, (name, status, col) in enumerate(devices):
        yy = 184 + i * 76
        b.append(ra.glass(116, yy, 618, 62, 14, col, shadow=False))
        b.append(ra.icon_badge(694, yy + 31, 18, "devices", col, 18))
        b.append(ra.text(660, yy + 27, name, 14, ra.INK, 700, "end", rtl=False))
        b.append(ra.text(660, yy + 48, status, 11.5, col, 500, "end", rtl=False))
    buttons = [("Start", 100, EMERALD), ("Sync now", 230, BLUE), ("Settings", 360, VIOLET), ("About", 490, EMERALD)]
    for label, xx, col in buttons:
        b.append(ra.glass(xx, 360, 112, 46, 16, col, shadow=False))
        b.append(ra.text(xx + 56, 389, label, 13, ra.INK, 700, "middle", rtl=False))
    b.append(ra.text(100, 446, "Monitoring: ON", 13, EMERALD, 600, "start", rtl=False))
    b.append(ra.text(100, 478, "Activity log", 14, ra.INK2, 700, "start", rtl=False))
    b.append(ra.glass(100, 494, 920, 122, 18, None, shadow=False))
    logs = ["Bundled ADB and clipboard helper files are ready.", "Pixel 8  ·  Clipboard updated", "Galaxy S23  ·  Monitoring"]
    for i, line in enumerate(logs):
        b.append(ra.text(1000, 522 + i * 28, line, 12, ra.INK2 if i != 1 else MINT, 500, "end", rtl=False))
    ra.save(os.path.join(ADOCS, "screen-main.svg"), ra.doc(w, h, ''.join(b)))


def adb_settings():
    w, h = 1120, 700
    b = [ra.aurora(w, h, ((.80, .16, VIOLET, .28), (.22, .84, EMERALD, .25)))]
    window_shell(b, 180, 70, 760, 560, "ADB Clipboard Sync - Settings")
    rows = [("ADB executable (optional):", 150), ("Poll interval (milliseconds):", 270)]
    for label, yy in rows:
        b.append(ra.text(880, yy, label, 14, ra.INK2, 500, "end", rtl=False))
        b.append('<rect x="220" y="%s" width="560" height="42" rx="12" fill="#071411" stroke="%s" stroke-opacity="0.45"/>' % (yy + 16, EMERALD))
    b.append(ra.text(748, 194, "C:\\Android\\platform-tools\\adb.exe", 12, ra.INK, 500, "end", rtl=False))
    b.append(ra.glass(796, 166, 104, 42, 12, BLUE, shadow=False))
    b.append(ra.text(848, 193, "Browse...", 12, ra.INK, 600, "middle", rtl=False))
    b.append(ra.text(748, 314, "1500", 12, ra.INK, 500, "end", rtl=False))
    checks = ["Start automatically with Windows", "Install the Android helper on new devices"]
    for i, label in enumerate(checks):
        yy = 366 + i * 48
        b.append('<rect x="220" y="%s" width="20" height="20" rx="5" fill="%s" fill-opacity="0.22" stroke="%s"/>' % (yy, EMERALD, EMERALD))
        b.append('<path d="m224 %s 6 6 10-13" fill="none" stroke="%s" stroke-width="2.5" stroke-linecap="round"/>' % (yy + 10, MINT))
        b.append(ra.text(880, yy + 16, label, 13, ra.INK2, 500, "end", rtl=False))
    for label, xx, col in (("OK", 660, EMERALD), ("Cancel", 790, VIOLET)):
        b.append(ra.glass(xx, 544, 112, 46, 16, col, shadow=False))
        b.append(ra.text(xx + 56, 573, label, 13, ra.INK, 700, "middle", rtl=False))
    ra.save(os.path.join(ADOCS, "screen-settings.svg"), ra.doc(w, h, ''.join(b)))


def adb_about():
    w, h = 1120, 700
    b = [ra.aurora(w, h, ((.78, .14, EMERALD, .34), (.20, .84, VIOLET, .22)))]
    window_shell(b, 190, 70, 740, 560, "About ADB Clipboard Sync")
    b.append(clipboard(238, 154, 82, MINT))
    b.append(ra.text(880, 184, "ADB Clipboard Sync", 25, ra.INK, 800, "end", rtl=False))
    b.append(ra.text(880, 216, "Version 1.5.0  |  Emerald Neon  |  Liquid Glass", 13, ra.INK2, 500, "end", rtl=False))
    b.append(ra.text(880, 282, "Created by", 13, ra.INK3, 500, "end", rtl=False))
    b.append(ra.text(880, 318, "Ramin sangsefidi", 23, MINT, 800, "end", rtl=False))
    b.append(ra.text(880, 374, "Repository", 13, ra.INK3, 500, "end", rtl=False))
    b.append(ra.glass(238, 400, 642, 58, 16, BLUE, shadow=False))
    b.append(ra.text(856, 436, "https://github.com/raminsangsefidi89-debug/Web.apk", 12, ra.INK, 600, "end", rtl=False))
    b.append(ra.glass(766, 544, 112, 46, 16, EMERALD, shadow=False))
    b.append(ra.text(822, 573, "Close", 13, ra.INK, 700, "middle", rtl=False))
    ra.save(os.path.join(ADOCS, "screen-about.svg"), ra.doc(w, h, ''.join(b)))


def adb_notification():
    w, h = 1120, 400
    b = [ra.aurora(w, h, ((.82, .14, EMERALD, .32), (.20, .86, BLUE, .24)))]
    # Desktop-like backdrop and a single layered notification, not a collage.
    b.append('<rect x="70" y="48" width="980" height="304" rx="30" fill="#07110F" fill-opacity="0.50" stroke="#ffffff" stroke-opacity="0.10"/>')
    b.append(ra.glass(160, 92, 800, 214, 28, EMERALD, clean=True))
    b.append(clipboard(190, 120, 62, MINT))
    b.append(ra.text(930, 136, "ADB Clipboard Sync", 18, ra.INK, 800, "end", rtl=False))
    b.append(ra.text(930, 164, "Clipboard updated  ·  Source: Chrome", 13, MINT, 600, "end", rtl=False))
    b.append('<rect x="200" y="194" width="720" height="70" rx="16" fill="#071411" fill-opacity="0.72" stroke="#ffffff" stroke-opacity="0.10"/>')
    b.append(ra.text(900, 224, "Copied text", 11.5, ra.INK3, 500, "end", rtl=False))
    b.append(ra.text(900, 250, "Hello from Android — synchronized safely", 14, ra.INK, 500, "end", rtl=False))
    b.append('<circle cx="916" cy="282" r="6" fill="%s"/>' % EMERALD)
    b.append(ra.text(898, 287, "Synced", 11.5, EMERALD, 600, "end", rtl=False))
    ra.save(os.path.join(ADOCS, "notification.svg"), ra.doc(w, h, ''.join(b)))


def adb_sync_flow():
    w, h = 1120, 500
    b = [ra.aurora(w, h, ((.80, .12, EMERALD, .30), (.18, .86, BLUE, .26)))]
    b.append(ra.text(1060, 62, "مسیر هم‌گام‌سازی کلیپ‌بورد", 28, ra.INK, 800))
    b.append(ra.text(1060, 94, "فقط متنِ غیرخالی و تغییرکرده؛ جلوگیری از echo loop", 14, ra.INK2, 500))
    b.append(ra.glass(80, 140, 280, 220, 26, EMERALD))
    b.append(phone(174, 166, 92, 142, EMERALD))
    b.append(ra.text(320, 346, "Android devices", 16, ra.INK, 700, "end", rtl=False))
    b.append(ra.glass(760, 140, 280, 220, 26, BLUE))
    b.append(monitor(844, 184, 112, 82, BLUE))
    b.append(ra.text(1040, 346, "Windows clipboard", 16, ra.INK, 700, "end", rtl=False))
    b.append(ra.glass(440, 150, 240, 88, 22, VIOLET, shadow=False))
    b.append(ra.text(660, 184, "ADB + clip.jar", 16, ra.INK, 700, "end", rtl=False))
    b.append(ra.text(660, 210, "read / write", 12, ra.INK2, 500, "end", rtl=False))
    b.append('<path d="M360 184 H430 M680 184 H750" stroke="%s" stroke-width="4" stroke-linecap="round"/>' % EMERALD)
    b.append('<path d="m420 174 14 10-14 10M740 174l-14 10 14 10" fill="none" stroke="%s" stroke-width="3" stroke-linecap="round" stroke-linejoin="round"/>' % MINT)
    b.append('<path d="M750 270 H680 M430 270 H360" stroke="%s" stroke-width="4" stroke-linecap="round"/>' % BLUE)
    b.append('<path d="m370 260-14 10 14 10M720 260l14 10-14 10" fill="none" stroke="%s" stroke-width="3" stroke-linecap="round" stroke-linejoin="round"/>' % BLUE)
    b.append(ra.chip_row(1040, 404, ["غیرخالی", "تغییر جدید", "بدون حلقه"], EMERALD, 9, 32, 12))
    ra.save(os.path.join(ADOCS, "sync-flow.svg"), ra.doc(w, h, ''.join(b)))


def generate():
    os.makedirs(ADOCS, exist_ok=True)
    ra.button(os.path.join(ra.DOCS, "btn-adb-installer.svg"), "دانلود installer",
              "نصب تازه و آپگرید", "Windows x64", EMERALD, "download", "ADB Clipboard Sync · v1.5.0")
    ra.button(os.path.join(ra.DOCS, "btn-adb-portable.svg"), "دانلود نسخهٔ قابل حمل",
              "بدون نصب", "ZIP · Windows x64", BLUE, "download", "ADB-Clipboard-Sync-Windows-x64.zip")
    ra.button(os.path.join(ra.DOCS, "btn-adb-releases.svg"), "همهٔ نسخه‌های ADB",
              "ریلیزها و checksum", "GitHub Releases", VIOLET, "arrow", "releases")
    ra.project_card(os.path.join(ra.DOCS, "card-adb-clip-sync.svg"),
                    "ADB Clipboard Sync",
                    "Windows x64 · Win32 · v1.5.0",
                    ["هم‌گام‌سازی دوطرفهٔ کلیپ‌بورد اندروید و ویندوز",
                     "Emerald Neon با Liquid Glass و آیکون گرد",
                     "installer واحد برای نصب تازه و آپگرید"],
                    ["Windows", "ADB", "Emerald", "v1.5.0"],
                    card_art(68, 60, 400, 260), EMERALD)
    adb_hero()
    adb_main()
    adb_settings()
    adb_about()
    adb_notification()
    adb_sync_flow()


if __name__ == "__main__":
    generate()

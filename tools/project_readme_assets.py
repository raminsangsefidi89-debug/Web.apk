#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""Original SVG showcase artwork for Arena Web and Car Builder.

These are design diagrams/previews derived from the source layouts.  They are
not device screenshots.  The real application resources remain in each
project's app/, game/, godot/ and android/ directories.
"""
import base64
import os
import readme_assets as ra

ROOT = ra.ROOT
ARENADOCS = os.path.join(ROOT, "پروژه", "arena-web", "docs")
CDOCS = os.path.join(ROOT, "پروژه", "car-builder", "docs")
GOLD = "#FFD700"
AMBER = "#F59E0B"
BLUE = "#38BDF8"
GREEN = "#34D399"
VIOLET = "#A78BFA"
DARK = "#100D09"


def b64(path):
    with open(path, "rb") as fh:
        return base64.b64encode(fh.read()).decode("ascii")


ARENA_ICON = b64(os.path.join(
    ROOT, "پروژه", "arena-web", "app", "src", "main", "res", "mipmap-xxxhdpi",
    "ic_launcher.png"))


def arena_art(x, y, w, h):
    """A responsive browser/WebView concept using the real launcher icon."""
    cid = "arena-art-clip"
    icon_size = min(96, h * .24)
    button_h = max(28, min(40, h * .10))
    button_y = y + h - button_h - 18
    b = [
        '<clipPath id="%s"><rect x="%s" y="%s" width="%s" height="%s" rx="24"/></clipPath>' % (cid, x, y, w, h),
        '<g clip-path="url(#%s)">' % cid,
        '<rect x="%s" y="%s" width="%s" height="%s" fill="#090B12"/>' % (x, y, w, h),
        ra.glow(x + w * .78, y + h * .18, w * .48, h * .48, GOLD, .24),
        ra.glow(x + w * .18, y + h * .86, w * .42, h * .38, BLUE, .20),
        '<rect x="%s" y="%s" width="%s" height="%s" rx="20" fill="#111522" stroke="%s" stroke-opacity="0.45"/>' % (x + 28, y + 30, w - 56, h - 60, GOLD),
        '<rect x="%s" y="%s" width="%s" height="42" rx="20" fill="#1B2130"/>' % (x + 28, y + 30, w - 56),
        '<rect x="%s" y="%s" width="%s" height="22" fill="#1B2130"/>' % (x + 28, y + 50, w - 56),
        ra.image(ARENA_ICON, x + w * .5 - icon_size / 2, y + h * .23, icon_size, icon_size, icon_size * .22, mime="image/png"),
        ra.text(x + w * .5, y + h * .56, "arena.ai", 22 if h > 300 else 18, ra.INK, 800, "middle", rtl=False),
        ra.text(x + w * .5, y + h * .66, "WebView · fast · dark", 12 if h > 300 else 10, ra.INK2, 500, "middle", rtl=False),
    ]
    for i, label in enumerate(("Preconnect", "Offline", "Refresh")):
        xx = x + 54 + i * ((w - 108) / 3)
        b.append(ra.glass(xx, button_y, (w - 124) / 3, button_h, 14, (GOLD, BLUE, GREEN)[i], shadow=False))
        b.append(ra.text(xx + (w - 124) / 6, button_y + button_h * .68, label, 10.5 if h > 300 else 9, ra.INK2, 600, "middle", rtl=False))
    b.append('</g>')
    return ''.join(b)


def builder_art(x, y, w, h):
    """Garage/car concept; the actual 3D model is rendered by the app."""
    b = [ra.car_art(x, y, w, h)]
    b.append(ra.glass(x + 28, y + 24, 142, 42, 14, AMBER, shadow=False))
    b.append(ra.text(x + 142, y + 51, "GARAGE", 12, ra.INK, 700, "middle", rtl=False))
    b.append(ra.glass(x + w - 170, y + h - 66, 142, 42, 14, GREEN, shadow=False))
    b.append(ra.text(x + w - 99, y + h - 39, "DRIVE", 12, ra.INK, 700, "middle", rtl=False))
    return ''.join(b)


def feature_grid(path, title, subtitle, items, accent):
    w, h = 1120, 700
    b = [ra.aurora(w, h, ((.82, .12, accent, .28), (.18, .88, BLUE, .20)))]
    b.append(ra.text(w - 60, 62, title, 30, ra.INK, 800))
    b.append(ra.text(w - 60, 94, subtitle, 14, ra.INK2, 500))
    tw, th = 250, 250
    xs = [w - 56 - tw - (tw + 18) * i for i in range(4)]
    ys = [132, 132 + th + 22]
    for i, (ic, name, detail, col) in enumerate(items):
        x = xs[i % 4]
        y = ys[i // 4]
        b.append(ra.glass(x, y, tw, th, 24, col))
        b.append(ra.icon_badge(x + tw - 52, y + 52, 28, ic, col, 28))
        b.append(ra.text(x + tw - 22, y + 122, name, 15, ra.INK, 700))
        b.append(ra.text(x + tw - 22, y + 154, detail, 11, ra.INK2, 500))
        b.append(ra.line(x + 20, y + th - 24, x + tw - 20, y + th - 24, ra.INK3, .14))
    ra.save(path, ra.doc(w, h, ''.join(b)))


def architecture(path, title, subtitle, layers, accent):
    w, h = 1120, 560
    b = [ra.aurora(w, h, ((.5, .05, accent, .28), (.15, .9, BLUE, .20)))]
    b.append(ra.text(w - 60, 62, title, 30, ra.INK, 800))
    b.append(ra.text(w - 60, 94, subtitle, 14, ra.INK2, 500))
    y = 126
    icons = ("globe", "shield", "cube", "router")
    for i, (name, detail, col) in enumerate(layers):
        b.append(ra.glass(80, y, 960, 82, 22, col))
        b.append(ra.icon_badge(986, y + 41, 25, icons[i % len(icons)], col, 24))
        b.append(ra.text(940, y + 36, name, 17, ra.INK, 700))
        has_persian = any('\u0600' <= ch <= '\u06ff' for ch in detail)
        b.append(ra.text(940, y + 62, detail, 11.5, ra.INK2, 500, rtl=has_persian))
        if i < len(layers) - 1:
            b.append(ra.icon(534, y + 86, 24, "arrow", ra.INK2, 1.8))
        y += 100
    ra.save(path, ra.doc(w, h, ''.join(b)))


def preview(path, title, subtitle, sections, accent, art=None):
    """One clearly-labelled design preview, never represented as a screenshot."""
    w, h = 1120, 700
    b = [ra.aurora(w, h, ((.82, .12, accent, .25), (.18, .88, BLUE, .20)))]
    b.append(ra.text(w - 60, 58, title, 28, ra.INK, 800))
    b.append(ra.text(w - 60, 88, subtitle, 13, ra.INK2, 500))
    if art:
        b.append(art(54, 126, 400, 480))
    else:
        b.append(ra.glass(54, 126, 400, 480, 26, accent))
        b.append(ra.icon_badge(254, 260, 58, "globe", accent, 56))
        b.append(ra.text(254, 356, "DESIGN PREVIEW", 15, ra.INK, 700, "middle", rtl=False))
        b.append(ra.text(254, 386, "not a device screenshot", 11, ra.INK2, 500, "middle", rtl=False))
    for i, (head, body, col) in enumerate(sections):
        yy = 126 + i * 154
        b.append(ra.glass(500, yy, 566, 132, 22, col))
        b.append(ra.text(1038, yy + 38, head, 17, ra.INK, 700))
        b.append(ra.text(1038, yy + 72, body, 12, ra.INK2, 500))
        b.append(ra.chip_s(1038, yy + 88, "SOURCE-BASED", col, 26, 10, rtl=False))
    ra.save(path, ra.doc(w, h, ''.join(b)))


def arena_hero():
    w, h = 1200, 560
    b = [ra.aurora(w, h, ((.82, .14, GOLD, .30), (.20, .84, BLUE, .24)))]
    b.append(arena_art(40, 104, 540, 400))
    b.append(ra.chip_s(1160, 54, "Android · WebView", GOLD, 38, 14, rtl=False))
    b.append(ra.text(1160, 176, "Arena Web", 44, ra.INK, 800, "end", rtl=False))
    b.append(ra.text(1160, 220, "اپلیکیشن سبک برای وب‌سایت", 21, ra.INK2, 500))
    b.append(ra.text(1160, 270, "Kotlin + WebView", 16, ra.INK2, 500, rtl=False))
    b.append(ra.text(1160, 300, "انیمیشن طلایی، پیش‌اتصال و لینک بیرونی", 16, ra.INK2, 500))
    b.append(ra.chip_row(1160, 334, ["Kotlin", "Android 8+", "۵ APK", "Ramin"], GOLD, 9, 34, 13))
    for i, (value, label) in enumerate((("۵", "خروجی APK"), ("۱٫۴", "انیمیشن راه‌اندازی"), ("dark", "تم برنامه"))):
        x = 1160 - i * 188
        b.append(ra.glass(x - 178, 404, 178, 86, 22, (GOLD, BLUE, GREEN)[i], shadow=False))
        b.append(ra.text(x - 22, 448, value, 23, ra.INK, 800, "end", rtl=False))
        b.append(ra.text(x - 22, 472, label, 11.5, ra.INK2, 500))
    ra.save(os.path.join(ARENADOCS, "hero.svg"), ra.doc(w, h, ''.join(b)))


def builder_hero():
    w, h = 1200, 560
    b = [ra.aurora(w, h, ((.82, .14, AMBER, .32), (.20, .84, GREEN, .24)))]
    b.append(builder_art(40, 104, 540, 400))
    b.append(ra.chip_s(1160, 54, "Godot 4.3 · Web · Android", AMBER, 38, 13, rtl=False))
    b.append(ra.text(1160, 176, "ماشین‌ساز سه‌بعدی", 46, ra.INK, 800))
    b.append(ra.text(1160, 220, "ساختهٔ رامین", 21, ra.INK2, 500))
    b.append(ra.text(1160, 248, "Car Builder", 16, ra.INK3, 500, rtl=False))
    b.append(ra.text_multi(1160, 270, ["مونتاژ و شخصی‌سازی خودرو", "رانندگی در اتاق اسباب‌بازی"], 16, ra.INK2, 500, 30))
    b.append(ra.chip_row(1160, 334, ["Godot 4", "Three.js", "فارسی", "لمسی"], AMBER, 9, 34, 13))
    for i, (value, label) in enumerate((("۲", "نسخهٔ بازی"), ("۱۰", "رنگ بدنه"), ("۹۰", "ثانیهٔ بازی"))):
        x = 1160 - i * 188
        b.append(ra.glass(x - 178, 404, 178, 86, 22, (AMBER, GREEN, BLUE)[i], shadow=False))
        b.append(ra.text(x - 22, 448, value, 23, ra.INK, 800, "end", rtl=False))
        b.append(ra.text(x - 22, 472, label, 11.5, ra.INK2, 500))
    ra.save(os.path.join(CDOCS, "hero.svg"), ra.doc(w, h, ''.join(b)))


def generate():
    os.makedirs(ARENADOCS, exist_ok=True)
    os.makedirs(CDOCS, exist_ok=True)

    ra.button(os.path.join(ra.DOCS, "btn-arena-web.svg"), "راهنمای پروژه",
              "بیلد خودکار با GitHub Actions", "در انتظار انتشار", GOLD, "arrow", "Arena Web · arena-web-v*")
    ra.button(os.path.join(ra.DOCS, "btn-car-builder.svg"), "دانلود ماشین‌ساز",
              "نسخهٔ وب برای اندروید", "CarBuilder3D", AMBER, "download", "game-*")
    ra.button(os.path.join(ra.DOCS, "btn-godot.svg"), "نسخهٔ بومی",
              "برای اندروید", "Godot 4.3 · Android", GREEN, "download", "godot-*")

    ra.project_card(os.path.join(ra.DOCS, "card-arena-web.svg"),
                    "Arena Web",
                    "Android · Kotlin · WebView · v1.0.0",
                    ["اپلیکیشن سبک برای وب‌سایت",
                     "انیمیشن طلایی، پیش‌اتصال و صفحهٔ آفلاین",
                     "بازخوانی، فایل/دوربین و لینک بیرونی"],
                    ["Kotlin", "WebView", "۵ APK", "Android 8+"],
                    arena_art(68, 60, 400, 260), GOLD, action="راهنمای پروژه")
    ra.project_card(os.path.join(ra.DOCS, "card-car-builder.svg"),
                    "ماشین‌ساز سه‌بعدی",
                    "Godot 4 · Three.js · Android · v2.0.1",
                    ["مونتاژ و شخصی‌سازی خودرو در محیط سه‌بعدی",
                     "دو نسخهٔ وب و بومی",
                     "رابط فارسی، کنترل لمسی و کیبورد"],
                    ["Godot 4", "سه‌بعدی", "فارسی", "Android"],
                    builder_art(68, 60, 400, 260), AMBER)

    arena_hero()
    feature_grid(os.path.join(ARENADOCS, "features.svg"), "قابلیت‌های وب",
                 "هشت بخش اصلی از کد و راهنمای پروژه", [
                     ("globe", "مرورگر سریع", "وب‌سایت داخل برنامه", GOLD),
                     ("refresh", "بازخوانی", "بازخوانی صفحه", BLUE),
                     ("cube", "انیمیشن طلایی", "انیمیشن نام سازنده", GOLD),
                     ("shield", "ورود گوگل", "دو راه جایگزین", GREEN),
                     ("devices", "فایل و دوربین", "آپلود داخل برنامه", VIOLET),
                     ("arrow", "لینک بیرونی", "لینک‌های بیرونی", BLUE),
                     ("terminal", "صفحهٔ آفلاین", "دکمهٔ تلاش مجدد", GREEN),
                     ("lock", "حریم خصوصی", "بدون سرور واسط", GOLD),
                 ], GOLD)
    architecture(os.path.join(ARENADOCS, "architecture.svg"), "معماری وب",
                 "مسیر اجرا از برنامه تا وب‌سایت", [
                     ("رابط و فعالیت", "MainActivity.kt · RaminSplashView.kt", GOLD),
                     ("مرورگر و پیش‌اتصال", "ArenaWebApp.kt · PreconnectHelper.kt", BLUE),
                     ("منابع و آیکون", "app/src/main/res · Adaptive Icon", GREEN),
                     ("وب‌سایت", "وب‌سایت و لینک بیرونی", VIOLET),
                 ], GOLD)
    preview(os.path.join(ARENADOCS, "screen-webview.svg"), "پیش‌نمای مرورگر",
            "پیش‌نمای طراحی بر اساس کد — نه اسکرین‌شات دستگاه واقعی", [
                ("صفحهٔ وب", "وب‌سایت داخل برنامه با تم تیره", GOLD),
                ("بارگذاری", "پیش‌اتصال و کش صفحه", BLUE),
                ("کنترل‌ها", "بازخوانی، بازگشت و لینک خارجی", GREEN),
            ], GOLD)
    preview(os.path.join(ARENADOCS, "screen-offline.svg"), "پیش‌نمای صفحهٔ آفلاین",
            "پیش‌نمای طراحی بر اساس کد — نه اسکرین‌شات دستگاه واقعی", [
                ("وضعیت آفلاین", "پیام روشن و واضح به کاربر", BLUE),
                ("اقدام", "دکمهٔ تلاش مجدد", GREEN),
                ("تجربه", "حفظ صفحهٔ آخر و بازخوانی", GOLD),
            ], BLUE)
    preview(os.path.join(ARENADOCS, "screen-login.svg"), "پیش‌نمای مسیر ورود",
            "پیش‌نمای طراحی بر اساس کد — نه اسکرین‌شات دستگاه واقعی", [
                ("راه اصلی", "تغییر User-Agent و پاپ‌آپ دوم", GOLD),
                ("راه پشتیبان", "مرورگر کروم برای ورود گوگل", BLUE),
                ("آزمون لازم", "ورود روی دستگاه واقعی تأیید شود", GREEN),
            ], GREEN)

    builder_hero()
    feature_grid(os.path.join(CDOCS, "features.svg"), "قابلیت‌های ماشین‌ساز",
                 "قابلیت‌های گاراژ و رانندگی در سورس بازی", [
                     ("cube", "گاراژ سه‌بعدی", "انتخاب و دید خودرو", AMBER),
                     ("refresh", "۱۰ رنگ بدنه", "تغییر زنده متریال", GREEN),
                     ("gauge", "حالت بدنه", "معمولی، اسپرت، آفرود", BLUE),
                     ("router", "چرخ و بال", "سایز و بال عقب", VIOLET),
                     ("car", "رانندگی", "فیزیک و دوربین", AMBER),
                     ("globe", "پیست و دروازه", "امتیاز و رکورد", GREEN),
                     ("devices", "کنترل لمسی", "کیبورد و دکمه‌ها", BLUE),
                     ("shield", "ذخیرهٔ محلی", "رکورد بدون سرور", VIOLET),
                 ], AMBER)
    architecture(os.path.join(CDOCS, "architecture.svg"), "معماری Car Builder",
                 "دو خروجی از سورس‌های بازی و مدل مشترک", [
                     ("بازی وب", "game/index.html · game/main.js · Three.js", AMBER),
                     ("پوستهٔ Android", "android/ · WebViewAssetLoader", BLUE),
                     ("نسخهٔ بومی", "godot/ · GDScript · Godot 4.3", GREEN),
                     ("دارایی‌ها", "ToyCar.glb · Vazirmatn · livery textures", VIOLET),
                 ], AMBER)
    preview(os.path.join(CDOCS, "screen-garage.svg"), "پیش‌نمای گاراژ",
            "پیش‌نمای طراحی بر اساس سورس — نه اسکرین‌شات دستگاه واقعی", [
                ("شخصی‌سازی", "رنگ، حالت بدنه، چرخ و بال عقب", AMBER),
                ("آماده‌سازی", "دکمهٔ شروع رانندگی", GREEN),
                ("هویت پروژه", "اسکرین رامین و نام سازنده", BLUE),
            ], AMBER, builder_art)
    preview(os.path.join(CDOCS, "screen-drive.svg"), "پیش‌نمای رانندگی",
            "پیش‌نمای طراحی بر اساس کد — نه اسکرین‌شات دستگاه واقعی", [
                ("HUD", "زمان، امتیاز و وضعیت بازی", AMBER),
                ("کنترل", "گاز، ترمز و فرمان لمسی/کیبورد", GREEN),
                ("امتیاز", "دروازه، دور کامل و مخروط", BLUE),
            ], GREEN, builder_art)
    preview(os.path.join(CDOCS, "screen-splash.svg"), "پیش‌نمای آغاز",
            "پیش‌نمای طراحی بر اساس کد — نه اسکرین‌شات دستگاه واقعی", [
                ("نام", "رامین", AMBER),
                ("نشان", "ساختهٔ رامین", GOLD),
                ("انتقال", "منو و گاراژ پس از انیمیشن", GREEN),
            ], GOLD, builder_art)


if __name__ == "__main__":
    generate()

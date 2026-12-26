<div dir="rtl">

<img src="docs/hero.svg" alt="ADB Clipboard Sync — Emerald Neon" width="100%">

<p align="center">
  <img src="https://img.shields.io/badge/Windows-10%2F11%20x64-34D399?style=flat-square" alt="Windows x64">
  <img src="https://img.shields.io/badge/Version-1.4.0-37B6FF?style=flat-square" alt="Version 1.4.0">
  <img src="https://img.shields.io/badge/Emerald%20Neon-Liquid%20Glass-7C6BFF?style=flat-square" alt="Emerald Neon">
  <img src="https://img.shields.io/badge/license-CC%20BY--ND%204.0-FFB347?style=flat-square" alt="CC BY-ND 4.0">
</p>

<p align="center">
  برنامهٔ بومی Win32 برای هم‌گام‌سازی دوطرفهٔ کلیپ‌بورد متن بین دستگاه‌های Android متصل با ADB و Windows.<br>
  طراحی <b>Emerald Neon</b> در پنجرهٔ اصلی، لیست‌ها، دکمه‌ها، تنظیمات، About و نوتیف اعمال شده است.
</p>

<p align="center">
  <a href="https://github.com/raminsangsefidi89-debug/Web.apk/releases/download/adb-clip-sync-v1.4.0/ADB%20Clipboard%20Sync%20Installer.exe"><img src="../../docs/btn-adb-installer.svg" width="300" alt="دانلود installer"></a>
  <a href="https://github.com/raminsangsefidi89-debug/Web.apk/releases/download/adb-clip-sync-v1.4.0/ADB-Clipboard-Sync-Windows-x64.zip"><img src="../../docs/btn-adb-portable.svg" width="300" alt="دانلود ZIP قابل حمل"></a>
</p>

<p align="center">
  <a href="https://github.com/raminsangsefidi89-debug/Web.apk/releases/tag/adb-clip-sync-v1.4.0"><img src="../../docs/btn-adb-releases.svg" width="300" alt="ریلیز ADB"></a>
  <a href="../../README.md"><b>🏠 ویترین پروژه‌ها ←</b></a>
</p>

<img src="../../docs/divider.svg" alt="" width="100%">

## دانلود و نصب

**Installer واحد:** `ADB Clipboard Sync Installer.exe` هم برای نصب تازه و هم برای آپگرید یک نصب per-user استفاده می‌شود. نیازی به Administrator نیست؛ میان‌بر Start Menu/Desktop و entry مربوط به Uninstall ساخته می‌شود. installer نمونهٔ در حال اجرا را می‌بندد و `settings.ini` را در آپگرید حفظ می‌کند.

**نسخهٔ قابل حمل:** `ADB-Clipboard-Sync-Windows-x64.zip` را استخراج و `ADB-Clipboard-Sync.exe` را اجرا کنید. فایل‌های ADB همراه برنامه به `%LOCALAPPDATA%\ADBClipSync\tools` استخراج می‌شوند و نصب جداگانهٔ Android SDK لازم نیست.

برای استفاده:

1. روی هر گوشی **USB debugging** را فعال و کامپیوتر را authorize کنید.
2. برنامه را روی Windows 10/11 x64 اجرا کنید و دستگاه‌های online را در لیست ببینید.
3. برای helper روی Androidهای جدید، صفحهٔ گوشی را روشن و قفل را باز نگه دارید.
4. **Settings** مسیر `adb.exe`، فاصلهٔ polling، startup با Windows و نصب helper را تنظیم می‌کند.

<img src="../../docs/divider.svg" alt="" width="100%">

## تصاویر و اجزای برنامه

> این تصاویر **پیش‌نمای طراحی** هستند و از چیدمان واقعی کد Win32 رسم شده‌اند؛ اسکرین‌شات دستگاه واقعی نیستند. افکت Liquid Glass برای ویترین است، ولی چیدمان و اجزای رابط برنامه حفظ شده‌اند.

### پنجرهٔ اصلی

<img src="docs/screen-main.svg" alt="پیش‌نمای پنجرهٔ اصلی ADB Clipboard Sync" width="100%">

اجزا: آیکون و عنوان، `Connected ADB devices`، لیست owner-drawn دستگاه‌ها با ارتفاع 28px، وضعیت Auto-detect، دکمه‌های `Start`، `Sync now`، `Settings` و `About`، وضعیت Monitoring و Activity log.

### تنظیمات

<img src="docs/screen-settings.svg" alt="پیش‌نمای دیالوگ Settings" width="100%">

فیلد مسیر ADB، Browse، فاصلهٔ polling بر حسب میلی‌ثانیه، شروع خودکار با Windows و نصب helper روی دستگاه‌های جدید؛ دکمه‌های OK و Cancel.

### About سازنده

<img src="docs/screen-about.svg" alt="پیش‌نمای دیالوگ About" width="100%">

دیالوگ گرافیکی About دقیقاً نام **`Ramin sangsefidi`** و لینک قابل کلیک
<https://github.com/raminsangsefidi89-debug/Web.apk> را نشان می‌دهد.

### نوتیف Liquid Glass

<img src="docs/notification.svg" alt="پیش‌نمای نوتیف Emerald Liquid Glass" width="100%">

نوتیف گرافیکی نام برنامه، منبع کلیپ، متن کپی‌شده و وضعیت sync را نشان می‌دهد. در صورت نبود capture/GDI+/layered rendering، fallback گرد تیره استفاده می‌شود.

### مسیر sync و حفاظت از کلیپ‌بورد

<img src="docs/sync-flow.svg" alt="نمودار هم‌گام‌سازی دوطرفه" width="100%">

Android → Windows و Windows → Android؛ فقط متن‌های غیرخالی و تغییرکرده. کلیپ خالی، خطای خواندن، رد مجوز و پاسخ ناقص یا malformed باعث پاک‌کردن/بازنویسی کلیپ‌بورد Windows نمی‌شود. مکانیزم echo-loop prevention مانع بازگرداندن همان تغییر می‌شود.

<img src="../../docs/divider.svg" alt="" width="100%">

## قابلیت‌ها

| بخش | توضیح |
|---|---|
| تشخیص دستگاه | همهٔ دستگاه‌های online از `adb devices`؛ arrival/removal USB باعث scan فوری می‌شود |
| هم‌گام‌سازی دوطرفه | تغییر متن Android به Windows و برعکس؛ اولویت با تغییر جدید Windows در هر pass |
| امنیت کلیپ‌بورد | فقط غیرخالی/تغییرکرده؛ خطاها کلیپ‌بورد را پاک نمی‌کنند |
| منبع برنامه | foreground package از `dumpsys` به‌صورت best effort؛ در صورت عدم دسترسی `Unknown app` |
| Sync now | ارسال کلیپ فعلی Windows به گوشی‌های متصل و retry خطا |
| Emerald Neon | پالت سبز-نئون، mint text، border و gradient روی تمام کنترل‌ها |
| Liquid Glass | DWM rounded corners/Acrylic برای پنجره‌ها و layered bitmap برای نوتیف |
| About | نام سازنده، نسخه و لینک ریپو به‌صورت گرافیکی |
| آیکون | آیکون گرد Emerald برای taskbar/tray و فایل ICO چند اندازه |
| helper اندروید | `clip.jar` و launcher روی `/data/local/tmp` در دستگاه جدید |

<img src="../../docs/divider.svg" alt="" width="100%">

## helper اندروید و fallback

برنامه helper همراه را به `/data/local/tmp/clip.jar` و launcher را به `/data/local/tmp/adb_clip_sync` روی هر دستگاه جدید می‌فرستد و خواندن ناموفق را retry می‌کند. helper از [polygraphene/adb-clip v0.0.3](https://github.com/polygraphene/adb-clip/releases/tag/v0.0.3) است؛ مجوز MIT و SHA-256 آن `59cb16fabeddcb7a0b5835ce4b8223d4520057334acd2e19b06994342db65fd1` است.

برای Windows → Android از `ClipboardManager.setPrimaryClip` با quoting ایمن برای space، quote و متن چندخطی استفاده می‌شود. فایل `clip.jar` verified بازسازی یا دانلود نمی‌شود. fallback مستقیم ADB service فقط read-only است و برای نوشتن استفاده نمی‌شود.

Android ممکن است دسترسی ADB shell به کلیپ‌بورد را محدود کند، به‌خصوص Android 10+ یا وقتی صفحه قفل است. fallback `service call` signatures مخصوص SDK را read-only استفاده می‌کند و bypass مجوز نیست. اگر هر دو روش fail شوند، خطا گزارش و کلیپ‌بورد Windows تغییر نمی‌کند.

<img src="../../docs/divider.svg" alt="" width="100%">

## ساخت و آزمون

پیش‌نیاز: Zig 0.17.x و host C++17 compiler. از ریشهٔ مخزن:

```sh
cd پروژه/adb-clip-sync
ZIG=/path/to/zig ./build-windows.sh
```

اسکریپت آزمون‌های host parser و SDK signature را اجرا و `dist/ADB-Clipboard-Sync.exe` می‌سازد. برای ساخت installer واحد بعد از build:

```sh
MAKENSIS=/path/to/makensis NSISDIR=/path/to/nsis ./build-installer.sh
```

`APP_VERSION` پیش‌فرض `1.4.0` است و می‌توان آن را صریح override کرد. فقط آزمون host:

```sh
g++ -std=c++17 -Wall -Wextra -pedantic tests/parcel_reader_test.cpp -o /tmp/parcel_reader_test
/tmp/parcel_reader_test
```

آزمون‌ها plain/modified UTF-8، metadata، کلیپ خالی، Binder error، truncated input، non-text clip، malformed dumps، SDK signatures، foreground package و shell-safe multiline text را پوشش می‌دهند. برای اعتبارسنجی end-to-end همچنان Windows desktop و دستگاه Android واقعی/emu لازم است؛ rendering، USB و bidirectional write روی دستگاه واقعی هنوز تست نشده‌اند.

<img src="../../docs/divider.svg" alt="" width="100%">

## ریلیزها

| نسخه | installer | ZIP قابل حمل | EXE مستقل | checksum |
|---|---|---|---|---|
| `adb-clip-sync-v1.4.0` | [دانلود](https://github.com/raminsangsefidi89-debug/Web.apk/releases/download/adb-clip-sync-v1.4.0/ADB%20Clipboard%20Sync%20Installer.exe) | [دانلود](https://github.com/raminsangsefidi89-debug/Web.apk/releases/download/adb-clip-sync-v1.4.0/ADB-Clipboard-Sync-Windows-x64.zip) | [دانلود](https://github.com/raminsangsefidi89-debug/Web.apk/releases/download/adb-clip-sync-v1.4.0/ADB-Clipboard-Sync.exe) | [SHA256SUMS.txt](https://github.com/raminsangsefidi89-debug/Web.apk/releases/download/adb-clip-sync-v1.4.0/SHA256SUMS.txt) · [یادداشت نسخه](https://github.com/raminsangsefidi89-debug/Web.apk/releases/download/adb-clip-sync-v1.4.0/RELEASE-NOTES.md) |

فایل‌های نصبی نهایی در GitHub Releases منتشر می‌شوند؛ نسخهٔ محلی `releases/` شامل راهنما و checksum است. نسخه‌های قدیمی Setup/Upgrade جداگانه نیستند؛ همان installer واحد هر دو را پوشش می‌دهد.

<img src="../../docs/divider.svg" alt="" width="100%">

## سازنده و مجوز

**Ramin sangsefidi**

Repository: <https://github.com/raminsangsefidi89-debug/Web.apk>

محتوای اصلی این پروژه تحت **CC BY-ND 4.0** است: استفاده و اشتراک بدون تغییر با ذکر منبع مجاز است؛ انتشار نسخهٔ تغییر یافته یا اثر مشتق ممنوع است. متن کامل: [LICENSE](../../LICENSE) — قوانین مخزن: [AGENTS.md](../../AGENTS.md).

## Notices

- `tools/windows-x64/NOTICE.txt` شامل notices و متن Apache License 2.0 برای Android platform-tools/ADB است.
- `tools/windows-x64/CLIP-LICENSE.txt` و `helper/LICENSE.txt` شامل مجوز MIT helper هستند.
- `tools/windows-x64/NSIS-LICENSE.txt` شامل notices مربوط به installer stub است.
- `helper/Clip.java` و `helper/clip` منبع و launcher helper برای reference/rebuild هستند.

</div>

<div dir="rtl">

> **وضعیت کاری فعلی:** این شاخه شامل کاندید **نسخهٔ 1.6.0 / Clay Mint / پروتکل ADB_CLIP_V2** با انتقال متن و تصویر است. فایل‌های `dist/` و `releases/` مربوط به build قبلی `v1.5.0` دست‌نخورده باقی مانده‌اند؛ کاندید `1.6.0` هنوز برای انتشار تأیید نشده است.

<img src="docs/hero.svg" alt="ADB Clipboard Sync — Clay Mint (پیش‌نمای قدیمی طراحی)" width="100%">

<p align="center">
  <img src="https://img.shields.io/badge/Windows-10%2F11%20x64-34D399?style=flat-square" alt="Windows x64">
  <img src="https://img.shields.io/badge/Version-1.6.0-37B6FF?style=flat-square" alt="Version 1.6.0">
  <img src="https://img.shields.io/badge/Clay%20Mint-Liquid%20Glass-7C6BFF?style=flat-square" alt="Clay Mint">
  <img src="https://img.shields.io/badge/license-CC%20BY--ND%204.0-FFB347?style=flat-square" alt="CC BY-ND 4.0">
</p>

<p align="center">
  برنامهٔ بومی Win32 برای هم‌گام‌سازی دوطرفهٔ کلیپ‌بورد **متن و تصویر** بین دستگاه‌های Android متصل با ADB و Windows.<br>
  طراحی کاری **Clay Mint** در تب‌های Clipboard، Devices و Settings و نوتیف‌ها اعمال شده است.
</p>

<p align="center">
  <b>Windows x64:</b> installer، ZIP و EXE به‌صورت محلی ساخته می‌شوند؛ انتشار GitHub بعد از آزمون واقعی Windows انجام می‌شود.<br>
  بستن پنجره به tray minimize می‌شود و دستگاه‌یابی و هم‌گام‌سازی در پس‌زمینه ادامه دارد. برای خروج، راست‌کلیک روی آیکون tray و <b>Exit</b> را انتخاب کنید.
</p>

<p align="center">
  <a href="releases/README.md"><b>📦 وضعیت artifactها و checksum ←</b></a>
  <a href="../../README.md"><b>🏠 ویترین پروژه‌ها ←</b></a>
</p>

<img src="../../docs/divider.svg" alt="" width="100%">

## نصب و استفاده از build محلی

artifactهای قبلی در پوشهٔ `releases/` و پس از اجرای اسکریپت‌های build ساخته می‌شوند. این فایل‌های نصبی در Git commit نمی‌شوند و تگ `adb-clip-sync-v1.5.0` هنوز در GitHub Releases منتشر نشده است؛ وضعیت و checksumهای همان build در [releases/README.md](releases/README.md) ثبت می‌شود. کاندید `1.6.0` در `build/candidate-1.6.0/` ساخته می‌شود و هنوز در `releases/` منتشر نشده است.

**Installer واحد:** `ADB Clipboard Sync Installer.exe` هم برای نصب تازه و هم برای آپگرید یک نصب per-user استفاده می‌شود. نیازی به Administrator نیست؛ میان‌بر Start Menu/Desktop و entry مربوط به Uninstall ساخته می‌شود. installer برای توقف deliberate instance در حال اجرا از پیام خروج اختصاصی استفاده می‌کند و `settings.ini` را در آپگرید حفظ می‌کند.

**نسخهٔ قابل حمل:** `ADB-Clipboard-Sync-Windows-x64.zip` را استخراج و `ADB-Clipboard-Sync.exe` را اجرا کنید. فایل‌های ADB همراه برنامه به `%LOCALAPPDATA%\ADBClipSync\tools` استخراج می‌شوند و نصب جداگانهٔ Android SDK لازم نیست.

برای استفاده:

1. روی هر گوشی **USB debugging** را فعال و کامپیوتر را authorize کنید.
2. برنامه را روی Windows 10/11 x64 اجرا کنید و دستگاه‌های online را در لیست ببینید.
3. برای helper روی Androidهای جدید، صفحهٔ گوشی را روشن و قفل را باز نگه دارید.
4. **Settings** مسیر `adb.exe`، فاصلهٔ polling، startup با Windows و نصب helper را تنظیم می‌کند.

<img src="../../docs/divider.svg" alt="" width="100%">

## تصاویر و اجزای برنامه

> این SVGها **پیش‌نمای تاریخی Emerald** هستند و اسکرین‌شات دستگاه واقعی نیستند. رابط فعلی کد Win32 از پالت Clay Mint و تب‌های Clipboard/Devices/Settings استفاده می‌کند؛ تصاویر تاریخی برای حفظ مستندات قبلی نگه داشته شده‌اند.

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

نوتیف گرافیکی نام برنامه، منبع کلیپ، متن کپی‌شده و وضعیت sync را نشان می‌دهد. اندازهٔ پنجره بر اساس عرض و ارتفاع واقعی متن و فونت محاسبه می‌شود؛ متن بسیار طولانی با ellipsis داخل محدودهٔ مجاز قرار می‌گیرد. ظهور و ناپدیدشدن با fade نرم ۱۸۰ میلی‌ثانیه‌ای انجام می‌شود و پس از نمایش، شش ثانیه ثابت می‌ماند. فونت Segoe UI Variable (با fallback به Segoe UI/Tahoma) و پنل روشن Clay Mint استفاده می‌شود؛ حاشیهٔ داخلی اضافه که ممکن بود مانند line میانی به نظر برسد حذف شده است. فقط پس‌زمینهٔ روشن capture برای شیشهٔ نوتیف استفاده می‌شود و در صورت نبود capture/GDI+/layered rendering، fallback گرد روشن با همان انیمیشن opacity به کار می‌رود.

### مسیر sync و حفاظت از کلیپ‌بورد

<img src="docs/sync-flow.svg" alt="نمودار هم‌گام‌سازی دوطرفه" width="100%">

Android → Windows و Windows → Android برای متن و تصویر. baseline جداگانه برای هر دستگاه حتی هنگام disconnect نگهداری می‌شود؛ تغییر فقط یک سمت جهت sync را مشخص می‌کند و در تغییر هم‌زمان دو سمت، Windows اولویت دارد. کلیپ‌های خالی به‌صورت خودکار clear نمی‌شوند. خطای خواندن، رد مجوز و پاسخ malformed باعث بازنویسی کلیپ‌بورد نمی‌شود. read-back بعد از نوشتن image از echo-loop جلوگیری می‌کند و conflict چند گوشی با انتخاب دستی حل می‌شود. در درخواست دستی **Copy to Windows**، baselineهای سایر دستگاه‌ها دست‌نخورده می‌ماند؛ اگر دستگاه مقصد در دسترس نباشد، تغییرهای در انتظار آن‌ها نیز از بین نمی‌رود.

<img src="../../docs/divider.svg" alt="" width="100%">

## قابلیت‌ها

| بخش | توضیح |
|---|---|
| تشخیص دستگاه | همهٔ دستگاه‌های online از `adb devices`؛ arrival/removal USB باعث scan فوری می‌شود |
| هم‌گام‌سازی دوطرفه | متن و تصویر؛ baseline persistent هنگام disconnect/reconnect و اولویت Windows در conflict |
| امنیت کلیپ‌بورد | فقط غیرخالی/تغییرکرده؛ خطاها کلیپ‌بورد را پاک نمی‌کنند و clear خودکار انجام نمی‌شود |
| منبع برنامه | foreground package از `dumpsys` به‌صورت best effort؛ در صورت عدم دسترسی `Unknown app` |
| Sync now | ارسال کلیپ فعلی Windows به گوشی‌های متصل و retry خطا |
| Clay Mint | پالت روشن mint، کارت‌های گرد و gradient روی تب‌ها و کنترل‌ها |
| Liquid Glass | DWM rounded corners/Acrylic برای پنجره‌ها و layered bitmap clay-like برای نوتیف |
| About | نام سازنده، نسخه و لینک ریپو به‌صورت گرافیکی |
| آیکون | آیکون گرد Emerald برای taskbar/tray و فایل ICO چند اندازه با پس‌زمینهٔ شفاف |
| tray و پس‌زمینه | بستن پنجره آن را مخفی می‌کند؛ دستگاه‌یابی خودکار و sync دوطرفه ادامه دارد. راست‌کلیک tray → Exit خروج deliberate است |
| helper اندروید | `clip.jar` و launcher روی `/data/local/tmp` در دستگاه جدید |

<img src="../../docs/divider.svg" alt="" width="100%">

## helper اندروید و fallback

برنامه helper همراه را به `/data/local/tmp/clip.jar` و launcher را به `/data/local/tmp/adb_clip_sync` روی دستگاه‌های جدید می‌فرستد. `helper/Clip.java` منبع فعلی پروتکل **ADB_CLIP_V2** است و JAR همراه از همین منبع rebuilt شده است؛ انتقال text و image با فایل‌های bounded انجام می‌شود و پاسخ‌های `OK TEXT`، `OK IMAGE` و `OK BOTH` Strict validation دارند. مجوز MIT helper حفظ شده است.

برای Windows → Android از `ClipboardManager.setPrimaryClip` استفاده می‌شود؛ متن چندخطی و تصویر با هم در `write-both` نوشته می‌شوند. fallback مستقیم ADB service فقط read-only است و برای نوشتن استفاده نمی‌شود. ساخت JAR نیازمند JDK و Android framework jar با hidden APIs است.

Android ممکن است دسترسی ADB shell به کلیپ‌بورد را محدود کند، به‌خصوص Android 10+ یا وقتی صفحه قفل است. fallback `service call` signatures مخصوص SDK را read-only استفاده می‌کند و bypass مجوز نیست. اگر هر دو روش fail شوند، خطا گزارش و کلیپ‌بورد Windows تغییر نمی‌کند.

<img src="../../docs/divider.svg" alt="" width="100%">

## ساخت و آزمون

پیش‌نیاز: Zig 0.17.x و host C++17 compiler. از ریشهٔ مخزن:

```sh
cd پروژه/adb-clip-sync
ZIG=/path/to/zig ./build-windows.sh
```

اسکریپت آزمون‌های host parser، protocol v2 و sync planner را اجرا و `dist/ADB-Clipboard-Sync.exe` می‌سازد. برای ساخت installer واحد بعد از build:

```sh
MAKENSIS=/path/to/makensis NSISDIR=/path/to/nsis ./build-installer.sh
```

`APP_VERSION` پیش‌فرض `1.6.0` است و می‌توان آن را صریح override کرد. فقط آزمون host:

```sh
g++ -std=c++17 -Wall -Wextra -pedantic tests/parcel_reader_test.cpp -o /tmp/parcel_reader_test
/tmp/parcel_reader_test
g++ -std=c++17 -Wall -Wextra -pedantic tests/clipboard_models_test.cpp -o /tmp/clipboard_models_test
/tmp/clipboard_models_test
```

آزمون‌ها plain/modified UTF-8، metadata، کلیپ خالی، Binder error، truncated input، non-text clip، malformed dumps، SDK signatures، foreground package، shell-safe multiline text، protocol v2 و جهت‌های sync/reconnect را پوشش می‌دهند. برای اعتبارسنجی end-to-end همچنان Windows desktop و دستگاه Android واقعی/emu لازم است؛ rendering، USB و bidirectional text/image write روی دستگاه واقعی هنوز تست نشده‌اند.

<img src="../../docs/divider.svg" alt="" width="100%">

## وضعیت build و ریلیز

| نسخه | installer | ZIP قابل حمل | EXE مستقل | checksum |
|---|---|---|---|---|
| `adb-clip-sync-v1.5.0` (محلی) | `ADB Clipboard Sync Installer.exe` | `ADB-Clipboard-Sync-Windows-x64.zip` | `ADB-Clipboard-Sync.exe` | [SHA256SUMS.txt](releases/SHA256SUMS.txt) · [یادداشت نسخه](releases/RELEASE-NOTES.md) |

artifactهای قبلی برای build محلی در `releases/` ساخته می‌شوند و در Git commit نمی‌شوند. تگ `adb-clip-sync-v1.5.0` هنوز در GitHub Releases منتشر نشده است؛ پس از validation روی Windows desktop و دستگاه Android واقعی، انتشار انجام می‌شود. نسخهٔ `1.6.0` پیش از انتشار آزمون واقعی می‌شود و در `releases/` به‌روزرسانی نمی‌گردد. نسخه‌های قدیمی Setup/Upgrade جداگانه نیستند؛ همان installer واحد هر دو را پوشش می‌دهد.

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

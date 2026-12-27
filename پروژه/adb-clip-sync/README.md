<div dir="rtl">

> **وضعیت کاری فعلی:** بازطراحی کامل با **C# + WPF / MVVM** و نسخهٔ **2.0.0** داخل `wpf/` قرار دارد. تگ انتشار: `adb-clip-sync-v2.0.0`. فایل‌های Win32/C++ قدیمی داخل `src/` فقط به‌عنوان مرجع رفتار نگه داشته شده‌اند و build استاندارد دیگر آن‌ها را کامپایل نمی‌کند.

<img src="docs/hero.svg" alt="ADB Clipboard Sync — WPF redesign (پیش‌نمای تاریخی طراحی)" width="100%">

<p align="center">
  <img src="https://img.shields.io/badge/Windows-10%2F11%20x64-34D399?style=flat-square" alt="Windows x64">
  <img src="https://img.shields.io/badge/Version-2.0.0-stable-5B5FEF?style=flat-square" alt="Version 2.0.0 stable">
  <img src="https://img.shields.io/badge/UI-C%23%20%2B%20WPF-0EA98F?style=flat-square" alt="C# WPF">
  <img src="https://img.shields.io/badge/protocol-ADB_CLIP_V2-37B6FF?style=flat-square" alt="ADB_CLIP_V2">
</p>

<p align="center">
  برنامهٔ Windows برای هم‌گام‌سازی دوطرفهٔ کلیپ‌بورد <b>متن و تصویر</b> بین دستگاه‌های Android متصل با ADB و Windows.<br>
  رابط جدید با XAML و کنترل‌های WPF ساخته شده است؛ دیگر نقاشی دستی پنجره و owner-drawn control وجود ندارد.
</p>

<p align="center">
  <a href="https://github.com/raminsangsefidi89-debug/Web.apk/releases/tag/adb-clip-sync-v2.0.0"><b>📥 دانلود Windows 2.0.0 ←</b></a>
  <a href="releases/README.md"><b>📦 وضعیت artifactها و checksum ←</b></a>
  <a href="../../README.md"><b>🏠 ویترین پروژه‌ها ←</b></a>
</p>

<img src="../../docs/divider.svg" alt="" width="100%">

## رابط جدید

رابط با سه تب و چیدمان Grid ساخته شده است تا در عرض و DPI مختلف، متن و کنترل‌ها بدون overlap باقی بمانند:

| تب | محتوا |
|---|---|
| `Clipboard` | پیش‌نمایش متن Windows، پیش‌نمایش تصویر، ذخیرهٔ PNG و وضعیت تصویر |
| `Devices` | شروع/توقف monitoring، اسکن، Sync now، لیست دستگاه‌ها، انتخاب دستگاه، Copy to Windows و Activity log |
| `Settings` | مسیر `adb.exe`، فاصلهٔ polling، startup با Windows، نصب helper و فعال/غیرفعال کردن تصویر |

نوتیفیکیشن کپی و پیام راهنمای USB debugging با پنجره‌های WPF نمایش داده می‌شوند. بستن پنجره به tray minimize می‌شود؛ برای خروج deliberate، راست‌کلیک روی tray و **Exit** را انتخاب کنید.

> تصاویر `docs/` پیش‌نمای تاریخی طراحی هستند و اسکرین‌شات دستگاه واقعی نیستند. اعتبارسنجی بصری نسخهٔ WPF روی Windows هنوز انجام نشده است.

<img src="../../docs/divider.svg" alt="" width="100%">

## قابلیت‌ها و رفتار همگام‌سازی

| بخش | توضیح |
|---|---|
| تشخیص دستگاه | همهٔ دستگاه‌های `adb devices -l` از جمله `device`، `unauthorized`، `offline` و `unknown` |
| هم‌گام‌سازی دوطرفه | متن و تصویر؛ baseline جداگانه برای هر دستگاه و حفظ آن هنگام disconnect/reconnect |
| اولویت conflict | اگر دو سمت هم‌زمان تغییر کنند، Windows اولویت دارد؛ تغییرهای چند گوشی با انتخاب دستی حل می‌شوند |
| امنیت کلیپ‌بورد | فقط محتوای غیرخالی و تغییرکرده؛ خطای read/write و کلیپ خالی به‌صورت خودکار clipboard را clear نمی‌کنند |
| helper اندروید | `clip.jar` و launcher با پروتکل `ADB_CLIP_V2`؛ انتقال bounded تا ۱۶ مگابایت |
| fallback مستقیم | `service call clipboard` فقط برای read-only و با parser bounds-checked Parcel |
| تصویر | `BitmapSource` و PNG برای preview و انتقال؛ تبدیل DIB در مسیر Windows نیز پشتیبانی می‌شود |
| tray و پس‌زمینه | بستن پنجره آن را مخفی می‌کند؛ monitoring ادامه دارد و Exit از tray خروج deliberate است |
| تنظیمات | فایل `settings.ini` در `%LOCALAPPDATA%\ADBClipSync` و سازگاری با کلیدهای نسخهٔ قبلی |

<img src="docs/sync-flow.svg" alt="نمودار هم‌گام‌سازی دوطرفه" width="100%">

## ساختار implementation

```text
پروژه/adb-clip-sync/
├── wpf/                         # implementation فعال C# + WPF
│   ├── App.xaml                 # تم مشترک و استایل کنترل‌ها
│   ├── MainWindow.xaml(.cs)     # Clipboard / Devices / Settings
│   ├── Models/                  # ClipboardClip، baseline و تنظیمات
│   ├── Sync/                    # ADB_CLIP_V2، Parcel و parserهای ADB
│   ├── Services/                # Process، ADB، Windows Clipboard، tray و تصویر
│   └── ViewModels/              # MVVM و RelayCommand
├── tests-csharp/                # آزمون console بدون بستهٔ NuGet خارجی
├── helper/                      # منبع Java helper و launcher
├── tools/windows-x64/           # ADB و payloadهای همراه
└── src/                         # مرجع Win32/C++ قدیمی؛ build فعال نیست
```

منطق ADB از UI جدا است. فراخوانی‌های `Process` به‌صورت asynchronous اجرا می‌شوند، اما دسترسی به Windows Clipboard فقط روی thread STA رابط انجام می‌شود. این جداسازی هدف اصلی بازطراحی است: تغییر گرافیک با XAML و بدون بازنویسی منطق sync.

<img src="../../docs/divider.svg" alt="" width="100%">

## ساخت و آزمون

پیش‌نیاز: **.NET 8 SDK**، Python 3 برای بستهٔ ZIP و checksum، و برای installer ابزار NSIS.

```sh
cd پروژه/adb-clip-sync
./build-windows.sh
```

اسکریپت ابتدا آزمون‌های core را اجرا و سپس publish self-contained برای `win-x64` می‌سازد:

```text
dist/wpf-publish/                         # پوشهٔ کامل برنامه و runtime
dist/ADB-Clipboard-Sync-Windows-x64.zip  # نسخهٔ قابل حمل از همان پوشه
dist/SHA256SUMS.txt                       # checksumها
```

فقط آزمون core بدون build WPF:

```sh
dotnet run --project tests-csharp/ADBClipboardSync.CoreTests.csproj -c Release
```

برای installer بعد از build:

```sh
MAKENSIS=/path/to/makensis NSISDIR=/path/to/nsis ./build-installer.sh
```

نسخهٔ نصبشده نیز پوشهٔ کامل publish را داخل `%LOCALAPPDATA%\ADBClipSync` قرار می‌دهد. فایل `settings.ini` در آپگرید حفظ می‌شود. EXE بدون پوشهٔ runtime و DLLهای همراه به‌عنوان نسخهٔ standalone معرفی نمی‌شود.

<img src="../../docs/divider.svg" alt="" width="100%">

## نصب و استفاده

1. روی هر گوشی **USB debugging** را فعال و کامپیوتر را authorize کنید.
2. برنامه را روی Windows 10/11 x64 اجرا کنید و دستگاه‌های online را در تب Devices ببینید.
3. برای helper روی Androidهای جدید، صفحهٔ گوشی را روشن و قفل را باز نگه دارید.
4. در Settings مسیر `adb.exe` و گزینه‌های polling/image را بررسی کنید.
5. برای ارسال دستی Windows → Android از **Sync now** و برای Android → Windows از **Copy to Windows** پس از انتخاب گوشی استفاده کنید.

Android ممکن است دسترسی ADB shell به کلیپ‌بورد را محدود کند، مخصوصاً Android 10+ یا وقتی صفحه قفل است. fallback مستقیم read-only است و bypass مجوز نیست. اگر هر دو روش fail شوند، خطا گزارش و کلیپ‌بورد Windows تغییر نمی‌کند.

<img src="../../docs/divider.svg" alt="" width="100%">

## وضعیت validation و ریلیز

- آزمون‌های core parser/protocol/sync در `tests-csharp` روی `windows-latest` با موفقیت اجرا شدند: [GitHub Actions run 52082595755](https://github.com/raminsangsefidi89-debug/Web.apk/actions/runs/52082595755).
- publish self-contained، ZIP و NSIS installer ساخته شدند؛ ZIP integrity، checksumها و smoke test نصب silent نیز موفق بود.
- [GitHub Release پایدار `adb-clip-sync-v2.0.0`](https://github.com/raminsangsefidi89-debug/Web.apk/releases/tag/adb-clip-sync-v2.0.0) شامل installer، ZIP، release notes و checksumها است.
- **interactive Windows rendering، USB discovery و bidirectional text/image write روی دستگاه واقعی هنوز تأیید نشده‌اند؛ مشکل بصری را ثابت‌شده نمی‌دانیم.**
- artifactهای قدیمی در `releases/` دست‌نخورده باقی مانده‌اند.

<img src="../../docs/divider.svg" alt="" width="100%">

## سازنده و مجوز

**Ramin sangsefidi**

Repository: <https://github.com/raminsangsefidi89-debug/Web.apk>

محتوای اصلی این پروژه تحت **CC BY-ND 4.0** است. متن کامل: [LICENSE](../../LICENSE) — قوانین مخزن: [AGENTS.md](../../AGENTS.md).

## Notices

- `wpf/DOTNET-NOTICE.txt` شامل notice و متن MIT برای runtimeهای .NET و WPF در publish self-contained است.
- `tools/windows-x64/NOTICE.txt` شامل notices و متن Apache License 2.0 برای Android platform-tools/ADB است.
- `tools/windows-x64/CLIP-LICENSE.txt` و `helper/LICENSE.txt` شامل مجوز MIT helper هستند.
- `tools/windows-x64/NSIS-LICENSE.txt` شامل notices مربوط به installer stub است.
- `helper/Clip.java` و `helper/clip` منبع و launcher helper برای reference/rebuild هستند.

</div>

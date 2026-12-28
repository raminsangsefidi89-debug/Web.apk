<div dir="rtl">

# ADB Clipboard Sync 3.1.0 — Rust + Slint

برنامهٔ ویندوز x64 برای هم‌گام‌سازی دوطرفهٔ **متن و تصویر** کلیپ‌بورد بین Windows و دستگاه‌های Android متصل با ADB. implementation فعال، pure Rust است و بخش‌های رابط با Slint ساخته شده‌اند. WPF `2.0.0` فقط مرجع تاریخی است و برای انتشار این نسخه استفاده نمی‌شود.

## قابلیت‌ها

- هم‌گام‌سازی خودکار دوطرفه با baseline جداگانه برای هر دستگاه و جلوگیری از echo loop
- انتقال متن و تصویر، fallback مستقیم ADB برای read-only و helper اندروید با پروتکل `ADB_CLIP_V2`
- پیش‌نمایش زندهٔ Windows و Android و نمایش تعداد دستگاه‌های online
- **تاریخچهٔ کلیپ‌بورد:** تا ۲۰ آیتم منحصربه‌فرد، جست‌وجو، کپی به Windows، ارسال به Android و پاک‌کردن تاریخچه
- تاریخچه فقط در حافظه است؛ متن کلیپ‌بورد در `settings.ini` یا هیچ فایل دیگری ذخیره نمی‌شود
- رابط تیره با کارت‌های گرد، آیکون کلیپ‌بورد، نشانگر LIVE/PAUSED و انیمیشن‌های نرم Slint
- tray، مخفی‌شدن پنجره با بستن آن، و تنظیمات پایدار در `%LocalAppData%\ADBClipSync\settings.ini`
- نصب per-user با NSIS و checksum مجزا؛ بدون ZIP در ریلیز Rust

> تاریخچهٔ کلیپ‌بورد می‌تواند شامل اطلاعات حساس باشد. فقط در حافظهٔ برنامه نگه داشته می‌شود و با خروج برنامه پاک می‌شود.

## ساخت و آزمون

پیش‌نیاز: Rust stable، Python 3 و برای ساخت installer ابزار NSIS.

```sh
cd پروژه/adb-clip-sync
cargo test --manifest-path rust/Cargo.toml
cargo build --release --manifest-path rust/Cargo.toml
```

برای staging و verification payload:

```sh
python rust/packaging/release.py stage \
  --project-dir . \
  --build-dir rust/target/release \
  --stage-dir /tmp/adb-clip-stage

python rust/packaging/release.py build \
  --project-dir . \
  --stage-dir /tmp/adb-clip-stage \
  --output-dir rust/dist/release \
  --makensis /path/to/makensis
```

خروجی مورد انتظار:

```text
ADB-Clipboard-Sync-3.1.0-Windows-x64-Setup.exe
ADB-Clipboard-Sync-3.1.0-Windows-x64-Setup.exe.sha256
```

workflow ویندوز GitHub Actions همین مراحل را اجرا می‌کند: تست Rust، build release، ساخت NSIS، بررسی checksum و نبود ZIP، نصب silent، مقایسهٔ hash تمام payload و اجرای `adb.exe version`.

## نصب و استفاده

1. USB debugging را روی گوشی فعال و کامپیوتر را authorize کنید.
2. برنامه را از Start Menu یا desktop shortcut باز کنید.
3. در Devices دستگاه online را انتخاب کنید و Monitoring را فعال نگه دارید.
4. برای ارسال دستی از **Push Windows → Android** و برای دریافت از **Copy Android → Windows** استفاده کنید.
5. در History یک آیتم را انتخاب و به Windows یا Android برگردانید.

Android ممکن است دسترسی ADB shell به کلیپ‌بورد را محدود کند، مخصوصاً Android 10+ یا وقتی صفحه قفل است. fallback مستقیم read-only است و مجوزی را bypass نمی‌کند.

## ریلیز

ریلیز جدید: [ADB Clipboard Sync 3.1.0 — Rust + Slint](https://github.com/raminsangsefidi89-debug/Web.apk/releases/tag/adb-clip-sync-rust-v3.1.0)

فایل‌های ریلیز فقط installer و `.sha256` هستند. ریلیز `3.0.0` و ریلیز تاریخی WPF `2.0.0` دست‌نخورده باقی می‌مانند.

## اعتبارسنجی

تست‌های core و build Windows در CI اجرا می‌شوند. **رندر تعاملی رابط روی Windows و هم‌گام‌سازی واقعی روی دستگاه Android هنوز باید روی سخت‌افزار واقعی تأیید شوند.** موفقیت CI به‌تنهایی اثبات اجرای رابط یا اتصال گوشی نیست.

## مرجع تاریخی

نسخهٔ WPF `2.0.0` فقط در ریلیز تاریخی و تاریخچهٔ Git باقی می‌ماند؛ build و انتشار فعال این نسخه pure Rust/Slint است و workflow یا artifact قدیمی WPF وارد این PR نمی‌شود.

</div>

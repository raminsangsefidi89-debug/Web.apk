# ADB Clipboard Sync — releases

## کاندید بازطراحی WPF

نسخهٔ کاندید: **`2.0.0` / C# + WPF** — publish، ZIP و installer در [CI run 52080283309](https://github.com/raminsangsefidi89-debug/Web.apk/actions/runs/52080283309) با موفقیت ساخته شدند و smoke test نصب silent موفق بود. بااین‌حال validation بصری، USB و نوشتن دوطرفهٔ متن/تصویر روی دستگاه واقعی انجام نشده و GitHub release جدیدی ایجاد نشده است.

- `dist/wpf-publish/` — پوشهٔ کامل self-contained برای `win-x64`
- `dist/ADB-Clipboard-Sync-Windows-x64.zip` — نسخهٔ قابل حمل
- `dist/SHA256SUMS.txt` — checksum فایل‌های build
- `releases/ADB Clipboard Sync Installer.exe` و `.sha256` — installer و checksum آن

این artifactها از [Actions run](https://github.com/raminsangsefidi89-debug/Web.apk/actions/runs/52080283309) با نام‌های `adb-clip-sync-wpf-win-x64` و `adb-clip-sync-wpf-installer-win-x64` دانلود می‌شوند و تا ۳۰ روز نگهداری می‌شوند. فایل‌های نصبی نهایی برای انتشار public در GitHub Releases قرار می‌گیرند و در Git commit نمی‌شوند. برای انتشار، نسخه، tag، assetها و `SHA256SUMS.txt` باید با [AGENTS.md](../../../AGENTS.md) همخوان باشند.

## artifactهای قدیمی

artifactهای مربوط به buildهای `1.5.0` و کاندیدهای `1.6.0` در پوشه‌های محلی قبلی دست‌نخورده باقی مانده‌اند. آن‌ها مربوط به implementation Win32/C++ هستند و نباید به‌عنوان output نسخهٔ WPF 2.0.0 اشتباه گرفته شوند.

سازنده: **Ramin sangsefidi** — مجوز محتوای اصلی: [CC BY-ND 4.0](../../../LICENSE).

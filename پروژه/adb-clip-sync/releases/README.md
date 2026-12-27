# ADB Clipboard Sync — releases

## انتشار پایدار WPF

نسخهٔ **`2.0.0` / C# + WPF** — [GitHub Release و دانلود](https://github.com/raminsangsefidi89-debug/Web.apk/releases/tag/adb-clip-sync-v2.0.0) با تگ `adb-clip-sync-v2.0.0`.

- `ADB.Clipboard.Sync.Installer.exe` — NSIS installer پرکاربر
- `ADB-Clipboard-Sync-Windows-x64.zip` — نسخهٔ قابل حمل self-contained
- `SHA256SUMS.txt` — checksum assetهای release
- `ADB.Clipboard.Sync.Installer.exe.sha256` — checksum sidecar installer
- `RELEASE-NOTES.md` — یادداشت نسخه، لینک راهنما و مجوز

GitHub نام assetها را با dots normalize می‌کند؛ نام local installer همچنان `ADB Clipboard Sync Installer.exe` است.

فایل‌های نصبی در GitHub Releases هستند و در Git commit نمی‌شوند. [CI run 52082595755](https://github.com/raminsangsefidi89-debug/Web.apk/actions/runs/52082595755) build، ZIP integrity، checksum و smoke test نصب silent را pass کرده است. validation بصری، USB و نوشتن دوطرفهٔ متن/تصویر روی دستگاه واقعی هنوز انجام نشده است.

## artifactهای قدیمی

artifactهای مربوط به buildهای `1.5.0` و کاندیدهای `1.6.0` در پوشه‌های محلی قبلی دست‌نخورده باقی مانده‌اند. آن‌ها مربوط به implementation Win32/C++ هستند و نباید به‌عنوان output نسخهٔ WPF 2.0.0 اشتباه گرفته شوند.

سازنده: **Ramin sangsefidi** — مجوز محتوای اصلی: [CC BY-ND 4.0](../../../LICENSE).

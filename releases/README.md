# راهنمای ریلیزها

این صفحه فهرست یکدست نسخه‌های مخزن است. تگ‌های قدیمی حفظ شده‌اند تا لینک‌های دانلود موجود نشکنند. وضعیت هر ردیف بر اساس Assetهای واقعی GitHub Releases است؛ ریلیز منتشرنشده به‌عنوان پایدار معرفی نمی‌شود.

| پروژه | نسخه / تگ | فایل‌های اصلی | وضعیت |
|---|---|---|---|
| [مودم من / Modem Glass](https://github.com/raminsangsefidi89-debug/Web.apk/releases/tag/v1.2.0) | `v1.2.0` | پنج APK + `SHA256SUMS.txt` + `BUILD.txt` | ✅ پایدار |
| [مودم من / Modem Glass](https://github.com/raminsangsefidi89-debug/Web.apk/releases/tag/v1.1.0) | `v1.1.0` | پنج APK + `SHA256SUMS.txt` + `BUILD.txt` | 🗄 آرشیو |
| [مودم من / Modem Glass](https://github.com/raminsangsefidi89-debug/Web.apk/releases/tag/v1.0.0) | `v1.0.0` | پنج APK + `SHA256SUMS.txt` + `BUILD.txt` | 🗄 آرشیو |
| [مودم من / Modem Glass](https://github.com/raminsangsefidi89-debug/Web.apk/releases/tag/modemglass-latest) | `modemglass-latest` | بیلدهای خودکار + `SHA256SUMS.txt` | 🔄 آزمایشی |
| [ماشین‌ساز ۳D / Godot](https://github.com/raminsangsefidi89-debug/Web.apk/releases/tag/godot-2.0.1) | `godot-2.0.1` | `CarBuilder3D-2.0.1.apk` | ✅ پایدار |
| [ماشین‌ساز ۳D / Godot](https://github.com/raminsangsefidi89-debug/Web.apk/releases/tag/godot-2.0.0) | `godot-2.0.0` | `CarBuilder3D-2.0.0.apk` | 🗄 آرشیو |
| [ماشین‌ساز ۳D / وب](https://github.com/raminsangsefidi89-debug/Web.apk/releases/tag/game-1.4.0) | `game-1.4.0` تا `game-1.0.0` | هفت APK از نسخه‌های ۱٫۰٫۰ تا ۱٫۴٫۰ | 🗄 آرشیو |
| [Arena Web](../پروژه/arena-web/README.md) | `arena-web-v*` | پنج APK + `SHA256SUMS.txt` پس از بیلد | ⏳ در انتظار بیلد CI |
| [ADB Clipboard Sync](../پروژه/adb-clip-sync/README.md) | [adb-clip-sync-rust-v3.1.0](https://github.com/raminsangsefidi89-debug/Web.apk/releases/tag/adb-clip-sync-rust-v3.1.0) | NSIS installer + SHA256 | 🔄 در انتظار build CI |
| [ADB Clipboard Sync](../پروژه/adb-clip-sync/README.md) | [adb-clip-sync-v2.0.0](https://github.com/raminsangsefidi89-debug/Web.apk/releases/tag/adb-clip-sync-v2.0.0) | WPF reference: installer، ZIP، `SHA256SUMS.txt` و `RELEASE-NOTES.md` | 🗄 مرجع تاریخی |

لینک اصلی: <https://github.com/raminsangsefidi89-debug/Web.apk/releases>

## قوانین انتشار

- برای ریلیز جدید، عنوان، تگ، فایل‌ها و `SHA256SUMS.txt` را مطابق [AGENTS.md](../AGENTS.md) بررسی کنید.
- ریلیزهای قدیمی که checksum ندارند، Assetهایشان تغییر نمی‌کند و به‌عنوان آرشیو ثبت می‌شوند.
- برای ریلیزهای منتشرشده، فایل‌های نصبی نهایی در GitHub Releases هستند و در Git commit نمی‌شوند؛ artifactهای محلی و checksum و راهنما در مخزن می‌مانند.
- برای ADB، ریلیز فعال `3.1.0` با تگ `adb-clip-sync-rust-v3.1.0` شامل NSIS installer و SHA256 است و ZIP تولید نمی‌کند. نسخهٔ WPF `2.0.0` فقط مرجع تاریخی با تگ `adb-clip-sync-v2.0.0` باقی می‌ماند. validation سخت‌افزاری هنوز مانده است.
- برای Arena Web، تگ `arena-web-v*` مخصوص این پروژه است و با تگ‌های `v*` Modem Glass تداخل ندارد.

## بررسی checksum

پس از دانلود فایل‌ها و `SHA256SUMS.txt` در یک پوشه:

```bash
sha256sum -c SHA256SUMS.txt
```

این بررسی صحت فایل را نشان می‌دهد، نه validation اجرای Windows یا Android؛ این دو نیازمند محیط واقعی هستند.

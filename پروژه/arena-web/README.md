<div dir="rtl">

<img src="docs/hero.svg" alt="Arena Web — طراحی و قابلیت‌ها" width="100%">

<p align="center">
  <img src="https://img.shields.io/badge/Kotlin-2.0.20-7C6BFF?style=flat-square" alt="Kotlin">
  <img src="https://img.shields.io/badge/Android-8%2B-34D399?style=flat-square" alt="Android 8+">
  <img src="https://img.shields.io/badge/WebView-arena.ai-38BDF8?style=flat-square" alt="WebView">
  <img src="https://img.shields.io/badge/license-CC%20BY--ND%204.0-FFB347?style=flat-square" alt="CC BY-ND 4.0">
</p>

<p align="center">
  <b>Arena Web</b> اپلیکیشن اندروید سبک برای بازکردن <b>arena.ai</b> داخل WebView است؛
  با Splash طلایی، آیکون Adaptive، Preconnect، صفحهٔ آفلاین و Custom Tab.
</p>

<p align="center">
  <img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher.png" width="96" alt="آیکون واقعی Arena Web">
</p>

> **وضعیت:** سورس این پروژه از تاریخچهٔ همان repository بازیابی شده است. ریلیز پایدار هنوز منتشر نشده است؛
> workflow بیلد پنج APK را می‌سازد و checksumها را اضافه می‌کند. دکمهٔ زیر راهنما/بیلد است، نه لینک دانلود ناموجود.

<p align="center">
  <a href="../../.github/workflows/arena-web.yml"><img src="../../docs/btn-arena-web.svg" width="320" alt="بیلد Arena Web در GitHub Actions"></a>
  <a href="../../README.md"><b>🏠 ویترین پروژه‌ها ←</b></a>
</p>

<img src="../../docs/divider.svg" alt="" width="100%">

## قابلیت‌ها

<img src="docs/features.svg" alt="قابلیت‌های Arena Web" width="100%">

| # | بخش | رفتار در سورس |
|---|---|---|
| ۱ | WebView | نمایش arena.ai با hardware acceleration و DOM Storage |
| ۲ | Preconnect | اتصال DNS/TCP و HEAD به arena.ai همزمان با splash |
| ۳ | Splash | انیمیشن Canvas «Ramin» و Splash API اندروید ۱۲+ |
| ۴ | آیکون | R طلایی در ناحیهٔ امن Adaptive Icon و Monochrome |
| ۵ | Pull-to-Refresh | بازخوانی صفحه و نوار پیشرفت |
| ۶ | صفحهٔ آفلاین | پیام و دکمهٔ تلاش مجدد |
| ۷ | فایل و دوربین | آپلود فایل/دوربین داخل WebView |
| ۸ | لینک بیرونی | باز شدن در Chrome Custom Tab |
| ۹ | ورود گوگل | User-Agent و popup WebView دوم + راه پشتیبان Custom Tab |
| ۱۰ | خروجی | universal، arm64-v8a، armeabi-v7a، x86_64 و x86 |

<img src="../../docs/divider.svg" alt="" width="100%">

## معماری

<img src="docs/architecture.svg" alt="معماری Arena Web" width="100%">

```text
پروژه/arena-web/
├── app/src/main/java/com/ramin/arenaweb/
│   ├── MainActivity.kt       WebView، بازگشت، آپلود و آفلاین
│   ├── RaminSplashView.kt    انیمیشن Canvas
│   ├── PreconnectHelper.kt   پیش‌اتصال به arena.ai
│   └── ArenaWebApp.kt        Application
├── app/src/main/res/         آیکون، تم و منابع
├── gradle/                   نسخه‌های وابستگی
└── docs/                     نمودارها و پیش‌نماهای طراحی
```

## پیش‌نماهای طراحی

> این تصاویر **پیش‌نمای طراحی بر اساس کد** هستند، نه اسکرین‌شات دستگاه واقعی.
> هیچ UI واقعی با افکت glass تغییر داده نشده است؛ برای صفحات بدون اسکرین‌شات، نمودار قابلیت استفاده شده است.

### WebView

<img src="docs/screen-webview.svg" alt="پیش‌نمای طراحی WebView" width="100%">

### صفحهٔ آفلاین

<img src="docs/screen-offline.svg" alt="پیش‌نمای طراحی صفحه آفلاین" width="100%">

### مسیر ورود گوگل

<img src="docs/screen-login.svg" alt="پیش‌نمای طراحی مسیر ورود" width="100%">

**محدودیت صادقانه:** گوگل ممکن است WebView را با `disallowed_useragent` مسدود کند یا چالش Cloudflare داخل WebView ظاهر شود.
راه اصلی User-Agent و popup WebView دوم و راه پشتیبان Custom Tab برای `accounts.google.com` است؛
عملکرد ورود و انتقال نشست باید روی دستگاه واقعی آزمایش شود.

<img src="../../docs/divider.svg" alt="" width="100%">

## ساخت و انتشار

پیش‌نیاز: JDK 17 و Android SDK 34.

```bash
cd پروژه/arena-web
gradle assembleRelease
# یا ./gradlew assembleRelease
ls app/build/outputs/apk/release/
```

در GitHub Actions، job در [`arena-web.yml`](../../.github/workflows/arena-web.yml) اجرا می‌شود و پنج APK با نام
`ArenaWeb-<version>-*.apk` و `SHA256SUMS.txt` بسته‌بندی می‌شود.
برای ریلیز پایدار از تگ جدید `arena-web-v<major>.<minor>.<patch>` استفاده کنید.
تگ‌های `v*` متعلق به Modem Glass هستند و با این workflow تداخل نمی‌کنند.

امضای Release با چهار Secret همین مخزن (`KEYSTORE_BASE64`، `KEYSTORE_PASSWORD`، `KEY_ALIAS`، `KEY_PASSWORD`) انجام می‌شود.
بدون Secret فقط بیلد غیرپایدار با debug keystore مجاز است؛ ریلیز پایدار بدون امضای واقعی منتشر نمی‌شود.

## سازنده و مجوز

**Ramin sangsefidi**

مخزن: <https://github.com/raminsangsefidi89-debug/Web.apk>

محتوای اصلی این پروژه تحت **CC BY-ND 4.0** است: استفاده و اشتراک بدون تغییر با ذکر منبع مجاز است؛
انتشار نسخهٔ تغییر یافته یا اثر مشتق ممنوع است. متن کامل: [LICENSE](../../LICENSE) —
قوانین مخزن: [AGENTS.md](../../AGENTS.md) — [THIRD-PARTY-NOTICES.md](../../THIRD-PARTY-NOTICES.md).

</div>

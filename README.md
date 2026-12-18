# Web.apk — دو اپ در یک ریپو

این ریپو دو پروژه اندروید دارد:

1. **ماشین‌ساز ۳D** (پوشه `android/` + `game/`) — بازی سه‌بعدی ساخت ماشین و رانندگی 🏎️
2. **Arena Web** (پوشه `app/`) — اپ WebView حرفه‌ای برای arena.ai

---

## 🏎️ ماشین‌ساز ۳D

بازی سه‌بعدی «ساخت ماشین + رانندگی» برای اندروید:
ماشینت را بساز (بدنه، رنگ، چرخ، بال عقب)، برو تو پیست، از ۶ نقطه کنترل رد شو و در ۹۰ ثانیه بیشترین امتیاز را بگیر.

### فناوری

| بخش | فناوری |
|---|---|
| بازی سه‌بعدی | WebGL با [Three.js](https://threejs.org) (JavaScript خالص، بدون بیلد) |
| پوسته اندروید | WebView بومی (Java) با سرو امن assets از طریق `WebViewAssetLoader` |
| ساخت APK | گرادل ۸.۷ + Android Gradle Plugin ۸.۵ |
| یکپارچه‌سازی | گیت‌هاب اکشن (`.github/workflows/build-apk.yml`) |

### ساختار پروژه بازی

```
game/                  # کد بازی (به‌عنوان assets اپ کپی می‌شود)
  index.html           # رابط کاربری (منو، گاراژ، HUD)
  main.js              # موتور بازی، فیزیک، ساخت مدل ماشین
  lib/three.min.js     # Three.js نسخه 0.149
android/               # پروژه اندروید بازی (WebView)
  app/src/main/...
```

### ساخت APK با گیت‌هاب اکشن

با هر push یا Pull Request، اکشن `Build APK` (فایل `build-apk.yml`) اجرا می‌شود:

1. به تب **Actions** ریپو برو.
2. اجرای `Build APK` را باز کن (همانی که `Build debug APK` دارد).
3. بعد از سبز شدن، از بخش **Artifacts** فایل `CarBuilder3D-debug-apk` را دانلود کن.

### ساخت محلی (اختیاری)

```bash
cd android
./gradlew assembleDebug
# خروجی: android/app/build/outputs/apk/debug/app-debug.apk
```

نیازمندی: JDK 17 و Android SDK (api 34).

### راهنمای بازی

- **گاز/ترمز**: دکمه‌های لمسی سمت راست یا کلیدهای جهت‌نما/`WASD`
- **فرمان**: دکمه‌های چپ/راست صفحه
- از **دروازه‌های زرد** به ترتیب رد شو (۱۰۰ امتیاز)، دور کامل ۵۰۰ امتیاز
- زدن مخروط‌ها ۱۰ امتیاز دارد؛ به درختان و صخره‌ها برخورد نکن
- رکورد خودت را ذخیره می‌کند (localStorage)

### انتشار در Play Store (بعداً)

خروجی فعلی با کلید debug امضا شده و فقط برای نصب دستی (sideload) است.
برای مارکت باید یک `keystore` اختصاصی بسازید، در `android/app/build.gradle` تنظیم کنید و آن را به‌صورت Secret در گیت‌هاب نگه دارید.

---

## 🌐 Arena Web (پوشه `app/`)

اپ سبک Kotlin با WebView سریع، آیکون **R سه‌بعدی طلایی** و انیمیشن **Ramin**.
بیلد خودکار APK امضاشده با GitHub Actions (`.github/workflows/build.yml` — خروجی: ۵ APK برای arm64-v8a، armeabi-v7a، x86_64، x86 و universal).

جزئیات کامل در تاریخچه همین README و کد `app/` موجود است؛ شامل لاگین گوگل (دو راه)، Pull-to-Refresh، صفحه آفلاین و تم تیره.

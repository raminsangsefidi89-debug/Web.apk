# ماشین‌ساز ۳D — Car Builder 3D 🏎️

بازی سه‌بعدی «ساخت ماشین + رانندگی» برای اندروید:
ماشینت را بساز (بدنه، رنگ، چرخ، بال عقب)، برو تو پیست، از ۶ نقطه کنترل رد شو و در ۹۰ ثانیه بیشترین امتیاز را بگیر.

## فناوری

| بخش | فناوری |
|---|---|
| بازی سه‌بعدی | WebGL با [Three.js](https://threejs.org) (JavaScript خالص، بدون بیلد) |
| پوسته اندروید | WebView بومی (Java) با سرو امن assets از طریق `WebViewAssetLoader` |
| ساخت APK | گرادل ۸.۷ + Android Gradle Plugin ۸.۵ |
| یکپارچه‌سازی | گیت‌هاب اکشن (`.github/workflows/build-apk.yml`) |

## ساختار پروژه

```
game/                  # کد بازی (به‌عنوان assets اپ کپی می‌شود)
  index.html           # رابط کاربری (منو، گاراژ، HUD)
  main.js              # موتور بازی، فیزیک، ساخت مدل ماشین
  lib/three.min.js     # Three.js نسخه 0.149
android/               # پروژه اندروید (WebView)
  app/src/main/...
.github/workflows/     # اکشن ساخت خودکار APK
```

## ساخت APK با گیت‌هاب اکشن

کافی است این فایل‌ها روی ریپو باشد؛ با هر push یا Pull Request، اکشن `Build APK` اجرا می‌شود:

1. به تب **Actions** ریپو برو.
2. اجرای `Build APK` را باز کن.
3. بعد از سبز شدن، از بخش **Artifacts** فایل `CarBuilder3D-debug-apk` را دانلود کن.

اجرای دستی هم ممکن است: تب Actions → Run workflow.

## ساخت محلی (اختیاری)

```bash
cd android
./gradlew assembleDebug
# خروجی: android/app/build/outputs/apk/debug/app-debug.apk
```

نیازمندی: JDK 17 و Android SDK (api 34).

## راهنمای بازی

- **گاز/ترمز**: دکمه‌های لمسی سمت راست یا کلیدهای جهت‌نما/`WASD`
- **فرمان**: دکمه‌های چپ/راست صفحه
- از **دروازه‌های زرد** به ترتیب رد شو (۱۰۰ امتیاز)، دور کامل ۵۰۰ امتیاز
- زدن مخروط‌ها ۱۰ امتیاز دارد؛ به درختان و صخره‌ها برخورد نکن
- رکورد خودت را ذخیره می‌کند (localStorage)

## انتشار در Play Store (بعداً)

خروجی فعلی با کلید debug امضا شده و فقط برای نصب دستی (sideload) است.
برای مارکت باید یک `keystore` اختصاصی بسازید، در `android/app/build.gradle` تنظیم کنید و آن را به‌صورت Secret در گیت‌هاب نگه دارید.

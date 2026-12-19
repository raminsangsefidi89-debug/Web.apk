# Web.apk — دو اپ در یک ریپو

این ریپو دو پروژه اندروید دارد:

1. **ماشین‌ساز ۳D** (پوشه `android/` + `game/`) — بازی سه‌بعدی ساخت ماشین و رانندگی 🏎️ **ساختهٔ رامین**
2. **Arena Web** (پوشه `app/`) — اپ WebView حرفه‌ای برای arena.ai

---

## 🏎️ ماشین‌ساز ۳D — ساختهٔ رامین

بازی سه‌بعدی «ساخت ماشین + رانندگی» در فضای **اتاق اسباب‌بازی**: کف چوبی، کاغذدیواری ستاره‌دار، بلوک‌های رنگی، قلعه بلوکی با طاق روی پیست و جدول قرمز-سفید.

- **مدل ماشین آماده:** Toy Car از [Khronos glTF Sample Assets](https://github.com/KhronosGroup/glTF-Sample-Assets/tree/main/Models/ToyCar) — لایسنس **CC0** (سازندگان: Guido Odendahl و Eric Chadwick)
- **رنگ‌آمیزی زنده بدنه** روی همان مدل آماده (تغییر رنگ سبز اصلی به ۱۰ رنگ دلخواه)
- **حالت بدنه:** معمولی / اسپرت / آفرود — **سایز چرخ:** استاندارد / کوچک / بزرگ — **بال عقب**
- **اسکرین اول با نام «رامین»** و نشان «ساختهٔ رامین» در منو
- **فونت وزیر** در کل رابط کاربری (فارسی کامل)
- ۶ نقطه کنترل، مخروط، ۹۰ ثانیه زمان، رکورد محلی، کنترل لمسی و کیبورد

### فناوری

| بخش | فناوری |
|---|---|
| بازی سه‌بعدی | WebGL با Three.js r149 (ES Module + GLTFLoader) |
| پوسته اندروید | WebView بومی (Java) با سرو امن assets (`WebViewAssetLoader`) |
| ساخت APK | گرادل ۸.۷ + Android Gradle Plugin ۸.۵ |
| یکپارچه‌سازی | گیت‌هاب اکشن (`.github/workflows/build-apk.yml`) |

### ساختار پروژه بازی

```
game/
  index.html           # رابط کاربری (اسکرین رامین، منو، گاراژ، HUD)
  main.js              # موتور بازی، فیزیک، محیط، رنگ‌آمیزی مدل
  fonts/               # فونت وزیر (woff2)
  models/ToyCar.glb    # مدل آماده ماشین (CC0)
  lib/                 # three.module.js + GLTFLoader.js
  utils/               # BufferGeometryUtils (وابستگی لودر)
android/               # پروژه اندروید بازی (WebView)
```

### ساخت APK با گیت‌هاب اکشن

با هر push یا Pull Request، اکشن `Build APK` اجرا می‌شود و APK به‌صورت Artifact آپلود می‌شود.

**لینک مستقیم دانلود (Release):** با زدن تگ `game-*`:

```bash
git tag game-1.3.0
git push origin game-1.3.0
```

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
- زدن مخروط‌ها ۱۰ امتیاز دارد؛ به بلوک‌ها و قلعه برخورد نکن (زیر پل قلعه می‌توان رد شد!)
- رکورد خودت را ذخیره می‌کند (localStorage)

### انتشار در Play Store (بعداً)

خروجی فعلی با کلید debug امضا شده و فقط برای نصب دستی (sideload) است.
برای مارکت باید یک `keystore` اختصاصی بسازید، در `android/app/build.gradle` تنظیم کنید و آن را به‌صورت Secret در گیت‌هاب نگه دارید.

---

## 🌐 Arena Web (پوشه `app/`)

اپ سبک Kotlin با WebView سریع، آیکون **R سه‌بعدی طلایی** و انیمیشن **Ramin**.
بیلد خودکار APK امضاشده با GitHub Actions (`.github/workflows/build.yml` — خروجی: ۵ APK برای arm64-v8a، armeabi-v7a، x86_64، x86 و universal).

جزئیات کامل در تاریخچه همین README و کد `app/` موجود است؛ شامل لاگین گوگل (دو راه)، Pull-to-Refresh، صفحه آفلاین و تم تیره.

# Arena Web — WebView حرفه‌ای به arena.ai

اپ سبک Kotlin با WebView سریع، آیکون **R سه‌بعدی طلایی** و انیمیشن **Ramin**.
بیلد خودکار APK امضاشده با GitHub Actions.

## ✨ ویژگی‌ها

- **سرعت بالا:** `HARDWARE` layer، `DOMStorage`، کش `LOAD_DEFAULT`، `preconnect` به `arena.ai` همزمان با انیمیشن، `blockNetworkImage` تا پایان لود اولیه
- **حجم کم:** فقط `androidx.webkit` + `core-splashscreen` (+ `swiperefreshlayout` و `browser` برای Custom Tab) — بدون Lottie و بدون کتابخانه اضافه
- **R8 + shrinkResources** فعال در Release
- **انیمیشن Ramin (~۱٫۴ ثانیه):** Splash API اندروید ۱۲ + Canvas با fade/slide حروف، درخشش طلایی و fade-out — با `onPageFinished` فوراً قطع می‌شود
- **آیکون R طلایی:** Adaptive Icon با پس‌زمینه تیره گرادیانی؛ R فقط داخل ناحیه امن مرکزی **۶۶dp از ۱۰۸dp** تا بریده نشود + Monochrome برای اندروید ۱۳+
- **۵ خروجی APK:** `arm64-v8a`، `armeabi-v7a`، `x86_64`، `x86` و `universal` — همه در یک `assembleRelease`
- **Pull-to-Refresh** + نوار پیشرفت باریک طلایی
- **صفحه آفلاین** زیبا با دکمه تلاش مجدد
- **دکمه برگشت درست**، آپلود فایل و دوربین، باز شدن لینک‌های بیرونی در Custom Tab
- **تم تیره** هماهنگ با سایت + نوار وضعیت شفاف (edge-to-edge)
- **ذخیره آخرین صفحه** و باز شدن مستقیم روی همان

## 🔐 لاگین گوگل — راه ۱ + راه ۲

گوگل داخل WebView را با `disallowed_useragent` بلاک می‌کند. هر دو راه پیاده شده:

**راه ۱ (اصلی):** حذف نشانه‌های WebView از User-Agent (`; wv` و `Version/...`) + پاپ‌آپ `onCreateWindow` با WebView دوم داخل Dialog و کوکی مشترک (`setAcceptThirdPartyCookies`).

**راه ۲ (پشتیبان):** لینک‌های `accounts.google.com` در **Chrome Custom Tab** باز می‌شوند (روش رسمی و پایدار). این روش نیز انتقال خودکار نشست مرورگر به WebView را تضمین نمی‌کند؛ عملکرد ورود باید روی دستگاه آزمایش شود.

> نکته: ممکن است چالش Cloudflare در WebView گیر کند؛ User-Agent مثل کروم موبایل تنظیم شده تا ریسک کمتر شود.

## 🚀 بیلد با GitHub Actions

هر push به `main` یا `arena/*` و هر تگ `v*` یک بیلد می‌سازد:

1. **JDK 17** + `gradle/actions/setup-gradle` با کش فعال
2. `gradle assembleRelease` → ۵ فایل APK در `app/build/outputs/apk/release/`
3. آپلود با `upload-artifact` (Artifacts)
4. روی تگ‌ها (`v1.0.0` و...) انتشار در **Releases**

### تنظیم امضای Release (اختیاری ولی توصیه‌شده)

اگر Secrets تنظیم نشود، بیلد با debug keystore موقت انجام می‌شود (فقط برای تست). کلید هر اجرای CI ممکن است متفاوت باشد؛ بنابراین نسخه‌های آزمایشی لزوماً روی نسخه قبلی نصب یا به‌روزرسانی نمی‌شوند. برای انتشار پایدار از کلید ثابت خودتان استفاده کنید. برای امضای واقعی:

```bash
# ۱) ساخت keystore (یک بار، روی سیستم خودتان)
keytool -genkeypair -v -keystore release.keystore -alias arena -keyalg RSA -keysize 2048 -validity 10000

# ۲) تبدیل به base64
base64 -w 0 release.keystore > keystore.b64   # macOS: base64 -i release.keystore | tr -d '\n' > keystore.b64
```

در GitHub: **Settings → Secrets and variables → Actions → New repository secret** و این ۴ secret را بسازید:

| Secret | مقدار |
|---|---|
| `KEYSTORE_BASE64` | محتوای `keystore.b64` |
| `KEYSTORE_PASSWORD` | رمز keystore |
| `KEY_ALIAS` | مثلاً `arena` |
| `KEY_PASSWORD` | رمز کلید |

فایل `release.keystore` را **هرگز** کامیت نکنید (در `.gitignore` هست).

### انتشار نسخه

```bash
git tag v1.0.0
git push origin v1.0.0
```

## 🛠 توسعه محلی

پیش‌نیاز: JDK 17 + Android SDK 34.

```bash
gradle assembleRelease   # یا ./gradlew assembleRelease
ls app/build/outputs/apk/release/
```

## 📁 ساختار

```
app/src/main/java/com/ramin/arenaweb/
  MainActivity.kt        # WebView + پاپ‌آپ + آپلود + آفلاین + Custom Tab
  RaminSplashView.kt     # انیمیشن Canvas «Ramin» (بدون Lottie)
  PreconnectHelper.kt    # DNS + TCP + HEAD به arena.ai در پس‌زمینه
  ArenaWebApp.kt         # Application — شروع preconnect
.github/workflows/build.yml  # بیلد ۵ APK + Release روی تگ
```

## 📄 لایسنس

MIT

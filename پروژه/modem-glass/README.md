<div dir="rtl">

<img src="docs/hero.svg" alt="DL2640" width="100%">

<p align="center">
  <img src="https://img.shields.io/badge/Kotlin-2.0-7C6BFF?style=flat-square" alt="Kotlin">
  <img src="https://img.shields.io/badge/Android-8%2B%20(minSdk%2026)-34D399?style=flat-square" alt="minSdk 26">
  <img src="https://img.shields.io/badge/APK-44.3%20MB%20universal-37B6FF?style=flat-square" alt="APK universal — approximately 44 MB">
  <img src="https://img.shields.io/badge/3D%20mesh-3%2C020%20vertices-FFB347?style=flat-square" alt="mesh">
</p>

<p align="center">
اپلیکیشن اندروید برای <b>مدیریت و نمایش سه‌بعدی مودم D-Link DSL-2640U/N</b><br>
طراحی <b>Liquid Glass</b>، چراغ‌های کهربایی زنده، ورود خودکار به پنل و ۳۷ قابلیت شبکه.
</p>

<p align="center">
  <a href="https://github.com/raminsangsefidi89-debug/Web.apk/releases/download/v1.6.0/ModemGlass-1.6.0-universal.apk"><img src="../../docs/btn-universal.svg" width="215" alt="دانلود"></a>
  <a href="https://github.com/raminsangsefidi89-debug/Web.apk/releases/download/v1.6.0/ModemGlass-1.6.0-arm64-v8a.apk"><img src="../../docs/btn-arm64.svg" width="215" alt="arm64"></a>
  <a href="https://github.com/raminsangsefidi89-debug/Web.apk/releases/download/v1.6.0/ModemGlass-1.6.0-armeabi-v7a.apk"><img src="../../docs/btn-arm32.svg" width="215" alt="arm32"></a>
</p>

<img src="../../docs/divider.svg" alt="" width="100%">

## 📸 صفحه‌های برنامه (رابط انگلیسی)

<table align="center">
<tr>
<td><img src="docs/screen-home.svg" width="180" alt="home"><br><sub>Home — live 3D model</sub></td>
<td><img src="docs/screen-connection.svg" width="180" alt="connection"><br><sub>Connection — Wi-Fi · DHCP</sub></td>
<td><img src="docs/screen-devices.svg" width="180" alt="devices"><br><sub>Connected devices</sub></td>
</tr>
<tr>
<td><img src="docs/screen-tools.svg" width="180" alt="tools"><br><sub>Network tools</sub></td>
<td><img src="docs/screen-router.svg" width="180" alt="panel"><br><sub>Modem panel</sub></td>
<td><img src="docs/screen-about.svg" width="180" alt="about"><br><sub>About the creator</sub></td>
</tr>
</table>

> پیش‌نمای طراحی، نه اسکرین‌شات دستگاه واقعی؛ چیدمان، فاصله‌ها، کارت‌ها، رنگ‌ها و متن‌ها از کد برنامه گرفته شده‌اند.
> تصویر مودم سه‌بعدی، رندر واقعی همان مش و همان موتور نورپردازی برنامه است (tools/render_model.py).

<img src="../../docs/divider.svg" alt="" width="100%">

## ✨ قابلیت‌ها

<img src="docs/features.svg" alt="قابلیت‌ها" width="100%">

| # | قابلیت | توضیح کوتاه |
|---|---|---|
| ۱ | نمای سه‌بعدی چرخان | مش واقعی مدل، رندر سخت‌افزاری با Canvas |
| ۲ | چراغ‌های زنده | Power / DSL / Internet / LAN1-4 / WLAN / Status |
| ۳ | چرخش و زوم | کشیدن انگشت، پینچ، دوبار لمس برای بازنشانی |
| ۴ | ورود خودکار | `POST /cgi-bin/webproc` با `obj-action=auth` |
| ۵ | ورود عمومی فرم | پیدا کردن فرم لاگین صفحهٔ اصلی و ارسال آن |
| ۶ | پنل داخل برنامه | WebView شیشه‌ای + تزریق جاوااسکریپت + Basic Auth |
| ۷ | فهرست دستگاه‌ها | خواندن جدول DHCP مودم |
| ۸ | اسکن شبکهٔ محلی | TCP sweep + جدول ARP |
| ۹ | تشخیص سازنده | OUI آفلاین از روی MAC |
| ۱۰ | اسکنر MAC با دوربین | OCR زندهٔ صفحه‌ها و کپی خودکار MAC در کلیپ‌بورد |
| ۱۱ | پینگ | زمان پاسخ هر دستگاه |
| ۱۲ | جستجوی DNS | رزولوشن نام دامنه |
| ۱۳ | اسکن پورت | پورت‌های باز دستگاه |
| ۱۴ | تست سرعت | دانلود / آپلود اینترنت |
| ۱۵ | اطلاعات شبکهٔ شما | IP، درگاه، زیرشبکه |
| ۱۶ | خط ADSL | سرعت سینک، SNR، تضعیف خط |
| ۱۷ | وضعیت مودم | Uptime، فریم‌ور، مدل |
| ۱۸ | QR وای‌فای | اشتراک مهمان بدون تایپ رمز |
| ۱۹ | هشدار دستگاه جدید | WorkManager، پس‌زمینه هر ۳۰ دقیقه |
| ۲۰ | کاشی تنظیمات سریع | باز کردن پنل از Quick Settings |
| ۲۱ | میان‌بر لانچر | Shortcut صفحهٔ اصلی |
| ۲۲ | ذخیرهٔ امن رمز | Android Keystore + AES-GCM، مانده روی گوشی |
| ۲۳ | رابط انگلیسی + انیمیشن | فونت Inter، شیشهٔ واقع‌نما، ورود نرم کارت‌ها و صفحه‌ها |
| ۲۴ | اکشن‌های خودکار پنل | کشف فرم‌های واقعی مودم و اجرای آن‌ها بدون مرورگر |
| ۲۵ | بکاپ واقعی | انتخاب فایل تا ۲۰ مگابایت، هش SHA-256، بازگردانی تنظیمات |
| ۲۶ | حالت تیرهٔ پنل | معکوس‌سازی رنگ و هیو روی صفحهٔ وب مودم |
| ۲۷ | امضای ثابت | APK امضاشده؛ داده‌ها بعد از آپدیت می‌مانند |
| ۲۸ | جزئیات واقعی اتصال | وای‌فای/VPN، سرعت لینک، سیگنال، فرکانس، کانال، DHCP و IP عمومی — از خود گوشی |
| ۲۹ | انتخاب یک‌بارهٔ مدل | پیش‌فرض D-Link DSL-2640U، ذخیرهٔ دائمی و تغییر از تنظیمات |
| ۳۰ | بدون داده = بدون ردیف | هر مقدار نامعلوم به‌کل حذف می‌شود؛ خط تیره هیچ‌جا دیده نمی‌شود |
| ۳۱ | انتخاب مودم از لیست وای‌فای | اسکن شبکه‌های اطراف، دکمهٔ تازه‌سازی و انتخاب — قابل تغییر در تنظیمات |
| ۳۲ | تاریخچهٔ خواندن MAC | هر MAC خوانده‌شده با دکمهٔ کپی جداگانه؛ بهترین گزینه طلایی می‌شود |
| ۳۳ | رمز وای‌فای + QR واقعی | خواندن کلید ذخیره‌شده (با روت) یا ورود دستی، سپس QR واقعی و قابل اسکن |
| ۳۴ | تلاش ۲۰ بارهٔ پنل | تا بیست بار لود دوباره تا صفحه بیاید، بدون قفل‌شدن برنامه |
| ۳۵ | اسکن سریع دستگاه‌ها | جاروی /۲۴ با ۴۸ اتصال هم‌زمان؛ لیست همیشه پر می‌شود |
| ۳۶ | ژرفای شبکه | امنیت وای‌فای، شبکه‌های اطراف، MAC درگاه و گوشی، MTU، تأخیر درگاه و DNS |
| ۳۷ | همیشه در پس‌زمینه | سرویس پیش‌زمینه با نوتیفیکیشن بی‌صدا هر ۶۰ ثانیه شبکه را می‌خواند، ورود/خروج دستگاه را خبر می‌دهد و پس از ری‌استارت برمی‌گردد |
| ۳۸ | موشن‌گرافیک مدل | لوپ سینمایی ۸ ثانیه‌ای (۹۶۰×۶۰۰، WebM) از همان مدل با بافت‌های واقعی، مدار دوربین نرم، بازتاب کف و درخشش چراغ‌ها؛ روی گوشی ضعیف خودکار جای مدل زنده را می‌گیرد |

<img src="../../docs/divider.svg" alt="" width="100%">

## 🧊 مدل سه‌بعدی

<img src="docs/3d-preview.png" alt="رندر مدل سه‌بعدی مودم" width="100%">

مدل دیگر دست‌ساز نیست: هستهٔ آن همان فایل **`tools/model/dlink-dsl-2640u.glb`** است
(مدل فوتورئال D-Link DSL-2640U با ۴۲٬۲۱۷ مثلث، ۹ متریال و UV کامل).

- `tools/make_textures.py` بافت‌های واقعی محصول را می‌سازد (پوستهٔ ABS سبز تیره با نویز،
  پنل بالایی با لوگوی برجستهٔ **D-Link**، نوار مرواریدی نشانگرها با چاپ Power · DSL · Internet ·
  LAN 1-4 · WLAN · Status و نقشهٔ نور چراغ‌ها) — چون بافت‌های داخل glTF خالی بودند.
- `tools/glb_to_assets.py` مش را می‌پزد: رنگ بافت‌ها در رأس‌ها ذخیره می‌شود (اپلیکیشن روی
  GPU ضعیف تکسچر نمی‌کشد)، مدل ۹ هزار مثلث ساده می‌شود و در قالب `MDL1` نوشته می‌شود.
- نتیجه: **۷٬۲۷۸ رأس / ۹٬۰۰۰ مثلث** در ~۲۹۷ کیلوبایت (`assets/modem_mesh.bin`)
- جای هر ۹ چراغ از خود مدل بیرون کشیده می‌شود (`tools/mesh_leds.json`) و در `Modem3DView`
  به‌کار می‌رود؛ چراغ‌ها دیگر اعداد دستی نیستند.
- `tools/make_motion.py` همان glTF را با تکسچر پیکسلی، نورپردازی استودیویی سه‌نوری،
  بازتاب کف شیشه‌ای، سایهٔ تماس و درخشش چراغ‌ها به لوپ WebM تبدیل می‌کند
  (مسیر دوربین از هارمونیک ساخته می‌شود تا ابتدا و انتهای لوپ یکسان باشد).
- رندر زنده در `Modem3DView`: `Canvas.drawVertices` + مرتب‌سازی نقاش (bucket sort) +
  rim light و درخشش شعاعی چراغ‌ها؛ فوکال از جعبهٔ چرخیده حساب می‌شود تا مدل همیشه کامل جا شود.
- کشیدن انگشت **در هر جای کارت** مدل را می‌چرخاند و پینچ بزرگ‌نمایی می‌کند.

## 🏗 معماری

<img src="docs/architecture.svg" alt="معماری" width="100%">

```
پروژه/modem-glass/
├── app/src/main/java/com/ramin/modemglass/
│   ├── MainActivity.kt          پوسته: پس‌زمینهٔ زنده + نوار ناوبری شیشه‌ای
│   ├── App.kt                   راه‌اندازی Prefs / Repo / پایش دوره‌ای
│   ├── ui/                      AuroraView، GlassDrawable، Modem3DView، Mesh، Widgets
│   ├── data/                    RouterApi، Html، NetScan، NetTools، SpeedTest،
│   │                            DeviceWatch، RouterTileService، Prefs، Repo
│   └── screens/                 خانه / دستگاه‌ها / ابزارها / پنل / درباره
├── app/src/main/assets/         modem_mesh.bin (مش پخته‌شده) + modem_motion.webm + poster
├── tools/model/dlink-dsl-2640u.glb   مدل مرجع فوتورئال (منبع حقیقت)
├── tools/glb_to_assets.py       تبدیل glTF به مش اپ (پخت رنگ، ساده‌سازی، چراغ‌ها)
├── tools/make_textures.py       ساخت بافت‌های واقعی محصول (پوسته، پنل، نوار چراغ‌ها)
├── tools/make_motion.py         رندر لوپ موشن‌گرافیک + پوستر
└── docs/                        تصاویر همین راهنما
```

<img src="../../docs/divider.svg" alt="" width="100%">

## 🔌 چطور به مودم وصل می‌شود؟

<img src="docs/login-flow.svg" alt="سه لایهٔ ورود" width="100%">

1. **ورود اختصاصی دی‌لینک** — `POST /cgi-bin/webproc` با فیلدهای
   `obj-action=auth`، `:username`، `:password` و کوکی `sessionid`.
2. **ورود عمومی فرم** — خواندن صفحهٔ اصلی، پیدا کردن فرم لاگین و ارسال آن
   (برای فریم‌ورهایی با ساختار متفاوت).
3. **پنل داخلی + جاوااسکریپت** — باز شدن `192.168.1.1` داخل برنامه و پر کردن خودکار فرم؛
   درخواست‌های `Basic Auth` هم خودکار پاسخ می‌گیرند.

اطلاعات (مدل، فریم‌ور، Uptime، سینک/SNR/تضعیف خط، SSID) از صفحهٔ اصلی و صفحه‌های
شناخته‌شدهٔ مودم خوانده و با الگوهای متنی تفسیر می‌شود؛ اگر صفحه‌ای پیدا نشد، فیلد «—» می‌ماند
و بقیهٔ برنامه کار می‌کند.

**اکشن‌های خودکار پنل:** برنامه بعد از ورود، صفحه‌ها و فرم‌های واقعی پنل را ایندکس می‌کند و
همان درخواستی را می‌فرستد که دکمه‌های خود مودم می‌فرستند؛ اگر فریم‌ور اجازه نداد،
همان MAC برای درج دستی نشان داده می‌شود.

<img src="../../docs/divider.svg" alt="" width="100%">

## 🔐 امنیت و حریم خصوصی

- رمز مودم با کلید سخت‌افزاری **AndroidKeystore** (AES/GCM) رمز می‌شود.
- هیچ سرور واسطی وجود ندارد؛ همهٔ ارتباط‌ها مستقیم با `192.168.1.1` در شبکهٔ محلی است.
- `usesCleartextTraffic` فقط برای HTTP سادهٔ خود مودم فعال است (مودم TLS ندارد).
- برنامه هیچ داده‌ای جمع‌آوری، ارسال یا تبلیغ نمی‌کند.

<img src="../../docs/divider.svg" alt="" width="100%">

## 🚀 نصب و ساخت

**نصب:** فایل `ModemGlass-1.6.0-arm64-v8a.apk` (سبک‌تر، برای گوشی‌های امروزی) یا `ModemGlass-1.6.0-universal.apk` را کامل دانلود و نصب کنید (اندروید ۸ و بالاتر).

> اگر هنگام نصب پیام **App not installed / package appears to be invalid** دیدید: ۱) نسخهٔ قبلی را حذف کنید (امضای نسخه‌های قدیمی‌تر متفاوت بوده)، ۲) مطمئن شوید فایل کامل دانلود شده (۱۴ یا ۴۴ مگابایت)، ۳) در تنظیمات، نصب از منابع نامشخص را برای مرورگر/فایل‌منیجر فعال کنید.
برای اطمینان از سالم بودن فایل، `SHA256SUMS.txt` را بررسی کنید:

```bash
sha256sum -c SHA256SUMS.txt
```

**ساخت از سورس** (برای استفادهٔ شخصی، مطابق مجوز):

```bash
cd پروژه/modem-glass
./gradlew assembleRelease     # خروجی در app/build/outputs/apk/release/
```

هر push روی `main` یا شاخه‌های `arena/*` به‌صورت خودکار بیلد می‌شود:
GitHub Actions → ۵ فایل APK (چهار ABI + universal) → ریلیز `modemglass-latest`.
با ساخت تگ `v*` ریلیز پایدار با همان فایل‌ها و `SHA256SUMS.txt` منتشر می‌شود.

امضا با Secrets انجام می‌شود: `KEYSTORE_BASE64`، `KEYSTORE_PASSWORD`، `KEY_ALIAS`، `KEY_PASSWORD`.

شمارهٔ نسخه از `app/build.gradle.kts` خوانده می‌شود.

### ریلیزهای منتشرشده

| تگ | فایل‌ها | وضعیت |
|---|---|---|
| `v1.6.0` | پنج APK + `SHA256SUMS.txt` + `BUILD.txt` | ✅ پایدار |
| `v1.5.0` | پنج APK + `SHA256SUMS.txt` + `BUILD.txt` | 🗄 آرشیو |
| `v1.4.0` | پنج APK + `SHA256SUMS.txt` + `BUILD.txt` | ✅ پایدار |
| `v1.3.0` | پنج APK + `SHA256SUMS.txt` + `BUILD.txt` | 🗄 آرشیو |
| `v1.2.0` | پنج APK + `SHA256SUMS.txt` + `BUILD.txt` | 🗄 آرشیو |
| `v1.1.0` | پنج APK + `SHA256SUMS.txt` + `BUILD.txt` | 🗄 آرشیو |
| `v1.0.0` | پنج APK + `SHA256SUMS.txt` + `BUILD.txt` | 🗄 آرشیو |
| `modemglass-latest` | بیلدهای خودکار + checksum | 🔄 آزمایشی |

<img src="../../docs/divider.svg" alt="" width="100%">

## ⚠️ محدودیت‌های صادقانه

- ساختار پنل مودم‌های قدیمی دی‌لینک بین فریم‌ورها متفاوت است؛ بعضی مقادیر ممکن است خوانده نشوند.
- «اکشن‌های خودکار پنل» به فرم‌های واقعی فریم‌ور وابسته است؛ اگر صفحه‌ای کشف نشود، همان صفحه در قاب شیشه‌ای باز می‌شود.
- تست سرعت به اینترنت نیاز دارد و در برخی شبکه‌ها محدود است.
- مودم روی HTTP ساده کار می‌کند و TLS ندارد.

<img src="../../docs/divider.svg" alt="" width="100%">

## 📚 منابعی که استفاده شد

- مستندات و راهنماهای DSL-2640U (فرم لاگین `/cgi-bin/webproc`، صفحهٔ DHCP Clients، پیام خطای رمز)
- مشخصات مدل: صفحهٔ محصول دیجی‌کالا (DKP-5287) + دیتاشیت دی‌لینک (۱۷۴×۱۱۹×۳۲ میلی‌متر، N150، ۴ پورت LAN)
- زبان طراحی شیشه‌ای: [tammo1007/ui-design-minimal](https://github.com/tammo1007/ui-design-minimal)،
  [shayann07/liquidglass](https://github.com/shayann07/liquidglass)،
  [mkj0kjay/vue-web-liquid-glass](https://github.com/mkj0kjay/vue-web-liquid-glass)
- الگوریتم‌ها: painter's algorithm با bucket sort، Blinn–Phong ساده، rim/fresnel، vertex clustering

<img src="../../docs/divider.svg" alt="" width="100%">

## 👤 سازنده

<p align="center">
<b>Ramin sangsefidi</b><br>
<sub>سازندهٔ برنامه</sub>
</p>

<img src="../../docs/divider.svg" alt="" width="100%">

## 📜 مجوز

استفاده، کپی و اشتراک **بدون تغییر** با ذکر **Ramin sangsefidi** مجاز است؛ انتشار نسخهٔ تغییر یافته یا اثر مشتق **ممنوع** است (CC BY-ND 4.0).
شرح کامل: [LICENSE](../../LICENSE) — قوانین مخزن: [AGENTS.md](../../AGENTS.md)

<p align="center">
<a href="https://github.com/raminsangsefidi89-debug/Web.apk/releases/tag/v1.4.0">📦 ریلیز نسخهٔ ۱.۴.۰</a> ·
<a href="../../README.md">🏠 صفحهٔ پروژه‌ها</a>
</p>

</div>

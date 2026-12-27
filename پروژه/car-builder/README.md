<div dir="rtl">

<img src="docs/hero.svg" alt="ماشین‌ساز ۳D — Car Builder" width="100%">

<p align="center">
  <img src="https://img.shields.io/badge/Godot-4.3-34D399?style=flat-square" alt="Godot 4.3">
  <img src="https://img.shields.io/badge/Three.js-r149-38BDF8?style=flat-square" alt="Three.js">
  <img src="https://img.shields.io/badge/Android-8%2B-FFB347?style=flat-square" alt="Android 8+">
  <img src="https://img.shields.io/badge/license-CC%20BY--ND%204.0-A78BFA?style=flat-square" alt="CC BY-ND 4.0">
</p>

<p align="center">
  <b>ماشین‌ساز ۳D (Car Builder)</b> بازی فارسی ساخت ماشین، شخصی‌سازی و رانندگی در اتاق اسباب‌بازی است.
  سورس این پروژه از تاریخچهٔ همان repository بازیابی شده و هر سه بخش <code>game/</code>، <code>godot/</code> و <code>android/</code> داخل این پوشه است.
</p>

<p align="center">
  <a href="https://github.com/raminsangsefidi89-debug/Web.apk/releases/download/godot-2.0.1/CarBuilder3D-2.0.1.apk"><img src="../../docs/btn-godot.svg" width="300" alt="دانلود نسخهٔ Godot"></a>
  <a href="https://github.com/raminsangsefidi89-debug/Web.apk/releases/download/game-1.4.0/CarBuilder3D-1.4.0.apk"><img src="../../docs/btn-car-builder.svg" width="300" alt="دانلود نسخهٔ وب"></a>
</p>

<img src="../../docs/divider.svg" alt="" width="100%">

## دو نسخهٔ بازی

| مسیر | فناوری | کاربرد |
|---|---|---|
| `game/` + `android/` | Three.js r149 + Android WebView | نسخهٔ وب/Android با گاراژ، HUD و کنترل لمسی |
| `godot/` | Godot 4.3 + GDScript | نسخهٔ بومی Android با رندر Mobile |
| مدل و فونت مشترک | ToyCar.glb + Vazirmatn | دارایی‌های هر دو نسخه با notice جداگانه |

## قابلیت‌ها

<img src="docs/features.svg" alt="قابلیت‌های Car Builder" width="100%">

| # | بخش | توضیح |
|---|---|---|
| ۱ | گاراژ سه‌بعدی | مشاهده و شخصی‌سازی خودرو |
| ۲ | رنگ بدنه | ده رنگ قابل انتخاب و اعمال زنده |
| ۳ | حالت بدنه | معمولی، اسپرت و آفرود |
| ۴ | چرخ و بال | اندازهٔ چرخ و بال عقب |
| ۵ | رانندگی | فیزیک، دوربین و پیست اتاق اسباب‌بازی |
| ۶ | دروازه و امتیاز | عبور از دروازه، دور کامل و مخروط |
| ۷ | کنترل | دکمه‌های لمسی، جهت‌نما و WASD |
| ۸ | رکورد | ذخیرهٔ محلی بدون سرور |
| ۹ | Splash | نام «رامین» و نشان «ساختهٔ رامین» |
| ۱۰ | دو خروجی | وب/Android و بومی Godot |

<img src="../../docs/divider.svg" alt="" width="100%">

## معماری و مسیر سورس

<img src="docs/architecture.svg" alt="معماری Car Builder" width="100%">

```text
پروژه/car-builder/
├── game/
│   ├── index.html             رابط RTL، گاراژ، HUD و splash
│   ├── main.js                موتور Three.js، فیزیک و رنگ‌آمیزی
│   ├── lib/                   Three.js و loaders (MIT)
│   ├── models/ToyCar.glb      مدل CC0
│   └── fonts/                 Vazirmatn (OFL)
├── android/                   پوستهٔ Android/WebView
│   └── app/build.gradle       assets از ../../game
└── godot/                     پروژهٔ بومی Godot 4.3
    ├── scripts/               کار، دنیا، UI و حالت‌های بازی
    ├── models/ToyCar.glb
    └── textures/              livery textures
```

## پیش‌نماهای طراحی

> این تصاویر **پیش‌نمای طراحی بر اساس HTML/GDScript** هستند، نه اسکرین‌شات دستگاه واقعی.
> UI واقعی در `game/index.html` و `godot/scripts/` حفظ شده و با افکت شیشه‌ای بازنویسی نشده است.

### گاراژ

<img src="docs/screen-garage.svg" alt="پیش‌نمای طراحی گاراژ" width="100%">

### رانندگی و HUD

<img src="docs/screen-drive.svg" alt="پیش‌نمای طراحی رانندگی" width="100%">

### Splash

<img src="docs/screen-splash.svg" alt="پیش‌نمای طراحی Splash" width="100%">

## آرشیو ریلیزها

| نسخه / تگ | مسیر | فایل موجود | وضعیت |
|---|---|---|---|
| ۲٫۰٫۱ — `godot-2.0.1` | Godot | `CarBuilder3D-2.0.1.apk` | پایدار |
| ۲٫۰٫۰ — `godot-2.0.0` | Godot | `CarBuilder3D-2.0.0.apk` | آرشیو |
| ۱٫۴٫۰ — `game-1.4.0` | وب/Android | `CarBuilder3D-1.4.0.apk` | آرشیو |
| ۱٫۳٫۰ — `game-1.3.0` | وب/Android | `CarBuilder3D-1.3.0.apk` | آرشیو |
| ۱٫۲٫۰ — `game-1.2.0` | وب/Android | `CarBuilder3D-1.2.0.apk` | آرشیو |
| ۱٫۱٫۰ — `game-1.1.0` | وب/Android | `CarBuilder3D-1.1.0.apk` | آرشیو |
| ۱٫۰٫۰ — `game-1.0.0` | وب/Android | `CarBuilder3D-1.0.0.apk` | آرشیو |

ریلیزهای قدیمی Assetهای خود را حفظ کرده‌اند؛ برخی از آن‌ها `SHA256SUMS.txt` ندارند. workflowهای جدید
[`car-builder-web.yml`](../../.github/workflows/car-builder-web.yml) و
[`car-builder-godot.yml`](../../.github/workflows/car-builder-godot.yml) برای ریلیزهای جدید checksum می‌سازند.

## ساخت

### وب/Android

```bash
cd پروژه/car-builder/android
./gradlew assembleRelease
# خروجی: app/build/outputs/apk/release/app-release.apk
```

مسیر `assets.srcDirs += ['../../game']` نسبت به پوشهٔ `android/app` به `پروژه/car-builder/game` اشاره دارد.

### Godot

Godot 4.3 و export templateهای Android لازم است. workflow رسمی [`car-builder-godot.yml`](../../.github/workflows/car-builder-godot.yml)
import، smoke test، export و انتشار تگ `godot-*` را انجام می‌دهد. بدون Godot/Android runtime در محیط محلی،
نتیجهٔ بیلد یا اجرای بازی ادعا نمی‌شود.

## مجوز و شخص ثالث

محتوای اصلی این پروژه تحت **CC BY-ND 4.0** است: استفاده و اشتراک بدون تغییر با ذکر **Ramin sangsefidi** مجاز است؛
انتشار نسخهٔ تغییر یافته یا اثر مشتق ممنوع است. Three.js (MIT)، Toy Car (CC0)، Vazirmatn (OFL) و Godot
مجوزهای جداگانه دارند.

- [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md)
- [LICENSE](../../LICENSE)
- [AGENTS.md](../../AGENTS.md)
- [شاخص مجوزهای مخزن](../../THIRD-PARTY-NOTICES.md)

**Ramin sangsefidi**

مخزن: <https://github.com/raminsangsefidi89-debug/Web.apk>

</div>

# ADB Clipboard Sync — نسخه 1.5.0

کاندید محلی Windows x64 با Emerald Neon و Liquid Glass؛ GitHub release هنوز منتشر نشده و validation روی Windows/android واقعی باقی مانده است.

## اصلاح‌های این build

- نوتیف کلیپ‌بورد با پایهٔ تیرهٔ قطعی و fallback بدون پس‌زمینهٔ سفید.
- اندازهٔ نوتیف بر اساس متن و metrics فونت واقعی تنظیم می‌شود و متن طولانی با ellipsis محدود می‌شود.
- ظهور و ناپدیدشدن نوتیف با fade نرم و cached layered bitmap انجام می‌شود؛ capture در هر فریم تکرار نمی‌شود.
- فونت Segoe UI Variable با fallback سازگار، حذف حاشیهٔ داخلی خط مانند از نوتیف و حذف stroke میانی highlight دکمه‌ها.
- نقاشی explicit dark برای پنجره، دیالوگ‌ها، دکمه‌ها و لیست‌های owner-drawn.
- آیکون ICO چنداندازه با حاشیهٔ شفاف به‌جای matte سفید.
- بستن پنجره به tray minimize می‌شود؛ discovery و sync دوطرفه در پس‌زمینه ادامه دارد و راست‌کلیک tray → Exit خروج deliberate است.
- installer برای آپگرید از پیام خروج اختصاصی استفاده می‌کند.

## فایل‌ها

- `ADB Clipboard Sync Installer.exe`: نصب تازه و آپگرید پرکاربر
- `ADB-Clipboard-Sync-Windows-x64.zip`: نسخهٔ قابل حمل
- `ADB-Clipboard-Sync.exe`: اجرای standalone
- `SHA256SUMS.txt`: checksum سه فایل بالا

راهنمای کامل و تصاویر: https://github.com/raminsangsefidi89-debug/Web.apk/blob/main/پروژه/adb-clip-sync/README.md

سازنده: Ramin sangsefidi
مجوز محتوای اصلی: CC BY-ND 4.0 — استفاده و اشتراک بدون تغییر با ذکر منبع مجاز؛ انتشار نسخهٔ تغییر یافته یا اثر مشتق ممنوع است.
مجوزهای شخص ثالث در NOTICE و فایل‌های *-LICENSE.txt باقی می‌مانند.

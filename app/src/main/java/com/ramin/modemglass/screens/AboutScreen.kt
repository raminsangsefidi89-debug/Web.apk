package com.ramin.modemglass.screens

import android.content.Context
import android.graphics.BitmapFactory
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import com.ramin.modemglass.R
import com.ramin.modemglass.ui.AvatarView
import com.ramin.modemglass.ui.Palette
import com.ramin.modemglass.ui.Screen
import com.ramin.modemglass.ui.dp
import com.ramin.modemglass.ui.glassCard
import com.ramin.modemglass.ui.hairline
import com.ramin.modemglass.ui.hspace
import com.ramin.modemglass.ui.icon
import com.ramin.modemglass.ui.keyValueRow
import com.ramin.modemglass.ui.label
import com.ramin.modemglass.ui.row
import com.ramin.modemglass.ui.sectionHeader
import com.ramin.modemglass.ui.vspace

/** درباره‌ی برنامه، سازنده و مشخصات مدل مودم */
class AboutScreen(context: Context) : Screen(context) {

    init {
        build()
    }

    private fun build() {
        // ---------------- کارت سازنده
        val creator = LinearLayout(context)
        creator.orientation = LinearLayout.VERTICAL
        creator.gravity = Gravity.CENTER_HORIZONTAL
        creator.background = com.ramin.modemglass.ui.GlassDrawable(context, 30f, Palette.AMBER)
        creator.setPadding(context.dp(18f), context.dp(22f), context.dp(18f), context.dp(22f))
        creator.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        )

        val face = BitmapFactory.decodeResource(context.resources, R.drawable.creator_face)
        val avatar = AvatarView(context, face)
        val avLp = LinearLayout.LayoutParams(context.dp(132f), context.dp(132f))
        avatar.layoutParams = avLp
        creator.addView(avatar)
        creator.addView(vspace(14))

        val name = label("رامین سنگ سفیدی", 21f, Palette.INK, true, Gravity.CENTER)
        creator.addView(name)
        creator.addView(vspace(6))
        creator.addView(label("سازنده‌ی برنامه", 12f, Palette.AMBER, true, Gravity.CENTER))
        creator.addView(vspace(10))
        creator.addView(
            label(
                "این برنامه یک پروژه‌ی شخصی برای مدیریت و نمایش گرافیکی مودم D-Link DSL-2640U است؛ " +
                    "با طراحی شیشه‌ای، نمای سه‌بعدی چرخان و ابزارهای شبکه.",
                11.5f, Palette.INK2, false, Gravity.CENTER
            )
        )
        creator.addView(vspace(6))
        content.addView(creator)
        content.addView(vspace(16))

        // ---------------- مشخصات مودم
        content.addView(sectionHeader("مشخصات مودم"))
        val specs = glassCard(24f, 14f, Palette.ACCENT)
        val specRows = listOf(
            "نام کامل" to "مودم روتر ADSL2+ دی-لینک مدل DSL-2640U/N",
            "نام انگلیسی" to "D-Link DSL-2640U/N Wireless N150 ADSL2+ Router",
            "نوع دستگاه" to "مودم روتر ADSL",
            "پورت‌ها" to "۱× RJ-11 (خط تلفن) — ۴× RJ-45 (LAN)",
            "استانداردها" to "ADSL / ADSL2 / ADSL2+",
            "باند فرکانسی" to "۲.۴ گیگاهرتز",
            "رده سرعت بی‌سیم" to "N150",
            "حالت‌های کاری" to "Router / Bridge",
            "آنتن" to "۱ عدد (غیرقابل جداشدن)",
            "ابعاد" to "۱۷۴ × ۱۱۹ × ۳۲ میلی‌متر",
            "آدرس پیش‌فرض" to "http://192.168.1.1",
            "کاربر / رمز پیش‌فرض" to "admin / admin",
            "SSID پیش‌فرض" to "DSL-2640U"
        )
        var first = true
        for ((k, v) in specRows) {
            if (!first) specs.addView(hairline(context))
            first = false
            specs.addView(keyValueRow(k, v))
        }
        content.addView(specs)
        content.addView(vspace(16))

        // ---------------- قابلیت‌ها
        content.addView(sectionHeader("۲۳ قابلیت برنامه"))
        val feats = glassCard(24f, 14f, Palette.ACCENT_2)
        val list = listOf(
            "نمای سه‌بعدی چرخان مودم با چراغ‌های کهربایی زنده",
            "چرخش با کشیدن انگشت، پینچ برای زوم و چرخش خودکار",
            "ورود خودکار به پنل مودم (admin/admin یا رمز ذخیره‌شده)",
            "باز کردن 192.168.1.1 داخل قاب شیشه‌ای همین برنامه",
            "پر کردن خودکار فرم لاگین مودم و پشتیبانی از Basic Auth",
            "فهرست دستگاه‌های متصل از پنل مودم (جدول DHCP)",
            "اسکن کامل شبکه‌ی محلی با ping/TCP sweep",
            "خواندن جدول ARP برای پیدا کردن MAC دستگاه‌ها",
            "تشخیص سازنده‌ی هر دستگاه از روی MAC (OUI)",
            "قطع/بلاک کردن دستگاه با فیلتر MAC مودم",
            "راهنمای گام‌به‌گام وقتی مودم اجازه‌ی بلاک مستقیم نمی‌دهد",
            "پینگ، جستجوی DNS و اسکن پورت هر دستگاه",
            "تست سرعت دانلود و آپلود اینترنت",
            "نمایش IP، درگاه و زیرشبکه‌ی شما",
            "اطلاعات خط ADSL: سرعت سینک، SNR و تضعیف خط",
            "زمان کارکرد (Uptime) و وضعیت اتصال مودم",
            "اطلاعات فریم‌ور و مدل مودم",
            "اشتراک وای‌فای با QR (مهمان بدون تایپ رمز)",
            "هشدار ورود دستگاه جدید به شبکه در پس‌زمینه",
            "کاشی تنظیمات سریع برای باز کردن پنل مودم",
            "میان‌برهای صفحه‌ی اصلی برای باز کردن پنل مودم",
            "ذخیره‌ی امن رمز مودم با Android Keystore (AES-GCM)",
            "رابط فارسی راست‌به‌چپ با طراحی شیشه‌ای و انیمیشن زنده"
        )
        for (f in list) {
            val r = row { }
            r.setPadding(0, context.dp(6f), 0, context.dp(6f))
            r.addView(icon(R.drawable.ic_check, 14f, Palette.GREEN))
            r.addView(hspace(8))
            val t = label(f, 11.5f, Palette.INK2, false, Gravity.START)
            t.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            r.addView(t)
            feats.addView(r)
        }
        content.addView(feats)
        content.addView(vspace(16))

        // ---------------- نسخه
        val foot = glassCard(22f, 14f, 0)
        foot.addView(keyValueRow("نسخه‌ی برنامه", "۱٫۰٫۰"))
        foot.addView(hairline(context))
        foot.addView(keyValueRow("سازنده", "رامین سنگ سفیدی"))
        foot.addView(hairline(context))
        foot.addView(keyValueRow("زبان", "Kotlin — سبک و سریع"))
        content.addView(foot)
        content.addView(vspace(8))
        content.addView(
            label(
                "مدل سه‌بعدی مودم از فایل GLB پروژه استخراج و برای موبایل بهینه شده است.",
                10f, Palette.INK3, false, Gravity.CENTER
            )
        )
    }

    private fun TextView.wide(): TextView {
        this.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        return this
    }
}

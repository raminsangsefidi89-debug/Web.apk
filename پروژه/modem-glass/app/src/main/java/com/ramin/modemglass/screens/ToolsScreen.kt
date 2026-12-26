package com.ramin.modemglass.screens

import android.content.Context
import android.graphics.Bitmap
import android.view.Gravity
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.ramin.modemglass.R
import com.ramin.modemglass.data.NetScan
import com.ramin.modemglass.data.NetTools
import com.ramin.modemglass.data.Prefs
import com.ramin.modemglass.data.SpeedTest
import com.ramin.modemglass.ui.Palette
import com.ramin.modemglass.ui.dp
import com.ramin.modemglass.ui.ProgressLineView
import com.ramin.modemglass.ui.Screen
import com.ramin.modemglass.ui.button
import com.ramin.modemglass.ui.fullButton
import com.ramin.modemglass.ui.glassCard
import com.ramin.modemglass.ui.hairline
import com.ramin.modemglass.ui.hspace
import com.ramin.modemglass.ui.keyValueRow
import com.ramin.modemglass.ui.label
import com.ramin.modemglass.ui.progressLine
import com.ramin.modemglass.ui.qr
import com.ramin.modemglass.ui.row
import com.ramin.modemglass.ui.sectionHeader
import com.ramin.modemglass.ui.textInput
import com.ramin.modemglass.ui.vspace

class ToolsScreen(context: Context) : Screen(context) {

    private lateinit var downValue: TextView
    private lateinit var upValue: TextView
    private lateinit var speedProgress: ProgressLineView
    private lateinit var speedStatus: TextView

    init {
        build()
    }

    private fun build() {
        content.addView(label("ابزارهای شبکه", 22f, Palette.INK, true, Gravity.START))
        content.addView(vspace(12))

        // ---------------- تست سرعت
        content.addView(sectionHeader("تست سرعت اینترنت"))
        val speed = glassCard(26f, 16f, Palette.GREEN)
        val nums = row { }
        val dCol = LinearLayout(context)
        dCol.orientation = LinearLayout.VERTICAL
        dCol.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        dCol.addView(label("دانلود", 11.5f, Palette.INK2, false, Gravity.START))
        downValue = label("—", 26f, Palette.INK, true, Gravity.START)
        dCol.addView(downValue)
        dCol.addView(label("Mbps", 10.5f, Palette.INK3, false, Gravity.START))
        nums.addView(dCol)
        val uCol = LinearLayout(context)
        uCol.orientation = LinearLayout.VERTICAL
        uCol.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        uCol.addView(label("آپلود", 11.5f, Palette.INK2, false, Gravity.START))
        upValue = label("—", 26f, Palette.INK, true, Gravity.START)
        uCol.addView(upValue)
        uCol.addView(label("Mbps", 10.5f, Palette.INK3, false, Gravity.START))
        nums.addView(uCol)
        speed.addView(nums)
        speed.addView(vspace(10))
        speedProgress = progressLine(0f, Palette.GREEN)
        speedProgress.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, context.dp(5f))
        speed.addView(speedProgress)
        speed.addView(vspace(8))
        speedStatus = label("برای شروع، دکمه را بزنید", 11f, Palette.INK2, false, Gravity.START)
        speed.addView(speedStatus)
        speed.addView(vspace(10))
        speed.addView(
            fullButton("شروع تست سرعت", R.drawable.ic_speed, true) { runSpeedTest() }
        )
        content.addView(speed)
        content.addView(vspace(14))

        // ---------------- اطلاعات شبکه
        content.addView(sectionHeader("شبکه‌ی شما"))
        val netCard = glassCard(24f, 14f, Palette.ACCENT)
        val net = NetScan.currentNet(context)
        netCard.addView(keyValueRow("IP دستگاه شما", net?.self ?: "—"))
        netCard.addView(hairline())
        netCard.addView(keyValueRow("درگاه (Gateway)", net?.gateway ?: "—"))
        netCard.addView(hairline())
        netCard.addView(keyValueRow("زیرشبکه", (net?.base ?: "—") + ".0/24"))
        netCard.addView(hairline())
        netCard.addView(keyValueRow("آدرس پنل مودم", Prefs.routerUrl))
        content.addView(netCard)
        content.addView(vspace(14))

        // ---------------- پینگ
        content.addView(sectionHeader("پینگ و ابزار عیب‌یابی"))
        val pingCard = glassCard(24f, 14f, Palette.AMBER)
        val pingInput = textInput("آدرس یا نام میزبان", Prefs.routerUrl.replace("http://", "").replace("/", ""))
        pingCard.addView(pingInput)
        pingCard.addView(vspace(8))
        val pingOut = label("", 11f, Palette.INK2, false, Gravity.START)
        pingCard.addView(
            fullButton("پینگ", R.drawable.ic_ping, false) {
                val host = pingInput.text.toString().trim().ifEmpty { "192.168.1.1" }
                launchJob {
                    pingOut.text = "در حال پینگ $host …"
                    val r = io { NetTools.ping(host, 4) }
                    pingOut.text = "${r.received}/${r.sent} پاسخ • میانگین ${"%.1f".format(r.avgMs)} ms\n" +
                        r.output.take(400)
                }
            }
        )
        pingCard.addView(vspace(6))
        pingCard.addView(pingOut)
        content.addView(pingCard)
        content.addView(vspace(10))

        // ---------------- DNS
        val dnsCard = glassCard(24f, 14f, Palette.ACCENT_2)
        val dnsInput = textInput("نام دامنه (مثلاً google.com)", "google.com")
        dnsCard.addView(label("جستجوی DNS", 13f, Palette.INK, true, Gravity.START))
        dnsCard.addView(vspace(8))
        dnsCard.addView(dnsInput)
        dnsCard.addView(vspace(8))
        val dnsOut = label("", 11f, Palette.INK2, false, Gravity.START)
        dnsCard.addView(
            fullButton("جستجو", R.drawable.ic_globe, false) {
                val host = dnsInput.text.toString().trim()
                launchJob {
                    dnsOut.text = "در حال جستجو…"
                    val list = io { NetTools.dnsLookup(host) }
                    dnsOut.text = if (list.isEmpty()) "پاسخی پیدا نشد" else list.joinToString("\n")
                }
            }
        )
        dnsCard.addView(vspace(6))
        dnsCard.addView(dnsOut)
        content.addView(dnsCard)
        content.addView(vspace(10))

        // ---------------- اسکن پورت
        val portCard = glassCard(24f, 14f, Palette.ACCENT)
        portCard.addView(label("اسکن پورت یک دستگاه", 13f, Palette.INK, true, Gravity.START))
        portCard.addView(vspace(8))
        val portInput = textInput("IP دستگاه", NetScan.currentNet(context)?.gateway ?: "192.168.1.1")
        portCard.addView(portInput)
        portCard.addView(vspace(8))
        val portOut = label("", 11f, Palette.INK2, false, Gravity.START)
        portCard.addView(
            fullButton("اسکن پورت‌های رایج", R.drawable.ic_scan, false) {
                val host = portInput.text.toString().trim()
                launchJob {
                    portOut.text = "در حال اسکن…"
                    val r = io { NetTools.portScan(host) }
                    portOut.text = if (r.open.isEmpty()) "پورتی باز نبود (${r.tried} پورت بررسی شد)"
                    else "باز: " + r.open.joinToString(", ")
                }
            }
        )
        portCard.addView(vspace(6))
        portCard.addView(portOut)
        content.addView(portCard)
        content.addView(vspace(14))

        // ---------------- وای‌فای و QR
        content.addView(sectionHeader("اشتراک وای‌فای با QR"))
        val wifiCard = glassCard(24f, 14f, Palette.AMBER)
        val ssidInput = textInput("نام وای‌فای (SSID)", Prefs.wifiSsid)
        val passInput = textInput("رمز وای‌فای", Prefs.wifiPass, password = true)
        wifiCard.addView(ssidInput)
        wifiCard.addView(vspace(8))
        wifiCard.addView(passInput)
        wifiCard.addView(vspace(10))
        val qrBox = LinearLayout(context)
        qrBox.orientation = LinearLayout.VERTICAL
        qrBox.gravity = Gravity.CENTER_HORIZONTAL
        wifiCard.addView(qrBox)
        wifiCard.addView(vspace(8))
        wifiCard.addView(
            fullButton("ساختن QR و ذخیره", R.drawable.ic_qr, false) {
                val ssid = ssidInput.text.toString().trim()
                val pass = passInput.text.toString()
                if (ssid.isEmpty()) {
                    toast("نام وای‌فای را وارد کنید")
                } else {
                    Prefs.wifiSsid = ssid
                    Prefs.wifiPass = pass
                    qrBox.removeAllViews()
                    val payload = "WIFI:T:${if (pass.isEmpty()) "nopass" else "WPA"};S:$ssid;P:$pass;;"
                    val bmp: Bitmap? = context.qr(payload, 520)
                    if (bmp != null) {
                        val iv = ImageView(context)
                        iv.setImageBitmap(bmp)
                        iv.setBackgroundColor(0xFFFFFFFF.toInt())
                        iv.setPadding(context.dp(10f), context.dp(10f), context.dp(10f), context.dp(10f))
                        iv.layoutParams = LinearLayout.LayoutParams(context.dp(190f), context.dp(190f))
                        qrBox.addView(iv)
                        qrBox.addView(vspace(6))
                        qrBox.addView(
                            label("با دوربین گوشی مهمان اسکن کنید", 10.5f, Palette.INK3, false, Gravity.CENTER)
                        )
                    } else {
                        toast("ساخت QR ممکن نشد")
                    }
                }
            }
        )
        content.addView(wifiCard)
    }

    private fun runSpeedTest() {
        launchJob {
            downValue.text = "…"
            upValue.text = "…"
            speedStatus.text = "در حال اندازه‌گیری دانلود…"
            speedProgress.setProgress(0.1f)
            val (down, err1) = SpeedTest.download { mbps ->
                downValue.text = "%.1f".format(mbps)
            }
            speedProgress.setProgress(0.55f)
            speedStatus.text = "در حال اندازه‌گیری آپلود…"
            val (up, err2) = SpeedTest.upload { mbps ->
                upValue.text = "%.1f".format(mbps)
            }
            speedProgress.setProgress(1f)
            downValue.text = if (down > 0) "%.1f".format(down) else "—"
            upValue.text = if (up > 0) "%.1f".format(up) else "—"
            speedStatus.text = when {
                down > 0 || up > 0 -> "اندازه‌گیری کامل شد"
                err1.isNotEmpty() -> "خطا: $err1"
                else -> if (err2.isNotEmpty()) "خطا: $err2" else "نتیجه‌ای به دست نیامد"
            }
        }
    }
}

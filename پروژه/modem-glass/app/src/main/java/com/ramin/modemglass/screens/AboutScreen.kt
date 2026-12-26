package com.ramin.modemglass.screens

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import com.ramin.modemglass.BuildConfig
import com.ramin.modemglass.R
import com.ramin.modemglass.ui.AvatarView
import com.ramin.modemglass.ui.GlassDrawable
import com.ramin.modemglass.ui.Palette
import com.ramin.modemglass.ui.Screen
import com.ramin.modemglass.ui.animateIn
import com.ramin.modemglass.ui.column
import com.ramin.modemglass.ui.dp
import com.ramin.modemglass.ui.fullButton
import com.ramin.modemglass.ui.glassCard
import com.ramin.modemglass.ui.hairline
import com.ramin.modemglass.ui.keyValueRow
import com.ramin.modemglass.ui.label
import com.ramin.modemglass.ui.pageHeader
import com.ramin.modemglass.ui.row
import com.ramin.modemglass.ui.sectionHeader
import com.ramin.modemglass.ui.typeBold
import com.ramin.modemglass.ui.vspace

class AboutScreen(context: Context) : Screen(context) {

    init {
        build()
    }

    private fun build() {
        content.addView(pageHeader("About", "Modem Glass · ${BuildConfig.VERSION_NAME}"))
        content.addView(vspace(16))

        content.addView(creatorCard())
        content.addView(vspace(18))

        content.addView(sectionHeader("Modem"))
        content.addView(vspace(9))
        val modem = glassCard(radiusDp = 24f, padDp = 15f, accent = Palette.ACCENT)
        val rows = listOf(
            "Model" to com.ramin.modemglass.data.Prefs.modemModel.ifEmpty { "D-Link DSL-2640U" },
            "Type" to "ADSL2+ wireless router",
            "WAN" to "ADSL2 / ADSL2+ (Annex A)",
            "LAN" to "4 × 10/100 Ethernet ports",
            "Wireless" to "802.11b/g/n, 2.4 GHz, WPS button",
            "Firewall" to "NAT, SPI firewall, MAC filtering",
            "Services" to "DHCP server, Parental Control, QoS",
            "Default address" to "192.168.1.1 · admin / admin"
        )
        rows.forEachIndexed { i, (k, v) ->
            modem.addView(keyValueRow(k, v))
            if (i < rows.size - 1) {
                modem.addView(vspace(9))
                modem.addView(hairline())
                modem.addView(vspace(9))
            }
        }
        content.addView(modem)
        content.addView(vspace(18))

        content.addView(sectionHeader("Privacy & storage"))
        content.addView(vspace(9))
        val privacy = glassCard(radiusDp = 24f, padDp = 15f, accent = Palette.GREEN)
        listOf(
            "All credentials stay on this phone.",
            "Passwords are encrypted with an AES key held by the Android Keystore.",
            "Backups are real files in the app's private storage; nothing is uploaded.",
            "Camera frames are processed on-device and never stored."
        ).forEachIndexed { i, line ->
            privacy.addView(label("•  $line", 11.5f, Palette.INK2))
            if (i < 3) privacy.addView(vspace(7))
        }
        content.addView(privacy)
        content.addView(vspace(18))

        content.addView(sectionHeader("License"))
        content.addView(vspace(9))
        val license = glassCard(radiusDp = 24f, padDp = 15f, accent = Palette.AMBER)
        license.addView(label(
            "Use only, without modification. Copying, redistributing or publishing modified " +
                "versions is not permitted.",
            11.5f, Palette.INK2
        ))
        license.addView(vspace(10))
        license.addView(fullButton("Open the license on GitHub", R.drawable.ic_globe, accent = false) {
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(
                    "https://github.com/raminsangsefidi89-debug/Web.apk/blob/main/LICENSE"
                )))
            } catch (_: Throwable) {
                toast("No browser available")
            }
        })
        content.addView(license)
        content.addView(vspace(20))

        content.addView(label("Modem Glass v${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})",
            10.5f, Palette.INK3, gravity = Gravity.CENTER_HORIZONTAL))
        content.addView(vspace(24))

        content.children().forEachIndexed { i, v -> v.animateIn(delay = 55L * i.coerceAtMost(7), offsetDp = 12f) }
    }

    private fun creatorCard(): LinearLayout {
        val card = glassCard(radiusDp = 28f, padDp = 20f, accent = Palette.ACCENT)
        val badge = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        val avatar = AvatarView(context, face())
        badge.addView(avatar, LinearLayout.LayoutParams(dp(148f), dp(148f)))
        card.addView(badge, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        card.addView(vspace(14))

        val name = label("Ramin Sangsefidi", 19f, Palette.INK, gravity = Gravity.CENTER_HORIZONTAL)
        name.typeface = typeBold()
        card.addView(name, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        card.addView(vspace(6))
        card.addView(
            label("Designer & developer", 12f, Palette.INK2, gravity = Gravity.CENTER_HORIZONTAL),
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        return card
    }

    private fun face(): Bitmap? = try {
        BitmapFactory.decodeResource(context.resources, R.drawable.creator_face)
    } catch (_: Throwable) {
        null
    }

    private fun LinearLayout.children(): List<View> = (0 until childCount).map { getChildAt(it) }
}

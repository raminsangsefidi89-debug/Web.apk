package com.ramin.modemglass.screens

import android.net.Uri
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import com.ramin.modemglass.R
import com.ramin.modemglass.data.BackupEntry
import com.ramin.modemglass.data.Backups
import com.ramin.modemglass.ui.GlassDrawable
import com.ramin.modemglass.ui.Palette
import com.ramin.modemglass.ui.Sheets
import com.ramin.modemglass.ui.column
import com.ramin.modemglass.ui.dp
import com.ramin.modemglass.ui.fullButton
import com.ramin.modemglass.ui.glassCard
import com.ramin.modemglass.ui.hairline
import com.ramin.modemglass.ui.hspace
import com.ramin.modemglass.ui.iconCircle
import com.ramin.modemglass.ui.label
import com.ramin.modemglass.ui.row
import com.ramin.modemglass.ui.sectionHeader
import com.ramin.modemglass.ui.typeBold
import com.ramin.modemglass.ui.vspace
import kotlinx.coroutines.launch

/**
 * Backup centre. Backups here are real files:
 *   • settings snapshots written as JSON inside the app's private storage,
 *   • files the user picks from the device, copied and hashed (hard limit 20 MB).
 */
class BackupActivity : GlassActivity() {

    private lateinit var listHost: LinearLayout
    private lateinit var status: TextView
    private var pendingExport: BackupEntry? = null

    private val createFile = registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val entry = pendingExport
        if (uri != null && entry != null) exportTo(entry, uri)
    }

    override fun title(): String = "بکاپ و بازگردانی"
    override fun subtitle(): String = "فایل واقعی · دریافت خودکار از پنل مودم"

    override fun build() {
        content.removeAllViews()
        content.addView(label(
            "هر بکاپ یک فایل واقعی روی همین گوشی است: هم اسنپ‌شات تنظیمات، هم فایل پشتیبانی که " +
                "از پنل مودم دانلود می‌شود — با اثر انگشت SHA-256.",
            11.5f, Palette.INK2
        ))
        content.addView(vspace(14))

        content.addView(fullButton("ساخت بکاپ تنظیمات (JSON)", R.drawable.ic_check) {
            snapshot("manual")
        })
        content.addView(vspace(10))
        content.addView(fullButton("دریافت فایل بکاپ از پنل مودم", R.drawable.ic_router) { pullFromPanel() })
        content.addView(vspace(8))
        content.addView(label(
            "بکاپ فقط از خودِ مودم می‌آید: هر فایلی که در صفحهٔ پنل «در بیاید» (دانلود شود) — " +
                "مثل config.xml یا فایل پشتیبان سیستم — همان لحظه همین‌جا ذخیره می‌شود. " +
                "انتخاب فایل از گوشی حذف شده است.",
            10.5f, Palette.INK3
        ))
        content.addView(vspace(12))

        status = label("", 11f, Palette.GREEN)
        content.addView(status)
        content.addView(vspace(16))

        content.addView(sectionHeader("Stored backups"))
        content.addView(vspace(9))
        listHost = column { }
        content.addView(listHost)
        content.addView(vspace(20))
        uiScope.launch {
            com.ramin.modemglass.data.Backups.changed.collect { refreshList() }
        }
        refreshList()
    }

    private fun setStatus(text: String, color: Int = Palette.GREEN) {
        if (!::status.isInitialized) return
        status.text = text
        status.setTextColor(color)
    }

    private fun refreshList() {
        listHost.removeAllViews()
        val entries = Backups.list(this)
        if (entries.isEmpty()) {
            val empty = glassCard(radiusDp = 22f, padDp = 16f)
            empty.addView(label("No backup yet.", 12f, Palette.INK2))
            listHost.addView(empty)
            return
        }
        entries.forEachIndexed { i, e ->
            listHost.addView(entryCard(e))
            if (i < entries.size - 1) listHost.addView(vspace(9))
        }
        setStatus("${entries.size} backups · ${Backups.totalSize(this) / 1024} KB in total")
    }

    private fun entryCard(e: BackupEntry): LinearLayout {
        val accent = when (e.kind) {
            "settings" -> Palette.ACCENT
            "router" -> Palette.GREEN
            else -> Palette.ACCENT_2
        }
        val card = glassCard(radiusDp = 20f, padDp = 14f, accent = accent)
        card.addView(row {
            addView(iconCircle(
                when (e.kind) {
                    "settings" -> R.drawable.ic_settings
                    "router" -> R.drawable.ic_router
                    else -> R.drawable.ic_copy
                },
                36f, accent, accent
            ))
            addView(hspace(12))
            addView(column {
                addView(label(e.name, 12.5f, Palette.INK, medium = true))
                addView(vspace(4))
                addView(label("${e.prettyDate} · ${e.prettySize} · ${e.sha.take(12)}…", 10.5f, Palette.INK2))
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        })
        card.addView(vspace(10))
        card.addView(row {
            addView(fullButton("Restore", R.drawable.ic_refresh, accent = true) { restore(e) },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(hspace(8))
            addView(fullButton("Save copy", R.drawable.ic_share, accent = false) { export(e) },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(hspace(8))
            addView(fullButton("Delete", R.drawable.ic_close, accent = false) { confirmDelete(e) },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        })
        return card
    }

    /**
     * تلاش مستقیم: همان درخواستی که دکمهٔ Backup پنل می‌فرستد (‎/cgi-bin/webproc‎) و
     * اگر جواب باینری/attachment داشت، همان فایل بکاپ ذخیره می‌شود.
     */
    private fun pullFromPanel() {
        uiScope.launch {
            setStatus("در حال گرفتن بکاپ از پنل مودم…", Palette.INK2)
            val entry = com.ramin.modemglass.data.RouterApi.backupConfig(this@BackupActivity)
            refreshList()
            if (entry != null) {
                setStatus("بکاپ ذخیره شد: ${entry.name} (${entry.prettySize})")
            } else {
                setStatus(
                    "پنل فایلی برنگرداند. در صفحهٔ «پنل» دکمهٔ Backup مودم را بزن؛ فایل خودکار همین‌جا ذخیره می‌شود.",
                    Palette.AMBER
                )
            }
        }
    }

    private fun snapshot(reason: String) {
        uiScope.launch {
            try {
                val entry = Backups.snapshot(this@BackupActivity, reason)
                refreshList()
                setStatus("Saved ${entry.name} (${entry.prettySize})")
            } catch (t: Throwable) {
                setStatus("Backup failed: ${t.message}", Palette.RED)
            }
        }
    }

    private fun importFile(uri: Uri) {
        uiScope.launch {
            setStatus("Copying the selected file…", Palette.INK2)
            try {
                // Take a safety snapshot before touching stored data.
                Backups.snapshot(this@BackupActivity, "before-import")
                val entry = Backups.importUri(this@BackupActivity, uri)
                refreshList()
                val text = if (entry.kind == "settings")
                    "Imported ${entry.name} (${entry.prettySize}). Tap Restore to apply it."
                else "Imported ${entry.name} (${entry.prettySize}) and verified its SHA-256."
                setStatus(text)
            } catch (t: Throwable) {
                setStatus(t.message ?: "Import failed", Palette.RED)
            }
        }
    }

    private fun restore(e: BackupEntry) {
        uiScope.launch {
            try {
                val msg = Backups.restore(this@BackupActivity, e)
                setStatus(msg)
                Sheets.show(this@BackupActivity, column {
                    addView(label("Restore", 16f, Palette.INK).apply { typeBold() })
                    addView(vspace(8))
                    addView(label(msg, 12f, Palette.INK2))
                })
            } catch (t: Throwable) {
                setStatus(t.message ?: "Restore failed", Palette.RED)
            }
        }
    }

    private fun export(e: BackupEntry) {
        pendingExport = e
        try {
            createFile.launch(e.name)
        } catch (t: Throwable) {
            setStatus("Could not open the save dialog: ${t.message}", Palette.RED)
        }
    }

    private fun exportTo(e: BackupEntry, uri: Uri) {
        uiScope.launch {
            val ok = Backups.exportTo(this@BackupActivity, e, uri)
            setStatus(if (ok) "Saved a copy of ${e.name}" else "Could not save the copy", if (ok) Palette.GREEN else Palette.RED)
        }
    }

    private fun confirmDelete(e: BackupEntry) {
        val box = column { }
        box.addView(label("Delete this backup?", 16f, Palette.INK).apply { typeBold() })
        box.addView(vspace(8))
        box.addView(label(e.name, 11.5f, Palette.INK2))
        box.addView(vspace(14))
        val ref = arrayOfNulls<android.app.Dialog>(1)
        box.addView(row {
            addView(fullButton("Delete", R.drawable.ic_close, accent = true) {
                Backups.delete(this@BackupActivity, e)
                ref[0]?.dismiss()
                refreshList()
                setStatus("Deleted ${e.name}")
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(hspace(9))
            addView(fullButton("Keep", R.drawable.ic_check, accent = false) { ref[0]?.dismiss() },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        })
        ref[0] = Sheets.show(this, box)
    }

}

package com.clippull.app

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class SettingsActivity : Activity() {
    private lateinit var palette: Palette
    private lateinit var root: LinearLayout
    private lateinit var themeChips: Map<ThemeMode, TextView>
    private lateinit var qualityValue: TextView
    private lateinit var folderValue: TextView
    private lateinit var cacheValue: TextView
    private lateinit var storageValue: TextView
    private lateinit var historyValue: TextView
    private lateinit var proValue: TextView
    private lateinit var wifiSwitch: Switch
    private lateinit var notificationsSwitch: Switch

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        palette = AppTheme.palette(this)
        AppTheme.applyWindow(this, palette)
        DownloadManager.init(applicationContext)
        ProManager.init(applicationContext)
        buildUi()
        setContentView(root)
        AppTheme.applyInsets(root)
    }

    override fun onResume() {
        super.onResume()
        refreshDynamic()
    }

    private fun buildUi() {
        val prefs = appPrefs()
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(palette.bg)
        }

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(26))
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(
            iconButton(R.drawable.ic_arrow_back, palette, backgroundTint = palette.panel, content = "Back").apply {
                setOnClickListener { finish() }
            },
        )
        header.addView(
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), 0, 0, 0)
                addView(uiLabel("Settings", 25f, palette.text, bold = true))
                addView(uiLabel("Make VIDZORA yours", 12f, palette.muted).apply { setPadding(0, dp(3), 0, 0) })
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )
        content.addView(header)

        // ---- Appearance -----------------------------------------------------
        content.addView(sectionTitle("Appearance"), topParams(22))
        val themeCard = card()
        themeCard.addView(uiLabel("Theme", 15f, palette.text, bold = true))
        themeCard.addView(
            uiLabel("Follow your phone or pick a look just for VIDZORA.", 12f, palette.muted).apply {
                setPadding(0, dp(4), 0, dp(12))
            },
        )
        val themeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        val currentTheme = ThemeMode.from(this)
        val chips = linkedMapOf<ThemeMode, TextView>()
        ThemeMode.entries.forEachIndexed { index, mode ->
            val chip = TextView(this).apply {
                text = mode.label
                textSize = 13f
                gravity = Gravity.CENTER
                setPadding(dp(8), dp(11), dp(8), dp(11))
                includeFontPadding = false
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    if (ThemeMode.from(this@SettingsActivity) != mode) {
                        appPrefs().edit().putString(PrefsKeys.THEME, mode.key).apply()
                        recreate()
                    }
                }
            }
            chips[mode] = chip
            themeRow.addView(
                chip,
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (index < ThemeMode.entries.size - 1) rightMargin = dp(8)
                },
            )
        }
        themeChips = chips
        themeCard.addView(themeRow)
        styleThemeChips(currentTheme)
        content.addView(themeCard, topParams(10))

        // ---- Downloads ------------------------------------------------------
        content.addView(sectionTitle("Downloads"), topParams(22))
        val downloadCard = card()
        downloadCard.addView(
            settingRow(
                iconRes = R.drawable.ic_nav_downloads,
                title = "Default quality",
                subtitle = "Pre-selected when a video is fetched",
                value = "",
                onClick = { showQualityDialog() },
            ).also { row ->
                qualityValue = row.getChildAt(1).let { column ->
                    (column as LinearLayout).getChildAt(2) as TextView
                }
            },
        )
        downloadCard.addView(divider())
        downloadCard.addView(
            settingRow(
                iconRes = R.drawable.ic_folder,
                title = "Download folder",
                subtitle = "Where finished videos are saved",
                value = "",
                onClick = { showFolderDialog() },
            ).also { row ->
                folderValue = (row.getChildAt(1) as LinearLayout).getChildAt(2) as TextView
            },
        )
        downloadCard.addView(divider())
        wifiSwitch = switchWidget(prefs.getBoolean(PrefsKeys.WIFI_ONLY, false)) { checked ->
            appPrefs().edit().putBoolean(PrefsKeys.WIFI_ONLY, checked).apply()
            DownloadManager.onNetworkPolicyChanged()
            Toast.makeText(
                this,
                if (checked) "Downloads will wait for Wi-Fi" else "Mobile data downloads allowed",
                Toast.LENGTH_SHORT,
            ).show()
        }
        downloadCard.addView(
            switchRow(
                iconRes = R.drawable.ic_wifi,
                title = "Wi-Fi only",
                subtitle = "Hold the download queue on mobile data",
                switch = wifiSwitch,
            ),
        )
        downloadCard.addView(divider())
        notificationsSwitch = switchWidget(prefs.getBoolean(PrefsKeys.NOTIFICATIONS, true)) { checked ->
            appPrefs().edit().putBoolean(PrefsKeys.NOTIFICATIONS, checked).apply()
            if (checked) requestNotificationPermissionIfNeeded()
        }
        downloadCard.addView(
            switchRow(
                iconRes = R.drawable.ic_notifications,
                title = "Notifications",
                subtitle = "Progress and finished-download alerts",
                switch = notificationsSwitch,
            ),
        )
        content.addView(downloadCard, topParams(10))

        // ---- Storage & files -------------------------------------------------
        content.addView(sectionTitle("Storage & files"), topParams(22))
        val storageCard = card()
        val storageRow = settingRow(
            iconRes = R.drawable.ic_storage,
            title = "Storage dashboard",
            subtitle = "Space, library size and temp files",
            value = "",
            onClick = { openStorage() },
        )
        storageValue = ((storageRow.getChildAt(1) as LinearLayout).getChildAt(2) as TextView)
        storageCard.addView(storageRow)
        storageCard.addView(divider())
        val cacheRow = settingRow(
            iconRes = R.drawable.ic_refresh,
            title = "Clear temporary files",
            subtitle = "Caches, thumbnails and leftover parts",
            value = "",
            onClick = { confirmClearCache() },
        )
        cacheValue = ((cacheRow.getChildAt(1) as LinearLayout).getChildAt(2) as TextView)
        storageCard.addView(cacheRow)
        storageCard.addView(divider())
        val historyRow = settingRow(
            iconRes = R.drawable.ic_nav_history,
            title = "Clear download history",
            subtitle = "Keeps your saved videos on the device",
            value = "",
            onClick = { confirmClearHistory() },
        )
        historyValue = ((historyRow.getChildAt(1) as LinearLayout).getChildAt(2) as TextView)
        storageCard.addView(historyRow)
        content.addView(storageCard, topParams(10))

        // ---- Pro -------------------------------------------------------------
        content.addView(sectionTitle("VIDZORA Pro"), topParams(22))
        val proCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundedDrawable(palette.selectedBg, 20, palette.accent)
            setPadding(dp(14), dp(14), dp(14), dp(14))
            isClickable = true
            isFocusable = true
            setOnClickListener { openPro() }
        }
        proCard.addView(
            iconView(R.drawable.ic_pro, 22, palette.accent).apply {
                background = roundedDrawable(palette.panel, 14)
                setPadding(dp(10), dp(10), dp(10), dp(10))
                layoutParams = LinearLayout.LayoutParams(dp(42), dp(42))
            },
        )
        val proColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, dp(8), 0)
            addView(uiLabel("VIDZORA Pro", 15f, palette.text, bold = true))
            addView(
                uiLabel("No ads · HD/4K · Batch downloads", 12f, palette.muted).apply {
                    setPadding(0, dp(3), 0, 0)
                },
            )
        }
        proCard.addView(proColumn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        proValue = uiLabel("", 12f, palette.accent, bold = true)
        proCard.addView(proValue)
        proCard.addView(
            iconView(R.drawable.ic_chevron_right, 18, palette.accent),
            LinearLayout.LayoutParams(dp(18), dp(18)).apply { leftMargin = dp(2) },
        )
        content.addView(proCard, topParams(10))

        // ---- Support & legal --------------------------------------------------
        content.addView(sectionTitle("Support & legal"), topParams(22))
        val supportCard = card()
        supportCard.addView(
            settingRow(
                iconRes = R.drawable.ic_privacy,
                title = "Privacy policy",
                subtitle = "What stays on your device",
                value = "",
                showChevron = true,
                onClick = { showLongText("Privacy Policy", Legal.privacyPolicy) },
            ),
        )
        supportCard.addView(divider())
        supportCard.addView(
            settingRow(
                iconRes = R.drawable.ic_info,
                title = "Terms of use",
                subtitle = "Lawful downloads and Pro terms",
                value = "",
                showChevron = true,
                onClick = { showLongText("Terms of Use", Legal.terms) },
            ),
        )
        supportCard.addView(divider())
        supportCard.addView(
            settingRow(
                iconRes = R.drawable.ic_mail,
                title = "Contact support",
                subtitle = "Report a link or request a platform",
                value = "",
                showChevron = true,
                onClick = { confirmSupport() },
            ),
        )
        supportCard.addView(divider())
        supportCard.addView(
            settingRow(
                iconRes = R.drawable.ic_pro,
                title = "Rate VIDZORA",
                subtitle = "Leave a rating on Google Play",
                value = "",
                showChevron = true,
                onClick = { rateApp() },
            ),
        )
        supportCard.addView(divider())
        supportCard.addView(
            settingRow(
                iconRes = R.drawable.ic_info,
                title = "About VIDZORA",
                subtitle = "Version ${BuildConfig.VERSION_NAME} · on-device engine",
                value = "",
                showChevron = true,
                onClick = { showAbout() },
            ),
        )
        content.addView(supportCard, topParams(10))

        content.addView(
            uiLabel(
                "VIDZORA ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · ${Brand.TAGLINE}",
                11f,
                palette.muted,
            ).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(0, dp(20), 0, dp(4))
            },
        )

        scroll.addView(
            content,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
        )
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(
            bottomNav(NavTab.SETTINGS, palette),
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
        )
    }

    private fun sectionTitle(text: String): TextView =
        uiLabel(text, 13f, palette.muted, bold = true).apply {
            letterSpacing = 0.08f
            setPadding(dp(4), 0, 0, 0)
        }

    private fun topParams(topDp: Int): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { topMargin = dp(topDp) }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = roundedDrawable(palette.panel, 20, palette.line)
        setPadding(dp(14), dp(14), dp(14), dp(14))
    }

    private fun divider(): View = View(this).apply {
        setBackgroundColor(palette.line)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)).apply {
            topMargin = dp(4)
            bottomMargin = dp(4)
        }
    }

    private fun settingRow(
        iconRes: Int,
        title: String,
        subtitle: String,
        value: String,
        showChevron: Boolean = false,
        onClick: () -> Unit,
    ): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(10), dp(2), dp(10))
            background = selectableBackground()
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }
        row.addView(
            iconView(iconRes, 19, palette.accent).apply {
                background = roundedDrawable(palette.panelAlt, 12)
                setPadding(dp(9), dp(9), dp(9), dp(9))
                layoutParams = LinearLayout.LayoutParams(dp(38), dp(38))
            },
        )
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, dp(8), 0)
            addView(
                uiLabel(title, 14.5f, palette.text, bold = true).apply {
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                },
            )
            addView(
                uiLabel(subtitle, 11.5f, palette.muted).apply {
                    setPadding(0, dp(3), 0, 0)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                },
            )
            addView(
                uiLabel(value, 12f, palette.accent, bold = true).apply {
                    setPadding(0, dp(4), 0, 0)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                },
            )
        }
        row.addView(column, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (showChevron) {
            row.addView(iconView(R.drawable.ic_chevron_right, 18, palette.muted))
        }
        return row
    }

    private fun switchRow(iconRes: Int, title: String, subtitle: String, switch: Switch): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(10), dp(2), dp(10))
        }
        row.addView(
            iconView(iconRes, 19, palette.accent).apply {
                background = roundedDrawable(palette.panelAlt, 12)
                setPadding(dp(9), dp(9), dp(9), dp(9))
                layoutParams = LinearLayout.LayoutParams(dp(38), dp(38))
            },
        )
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, dp(8), 0)
            addView(uiLabel(title, 14.5f, palette.text, bold = true))
            addView(
                uiLabel(subtitle, 11.5f, palette.muted).apply {
                    setPadding(0, dp(3), 0, 0)
                    maxLines = 2
                },
            )
        }
        row.addView(column, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(switch)
        return row
    }

    private fun switchWidget(checked: Boolean, onChange: (Boolean) -> Unit): Switch =
        Switch(this).apply {
            isChecked = checked
            buttonTintList = null
            thumbTintList = ColorStateList(
                arrayOf(intArrayOf(-android.R.attr.state_checked), intArrayOf(android.R.attr.state_checked)),
                intArrayOf(palette.muted, palette.accentInk),
            )
            trackTintList = ColorStateList(
                arrayOf(intArrayOf(-android.R.attr.state_checked), intArrayOf(android.R.attr.state_checked)),
                intArrayOf(palette.track, palette.accent),
            )
            setOnCheckedChangeListener { _, isChecked -> onChange(isChecked) }
        }

    private fun styleThemeChips(selected: ThemeMode) {
        if (!::themeChips.isInitialized) return
        themeChips.forEach { (mode, chip) ->
            val active = mode == selected
            chip.setTextColor(if (active) palette.accentInk else palette.text)
            chip.typeface = android.graphics.Typeface.create(
                "sans-serif-medium",
                if (active) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL,
            )
            chip.background = if (active) {
                roundedDrawable(palette.accent, 14)
            } else {
                roundedDrawable(palette.panelAlt, 14, palette.line)
            }
        }
    }

    private fun refreshDynamic() {
        val prefs = appPrefs()
        if (::qualityValue.isInitialized) qualityValue.text = qualityLabel(prefs.getString(PrefsKeys.DEFAULT_QUALITY, "best").orEmpty())
        if (::folderValue.isInitialized) {
            val custom = MediaPublisher.hasCustomSaveFolder(this)
            folderValue.text = MediaPublisher.saveLocationLabel(this) + if (custom) " · custom" else " · default"
        }
        if (::cacheValue.isInitialized) cacheValue.text = MediaPublisher.formatBytes(StorageTools.tempBytes(this))
        if (::storageValue.isInitialized) {
            storageValue.text = "${MediaPublisher.formatBytes(StorageTools.deviceStorage(this).freeBytes)} free"
        }
        if (::historyValue.isInitialized) {
            val count = DownloadManager.snapshot().count { it.status == DownloadStatus.COMPLETED || it.status == DownloadStatus.FAILED }
            historyValue.text = "$count entr${if (count == 1) "y" else "ies"}"
        }
        if (::proValue.isInitialized) {
            val pro = ProManager.isPro(this)
            proValue.text = if (pro) "Active ✓" else "Free plan"
        }
        if (::wifiSwitch.isInitialized) {
            wifiSwitch.isChecked = prefs.getBoolean(PrefsKeys.WIFI_ONLY, false)
            notificationsSwitch.isChecked = prefs.getBoolean(PrefsKeys.NOTIFICATIONS, true)
        }
    }

    private fun qualityLabel(key: String): String = when (key) {
        "1080" -> "1080p Full HD"
        "720" -> "720p HD"
        "480" -> "480p"
        "audio" -> "Audio only (MP3)"
        else -> "Best available"
    }

    private fun showQualityDialog() {
        val keys = listOf("best", "1080", "720", "480", "audio")
        val labels = keys.map { qualityLabel(it) }.toTypedArray()
        val current = keys.indexOf(appPrefs().getString(PrefsKeys.DEFAULT_QUALITY, "best")).let { if (it < 0) 0 else it }
        AlertDialog.Builder(this)
            .setTitle("Default quality")
            .setSingleChoiceItems(labels, current) { dialog, which ->
                appPrefs().edit().putString(PrefsKeys.DEFAULT_QUALITY, keys[which]).apply()
                refreshDynamic()
                dialog.dismiss()
                Toast.makeText(this, "Default quality: ${qualityLabel(keys[which])}", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showFolderDialog() {
        val custom = MediaPublisher.hasCustomSaveFolder(this)
        val builder = AlertDialog.Builder(this)
            .setTitle("Download folder")
            .setMessage(
                "Current folder: ${MediaPublisher.saveLocationLabel(this)}\n\n" +
                    "Pick any folder with Android's folder picker. If that folder becomes unavailable, " +
                    "VIDZORA falls back to Downloads/VIDZORA automatically.",
            )
            .setPositiveButton("Choose folder") { _, _ -> openFolderPicker() }
            .setNegativeButton("Cancel", null)
        if (custom) {
            builder.setNeutralButton("Use default") { _, _ ->
                MediaPublisher.clearCustomSaveFolder(this)
                refreshDynamic()
                Toast.makeText(this, "Downloads will save to Downloads/VIDZORA", Toast.LENGTH_SHORT).show()
            }
        }
        builder.show()
    }

    private fun openFolderPicker() {
        try {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
                addFlags(
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                        Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION,
                )
            }
            startActivityForResult(intent, REQ_SAVE_TREE)
        } catch (_: Exception) {
            Toast.makeText(this, "This device doesn't have a folder picker", Toast.LENGTH_SHORT).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_SAVE_TREE && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            val name = MediaPublisher.setCustomSaveFolder(this, uri)
            if (name != null) {
                refreshDynamic()
                Toast.makeText(this, "New downloads will save to $name", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "Couldn't use that folder. Try another one.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun confirmClearCache() {
        val before = StorageTools.tempBytes(this)
        if (before <= 0L) {
            Toast.makeText(this, "No temporary files to clear", Toast.LENGTH_SHORT).show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Clear temporary files")
            .setMessage("Free ${MediaPublisher.formatBytes(before)} of caches, thumbnails and leftover parts? Active downloads are kept.")
            .setPositiveButton("Clear") { _, _ ->
                Thread {
                    val freed = StorageTools.clearTemporary(applicationContext)
                    runOnUiThread {
                        if (isFinishing || isDestroyed) return@runOnUiThread
                        refreshDynamic()
                        Toast.makeText(
                            this,
                            if (freed > 0L) "Freed ${MediaPublisher.formatBytes(freed)}" else "Temporary files cleared",
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                }.start()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun confirmClearHistory() {
        AlertDialog.Builder(this)
            .setTitle("Clear download history")
            .setMessage("Remove finished and failed history entries? Saved videos stay in your library and download folder; active downloads are not affected.")
            .setPositiveButton("Clear history") { _, _ ->
                DownloadManager.clearCompleted()
                refreshDynamic()
                Toast.makeText(this, "History cleared — saved videos kept", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showLongText(title: String, text: String) {
        val scroller = ScrollView(this)
        val body = uiLabel(text, 13f, palette.text).apply {
            setLineSpacing(dp(3).toFloat(), 1f)
            setPadding(dp(20), dp(8), dp(20), dp(8))
            setTextIsSelectable(true)
        }
        scroller.addView(body)
        AlertDialog.Builder(this)
            .setTitle(title)
            .setView(scroller)
            .setPositiveButton("Close", null)
            .show()
    }

    private fun showAbout() {
        showLongText("About VIDZORA", Legal.aboutText(this))
    }

    private fun confirmSupport() {
        AlertDialog.Builder(this)
            .setTitle("Contact support")
            .setMessage(
                "VIDZORA support runs through GitHub. A pre-filled message with app and device diagnostics " +
                    "will open in your browser for you to review before sending.",
            )
            .setPositiveButton("Continue") { _, _ -> openSupportIssue() }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun openSupportIssue() {
        val body = buildString {
            append("What can we help with?\n\n\n")
            append("Link (if relevant):\n")
            append("https://\n\n")
            append("Steps or details:\n\n\n")
            append(diagnosticsText(this@SettingsActivity))
        }
        val url = "${Brand.ISSUES_URL}?title=${Uri.encode("VIDZORA support request")}&body=${Uri.encode(body)}"
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) {
            copyToClipboard("VIDZORA support", body)
            Toast.makeText(this, "No browser found — diagnostics copied to clipboard", Toast.LENGTH_LONG).show()
        }
    }

    private fun diagnosticsText(context: Context): String = buildString {
        append("App: VIDZORA ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})\n")
        append("Package: ${context.packageName}\n")
        append("Device: ${Build.MANUFACTURER} ${Build.MODEL}\n")
        append("Android: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})\n")
        append("Pro: ${ProManager.isPro(context)}\n")
        append("Theme: ${ThemeMode.from(context).label}\n")
        append("Save folder: ${MediaPublisher.saveLocationLabel(context)}")
    }

    private fun copyToClipboard(label: String, text: String) {
        try {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
        } catch (_: Exception) {
        }
    }

    private fun rateApp() {
        val pkg = packageName
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg")))
        } catch (_: Exception) {
            try {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Brand.PLAY_STORE_URL)))
            } catch (_: Exception) {
                Toast.makeText(this, "Couldn't open Google Play", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return
        try {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_POST_NOTIFICATIONS)
        } catch (_: Exception) {
        }
    }

    private fun selectableBackground(): android.graphics.drawable.Drawable? {
        val value = TypedValue()
        return if (theme.resolveAttribute(android.R.attr.selectableItemBackground, value, true)) {
            getDrawable(value.resourceId)
        } else {
            null
        }
    }

    private companion object {
        const val REQ_SAVE_TREE = 5201
        const val REQ_POST_NOTIFICATIONS = 5202
    }
}

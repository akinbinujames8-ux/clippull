package com.clippull.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.FormError
import com.google.android.ump.UserMessagingPlatform
import java.util.Locale

/**
 * VIDZORA download manager. Shows the real state reported by [DownloadManager]:
 * progress, speed, ETA, errors, pause/resume, cancel, retry and completed files.
 */
class DownloadsActivity : Activity() {
    private enum class Tab { ACTIVE, COMPLETED }

    private lateinit var palette: Palette
    private lateinit var root: LinearLayout
    private lateinit var tabActive: TextView
    private lateinit var tabCompleted: TextView
    private lateinit var clearBtn: Button
    private lateinit var subtitle: TextView
    private lateinit var scrollView: ScrollView
    private lateinit var listContainer: LinearLayout
    private lateinit var adContainer: LinearLayout

    private var adView: AdView? = null
    private var adsInitialized = false
    private var adsInitializing = false
    private var adDestroyed = false

    private var tab = Tab.ACTIVE
    private var refreshPosted = false
    private val handler = Handler(Looper.getMainLooper())
    private val listener = DownloadManager.Listener { scheduleRefresh() }
    private val refreshRunnable = Runnable {
        refreshPosted = false
        renderNow()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        palette = AppTheme.palette(this)
        AppTheme.applyWindow(this, palette)
        DownloadManager.init(applicationContext)
        ProManager.init(applicationContext)
        buildUi()
        setContentView(root)
        AppTheme.applyInsets(root)
        setupBanner()
    }

    override fun onStart() {
        super.onStart()
        DownloadManager.addListener(listener)
        renderNow()
    }

    override fun onStop() {
        super.onStop()
        DownloadManager.removeListener(listener)
        handler.removeCallbacks(refreshRunnable)
        refreshPosted = false
    }

    override fun onPause() {
        super.onPause()
        if (!adDestroyed) {
            try {
                adView?.pause()
            } catch (_: Exception) {
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (ProManager.isPro(this)) {
            removeBanner()
        } else if (!adDestroyed) {
            try {
                adView?.resume()
            } catch (_: Exception) {
            }
        }
        renderNow()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        if (!adDestroyed) {
            adDestroyed = true
            try {
                adView?.destroy()
            } catch (_: Exception) {
            }
        }
        super.onDestroy()
    }

    private fun buildUi() {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(palette.bg)
        }

        val headerWrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), 0)
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                addView(uiLabel("Downloads", 25f, palette.text, bold = true))
                subtitle = uiLabel("Real progress from the on-device downloader", 12f, palette.muted).apply {
                    setPadding(0, dp(3), 0, 0)
                    maxLines = 2
                }
                addView(subtitle)
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )
        header.addView(
            iconButton(
                R.drawable.ic_nav_home,
                palette,
                backgroundTint = palette.panel,
                content = "Home",
            ).apply {
                background = roundedDrawable(palette.panel, 14, palette.line)
                setOnClickListener { openTab(NavTab.HOME) }
            },
        )
        headerWrap.addView(header)

        val tabs = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(16), 0, 0)
        }
        tabActive = makeTab().apply {
            setOnClickListener {
                if (tab != Tab.ACTIVE) {
                    tab = Tab.ACTIVE
                    scrollView.scrollTo(0, 0)
                    renderNow()
                }
            }
        }
        tabCompleted = makeTab().apply {
            setOnClickListener {
                if (tab != Tab.COMPLETED) {
                    tab = Tab.COMPLETED
                    scrollView.scrollTo(0, 0)
                    renderNow()
                }
            }
        }
        tabs.addView(tabActive, weightedParams(1f, 8))
        tabs.addView(tabCompleted, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        headerWrap.addView(tabs)

        val subRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10), 0, 0)
        }
        footerText = uiLabel("", 12f, palette.muted).apply { maxLines = 1 }
        subRow.addView(footerText, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        clearBtn = uiButton("Clear history", palette, primary = false).apply {
            textSize = 12f
            minHeight = dp(34)
            minimumHeight = dp(34)
            setPadding(dp(12), 0, dp(12), 0)
            setOnClickListener { confirmClear() }
        }
        subRow.addView(clearBtn)
        headerWrap.addView(subRow)
        root.addView(headerWrap)

        scrollView = ScrollView(this).apply {
            isFillViewport = true
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
        }
        listContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(24))
        }
        scrollView.addView(
            listContainer,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
        )
        root.addView(scrollView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        adContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        root.addView(
            adContainer,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
        )
        root.addView(
            bottomNav(NavTab.DOWNLOADS, palette),
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
        )
    }

    private lateinit var footerText: TextView

    private fun makeTab(): TextView = TextView(this).apply {
        textSize = 13.5f
        gravity = Gravity.CENTER
        includeFontPadding = false
        setPadding(dp(8), dp(12), dp(8), dp(12))
        isClickable = true
        isFocusable = true
    }

    private fun styleTab(view: TextView, selected: Boolean) {
        view.setTextColor(if (selected) palette.accent else palette.muted)
        view.typeface = Typeface.create(
            "sans-serif-medium",
            if (selected) Typeface.BOLD else Typeface.NORMAL,
        )
        view.background = if (selected) {
            roundedDrawable(palette.selectedBg, 16, palette.accent)
        } else {
            roundedDrawable(palette.panel, 16, palette.line)
        }
    }

    private fun scheduleRefresh() {
        if (refreshPosted) return
        refreshPosted = true
        handler.postDelayed(refreshRunnable, 140)
    }

    private fun renderNow() {
        if (!::listContainer.isInitialized) return
        val all = DownloadManager.snapshot()
        val active = all.filter { it.status != DownloadStatus.COMPLETED }
            .sortedByDescending { it.createdAt }
        val completed = all.filter { it.status == DownloadStatus.COMPLETED }
            .sortedByDescending { it.completedAt }
        val failedCount = all.count { it.status == DownloadStatus.FAILED }
        val stats = DownloadManager.stats(this)

        tabActive.text = "Active ${active.size}"
        tabCompleted.text = "Completed ${completed.size}"
        styleTab(tabActive, tab == Tab.ACTIVE)
        styleTab(tabCompleted, tab == Tab.COMPLETED)
        clearBtn.visibility = if (tab == Tab.COMPLETED && (completed.isNotEmpty() || failedCount > 0)) {
            View.VISIBLE
        } else {
            View.GONE
        }
        subtitle.text = when {
            active.isEmpty() && completed.isEmpty() -> "Real progress from the on-device downloader"
            active.isEmpty() -> "${completed.size} saved · ${MediaPublisher.formatBytes(stats.bytes)} in your library"
            else -> "${active.size} active · ${completed.size} completed · ${MediaPublisher.formatBytes(stats.bytes)} saved"
        }
        footerText.text = if (tab == Tab.ACTIVE) {
            val downloading = active.count { it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.MERGING }
            val queued = active.count { it.status == DownloadStatus.QUEUED }
            val paused = active.count { it.status == DownloadStatus.PAUSED }
            val failed = active.count { it.status == DownloadStatus.FAILED }
            listOfNotNull(
                downloading.takeIf { it > 0 }?.let { "$it downloading" },
                queued.takeIf { it > 0 }?.let { "$it queued" },
                paused.takeIf { it > 0 }?.let { "$it paused" },
                failed.takeIf { it > 0 }?.let { "$it failed" },
            ).joinToString(" · ").ifBlank { "Nothing in progress" }
        } else {
            "Total saved: ${stats.files} file${if (stats.files == 1L) "" else "s"} · ${MediaPublisher.formatBytes(stats.bytes)}"
        }

        if (ProManager.isPro(this)) removeBanner()

        val scrollY = scrollView.scrollY
        listContainer.removeAllViews()
        if (tab == Tab.ACTIVE) {
            if (active.isEmpty()) {
                listContainer.addView(
                    emptyBlock(
                        R.drawable.ic_nav_downloads,
                        "No active downloads",
                        "Paste a link on Home to start. Queued, downloading, paused and failed tasks show up here with real progress, speed and controls.",
                        palette,
                    ),
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
                )
            } else {
                active.forEach { addActiveCard(it) }
            }
        } else {
            if (completed.isEmpty()) {
                listContainer.addView(
                    emptyBlock(
                        R.drawable.ic_library,
                        "No completed downloads yet",
                        "Finished files appear here with play, trim, share, open and re-download options. Your library keeps them ready to watch.",
                        palette,
                    ),
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
                )
            } else {
                completed.forEach { addCompletedCard(it) }
            }
        }
        scrollView.post { scrollView.scrollTo(0, scrollY.coerceAtLeast(0)) }
    }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = roundedDrawable(palette.panel, 20, palette.line)
        setPadding(dp(14), dp(14), dp(14), dp(13))
    }

    private fun addCard(card: LinearLayout) {
        listContainer.addView(
            card,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(10)
            },
        )
    }

    private fun actionButton(label: String, primary: Boolean, compact: Boolean = true): Button =
        uiButton(label, palette, primary).apply {
            textSize = if (compact) 13f else 14f
            minHeight = dp(42)
            minimumHeight = dp(42)
            setPadding(dp(6), 0, dp(6), 0)
            maxLines = 1
        }

    private fun addActiveCard(task: DownloadTask) {
        val card = card()
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.TOP
        }
        top.addView(
            uiLabel(task.title.ifBlank { "Video" }, 15.5f, palette.text, bold = true).apply {
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
                setLineSpacing(dp(2).toFloat(), 1f)
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(10) },
        )
        top.addView(statusChip(task.status, palette))
        card.addView(top)

        val meta = buildString {
            if (task.optionLabel.isNotBlank()) append(task.optionLabel)
            if (task.sizeBytes > 0) {
                if (isNotEmpty()) append(" · ")
                append(MediaPublisher.formatBytes(task.sizeBytes))
            }
            if (task.source.isNotBlank()) {
                if (isNotEmpty()) append(" · ")
                append(task.source.lowercase(Locale.US).replaceFirstChar { it.uppercase(Locale.US) })
            }
            if (task.withSubtitles) append(" · Subtitles")
            if (task.trimStartMs >= 0 && task.trimEndMs > task.trimStartMs) {
                append(" · Trim ${formatTime(task.trimStartMs)}–${formatTime(task.trimEndMs)}")
            }
        }
        card.addView(
            uiLabel(meta, 12f, palette.muted).apply {
                setPadding(0, dp(5), 0, 0)
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            },
        )

        val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = task.progress.coerceIn(0, 100)
            progressTintList = ColorStateList.valueOf(
                when (task.status) {
                    DownloadStatus.PAUSED -> palette.muted
                    DownloadStatus.FAILED -> palette.danger
                    else -> palette.accent
                },
            )
            progressBackgroundTintList = ColorStateList.valueOf(palette.track)
            isIndeterminate = task.status == DownloadStatus.MERGING && task.progress >= 99
        }
        card.addView(
            bar,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(13)
            },
        )

        val statusLine = when (task.status) {
            DownloadStatus.QUEUED -> "Queued — waits for the current download"
            DownloadStatus.DOWNLOADING -> buildString {
                append("${task.progress}%")
                if (task.speed.isNotBlank()) append(" · ${task.speed}")
                if (task.etaSeconds >= 0) append(" · ${formatClock(task.etaSeconds)} left")
            }
            DownloadStatus.MERGING -> task.message.ifBlank { "Merging audio + video…" }
            DownloadStatus.PAUSED -> if (task.message.contains("interrupted", ignoreCase = true)) {
                "Interrupted — tap Resume to continue"
            } else if (task.message.contains("Wi-Fi", ignoreCase = true)) {
                "Waiting for Wi-Fi — resume when connected"
            } else {
                "Paused"
            }
            DownloadStatus.FAILED -> task.error.ifBlank { "Download failed" }
            DownloadStatus.COMPLETED -> task.message
        }
        card.addView(
            uiLabel(
                statusLine,
                if (task.status == DownloadStatus.FAILED) 12.5f else 13f,
                when (task.status) {
                    DownloadStatus.FAILED -> palette.danger
                    DownloadStatus.PAUSED -> palette.muted
                    else -> palette.text
                },
            ).apply {
                setPadding(0, dp(8), 0, 0)
                if (task.status == DownloadStatus.FAILED) setLineSpacing(dp(2).toFloat(), 1f)
            },
        )
        if (task.status == DownloadStatus.FAILED && task.error.isNotBlank()) {
            card.addView(
                uiLabel("Check your connection or the link, then retry.", 12f, palette.muted).apply {
                    setPadding(0, dp(4), 0, 0)
                },
            )
        }

        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(13), 0, 0)
        }
        when (task.status) {
            DownloadStatus.QUEUED, DownloadStatus.DOWNLOADING, DownloadStatus.MERGING -> {
                actions.addView(
                    actionButton("Pause", primary = false).apply {
                        setOnClickListener {
                            DownloadManager.pause(task.id)
                            scheduleRefresh()
                        }
                    },
                    weightedParams(1f, 8),
                )
                actions.addView(
                    actionButton("Cancel", primary = false).apply {
                        setTextColor(palette.danger)
                        setOnClickListener { confirmCancel(task) }
                    },
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
                )
            }
            DownloadStatus.PAUSED -> {
                actions.addView(
                    actionButton("Resume", primary = true).apply {
                        setOnClickListener {
                            DownloadManager.resume(task.id)
                            scheduleRefresh()
                        }
                    },
                    weightedParams(1f, 8),
                )
                actions.addView(
                    actionButton("Cancel", primary = false).apply {
                        setTextColor(palette.danger)
                        setOnClickListener { confirmCancel(task) }
                    },
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
                )
            }
            DownloadStatus.FAILED -> {
                actions.addView(
                    actionButton("Retry", primary = true).apply {
                        setOnClickListener {
                            DownloadManager.resume(task.id)
                            Toast.makeText(this@DownloadsActivity, "Added back to the queue", Toast.LENGTH_SHORT).show()
                            scheduleRefresh()
                        }
                    },
                    weightedParams(1f, 8),
                )
                actions.addView(
                    actionButton("Remove", primary = false).apply {
                        setOnClickListener { confirmRemove(task) }
                    },
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
                )
            }
            else -> Unit
        }
        if (actions.childCount > 0) card.addView(actions)
        addCard(card)
    }

    private fun addCompletedCard(task: DownloadTask) {
        val card = card()
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.TOP
        }
        top.addView(
            uiLabel(task.title.ifBlank { task.outputName.ifBlank { "Video" } }, 15.5f, palette.text, bold = true).apply {
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
                setLineSpacing(dp(2).toFloat(), 1f)
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(10) },
        )
        top.addView(statusChip(task.status, palette))
        card.addView(top)

        val details = buildString {
            append(task.outputName.ifBlank { "Saved file" })
            if (task.sizeBytes > 0) append(" · ${MediaPublisher.formatBytes(task.sizeBytes)}")
            if (task.optionLabel.isNotBlank()) append(" · ${task.optionLabel}")
            if (task.withSubtitles) append(" · Subtitles")
        }
        card.addView(
            uiLabel(details, 12f, palette.text).apply {
                setPadding(0, dp(5), 0, 0)
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            },
        )
        val meta = buildString {
            append(formatShortDate(task.completedAt))
            if (task.source.isNotBlank()) append(" · ${task.source}")
            if (task.message.isNotBlank()) append(" · ${task.message}")
        }
        card.addView(
            uiLabel(meta, 12f, palette.muted).apply {
                setPadding(0, dp(4), 0, 0)
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            },
        )
        if (task.url.isNotBlank()) {
            card.addView(
                uiLabel(task.url, 11f, palette.muted).apply {
                    setPadding(0, dp(4), 0, 0)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.MIDDLE
                },
            )
        }

        val playable = isPlayable(task)
        val canShare = StorageTools.canShare(task)
        val firstRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(13), 0, 0)
        }
        firstRow.addView(
            actionButton("Play", primary = true).apply {
                isEnabled = playable
                alpha = if (playable) 1f else 0.5f
                setOnClickListener {
                    startActivity(
                        Intent(this@DownloadsActivity, PlayerActivity::class.java)
                            .putExtra(PlayerActivity.EXTRA_TASK_ID, task.id),
                    )
                }
            },
            weightedParams(1f, 8),
        )
        firstRow.addView(
            actionButton("Trim", primary = false).apply {
                isEnabled = playable
                alpha = if (playable) 1f else 0.5f
                setOnClickListener {
                    startActivity(
                        Intent(this@DownloadsActivity, TrimActivity::class.java)
                            .putExtra(TrimActivity.EXTRA_TASK_ID, task.id),
                    )
                }
            },
            weightedParams(1f, 8),
        )
        firstRow.addView(
            actionButton("Share", primary = false).apply {
                isEnabled = canShare
                alpha = if (canShare) 1f else 0.5f
                setOnClickListener {
                    if (!StorageTools.shareTask(this@DownloadsActivity, task)) {
                        Toast.makeText(this@DownloadsActivity, "Couldn't share that file", Toast.LENGTH_SHORT).show()
                    }
                }
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )
        card.addView(firstRow)

        val secondRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, 0)
        }
        secondRow.addView(
            actionButton("Open", primary = false).apply {
                isEnabled = task.outputUri.startsWith("content://")
                alpha = if (isEnabled) 1f else 0.45f
                setOnClickListener { openExternally(task) }
            },
            weightedParams(1f, 8),
        )
        secondRow.addView(
            actionButton("Re-download", primary = false).apply {
                isEnabled = task.url.isNotBlank()
                alpha = if (isEnabled) 1f else 0.45f
                setOnClickListener {
                    if (task.url.isNotBlank()) {
                        DownloadManager.redownload(this@DownloadsActivity, task)
                        tab = Tab.ACTIVE
                        Toast.makeText(this@DownloadsActivity, "Added to the download queue", Toast.LENGTH_SHORT).show()
                        renderNow()
                    }
                }
            },
            weightedParams(1f, 8),
        )
        secondRow.addView(
            actionButton("Remove", primary = false).apply {
                setTextColor(palette.danger)
                setOnClickListener { confirmRemove(task) }
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )
        card.addView(secondRow)
        addCard(card)
    }

    private fun isPlayable(task: DownloadTask): Boolean {
        val mime = task.outputMime.lowercase(Locale.US)
        return mime.startsWith("video/") || mime.startsWith("audio/") || mime.isEmpty()
    }

    private fun openExternally(task: DownloadTask) {
        try {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(Uri.parse(task.outputUri), task.outputMime.ifBlank { "video/*" })
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(this, "No app on this device can open that file", Toast.LENGTH_SHORT).show()
        }
    }

    private fun confirmCancel(task: DownloadTask) {
        AlertDialog.Builder(this)
            .setTitle("Cancel download?")
            .setMessage("\"${task.title.ifBlank { "Video" }}\" will be stopped and removed from the queue. Partial data is deleted.")
            .setPositiveButton("Cancel download") { _, _ ->
                DownloadManager.remove(task.id)
                scheduleRefresh()
            }
            .setNegativeButton("Keep downloading", null)
            .show()
    }

    private fun confirmRemove(task: DownloadTask) {
        AlertDialog.Builder(this)
            .setTitle("Remove from history?")
            .setMessage("This removes the entry from VIDZORA's history. Saved files stay in your library and download folder until you delete them there.")
            .setPositiveButton("Remove") { _, _ ->
                DownloadManager.remove(task.id)
                scheduleRefresh()
            }
            .setNegativeButton("Keep", null)
            .show()
    }

    private fun confirmClear() {
        val removable = DownloadManager.snapshot().count {
            it.status == DownloadStatus.COMPLETED || it.status == DownloadStatus.FAILED
        }
        if (removable == 0) return
        AlertDialog.Builder(this)
            .setTitle("Clear history")
            .setMessage("Remove $removable finished and failed entr${if (removable == 1) "y" else "ies"}? Saved files stay in your library and download folder; active downloads are kept.")
            .setPositiveButton("Clear history") { _, _ ->
                DownloadManager.clearCompleted()
                Toast.makeText(this, "History cleared — saved files kept", Toast.LENGTH_SHORT).show()
                scheduleRefresh()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // ---- AdMob banner (free users only, consent-aware) ----------------------

    private fun setupBanner() {
        if (ProManager.isPro(this)) return
        val consent = UserMessagingPlatform.getConsentInformation(this)
        if (consent.canRequestAds()) {
            initAds()
            return
        }
        try {
            consent.requestConsentInfoUpdate(
                this,
                ConsentRequestParameters.Builder().build(),
                object : ConsentInformation.OnConsentInfoUpdateSuccessListener {
                    override fun onConsentInfoUpdateSuccess() {
                        UserMessagingPlatform.loadAndShowConsentFormIfRequired(this@DownloadsActivity) { _: FormError? ->
                            if (consent.canRequestAds()) initAds()
                        }
                    }
                },
                object : ConsentInformation.OnConsentInfoUpdateFailureListener {
                    override fun onConsentInfoUpdateFailure(requestError: FormError) {
                        if (consent.canRequestAds()) initAds()
                    }
                },
            )
        } catch (_: Exception) {
        }
    }

    private fun initAds() {
        if (adsInitialized || adsInitializing || isFinishing || isDestroyed || ProManager.isPro(this) || adDestroyed) return
        adsInitializing = true
        MobileAds.initialize(this) {
            adsInitializing = false
            if (isFinishing || isDestroyed || ProManager.isPro(this@DownloadsActivity) || adDestroyed) return@initialize
            adsInitialized = true
            loadBanner()
        }
    }

    private fun loadBanner() {
        if (!adsInitialized || ProManager.isPro(this) || isFinishing || isDestroyed || adDestroyed) return
        adContainer.visibility = View.VISIBLE
        var view = adView
        if (view == null) {
            view = AdView(this).apply {
                adUnitId = BuildConfig.ADMOB_BANNER_ID
                adListener = object : AdListener() {
                    override fun onAdLoaded() {
                        Log.i("VIDZORA-Ads", "Downloads banner loaded")
                    }

                    override fun onAdFailedToLoad(error: LoadAdError) {
                        Log.w(
                            "VIDZORA-Ads",
                            "Downloads banner failed: code=${error.code} domain=${error.domain} message=${error.message}",
                        )
                    }
                }
            }
            adView = view
            adContainer.addView(
                view,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
            )
        }
        val banner = view
        banner.post {
            if (isFinishing || isDestroyed || ProManager.isPro(this) || adDestroyed) return@post
            val widthDp = (resources.displayMetrics.widthPixels / resources.displayMetrics.density).toInt()
            banner.setAdSize(AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(this, widthDp))
            banner.loadAd(AdRequest.Builder().build())
        }
    }

    private fun removeBanner() {
        if (adDestroyed) return
        val view = adView ?: return
        adDestroyed = true
        try {
            view.destroy()
        } catch (_: Exception) {
        }
        adContainer.removeAllViews()
        adContainer.visibility = View.GONE
    }

    private fun formatTime(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        val h = totalSec / 3600
        val m = (totalSec % 3600) / 60
        val s = totalSec % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s) else String.format(Locale.US, "%d:%02d", m, s)
    }

    private fun formatClock(seconds: Long): String {
        if (seconds <= 0) return "0:00"
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        val s = seconds % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s) else String.format(Locale.US, "%d:%02d", m, s)
    }
}

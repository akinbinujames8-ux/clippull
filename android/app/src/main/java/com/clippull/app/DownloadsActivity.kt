package com.clippull.app

import android.app.Activity
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class DownloadsActivity : Activity() {
    private enum class Tab { ACTIVE, COMPLETED }

    private lateinit var palette: Palette
    private lateinit var tabActive: Button
    private lateinit var tabCompleted: Button
    private lateinit var clearBtn: Button
    private lateinit var scrollView: ScrollView
    private lateinit var listContainer: LinearLayout
    private lateinit var footer: TextView

    private var tab = Tab.ACTIVE
    private var refreshPosted = false
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private val listener = DownloadManager.Listener { scheduleRefresh() }
    private val refreshRunnable = Runnable {
        refreshPosted = false
        renderNow()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        palette = AppTheme.palette(ThemeMode.from(this))
        AppTheme.applyWindow(this, palette)
        DownloadManager.init(applicationContext)
        buildUi()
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

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(palette.bg)
            setPadding(dp(16), dp(18), dp(16), dp(10))
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val back = uiButton("‹ Home", palette, primary = false).apply {
            setOnClickListener { finish() }
        }
        header.addView(back, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        header.addView(
            uiLabel("Downloads", 22f, palette.text, bold = true).apply {
                setPadding(dp(14), 0, 0, 0)
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )
        root.addView(header, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val tabs = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(14), 0, 0)
        }
        tabActive = uiButton("Active", palette, primary = true).apply {
            setOnClickListener {
                if (tab != Tab.ACTIVE) {
                    tab = Tab.ACTIVE
                    renderNow()
                    scrollView.scrollTo(0, 0)
                }
            }
        }
        tabCompleted = uiButton("Completed", palette, primary = false).apply {
            setOnClickListener {
                if (tab != Tab.COMPLETED) {
                    tab = Tab.COMPLETED
                    renderNow()
                    scrollView.scrollTo(0, 0)
                }
            }
        }
        tabs.addView(tabActive, weightedParams(1f, 8))
        tabs.addView(tabCompleted, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(tabs, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val subRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10), 0, 0)
        }
        footer = uiLabel("", 12f, palette.muted).apply {
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }
        subRow.addView(footer, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        clearBtn = uiButton("Clear", palette, primary = false).apply {
            textSize = 13f
            minHeight = dp(36)
            minimumHeight = dp(36)
            setOnClickListener {
                DownloadManager.clearCompleted()
                Toast.makeText(this@DownloadsActivity, "Cleared finished and failed items", Toast.LENGTH_SHORT).show()
                scheduleRefresh()
            }
        }
        subRow.addView(clearBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(subRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        scrollView = ScrollView(this).apply {
            isFillViewport = true
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            setPadding(0, dp(8), 0, 0)
        }
        listContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, dp(24))
        }
        scrollView.addView(
            listContainer,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
        )
        root.addView(scrollView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
    }

    private fun scheduleRefresh() {
        if (refreshPosted) return
        refreshPosted = true
        handler.postDelayed(refreshRunnable, 140)
    }

    private fun renderNow() {
        val all = DownloadManager.snapshot()
        val active = all.filter { it.status != DownloadStatus.COMPLETED }
        val completed = all.filter { it.status == DownloadStatus.COMPLETED }
            .sortedByDescending { it.completedAt }
        val stats = DownloadManager.stats(this)

        tabActive.text = "Active (${active.size})"
        tabCompleted.text = "Completed (${completed.size})"
        styleTab(tabActive, tab == Tab.ACTIVE)
        styleTab(tabCompleted, tab == Tab.COMPLETED)
        clearBtn.visibility = if (tab == Tab.COMPLETED && (completed.isNotEmpty() || all.any { it.status == DownloadStatus.FAILED })) {
            View.VISIBLE
        } else {
            View.GONE
        }
        footer.text = "Total saved: ${stats.files} file${if (stats.files == 1L) "" else "s"} · ${MediaPublisher.formatBytes(stats.bytes)}"

        val scrollY = scrollView.scrollY
        listContainer.removeAllViews()
        if (tab == Tab.ACTIVE) {
            if (active.isEmpty()) {
                addEmpty("No active downloads", "Paste a link on the home screen to start a download. Queued, paused and failed downloads show up here.")
            } else {
                active.sortedByDescending { it.createdAt }.forEach { addActiveCard(it) }
            }
        } else {
            if (completed.isEmpty()) {
                addEmpty("No completed downloads yet", "Finished files and past links show up here so you can play, trim or re-download them.")
            } else {
                completed.forEach { addCompletedCard(it) }
            }
        }
        scrollView.post { scrollView.scrollTo(0, scrollY) }
    }

    private fun styleTab(button: Button, selected: Boolean) {
        button.setTextColor(if (selected) palette.accentInk else palette.text)
        button.background = if (selected) {
            roundedDrawable(palette.accent, 12)
        } else {
            roundedDrawable(palette.panel, 12, palette.line)
        }
    }

    private fun addEmpty(title: String, body: String) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(18), dp(42), dp(18), dp(30))
        }
        box.addView(uiLabel(title, 17f, palette.text, bold = true))
        box.addView(
            uiLabel(body, 13f, palette.muted).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(0, dp(8), 0, 0)
            },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
        )
        listContainer.addView(box, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = roundedDrawable(palette.panel, 16, palette.line)
        setPadding(dp(14), dp(14), dp(14), dp(14))
    }

    private fun addCardWithSpacing(card: LinearLayout) {
        listContainer.addView(
            card,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(12)
            },
        )
    }

    private fun addActiveCard(task: DownloadTask) {
        val card = card()
        card.addView(
            uiLabel(task.title.ifBlank { "Video" }, 16f, palette.text, bold = true).apply {
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            },
        )
        val meta = buildString {
            append(task.optionLabel.ifBlank { "Video" })
            if (task.source.isNotBlank()) append(" · ${task.source.lowercase().replaceFirstChar { it.uppercase() }}")
            if (task.withSubtitles) append(" · Subtitles")
            if (task.trimStartMs >= 0 && task.trimEndMs > task.trimStartMs) {
                append(" · Trim ${formatTime(task.trimStartMs)}–${formatTime(task.trimEndMs)}")
            }
        }
        card.addView(
            uiLabel(meta, 12f, palette.muted).apply {
                setPadding(0, dp(4), 0, 0)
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
                topMargin = dp(12)
            },
        )

        val statusLine = when (task.status) {
            DownloadStatus.QUEUED -> "Queued — waits for the current download"
            DownloadStatus.DOWNLOADING -> buildString {
                append("Downloading ${task.progress}%")
                if (task.speed.isNotBlank()) append(" · ${task.speed}")
                if (task.etaSeconds >= 0) append(" · ${formatClock(task.etaSeconds)} left")
            }
            DownloadStatus.MERGING -> task.message.ifBlank { "Merging audio + video…" }
            DownloadStatus.PAUSED -> if (task.message.contains("interrupted", ignoreCase = true)) {
                "Interrupted — tap Resume to continue"
            } else {
                "Paused"
            }
            DownloadStatus.FAILED -> task.error.ifBlank { "Download failed" }
            DownloadStatus.COMPLETED -> task.message
        }
        card.addView(
            uiLabel(
                statusLine,
                13f,
                when (task.status) {
                    DownloadStatus.FAILED -> palette.danger
                    DownloadStatus.PAUSED -> palette.muted
                    else -> palette.text
                },
            ).apply { setPadding(0, dp(8), 0, 0) },
        )

        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(12), 0, 0)
        }
        when (task.status) {
            DownloadStatus.QUEUED, DownloadStatus.DOWNLOADING, DownloadStatus.MERGING -> {
                actions.addView(
                    uiButton("Pause", palette, primary = false).apply {
                        setOnClickListener {
                            DownloadManager.pause(task.id)
                            scheduleRefresh()
                        }
                    },
                    weightedParams(1f, 8),
                )
                actions.addView(
                    uiButton("Cancel", palette, primary = false).apply {
                        setOnClickListener {
                            DownloadManager.remove(task.id)
                            scheduleRefresh()
                        }
                    },
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
                )
            }
            DownloadStatus.PAUSED, DownloadStatus.FAILED -> {
                actions.addView(
                    uiButton(if (task.status == DownloadStatus.FAILED) "Retry" else "Resume", palette, primary = true).apply {
                        isEnabled = true
                        setOnClickListener {
                            DownloadManager.resume(task.id)
                            scheduleRefresh()
                        }
                    },
                    weightedParams(1f, 8),
                )
                actions.addView(
                    uiButton("Remove", palette, primary = false).apply {
                        setOnClickListener {
                            DownloadManager.remove(task.id)
                            scheduleRefresh()
                        }
                    },
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
                )
            }
            else -> Unit
        }
        if (actions.childCount > 0) card.addView(actions)
        addCardWithSpacing(card)
    }

    private fun addCompletedCard(task: DownloadTask) {
        val card = card()
        card.addView(
            uiLabel(task.title.ifBlank { task.outputName.ifBlank { "Video" } }, 16f, palette.text, bold = true).apply {
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            },
        )
        val details = buildString {
            append(task.outputName.ifBlank { "Saved file" })
            if (task.sizeBytes > 0) append(" · ${MediaPublisher.formatBytes(task.sizeBytes)}")
            append(" · ${task.optionLabel.ifBlank { "Video" }}")
            if (task.withSubtitles) append(" · Subtitles")
        }
        card.addView(
            uiLabel(details, 12f, palette.text).apply {
                setPadding(0, dp(4), 0, 0)
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            },
        )
        val meta = buildString {
            append(SimpleDateFormat("MMM d, HH:mm", Locale.US).format(Date(task.completedAt)))
            if (task.source.isNotBlank()) append(" · ${task.source}")
            if (task.message.isNotBlank()) append(" · ${task.message}")
        }
        card.addView(
            uiLabel(meta, 12f, palette.muted).apply {
                setPadding(0, dp(3), 0, 0)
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
        val firstRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(12), 0, 0)
        }
        firstRow.addView(
            uiButton("Play", palette, primary = true).apply {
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
            uiButton("Trim", palette, primary = false).apply {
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
            uiButton("Open", palette, primary = false).apply {
                isEnabled = task.outputUri.startsWith("content://")
                alpha = if (isEnabled) 1f else 0.45f
                setOnClickListener { openExternally(task) }
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )
        card.addView(firstRow)

        val secondRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, 0)
        }
        secondRow.addView(
            uiButton("Re-download", palette, primary = false).apply {
                isEnabled = task.url.isNotBlank()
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
            uiButton("Remove from history", palette, primary = false).apply {
                setOnClickListener {
                    DownloadManager.remove(task.id)
                    scheduleRefresh()
                }
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )
        card.addView(secondRow)
        addCardWithSpacing(card)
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

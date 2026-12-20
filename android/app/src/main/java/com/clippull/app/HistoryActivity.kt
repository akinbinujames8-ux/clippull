package com.clippull.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class HistoryActivity : Activity() {
    private lateinit var palette: Palette
    private lateinit var subtitle: TextView
    private lateinit var clearButton: Button
    private lateinit var scrollView: ScrollView
    private lateinit var listContainer: LinearLayout
    private lateinit var filterRow: LinearLayout

    private var filter = "all"
    private var refreshPosted = false
    private val handler = Handler(Looper.getMainLooper())
    private val listener = DownloadManager.Listener { scheduleRefresh() }
    private val refreshRunnable = Runnable {
        refreshPosted = false
        render()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        palette = AppTheme.palette(this)
        AppTheme.applyWindow(this, palette)
        DownloadManager.init(applicationContext)
        buildUi()
        setContentView(root)
        AppTheme.applyInsets(root)
    }

    private lateinit var root: LinearLayout

    override fun onStart() {
        super.onStart()
        DownloadManager.addListener(listener)
        render()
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
                addView(uiLabel("History", 25f, palette.text, bold = true))
                subtitle = uiLabel("Your activity on this device", 12f, palette.muted).apply {
                    setPadding(0, dp(3), 0, 0)
                }
                addView(subtitle)
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )
        clearButton = uiButton("Clear", palette, primary = false).apply {
            textSize = 12f
            minHeight = dp(36)
            minimumHeight = dp(36)
            setPadding(dp(12), 0, dp(12), 0)
            setOnClickListener { confirmClearAll() }
        }
        header.addView(clearButton)
        headerWrap.addView(header)

        filterRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(14), 0, 0)
        }
        headerWrap.addView(filterRow)

        scrollView = ScrollView(this).apply {
            isFillViewport = true
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
        }
        listContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(10), dp(20), dp(24))
        }
        scrollView.addView(
            listContainer,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
        )
        root.addView(headerWrap)
        root.addView(scrollView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(
            bottomNav(NavTab.HISTORY, palette),
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
        )
    }

    private fun scheduleRefresh() {
        if (refreshPosted) return
        refreshPosted = true
        handler.postDelayed(refreshRunnable, 160)
    }

    private fun render() {
        val all = DownloadManager.snapshot().sortedByDescending { it.createdAt }
        val completedCount = all.count { it.status == DownloadStatus.COMPLETED }
        val failedCount = all.count { it.status == DownloadStatus.FAILED }
        val activeCount = all.count {
            it.status == DownloadStatus.QUEUED ||
                it.status == DownloadStatus.DOWNLOADING ||
                it.status == DownloadStatus.MERGING ||
                it.status == DownloadStatus.PAUSED
        }
        subtitle.text = if (all.isEmpty()) {
            "Your activity on this device"
        } else {
            "${all.size} entr${if (all.size == 1) "y" else "ies"} · $completedCount completed"
        }
        clearButton.visibility = if (completedCount + failedCount > 0) View.VISIBLE else View.GONE

        renderFilters(all, activeCount, completedCount, failedCount)

        val filtered = when (filter) {
            "completed" -> all.filter { it.status == DownloadStatus.COMPLETED }
            "failed" -> all.filter { it.status == DownloadStatus.FAILED }
            "active" -> all.filter {
                it.status == DownloadStatus.QUEUED ||
                    it.status == DownloadStatus.DOWNLOADING ||
                    it.status == DownloadStatus.MERGING ||
                    it.status == DownloadStatus.PAUSED
            }
            else -> all
        }

        val scrollY = scrollView.scrollY
        listContainer.removeAllViews()
        if (filtered.isEmpty()) {
            val (title, body) = when {
                all.isEmpty() -> "No activity yet" to
                    "Paste a video link on Home to start your first download. Every link you fetch appears here with its status and date."
                filter == "completed" -> "No completed downloads" to
                    "Finished videos will appear here. Your library keeps the files ready to play and share."
                filter == "failed" -> "No failed downloads" to
                    "Nothing has failed. If a link breaks, it will show up here with a retry button."
                else -> "Nothing active" to
                    "Queued, downloading and paused tasks appear here while they are in progress."
            }
            listContainer.addView(
                emptyBlock(R.drawable.ic_nav_history, title, body, palette),
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
            )
            return
        }

        var lastDay = ""
        filtered.forEach { task ->
            val day = formatDay(task.createdAt)
            if (day != lastDay) {
                lastDay = day
                listContainer.addView(
                    uiLabel(day, 12f, palette.muted, bold = true).apply {
                        letterSpacing = 0.06f
                        setPadding(dp(4), dp(12), 0, dp(8))
                    },
                )
            }
            addTaskCard(task)
        }
        scrollView.post { scrollView.scrollTo(0, scrollY) }
    }

    private fun renderFilters(all: List<DownloadTask>, active: Int, completed: Int, failed: Int) {
        filterRow.removeAllViews()
        val tabs = listOf(
            "all" to "All ${all.size}",
            "completed" to "Completed $completed",
            "failed" to "Failed $failed",
            "active" to "Active $active",
        )
        tabs.forEachIndexed { index, (key, label) ->
            val chip = TextView(this).apply {
                text = label
                textSize = 11.5f
                gravity = Gravity.CENTER
                includeFontPadding = false
                setPadding(dp(6), dp(9), dp(6), dp(9))
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    if (filter != key) {
                        filter = key
                        scrollView.scrollTo(0, 0)
                        render()
                    }
                }
            }
            val activeChip = filter == key
            chip.setTextColor(if (activeChip) palette.accent else palette.muted)
            chip.typeface = android.graphics.Typeface.create(
                "sans-serif-medium",
                if (activeChip) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL,
            )
            chip.background = if (activeChip) {
                roundedDrawable(palette.selectedBg, 16, palette.accent)
            } else {
                roundedDrawable(palette.panel, 16, palette.line)
            }
            filterRow.addView(
                chip,
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (index < tabs.size - 1) rightMargin = dp(6)
                },
            )
        }
    }

    private fun addTaskCard(task: DownloadTask) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedDrawable(palette.panel, 18, palette.line)
            setPadding(dp(14), dp(13), dp(14), dp(12))
        }

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        top.addView(
            uiLabel(task.title.ifBlank { task.outputName.ifBlank { "Video" } }, 15f, palette.text, bold = true).apply {
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(10) },
        )
        top.addView(statusChip(task.status, palette))
        card.addView(top)

        val link = if (task.url.isNotBlank()) task.url else task.outputName.ifBlank { "Local video" }
        card.addView(
            uiLabel(link, 11f, palette.muted).apply {
                setPadding(0, dp(5), 0, 0)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.MIDDLE
            },
        )

        val meta = buildString {
            append(formatShortDate(task.createdAt))
            if (task.optionLabel.isNotBlank()) append(" · ${task.optionLabel}")
            if (task.sizeBytes > 0) append(" · ${MediaPublisher.formatBytes(task.sizeBytes)}")
            else if (task.source.isNotBlank()) append(" · ${task.source}")
        }
        card.addView(
            uiLabel(meta, 11.5f, palette.muted).apply {
                setPadding(0, dp(4), 0, 0)
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            },
        )
        if (task.status == DownloadStatus.FAILED && task.error.isNotBlank()) {
            card.addView(
                uiLabel(task.error, 11.5f, palette.danger).apply {
                    setPadding(0, dp(5), 0, 0)
                    maxLines = 2
                    ellipsize = TextUtils.TruncateAt.END
                },
            )
        } else if (task.status == DownloadStatus.PAUSED && task.message.isNotBlank()) {
            card.addView(
                uiLabel(task.message, 11.5f, palette.muted).apply {
                    setPadding(0, dp(5), 0, 0)
                    maxLines = 1
                },
            )
        }

        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(11), 0, 0)
        }
        val playable = task.status == DownloadStatus.COMPLETED && isPlayable(task)
        when (task.status) {
            DownloadStatus.FAILED, DownloadStatus.PAUSED -> {
                actions.addView(
                    uiButton(if (task.status == DownloadStatus.FAILED) "Retry" else "Resume", palette, primary = true).apply {
                        textSize = 13f
                        minHeight = dp(40)
                        minimumHeight = dp(40)
                        setOnClickListener {
                            DownloadManager.resume(task.id)
                            Toast.makeText(this@HistoryActivity, "Added back to the download queue", Toast.LENGTH_SHORT).show()
                            scheduleRefresh()
                        }
                    },
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(8) },
                )
            }
            DownloadStatus.COMPLETED -> {
                if (playable) {
                    actions.addView(
                        uiButton("Play", palette, primary = true).apply {
                            textSize = 13f
                            minHeight = dp(40)
                            minimumHeight = dp(40)
                            setOnClickListener {
                                startActivity(
                                    Intent(this@HistoryActivity, PlayerActivity::class.java)
                                        .putExtra(PlayerActivity.EXTRA_TASK_ID, task.id),
                                )
                            }
                        },
                        LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(8) },
                    )
                }
                actions.addView(
                    uiButton("Download again", palette, primary = !playable).apply {
                        textSize = 13f
                        minHeight = dp(40)
                        minimumHeight = dp(40)
                        isEnabled = task.url.isNotBlank()
                        alpha = if (task.url.isNotBlank()) 1f else 0.5f
                        setOnClickListener {
                            if (task.url.isNotBlank()) {
                                DownloadManager.redownload(applicationContext, task)
                                Toast.makeText(this@HistoryActivity, "Queued again", Toast.LENGTH_SHORT).show()
                                scheduleRefresh()
                            }
                        }
                    },
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(8) },
                )
            }
            else -> {
                actions.addView(
                    uiButton("Open in Downloads", palette, primary = true).apply {
                        textSize = 13f
                        minHeight = dp(40)
                        minimumHeight = dp(40)
                        setOnClickListener { openTab(NavTab.DOWNLOADS) }
                    },
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(8) },
                )
            }
        }
        actions.addView(
            iconButton(
                R.drawable.ic_delete,
                palette,
                tint = palette.muted,
                backgroundTint = palette.panelAlt,
                sizeDp = 40,
                content = "Remove",
            ).apply {
                setOnClickListener { confirmRemove(task) }
            },
        )
        card.addView(actions)

        listContainer.addView(
            card,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(10)
            },
        )
    }

    private fun confirmRemove(task: DownloadTask) {
        val active = task.status == DownloadStatus.QUEUED ||
            task.status == DownloadStatus.DOWNLOADING ||
            task.status == DownloadStatus.MERGING ||
            task.status == DownloadStatus.PAUSED
        AlertDialog.Builder(this)
            .setTitle(if (active) "Cancel download?" else "Remove from history?")
            .setMessage(
                if (active) {
                    "This cancels the download and removes it from history. Partial data is deleted."
                } else {
                    "This removes the entry from history. Downloaded files stay in your library and download folder."
                },
            )
            .setPositiveButton(if (active) "Cancel & remove" else "Remove") { _, _ ->
                DownloadManager.remove(task.id)
                scheduleRefresh()
            }
            .setNegativeButton("Keep", null)
            .show()
    }

    private fun confirmClearAll() {
        val removable = DownloadManager.snapshot().count {
            it.status == DownloadStatus.COMPLETED || it.status == DownloadStatus.FAILED
        }
        if (removable == 0) return
        AlertDialog.Builder(this)
            .setTitle("Clear history")
            .setMessage("Remove $removable finished/failed entr${if (removable == 1) "y" else "ies"}? Saved videos stay in your library and download folder. Active downloads are kept.")
            .setPositiveButton("Clear history") { _, _ ->
                DownloadManager.clearCompleted()
                Toast.makeText(this, "History cleared — saved videos kept", Toast.LENGTH_SHORT).show()
                scheduleRefresh()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun isPlayable(task: DownloadTask): Boolean {
        val mime = task.outputMime.lowercase()
        return mime.startsWith("video/") || mime.startsWith("audio/") || mime.isEmpty()
    }
}

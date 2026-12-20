package com.clippull.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Typeface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.util.Size
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.util.Locale

/**
 * VIDZORA Library: saved videos with thumbnail, title, size, date, search,
 * sorting, built-in playback, sharing and permanent deletion.
 */
class GalleryActivity : Activity() {
    private enum class Sort(val label: String) {
        NEWEST("Newest"),
        OLDEST("Oldest"),
        LARGEST("Largest"),
        NAME("A–Z"),
    }

    private lateinit var palette: Palette
    private lateinit var searchInput: EditText
    private lateinit var clearSearch: ImageView
    private lateinit var listContainer: LinearLayout
    private lateinit var subtitle: TextView
    private lateinit var scrollView: ScrollView
    private val sortChips = linkedMapOf<Sort, TextView>()

    private var query = ""
    private var sort = Sort.NEWEST
    private var refreshPosted = false
    private var renderVersion = 0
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
        searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                val next = s?.toString().orEmpty().trim()
                if (next != query) {
                    query = next
                    clearSearch.visibility = if (query.isEmpty()) View.GONE else View.VISIBLE
                    render()
                }
            }
        })
        clearSearch.setOnClickListener {
            searchInput.setText("")
        }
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
            iconButton(R.drawable.ic_arrow_back, palette, backgroundTint = palette.panel, content = "Back").apply {
                background = roundedDrawable(palette.panel, 14, palette.line)
                setOnClickListener { finish() }
            },
        )
        header.addView(
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(13), 0, dp(8), 0)
                addView(uiLabel("Library", 25f, palette.text, bold = true))
                subtitle = uiLabel("Your saved videos", 12f, palette.muted).apply {
                    setPadding(0, dp(3), 0, 0)
                    maxLines = 2
                }
                addView(subtitle)
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )
        header.addView(
            iconButton(R.drawable.ic_nav_downloads, palette, backgroundTint = palette.panel, content = "Downloads").apply {
                background = roundedDrawable(palette.panel, 14, palette.line)
                setOnClickListener { openTab(NavTab.DOWNLOADS) }
            },
        )
        headerWrap.addView(header)

        // Search box
        val searchRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundedDrawable(palette.panel, 16, palette.line)
            setPadding(dp(12), dp(3), dp(6), dp(3))
        }
        searchRow.addView(iconView(R.drawable.ic_search, 18, palette.muted))
        searchInput = EditText(this).apply {
            hint = "Search title, creator or source"
            textSize = 14.5f
            setTextColor(palette.text)
            setHintTextColor(palette.muted)
            background = null
            isSingleLine = true
            setPadding(dp(10), dp(12), dp(6), dp(12))
        }
        searchRow.addView(
            searchInput,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )
        clearSearch = iconButton(
            R.drawable.ic_close,
            palette,
            tint = palette.muted,
            backgroundTint = palette.panelAlt,
            sizeDp = 32,
            content = "Clear search",
        ).apply {
            visibility = View.GONE
            setPadding(dp(7), dp(7), dp(7), dp(7))
            setOnClickListener {
                searchInput.setText("")
            }
        }
        searchRow.addView(clearSearch)
        headerWrap.addView(
            searchRow,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(14)
            },
        )

        // Sort chips
        val sortRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, 0)
        }
        Sort.entries.forEachIndexed { index, option ->
            val chip = TextView(this).apply {
                text = option.label
                textSize = 11.5f
                gravity = Gravity.CENTER
                includeFontPadding = false
                setPadding(dp(4), dp(9), dp(4), dp(9))
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    if (sort != option) {
                        sort = option
                        scrollView.scrollTo(0, 0)
                        render()
                    }
                }
            }
            sortChips[option] = chip
            sortRow.addView(
                chip,
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (index < Sort.entries.size - 1) rightMargin = dp(6)
                },
            )
        }
        headerWrap.addView(sortRow)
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
    }

    private fun scheduleRefresh() {
        if (refreshPosted) return
        refreshPosted = true
        handler.postDelayed(refreshRunnable, 180)
    }

    private fun styleSortChip(chip: TextView, selected: Boolean) {
        chip.setTextColor(if (selected) palette.accent else palette.muted)
        chip.typeface = Typeface.create(
            "sans-serif-medium",
            if (selected) Typeface.BOLD else Typeface.NORMAL,
        )
        chip.background = if (selected) {
            roundedDrawable(palette.selectedBg, 14, palette.accent)
        } else {
            roundedDrawable(palette.panel, 14, palette.line)
        }
    }

    private fun render() {
        if (!::listContainer.isInitialized) return
        renderVersion++
        val version = renderVersion
        sortChips.forEach { (option, chip) -> styleSortChip(chip, option == sort) }

        val all = DownloadManager.snapshot()
            .filter { it.status == DownloadStatus.COMPLETED && isLibraryMedia(it) }
        val totalBytes = all.sumOf { it.sizeBytes.coerceAtLeast(0L) }
        val needle = query.lowercase(Locale.US)
        val filtered = all.filter { task ->
            needle.isEmpty() ||
                task.title.lowercase(Locale.US).contains(needle) ||
                task.uploader.lowercase(Locale.US).contains(needle) ||
                task.source.lowercase(Locale.US).contains(needle) ||
                task.outputName.lowercase(Locale.US).contains(needle)
        }
        val sorted = when (sort) {
            Sort.NEWEST -> filtered.sortedByDescending { it.completedAt }
            Sort.OLDEST -> filtered.sortedBy { it.completedAt }
            Sort.LARGEST -> filtered.sortedByDescending { it.sizeBytes }
            Sort.NAME -> filtered.sortedBy { it.title.ifBlank { it.outputName }.lowercase(Locale.US) }
        }

        subtitle.text = when {
            all.isEmpty() -> "Your saved videos"
            needle.isNotEmpty() -> "${sorted.size} result${if (sorted.size == 1) "" else "s"} for \"$query\""
            else -> "${all.size} video${if (all.size == 1) "" else "s"} · ${MediaPublisher.formatBytes(totalBytes)}"
        }

        val scrollY = scrollView.scrollY
        listContainer.removeAllViews()
        if (sorted.isEmpty()) {
            val (title, body) = if (all.isEmpty()) {
                "Your library is empty" to
                    "Download a video from Home and it will appear here with a thumbnail, ready to play, share or delete."
            } else {
                "No matches" to
                    "Nothing in your library matches \"$query\". Try a different word or clear the search."
            }
            listContainer.addView(
                emptyBlock(R.drawable.ic_library, title, body, palette),
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
            )
        } else {
            sorted.forEach { addItemCard(it, version) }
        }
        scrollView.post { scrollView.scrollTo(0, scrollY.coerceAtLeast(0)) }
    }

    private fun addItemCard(task: DownloadTask, version: Int) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedDrawable(palette.panel, 20, palette.line)
            setPadding(dp(10), dp(10), dp(10), dp(10))
        }
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        // Thumbnail
        val thumbFrame = FrameLayout(this).apply {
            background = roundedDrawable(palette.panelAlt, 14)
            clipToOutline = true
            layoutParams = LinearLayout.LayoutParams(dp(116), dp(82))
        }
        val image = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            )
        }
        thumbFrame.addView(image)
        val placeholder = ImageView(this).apply {
            setImageResource(if (isAudio(task)) R.drawable.ic_nav_downloads else R.drawable.ic_play_circle)
            imageTintList = android.content.res.ColorStateList.valueOf(((palette.accent and 0x00FFFFFF) or 0xBF000000.toInt()))
            layoutParams = FrameLayout.LayoutParams(dp(30), dp(30), Gravity.CENTER)
        }
        thumbFrame.addView(placeholder)
        val playBadge = ImageView(this).apply {
            setImageResource(R.drawable.ic_play)
            imageTintList = android.content.res.ColorStateList.valueOf(0xFFFFFFFF.toInt())
            background = roundedDrawable(0x88000000.toInt(), 20)
            setPadding(dp(7), dp(7), dp(7), dp(7))
            layoutParams = FrameLayout.LayoutParams(dp(34), dp(34), Gravity.CENTER)
        }
        thumbFrame.addView(playBadge)
        if (task.durationSeconds > 0) {
            val duration = TextView(this).apply {
                text = formatTime(task.durationSeconds * 1000L)
                textSize = 10f
                setTextColor(0xFFFFFFFF.toInt())
                background = roundedDrawable(0xAA000000.toInt(), 6)
                setPadding(dp(5), dp(2), dp(5), dp(2))
                includeFontPadding = false
            }
            thumbFrame.addView(
                duration,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.BOTTOM or Gravity.END,
                ).apply { setMargins(dp(5), dp(5), dp(5), dp(5)) },
            )
        }
        top.addView(thumbFrame)

        // Title + meta
        val info = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, dp(2), 0)
            isClickable = true
            isFocusable = true
            setOnClickListener {
                startActivity(
                    Intent(this@GalleryActivity, PlayerActivity::class.java)
                        .putExtra(PlayerActivity.EXTRA_TASK_ID, task.id),
                )
            }
        }
        info.addView(
            uiLabel(task.title.ifBlank { task.outputName.ifBlank { "Video" } }, 14.5f, palette.text, bold = true).apply {
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
                setLineSpacing(dp(1).toFloat(), 1f)
            },
        )
        val dateText = formatShortDate(task.completedAt)
        val meta = listOf(
            MediaPublisher.formatBytes(task.sizeBytes),
            dateText,
        ).filter { it.isNotBlank() }.joinToString(" · ")
        info.addView(
            uiLabel(meta, 11.5f, palette.muted).apply {
                setPadding(0, dp(4), 0, 0)
                maxLines = 2
            },
        )
        val extra = buildList {
            if (task.optionLabel.isNotBlank()) add(task.optionLabel)
            if (task.source.isNotBlank()) add(task.source)
            if (task.withSubtitles) add("Subtitles")
        }.joinToString(" · ")
        if (extra.isNotBlank()) {
            info.addView(
                uiLabel(extra, 11f, palette.muted).apply {
                    setPadding(0, dp(3), 0, 0)
                    maxLines = 2
                    ellipsize = TextUtils.TruncateAt.END
                },
            )
        }
        top.addView(info, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        card.addView(top)

        // Actions: Play / Share / Delete
        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, 0)
        }
        actions.addView(
            uiButton("Play", palette, primary = true).apply {
                textSize = 13f
                minHeight = dp(40)
                minimumHeight = dp(40)
                setOnClickListener {
                    startActivity(
                        Intent(this@GalleryActivity, PlayerActivity::class.java)
                            .putExtra(PlayerActivity.EXTRA_TASK_ID, task.id),
                    )
                }
            },
            weightedParams(1f, 8),
        )
        val canShare = StorageTools.canShare(task)
        actions.addView(
            uiButton("Share", palette, primary = false).apply {
                textSize = 13f
                minHeight = dp(40)
                minimumHeight = dp(40)
                isEnabled = canShare
                alpha = if (canShare) 1f else 0.45f
                setOnClickListener {
                    if (!StorageTools.shareTask(this@GalleryActivity, task)) {
                        Toast.makeText(this@GalleryActivity, "Couldn't share that file", Toast.LENGTH_SHORT).show()
                    }
                }
            },
            weightedParams(1f, 8),
        )
        actions.addView(
            uiButton("Delete", palette, primary = false).apply {
                textSize = 13f
                minHeight = dp(40)
                minimumHeight = dp(40)
                setTextColor(palette.danger)
                setOnClickListener { confirmDelete(task) }
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )
        card.addView(actions)

        listContainer.addView(
            card,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(10)
            },
        )

        // Load thumbnail asynchronously; only apply if this render is still current.
        loadThumbnail(task, image, placeholder, version)
    }

    private fun confirmDelete(task: DownloadTask) {
        AlertDialog.Builder(this)
            .setTitle("Delete video?")
            .setMessage(
                "\"${task.title.ifBlank { task.outputName.ifBlank { "Video" } }}\" will be permanently " +
                    "deleted from your device and removed from your library. This can't be undone.",
            )
            .setPositiveButton("Delete") { _, _ -> deleteTask(task) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun deleteTask(task: DownloadTask) {
        Thread {
            val deleted = StorageTools.deleteTaskFile(applicationContext, task)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (deleted) {
                    DownloadManager.remove(task.id)
                    Toast.makeText(this, "Video deleted", Toast.LENGTH_SHORT).show()
                    scheduleRefresh()
                } else {
                    Toast.makeText(
                        this,
                        "Couldn't delete the file. It may already be gone or the folder is unavailable.",
                        Toast.LENGTH_LONG,
                    ).show()
                }
            }
        }.start()
    }

    private fun loadThumbnail(task: DownloadTask, imageView: ImageView, placeholder: ImageView, version: Int) {
        Thread {
            var bitmap: Bitmap? = null
            try {
                if (task.outputUri.startsWith("content://") && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    bitmap = contentResolver.loadThumbnail(
                        Uri.parse(task.outputUri),
                        Size(dp(360), dp(260)),
                        null,
                    )
                }
            } catch (_: Exception) {
                bitmap = null
            }
            if (bitmap == null) {
                try {
                    val cacheDir = File(File(cacheDir, "thumbs").apply { mkdirs() }, "${task.id}.media")
                    val file = MediaPublisher.materialize(this, task.outputUri, task.outputPath, cacheDir)
                    val retriever = MediaMetadataRetriever()
                    try {
                        retriever.setDataSource(file.absolutePath)
                        bitmap = retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    } finally {
                        try {
                            retriever.release()
                        } catch (_: Exception) {
                        }
                    }
                } catch (_: Exception) {
                }
            }
            val loaded = bitmap
            if (loaded != null) {
                runOnUiThread {
                    if (isFinishing || isDestroyed || version != renderVersion) return@runOnUiThread
                    imageView.setImageBitmap(loaded)
                    placeholder.visibility = View.GONE
                }
            }
        }.start()
    }

    private fun isLibraryMedia(task: DownloadTask): Boolean {
        val mime = task.outputMime.lowercase(Locale.US)
        if (mime.startsWith("video/") || mime.startsWith("audio/")) return true
        if (mime.isNotBlank() && mime != "application/octet-stream") return false
        val name = task.outputName.lowercase(Locale.US)
        return listOf(".mp4", ".mkv", ".webm", ".mov", ".m4v", ".avi", ".3gp", ".mp3", ".m4a", ".opus", ".wav", ".aac", ".ogg")
            .any { name.endsWith(it) }
    }

    private fun isAudio(task: DownloadTask): Boolean {
        val mime = task.outputMime.lowercase(Locale.US)
        if (mime.startsWith("audio/")) return true
        if (mime.startsWith("video/")) return false
        val name = task.outputName.lowercase(Locale.US)
        return listOf(".mp3", ".m4a", ".opus", ".wav", ".aac", ".ogg").any { name.endsWith(it) }
    }

    private fun formatTime(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        val h = totalSec / 3600
        val m = (totalSec % 3600) / 60
        val s = totalSec % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s) else String.format(Locale.US, "%d:%02d", m, s)
    }
}

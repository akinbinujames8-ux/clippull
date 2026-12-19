package com.clippull.app

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.TextUtils
import android.util.Size
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.io.File
import java.util.Locale

class GalleryActivity : Activity() {
    private lateinit var palette: Palette
    private lateinit var grid: LinearLayout
    private lateinit var subtitle: TextView
    private lateinit var emptyView: LinearLayout
    private var refreshPosted = false
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private val listener = DownloadManager.Listener { scheduleRefresh() }
    private val refreshRunnable = Runnable {
        refreshPosted = false
        render()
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
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(palette.bg)
            setPadding(dp(16), dp(18), dp(16), dp(10))
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(
            uiButton("‹ Home", palette, primary = false).apply {
                setOnClickListener { finish() }
            },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT),
        )
        header.addView(
            uiLabel("Gallery", 22f, palette.text, bold = true).apply { setPadding(dp(14), 0, 0, 0) },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )
        header.addView(
            uiButton("Downloads", palette, primary = false).apply {
                textSize = 13f
                minHeight = dp(36)
                minimumHeight = dp(36)
                setOnClickListener {
                    startActivity(Intent(this@GalleryActivity, DownloadsActivity::class.java))
                }
            },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT),
        )
        root.addView(header)

        subtitle = uiLabel("", 13f, palette.muted).apply {
            setPadding(0, dp(10), 0, dp(6))
        }
        root.addView(subtitle)

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(6), 0, dp(20))
        }
        emptyView = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(18), dp(60), dp(18), dp(24))
            visibility = View.GONE
        }
        emptyView.addView(uiLabel("No videos yet", 17f, palette.text, bold = true))
        emptyView.addView(
            uiLabel(
                "Downloaded videos appear here with thumbnails. Tap one to play it inside clippull, or trim it into a shorter clip.",
                13f,
                palette.muted,
            ).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(0, dp(8), 0, 0)
            },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
        )
        container.addView(emptyView)
        grid = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        container.addView(
            grid,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
        )
        scroll.addView(
            container,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
        )
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
    }

    private fun scheduleRefresh() {
        if (refreshPosted) return
        refreshPosted = true
        handler.postDelayed(refreshRunnable, 180)
    }

    private fun render() {
        val videos = DownloadManager.snapshot()
            .filter { it.status == DownloadStatus.COMPLETED && isVideo(it) }
            .sortedByDescending { it.completedAt }
        subtitle.text = if (videos.isEmpty()) {
            "Your downloaded videos"
        } else {
            "${videos.size} video${if (videos.size == 1) "" else "s"} · tap to play"
        }
        val scrollY = grid.top
        grid.removeAllViews()
        emptyView.visibility = if (videos.isEmpty()) View.VISIBLE else View.GONE
        if (videos.isEmpty()) return

        var index = 0
        while (index < videos.size) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, 0, 0, dp(10))
            }
            for (column in 0 until 2) {
                val task = videos.getOrNull(index + column)
                if (task == null) {
                    row.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
                } else {
                    val cell = buildCell(task)
                    row.addView(
                        cell,
                        LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                            rightMargin = if (column == 0) dp(8) else 0
                        },
                    )
                }
            }
            grid.addView(row)
            index += 2
        }
    }

    private fun buildCell(task: DownloadTask): LinearLayout {
        val cell = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedDrawable(palette.panel, 14, palette.line)
            setPadding(dp(8), dp(8), dp(8), dp(8))
            isClickable = true
            isFocusable = true
            setOnClickListener {
                startActivity(
                    Intent(this@GalleryActivity, PlayerActivity::class.java)
                        .putExtra(PlayerActivity.EXTRA_TASK_ID, task.id),
                )
            }
        }
        val thumbFrame = FrameLayout(this).apply {
            background = roundedDrawable(if (palette.isLight) 0xFFE7ECE2.toInt() else 0xFF000000.toInt(), 10)
            clipToOutline = true
        }
        val image = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            )
        }
        thumbFrame.addView(image)
        val play = TextView(this).apply {
            text = "▶"
            textSize = 24f
            setTextColor(0xFFFFFFFF.toInt())
            gravity = Gravity.CENTER
            background = roundedDrawable(0x66000000, 24)
        }
        thumbFrame.addView(
            play,
            FrameLayout.LayoutParams(dp(42), dp(42), Gravity.CENTER),
        )
        if (task.durationSeconds > 0) {
            val duration = TextView(this).apply {
                text = formatTime(task.durationSeconds * 1000L)
                textSize = 11f
                setTextColor(0xFFFFFFFF.toInt())
                background = roundedDrawable(0xAA000000.toInt(), 6)
                setPadding(dp(5), dp(2), dp(5), dp(2))
            }
            thumbFrame.addView(
                duration,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.BOTTOM or Gravity.END,
                ).apply {
                    setMargins(dp(6), dp(6), dp(6), dp(6))
                },
            )
        }
        cell.addView(
            thumbFrame,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(112)),
        )
        cell.addView(
            uiLabel(task.title.ifBlank { task.outputName.ifBlank { "Video" } }, 13f, palette.text, bold = true).apply {
                setPadding(0, dp(8), 0, 0)
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            },
        )
        cell.addView(
            uiLabel(MediaPublisher.formatBytes(task.sizeBytes), 11f, palette.muted).apply {
                setPadding(0, dp(3), 0, 0)
            },
        )
        loadThumbnail(task, image)
        return cell
    }

    private fun loadThumbnail(task: DownloadTask, imageView: ImageView) {
        Thread {
            var bitmap: Bitmap? = null
            try {
                if (task.outputUri.startsWith("content://") && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    bitmap = contentResolver.loadThumbnail(
                        Uri.parse(task.outputUri),
                        Size(dp(360), dp(220)),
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
                    if (!isFinishing && !isDestroyed) imageView.setImageBitmap(loaded)
                }
            }
        }.start()
    }

    private fun isVideo(task: DownloadTask): Boolean {
        val mime = task.outputMime.lowercase(Locale.US)
        if (mime.startsWith("video/")) return true
        if (mime.startsWith("audio/")) return false
        val name = task.outputName.lowercase(Locale.US)
        return name.endsWith(".mp4") || name.endsWith(".mkv") || name.endsWith(".webm") ||
            name.endsWith(".mov") || name.endsWith(".m4v") || name.endsWith(".avi") || name.endsWith(".3gp")
    }

    private fun formatTime(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        val h = totalSec / 3600
        val m = (totalSec % 3600) / 60
        val s = totalSec % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s) else String.format(Locale.US, "%d:%02d", m, s)
    }
}

package com.clippull.app

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.MediaController
import android.widget.TextView
import android.widget.Toast
import android.widget.VideoView
import java.io.File
import java.util.Locale

class PlayerActivity : Activity() {
    private lateinit var palette: Palette
    private lateinit var videoView: VideoView
    private lateinit var positionView: TextView
    private lateinit var hintView: TextView
    private var task: DownloadTask? = null
    private var prepared = false
    private var fallbackTried = false
    private var pendingSeek = 0
    private var resumeOnReturn = false
    private val handler = Handler(Looper.getMainLooper())
    private val tickRunnable = object : Runnable {
        override fun run() {
            if (::videoView.isInitialized && prepared) {
                try {
                    val pos = videoView.currentPosition
                    val dur = videoView.duration
                    positionView.text = "${formatTime(pos)} / ${formatTime(dur)}"
                } catch (_: Exception) {
                }
                handler.postDelayed(this, 400)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        palette = AppTheme.palette(ThemeMode.from(this))
        AppTheme.applyWindow(this, palette)
        DownloadManager.init(applicationContext)

        val taskId = intent.getStringExtra(EXTRA_TASK_ID).orEmpty()
        task = DownloadManager.task(taskId)
        if (task == null) {
            Toast.makeText(this, "That download is no longer available", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        buildUi()
        startPlayback()
    }

    private fun buildUi() {
        val current = task ?: return
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(if (palette.mode == ThemeMode.LIGHT) palette.bg else 0xFF000000.toInt())
            setPadding(dp(12), dp(14), dp(12), dp(12))
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(
            uiButton("‹ Back", palette, primary = false).apply {
                setOnClickListener { finish() }
            },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT),
        )
        val title = uiLabel(current.title.ifBlank { current.outputName.ifBlank { "Video" } }, 16f, palette.text, bold = true).apply {
            setPadding(dp(10), 0, dp(10), 0)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        header.addView(
            title,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )
        header.addView(
            uiButton("Trim", palette, primary = true).apply {
                setOnClickListener {
                    startActivity(
                        Intent(this@PlayerActivity, TrimActivity::class.java)
                            .putExtra(TrimActivity.EXTRA_TASK_ID, current.id),
                    )
                }
            },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT),
        )
        root.addView(header)

        val videoFrame = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = roundedDrawable(0xFF000000.toInt(), 14)
            setPadding(0, 0, 0, 0)
        }
        videoView = VideoView(this).apply {
            setBackgroundColor(0xFF000000.toInt())
            setMediaController(MediaController(this@PlayerActivity).also { it.setAnchorView(this) })
            setOnPreparedListener { mediaPlayer ->
                prepared = true
                hintView.visibility = View.GONE
                try {
                    mediaPlayer.isLooping = false
                } catch (_: Exception) {
                }
                if (pendingSeek > 0) {
                    seekTo(pendingSeek)
                    pendingSeek = 0
                }
                start()
                handler.removeCallbacks(tickRunnable)
                handler.post(tickRunnable)
            }
            setOnErrorListener { _, _, _ ->
                if (!fallbackTried) {
                    fallbackTried = true
                    playFromMaterializedFile()
                    true
                } else {
                    hintView.text = "Couldn't play this file on this device."
                    hintView.visibility = View.VISIBLE
                    true
                }
            }
            setOnCompletionListener {
                hintView.text = "Finished · tap play to watch again"
                hintView.visibility = View.VISIBLE
            }
        }
        videoFrame.addView(
            videoView,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
        )
        root.addView(
            videoFrame,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply {
                topMargin = dp(12)
            },
        )

        hintView = uiLabel("Tap the video to show playback controls", 12f, palette.muted).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(8), 0, 0)
        }
        root.addView(hintView)
        positionView = uiLabel("0:00 / 0:00", 13f, palette.text, bold = true).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(4), 0, dp(4))
        }
        root.addView(positionView)
        val meta = buildString {
            append(current.outputName.ifBlank { "Saved video" })
            if (current.sizeBytes > 0) append(" · ${MediaPublisher.formatBytes(current.sizeBytes)}")
            if (current.withSubtitles) append(" · subtitles saved separately (.srt)")
        }
        root.addView(
            uiLabel(meta, 12f, palette.muted).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            },
        )
        setContentView(root)
    }

    private fun startPlayback() {
        val current = task ?: return
        val uriString = current.outputUri
        val path = current.outputPath
        try {
            if (path.isNotBlank() && File(path).isFile) {
                videoView.setVideoPath(path)
            } else if (uriString.startsWith("content://")) {
                videoView.setVideoURI(Uri.parse(uriString))
            } else if (uriString.startsWith("file://")) {
                val file = File(Uri.parse(uriString).path ?: "")
                if (file.isFile) {
                    videoView.setVideoPath(file.absolutePath)
                } else {
                    playFromMaterializedFile()
                    return
                }
            } else {
                playFromMaterializedFile()
                return
            }
        } catch (_: Exception) {
            playFromMaterializedFile()
        }
    }

    private fun playFromMaterializedFile() {
        val current = task ?: return
        Thread {
            var file: File? = null
            var failure: String? = null
            try {
                val target = File(File(cacheDir, "playback").apply { mkdirs() }, "${current.id}.media")
                file = MediaPublisher.materialize(this, current.outputUri, current.outputPath, target)
            } catch (error: Exception) {
                failure = error.message
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                val local = file
                if (local != null) {
                    try {
                        prepared = false
                        videoView.setVideoPath(local.absolutePath)
                    } catch (error: Exception) {
                        hintView.text = "Couldn't play this file: ${error.message ?: failure ?: "unknown error"}"
                        hintView.visibility = View.VISIBLE
                    }
                } else {
                    hintView.text = failure ?: "Couldn't open the saved file."
                    hintView.visibility = View.VISIBLE
                }
            }
        }.start()
    }

    override fun onPause() {
        super.onPause()
        if (::videoView.isInitialized) {
            try {
                pendingSeek = videoView.currentPosition
                resumeOnReturn = videoView.isPlaying
                videoView.pause()
            } catch (_: Exception) {
            }
        }
        handler.removeCallbacks(tickRunnable)
    }

    override fun onResume() {
        super.onResume()
        if (::videoView.isInitialized && prepared && resumeOnReturn) {
            try {
                videoView.seekTo(pendingSeek)
                videoView.start()
            } catch (_: Exception) {
            }
            resumeOnReturn = false
            handler.removeCallbacks(tickRunnable)
            handler.post(tickRunnable)
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        if (::videoView.isInitialized) {
            try {
                videoView.stopPlayback()
            } catch (_: Exception) {
            }
        }
        super.onDestroy()
    }

    private fun formatTime(ms: Int): String {
        val total = (ms / 1000).coerceAtLeast(0)
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s) else String.format(Locale.US, "%d:%02d", m, s)
    }

    companion object {
        const val EXTRA_TASK_ID = "task_id"
    }
}

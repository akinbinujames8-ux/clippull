package com.clippull.app

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.MediaController
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import android.widget.VideoView
import java.io.File
import java.util.Locale

class TrimActivity : Activity() {
    private lateinit var palette: Palette
    private var task: DownloadTask? = null
    private lateinit var videoView: VideoView
    private lateinit var startInput: EditText
    private lateinit var endInput: EditText
    private lateinit var positionView: TextView
    private lateinit var rangeView: TextView
    private lateinit var statusView: TextView
    private lateinit var progressBar: ProgressBar
    private lateinit var trimButton: android.widget.Button
    private var durationMs = 0L
    private var fallbackTried = false
    private var trimming = false
    private val handler = Handler(Looper.getMainLooper())
    private val tickRunnable = object : Runnable {
        override fun run() {
            if (::videoView.isInitialized) {
                try {
                    val pos = videoView.currentPosition
                    val dur = if (videoView.duration > 0) videoView.duration.toLong() else durationMs
                    positionView.text = "Now: ${formatTime(pos.toLong())} / ${formatTime(dur)}"
                } catch (_: Exception) {
                }
                handler.postDelayed(this, 300)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        palette = AppTheme.palette(ThemeMode.from(this))
        AppTheme.applyWindow(this, palette)
        DownloadManager.init(applicationContext)
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P &&
            checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
        ) {
            try {
                requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), 4201)
            } catch (_: Exception) {
            }
        }
        task = DownloadManager.task(intent.getStringExtra(EXTRA_TASK_ID).orEmpty())
        if (task == null) {
            Toast.makeText(this, "That download is no longer available", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        buildUi()
        loadDurationAndPreview()
    }

    private fun buildUi() {
        val current = task ?: return
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(palette.bg)
            setPadding(dp(16), dp(16), dp(16), dp(14))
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
        header.addView(
            uiLabel("Trim clip", 20f, palette.text, bold = true).apply { setPadding(dp(12), 0, 0, 0) },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )
        root.addView(header)
        root.addView(
            uiLabel(current.title.ifBlank { current.outputName.ifBlank { "Video" } }, 13f, palette.muted).apply {
                setPadding(0, dp(6), 0, dp(8))
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            },
        )

        val videoFrame = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedDrawable(0xFF000000.toInt(), 12)
        }
        videoView = VideoView(this).apply {
            setBackgroundColor(0xFF000000.toInt())
            setMediaController(MediaController(this@TrimActivity).also { it.setAnchorView(this) })
            setOnPreparedListener { mp ->
                if (durationMs <= 0L && mp.duration > 0) durationMs = mp.duration.toLong()
                if (startInput.text.isBlank()) startInput.setText(formatTime(0L))
                if (endInput.text.isBlank() || parseTimeToMs(endInput.text.toString()) <= 0L) {
                    endInput.setText(formatTime(durationMs))
                }
                updateRangeLabel()
                handler.removeCallbacks(tickRunnable)
                handler.post(tickRunnable)
            }
            setOnErrorListener { _, _, _ ->
                if (!fallbackTried) {
                    fallbackTried = true
                    preparePreviewFromCache()
                    true
                } else {
                    setStatus("Couldn't preview this file, but trimming may still work.", error = true)
                    true
                }
            }
        }
        videoFrame.addView(
            videoView,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(210)),
        )
        root.addView(videoFrame, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        positionView = uiLabel("Tap the preview to show playback controls", 12f, palette.muted).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(6), 0, 0)
        }
        root.addView(positionView)

        val setRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, 0)
        }
        setRow.addView(
            uiButton("Set start here", palette, primary = false).apply {
                textSize = 13f
                setOnClickListener { captureCurrentPosition(isStart = true) }
            },
            weightedParams(1f, 8),
        )
        setRow.addView(
            uiButton("Set end here", palette, primary = false).apply {
                textSize = 13f
                setOnClickListener { captureCurrentPosition(isStart = false) }
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )
        root.addView(setRow)

        val fields = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, 0)
        }
        fields.addView(
            fieldColumn("Start (m:ss.s)", isStart = true),
            weightedParams(1f, 8),
        )
        fields.addView(
            fieldColumn("End (m:ss.s)", isStart = false),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )
        root.addView(fields)

        val watcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                updateRangeLabel()
            }
        }
        startInput.addTextChangedListener(watcher)
        endInput.addTextChangedListener(watcher)

        rangeView = uiLabel("", 13f, palette.text, bold = true).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(12), 0, 0)
        }
        root.addView(rangeView)

        trimButton = uiButton("Trim & save", palette, primary = true).apply {
            setOnClickListener { startTrim() }
        }
        root.addView(
            trimButton,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(12)
            },
        )

        progressBar = ProgressBar(this).apply {
            visibility = View.GONE
            indeterminateTintList = android.content.res.ColorStateList.valueOf(palette.accent)
        }
        root.addView(
            progressBar,
            LinearLayout.LayoutParams(dp(28), dp(28)).apply {
                topMargin = dp(10)
                gravity = Gravity.CENTER_HORIZONTAL
            },
        )
        statusView = uiLabel("Play or scrub to the cut point, then tap Set start here / Set end here. The trimmed copy is saved as a new file.", 12f, palette.muted).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(8), 0, 0)
        }
        root.addView(statusView)
        setContentView(root)
    }

    private fun fieldColumn(labelText: String, isStart: Boolean): LinearLayout {
        val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        column.addView(uiLabel(labelText, 12f, palette.muted, bold = true))
        val input = EditText(this).apply {
            textSize = 15f
            setTextColor(palette.text)
            setHintTextColor(palette.muted)
            inputType = InputType.TYPE_CLASS_TEXT
            isSingleLine = true
            background = roundedDrawable(palette.panelAlt, 10, palette.line)
            setPadding(dp(10), dp(10), dp(10), dp(10))
            setText("")
        }
        column.addView(
            input,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(4)
            },
        )
        if (isStart) startInput = input else endInput = input
        return column
    }

    private fun loadDurationAndPreview() {
        val current = task ?: return
        if (current.durationSeconds > 0) durationMs = current.durationSeconds * 1000L
        Thread {
            var detected = current.durationSeconds * 1000L
            val retriever = android.media.MediaMetadataRetriever()
            try {
                if (current.outputPath.isNotBlank() && File(current.outputPath).isFile) {
                    retriever.setDataSource(current.outputPath)
                } else if (current.outputUri.startsWith("content://")) {
                    retriever.setDataSource(this, Uri.parse(current.outputUri))
                }
                val raw = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)
                val parsed = raw?.toLongOrNull() ?: 0L
                if (parsed > 0) detected = parsed
            } catch (_: Exception) {
            } finally {
                try {
                    retriever.release()
                } catch (_: Exception) {
                }
            }
            val duration = detected
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                durationMs = duration
                if (endInput.text.isBlank() || parseTimeToMs(endInput.text.toString()) <= 0L) {
                    endInput.setText(formatTime(duration))
                }
                updateRangeLabel()
                playPreview()
            }
        }.start()
    }

    private fun playPreview() {
        val current = task ?: return
        try {
            when {
                current.outputPath.isNotBlank() && File(current.outputPath).isFile ->
                    videoView.setVideoPath(current.outputPath)
                current.outputUri.startsWith("content://") ->
                    videoView.setVideoURI(Uri.parse(current.outputUri))
                current.outputUri.startsWith("file://") -> {
                    val file = File(Uri.parse(current.outputUri).path ?: "")
                    if (file.isFile) videoView.setVideoPath(file.absolutePath) else preparePreviewFromCache()
                }
                else -> preparePreviewFromCache()
            }
        } catch (_: Exception) {
            preparePreviewFromCache()
        }
    }

    private fun preparePreviewFromCache() {
        val current = task ?: return
        Thread {
            var file: File? = null
            try {
                file = MediaPublisher.materialize(
                    this,
                    current.outputUri,
                    current.outputPath,
                    File(File(cacheDir, "trim-preview").apply { mkdirs() }, "${current.id}.media"),
                )
            } catch (_: Exception) {
            }
            val local = file
            runOnUiThread {
                if (local != null && !isFinishing && !isDestroyed) {
                    try {
                        videoView.setVideoPath(local.absolutePath)
                    } catch (_: Exception) {
                    }
                }
            }
        }.start()
    }

    private fun captureCurrentPosition(isStart: Boolean) {
        if (::videoView.isInitialized) {
            try {
                videoView.pause()
                val pos = videoView.currentPosition.toLong().coerceAtLeast(0L)
                if (isStart) startInput.setText(formatTime(pos)) else endInput.setText(formatTime(pos))
                updateRangeLabel()
            } catch (_: Exception) {
            }
        }
    }

    private fun updateRangeLabel() {
        if (!::rangeView.isInitialized) return
        val start = parseTimeToMs(startInput.text.toString())
        val end = parseTimeToMs(endInput.text.toString())
        rangeView.text = if (start >= 0 && end > start) {
            "Clip: ${formatTime(start)} → ${formatTime(end)}  (${formatTime(end - start)})"
        } else {
            "Set a valid start and end time"
        }
        rangeView.setTextColor(if (start >= 0 && end > start) palette.accent else palette.danger)
    }

    private fun parseTimeToMs(raw: String): Long {
        val text = raw.trim().replace(',', '.')
        if (text.isEmpty()) return -1L
        return try {
            if (text.contains(":")) {
                val parts = text.split(":")
                if (parts.size !in 2..3) return -1L
                val hours = if (parts.size == 3) parts[0].toDouble() else 0.0
                val minutes = parts[parts.size - 2].toDouble()
                val seconds = parts[parts.size - 1].toDouble()
                if (hours < 0 || minutes < 0 || seconds < 0) return -1L
                ((hours * 3600.0 + minutes * 60.0 + seconds) * 1000.0).toLong()
            } else {
                (text.toDouble() * 1000.0).toLong()
            }
        } catch (_: Exception) {
            -1L
        }
    }

    private fun formatTime(ms: Long): String {
        val clamped = ms.coerceAtLeast(0L)
        val totalSec = clamped / 1000.0
        val h = (totalSec / 3600).toInt()
        val m = ((totalSec % 3600) / 60).toInt()
        val s = totalSec % 60
        return if (h > 0) {
            String.format(Locale.US, "%d:%02d:%04.1f", h, m, s)
        } else {
            String.format(Locale.US, "%d:%04.1f", m, s)
        }
    }

    private fun setStatus(message: String, error: Boolean = false) {
        statusView.text = message
        statusView.setTextColor(if (error) palette.danger else palette.muted)
    }

    private fun startTrim() {
        if (trimming) return
        val current = task ?: return
        val start = parseTimeToMs(startInput.text.toString())
        val end = parseTimeToMs(endInput.text.toString())
        if (start < 0 || end < 0) {
            setStatus("Enter start and end times like 0:05.0 and 0:20.0.", error = true)
            return
        }
        if (end <= start) {
            setStatus("End time must be after the start time.", error = true)
            return
        }
        if (end - start < 300L) {
            setStatus("Pick a clip at least 0.3 seconds long.", error = true)
            return
        }
        trimming = true
        trimButton.isEnabled = false
        progressBar.visibility = View.VISIBLE
        setStatus("Trimming ${formatTime(start)} → ${formatTime(end)}… this can take a little while.")
        try {
            videoView.pause()
        } catch (_: Exception) {
        }

        Thread {
            var saved: Pair<String, PublishedFile>? = null
            var failure: String? = null
            var sourceFileForCleanup: File? = null
            val workDir = File(cacheDir, "trim-work-${System.currentTimeMillis()}").apply { mkdirs() }
            try {
                val sourceFile = MediaPublisher.materialize(
                    this,
                    current.outputUri,
                    current.outputPath,
                    File(
                        File(cacheDir, "trim-src/${current.id}").apply { mkdirs() },
                        MediaPublisher.sanitizeFilename(current.outputName) ?: "${current.id}.mp4",
                    ),
                )
                if (sourceFile.absolutePath.startsWith(cacheDir.absolutePath)) {
                    sourceFileForCleanup = sourceFile
                }
                val trimmed = FfmpegTrimmer.trim(
                    context = this,
                    input = sourceFile,
                    workDir = workDir,
                    startMs = start,
                    endMs = end,
                    kind = current.kind,
                )
                val published = MediaPublisher.publish(this, trimmed)
                val newId = DownloadManager.addTrimmedResult(
                    context = this,
                    source = current,
                    published = published,
                    bytes = trimmed.length(),
                    trimStartMs = start,
                    trimEndMs = end,
                )
                saved = newId to published
            } catch (error: Exception) {
                failure = friendlyError(error)
            } finally {
                try {
                    workDir.deleteRecursively()
                } catch (_: Exception) {
                }
                try {
                    sourceFileForCleanup?.delete()
                } catch (_: Exception) {
                }
            }
            val outcome = saved
            val errorMessage = failure
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                trimming = false
                trimButton.isEnabled = true
                progressBar.visibility = View.GONE
                if (outcome != null) {
                    val (newId, published) = outcome
                    setStatus("Saved ${published.displayName} to ${published.location}.")
                    AlertDialog.Builder(this)
                        .setTitle("Clip saved")
                        .setMessage("${published.displayName}\nSaved to ${published.location}")
                        .setPositiveButton("Play") { _, _ ->
                            startActivity(
                                Intent(this, PlayerActivity::class.java)
                                    .putExtra(PlayerActivity.EXTRA_TASK_ID, newId),
                            )
                            finish()
                        }
                        .setNegativeButton("Done") { _, _ -> finish() }
                        .show()
                } else {
                    setStatus(errorMessage ?: "Couldn't trim this clip.", error = true)
                }
            }
        }.start()
    }

    override fun onPause() {
        super.onPause()
        if (::videoView.isInitialized) {
            try {
                videoView.pause()
            } catch (_: Exception) {
            }
        }
        handler.removeCallbacks(tickRunnable)
    }

    override fun onResume() {
        super.onResume()
        if (::videoView.isInitialized) {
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

    companion object {
        const val EXTRA_TASK_ID = "task_id"
    }
}

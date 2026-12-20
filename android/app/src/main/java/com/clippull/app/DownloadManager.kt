package com.clippull.app

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.content.ContextCompat
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList

enum class DownloadStatus(val key: String) {
    QUEUED("queued"),
    DOWNLOADING("downloading"),
    MERGING("merging"),
    PAUSED("paused"),
    COMPLETED("completed"),
    FAILED("failed");

    companion object {
        fun fromKey(key: String): DownloadStatus =
            entries.firstOrNull { it.key == key } ?: FAILED
    }
}

data class DownloadTask(
    val id: String,
    val url: String,
    val title: String,
    val uploader: String,
    val source: String,
    val optionLabel: String,
    val kind: String,
    val height: Int?,
    val isHd: Boolean,
    val status: DownloadStatus,
    val progress: Int = 0,
    val speed: String = "",
    val etaSeconds: Long = -1L,
    val message: String = "",
    val outputName: String = "",
    val outputUri: String = "",
    val outputPath: String = "",
    val outputMime: String = "",
    val sizeBytes: Long = 0L,
    val error: String = "",
    val createdAt: Long = 0L,
    val completedAt: Long = 0L,
    val withSubtitles: Boolean = false,
    val subtitleLangs: String = "",
    val taskDir: String = "",
    val infoFile: String = "",
    val processId: String = "",
    val attempt: Int = 0,
    val trimStartMs: Long = -1L,
    val trimEndMs: Long = -1L,
    val durationSeconds: Int = 0,
)

data class NewDownload(
    val url: String,
    val title: String,
    val uploader: String,
    val source: String,
    val optionLabel: String,
    val kind: String,
    val height: Int?,
    val isHd: Boolean,
    val infoFile: File?,
    val withSubtitles: Boolean,
    val subtitleLangs: String,
    val trimStartMs: Long = -1L,
    val trimEndMs: Long = -1L,
    val durationSeconds: Int = 0,
)

data class DownloadStats(val files: Long, val bytes: Long)

object DownloadManager {
    fun interface Listener {
        fun onDownloadsChanged()
    }

    private const val PREFS = "clippull_downloads"
    private const val KEY_TASKS = "tasks"
    private const val KEY_TOTAL_FILES = "total_files"
    private const val KEY_TOTAL_BYTES = "total_bytes"
    private const val MAX_HISTORY = 100
    private const val COMPLETED_CHANNEL_ID = "vidzora_completed"

    private val lock = Any()
    private val engineLock = Any()
    private val listeners = CopyOnWriteArrayList<Listener>()
    private val handler = Handler(Looper.getMainLooper())
    private val pauseRequests = mutableSetOf<String>()
    private val cancelRequests = mutableSetOf<String>()
    private val tasks = mutableListOf<DownloadTask>()
    private var appContext: Context? = null
    private var loaded = false
    private var workerRunning = false
    private var engineReady = false
    private var networkCallbackRegistered = false
    private var totalFiles = 0L
    private var totalBytes = 0L

    private val percentRegex = Regex("""\[download]\s+(\d+(?:\.\d+)?)%""")
    private val speedRegex = Regex("""\bat\s+([0-9.]+\s*[KMGTP]?i?B/s)""")
    private val etaRegex = Regex("""ETA\s+(?:(\d+):)?(\d+):(\d+)""")
    private val intermediateRegex = Regex("""\.f[0-9A-Za-z_-]+\.[A-Za-z0-9]+$""")
    private val NETWORK_ERROR_MARKERS = listOf(
        "unable to download webpage",
        "timed out",
        "timeout",
        "connection reset",
        "connection refused",
        "network is unreachable",
        "name or service not known",
        "failed to resolve",
        "temporary failure in name resolution",
        "http error 5",
        "eof occurred",
        "broken pipe",
    )

    fun init(context: Context) {
        val app = context.applicationContext
        var firstLoad = false
        synchronized(lock) {
            if (loaded) return
            appContext = app
            loadLocked()
            loaded = true
            firstLoad = true
            scheduleLocked()
        }
        if (firstLoad) registerNetworkCallback(app)
        notifyChanged()
    }

    private fun registerNetworkCallback(context: Context) {
        if (networkCallbackRegistered) return
        networkCallbackRegistered = true
        try {
            val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            manager.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    resumeWifiWaiting()
                }

                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    resumeWifiWaiting()
                }
            })
        } catch (_: Exception) {
            networkCallbackRegistered = false
        }
    }

    private fun wifiOnlyEnabled(): Boolean {
        val ctx = appContext ?: return false
        return ctx.appPrefs().getBoolean(PrefsKeys.WIFI_ONLY, false)
    }

    private fun canDownloadNow(): Boolean {
        if (!wifiOnlyEnabled()) return true
        val ctx = appContext ?: return true
        return try {
            val manager = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            manager.isActiveNetworkMetered.not()
        } catch (_: Exception) {
            true
        }
    }

    /**
     * Called after the Wi-Fi-only setting changes. Queued work is held while
     * on metered data and automatically resumed once an unmetered network returns.
     */
    fun onNetworkPolicyChanged() {
        if (!canDownloadNow()) {
            val changed = synchronized(lock) {
                var updated = false
                for (index in tasks.indices) {
                    val task = tasks[index]
                    if (task.status == DownloadStatus.QUEUED) {
                        tasks[index] = task.copy(
                            status = DownloadStatus.PAUSED,
                            speed = "",
                            etaSeconds = -1L,
                            message = "Waiting for Wi-Fi",
                        )
                        updated = true
                    }
                }
                if (updated) persistLocked()
                updated
            }
            if (changed) notifyChanged()
        } else {
            resumeWifiWaiting()
        }
    }

    private fun resumeWifiWaiting() {
        if (!canDownloadNow()) return
        val changed = synchronized(lock) {
            var updated = false
            for (index in tasks.indices) {
                val task = tasks[index]
                if (task.status == DownloadStatus.PAUSED &&
                    task.message.startsWith("Waiting for Wi-Fi")
                ) {
                    tasks[index] = task.copy(status = DownloadStatus.QUEUED, message = "queued")
                    updated = true
                }
            }
            if (updated) {
                persistLocked()
                scheduleLocked()
            }
            updated
        }
        if (changed) notifyChanged()
    }

    fun addListener(listener: Listener) {
        listeners.addIfAbsent(listener)
    }

    fun removeListener(listener: Listener) {
        listeners.remove(listener)
    }

    fun snapshot(): List<DownloadTask> = synchronized(lock) { tasks.toList() }

    fun task(id: String): DownloadTask? = synchronized(lock) { findLocked(id) }

    fun pendingCount(): Int = synchronized(lock) {
        tasks.count { it.status != DownloadStatus.COMPLETED }
    }

    fun isBusy(): Boolean = synchronized(lock) {
        workerRunning || tasks.any {
            it.status == DownloadStatus.QUEUED ||
                it.status == DownloadStatus.DOWNLOADING ||
                it.status == DownloadStatus.MERGING
        }
    }

    fun stats(context: Context): DownloadStats {
        init(context)
        return synchronized(lock) { DownloadStats(totalFiles, totalBytes) }
    }

    fun enqueue(context: Context, request: NewDownload): String {
        init(context)
        val ctx = requireContext()
        val id = UUID.randomUUID().toString()
        val dir = File(File(ctx.cacheDir, "downloads"), id).apply { mkdirs() }
        var copiedInfo = ""
        val sourceInfo = request.infoFile
        if (sourceInfo != null && sourceInfo.isFile) {
            try {
                val target = File(dir, "info.json")
                sourceInfo.copyTo(target, overwrite = true)
                copiedInfo = target.absolutePath
            } catch (_: Exception) {
                copiedInfo = ""
            }
        }
        val task = DownloadTask(
            id = id,
            url = request.url,
            title = request.title.ifBlank { "Video" },
            uploader = request.uploader,
            source = request.source,
            optionLabel = request.optionLabel,
            kind = request.kind,
            height = request.height,
            isHd = request.isHd,
            status = DownloadStatus.QUEUED,
            createdAt = System.currentTimeMillis(),
            withSubtitles = request.withSubtitles,
            subtitleLangs = request.subtitleLangs,
            taskDir = dir.absolutePath,
            infoFile = copiedInfo,
            message = "queued",
            trimStartMs = request.trimStartMs,
            trimEndMs = request.trimEndMs,
            durationSeconds = request.durationSeconds,
        )
        synchronized(lock) {
            tasks.add(0, task)
            trimHistoryLocked()
            persistLocked()
            scheduleLocked()
        }
        notifyChanged()
        return id
    }

    fun redownload(context: Context, task: DownloadTask): String = enqueue(
        context,
        NewDownload(
            url = task.url,
            title = task.title,
            uploader = task.uploader,
            source = task.source,
            optionLabel = task.optionLabel,
            kind = task.kind,
            height = task.height,
            isHd = task.isHd,
            infoFile = null,
            withSubtitles = task.withSubtitles,
            subtitleLangs = task.subtitleLangs,
            trimStartMs = task.trimStartMs,
            trimEndMs = task.trimEndMs,
            durationSeconds = task.durationSeconds,
        ),
    )

    fun clearCompleted() {
        var changed = false
        synchronized(lock) {
            val before = tasks.size
            tasks.removeAll { it.status == DownloadStatus.COMPLETED || it.status == DownloadStatus.FAILED }
            changed = tasks.size != before
            if (changed) persistLocked()
        }
        if (changed) notifyChanged()
    }

    fun pause(id: String) {
        var processToKill: String? = null
        var changed = false
        synchronized(lock) {
            val task = findLocked(id) ?: return
            when (task.status) {
                DownloadStatus.QUEUED -> {
                    replaceLocked(task.copy(status = DownloadStatus.PAUSED, message = "paused"))
                    changed = true
                }
                DownloadStatus.DOWNLOADING, DownloadStatus.MERGING -> {
                    pauseRequests.add(id)
                    replaceLocked(
                        task.copy(
                            status = DownloadStatus.PAUSED,
                            speed = "",
                            etaSeconds = -1L,
                            message = "paused",
                        ),
                    )
                    changed = true
                    processToKill = task.processId
                }
                else -> Unit
            }
            if (changed) persistLocked()
        }
        if (changed) {
            val pid = processToKill
            if (!pid.isNullOrBlank()) {
                Thread {
                    try {
                        YoutubeDL.getInstance().destroyProcessById(pid)
                    } catch (_: Exception) {
                    }
                }.start()
            }
            notifyChanged()
        }
    }

    fun resume(id: String) {
        var changed = false
        synchronized(lock) {
            val task = findLocked(id) ?: return
            if (task.status != DownloadStatus.PAUSED && task.status != DownloadStatus.FAILED) return
            pauseRequests.remove(id)
            cancelRequests.remove(id)
            replaceLocked(
                task.copy(
                    status = DownloadStatus.QUEUED,
                    error = "",
                    speed = "",
                    etaSeconds = -1L,
                    message = "queued",
                ),
            )
            persistLocked()
            scheduleLocked()
            changed = true
        }
        if (changed) notifyChanged()
    }

    fun remove(id: String) {
        var processToKill: String? = null
        var dirToDelete: String? = null
        var changed = false
        synchronized(lock) {
            val task = findLocked(id) ?: return
            tasks.remove(task)
            if (task.status == DownloadStatus.DOWNLOADING || task.status == DownloadStatus.MERGING) {
                cancelRequests.add(id)
                processToKill = task.processId
            } else {
                dirToDelete = task.taskDir
            }
            persistLocked()
            maybeStopServiceLocked()
            changed = true
        }
        if (changed) {
            val dir = dirToDelete
            if (!dir.isNullOrBlank()) cleanupDir(dir)
            val pid = processToKill
            if (!pid.isNullOrBlank()) {
                Thread {
                    try {
                        YoutubeDL.getInstance().destroyProcessById(pid)
                    } catch (_: Exception) {
                    }
                }.start()
            }
            notifyChanged()
        }
    }

    fun recordSaved(context: Context, bytes: Long) {
        init(context)
        synchronized(lock) {
            totalFiles += 1
            totalBytes += bytes.coerceAtLeast(0L)
            persistLocked()
        }
        notifyChanged()
    }

    fun addTrimmedResult(
        context: Context,
        source: DownloadTask,
        published: PublishedFile,
        bytes: Long,
        trimStartMs: Long,
        trimEndMs: Long,
    ): String {
        init(context)
        val id = UUID.randomUUID().toString()
        val task = DownloadTask(
            id = id,
            url = source.url,
            title = source.title,
            uploader = source.uploader,
            source = source.source,
            optionLabel = "Trimmed clip",
            kind = source.kind,
            height = source.height,
            isHd = source.isHd,
            status = DownloadStatus.COMPLETED,
            progress = 100,
            outputName = published.displayName,
            outputUri = published.uriString,
            outputPath = published.path,
            outputMime = published.mime,
            sizeBytes = bytes.coerceAtLeast(0L),
            message = "Trimmed clip saved to ${published.location}",
            createdAt = System.currentTimeMillis(),
            completedAt = System.currentTimeMillis(),
            withSubtitles = false,
            subtitleLangs = "",
            trimStartMs = trimStartMs,
            trimEndMs = trimEndMs,
            durationSeconds = ((trimEndMs - trimStartMs) / 1000L).toInt().coerceAtLeast(0),
        )
        synchronized(lock) {
            tasks.add(0, task)
            totalFiles += 1
            totalBytes += bytes.coerceAtLeast(0L)
            trimHistoryLocked()
            persistLocked()
        }
        notifyChanged()
        return id
    }

    private fun requireContext(): Context =
        appContext ?: throw IllegalStateException("DownloadManager is not initialized")

    private fun loadLocked() {
        val ctx = appContext ?: return
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        totalFiles = prefs.getLong(KEY_TOTAL_FILES, 0L)
        totalBytes = prefs.getLong(KEY_TOTAL_BYTES, 0L)
        tasks.clear()
        val raw = prefs.getString(KEY_TASKS, null)
        if (!raw.isNullOrBlank()) {
            try {
                val array = JSONArray(raw)
                for (index in 0 until array.length()) {
                    val obj = array.optJSONObject(index) ?: continue
                    var task = taskFromJson(obj)
                    if (task.id.isBlank()) continue
                    if (task.status == DownloadStatus.DOWNLOADING || task.status == DownloadStatus.MERGING) {
                        task = task.copy(
                            status = DownloadStatus.PAUSED,
                            speed = "",
                            etaSeconds = -1L,
                            message = "interrupted — tap Resume",
                        )
                    }
                    tasks.add(task)
                }
            } catch (_: Exception) {
            }
        }
        trimHistoryLocked()
        persistLocked()
    }

    private fun scheduleLocked() {
        val ctx = appContext ?: return
        if (workerRunning) return
        if (tasks.none { it.status == DownloadStatus.QUEUED }) return
        workerRunning = true
        DownloadService.start(ctx)
        Thread({ runQueue() }, "vidzora-download-queue").start()
    }

    private fun maybeStopServiceLocked() {
        val ctx = appContext ?: return
        val active = tasks.any {
            it.status == DownloadStatus.QUEUED ||
                it.status == DownloadStatus.DOWNLOADING ||
                it.status == DownloadStatus.MERGING
        }
        if (!workerRunning && !active) {
            DownloadService.stop(ctx)
        }
    }

    private fun runQueue() {
        while (true) {
            val next: DownloadTask? = synchronized(lock) {
                if (!canDownloadNow()) {
                    for (index in tasks.indices) {
                        val waiting = tasks[index]
                        if (waiting.status == DownloadStatus.QUEUED) {
                            tasks[index] = waiting.copy(
                                status = DownloadStatus.PAUSED,
                                speed = "",
                                etaSeconds = -1L,
                                message = "Waiting for Wi-Fi",
                            )
                        }
                    }
                    workerRunning = false
                    maybeStopServiceLocked()
                    persistLocked()
                    null
                } else {
                    val candidate = tasks.filter { it.status == DownloadStatus.QUEUED }
                        .minByOrNull { it.createdAt }
                    if (candidate == null) {
                        workerRunning = false
                        maybeStopServiceLocked()
                        persistLocked()
                        null
                    } else {
                        val pid = "vidzora-${candidate.id.take(8)}-${System.currentTimeMillis()}"
                        val updated = candidate.copy(
                            status = DownloadStatus.DOWNLOADING,
                            speed = "",
                            etaSeconds = -1L,
                            error = "",
                            message = "starting download…",
                            processId = pid,
                            attempt = candidate.attempt + 1,
                        )
                        replaceLocked(updated)
                        persistLocked()
                        updated
                    }
                }
            }
            if (next == null) break
            notifyChanged()
            try {
                executeTask(next)
            } catch (error: Throwable) {
                markFailed(next.id, friendlyError(error))
            }
        }
        notifyChanged()
    }

    private fun ensureEngine() {
        synchronized(engineLock) {
            if (engineReady) return
            val ctx = requireContext()
            YoutubeDL.getInstance().init(ctx)
            FFmpeg.getInstance().init(ctx)
            engineReady = true
        }
    }

    private fun executeTask(task: DownloadTask) {
        val ctx = requireContext()
        val id = task.id
        val dir = File(
            task.taskDir.ifBlank {
                File(File(ctx.cacheDir, "downloads"), id).apply { mkdirs() }.absolutePath
            },
        ).apply { mkdirs() }
        synchronized(lock) {
            val current = findLocked(id) ?: return
            if (current.taskDir != dir.absolutePath) {
                replaceLocked(current.copy(taskDir = dir.absolutePath))
                persistLocked()
            }
        }
        try {
            ensureEngine()
        } catch (error: Throwable) {
            markFailed(id, friendlyError(error))
            return
        }

        var useInfo = task.infoFile.isNotBlank() && File(task.infoFile).isFile
        var fellBackToFresh = false
        var attempt = 0
        while (true) {
            attempt++
            var transferStarted = false
            var finishNoticeSent = false
            var lastSpeed = ""
            var lastPercent = -1
            var lastEmitAt = 0L
            val callback: (Float, Long, String) -> Unit = { _, eta, line ->
                val trimmed = line.trim()
                val now = System.currentTimeMillis()
                val isFinish = trimmed.contains("Merging formats") ||
                    trimmed.startsWith("[Merger]") ||
                    trimmed.startsWith("[ExtractAudio]") ||
                    trimmed.startsWith("size=")
                if (isFinish) {
                    if (!finishNoticeSent) {
                        finishNoticeSent = true
                        updateProgress(
                            id = id,
                            status = DownloadStatus.MERGING,
                            progress = 99,
                            speed = "",
                            etaSeconds = -1L,
                            message = if (task.kind == "audio") "converting to MP3…" else "merging audio + video…",
                        )
                    }
                } else if (!finishNoticeSent) {
                    val pct = parsePercent(trimmed)
                    val speed = parseSpeed(trimmed)
                    if (speed != null) lastSpeed = speed
                    if (pct != null) {
                        if (pct > 0) transferStarted = true
                        if (pct != lastPercent || now - lastEmitAt >= 300) {
                            lastPercent = pct
                            lastEmitAt = now
                            val etaSeconds = parseEtaSeconds(trimmed) ?: eta.takeIf { it > 0 } ?: -1L
                            updateProgress(
                                id = id,
                                status = DownloadStatus.DOWNLOADING,
                                progress = pct,
                                speed = lastSpeed,
                                etaSeconds = etaSeconds,
                                message = "",
                            )
                        }
                    }
                }
            }

            try {
                runYoutubeDl(task, dir, useInfo, callback)
            } catch (error: Exception) {
                if (isCancelRequested(id)) {
                    clearRequests(id)
                    cleanupDir(dir.absolutePath)
                    return
                }
                if (isPauseRequested(id)) {
                    synchronized(lock) {
                        pauseRequests.remove(id)
                        findLocked(id)?.let {
                            replaceLocked(
                                it.copy(
                                    status = DownloadStatus.PAUSED,
                                    speed = "",
                                    etaSeconds = -1L,
                                    message = "paused",
                                ),
                            )
                            persistLocked()
                        }
                    }
                    notifyChanged()
                    return
                }
                if (!isCurrentAttempt(id, task)) return
                if (useInfo && !transferStarted && !fellBackToFresh) {
                    fellBackToFresh = true
                    try {
                        File(task.infoFile).delete()
                    } catch (_: Exception) {
                    }
                    synchronized(lock) {
                        findLocked(id)?.let {
                            replaceLocked(
                                it.copy(
                                    infoFile = "",
                                    speed = "",
                                    etaSeconds = -1L,
                                    message = "fetching fresh links…",
                                ),
                            )
                            persistLocked()
                        }
                    }
                    notifyChanged()
                    useInfo = false
                    continue
                }
                if (isNetworkError(error) && task.attempt < 3) {
                    try {
                        Thread.sleep(2500)
                    } catch (_: InterruptedException) {
                    }
                    val requeued = synchronized(lock) {
                        val current = findLocked(id)
                        if (current != null &&
                            current.processId == task.processId &&
                            current.status == DownloadStatus.DOWNLOADING
                        ) {
                            replaceLocked(
                                current.copy(
                                    status = DownloadStatus.QUEUED,
                                    speed = "",
                                    etaSeconds = -1L,
                                    message = "connection lost — resuming…",
                                    processId = "",
                                ),
                            )
                            persistLocked()
                            true
                        } else {
                            false
                        }
                    }
                    if (requeued) {
                        notifyChanged()
                        return
                    }
                }
                markFailed(id, friendlyError(error))
                return
            }
            break
        }

        if (isCancelRequested(id)) {
            clearRequests(id)
            cleanupDir(dir.absolutePath)
            return
        }
        if (!isCurrentAttempt(id, task)) return
        clearRequests(id)

        val files = dir.listFiles()
            ?.filter {
                it.isFile && it.length() > 0 &&
                    !it.name.endsWith(".part") &&
                    !it.name.endsWith(".ytdl") &&
                    !it.name.endsWith(".temp")
            }
            .orEmpty()
        val subtitleExtensions = setOf("srt", "vtt", "ass")
        val subtitles = files.filter { it.extension.lowercase(Locale.US) in subtitleExtensions }
        val mediaFiles = files.filter { it.extension.lowercase(Locale.US) !in subtitleExtensions }
        var output = try {
            pickDownloadedFile(mediaFiles)
        } catch (error: Exception) {
            markFailed(id, friendlyError(error))
            return
        }
        if (task.trimStartMs >= 0L && task.trimEndMs > task.trimStartMs) {
            updateProgress(
                id = id,
                status = DownloadStatus.MERGING,
                progress = 99,
                speed = "",
                etaSeconds = -1L,
                message = "trimming clip…",
            )
            try {
                output = FfmpegTrimmer.trim(
                    context = ctx,
                    input = output,
                    workDir = dir,
                    startMs = task.trimStartMs,
                    endMs = task.trimEndMs,
                    kind = task.kind,
                )
            } catch (error: Exception) {
                markFailed(id, friendlyError(error))
                return
            }
        }
        val published = try {
            MediaPublisher.publish(ctx, output)
        } catch (error: Exception) {
            markFailed(id, friendlyError(error))
            return
        }
        var publishedSubs = 0
        for (subtitle in subtitles) {
            try {
                MediaPublisher.publish(ctx, subtitle)
                publishedSubs++
            } catch (_: Exception) {
            }
        }
        val bytes = output.length()
        val message = buildString {
            append("Saved to ")
            append(published.location)
            if (publishedSubs > 0) {
                append(" · +")
                append(publishedSubs)
                append(" subtitle")
                if (publishedSubs != 1) append("s")
            }
        }
        synchronized(lock) {
            cancelRequests.remove(id)
            pauseRequests.remove(id)
            findLocked(id)?.let { current ->
                val trimmedDuration = if (current.trimStartMs >= 0 && current.trimEndMs > current.trimStartMs) {
                    ((current.trimEndMs - current.trimStartMs) / 1000L).toInt().coerceAtLeast(0)
                } else {
                    current.durationSeconds
                }
                replaceLocked(
                    current.copy(
                        status = DownloadStatus.COMPLETED,
                        progress = 100,
                        speed = "",
                        etaSeconds = -1L,
                        outputName = published.displayName,
                        outputUri = published.uriString,
                        outputPath = published.path,
                        outputMime = published.mime,
                        sizeBytes = bytes,
                        message = message,
                        error = "",
                        completedAt = System.currentTimeMillis(),
                        durationSeconds = trimmedDuration,
                    ),
                )
                totalFiles += 1
                totalBytes += bytes
            }
            trimHistoryLocked()
            persistLocked()
        }
        cleanupDir(dir.absolutePath)
        notifyChanged()
        notifyFinished(id, completed = true)
    }

    private fun notificationsEnabled(context: Context): Boolean =
        context.appPrefs().getBoolean(PrefsKeys.NOTIFICATIONS, true)

    /**
     * Posts a local completion/failure notification. Downloads keep running in
     * the foreground service even if notifications are disabled or denied.
     */
    private fun notifyFinished(id: String, completed: Boolean) {
        val ctx = appContext ?: return
        if (!notificationsEnabled(ctx)) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val task = synchronized(lock) { findLocked(id) } ?: return
        try {
            val manager = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (!manager.areNotificationsEnabled()) return
            val channelId = COMPLETED_CHANNEL_ID
            manager.createNotificationChannel(
                NotificationChannel(
                    channelId,
                    ctx.getString(R.string.completed_channel),
                    NotificationManager.IMPORTANCE_DEFAULT,
                ).apply {
                    description = ctx.getString(R.string.completed_channel_description)
                },
            )
            val openIntent = Intent(ctx, DownloadsActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            val pending = PendingIntent.getActivity(
                ctx,
                task.id.hashCode(),
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val title = task.title.ifBlank { "Video" }
            val detail = if (completed) {
                "Download complete · $title"
            } else {
                "Download failed · $title"
            }
            val notification = Notification.Builder(ctx, channelId)
                .setSmallIcon(R.drawable.ic_stat_vidzora)
                .setColor(0xFF10B981.toInt())
                .setContentTitle("VIDZORA")
                .setContentText(detail)
                .setStyle(Notification.BigTextStyle().bigText(detail))
                .setCategory(if (completed) Notification.CATEGORY_STATUS else Notification.CATEGORY_ERROR)
                .setAutoCancel(true)
                .setContentIntent(pending)
                .build()
            manager.notify(task.id.hashCode(), notification)
        } catch (_: Exception) {
        }
    }

    private fun runYoutubeDl(
        task: DownloadTask,
        dir: File,
        useInfo: Boolean,
        callback: (Float, Long, String) -> Unit,
    ) {
        val ctx = requireContext()
        val request = if (useInfo) {
            YoutubeDLRequest(emptyList<String>()).apply {
                addOption("--load-info-json", task.infoFile)
            }
        } else {
            YoutubeDLRequest(task.url)
        }
        request.addOption("--no-playlist")
        request.addOption("--no-warnings")
        request.addOption("--newline")
        request.addOption("--cache-dir", File(ctx.cacheDir, "ytdlp-cache").apply { mkdirs() }.absolutePath)
        request.addOption("--socket-timeout", 20)
        request.addOption("--retries", 10)
        request.addOption("--fragment-retries", 10)
        request.addOption("--continue")
        request.addOption("-o", File(dir, "%(title)s [%(id)s].%(ext)s").absolutePath)

        when (task.kind) {
            "audio" -> {
                request.addOption("-f", "bestaudio/best")
                request.addOption("-x")
                request.addOption("--audio-format", "mp3")
                request.addOption("--audio-quality", "0")
            }
            else -> {
                val selector = task.height?.let { raw ->
                    val capped = raw.coerceAtLeast(144)
                    "bestvideo[height<=$capped]+bestaudio/best[height<=$capped]/best"
                } ?: "bestvideo+bestaudio/best"
                request.addOption("-f", selector)
                request.addOption("--merge-output-format", "mp4")
            }
        }
        if (task.withSubtitles && task.kind != "audio" && task.subtitleLangs.isNotBlank()) {
            request.addOption("--write-subs")
            request.addOption("--write-auto-subs")
            request.addOption("--sub-langs", task.subtitleLangs)
            request.addOption("--sub-format", "srt/best")
            request.addOption("--convert-subs", "srt")
        }
        YoutubeDL.getInstance().execute(request, task.processId) { progress, eta, line ->
            callback(progress, eta, line)
        }
    }

    private fun updateProgress(
        id: String,
        status: DownloadStatus,
        progress: Int,
        speed: String,
        etaSeconds: Long,
        message: String,
    ) {
        val changed = synchronized(lock) {
            val task = findLocked(id)
            if (task == null ||
                pauseRequests.contains(id) ||
                cancelRequests.contains(id) ||
                (task.status != DownloadStatus.DOWNLOADING && task.status != DownloadStatus.MERGING)
            ) {
                false
            } else {
                val updated = task.copy(
                    status = status,
                    progress = progress.coerceIn(0, 100),
                    speed = speed,
                    etaSeconds = etaSeconds,
                    message = message,
                )
                if (updated == task) {
                    false
                } else {
                    replaceLocked(updated)
                    true
                }
            }
        }
        if (changed) notifyChanged()
    }

    private fun markFailed(id: String, message: String) {
        synchronized(lock) {
            findLocked(id)?.let {
                replaceLocked(
                    it.copy(
                        status = DownloadStatus.FAILED,
                        speed = "",
                        etaSeconds = -1L,
                        error = message,
                        message = message,
                    ),
                )
                persistLocked()
            }
        }
        notifyChanged()
        notifyFinished(id, completed = false)
    }

    private fun isPauseRequested(id: String): Boolean = synchronized(lock) {
        pauseRequests.contains(id)
    }

    private fun isCancelRequested(id: String): Boolean = synchronized(lock) {
        cancelRequests.contains(id)
    }

    private fun isCurrentAttempt(id: String, task: DownloadTask): Boolean = synchronized(lock) {
        val current = findLocked(id) ?: return false
        current.processId == task.processId &&
            (current.status == DownloadStatus.DOWNLOADING || current.status == DownloadStatus.MERGING)
    }

    private fun isNetworkError(error: Throwable): Boolean {
        val message = (error.message ?: error.toString()).lowercase(Locale.US)
        return NETWORK_ERROR_MARKERS.any { message.contains(it) }
    }

    private fun clearRequests(id: String) {
        synchronized(lock) {
            pauseRequests.remove(id)
            cancelRequests.remove(id)
        }
    }

    private fun pickDownloadedFile(files: List<File>): File {
        if (files.isEmpty()) throw IllegalStateException("Nothing was downloaded.")
        val finished = files.filter { !intermediateRegex.containsMatchIn(it.name) }
        if (finished.isNotEmpty()) return finished.maxByOrNull { it.length() }!!
        throw IllegalStateException("Could not finish the file (merging failed). Try again.")
    }

    private fun cleanupDir(path: String) {
        if (path.isBlank()) return
        try {
            File(path).deleteRecursively()
        } catch (_: Exception) {
        }
    }

    private fun parsePercent(line: String): Int? =
        percentRegex.find(line)?.groupValues?.getOrNull(1)?.toDoubleOrNull()?.toInt()?.coerceIn(0, 100)

    private fun parseSpeed(line: String): String? =
        speedRegex.find(line)?.groupValues?.getOrNull(1)?.trim()

    private fun parseEtaSeconds(line: String): Long? {
        val match = etaRegex.find(line) ?: return null
        val hours = match.groupValues[1].toLongOrNull() ?: 0L
        val minutes = match.groupValues[2].toLongOrNull() ?: 0L
        val seconds = match.groupValues[3].toLongOrNull() ?: 0L
        return hours * 3600 + minutes * 60 + seconds
    }

    private fun findLocked(id: String): DownloadTask? = tasks.firstOrNull { it.id == id }

    private fun replaceLocked(updated: DownloadTask) {
        val index = tasks.indexOfFirst { it.id == updated.id }
        if (index >= 0) tasks[index] = updated
    }

    private fun trimHistoryLocked() {
        val completed = tasks.filter { it.status == DownloadStatus.COMPLETED }
            .sortedByDescending { it.completedAt }
        if (completed.size <= MAX_HISTORY) return
        val removeIds = completed.drop(MAX_HISTORY).map { it.id }.toSet()
        tasks.removeAll { it.id in removeIds }
    }

    private fun taskToJson(task: DownloadTask): JSONObject = JSONObject().apply {
        put("id", task.id)
        put("url", task.url)
        put("title", task.title)
        put("uploader", task.uploader)
        put("source", task.source)
        put("optionLabel", task.optionLabel)
        put("kind", task.kind)
        put("height", task.height ?: -1)
        put("isHd", task.isHd)
        put("status", task.status.key)
        put("progress", task.progress)
        put("speed", task.speed)
        put("etaSeconds", task.etaSeconds)
        put("message", task.message)
        put("outputName", task.outputName)
        put("outputUri", task.outputUri)
        put("outputPath", task.outputPath)
        put("outputMime", task.outputMime)
        put("sizeBytes", task.sizeBytes)
        put("error", task.error)
        put("createdAt", task.createdAt)
        put("completedAt", task.completedAt)
        put("withSubtitles", task.withSubtitles)
        put("subtitleLangs", task.subtitleLangs)
        put("taskDir", task.taskDir)
        put("infoFile", task.infoFile)
        put("processId", task.processId)
        put("attempt", task.attempt)
        put("trimStartMs", task.trimStartMs)
        put("trimEndMs", task.trimEndMs)
        put("durationSeconds", task.durationSeconds)
    }

    private fun taskFromJson(obj: JSONObject): DownloadTask {
        val heightValue = obj.optInt("height", -1)
        return DownloadTask(
            id = obj.optString("id"),
            url = obj.optString("url"),
            title = obj.optString("title", "Video"),
            uploader = obj.optString("uploader"),
            source = obj.optString("source"),
            optionLabel = obj.optString("optionLabel"),
            kind = obj.optString("kind", "best"),
            height = if (heightValue > 0) heightValue else null,
            isHd = obj.optBoolean("isHd", false),
            status = DownloadStatus.fromKey(obj.optString("status")),
            progress = obj.optInt("progress", 0),
            speed = obj.optString("speed"),
            etaSeconds = obj.optLong("etaSeconds", -1L),
            message = obj.optString("message"),
            outputName = obj.optString("outputName"),
            outputUri = obj.optString("outputUri"),
            outputPath = obj.optString("outputPath"),
            outputMime = obj.optString("outputMime"),
            sizeBytes = obj.optLong("sizeBytes", 0L),
            error = obj.optString("error"),
            createdAt = obj.optLong("createdAt", 0L),
            completedAt = obj.optLong("completedAt", 0L),
            withSubtitles = obj.optBoolean("withSubtitles", false),
            subtitleLangs = obj.optString("subtitleLangs"),
            taskDir = obj.optString("taskDir"),
            infoFile = obj.optString("infoFile"),
            processId = obj.optString("processId"),
            attempt = obj.optInt("attempt", 0),
            trimStartMs = obj.optLong("trimStartMs", -1L),
            trimEndMs = obj.optLong("trimEndMs", -1L),
            durationSeconds = obj.optInt("durationSeconds", 0),
        )
    }

    private fun persistLocked() {
        val ctx = appContext ?: return
        try {
            val array = JSONArray()
            for (task in tasks) array.put(taskToJson(task))
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(KEY_TASKS, array.toString())
                .putLong(KEY_TOTAL_FILES, totalFiles)
                .putLong(KEY_TOTAL_BYTES, totalBytes)
                .apply()
        } catch (_: Exception) {
        }
    }

    private fun notifyChanged() {
        handler.post {
            for (listener in listeners) {
                try {
                    listener.onDownloadsChanged()
                } catch (_: Exception) {
                }
            }
        }
    }
}

class DownloadService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val channelId = CHANNEL_ID
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            channelId,
            getString(R.string.download_channel),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.download_channel_description)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
        val openIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val pending = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = Notification.Builder(this, channelId)
            .setSmallIcon(R.drawable.ic_stat_vidzora)
            .setColor(0xFF10B981.toInt())
            .setContentTitle("VIDZORA")
            .setContentText("Downloading in the background…")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(pending)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        return START_NOT_STICKY
    }

    companion object {
        private const val CHANNEL_ID = "clippull_downloads"
        const val NOTIFICATION_ID = 4102

        fun start(context: Context) {
            try {
                context.startForegroundService(Intent(context, DownloadService::class.java))
            } catch (_: Exception) {
            }
        }

        fun stop(context: Context) {
            try {
                context.stopService(Intent(context, DownloadService::class.java))
            } catch (_: Exception) {
            }
        }
    }
}

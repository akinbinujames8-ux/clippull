package com.clippull.app

import android.content.Context
import com.yausername.ffmpeg.FFmpeg
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Runs the FFmpeg binary bundled by youtubedl-android.
 *
 * FFmpeg lives in the app's nativeLibraryDir and loads its codec libraries from
 * noBackupFilesDir/youtubedl-android/packages/ffmpeg/usr/lib, so we launch it with
 * LD_LIBRARY_PATH pointing there (mirroring what YoutubeDL does for yt-dlp).
 */
object FfmpegTrimmer {
    private val setupLock = Any()

    fun ensureReady(context: Context) {
        synchronized(setupLock) {
            FFmpeg.getInstance().init(context.applicationContext)
        }
    }

    fun trim(
        context: Context,
        input: File,
        workDir: File,
        startMs: Long,
        endMs: Long,
        kind: String,
    ): File {
        if (startMs < 0L || endMs <= startMs) {
            throw IOException("Trim range is invalid.")
        }
        if (!input.isFile) throw IOException("The downloaded file is missing.")
        ensureReady(context)
        val durationSec = (endMs - startMs) / 1000.0
        val startSec = startMs / 1000.0
        val audioOnly = kind == "audio" ||
            input.extension.lowercase(Locale.US) in setOf("mp3", "m4a", "opus", "ogg", "wav", "aac")
        val outDir = File(workDir, "trimmed").apply { mkdirs() }
        val ext = if (audioOnly) "mp3" else "mp4"
        val output = File(outDir, "${input.nameWithoutExtension}.$ext")
        if (output.exists()) output.delete()

        val args = mutableListOf<String>()
        args += listOf("-y", "-hide_banner", "-loglevel", "error")
        args += listOf("-ss", String.format(Locale.US, "%.3f", startSec))
        args += listOf("-i", input.absolutePath)
        args += listOf("-t", String.format(Locale.US, "%.3f", durationSec))
        if (audioOnly) {
            args += listOf("-vn", "-c:a", "libmp3lame", "-q:a", "2")
        } else {
            args += listOf(
                "-map", "0:v:0?",
                "-map", "0:a:0?",
                "-c:v", "libx264",
                "-preset", "veryfast",
                "-crf", "23",
                "-pix_fmt", "yuv420p",
                "-c:a", "aac",
                "-b:a", "160k",
                "-movflags", "+faststart",
            )
        }
        args += output.absolutePath

        val lines = mutableListOf<String>()
        val exit = runFfmpeg(context, args) { line ->
            synchronized(lines) {
                lines.add(line)
                if (lines.size > 25) lines.removeAt(0)
            }
        }
        if (exit != 0 || !output.isFile || output.length() <= 0L) {
            val detail = synchronized(lines) { lines.lastOrNull { it.isNotBlank() } }.orEmpty()
            try {
                output.delete()
            } catch (_: Exception) {
            }
            throw IOException(
                if (detail.isNotBlank()) {
                    "Couldn't trim the clip: ${detail.take(180)}"
                } else {
                    "Couldn't trim the clip."
                },
            )
        }
        return output
    }

    fun runFfmpeg(context: Context, args: List<String>, onLine: ((String) -> Unit)? = null): Int {
        val appInfo = context.applicationContext.applicationInfo
        val binary = File(appInfo.nativeLibraryDir, "libffmpeg.so")
        if (!binary.isFile) throw IOException("FFmpeg isn't available on this build.")
        val libDir = File(context.applicationContext.noBackupFilesDir, "youtubedl-android/packages/ffmpeg/usr/lib")
        val command = mutableListOf(binary.absolutePath)
        command.addAll(args)
        val process = ProcessBuilder(command)
            .redirectErrorStream(true)
            .apply {
                environment()["LD_LIBRARY_PATH"] = libDir.absolutePath
                environment()["TMPDIR"] = context.applicationContext.cacheDir.absolutePath
            }
            .start()
        try {
            process.inputStream.bufferedReader().use { reader ->
                while (true) {
                    val line = reader.readLine() ?: break
                    onLine?.invoke(line)
                }
            }
            if (!process.waitFor(4, TimeUnit.HOURS)) {
                process.destroyForcibly()
                throw IOException("Trimming took too long and was stopped.")
            }
            return process.exitValue()
        } catch (error: IOException) {
            if (error.message?.contains("Trimming took too long") == true) throw error
            // Stream read errors are usually the process dying; return an error code.
            return try {
                process.waitFor()
            } catch (_: Exception) {
                1
            }
        } finally {
            if (process.isAlive) process.destroy()
        }
    }
}

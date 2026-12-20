package com.clippull.app

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.StatFs
import android.provider.DocumentsContract
import androidx.core.content.FileProvider
import java.io.File

data class DeviceStorage(
    val totalBytes: Long,
    val freeBytes: Long,
    val usedBytes: Long,
)

object StorageTools {
    fun deviceStorage(context: Context): DeviceStorage {
        val base = try {
            context.getExternalFilesDir(null)
        } catch (_: Exception) {
            null
        }
        val path = base?.absolutePath ?: context.filesDir.absolutePath
        return try {
            val stat = StatFs(path)
            val total = stat.blockCountLong * stat.blockSizeLong
            val free = stat.availableBlocksLong * stat.blockSizeLong
            DeviceStorage(
                totalBytes = total.coerceAtLeast(0L),
                freeBytes = free.coerceAtLeast(0L),
                usedBytes = (total - free).coerceAtLeast(0L),
            )
        } catch (_: Exception) {
            DeviceStorage(0L, 0L, 0L)
        }
    }

    fun tempBytes(context: Context): Long =
        directorySize(File(context.cacheDir, "ytdlp-cache")) +
            directorySize(File(context.cacheDir, "ytdlp-info")) +
            directorySize(File(context.cacheDir, "thumbs")) +
            directorySize(File(context.cacheDir, "playback")) +
            directorySize(File(context.cacheDir, "trim-preview")) +
            directorySize(File(context.cacheDir, "trim-src")) +
            leftoverDownloadBytes(context)

    private fun activeTaskDirs(context: Context): Set<String> =
        DownloadManager.snapshot()
            .filter {
                it.status == DownloadStatus.QUEUED ||
                    it.status == DownloadStatus.DOWNLOADING ||
                    it.status == DownloadStatus.MERGING ||
                    it.status == DownloadStatus.PAUSED
            }
            .map { File(it.taskDir).absolutePath }
            .toSet()

    private fun leftoverDownloadBytes(context: Context): Long {
        val downloads = File(context.cacheDir, "downloads")
        val keep = activeTaskDirs(context)
        val children = downloads.listFiles() ?: return 0L
        return children.filter { it.absolutePath !in keep }.sumOf { directorySize(it) }
    }

    private fun directorySize(file: File): Long {
        if (!file.exists()) return 0L
        if (file.isFile) return file.length().coerceAtLeast(0L)
        return try {
            file.walkTopDown().filter { it.isFile }.sumOf { it.length().coerceAtLeast(0L) }
        } catch (_: Exception) {
            0L
        }
    }

    /** Deletes caches, thumbnails and old task folders while keeping active downloads. Returns bytes freed. */
    fun clearTemporary(context: Context): Long {
        val before = tempBytes(context)
        val keep = activeTaskDirs(context)
        val cache = context.cacheDir
        cache.listFiles()?.forEach { child ->
            try {
                if (child.absolutePath == File(cache, "downloads").absolutePath) {
                    child.listFiles()?.forEach { taskDir ->
                        if (taskDir.absolutePath !in keep) taskDir.deleteRecursively()
                    }
                } else {
                    child.deleteRecursively()
                }
            } catch (_: Exception) {
            }
        }
        try {
            context.externalCacheDir?.listFiles()?.forEach { it.deleteRecursively() }
        } catch (_: Exception) {
        }
        val after = tempBytes(context)
        return (before - after).coerceAtLeast(0L)
    }

    fun openDownloadFolder(activity: Activity) {
        val custom = activity.appPrefs().getString(PrefsKeys.SAVE_TREE_URI, null)
        if (!custom.isNullOrBlank()) {
            try {
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(Uri.parse(custom), DocumentsContract.Document.MIME_TYPE_DIR)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                }
                activity.startActivity(intent)
                return
            } catch (_: Exception) {
            }
        } else {
            try {
                val folderUri = Uri.parse(
                    "content://com.android.externalstorage.documents/document/primary%3ADownload%2FVIDZORA",
                )
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(folderUri, DocumentsContract.Document.MIME_TYPE_DIR)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                activity.startActivity(intent)
                return
            } catch (_: Exception) {
            }
        }
        try {
            activity.startActivity(Intent(android.app.DownloadManager.ACTION_VIEW_DOWNLOADS))
        } catch (_: Exception) {
            android.widget.Toast.makeText(activity, "No file manager is available", android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    fun shareTask(context: Context, task: DownloadTask): Boolean {
        return try {
            val uri: Uri = when {
                task.outputUri.startsWith("content://") -> Uri.parse(task.outputUri)
                task.outputPath.isNotBlank() && File(task.outputPath).isFile ->
                    FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", File(task.outputPath))
                task.outputUri.startsWith("file://") -> {
                    val file = File(Uri.parse(task.outputUri).path ?: "")
                    if (!file.isFile) return false
                    FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                }
                else -> return false
            }
            val mime = task.outputMime.ifBlank { "video/*" }
            val send = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, task.title.ifBlank { task.outputName.ifBlank { "Video" } })
                clipData = ClipData.newRawUri("video", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(send, "Share video"))
            true
        } catch (_: Exception) {
            false
        }
    }

    fun canShare(task: DownloadTask): Boolean =
        try {
            when {
                task.outputUri.startsWith("content://") -> true
                task.outputPath.isNotBlank() -> File(task.outputPath).isFile
                task.outputUri.startsWith("file://") ->
                    File(Uri.parse(task.outputUri).path ?: "").isFile
                else -> false
            }
        } catch (_: Exception) {
            false
        }

    fun deleteTaskFile(context: Context, task: DownloadTask): Boolean =
        try {
            MediaPublisher.deletePublished(context, task.outputUri, task.outputPath)
        } catch (_: Exception) {
            false
        }
}

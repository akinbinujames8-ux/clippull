package com.clippull.app

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import java.io.File
import java.io.IOException
import java.util.Locale

data class PublishedFile(
    val displayName: String,
    val uriString: String,
    val path: String,
    val mime: String,
    val location: String,
)

object MediaPublisher {
    fun sanitizeFilename(raw: String?): String? {
        val name = raw?.trim()?.trim('"') ?: return null
        if (name.isEmpty()) return null
        val cleaned = name
            .replace(Regex("""[\\/:*?"<>|\p{Cntrl}]"""), "_")
            .trim('.', ' ')
        if (cleaned.isBlank()) return null
        if (cleaned.length <= 120) return cleaned
        val dot = cleaned.lastIndexOf('.')
        return if (dot > 10 && cleaned.length - dot <= 10) {
            cleaned.substring(0, 110).trimEnd('.', ' ') + cleaned.substring(dot)
        } else {
            cleaned.take(120).trimEnd('.', ' ')
        }
    }

    fun mimeTypeForName(name: String): String =
        when (name.substringAfterLast('.', "").lowercase(Locale.US)) {
            "mp4", "m4v" -> "video/mp4"
            "webm" -> "video/webm"
            "mkv" -> "video/x-matroska"
            "mov" -> "video/quicktime"
            "avi" -> "video/x-msvideo"
            "flv" -> "video/x-flv"
            "3gp" -> "video/3gpp"
            "mp3" -> "audio/mpeg"
            "m4a" -> "audio/mp4"
            "opus" -> "audio/opus"
            "ogg" -> "audio/ogg"
            "wav" -> "audio/wav"
            "aac" -> "audio/aac"
            "srt" -> "application/x-subrip"
            "vtt" -> "text/vtt"
            "ass" -> "text/plain"
            else -> "application/octet-stream"
        }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val kb = bytes / 1024.0
        if (kb < 1024) return "${kb.toInt().coerceAtLeast(1)} KB"
        val mb = kb / 1024.0
        if (mb < 1024) return String.format(Locale.US, "%.1f MB", mb)
        return String.format(Locale.US, "%.2f GB", mb / 1024.0)
    }

    fun formatDurationSeconds(seconds: Long): String? {
        if (seconds <= 0) return null
        val hours = seconds / 3600
        val minutes = (seconds % 3600) / 60
        val secs = seconds % 60
        return if (hours > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, secs)
        } else {
            String.format(Locale.US, "%d:%02d", minutes, secs)
        }
    }

    fun saveLocationLabel(context: Context): String {
        val prefs = context.appPrefs()
        return prefs.getString(PrefsKeys.SAVE_FOLDER_NAME, null)?.takeIf { it.isNotBlank() }
            ?: "Downloads/clippull"
    }

    fun hasCustomSaveFolder(context: Context): Boolean =
        !context.appPrefs().getString(PrefsKeys.SAVE_TREE_URI, null).isNullOrBlank()

    fun setCustomSaveFolder(context: Context, uri: Uri): String? {
        try {
            context.contentResolver.takePersistableUriPermission(
                uri,
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        } catch (_: Exception) {
            // Some providers only grant read; writing may still succeed later.
        }
        val folder = DocumentFile.fromTreeUri(context, uri)
            ?: return null
        val name = folder.name?.takeIf { it.isNotBlank() } ?: uri.lastPathSegment ?: "Selected folder"
        context.appPrefs().edit()
            .putString(PrefsKeys.SAVE_TREE_URI, uri.toString())
            .putString(PrefsKeys.SAVE_FOLDER_NAME, name)
            .apply()
        return name
    }

    fun clearCustomSaveFolder(context: Context) {
        context.appPrefs().edit()
            .remove(PrefsKeys.SAVE_TREE_URI)
            .remove(PrefsKeys.SAVE_FOLDER_NAME)
            .apply()
    }

    /**
     * Makes a downloaded media file available as a local File for player/FFmpeg use.
     * Returns the original file when it is already a plain path, otherwise copies the
     * content URI into [cacheTarget].
     */
    fun materialize(context: Context, uriString: String, path: String, cacheTarget: File): File {
        if (path.isNotBlank()) {
            val direct = File(path)
            if (direct.isFile) return direct
        }
        if (uriString.isNotBlank()) {
            val uri = Uri.parse(uriString)
            if (uri.scheme == "file") {
                val direct = uri.path?.let { File(it) }
                if (direct != null && direct.isFile) return direct
            }
            try {
                cacheTarget.parentFile?.mkdirs()
                val input = context.contentResolver.openInputStream(uri)
                    ?: throw IOException("Couldn't open the saved file.")
                input.use { source ->
                    cacheTarget.outputStream().use { out -> source.copyTo(out) }
                }
                return cacheTarget
            } catch (error: IOException) {
                throw error
            } catch (error: Exception) {
                throw IOException("Couldn't open the saved file.", error)
            }
        }
        if (path.isNotBlank()) {
            val direct = File(path)
            if (direct.isFile) return direct
        }
        throw IOException("The saved file is no longer on this device.")
    }

    fun deletePublished(context: Context, uriString: String, path: String): Boolean {
        var removed = false
        if (path.isNotBlank()) {
            try {
                removed = File(path).delete() || removed
            } catch (_: Exception) {
            }
        }
        if (!removed && uriString.isNotBlank()) {
            try {
                removed = context.contentResolver.delete(Uri.parse(uriString), null, null) > 0
            } catch (_: Exception) {
            }
        }
        return removed
    }

    fun publish(context: Context, file: File): PublishedFile {
        val safeName = sanitizeFilename(file.name)
            ?: "clippull-${System.currentTimeMillis()}.${file.extension.ifBlank { "mp4" }}"
        val mime = mimeTypeForName(safeName)
        val prefs = context.appPrefs()
        val treeString = prefs.getString(PrefsKeys.SAVE_TREE_URI, null)
        if (!treeString.isNullOrBlank()) {
            try {
                val treeUri = Uri.parse(treeString)
                val folder = DocumentFile.fromTreeUri(context, treeUri)
                if (folder != null && folder.isDirectory && folder.canWrite()) {
                    val doc = createUniqueDocument(folder, safeName, mime)
                    if (doc != null) {
                        val stream = context.contentResolver.openOutputStream(doc.uri, "w")
                            ?: throw IOException("Could not open the selected folder.")
                        stream.use { out ->
                            file.inputStream().use { input -> input.copyTo(out) }
                        }
                        val folderName = prefs.getString(PrefsKeys.SAVE_FOLDER_NAME, null)
                            ?.takeIf { it.isNotBlank() } ?: folder.name ?: "Selected folder"
                        return PublishedFile(
                            displayName = doc.name ?: safeName,
                            uriString = doc.uri.toString(),
                            path = "",
                            mime = mime,
                            location = folderName,
                        )
                    }
                }
            } catch (_: Exception) {
                // Permission revoked or provider issue: fall back to Downloads/clippull.
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, safeName)
                put(MediaStore.Downloads.MIME_TYPE, mime)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/clippull")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IOException("Could not create a file in Downloads.")
            try {
                val output = resolver.openOutputStream(uri)
                    ?: throw IOException("Could not write to Downloads.")
                output.use { out ->
                    file.inputStream().use { input -> input.copyTo(out) }
                }
                val done = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
                resolver.update(uri, done, null, null)
            } catch (error: Exception) {
                try {
                    resolver.delete(uri, null, null)
                } catch (_: Exception) {
                }
                throw error
            }
            return PublishedFile(
                displayName = safeName,
                uriString = uri.toString(),
                path = "",
                mime = mime,
                location = "Downloads/clippull",
            )
        }

        @Suppress("DEPRECATION")
        val publicDownloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        val folder = File(publicDownloads, "clippull").apply { mkdirs() }
        val target = uniqueFile(folder, safeName)
        return try {
            file.copyTo(target, overwrite = false)
            MediaScannerConnection.scanFile(context, arrayOf(target.absolutePath), arrayOf(mime), null)
            PublishedFile(
                displayName = target.name,
                uriString = Uri.fromFile(target).toString(),
                path = target.absolutePath,
                mime = mime,
                location = "Downloads/clippull",
            )
        } catch (_: Exception) {
            val fallbackDir = File(
                context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir,
                "clippull",
            ).apply { mkdirs() }
            val fallback = uniqueFile(fallbackDir, safeName)
            file.copyTo(fallback, overwrite = false)
            PublishedFile(
                displayName = fallback.name,
                uriString = Uri.fromFile(fallback).toString(),
                path = fallback.absolutePath,
                mime = mime,
                location = "app storage",
            )
        }
    }

    private fun createUniqueDocument(folder: DocumentFile, name: String, mime: String): DocumentFile? {
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var index = 0
        while (index < 500) {
            val candidate = if (index == 0) name else "$base ($index)$ext"
            if (folder.findFile(candidate) == null) {
                val created = folder.createFile(mime, candidate)
                if (created != null) return created
            }
            index++
        }
        return null
    }

    private fun uniqueFile(folder: File, name: String): File {
        var candidate = File(folder, name)
        if (!candidate.exists()) return candidate
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var index = 1
        while (candidate.exists() && index < 9999) {
            candidate = File(folder, "$base ($index)$ext")
            index++
        }
        return candidate
    }
}

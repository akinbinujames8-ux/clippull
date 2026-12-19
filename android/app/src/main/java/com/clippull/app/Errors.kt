package com.clippull.app

import java.util.Locale

fun friendlyError(error: Throwable): String = friendlyErrorText(error.message ?: error.toString())

fun friendlyErrorText(message: String): String {
    val raw = message
        .replace(Regex("\u001B\\[[0-9;]*m"), "")
        .lineSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() && !it.startsWith("WARNING") }
        .toList()
    val last = raw.lastOrNull() ?: "Something went wrong."
    val cleaned = last.removePrefix("ERROR:").trim().ifEmpty { "Something went wrong." }
    val lower = cleaned.lowercase(Locale.US)
    return when {
        lower.contains("private video") || lower.contains("this video is private") ->
            "This video is private, so it can't be downloaded."
        lower.contains("region") || lower.contains("not available in your country") ||
            lower.contains("not available in your region") || lower.contains("geo restrict") ||
            lower.contains("blocked it in your country") ->
            "This video is region-locked and isn't available where you are."
        lower.contains("unsupported url") || lower.contains("no suitable extractor") ->
            "That link isn't supported. Copy it from the app's Share menu and try again."
        lower.contains("sign in to confirm") || lower.contains("not a bot") ->
            "The site asked for a sign-in check. Wait a moment and try again."
        lower.contains("age") && (lower.contains("restrict") || lower.contains("confirm")) ->
            "This video is age-restricted and needs a signed-in account."
        lower.contains("members-only") || lower.contains("join this channel") ||
            lower.contains("available to this channel's members") ->
            "This video is members-only and can't be downloaded."
        lower.contains("drm") ->
            "This video is DRM-protected and can't be downloaded."
        lower.contains("live event") || lower.contains("premieres in") ||
            lower.contains("this live event will begin") ->
            "This is a live or upcoming stream, which isn't supported yet."
        lower.contains("video unavailable") || lower.contains("this video is unavailable") ||
            lower.contains("removed by the uploader") || lower.contains("account associated") ->
            "This video is unavailable — it may have been removed or made private."
        lower.contains("requested format is not available") ->
            "That quality isn't available for this video. Fetch again to refresh the options."
        lower.contains("unsupported") && lower.contains("url") ->
            "That link isn't supported."
        lower.contains("no space left") || lower.contains("enospc") ->
            "Not enough storage space on this device."
        lower.contains("unable to download webpage") || lower.contains("failed to resolve") ||
            lower.contains("name or service not known") || lower.contains("timed out") ||
            lower.contains("timeout") || lower.contains("network is unreachable") ||
            lower.contains("unknownhost") || lower.contains("connection refused") ||
            lower.contains("connection reset") || lower.contains("failed to establish") ||
            lower.contains("http error 5") ->
            "Network problem — check your connection and try again."
        lower.contains("http error 403") || lower.contains("403: forbidden") ->
            "The site refused this request (403). Try again in a moment or pick another link."
        lower.contains("http error 404") ->
            "That video couldn't be found (404). Check the link."
        lower.contains("copyright") || lower.contains("blocked") && lower.contains("country") ->
            "This video is blocked by the site (copyright or regional restriction)."
        lower.contains("ffmpeg") || lower.contains("merging failed") ||
            lower.contains("could not finish the file") ->
            "Couldn't merge audio and video. Try another quality or fetch the link again."
        cleaned.length > 300 -> cleaned.take(300) + "…"
        else -> cleaned
    }
}

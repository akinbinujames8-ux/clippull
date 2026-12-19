package com.clippull.app

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.content.res.ColorStateList
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.MediaScannerConnection
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.Settings
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.FileProvider
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.appopen.AppOpenAd
import com.google.android.gms.ads.appopen.AppOpenAd.AppOpenAdLoadCallback
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.FormError
import com.google.android.ump.UserMessagingPlatform
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID

class MainActivity : Activity() {

    // ---- Theme --------------------------------------------------------------

    private val bgColor = 0xFF08090C.toInt()
    private val panelColor = 0xFF12141A.toInt()
    private val panelAltColor = 0xFF1A1D24.toInt()
    private val lineColor = 0x18FFFFFF
    private val textColor = 0xFFF2F4F0.toInt()
    private val mutedColor = 0xFF8B918A.toInt()
    private val accentColor = 0xFFB6FF4D.toInt()
    private val accentInk = 0xFF101405.toInt()
    private val dangerColor = 0xFFFF7A6B.toInt()

    // ---- Views --------------------------------------------------------------

    private lateinit var scrollView: ScrollView
    private lateinit var urlInput: EditText
    private lateinit var pasteBtn: Button
    private lateinit var fetchBtn: Button
    private lateinit var statusView: TextView
    private lateinit var errorView: TextView
    private lateinit var updateView: TextView
    private lateinit var progressRow: LinearLayout
    private lateinit var progressBar: ProgressBar
    private lateinit var progressText: TextView
    private lateinit var resultCard: LinearLayout
    private lateinit var thumbView: ImageView
    private lateinit var titleView: TextView
    private lateinit var metaView: TextView
    private lateinit var qualityList: LinearLayout
    private lateinit var hdNote: TextView
    private lateinit var downloadBtn: Button
    private lateinit var adView: AdView

    // ---- Engine / content state --------------------------------------------

    private data class QualityOption(
        val label: String,
        val kind: String,
        val height: Int?,
        val isHd: Boolean,
    )

    private data class FetchedVideo(
        val title: String,
        val uploader: String,
        val source: String,
        val duration: Int,
        val thumbnailUrl: String?,
        val options: List<QualityOption>,
        val infoFile: File? = null,
    )

    private var engineReady = false
    private var fetching = false
    private var downloading = false
    private var currentUrl = ""
    private var currentInfoFile: File? = null
    private var qualityOptions: List<QualityOption> = emptyList()
    private var selectedQualityIndex = 0

    // ---- Ads state ----------------------------------------------------------

    private var consentInformation: ConsentInformation? = null
    private var adsInitializing = false
    private var adsInitialized = false

    private var appOpenAd: AppOpenAd? = null
    private var interstitialAd: InterstitialAd? = null
    private var rewardedAd: RewardedAd? = null
    private var loadingAppOpen = false
    private var loadingInterstitial = false
    private var loadingRewarded = false

    private var fullScreenShowing = false
    private var rewardedEarned = false
    private var rewardedCallback: ((Boolean) -> Unit)? = null
    private var appOpenEligible = false
    private var isForeground = false
    private var firstResume = true
    private var wentBackgroundAt = 0L
    private var lastAppOpenShownAt = 0L
    private var lastInterstitialShownAt = 0L
    private var lastFullScreenAdShownAt = 0L

    // ---- Auto-update state --------------------------------------------------

    private var pendingUpdate: UpdateInfo? = null
    private var updateDownloading = false
    private var updateCheckRunning = false
    private var allowMeteredUpdate = false
    private var lastUpdateCheckAt = 0L
    private var lastInstallPromptAt = 0L
    private var lastInstallPromptCode = 0

    private val handler = Handler(Looper.getMainLooper())

    @SuppressLint("SetTextI18n")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        lastAppOpenShownAt = prefs.getLong(KEY_APP_OPEN_SHOWN_AT, 0L)
        lastInstallPromptAt = prefs.getLong(KEY_INSTALL_PROMPT_AT, 0L)
        lastInstallPromptCode = prefs.getInt(KEY_INSTALL_PROMPT_CODE, 0)

        buildUi()
        initEngine()
        gatherConsent()
        cleanupOldUpdateFiles()
        handler.postDelayed({
            if (!isFinishing && !isDestroyed) maybeCheckForUpdates()
        }, UPDATE_CHECK_START_DELAY_MS)
    }

    // ---- UI construction ----------------------------------------------------

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun rounded(color: Int, radiusDp: Int, strokeColor: Int? = null): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(color)
            cornerRadius = dp(radiusDp).toFloat()
            if (strokeColor != null) setStroke(dp(1), strokeColor)
        }

    private fun styledButton(label: String, primary: Boolean): Button =
        Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 15f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(if (primary) accentInk else textColor)
            background = if (primary) {
                rounded(accentColor, 12)
            } else {
                rounded(panelColor, 12, lineColor)
            }
            stateListAnimator = null
            minHeight = dp(46)
            minimumHeight = dp(46)
            minWidth = 0
            minimumWidth = 0
            setPadding(dp(14), 0, dp(14), 0)
        }

    private fun label(text: String, sizeSp: Float, color: Int, bold: Boolean = false): TextView =
        TextView(this).apply {
            this.text = text
            textSize = sizeSp
            setTextColor(color)
            if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        }

    private fun lineParams(width: Int, height: Int, topMarginDp: Int = 0): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(width, height).apply { topMargin = dp(topMarginDp) }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bgColor)
        }

        scrollView = ScrollView(this).apply {
            isFillViewport = true
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(24), dp(20), dp(24))
        }

        content.addView(label("clippull", 30f, textColor, bold = true))
        content.addView(
            label("grab the clip. skip the watermark.", 14f, mutedColor).apply {
                setPadding(0, dp(4), 0, 0)
            },
        )

        urlInput = EditText(this).apply {
            hint = "Paste a video link (YouTube, TikTok, Instagram…)"
            textSize = 15f
            setTextColor(textColor)
            setHintTextColor(mutedColor)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            isSingleLine = true
            setSelectAllOnFocus(false)
            background = rounded(panelColor, 14, lineColor)
            setPadding(dp(14), dp(14), dp(14), dp(14))
        }
        content.addView(urlInput, lineParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 18))

        val buttonRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        pasteBtn = styledButton("Paste", primary = false).apply {
            setOnClickListener { handlePaste() }
        }
        fetchBtn = styledButton("Fetch", primary = true).apply {
            setOnClickListener { handleFetch() }
            isEnabled = false
            alpha = 0.55f
        }
        buttonRow.addView(
            pasteBtn,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                rightMargin = dp(10)
            },
        )
        buttonRow.addView(
            fetchBtn,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 2f),
        )
        content.addView(buttonRow, lineParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 10))

        statusView = label(ENGINE_STARTING, 15f, textColor).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            visibility = View.VISIBLE
        }
        content.addView(statusView, lineParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 18))

        errorView = label("", 14f, dangerColor).apply {
            visibility = View.GONE
        }
        content.addView(errorView, lineParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 10))

        updateView = label("", 13f, accentColor, bold = true).apply {
            visibility = View.GONE
            setOnClickListener { handleUpdateViewClick() }
        }
        content.addView(updateView, lineParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 8))

        progressRow = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            isIndeterminate = false
            max = 100
            progress = 0
            progressTintList = ColorStateList.valueOf(accentColor)
            progressBackgroundTintList = ColorStateList.valueOf(0x33FFFFFF)
        }
        progressText = label("", 13f, mutedColor)
        progressRow.addView(progressBar, lineParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        progressRow.addView(progressText, lineParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 6))
        content.addView(progressRow, lineParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 14))

        resultCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(panelColor, 18, lineColor)
            setPadding(dp(14), dp(14), dp(14), dp(14))
            visibility = View.GONE
        }
        thumbView = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = rounded(panelAltColor, 12)
            clipToOutline = true
        }
        resultCard.addView(thumbView, lineParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(180)))

        titleView = label("", 18f, textColor, bold = true).apply {
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }
        resultCard.addView(titleView, lineParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 12))

        metaView = label("", 13f, mutedColor).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        resultCard.addView(metaView, lineParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 4))

        resultCard.addView(
            label("Video quality", 13f, mutedColor, bold = true).apply {
                setPadding(0, 0, 0, 0)
            },
            lineParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 16),
        )
        qualityList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        resultCard.addView(
            qualityList,
            lineParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 8),
        )

        hdNote = label("HD formats unlock after watching one short rewarded ad.", 12f, mutedColor).apply {
            visibility = View.GONE
        }
        resultCard.addView(hdNote, lineParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 4))

        downloadBtn = styledButton("Download", primary = true).apply {
            isEnabled = false
            setOnClickListener { handleDownloadClick() }
        }
        val dlParams = lineParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 12)
        resultCard.addView(downloadBtn, dlParams)

        content.addView(resultCard, lineParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 18))

        content.addView(
            label("Files are saved to Downloads/clippull on this device.", 12f, mutedColor).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(0, dp(22), 0, dp(6))
            },
        )

        scrollView.addView(content)
        root.addView(
            scrollView,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f),
        )

        adView = AdView(this).apply {
            adUnitId = BuildConfig.ADMOB_BANNER_ID
        }
        root.addView(
            adView,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
        )

        setContentView(root)
    }

    // ---- On-device yt-dlp engine -------------------------------------------

    private fun initEngine() {
        Thread {
            var failure: String? = null
            try {
                YoutubeDL.getInstance().init(applicationContext)
                FFmpeg.getInstance().init(applicationContext)
            } catch (error: Exception) {
                failure = "Downloader failed to start: ${cleanError(error)}"
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (failure == null) {
                    engineReady = true
                    fetchBtn.isEnabled = true
                    fetchBtn.alpha = 1f
                    if (statusView.text == ENGINE_STARTING) statusView.visibility = View.GONE
                } else {
                    fetchBtn.isEnabled = false
                    fetchBtn.alpha = 0.55f
                    statusView.visibility = View.GONE
                    showError(failure)
                }
            }
        }.start()
    }

    // ---- Fetching video info ------------------------------------------------

    private fun extractUrl(text: String): String {
        val match = Regex("""https?://[^\s<>"']+""", RegexOption.IGNORE_CASE).find(text)
        return if (match != null) match.value.trimEnd(')', ',', '.', ';', '!', '?') else text.trim()
    }

    private fun readClipboardText(): String {
        return try {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clip = clipboard.primaryClip ?: return ""
            if (clip.itemCount == 0) return ""
            clip.getItemAt(0).coerceToText(this)?.toString().orEmpty()
        } catch (_: Exception) {
            ""
        }
    }

    private fun handlePaste() {
        val value = extractUrl(readClipboardText())
        if (value.isEmpty()) {
            showError("Your clipboard is empty or doesn't contain a link.")
            return
        }
        hideError()
        urlInput.setText(value)
        urlInput.setSelection(value.length)
    }

    private fun ytdlpCacheDir(): File = File(cacheDir, "ytdlp-cache").apply { mkdirs() }

    private fun extractJsonPayload(out: String): String =
        out.lineSequence()
            .map { it.trim() }
            .lastOrNull { it.startsWith("{") }
            ?: out.trim()

    private fun saveInfoJson(raw: String): File? = try {
        val dir = File(cacheDir, "ytdlp-info").apply { mkdirs() }
        File(dir, "info-${System.currentTimeMillis()}.json").apply { writeText(raw) }
    } catch (_: Exception) {
        null
    }

    private fun handleFetch() {
        if (fetching) return
        if (!engineReady) {
            showError("The downloader is still starting. Try again in a moment.")
            return
        }
        val url = extractUrl(urlInput.text.toString())
        if (url.isEmpty()) {
            showError("Paste a video link first.")
            return
        }
        hideError()
        hideResult()
        urlInput.setText(url)
        fetching = true
        fetchBtn.isEnabled = false
        fetchBtn.alpha = 0.55f
        setStatus("fetching video info…")

        Thread {
            val outcome = runCatching {
                val request = YoutubeDLRequest(url)
                request.addOption("--no-playlist")
                request.addOption("--no-warnings")
                request.addOption("--dump-json")
                request.addOption("--cache-dir", ytdlpCacheDir().absolutePath)
                request.addOption("--socket-timeout", 20)
                val response = YoutubeDL.getInstance().execute(request, "info-${System.nanoTime()}") { _, _, _ -> }
                val raw = extractJsonPayload(response.out)
                parseVideoInfo(JSONObject(raw)).copy(infoFile = saveInfoJson(raw))
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                fetching = false
                fetchBtn.isEnabled = engineReady
                fetchBtn.alpha = if (engineReady) 1f else 0.55f
                setStatus(null)
                outcome.onSuccess { video -> renderInfo(url, video) }
                    .onFailure { showError(cleanError(it)) }
                if (pendingUpdate != null) scheduleUpdateTick(UPDATE_DOWNLOAD_DELAY_MS)
            }
        }.start()
    }

    private fun parseVideoInfo(json: JSONObject): FetchedVideo {
        val title = json.optString("title").ifBlank { json.optString("fulltitle") }.ifBlank { "Video" }
        val uploader = json.optString("uploader").ifBlank { json.optString("channel") }.ifBlank { json.optString("creator") }
        val source = json.optString("extractor_key").ifBlank { json.optString("extractor") }
        val duration = json.optInt("duration", 0)

        var thumbnailUrl = json.optString("thumbnail").takeIf { it.isNotBlank() }
        if (thumbnailUrl == null) {
            val thumbnails = json.optJSONArray("thumbnails")
            if (thumbnails != null) {
                for (index in thumbnails.length() - 1 downTo 0) {
                    val candidate = thumbnails.optJSONObject(index)?.optString("url").orEmpty()
                    if (candidate.isNotBlank()) {
                        thumbnailUrl = candidate
                        break
                    }
                }
            }
        }

        val formats = json.optJSONArray("formats")
        var bestAudioSize = 0L
        var hasAudio = false
        if (formats != null) {
            for (index in 0 until formats.length()) {
                val format = formats.optJSONObject(index) ?: continue
                val acodec = format.optString("acodec", "none")
                val vcodec = format.optString("vcodec", "none")
                val audio = acodec.isNotBlank() && acodec != "none"
                val video = vcodec.isNotBlank() && vcodec != "none"
                if (audio) hasAudio = true
                if (video) continue
                if (audio) {
                    val size = formatSize(format)
                    if (size > bestAudioSize) bestAudioSize = size
                }
            }
        }

        val heights = mutableSetOf<Int>()
        val widths = mutableMapOf<Int, Int>()
        val sizes = mutableMapOf<Int, Long>()
        if (formats != null) {
            for (index in 0 until formats.length()) {
                val format = formats.optJSONObject(index) ?: continue
                val vcodec = format.optString("vcodec", "none")
                if (vcodec.isBlank() || vcodec == "none") continue
                val height = format.optInt("height", 0)
                if (height <= 0 || height > 4320) continue
                val width = format.optInt("width", 0)
                heights.add(height)
                if (width > 0) widths[height] = maxOf(widths[height] ?: 0, width)
                val acodec = format.optString("acodec", "none")
                var size = formatSize(format)
                if (size <= 0) continue
                if (acodec.isBlank() || acodec == "none") size += bestAudioSize
                sizes[height] = maxOf(sizes[height] ?: 0L, size)
            }
        }
        val topHeight = json.optInt("height", 0)
        if (topHeight in 1..4320) {
            heights.add(topHeight)
            val topWidth = json.optInt("width", 0)
            if (topWidth > 0) widths[topHeight] = maxOf(widths[topHeight] ?: 0, topWidth)
        }
        if (formats == null) {
            val topAudio = json.optString("acodec", "none")
            hasAudio = topAudio.isNotBlank() && topAudio != "none"
        }

        val hdAvailable = heights.any { it >= HD_MIN_HEIGHT }
        val options = mutableListOf<QualityOption>()
        options.add(
            QualityOption(
                label = "Best quality (video)" + if (hdAvailable) " · HD ad" else "",
                kind = "best",
                height = null,
                isHd = hdAvailable,
            ),
        )
        for (height in heights.sortedDescending()) {
            val width = widths[height] ?: 0
            val size = sizes[height] ?: 0L
            val label = buildString {
                append(if (width > 0) "${width}×${height} video" else "${height}p video")
                if (size > 0) append(" · ~${formatBytes(size)}")
                if (height >= HD_MIN_HEIGHT) append(" · HD ad")
            }
            options.add(QualityOption(label, "video", height, height >= HD_MIN_HEIGHT))
        }
        if (hasAudio || heights.isNotEmpty()) {
            options.add(QualityOption("Audio only (MP3)", "audio", null, false))
        }

        return FetchedVideo(
            title = title,
            uploader = uploader,
            source = source,
            duration = duration,
            thumbnailUrl = thumbnailUrl,
            options = options,
        )
    }

    private fun formatSize(format: JSONObject): Long {
        val exact = format.optLong("filesize", 0L)
        if (exact > 0) return exact
        return format.optLong("filesize_approx", 0L).coerceAtLeast(0L)
    }

    private fun formatBytes(bytes: Long): String {
        if (bytes <= 0) return ""
        val kb = bytes / 1024.0
        if (kb < 1024) return "${kb.toInt().coerceAtLeast(1)} KB"
        val mb = kb / 1024.0
        if (mb < 1024) return String.format(Locale.US, "%.1f MB", mb)
        return String.format(Locale.US, "%.2f GB", mb / 1024.0)
    }

    private fun renderQualityOptions() {
        qualityList.removeAllViews()
        qualityOptions.forEachIndexed { index, option ->
            val selected = index == selectedQualityIndex
            val row = TextView(this).apply {
                text = (if (selected) "● " else "○ ") + option.label
                textSize = 14f
                setTextColor(if (selected) accentColor else textColor)
                typeface = Typeface.create("sans-serif-medium", if (selected) Typeface.BOLD else Typeface.NORMAL)
                background = rounded(
                    if (selected) 0x1FB6FF4D else panelAltColor,
                    12,
                    if (selected) accentColor else lineColor,
                )
                setPadding(dp(14), dp(12), dp(14), dp(12))
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    if (selectedQualityIndex != index) {
                        selectedQualityIndex = index
                        renderQualityOptions()
                    }
                }
            }
            qualityList.addView(
                row,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { bottomMargin = dp(8) },
            )
        }
    }

    private fun renderInfo(url: String, video: FetchedVideo) {
        currentUrl = url
        currentInfoFile = video.infoFile
        qualityOptions = video.options
        selectedQualityIndex = 0
        hdNote.visibility = if (optionsHaveHd()) View.VISIBLE else View.GONE
        titleView.setTextOrHide(video.title)
        metaView.setTextOrHide(
            listOf(
                video.uploader,
                video.source.takeIf { it.isNotBlank() }?.lowercase()?.replaceFirstChar { it.uppercase() }.orEmpty(),
                formatDuration(video.duration).orEmpty(),
            ).filter { it.isNotBlank() }.joinToString(" · "),
        )

        val thumbnailUrl = video.thumbnailUrl
        thumbView.setImageDrawable(null)
        thumbView.visibility = if (thumbnailUrl.isNullOrBlank()) View.GONE else View.VISIBLE
        if (!thumbnailUrl.isNullOrBlank()) {
            Thread {
                var bitmap: android.graphics.Bitmap? = null
                var connection: HttpURLConnection? = null
                try {
                    connection = (URL(thumbnailUrl).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 6000
                        readTimeout = 6000
                        instanceFollowRedirects = true
                        setRequestProperty("User-Agent", "Mozilla/5.0")
                    }
                    if (connection.responseCode in 200..299) {
                        connection.inputStream.use { stream -> bitmap = BitmapFactory.decodeStream(stream) }
                    }
                } catch (_: Exception) {
                } finally {
                    connection?.disconnect()
                }
                val loaded = bitmap
                if (loaded != null) {
                    runOnUiThread {
                        if (!isFinishing && !isDestroyed && currentUrl == url) {
                            thumbView.setImageBitmap(loaded)
                        }
                    }
                }
            }.start()
        }

        renderQualityOptions()
        downloadBtn.text = "Download"
        downloadBtn.isEnabled = qualityOptions.isNotEmpty()
        hideProgress()
        resultCard.visibility = View.VISIBLE
        scrollView.post {
            scrollView.smoothScrollTo(0, resultCard.top)
        }
    }

    private fun optionsHaveHd(): Boolean = qualityOptions.any { it.isHd }

    private fun TextView.setTextOrHide(value: String) {
        text = value
        visibility = if (value.isBlank()) View.GONE else View.VISIBLE
    }

    private fun formatDuration(seconds: Int): String? {
        if (seconds <= 0) return null
        val hours = seconds / 3600
        val minutes = (seconds % 3600) / 60
        val secs = seconds % 60
        return if (hours > 0) {
            String.format("%d:%02d:%02d", hours, minutes, secs)
        } else {
            String.format("%d:%02d", minutes, secs)
        }
    }

    // ---- Downloading --------------------------------------------------------

    private fun handleDownloadClick() {
        if (downloading || !engineReady) return
        val option = qualityOptions.getOrNull(selectedQualityIndex) ?: return
        hideError()
        if (option.isHd) {
            downloadBtn.isEnabled = false
            downloadBtn.text = "HD ad…"
            setStatus("HD unlocks after one short ad…")
            requestRewardedAd { rewarded ->
                if (isFinishing || isDestroyed) return@requestRewardedAd
                if (!rewarded) {
                    downloadBtn.isEnabled = true
                    downloadBtn.text = "Download"
                    setStatus(null)
                    showError("HD ad wasn't available yet or wasn't finished. Try again in a moment.")
                } else {
                    setStatus(null)
                    startDownload(option)
                }
            }
        } else {
            startDownload(option)
        }
    }

    private fun startDownload(option: QualityOption) {
        if (downloading) return
        val url = currentUrl
        if (url.isEmpty()) return
        val infoFile = currentInfoFile?.takeIf { it.isFile }
        downloading = true
        downloadBtn.isEnabled = false
        downloadBtn.text = "Downloading…"
        hideError()
        showProgress(0, "preparing download…")

        val dir = File(cacheDir, "dl-${UUID.randomUUID()}").apply { mkdirs() }
        Thread {
            var savedName: String? = null
            var failure: String? = null
            try {
                var transferStarted = false
                val onTransferStarted: () -> Unit = { transferStarted = true }
                if (infoFile != null) {
                    postProgress(0, "starting download…")
                    try {
                        executeDownload(option, dir, infoFile, onTransferStarted)
                    } catch (error: Exception) {
                        if (transferStarted) throw error
                        // Cached video links/headers expired: fetch them fresh once.
                        clearDirectory(dir)
                        postProgress(0, "starting download…")
                        executeDownload(option, dir, null, onTransferStarted, url)
                    }
                } else {
                    postProgress(0, "starting download…")
                    executeDownload(option, dir, null, onTransferStarted, url)
                }

                val files = dir.listFiles()
                    ?.filter {
                        it.isFile && it.length() > 0 &&
                            !it.name.endsWith(".part") &&
                            !it.name.endsWith(".ytdl") &&
                            !it.name.endsWith(".temp")
                    }
                    .orEmpty()
                val output = pickDownloadedFile(files)
                savedName = publishToDownloads(output)
            } catch (error: Exception) {
                failure = cleanError(error)
            } finally {
                try {
                    dir.deleteRecursively()
                } catch (_: Exception) {
                }
            }

            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                downloading = false
                downloadBtn.isEnabled = true
                downloadBtn.text = "Download"
                if (failure != null) {
                    hideProgress()
                    showError(failure!!)
                } else {
                    showProgress(100, "saved")
                    setStatus("Saved to Downloads/clippull/${savedName.orEmpty()}")
                    handler.postDelayed({
                        if (!isFinishing && !isDestroyed) {
                            maybeShowInterstitial()
                            maybeLaunchUpdateInstaller()
                        }
                    }, INTERSTITIAL_DELAY_MS)
                }
                if (pendingUpdate != null) scheduleUpdateTick(UPDATE_DOWNLOAD_DELAY_MS)
            }
        }.start()
    }

    private fun executeDownload(
        option: QualityOption,
        dir: File,
        infoFile: File?,
        onTransferStarted: () -> Unit,
        url: String? = null,
    ) {
        val request = if (infoFile != null) {
            YoutubeDLRequest(emptyList<String>()).apply {
                addOption("--load-info-json", infoFile.absolutePath)
            }
        } else {
            YoutubeDLRequest(url ?: throw IllegalStateException("Missing video URL."))
        }
        request.addOption("--no-playlist")
        request.addOption("--no-warnings")
        request.addOption("--newline")
        request.addOption("--cache-dir", ytdlpCacheDir().absolutePath)
        request.addOption("--socket-timeout", 20)
        request.addOption("-o", File(dir, "%(title)s [%(id)s].%(ext)s").absolutePath)

        if (option.kind == "audio") {
            request.addOption("-f", "bestaudio/best")
            request.addOption("-x")
            request.addOption("--audio-format", "mp3")
            request.addOption("--audio-quality", "0")
        } else {
            val selector = option.height
                ?.let { height ->
                    val capped = height.coerceAtLeast(144)
                    "bestvideo[height<=$capped]+bestaudio/best[height<=$capped]/best"
                }
                ?: "bestvideo+bestaudio/best"
            request.addOption("-f", selector)
            request.addOption("--merge-output-format", "mp4")
        }

        var finishPhase = false
        var finished = false
        var lastPercent = -1
        var lastText = ""
        var lastEmitAt = 0L
        val processId = "clippull-${System.nanoTime()}"
        YoutubeDL.getInstance().execute(request, processId) { progress, eta, line ->
            val now = System.currentTimeMillis()
            val trimmed = line.trim()
            if (!finished && progress > 0f) {
                finished = true
                onTransferStarted()
            }
            val finishLabel = if (option.kind == "audio") "converting to MP3…" else "merging audio + video…"
            if (trimmed.contains("Merging formats") ||
                trimmed.startsWith("[Merger]") ||
                trimmed.startsWith("[ExtractAudio]") ||
                trimmed.startsWith("size=")
            ) {
                if (!finishPhase) {
                    finishPhase = true
                    lastEmitAt = now
                    postProgress(99, finishLabel)
                }
                return@execute
            }
            if (progress > 0f && !finishPhase) {
                val percent = progress.toInt().coerceIn(0, 100)
                if (percent != lastPercent || now - lastEmitAt >= 450) {
                    lastPercent = percent
                    lastEmitAt = now
                    val etaText = if (eta > 0) " · ETA ${eta}s" else ""
                    val text = "downloading… $percent%$etaText"
                    if (text != lastText) {
                        lastText = text
                        postProgress(percent, text)
                    }
                }
            }
        }
    }

    private fun pickDownloadedFile(files: List<File>): File {
        if (files.isEmpty()) throw IllegalStateException("Nothing was downloaded.")
        val intermediate = Regex("""\.f[0-9A-Za-z_-]+\.[A-Za-z0-9]+$""")
        val finished = files.filter { !intermediate.containsMatchIn(it.name) }
        if (finished.isNotEmpty()) return finished.maxByOrNull { it.length() }!!
        throw IllegalStateException("Could not finish the file (merging failed). Try again.")
    }

    private fun clearDirectory(dir: File) {
        try {
            dir.listFiles()?.forEach { it.deleteRecursively() }
        } catch (_: Exception) {
        }
    }

    private fun postProgress(percent: Int, message: String) {
        runOnUiThread {
            if (!isFinishing && !isDestroyed && downloading) {
                showProgress(percent, message)
            }
        }
    }

    private fun sanitizeFilename(raw: String?): String? {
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

    private fun mimeTypeFor(file: File): String =
        when (file.extension.lowercase()) {
            "mp4", "m4v" -> "video/mp4"
            "webm" -> "video/webm"
            "mkv" -> "video/x-matroska"
            "mov" -> "video/quicktime"
            "avi" -> "video/x-msvideo"
            "flv" -> "video/x-flv"
            "mp3" -> "audio/mpeg"
            "m4a" -> "audio/mp4"
            "opus" -> "audio/opus"
            "ogg" -> "audio/ogg"
            "wav" -> "audio/wav"
            "aac" -> "audio/aac"
            else -> "application/octet-stream"
        }

    private fun publishToDownloads(file: File): String {
        val safeName = sanitizeFilename(file.name)
            ?: "clippull-${System.currentTimeMillis()}.${file.extension.ifBlank { "mp4" }}"
        val mime = mimeTypeFor(file)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, safeName)
                put(MediaStore.Downloads.MIME_TYPE, mime)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/clippull")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Could not create a file in Downloads.")
            try {
                val output = resolver.openOutputStream(uri)
                    ?: throw IllegalStateException("Could not write to Downloads.")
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
            return safeName
        }

        @Suppress("DEPRECATION")
        val publicDownloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        val folder = File(publicDownloads, "clippull").apply { mkdirs() }
        val target = uniqueFile(folder, safeName)
        return try {
            file.copyTo(target, overwrite = false)
            MediaScannerConnection.scanFile(this, arrayOf(target.absolutePath), arrayOf(mime), null)
            target.name
        } catch (_: Exception) {
            val fallbackDir = File(
                getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: filesDir,
                "clippull",
            ).apply { mkdirs() }
            val fallback = uniqueFile(fallbackDir, safeName)
            file.copyTo(fallback, overwrite = false)
            fallback.name
        }
    }

    private fun cleanError(error: Throwable): String {
        val raw = (error.message ?: error.toString())
            .replace(Regex("\u001B\\[[0-9;]*m"), "")
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("WARNING") }
            .toList()
        val last = raw.lastOrNull() ?: "Something went wrong."
        val cleaned = last.removePrefix("ERROR:").trim().ifEmpty { "Something went wrong." }
        return when {
            cleaned.contains("Sign in to confirm", ignoreCase = true) ->
                "YouTube asked for a sign-in check. Try again in a moment."
            cleaned.contains("Unsupported URL", ignoreCase = true) ->
                "That link isn't supported."
            cleaned.length > 300 -> cleaned.take(300) + "…"
            else -> cleaned
        }
    }

    // ---- Status / error helpers --------------------------------------------

    private fun setStatus(message: String?) {
        if (message == null) {
            statusView.visibility = View.GONE
            return
        }
        statusView.text = message
        statusView.visibility = View.VISIBLE
    }

    private fun showError(message: String?) {
        if (message.isNullOrBlank()) {
            errorView.visibility = View.GONE
            return
        }
        errorView.text = message
        errorView.visibility = View.VISIBLE
    }

    private fun hideError() {
        errorView.visibility = View.GONE
    }

    private fun showProgress(percent: Int, message: String) {
        progressRow.visibility = View.VISIBLE
        progressBar.progress = percent.coerceIn(0, 100)
        progressText.text = message
    }

    private fun hideProgress() {
        progressRow.visibility = View.GONE
    }

    private fun hideResult() {
        resultCard.visibility = View.GONE
        currentInfoFile = null
        qualityOptions = emptyList()
        selectedQualityIndex = 0
        if (::qualityList.isInitialized) qualityList.removeAllViews()
        hideProgress()
        setStatus(null)
    }

    // ---- Automatic app updates ---------------------------------------------

    private fun cleanupOldUpdateFiles() {
        Thread {
            try {
                val updates = File(filesDir, "updates")
                updates.listFiles()?.forEach { file ->
                    val match = Regex("""clippull-(\d+)\.apk(?:\.part)?""").matchEntire(file.name)
                    val code = match?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
                    if (code <= BuildConfig.VERSION_CODE) file.delete()
                }
                val infoDir = File(cacheDir, "ytdlp-info")
                val cutoff = System.currentTimeMillis() - 6 * 60 * 60 * 1000L
                infoDir.listFiles()?.forEach { file ->
                    if (file.lastModified() < cutoff) file.delete()
                }
            } catch (_: Exception) {
            }
        }.start()
    }

    private fun updateApkFile(update: UpdateInfo): File =
        File(File(filesDir, "updates"), "clippull-${update.versionCode}.apk")

    private fun maybeCheckForUpdates() {
        val known = pendingUpdate
        if (known != null) {
            if (updateApkFile(known).isFile) {
                maybeLaunchUpdateInstaller()
            } else if (!updateDownloading) {
                scheduleUpdateTick(UPDATE_DOWNLOAD_DELAY_MS)
            }
            return
        }
        if (updateCheckRunning) return
        val now = System.currentTimeMillis()
        if (lastUpdateCheckAt != 0L && now - lastUpdateCheckAt < UPDATE_CHECK_INTERVAL_MS) return
        checkForUpdates()
    }

    private fun isOnMeteredNetwork(): Boolean = try {
        val manager = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        manager.isActiveNetworkMetered
    } catch (_: Exception) {
        true
    }

    private fun checkForUpdates() {
        if (updateCheckRunning) return
        updateCheckRunning = true
        lastUpdateCheckAt = System.currentTimeMillis()
        Thread {
            var found: UpdateInfo? = null
            var checked = false
            var connection: HttpURLConnection? = null
            try {
                connection = (URL(UPDATE_MANIFEST_URL).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 8000
                    readTimeout = 8000
                    instanceFollowRedirects = true
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("Cache-Control", "no-cache")
                    setRequestProperty("User-Agent", "clippull-android/${BuildConfig.VERSION_NAME}")
                }
                if (connection.responseCode in 200..299) {
                    val body = connection.inputStream.bufferedReader().use { it.readText() }
                    val json = JSONObject(body)
                    val code = json.optInt("versionCode", 0)
                    if (code > 0) checked = true
                    if (code > BuildConfig.VERSION_CODE) {
                        val apkUrl = json.optString("apkUrl", UPDATE_APK_URL).ifBlank { UPDATE_APK_URL }
                        if (apkUrl.startsWith("https://")) {
                            found = UpdateInfo(
                                versionCode = code,
                                versionName = json.optString("versionName", code.toString()),
                                apkUrl = apkUrl,
                                sha256 = json.optString("sha256", "").trim().lowercase(),
                                size = json.optLong("size", 0L),
                            )
                        }
                    }
                }
            } catch (_: Exception) {
                // Offline or manifest unavailable; try again later.
            } finally {
                connection?.disconnect()
            }
            val update = found
            val verifiedExisting = if (update != null) {
                val existing = updateApkFile(update)
                val ready = existing.isFile && verifyUpdateApk(existing, update)
                if (existing.isFile && !ready) existing.delete()
                if (ready) existing else null
            } else {
                null
            }
            runOnUiThread {
                updateCheckRunning = false
                if (!checked) {
                    // Retry sooner than the usual interval after a failed check.
                    lastUpdateCheckAt = System.currentTimeMillis() -
                        UPDATE_CHECK_INTERVAL_MS + UPDATE_CHECK_RETRY_MS
                }
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (update != null) {
                    pendingUpdate = update
                    if (verifiedExisting != null) {
                        onUpdateReady(update, verifiedExisting)
                    } else {
                        scheduleUpdateTick(UPDATE_DOWNLOAD_DELAY_MS)
                    }
                }
            }
        }.start()
    }

    private val updateTickRunnable = Runnable { maybeStartUpdateDownload() }

    private fun scheduleUpdateTick(delayMs: Long) {
        handler.removeCallbacks(updateTickRunnable)
        handler.postDelayed(updateTickRunnable, delayMs)
    }

    private fun maybeStartUpdateDownload() {
        val update = pendingUpdate ?: return
        if (updateDownloading || isFinishing || isDestroyed) return
        if (!isForeground) return
        if (fetching || downloading) {
            scheduleUpdateTick(UPDATE_DOWNLOAD_DELAY_MS)
            return
        }
        val target = updateApkFile(update)
        if (target.isFile) {
            onUpdateReady(update, target)
            return
        }
        if (!allowMeteredUpdate && isOnMeteredNetwork()) {
            showUpdateStatus(
                "Update ${update.versionName} downloads automatically on Wi-Fi — tap to download now",
            )
            scheduleUpdateTick(UPDATE_RETRY_MS)
            return
        }
        updateDownloading = true
        showUpdateStatus("Downloading update ${update.versionName}…")
        Thread {
            var ready: File? = null
            try {
                val dir = File(filesDir, "updates").apply { mkdirs() }
                val part = File(dir, "${target.name}.part")
                downloadUpdateApk(update, part) { done, total ->
                    val label = if (total > 0) {
                        val pct = ((done * 100) / total).toInt().coerceIn(0, 100)
                        "Downloading update ${update.versionName}… $pct%"
                    } else {
                        "Downloading update ${update.versionName}…"
                    }
                    showUpdateStatus(label)
                }
                if (update.sha256.isNotBlank() &&
                    !sha256Hex(part).equals(update.sha256, ignoreCase = true)
                ) {
                    part.delete()
                    throw IOException("checksum mismatch")
                }
                if (!verifyUpdateApk(part, update)) {
                    part.delete()
                    throw IOException("verification failed")
                }
                if (target.exists()) target.delete()
                if (!part.renameTo(target)) {
                    part.copyTo(target, overwrite = true)
                    part.delete()
                }
                ready = target
            } catch (_: Exception) {
            }
            runOnUiThread {
                updateDownloading = false
                allowMeteredUpdate = false
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (ready != null) {
                    onUpdateReady(update, ready!!)
                } else {
                    showUpdateStatus("Update download will resume later")
                    scheduleUpdateTick(UPDATE_RETRY_MS)
                }
            }
        }.start()
    }

    private fun downloadUpdateApk(update: UpdateInfo, part: File, onProgress: (Long, Long) -> Unit) {
        part.parentFile?.mkdirs()
        var currentUrl = URL(update.apkUrl)
        var redirects = 0
        var restarted = false
        while (true) {
            val existing = if (part.isFile) part.length() else 0L
            val connection = (currentUrl.openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 20_000
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", "clippull-android/${BuildConfig.VERSION_NAME}")
                setRequestProperty("Accept", "application/octet-stream")
                if (existing > 0) setRequestProperty("Range", "bytes=$existing-")
            }
            val code = try {
                connection.responseCode
            } catch (error: Exception) {
                connection.disconnect()
                throw error
            }
            if (code in 300..399) {
                val location = connection.getHeaderField("Location")
                connection.disconnect()
                if (location.isNullOrBlank() || ++redirects > 6) {
                    throw IOException("Update download redirect failed.")
                }
                currentUrl = URL(currentUrl, location)
                continue
            }
            if (code == 416) {
                connection.disconnect()
                if (restarted) throw IOException("Update download failed.")
                restarted = true
                part.delete()
                continue
            }
            if (code !in 200..299) {
                connection.disconnect()
                throw IOException("Update download failed (HTTP $code).")
            }
            val append = existing > 0 && code == 206
            if (existing > 0 && !append) part.delete()
            val baseLength = if (append) existing else 0L
            val total = connection.contentLengthLong.takeIf { it > 0 }?.let { baseLength + it } ?: update.size
            try {
                connection.inputStream.use { input ->
                    FileOutputStream(part, append).use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var done = baseLength
                        var lastReport = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            done += read
                            val now = System.currentTimeMillis()
                            if (now - lastReport >= 400) {
                                lastReport = now
                                onProgress(done, total)
                            }
                        }
                        output.flush()
                        onProgress(done, total)
                    }
                }
            } finally {
                connection.disconnect()
            }
            return
        }
    }

    private fun onUpdateReady(update: UpdateInfo, apk: File) {
        if (!apk.isFile) return
        if (!packageManager.canRequestPackageInstalls()) {
            showUpdateStatus("Allow install permission for automatic updates →")
        } else {
            showUpdateStatus("Update ${update.versionName} ready")
        }
        maybeLaunchUpdateInstaller()
    }

    private fun maybeLaunchUpdateInstaller() {
        val update = pendingUpdate ?: return
        if (!isForeground || isFinishing || isDestroyed) return
        if (fetching || downloading || fullScreenShowing) return
        val apk = updateApkFile(update)
        if (!apk.isFile) return
        if (!packageManager.canRequestPackageInstalls()) {
            showUpdateStatus("Allow install permission for automatic updates →")
            maybeAskInstallPermissionOnce()
            return
        }
        val now = System.currentTimeMillis()
        if (now - lastFullScreenAdShownAt < AD_INSTALLER_QUIET_MS) {
            showUpdateStatus("Update ${update.versionName} ready — tap to install")
            return
        }
        if (lastInstallPromptCode == update.versionCode &&
            now - lastInstallPromptAt < INSTALL_PROMPT_COOLDOWN_MS
        ) {
            showUpdateStatus("Update ${update.versionName} ready — tap to install")
            return
        }
        launchUpdateInstaller(update, apk)
    }

    private fun maybeAskInstallPermissionOnce() {
        if (isFinishing || isDestroyed) return
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        if (prefs.getBoolean(KEY_INSTALL_PERMISSION_ASKED, false)) return
        prefs.edit().putBoolean(KEY_INSTALL_PERMISSION_ASKED, true).apply()
        AlertDialog.Builder(this)
            .setTitle("Turn on automatic updates")
            .setMessage(
                "Android needs permission to install clippull updates. " +
                    "Tap Allow, then turn on \"Allow from this source\". " +
                    "After that, updates download and open the installer automatically.",
            )
            .setPositiveButton("Allow") { _, _ -> openInstallPermissionSettings() }
            .setNegativeButton("Later") { _, _ -> }
            .show()
    }

    private fun openInstallPermissionSettings() {
        try {
            startActivity(
                Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:$packageName"),
                ),
            )
        } catch (_: Exception) {
            try {
                startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS))
            } catch (_: Exception) {
                Toast.makeText(
                    this,
                    "Open Settings and allow installs for clippull",
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
    }

    private fun launchUpdateInstaller(update: UpdateInfo, apk: File) {
        val uri = try {
            FileProvider.getUriForFile(this, "$packageName.fileprovider", apk)
        } catch (_: Exception) {
            showUpdateStatus("Update ${update.versionName} ready — tap to install")
            return
        }
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            val now = System.currentTimeMillis()
            lastInstallPromptAt = now
            lastInstallPromptCode = update.versionCode
            getSharedPreferences(PREFS, MODE_PRIVATE)
                .edit()
                .putLong(KEY_INSTALL_PROMPT_AT, now)
                .putInt(KEY_INSTALL_PROMPT_CODE, update.versionCode)
                .apply()
            showUpdateStatus("Opening installer for clippull ${update.versionName}…")
            startActivity(intent)
        } catch (_: Exception) {
            showUpdateStatus("Update ${update.versionName} ready — tap to install")
        }
    }

    private fun handleUpdateViewClick() {
        val update = pendingUpdate ?: return
        val apk = updateApkFile(update)
        if (!packageManager.canRequestPackageInstalls()) {
            openInstallPermissionSettings()
            return
        }
        if (apk.isFile) {
            lastInstallPromptCode = 0
            lastInstallPromptAt = 0L
            launchUpdateInstaller(update, apk)
        } else if (!updateDownloading) {
            if (isOnMeteredNetwork()) allowMeteredUpdate = true
            scheduleUpdateTick(0L)
        }
    }

    private fun showUpdateStatus(message: String?) {
        runOnUiThread {
            if (!::updateView.isInitialized) return@runOnUiThread
            if (message.isNullOrBlank()) {
                updateView.visibility = View.GONE
            } else {
                updateView.text = message
                updateView.visibility = View.VISIBLE
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun verifyUpdateApk(file: File, update: UpdateInfo): Boolean {
        if (!file.isFile || file.length() <= 0L) return false
        if (update.size > 0L && file.length() != update.size) return false
        if (update.sha256.isNotBlank() &&
            !sha256Hex(file).equals(update.sha256, ignoreCase = true)
        ) {
            return false
        }
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            PackageManager.GET_SIGNATURES
        }
        val archive = packageManager.getPackageArchiveInfo(file.absolutePath, flags) ?: return false
        if (archive.packageName != packageName) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            if (archive.longVersionCode != update.versionCode.toLong()) return false
            val archiveSigners = archive.signingInfo?.apkContentsSigners ?: return false
            val current = packageManager.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                .signingInfo?.apkContentsSigners ?: return false
            return signersMatch(archiveSigners, current)
        }
        if (archive.versionCode != update.versionCode) return false
        val archiveSigners = archive.signatures ?: return false
        val current = packageManager.getPackageInfo(packageName, PackageManager.GET_SIGNATURES)
            .signatures ?: return false
        return signersMatch(archiveSigners, current)
    }

    private fun signersMatch(archive: Array<Signature>, current: Array<Signature>): Boolean {
        if (archive.isEmpty() || current.isEmpty()) return false
        return archive.any { candidate ->
            val bytes = candidate.toByteArray()
            current.any { it.toByteArray().contentEquals(bytes) }
        }
    }

    private fun sha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { byte ->
            (byte.toInt() and 0xFF).toString(16).padStart(2, '0')
        }
    }

    // ---- Consent (Google UMP) + SDK init ------------------------------------

    private fun gatherConsent() {
        val params = ConsentRequestParameters.Builder().build()
        val info = UserMessagingPlatform.getConsentInformation(this)
        consentInformation = info

        info.requestConsentInfoUpdate(
            this,
            params,
            object : ConsentInformation.OnConsentInfoUpdateSuccessListener {
                override fun onConsentInfoUpdateSuccess() {
                    UserMessagingPlatform.loadAndShowConsentFormIfRequired(this@MainActivity) { _: FormError? ->
                        if (info.canRequestAds()) initializeAdsIfNeeded()
                    }
                }
            },
            object : ConsentInformation.OnConsentInfoUpdateFailureListener {
                override fun onConsentInfoUpdateFailure(requestError: FormError?) {
                    if (info.canRequestAds()) initializeAdsIfNeeded()
                }
            },
        )

        if (info.canRequestAds()) initializeAdsIfNeeded()
    }

    private fun initializeAdsIfNeeded() {
        if (adsInitialized || adsInitializing || isFinishing || isDestroyed) return
        adsInitializing = true
        MobileAds.initialize(this) {
            adsInitializing = false
            if (isFinishing || isDestroyed) return@initialize
            adsInitialized = true
            loadBanner()
            loadAppOpen()
            loadInterstitial()
            loadRewarded()
        }
    }

    private fun loadBanner() {
        if (!::adView.isInitialized) return
        adView.post {
            if (isFinishing || isDestroyed) return@post
            val widthDp =
                (resources.displayMetrics.widthPixels / resources.displayMetrics.density).toInt()
            adView.setAdSize(
                AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(this, widthDp),
            )
            adView.loadAd(AdRequest.Builder().build())
        }
    }

    // ---- App Open ad --------------------------------------------------------

    private fun loadAppOpen() {
        if (!adsInitialized || appOpenAd != null || loadingAppOpen) return
        if (isFinishing || isDestroyed) return
        loadingAppOpen = true
        AppOpenAd.load(
            this,
            BuildConfig.ADMOB_APP_OPEN_ID,
            AdRequest.Builder().build(),
            AppOpenAd.APP_OPEN_AD_ORIENTATION_PORTRAIT,
            object : AppOpenAdLoadCallback() {
                override fun onAdLoaded(ad: AppOpenAd) {
                    loadingAppOpen = false
                    if (isFinishing || isDestroyed) return
                    appOpenAd = ad
                    maybeShowAppOpen()
                }

                override fun onAdFailedToLoad(loadAdError: LoadAdError) {
                    loadingAppOpen = false
                    if (!isFinishing && !isDestroyed) {
                        handler.postDelayed({ loadAppOpen() }, RETRY_MS)
                    }
                }
            },
        )
    }

    private fun maybeShowAppOpen() {
        if (!isForeground || !appOpenEligible || fullScreenShowing) return
        if (isFinishing || isDestroyed) return
        val now = System.currentTimeMillis()
        if (now - lastAppOpenShownAt < APP_OPEN_COOLDOWN_MS) {
            appOpenEligible = false
            return
        }
        val ad = appOpenAd ?: return
        appOpenAd = null
        appOpenEligible = false
        fullScreenShowing = true
        wentBackgroundAt = 0L
        lastFullScreenAdShownAt = now
        lastAppOpenShownAt = now
        getSharedPreferences(PREFS, MODE_PRIVATE)
            .edit()
            .putLong(KEY_APP_OPEN_SHOWN_AT, now)
            .apply()

        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                endFullScreen()
                loadAppOpen()
            }

            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                endFullScreen()
                loadAppOpen()
            }
        }
        ad.show(this)
    }

    // ---- Interstitial ad (after a download finishes) ------------------------

    private fun loadInterstitial() {
        if (!adsInitialized || interstitialAd != null || loadingInterstitial) return
        if (isFinishing || isDestroyed) return
        loadingInterstitial = true
        InterstitialAd.load(
            this,
            BuildConfig.ADMOB_INTERSTITIAL_ID,
            AdRequest.Builder().build(),
            object : InterstitialAdLoadCallback() {
                override fun onAdLoaded(ad: InterstitialAd) {
                    loadingInterstitial = false
                    if (isFinishing || isDestroyed) return
                    interstitialAd = ad
                }

                override fun onAdFailedToLoad(loadAdError: LoadAdError) {
                    loadingInterstitial = false
                    if (!isFinishing && !isDestroyed) {
                        handler.postDelayed({ loadInterstitial() }, RETRY_MS)
                    }
                }
            },
        )
    }

    private fun maybeShowInterstitial() {
        if (!isForeground || fullScreenShowing) return
        if (isFinishing || isDestroyed) return
        val now = System.currentTimeMillis()
        if (now - lastInterstitialShownAt < INTERSTITIAL_COOLDOWN_MS) return
        val ad = interstitialAd ?: run {
            loadInterstitial()
            return
        }
        interstitialAd = null
        lastInterstitialShownAt = now
        lastFullScreenAdShownAt = now
        fullScreenShowing = true
        wentBackgroundAt = 0L

        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                endFullScreen()
                loadInterstitial()
            }

            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                endFullScreen()
                loadInterstitial()
            }
        }
        ad.show(this)
    }

    // ---- Rewarded ad (HD unlock) --------------------------------------------

    private fun loadRewarded() {
        if (!adsInitialized || rewardedAd != null || loadingRewarded) return
        if (isFinishing || isDestroyed) return
        loadingRewarded = true
        RewardedAd.load(
            this,
            BuildConfig.ADMOB_REWARDED_ID,
            AdRequest.Builder().build(),
            object : RewardedAdLoadCallback() {
                override fun onAdLoaded(ad: RewardedAd) {
                    loadingRewarded = false
                    if (isFinishing || isDestroyed) return
                    rewardedAd = ad
                }

                override fun onAdFailedToLoad(loadAdError: LoadAdError) {
                    loadingRewarded = false
                    if (!isFinishing && !isDestroyed) {
                        handler.postDelayed({ loadRewarded() }, RETRY_MS)
                    }
                }
            },
        )
    }

    private fun requestRewardedAd(callback: (Boolean) -> Unit) {
        if (isFinishing || isDestroyed || fullScreenShowing) {
            callback(false)
            return
        }
        val ad = rewardedAd
        if (ad == null) {
            loadRewarded()
            callback(false)
            return
        }
        rewardedAd = null
        rewardedEarned = false
        rewardedCallback = callback
        fullScreenShowing = true
        wentBackgroundAt = 0L
        lastFullScreenAdShownAt = System.currentTimeMillis()

        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                val earned = rewardedEarned
                rewardedEarned = false
                endFullScreen()
                loadRewarded()
                finishReward(earned)
            }

            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                rewardedEarned = false
                endFullScreen()
                loadRewarded()
                finishReward(false)
            }
        }
        ad.show(this) {
            rewardedEarned = true
        }
    }

    private fun finishReward(value: Boolean) {
        val callback = rewardedCallback
        rewardedCallback = null
        callback?.invoke(value)
    }

    private fun endFullScreen() {
        fullScreenShowing = false
        wentBackgroundAt = 0L
    }

    // ---- Lifecycle ----------------------------------------------------------

    override fun onPause() {
        super.onPause()
        isForeground = false
        if (!fullScreenShowing) {
            wentBackgroundAt = System.currentTimeMillis()
            appOpenEligible = false
        }
        if (::adView.isInitialized) adView.pause()
    }

    override fun onResume() {
        super.onResume()
        if (::adView.isInitialized) adView.resume()
        isForeground = true

        val now = System.currentTimeMillis()
        val returning = !firstResume
        val cameBack = returning &&
            wentBackgroundAt > 0L &&
            now - wentBackgroundAt >= BACKGROUND_RESUME_MS
        if ((firstResume || cameBack) && now - lastAppOpenShownAt >= APP_OPEN_COOLDOWN_MS) {
            appOpenEligible = true
        }
        firstResume = false
        wentBackgroundAt = 0L
        maybeShowAppOpen()
        if (returning) maybeCheckForUpdates()
        maybeLaunchUpdateInstaller()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        if (::adView.isInitialized) adView.destroy()
        super.onDestroy()
    }

    private data class UpdateInfo(
        val versionCode: Int,
        val versionName: String,
        val apkUrl: String,
        val sha256: String = "",
        val size: Long = 0L,
    )

    companion object {
        private const val PREFS = "settings"
        private const val KEY_APP_OPEN_SHOWN_AT = "app_open_shown_at"
        private const val KEY_INSTALL_PROMPT_AT = "install_prompt_at"
        private const val KEY_INSTALL_PROMPT_CODE = "install_prompt_code"
        private const val KEY_INSTALL_PERMISSION_ASKED = "install_permission_asked"

        private const val ENGINE_STARTING = "Preparing downloader…"

        private const val UPDATE_MANIFEST_URL =
            "https://github.com/akinbinujames8-ux/clippull/releases/latest/download/clippull-version.json"
        private const val UPDATE_APK_URL =
            "https://github.com/akinbinujames8-ux/clippull/releases/latest/download/clippull-android.apk"
        private const val UPDATE_CHECK_START_DELAY_MS = 2500L
        private const val UPDATE_CHECK_INTERVAL_MS = 6 * 60 * 60 * 1000L
        private const val UPDATE_CHECK_RETRY_MS = 15 * 60 * 1000L
        private const val UPDATE_DOWNLOAD_DELAY_MS = 5000L
        private const val UPDATE_RETRY_MS = 5 * 60 * 1000L
        private const val INSTALL_PROMPT_COOLDOWN_MS = 60 * 60 * 1000L
        private const val AD_INSTALLER_QUIET_MS = 20_000L

        private const val RETRY_MS = 30_000L
        private const val INTERSTITIAL_DELAY_MS = 900L
        private const val INTERSTITIAL_COOLDOWN_MS = 60_000L
        private const val BACKGROUND_RESUME_MS = 15_000L
        private const val APP_OPEN_COOLDOWN_MS = 15 * 60_000L

        private const val HD_MIN_HEIGHT = 1080
    }
}

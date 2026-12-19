package com.clippull.app

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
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
import com.google.android.gms.ump.ConsentInformation
import com.google.android.gms.ump.ConsentRequestParameters
import com.google.android.gms.ump.FormError
import com.google.android.gms.ump.UserMessagingPlatform
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import com.yausername.youtubedl_android.mapper.VideoFormat
import com.yausername.youtubedl_android.mapper.VideoInfo
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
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
    private lateinit var progressRow: LinearLayout
    private lateinit var progressBar: ProgressBar
    private lateinit var progressText: TextView
    private lateinit var resultCard: LinearLayout
    private lateinit var thumbView: ImageView
    private lateinit var titleView: TextView
    private lateinit var metaView: TextView
    private lateinit var qualitySpinner: Spinner
    private lateinit var hdNote: TextView
    private lateinit var downloadBtn: Button
    private lateinit var adView: AdView

    // ---- Engine / content state --------------------------------------------

    private data class QualityOption(val label: String, val kind: String, val height: Int?)

    private var engineReady = false
    private var fetching = false
    private var downloading = false
    private var hdAvailable = false
    private var currentInfo: VideoInfo? = null
    private var currentUrl = ""
    private var qualities: List<QualityOption> = emptyList()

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

    // ---- Update state -------------------------------------------------------

    private var pendingUpdate: UpdateInfo? = null
    private var updateDialogShowing = false
    private var lastUpdatePromptAt = 0L
    private var lastUpdatePromptCode = 0
    private var lastUpdateCheckAt = 0L

    private val handler = Handler(Looper.getMainLooper())

    @SuppressLint("SetTextI18n")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        lastAppOpenShownAt = prefs.getLong(KEY_APP_OPEN_SHOWN_AT, 0L)
        lastUpdatePromptAt = prefs.getLong(KEY_UPDATE_PROMPT_AT, 0L)
        lastUpdatePromptCode = prefs.getInt(KEY_UPDATE_PROMPT_CODE, 0)

        buildUi()
        initEngine()
        gatherConsent()
        handler.postDelayed({
            if (!isFinishing && !isDestroyed) checkForUpdates()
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

        qualitySpinner = Spinner(this).apply {
            backgroundTintList = ColorStateList.valueOf(accentColor)
        }
        resultCard.addView(qualitySpinner, lineParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 14))

        hdNote = label("HD formats unlock after a short rewarded ad.", 12f, mutedColor).apply {
            visibility = View.GONE
        }
        resultCard.addView(hdNote, lineParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 6))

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
            if (failure == null) maybeUpdateYtDlp()
        }.start()
    }

    private fun maybeUpdateYtDlp() {
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (now - prefs.getLong(KEY_YTDLP_UPDATE_AT, 0L) < YTDLP_UPDATE_INTERVAL_MS) return
        try {
            // Library updater fetches the latest stable yt-dlp and re-initializes it.
            YoutubeDL.getInstance().updateYoutubeDL(applicationContext)
            prefs.edit().putLong(KEY_YTDLP_UPDATE_AT, now).apply()
        } catch (_: Exception) {
            // Keep the bundled yt-dlp; retry on the next launch.
        }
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
                YoutubeDL.getInstance().getInfo(request)
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                fetching = false
                fetchBtn.isEnabled = engineReady
                fetchBtn.alpha = if (engineReady) 1f else 0.55f
                setStatus(null)
                outcome.onSuccess { info -> renderInfo(url, info) }
                    .onFailure { showError(cleanError(it)) }
            }
        }.start()
    }

    private fun renderInfo(url: String, info: VideoInfo) {
        currentUrl = url
        currentInfo = info
        titleView.text = info.title ?: info.fulltitle ?: "Video"
        formatDuration(info.duration)?.let { duration ->
            // included below once meta parts are assembled
        }
        val parts = mutableListOf<String>()
        info.uploader?.takeIf { it.isNotBlank() }?.let { parts.add(it) }
        val source = info.extractorKey ?: info.extractor
        source?.takeIf { it.isNotBlank() }?.let { parts.add(it.lowercase().replaceFirstChar { c -> c.uppercase() }) }
        formatDuration(info.duration)?.let { parts.add(it) }
        metaView.text = parts.joinToString(" · ")

        val thumbnailUrl = info.thumbnail ?: info.thumbnails?.lastOrNull()?.url
        thumbView.setImageDrawable(null)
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

        val heights = info.formats.orEmpty()
            .filter { format -> format.height > 0 && format.vcodec != "none" }
            .map { it.height }
            .distinct()
            .sortedDescending()
        val maxHeight = heights.maxOrNull() ?: info.height
        hdAvailable = maxHeight >= HD_MIN_HEIGHT
        hdNote.visibility = if (hdAvailable) View.VISIBLE else View.GONE

        val options = mutableListOf(QualityOption("Best available", "best", null))
        heights.filter { it <= HD_MIN_HEIGHT }.forEach { height ->
            val suffix = if (height >= HD_MIN_HEIGHT) " (HD)" else ""
            options.add(QualityOption("${height}p$suffix", "video", height))
        }
        options.add(QualityOption("Audio only — MP3", "audio", null))
        qualities = options

        val adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            options.map { it.label },
        ).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        qualitySpinner.adapter = adapter
        qualitySpinner.setSelection(0)
        downloadBtn.text = "Download"
        downloadBtn.isEnabled = true
        hideProgress()
        resultCard.visibility = View.VISIBLE
        scrollView.post {
            scrollView.smoothScrollTo(0, resultCard.top)
        }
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
        val info = currentInfo ?: return
        val option = qualities.getOrNull(qualitySpinner.selectedItemPosition) ?: return
        hideError()
        val wantsHd =
            (option.kind == "video" && (option.height ?: 0) >= HD_MIN_HEIGHT) ||
                (option.kind == "best" && hdAvailable && (info.height >= HD_MIN_HEIGHT || hdAvailable))
        if (wantsHd) {
            downloadBtn.isEnabled = false
            downloadBtn.text = "HD ad…"
            setStatus("HD unlocks after a short ad…")
            requestRewardedAd { rewarded ->
                if (isFinishing || isDestroyed) return@requestRewardedAd
                if (!rewarded) {
                    downloadBtn.isEnabled = true
                    downloadBtn.text = "Download"
                    setStatus(null)
                    showError("HD ad was not finished. Pick a lower quality or try again.")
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
        downloading = true
        downloadBtn.isEnabled = false
        downloadBtn.text = "Downloading…"
        hideError()
        showProgress(0, "starting download…")

        val dir = File(cacheDir, "dl-${UUID.randomUUID()}").apply { mkdirs() }
        Thread {
            var savedName: String? = null
            var failure: String? = null
            try {
                val request = YoutubeDLRequest(url)
                request.addOption("--no-playlist")
                request.addOption("--no-warnings")
                request.addOption("--newline")
                request.addOption("-o", File(dir, "%(title)s [%(id)s].%(ext)s").absolutePath)

                if (option.kind == "audio") {
                    request.addOption("-f", "bestaudio/best")
                    request.addOption("-x")
                    request.addOption("--audio-format", "mp3")
                    request.addOption("--audio-quality", "0")
                } else {
                    val height = (option.height ?: HD_MIN_HEIGHT).coerceAtLeast(144)
                    request.addOption(
                        "-f",
                        "bestvideo[height<=$height][ext=mp4]+bestaudio[ext=m4a]/" +
                            "bestvideo[height<=$height]+bestaudio/" +
                            "best[height<=$height][ext=mp4]/best[height<=$height]/best",
                    )
                    request.addOption("--merge-output-format", "mp4")
                }

                val processId = "clippull-${System.nanoTime()}"
                var lastPercent = -1f
                var lastEmitAt = 0L
                YoutubeDL.getInstance().execute(request, processId) { progress, eta, _ ->
                    val now = System.currentTimeMillis()
                    if (progress > 0f && (progress - lastPercent >= 1f || now - lastEmitAt >= 500)) {
                        lastPercent = progress
                        lastEmitAt = now
                        val percent = progress.toInt().coerceIn(0, 100)
                        val etaText = if (eta > 0) " · ETA ${eta}s" else ""
                        runOnUiThread {
                            if (!isFinishing && !isDestroyed) {
                                showProgress(percent, "downloading… $percent%$etaText")
                            }
                        }
                    }
                }

                val files = dir.listFiles()
                    ?.filter { it.isFile && it.length() > 0 && !it.name.endsWith(".part") && !it.name.endsWith(".ytdl") }
                    .orEmpty()
                if (files.isEmpty()) throw IllegalStateException("Nothing was downloaded.")
                val output = files.maxByOrNull { it.length() }
                    ?: throw IllegalStateException("Nothing was downloaded.")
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
                        if (!isFinishing && !isDestroyed) maybeShowInterstitial()
                    }, INTERSTITIAL_DELAY_MS)
                }
            }
        }.start()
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
        currentInfo = null
        qualities = emptyList()
        hideProgress()
        setStatus(null)
    }

    // ---- Online updates -----------------------------------------------------

    private fun maybeCheckForUpdates() {
        val now = System.currentTimeMillis()
        if (lastUpdateCheckAt != 0L && now - lastUpdateCheckAt < UPDATE_CHECK_INTERVAL_MS) return
        checkForUpdates()
    }

    private fun checkForUpdates() {
        lastUpdateCheckAt = System.currentTimeMillis()
        Thread {
            var info: UpdateInfo? = null
            var connection: HttpURLConnection? = null
            try {
                connection = (URL(UPDATE_MANIFEST_URL).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 8000
                    readTimeout = 8000
                    instanceFollowRedirects = true
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("Cache-Control", "no-cache")
                }
                if (connection.responseCode in 200..299) {
                    val body = connection.inputStream.bufferedReader().use { it.readText() }
                    val json = JSONObject(body)
                    val code = json.optInt("versionCode", 0)
                    if (code > BuildConfig.VERSION_CODE) {
                        info = UpdateInfo(
                            versionCode = code,
                            versionName = json.optString("versionName", code.toString()),
                            apkUrl = json.optString("apkUrl", UPDATE_APK_URL),
                        )
                    }
                }
            } catch (_: Exception) {
                // Offline or manifest unavailable; the next check retries.
            } finally {
                connection?.disconnect()
            }
            val update = info ?: return@Thread
            runOnUiThread {
                if (!isFinishing && !isDestroyed) {
                    pendingUpdate = update
                    maybeShowUpdateDialog()
                }
            }
        }.start()
    }

    private fun maybeShowUpdateDialog() {
        if (!isForeground || updateDialogShowing) return
        if (isFinishing || isDestroyed) return
        if (fullScreenShowing) {
            handler.removeCallbacks(updateRetryRunnable)
            handler.postDelayed(updateRetryRunnable, UPDATE_PROMPT_RETRY_MS)
            return
        }
        val update = pendingUpdate ?: return
        val now = System.currentTimeMillis()
        if (update.versionCode == lastUpdatePromptCode &&
            now - lastUpdatePromptAt < UPDATE_PROMPT_COOLDOWN_MS
        ) {
            return
        }
        pendingUpdate = null
        updateDialogShowing = true
        lastUpdatePromptAt = now
        lastUpdatePromptCode = update.versionCode
        getSharedPreferences(PREFS, MODE_PRIVATE)
            .edit()
            .putLong(KEY_UPDATE_PROMPT_AT, now)
            .putInt(KEY_UPDATE_PROMPT_CODE, update.versionCode)
            .apply()

        AlertDialog.Builder(this)
            .setTitle("Update available")
            .setMessage(
                "clippull ${update.versionName} is ready. " +
                    "Update now to get the latest features and fixes.",
            )
            .setPositiveButton("Update") { _, _ ->
                updateDialogShowing = false
                openUpdateUrl(update.apkUrl)
            }
            .setNegativeButton("Later") { _, _ ->
                updateDialogShowing = false
            }
            .setOnCancelListener {
                updateDialogShowing = false
            }
            .show()
    }

    private fun openUpdateUrl(url: String) {
        val parsed = Uri.parse(url)
        val scheme = parsed.scheme?.lowercase()
        if (scheme != "https" && scheme != "http") return
        try {
            startActivity(Intent(Intent.ACTION_VIEW, parsed))
        } catch (_: Exception) {
            Toast.makeText(this, "Could not open the update link", Toast.LENGTH_SHORT).show()
        }
    }

    private val updateRetryRunnable = Runnable { maybeShowUpdateDialog() }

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
        maybeShowUpdateDialog()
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
        maybeShowUpdateDialog()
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
    )

    companion object {
        private const val PREFS = "settings"
        private const val KEY_APP_OPEN_SHOWN_AT = "app_open_shown_at"
        private const val KEY_UPDATE_PROMPT_AT = "update_prompt_at"
        private const val KEY_UPDATE_PROMPT_CODE = "update_prompt_code"
        private const val KEY_YTDLP_UPDATE_AT = "ytdlp_update_at"

        private const val ENGINE_STARTING = "Preparing downloader…"

        private const val YTDLP_UPDATE_INTERVAL_MS = 24 * 60 * 60 * 1000L

        private const val UPDATE_MANIFEST_URL =
            "https://github.com/akinbinujames8-ux/clippull/releases/latest/download/clippull-version.json"
        private const val UPDATE_APK_URL =
            "https://github.com/akinbinujames8-ux/clippull/releases/latest/download/clippull-android.apk"
        private const val UPDATE_CHECK_START_DELAY_MS = 3000L
        private const val UPDATE_CHECK_INTERVAL_MS = 6 * 60 * 60 * 1000L
        private const val UPDATE_PROMPT_COOLDOWN_MS = 24 * 60 * 60 * 1000L
        private const val UPDATE_PROMPT_RETRY_MS = 4000L

        private const val RETRY_MS = 30_000L
        private const val INTERSTITIAL_DELAY_MS = 900L
        private const val INTERSTITIAL_COOLDOWN_MS = 60_000L
        private const val BACKGROUND_RESUME_MS = 15_000L
        private const val APP_OPEN_COOLDOWN_MS = 15 * 60_000L

        private const val HD_MIN_HEIGHT = 1080
    }
}

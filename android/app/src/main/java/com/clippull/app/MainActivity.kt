package com.clippull.app

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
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
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.text.TextUtils
import android.util.Log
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
import com.google.android.gms.ads.AdListener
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
import com.google.android.gms.ads.rewardedinterstitial.RewardedInterstitialAd
import com.google.android.gms.ads.rewardedinterstitial.RewardedInterstitialAdLoadCallback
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

class MainActivity : Activity() {

    // ---- Theme --------------------------------------------------------------

    private lateinit var palette: Palette
    private val bgColor get() = palette.bg
    private val panelColor get() = palette.panel
    private val panelAltColor get() = palette.panelAlt
    private val lineColor get() = palette.line
    private val textColor get() = palette.text
    private val mutedColor get() = palette.muted
    private val accentColor get() = palette.accent
    private val accentInk get() = palette.accentInk
    private val dangerColor get() = palette.danger

    // ---- Views --------------------------------------------------------------

    private lateinit var scrollView: ScrollView
    private lateinit var urlInput: EditText
    private lateinit var pasteBtn: Button
    private lateinit var fetchBtn: Button
    private lateinit var batchBtn: Button
    private lateinit var statusView: TextView
    private lateinit var errorView: TextView
    private lateinit var updateView: TextView
    private lateinit var activeRow: LinearLayout
    private lateinit var activeTitleView: TextView
    private lateinit var progressBar: ProgressBar
    private lateinit var progressText: TextView
    private lateinit var resultCard: LinearLayout
    private lateinit var thumbView: ImageView
    private lateinit var titleView: TextView
    private lateinit var metaView: TextView
    private lateinit var qualityList: LinearLayout
    private lateinit var hdNote: TextView
    private lateinit var subtitleRow: TextView
    private lateinit var trimRow: TextView
    private lateinit var downloadBtn: Button
    private lateinit var proButton: Button
    private lateinit var saveLocationView: TextView
    private lateinit var statsFilesView: TextView
    private lateinit var statsBytesView: TextView
    private lateinit var freeSpaceView: TextView
    private lateinit var storageBar: ProgressBar
    private lateinit var recentContainer: LinearLayout
    private lateinit var librarySubtitle: TextView
    private lateinit var proUpsellCard: LinearLayout
    private lateinit var proActiveCard: LinearLayout
    private lateinit var onboardingCard: LinearLayout
    private lateinit var adView: AdView
    private var adViewDestroyed = false

    // ---- Engine / content state --------------------------------------------

    private data class QualityOption(
        val label: String,
        val kind: String,
        val height: Int?,
        val isHd: Boolean,
    )

    private data class SubtitleOption(
        val code: String,
        val label: String,
    )

    private data class FetchedVideo(
        val title: String,
        val uploader: String,
        val source: String,
        val duration: Int,
        val thumbnailUrl: String?,
        val options: List<QualityOption>,
        val subtitleOptions: List<SubtitleOption> = emptyList(),
        val infoFile: File? = null,
    )

    private var engineReady = false
    private var fetching = false
    private var batchRunning = false
    private var currentUrl = ""
    private var currentInfoFile: File? = null
    private var currentVideo: FetchedVideo? = null
    private var qualityOptions: List<QualityOption> = emptyList()
    private var selectedQualityIndex = 0
    private var subtitleOptions: List<SubtitleOption> = emptyList()
    private var subtitleChoice = -1
    private var trimStartMs = -1L
    private var trimEndMs = -1L
    private var pendingAutoFetchUrl: String? = null
    private var pendingBatchUrls: List<String>? = null
    private var lastCompletionSeenAt = 0L
    private var lastProState = false
    private var folderPickerFailed = false

    // ---- Ads state ----------------------------------------------------------

    private var consentInformation: ConsentInformation? = null
    private var adsInitializing = false
    private var adsInitialized = false

    private var appOpenAd: AppOpenAd? = null
    private var interstitialAd: InterstitialAd? = null
    private var rewardedAd: RewardedAd? = null
    private var rewardedInterstitialAd: RewardedInterstitialAd? = null
    private var loadingAppOpen = false
    private var loadingInterstitial = false
    private var loadingRewarded = false
    private var loadingRewardedInterstitial = false

    private var fullScreenShowing = false
    private var rewardedEarned = false
    private var rewardedCallback: ((Boolean) -> Unit)? = null
    private var rewardedPending: ((Boolean) -> Unit)? = null
    private val rewardedTimeout = Runnable {
        val pending = rewardedPending ?: return@Runnable
        rewardedPending = null
        pending(false)
    }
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
    private var manualUpdateCheck = false
    private var lastInstallPromptAt = 0L
    private var lastInstallPromptCode = 0

    private val handler = Handler(Looper.getMainLooper())
    private val downloadListener = DownloadManager.Listener {
        if (!isFinishing && !isDestroyed) refreshMainState()
    }

    @SuppressLint("SetTextI18n")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        palette = AppTheme.palette(this)
        AppTheme.applyWindow(this, palette)

        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        lastAppOpenShownAt = prefs.getLong(KEY_APP_OPEN_SHOWN_AT, 0L)
        lastInstallPromptAt = prefs.getLong(KEY_INSTALL_PROMPT_AT, 0L)
        lastInstallPromptCode = prefs.getInt(KEY_INSTALL_PROMPT_CODE, 0)
        lastCompletionSeenAt = System.currentTimeMillis()

        DownloadManager.init(applicationContext)
        ProManager.init(applicationContext)
        lastProState = ProManager.isPro(this)

        buildUi()
        initEngine()
        ensureLegacyStoragePermission()
        if (!ProManager.isPro(this)) gatherConsent()
        cleanupOldUpdateFiles()
        updateSaveLocationUi()
        refreshMainState()
        renderProUi()
        applySharedIntent(intent)
        if (!prefs.getBoolean(PrefsKeys.ONBOARDING_SEEN, false)) {
            onboardingCard.visibility = View.VISIBLE
        }
        handler.postDelayed({
            if (!isFinishing && !isDestroyed) maybeCheckForUpdates()
        }, UPDATE_CHECK_START_DELAY_MS)
    }

    // ---- UI helpers ---------------------------------------------------------

    private fun rounded(color: Int, radiusDp: Int, strokeColor: Int? = null): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(color)
            cornerRadius = dp(radiusDp).toFloat()
            if (strokeColor != null) setStroke(dp(1), strokeColor)
        }

    private fun styledButton(label: String, primary: Boolean, compact: Boolean = false): Button =
        Button(this).apply {
            text = label
            isAllCaps = false
            textSize = if (compact) 12f else 15f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(if (primary) accentInk else textColor)
            background = if (primary) {
                rounded(accentColor, if (compact) 10 else 12)
            } else {
                rounded(panelColor, if (compact) 10 else 12, lineColor)
            }
            stateListAnimator = null
            minHeight = dp(if (compact) 36 else 46)
            minimumHeight = dp(if (compact) 36 else 46)
            minWidth = 0
            minimumWidth = 0
            setPadding(dp(if (compact) 10 else 14), 0, dp(if (compact) 10 else 14), 0)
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
            setPadding(dp(20), dp(16), dp(20), dp(26))
        }

        // ---- Brand header ---------------------------------------------------
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(VidzoraLogoView(this, 40))
        val brandColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(11), 0, dp(8), 0)
            addView(uiLabel(Brand.NAME, 21f, textColor, bold = true).apply { letterSpacing = 0.14f })
            addView(
                uiLabel(Brand.TAGLINE, 10.5f, mutedColor).apply {
                    setPadding(0, dp(2), 0, 0)
                },
            )
        }
        header.addView(brandColumn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        proButton = styledButton(if (lastProState) "PRO ✓" else "Go Pro", primary = lastProState, compact = true).apply {
            setOnClickListener { openPro() }
        }
        header.addView(
            proButton,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                rightMargin = dp(8)
            },
        )
        header.addView(
            iconButton(R.drawable.ic_nav_settings, palette, backgroundTint = panelColor, content = "Settings").apply {
                background = roundedDrawable(panelColor, 14, lineColor)
                setOnClickListener { startActivity(Intent(this@MainActivity, SettingsActivity::class.java)) }
            },
        )
        content.addView(header)

        val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        val greeting = when (hour) {
            in 5..11 -> "Good morning"
            in 12..16 -> "Good afternoon"
            in 17..21 -> "Good evening"
            else -> "Welcome back"
        }
        content.addView(
            uiLabel(greeting, 24f, textColor, bold = true).apply {
                setPadding(0, dp(20), 0, 0)
            },
        )
        content.addView(
            uiLabel("What would you like to save today?", 13f, mutedColor).apply {
                setPadding(0, dp(4), 0, 0)
            },
        )

        // ---- URL input (the main focus) --------------------------------------
        val urlCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedDrawable(panelColor, 24, lineColor)
            setPadding(dp(14), dp(15), dp(14), dp(14))
            elevation = dp(2).toFloat()
        }
        urlCard.addView(
            LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(iconView(R.drawable.ic_link, 14, accentColor))
                addView(
                    uiLabel("PASTE A VIDEO LINK", 10.5f, accentColor, bold = true).apply {
                        letterSpacing = 0.12f
                        setPadding(dp(6), 0, 0, 0)
                    },
                )
            },
        )
        urlInput = EditText(this).apply {
            hint = "YouTube, TikTok, Instagram link…"
            textSize = 16f
            setTextColor(textColor)
            setHintTextColor(mutedColor)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            isSingleLine = true
            setSelectAllOnFocus(false)
            background = roundedDrawable(panelAltColor, 16, lineColor)
            setPadding(dp(14), dp(15), dp(14), dp(15))
        }
        urlCard.addView(
            urlInput,
            lineParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 12),
        )

        val buttonRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        pasteBtn = uiButton("Paste", palette, primary = false).apply {
            textSize = 14.5f
            minHeight = dp(50)
            minimumHeight = dp(50)
            setOnClickListener { handlePaste() }
        }
        fetchBtn = uiButton("Download", palette, primary = true).apply {
            textSize = 15f
            minHeight = dp(50)
            minimumHeight = dp(50)
            setOnClickListener { handleFetch() }
            isEnabled = false
            alpha = 0.55f
        }
        buttonRow.addView(pasteBtn, weightedParams(1f, 10))
        buttonRow.addView(fetchBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.5f))
        urlCard.addView(
            buttonRow,
            lineParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 10),
        )

        batchBtn = uiButton("Batch multiple links · Pro", palette, primary = false).apply {
            textSize = 13f
            minHeight = dp(42)
            minimumHeight = dp(42)
            setOnClickListener { handleBatchClick() }
        }
        urlCard.addView(
            batchBtn,
            lineParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 8),
        )

        statusView = uiLabel(ENGINE_STARTING, 13f, mutedColor).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            visibility = View.VISIBLE
        }
        urlCard.addView(
            statusView,
            lineParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 10),
        )

        errorView = uiLabel("", 13f, dangerColor).apply {
            visibility = View.GONE
            background = roundedDrawable(if (palette.isLight) 0x14B3261E else 0x22FF7A7A, 12)
            setPadding(dp(11), dp(9), dp(11), dp(9))
        }
        urlCard.addView(
            errorView,
            lineParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 10),
        )

        updateView = uiLabel("", 13f, accentColor, bold = true).apply {
            visibility = View.GONE
            background = roundedDrawable(palette.selectedBg, 12)
            setPadding(dp(11), dp(9), dp(11), dp(9))
            setOnClickListener { handleUpdateViewClick() }
        }
        urlCard.addView(
            updateView,
            lineParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 10),
        )
        content.addView(urlCard, lineParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 16))

        // ---- Active download summary ----------------------------------------
        activeRow = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedDrawable(panelColor, 20, lineColor)
            setPadding(dp(14), dp(13), dp(14), dp(13))
            visibility = View.GONE
            isClickable = true
            isFocusable = true
            setOnClickListener { openDownloads() }
        }
        val activeHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        activeTitleView = uiLabel("Download in progress", 14f, textColor, bold = true)
        activeHeader.addView(activeTitleView, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        activeHeader.addView(
            uiLabel("OPEN", 10.5f, accentColor, bold = true).apply { letterSpacing = 0.1f },
        )
        activeRow.addView(activeHeader)
        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            isIndeterminate = false
            max = 100
            progress = 0
            progressTintList = ColorStateList.valueOf(accentColor)
            progressBackgroundTintList = ColorStateList.valueOf(palette.track)
        }
        activeRow.addView(
            progressBar,
            lineParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 10),
        )
        progressText = uiLabel("", 12.5f, mutedColor)
        activeRow.addView(
            progressText,
            lineParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 7),
        )
        content.addView(
            activeRow,
            lineParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 12),
        )

        // ---- Fetched video result -------------------------------------------
        resultCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedDrawable(panelColor, 24, lineColor)
            setPadding(dp(14), dp(14), dp(14), dp(14))
            visibility = View.GONE
        }
        thumbView = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = roundedDrawable(panelAltColor, 16)
            clipToOutline = true
        }
        resultCard.addView(thumbView, lineParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(180)))
        resultCard.addView(
            uiLabel("READY TO DOWNLOAD", 10.5f, accentColor, bold = true).apply {
                letterSpacing = 0.12f
                setPadding(0, dp(14), 0, 0)
            },
        )
        titleView = label("", 18f, textColor, bold = true).apply {
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, dp(6), 0, 0)
        }
        resultCard.addView(titleView, lineParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0))
        metaView = label("", 13f, mutedColor).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        resultCard.addView(metaView, lineParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 4))

        resultCard.addView(
            label("VIDEO QUALITY · ESTIMATED SIZE", 10.5f, mutedColor, bold = true).apply { letterSpacing = 0.1f },
            lineParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 16),
        )
        qualityList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        resultCard.addView(
            qualityList,
            lineParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 9),
        )

        hdNote = label("HD formats unlock after watching one short rewarded ad — or go Pro.", 12f, mutedColor).apply {
            visibility = View.GONE
        }
        resultCard.addView(hdNote, lineParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 4))

        subtitleRow = label("", 13f, textColor, bold = true).apply {
            background = roundedDrawable(panelAltColor, 14, lineColor)
            setPadding(dp(12), dp(12), dp(12), dp(12))
            isClickable = true
            isFocusable = true
            setOnClickListener { showSubtitleDialog() }
        }
        resultCard.addView(subtitleRow, lineParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 12))

        trimRow = label("", 13f, textColor, bold = true).apply {
            background = roundedDrawable(panelAltColor, 14, lineColor)
            setPadding(dp(12), dp(12), dp(12), dp(12))
            isClickable = true
            isFocusable = true
            setOnClickListener { showTrimRangeDialog() }
        }
        resultCard.addView(trimRow, lineParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 8))

        downloadBtn = uiButton("Download", palette, primary = true).apply {
            textSize = 15f
            minHeight = dp(50)
            minimumHeight = dp(50)
            isEnabled = false
            setOnClickListener { handleDownloadClick() }
        }
        resultCard.addView(
            downloadBtn,
            lineParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 12),
        )
        content.addView(
            resultCard,
            lineParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 14),
        )

        // ---- First-run tip card ----------------------------------------------
        onboardingCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedDrawable(palette.selectedBg, 20, accentColor)
            setPadding(dp(15), dp(13), dp(15), dp(13))
            visibility = View.GONE
        }
        onboardingCard.addView(label("New here? Copy a link in one tap", 14.5f, textColor, bold = true))
        onboardingCard.addView(
            label(
                "YouTube · TikTok · X · Reddit · Pinterest:\nShare → Copy link\nInstagram · Facebook:\n⋮ or ⋯ → Copy link\nAny app: Share → VIDZORA",
                12.5f,
                mutedColor,
            ).apply {
                setPadding(0, dp(7), 0, 0)
                setLineSpacing(dp(2).toFloat(), 1f)
            },
        )
        val onboardingButtons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(12), 0, 0)
        }
        onboardingButtons.addView(
            uiButton("All link tips", palette, primary = false).apply {
                textSize = 13f
                minHeight = dp(38)
                minimumHeight = dp(38)
                setOnClickListener { showOnboardingDialog() }
            },
            weightedParams(1f, 8),
        )
        onboardingButtons.addView(
            uiButton("Got it", palette, primary = true).apply {
                textSize = 13f
                minHeight = dp(38)
                minimumHeight = dp(38)
                setOnClickListener {
                    onboardingCard.visibility = View.GONE
                    getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                        .putBoolean(PrefsKeys.ONBOARDING_SEEN, true)
                        .apply()
                }
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )
        onboardingCard.addView(onboardingButtons)
        content.addView(
            onboardingCard,
            lineParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 14),
        )

        // ---- Pro upgrade section ---------------------------------------------
        content.addView(
            sectionHeader("VIDZORA Pro", palette),
            lineParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 24),
        )
        proUpsellCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = brandGradient(24)
            setPadding(dp(17), dp(17), dp(17), dp(17))
            isClickable = true
            isFocusable = true
            setOnClickListener { openPro() }
        }
        val proRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        proRow.addView(
            iconView(R.drawable.ic_pro, 22, Color.WHITE).apply {
                background = roundedDrawable(0x33FFFFFF, 14)
                setPadding(dp(10), dp(10), dp(10), dp(10))
                layoutParams = LinearLayout.LayoutParams(dp(42), dp(42))
            },
        )
        proRow.addView(
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), 0, 0, 0)
                addView(uiLabel("Go further with Pro", 17f, Color.WHITE, bold = true))
                addView(
                    uiLabel("No ads · HD & 4K unlocked · Batch downloads", 12f, Brand.MINT).apply {
                        setPadding(0, dp(3), 0, 0)
                    },
                )
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )
        proUpsellCard.addView(proRow)
        proUpsellCard.addView(
            uiButton("Explore VIDZORA Pro", palette, primary = false).apply {
                textSize = 14f
                minHeight = dp(44)
                minimumHeight = dp(44)
                setTextColor(Brand.FOREST)
                background = roundedDrawable(Color.WHITE, 14)
                setOnClickListener { openPro() }
            },
            lineParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 14),
        )
        content.addView(
            proUpsellCard,
            lineParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 10),
        )

        proActiveCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundedDrawable(palette.selectedBg, 20, accentColor)
            setPadding(dp(14), dp(13), dp(14), dp(13))
            visibility = View.GONE
            isClickable = true
            isFocusable = true
            setOnClickListener { openPro() }
        }
        proActiveCard.addView(
            iconView(R.drawable.ic_pro, 19, accentColor).apply {
                background = roundedDrawable(panelColor, 12)
                setPadding(dp(10), dp(10), dp(10), dp(10))
                layoutParams = LinearLayout.LayoutParams(dp(40), dp(40))
            },
        )
        proActiveCard.addView(
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), 0, dp(8), 0)
                addView(uiLabel("VIDZORA Pro is active", 15f, textColor, bold = true))
                addView(
                    uiLabel("No ads · HD/4K unlocked · Batch downloads", 12f, mutedColor).apply {
                        setPadding(0, dp(3), 0, 0)
                    },
                )
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )
        proActiveCard.addView(iconView(R.drawable.ic_chevron_right, 18, accentColor))
        content.addView(
            proActiveCard,
            lineParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 10),
        )

        // ---- Supported platforms ---------------------------------------------
        content.addView(
            sectionHeader("Supported platforms", palette, action = "Link tips", onAction = { showOnboardingDialog() }),
            lineParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 26),
        )
        content.addView(
            uiLabel("Paste a link from any of these and VIDZORA downloads it on your device.", 12.5f, mutedColor).apply {
                setPadding(dp(2), dp(4), 0, 0)
            },
        )
        val platforms = FlowLayout(this, gapDp = 8).apply {
            setPadding(0, dp(12), 0, 0)
        }
        listOf(
            "YouTube", "TikTok", "Instagram", "Facebook", "X", "Reddit",
            "Pinterest", "Vimeo", "Twitch", "Dailymotion", "SoundCloud",
        ).forEach { name ->
            platforms.addView(platformChip(name, palette) { showOnboardingDialog() })
        }
        platforms.addView(
            chipView("+ many more", palette).apply {
                isClickable = false
                isFocusable = false
                setTextColor(mutedColor)
            },
        )
        content.addView(
            platforms,
            lineParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0),
        )

        // ---- Library shortcut --------------------------------------------------
        content.addView(
            sectionHeader("Library", palette, action = "Open library", onAction = { openLibrary() }),
            lineParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 26),
        )
        val libraryCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundedDrawable(panelColor, 22, lineColor)
            setPadding(dp(14), dp(14), dp(14), dp(14))
            isClickable = true
            isFocusable = true
            setOnClickListener { openLibrary() }
        }
        libraryCard.addView(
            iconView(R.drawable.ic_library, 20, accentColor).apply {
                background = roundedDrawable(palette.selectedBg, 14)
                setPadding(dp(11), dp(11), dp(11), dp(11))
                layoutParams = LinearLayout.LayoutParams(dp(46), dp(46))
            },
        )
        libraryCard.addView(
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), 0, dp(8), 0)
                addView(uiLabel("Your saved videos", 15f, textColor, bold = true))
                librarySubtitle = uiLabel("0 items · 0 B saved", 12f, mutedColor).apply {
                    setPadding(0, dp(3), 0, 0)
                }
                addView(librarySubtitle)
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )
        libraryCard.addView(iconView(R.drawable.ic_chevron_right, 20, mutedColor))
        content.addView(
            libraryCard,
            lineParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 10),
        )

        // ---- Recent downloads --------------------------------------------------
        content.addView(
            sectionHeader("Recent downloads", palette, action = "See all", onAction = { openLibrary() }),
            lineParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 24),
        )
        recentContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(
            recentContainer,
            lineParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 10),
        )

        // ---- Statistics & storage ---------------------------------------------
        content.addView(
            sectionHeader("Statistics & storage", palette, action = "Storage tools", onAction = { openStorage() }),
            lineParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 24),
        )
        val statsCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedDrawable(panelColor, 22, lineColor)
            setPadding(dp(14), dp(14), dp(14), dp(14))
        }
        val statsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        statsRow.addView(
            statTile("0", "Files saved", palette).also { statsFilesView = it.getChildAt(0) as TextView },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(8) },
        )
        statsRow.addView(
            statTile("0 B", "Saved size", palette).also { statsBytesView = it.getChildAt(0) as TextView },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(8) },
        )
        statsRow.addView(
            statTile("—", "Free space", palette).also { freeSpaceView = it.getChildAt(0) as TextView },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )
        statsCard.addView(statsRow)
        statsCard.addView(
            uiLabel("DEVICE STORAGE", 10.5f, mutedColor, bold = true).apply {
                letterSpacing = 0.1f
                setPadding(dp(2), dp(15), 0, 0)
            },
        )
        storageBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
            progressTintList = ColorStateList.valueOf(accentColor)
            progressBackgroundTintList = ColorStateList.valueOf(palette.track)
        }
        statsCard.addView(
            storageBar,
            lineParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 8),
        )
        saveLocationView = label("", 12f, mutedColor).apply {
            setPadding(dp(2), dp(10), 0, 0)
            isClickable = true
            isFocusable = true
            setOnClickListener { showSaveLocationDialog() }
        }
        statsCard.addView(saveLocationView)
        content.addView(
            statsCard,
            lineParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 10),
        )

        // ---- Support + footer ---------------------------------------------------
        val supportBtn = uiButton("Report a broken link · Request a platform", palette, primary = false).apply {
            textSize = 13f
            setOnClickListener { showSupportDialog() }
        }
        content.addView(
            supportBtn,
            lineParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 20),
        )
        content.addView(
            label(
                "VIDZORA ${BuildConfig.VERSION_NAME} · Built for Android · On-device downloads\nOnly download content you have the right to keep.",
                11f,
                mutedColor,
            ).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(0, dp(16), 0, dp(4))
                setLineSpacing(dp(2).toFloat(), 1f)
            },
        )
        content.addView(
            label("Check for updates", 12f, Brand.MINT, bold = true).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(0, dp(6), 0, dp(2))
                setOnClickListener { checkForUpdatesManually() }
            },
        )

        scrollView.addView(content)
        root.addView(
            scrollView,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f),
        )

        if (!lastProState) {
            adView = AdView(this).apply {
                adUnitId = BuildConfig.ADMOB_BANNER_ID
            }
            root.addView(
                adView,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
            )
        }
        root.addView(
            bottomNav(NavTab.HOME, palette),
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
                failure = "Downloader failed to start: ${friendlyError(error)}"
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (failure == null) {
                    engineReady = true
                    fetchBtn.isEnabled = true
                    fetchBtn.alpha = 1f
                    if (statusView.text == ENGINE_STARTING) statusView.visibility = View.GONE
                    runPendingSharedActions()
                } else {
                    fetchBtn.isEnabled = false
                    fetchBtn.alpha = 0.55f
                    statusView.visibility = View.GONE
                    showError(failure)
                }
            }
        }.start()
    }

    // ---- Shared links (Android Share sheet) ---------------------------------

    private fun applySharedIntent(intent: Intent?) {
        if (intent == null) return
        val urls = mutableListOf<String>()
        when (intent.action) {
            Intent.ACTION_SEND -> {
                var text = intent.getStringExtra(Intent.EXTRA_TEXT)
                    ?: intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString().orEmpty()
                if (text.isBlank()) {
                    text = intent.clipData?.let { clip ->
                        if (clip.itemCount > 0) clip.getItemAt(0).coerceToText(this)?.toString().orEmpty() else ""
                    }.orEmpty()
                }
                val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT).orEmpty()
                urls.addAll(extractUrls("$text $subject"))
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                intent.getStringArrayListExtra(Intent.EXTRA_TEXT)
                    ?.forEach { urls.addAll(extractUrls(it)) }
                intent.getCharSequenceArrayListExtra(Intent.EXTRA_TEXT)
                    ?.forEach { urls.addAll(extractUrls(it?.toString().orEmpty())) }
                intent.clipData?.let { clip ->
                    for (index in 0 until clip.itemCount) {
                        clip.getItemAt(index).coerceToText(this)?.toString()?.let {
                            urls.addAll(extractUrls(it))
                        }
                    }
                }
            }
            else -> return
        }
        val unique = urls.distinct().take(25)
        if (unique.isEmpty()) {
            if (intent.action == Intent.ACTION_SEND || intent.action == Intent.ACTION_SEND_MULTIPLE) {
                Toast.makeText(this, "No video link found in the shared text", Toast.LENGTH_SHORT).show()
            }
            return
        }
        handleSharedUrls(unique)
    }

    private fun handleSharedUrls(urls: List<String>) {
        if (urls.isEmpty()) return
        if (urls.size == 1) {
            urlInput.setText(urls[0])
            urlInput.setSelection(urls[0].length)
            if (engineReady) {
                handleFetch()
            } else {
                pendingAutoFetchUrl = urls[0]
                setStatus("Preparing downloader…")
            }
            return
        }
        if (ProManager.isPro(this)) {
            if (engineReady) {
                startBatch(urls)
            } else {
                pendingBatchUrls = urls
                setStatus("Preparing downloader…")
            }
        } else {
            urlInput.setText(urls[0])
            urlInput.setSelection(urls[0].length)
            if (engineReady) handleFetch() else pendingAutoFetchUrl = urls[0]
            showProUpsell("Batch downloads are part of VIDZORA Pro. Unlock once to fetch and queue multiple links at the same time. The first shared link was filled in for you.")
        }
    }

    private fun runPendingSharedActions() {
        val batch = pendingBatchUrls
        if (batch != null) {
            pendingBatchUrls = null
            startBatch(batch)
            return
        }
        val single = pendingAutoFetchUrl
        if (single != null) {
            pendingAutoFetchUrl = null
            urlInput.setText(single)
            handleFetch()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        applySharedIntent(intent)
    }

    // ---- Fetching video info ------------------------------------------------

    private fun extractUrl(text: String): String {
        val match = Regex("""https?://[^\s<>"']+""", RegexOption.IGNORE_CASE).find(text)
        return if (match != null) match.value.trimEnd(')', ',', '.', ';', '!', '?') else text.trim()
    }

    private fun extractUrls(text: String): List<String> {
        return Regex("""https?://[^\s<>"']+""", RegexOption.IGNORE_CASE).findAll(text)
            .map { it.value.trimEnd(')', ',', '.', ';', '!', '?', '"', '\'') }
            .filter { it.length > 8 }
            .toList()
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

    private fun copyToClipboard(label: String, text: String) {
        try {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
        } catch (_: Exception) {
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
        File(dir, "info-${System.currentTimeMillis()}-${System.nanoTime() % 100000}.json").apply { writeText(raw) }
    } catch (_: Exception) {
        null
    }

    private fun dumpJsonFor(url: String): String {
        val request = YoutubeDLRequest(url)
        request.addOption("--no-playlist")
        request.addOption("--no-warnings")
        request.addOption("--dump-json")
        request.addOption("--cache-dir", ytdlpCacheDir().absolutePath)
        request.addOption("--socket-timeout", 20)
        val response = YoutubeDL.getInstance().execute(request, "info-${System.nanoTime()}") { _, _, _ -> }
        return extractJsonPayload(response.out)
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
                val raw = dumpJsonFor(url)
                parseVideoInfo(JSONObject(raw)).copy(infoFile = saveInfoJson(raw))
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                fetching = false
                fetchBtn.isEnabled = engineReady
                fetchBtn.alpha = if (engineReady) 1f else 0.55f
                setStatus(null)
                outcome.onSuccess { video -> renderInfo(url, video) }
                    .onFailure { showError(friendlyError(it)) }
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
        val bestEstimate = sizes.values.maxOrNull() ?: formatSize(json).takeIf { it > 0 } ?: 0L
        val options = mutableListOf<QualityOption>()
        options.add(
            QualityOption(
                label = "Best quality (video)" + if (bestEstimate > 0) " · ~${formatBytes(bestEstimate)}" else "",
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
            }
            options.add(QualityOption(label, "video", height, height >= HD_MIN_HEIGHT))
        }
        if (hasAudio || heights.isNotEmpty()) {
            options.add(
                QualityOption(
                    label = "Audio only (MP3)" + if (bestAudioSize > 0) " · ~${formatBytes(bestAudioSize)}" else "",
                    kind = "audio",
                    height = null,
                    isHd = false,
                ),
            )
        }

        val subtitles = parseSubtitleOptions(json)
        return FetchedVideo(
            title = title,
            uploader = uploader,
            source = source,
            duration = duration,
            thumbnailUrl = thumbnailUrl,
            options = options,
            subtitleOptions = subtitles,
        )
    }

    private fun parseSubtitleOptions(json: JSONObject): List<SubtitleOption> {
        val manualCodes = json.optJSONObject("subtitles")
            ?.keys()?.asSequence()?.filter { it != "live_chat" }?.toList().orEmpty()
        val autoCodes = json.optJSONObject("automatic_captions")
            ?.keys()?.asSequence()?.filter { it != "live_chat" && it !in manualCodes }?.toList().orEmpty()
        val preferred = compareBy<String> { if (it == "en" || it.startsWith("en-")) 0 else 1 }.thenBy { it }
        val ordered = manualCodes.sortedWith(preferred) + autoCodes.sortedWith(preferred)
        return ordered.distinct().take(40).map { code ->
            SubtitleOption(
                code = code,
                label = languageLabel(code) + if (code in manualCodes) "" else " (auto)",
            )
        }
    }

    private fun languageLabel(code: String): String {
        val parts = code.split("-")
        val base = parts[0].lowercase(Locale.US)
        val name = when (base) {
            "en" -> "English"
            "es" -> "Spanish"
            "fr" -> "French"
            "de" -> "German"
            "it" -> "Italian"
            "pt" -> "Portuguese"
            "ru" -> "Russian"
            "ja" -> "Japanese"
            "ko" -> "Korean"
            "zh" -> "Chinese"
            "ar" -> "Arabic"
            "hi" -> "Hindi"
            "bn" -> "Bengali"
            "ur" -> "Urdu"
            "id" -> "Indonesian"
            "ms" -> "Malay"
            "tr" -> "Turkish"
            "vi" -> "Vietnamese"
            "th" -> "Thai"
            "pl" -> "Polish"
            "nl" -> "Dutch"
            "uk" -> "Ukrainian"
            "sv" -> "Swedish"
            "el" -> "Greek"
            "he" -> "Hebrew"
            "fa" -> "Persian"
            "ta" -> "Tamil"
            "te" -> "Telugu"
            "mr" -> "Marathi"
            "gu" -> "Gujarati"
            "kn" -> "Kannada"
            "ml" -> "Malayalam"
            "pa" -> "Punjabi"
            "fil" -> "Filipino"
            "ro" -> "Romanian"
            "cs" -> "Czech"
            "hu" -> "Hungarian"
            "fi" -> "Finnish"
            "da" -> "Danish"
            "no" -> "Norwegian"
            "nb" -> "Norwegian"
            "bg" -> "Bulgarian"
            "hr" -> "Croatian"
            "sr" -> "Serbian"
            "sk" -> "Slovak"
            "sl" -> "Slovenian"
            "lt" -> "Lithuanian"
            "lv" -> "Latvian"
            "et" -> "Estonian"
            "sw" -> "Swahili"
            else -> base.uppercase(Locale.US)
        }
        val region = parts.drop(1).joinToString("-").uppercase(Locale.US)
        return if (region.isNotBlank()) "$name ($region)" else name
    }

    private fun formatSize(format: JSONObject): Long {
        val exact = format.optLong("filesize", 0L)
        if (exact > 0) return exact
        return format.optLong("filesize_approx", 0L).coerceAtLeast(0L)
    }

    private fun formatBytes(bytes: Long): String = MediaPublisher.formatBytes(bytes)

    // ---- Result card / quality / options ------------------------------------

    private fun optionSuffix(option: QualityOption): String {
        if (!option.isHd) return ""
        return if (ProManager.isPro(this)) " · HD/4K" else " · HD ad"
    }

    private fun optionDisplayLabel(option: QualityOption): String = option.label + optionSuffix(option)

    private fun renderQualityOptions() {
        if (!::qualityList.isInitialized) return
        qualityList.removeAllViews()
        qualityOptions.forEachIndexed { index, option ->
            val selected = index == selectedQualityIndex
            val row = TextView(this).apply {
                text = (if (selected) "● " else "○ ") + optionDisplayLabel(option)
                textSize = 14f
                setTextColor(if (selected) accentColor else textColor)
                typeface = Typeface.create("sans-serif-medium", if (selected) Typeface.BOLD else Typeface.NORMAL)
                background = rounded(
                    if (selected) palette.selectedBg else panelAltColor,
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
        currentVideo = video
        qualityOptions = video.options
        selectedQualityIndex = 0
        subtitleOptions = video.subtitleOptions
        trimStartMs = -1L
        trimEndMs = -1L
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        subtitleChoice = if (subtitleOptions.isNotEmpty() && prefs.getBoolean(PrefsKeys.SUBTITLES_ENABLED, false)) {
            subtitleOptions.indexOfFirst { it.code == "en" || it.code.startsWith("en-") }.let {
                if (it >= 0) it else 0
            }
        } else {
            -1
        }
        updateHdNote()
        updateSubtitleRow()
        updateTrimRow()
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
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, secs)
        } else {
            String.format(Locale.US, "%d:%02d", minutes, secs)
        }
    }

    private fun formatMs(ms: Long, tenths: Boolean = false): String {
        val clamped = ms.coerceAtLeast(0L)
        val totalSec = clamped / 1000.0
        val h = (totalSec / 3600).toInt()
        val m = ((totalSec % 3600) / 60).toInt()
        val s = totalSec % 60
        return if (tenths) {
            if (h > 0) String.format(Locale.US, "%d:%02d:%04.1f", h, m, s)
            else String.format(Locale.US, "%d:%04.1f", m, s)
        } else {
            val wholeSec = (clamped / 1000L).toInt()
            val sh = wholeSec / 3600
            val sm = (wholeSec % 3600) / 60
            val ss = wholeSec % 60
            if (sh > 0) String.format(Locale.US, "%d:%02d:%02d", sh, sm, ss)
            else String.format(Locale.US, "%d:%02d", sm, ss)
        }
    }

    private fun parseTrimTime(raw: String): Long {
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

    private fun updateHdNote() {
        if (!::hdNote.isInitialized) return
        if (!optionsHaveHd()) {
            hdNote.visibility = View.GONE
            return
        }
        hdNote.visibility = View.VISIBLE
        val bonus = bonusUnlocks()
        hdNote.text = when {
            ProManager.isPro(this) -> "HD/4K formats are unlocked — Pro removes ads and HD gating."
            bonus > 0 -> "You have $bonus free HD unlock${if (bonus == 1) "" else "s"} from a rewarded ad."
            else -> "HD formats unlock after watching one short rewarded ad — or go Pro."
        }
    }

    private fun updateSubtitleRow() {
        if (!::subtitleRow.isInitialized) return
        subtitleRow.text = when {
            subtitleOptions.isEmpty() -> "Subtitles (.srt): none available for this video"
            subtitleChoice in subtitleOptions.indices ->
                "Subtitles (.srt): ${subtitleOptions[subtitleChoice].label} ✓  (tap to change)"
            else -> "Subtitles (.srt): Off  (tap to add captions)"
        }
        subtitleRow.alpha = if (subtitleOptions.isEmpty()) 0.6f else 1f
        subtitleRow.setTextColor(if (subtitleChoice in subtitleOptions.indices) accentColor else textColor)
    }

    private fun showSubtitleDialog() {
        if (subtitleOptions.isEmpty()) {
            Toast.makeText(this, "No subtitles were found for this video", Toast.LENGTH_SHORT).show()
            return
        }
        val labels = arrayOf("Off") + subtitleOptions.map { it.label }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Download subtitles (.srt)")
            .setSingleChoiceItems(labels, subtitleChoice + 1) { dialog, which ->
                subtitleChoice = which - 1
                getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                    .putBoolean(PrefsKeys.SUBTITLES_ENABLED, subtitleChoice >= 0)
                    .apply()
                updateSubtitleRow()
                dialog.dismiss()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun updateTrimRow() {
        if (!::trimRow.isInitialized) return
        if (trimStartMs >= 0L && trimEndMs > trimStartMs) {
            trimRow.text = "Trim before saving: ${formatMs(trimStartMs)} → ${formatMs(trimEndMs)}  (${formatMs(trimEndMs - trimStartMs)})  · tap to edit"
            trimRow.setTextColor(accentColor)
        } else {
            trimRow.text = "Trim before saving: Off  (cut a clip before it saves)"
            trimRow.setTextColor(textColor)
        }
    }

    private fun showTrimRangeDialog() {
        if (currentVideo == null) return
        val durationMs = (currentVideo?.duration ?: 0) * 1000L
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(4))
        }
        container.addView(
            label(
                "Enter times as m:ss or h:mm:ss. The clip is trimmed before saving, and the original video isn't kept.",
                12f,
                mutedColor,
            ),
        )
        val startLabel = label("Start", 12f, mutedColor, bold = true).apply { setPadding(0, dp(12), 0, 0) }
        container.addView(startLabel)
        val startInput = EditText(this).apply {
            textSize = 15f
            setTextColor(textColor)
            setHintTextColor(mutedColor)
            isSingleLine = true
            background = rounded(panelAltColor, 10, lineColor)
            setPadding(dp(10), dp(10), dp(10), dp(10))
            hint = "0:00"
            setText(if (trimStartMs >= 0L) formatMs(trimStartMs, tenths = true) else "0:00")
        }
        container.addView(startInput)
        container.addView(label("End", 12f, mutedColor, bold = true).apply { setPadding(0, dp(10), 0, 0) })
        val endInput = EditText(this).apply {
            textSize = 15f
            setTextColor(textColor)
            setHintTextColor(mutedColor)
            isSingleLine = true
            background = rounded(panelAltColor, 10, lineColor)
            setPadding(dp(10), dp(10), dp(10), dp(10))
            hint = if (durationMs > 0) formatMs(durationMs, tenths = true) else "0:30"
            setText(
                if (trimEndMs > trimStartMs) formatMs(trimEndMs, tenths = true)
                else if (durationMs > 0) formatMs(durationMs, tenths = true)
                else "",
            )
        }
        container.addView(endInput)
        if (durationMs > 0) {
            container.addView(
                label("Video length: ${formatMs(durationMs)}", 12f, mutedColor).apply {
                    setPadding(0, dp(10), 0, 0)
                },
            )
        }

        val dialog = AlertDialog.Builder(this)
            .setTitle("Trim before saving")
            .setView(container)
            .setPositiveButton("Save range", null)
            .setNeutralButton("Turn off", null)
            .setNegativeButton("Cancel", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val start = parseTrimTime(startInput.text.toString())
                var end = parseTrimTime(endInput.text.toString())
                if (start < 0 || end < 0) {
                    Toast.makeText(this, "Use times like 0:05 or 1:20.5", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                if (durationMs > 0 && start >= durationMs) {
                    Toast.makeText(this, "Start time is past the end of the video", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                if (durationMs > 0 && end > durationMs) end = durationMs
                if (end <= start) {
                    Toast.makeText(this, "End time must be after the start time", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                if (end - start < 300L) {
                    Toast.makeText(this, "Pick a clip at least 0.3 seconds long", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                trimStartMs = start
                trimEndMs = end
                updateTrimRow()
                dialog.dismiss()
            }
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                trimStartMs = -1L
                trimEndMs = -1L
                updateTrimRow()
                dialog.dismiss()
            }
        }
        dialog.show()
    }

    // ---- Downloading (via DownloadManager) ----------------------------------

    private fun bonusUnlocks(): Int =
        getSharedPreferences(PREFS, MODE_PRIVATE).getInt(PrefsKeys.HD_BONUS_UNLOCKS, 0)

    private fun grantHdBonus() {
        val next = bonusUnlocks() + 1
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
            .putInt(PrefsKeys.HD_BONUS_UNLOCKS, next)
            .apply()
        updateHdNote()
    }

    private fun consumeHdBonus(): Boolean {
        val current = bonusUnlocks()
        if (current <= 0) return false
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
            .putInt(PrefsKeys.HD_BONUS_UNLOCKS, current - 1)
            .apply()
        updateHdNote()
        return true
    }

    private fun handleDownloadClick() {
        if (!engineReady) {
            showError("The downloader is still starting. Try again in a moment.")
            return
        }
        val option = qualityOptions.getOrNull(selectedQualityIndex) ?: return
        hideError()
        if (option.isHd && !ProManager.isPro(this)) {
            if (consumeHdBonus()) {
                startDownload(option)
                return
            }
            downloadBtn.isEnabled = false
            downloadBtn.text = "HD ad…"
            setStatus("Loading HD ad…")
            requestRewardedAd { rewarded ->
                if (isFinishing || isDestroyed) return@requestRewardedAd
                if (!rewarded) {
                    downloadBtn.isEnabled = true
                    downloadBtn.text = "Download"
                    setStatus(null)
                    showHdUnavailableDialog(option)
                } else {
                    setStatus(null)
                    startDownload(option)
                }
            }
        } else {
            startDownload(option)
        }
    }

    private fun showHdUnavailableDialog(option: QualityOption) {
        if (isFinishing || isDestroyed) return
        AlertDialog.Builder(this)
            .setTitle("HD ad unavailable")
            .setMessage(
                "No rewarded ad could be loaded right now. Ads may take a while to start serving. " +
                    "You can retry, unlock HD for this one download, or go Pro to unlock HD/4K permanently.",
            )
            .setPositiveButton("Retry") { _, _ -> handleDownloadClick() }
            .setNegativeButton("Unlock once") { _, _ -> startDownload(option) }
            .setNeutralButton("Go Pro") { _, _ ->
                openPro("HD/4K formats and batch downloads are unlocked with Pro.")
            }
            .show()
    }

    private fun startDownload(option: QualityOption) {
        val url = currentUrl
        val video = currentVideo
        if (url.isEmpty() || video == null) return
        ensureLegacyStoragePermission()
        val subtitle = subtitleOptions.getOrNull(subtitleChoice)
        val withSubtitles = subtitle != null && subtitleChoice in subtitleOptions.indices
        val subtitleLangs = if (withSubtitles) subtitle!!.code else ""
        val request = NewDownload(
            url = url,
            title = video.title,
            uploader = video.uploader,
            source = video.source,
            optionLabel = optionDisplayLabel(option),
            kind = option.kind,
            height = option.height,
            isHd = option.isHd,
            infoFile = currentInfoFile?.takeIf { it.isFile },
            withSubtitles = withSubtitles,
            subtitleLangs = subtitleLangs,
            trimStartMs = trimStartMs,
            trimEndMs = trimEndMs,
            durationSeconds = video.duration,
        )
        try {
            DownloadManager.enqueue(applicationContext, request)
        } catch (error: Exception) {
            showError("Couldn't queue the download: ${friendlyError(error)}")
            return
        }
        ensureNotificationPermission()
        hideError()
        val extras = buildList {
            if (withSubtitles) add("subtitles (.srt)")
            if (trimStartMs >= 0L && trimEndMs > trimStartMs) add("trim ${formatMs(trimStartMs)}–${formatMs(trimEndMs)}")
        }
        val suffix = if (extras.isEmpty()) "" else " with ${extras.joinToString(" + ")}"
        setStatus("Added to downloads$suffix — track progress in Downloads.")
        downloadBtn.text = "Download"
        Toast.makeText(this, "Download queued", Toast.LENGTH_SHORT).show()
        refreshMainState()
    }

    private fun ensureNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        if (prefs.getBoolean(PrefsKeys.POST_NOTIFICATIONS_ASKED, false)) return
        prefs.edit().putBoolean(PrefsKeys.POST_NOTIFICATIONS_ASKED, true).apply()
        try {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_POST_NOTIFICATIONS)
        } catch (_: Exception) {
        }
    }

    private fun ensureLegacyStoragePermission() {
        if (Build.VERSION.SDK_INT > Build.VERSION_CODES.P) return
        if (checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED) return
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        if (prefs.getBoolean(KEY_STORAGE_ASKED, false)) return
        prefs.edit().putBoolean(KEY_STORAGE_ASKED, true).apply()
        try {
            requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), REQ_WRITE_STORAGE)
        } catch (_: Exception) {
        }
    }

    // ---- Batch downloads (Pro) ----------------------------------------------

    private fun handleBatchClick() {
        if (!ProManager.isPro(this)) {
            showProUpsell("Batch downloads are part of VIDZORA Pro. Unlock once to fetch and queue multiple links at the same time.")
            return
        }
        if (!engineReady) {
            showError("The downloader is still starting. Try again in a moment.")
            return
        }
        showBatchDialog()
    }

    private fun showBatchDialog() {
        val input = EditText(this).apply {
            hint = "Paste one video link per line (up to 25)"
            textSize = 14f
            setTextColor(textColor)
            setHintTextColor(mutedColor)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 4
            gravity = Gravity.TOP
            background = rounded(panelAltColor, 12, lineColor)
            setPadding(dp(12), dp(12), dp(12), dp(12))
        }
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(4))
        }
        wrap.addView(
            label("Each link is downloaded at the best available quality and trimmed/HD settings stay app-wide. Subtitles can be added per video after fetching it on Home.", 12f, mutedColor),
        )
        wrap.addView(input, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })
        AlertDialog.Builder(this)
            .setTitle("Batch download")
            .setView(wrap)
            .setPositiveButton("Fetch & queue") { _, _ ->
                val urls = extractUrls(input.text.toString()).distinct().take(25)
                if (urls.isEmpty()) {
                    showError("Paste at least one video link.")
                } else {
                    startBatch(urls)
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun startBatch(urls: List<String>) {
        if (batchRunning) return
        if (!engineReady) {
            pendingBatchUrls = urls
            setStatus("Preparing downloader…")
            return
        }
        batchRunning = true
        ensureLegacyStoragePermission()
        hideError()
        setStatus("Batch: fetching link 1 of ${urls.size}…")
        Thread {
            var queued = 0
            val failures = mutableListOf<String>()
            for ((index, url) in urls.withIndex()) {
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) setStatus("Batch: fetching link ${index + 1} of ${urls.size}…")
                }
                try {
                    val raw = dumpJsonFor(url)
                    val video = parseVideoInfo(JSONObject(raw)).copy(infoFile = saveInfoJson(raw))
                    val option = video.options.firstOrNull() ?: throw IllegalStateException("No downloadable formats found.")
                    DownloadManager.enqueue(
                        applicationContext,
                        NewDownload(
                            url = url,
                            title = video.title,
                            uploader = video.uploader,
                            source = video.source,
                            optionLabel = option.label + if (option.isHd) " · HD/4K" else "",
                            kind = option.kind,
                            height = option.height,
                            isHd = option.isHd,
                            infoFile = video.infoFile,
                            withSubtitles = false,
                            subtitleLangs = "",
                            durationSeconds = video.duration,
                        ),
                    )
                    queued++
                } catch (error: Exception) {
                    failures += "${extractUrl(url).take(60)} — ${friendlyError(error)}"
                }
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                batchRunning = false
                setStatus(null)
                refreshMainState()
                if (queued > 0) ensureNotificationPermission()
                val message = buildString {
                    append("Queued $queued of ${urls.size} link${if (urls.size == 1) "" else "s"}.")
                    if (failures.isNotEmpty()) {
                        append("\n\nCouldn't fetch:\n")
                        append(failures.take(5).joinToString("\n"))
                        if (failures.size > 5) append("\n…and ${failures.size - 5} more")
                    }
                }
                AlertDialog.Builder(this)
                    .setTitle("Batch download")
                    .setMessage(message)
                    .setPositiveButton(if (queued > 0) "Open downloads" else "OK") { _, _ ->
                        if (queued > 0) openDownloads()
                    }
                    .setNegativeButton(if (queued > 0) "Stay here" else null, null)
                    .show()
            }
        }.start()
    }

    // ---- Main screen state sync ---------------------------------------------

    private fun renderProUi() {
        val pro = ProManager.isPro(this)
        lastProState = pro
        if (::proButton.isInitialized) {
            if (pro) {
                proButton.text = "PRO ✓"
                proButton.setTextColor(accentInk)
                proButton.background = rounded(accentColor, 10)
            } else {
                proButton.text = "Go Pro"
                proButton.setTextColor(accentColor)
                proButton.background = rounded(palette.selectedBg, 10, accentColor)
            }
            proButton.setPadding(dp(10), 0, dp(10), 0)
        }
        if (::proUpsellCard.isInitialized) {
            proUpsellCard.visibility = if (pro) View.GONE else View.VISIBLE
        }
        if (::proActiveCard.isInitialized) {
            proActiveCard.visibility = if (pro) View.VISIBLE else View.GONE
        }
    }

    private fun refreshMainState() {
        if (!::statsFilesView.isInitialized) return
        val tasks = DownloadManager.snapshot()
        val stats = DownloadManager.stats(this)
        val completed = tasks.filter { it.status == DownloadStatus.COMPLETED }
        val completedBytes = completed.sumOf { it.sizeBytes.coerceAtLeast(0L) }

        statsFilesView.text = stats.files.toString()
        statsBytesView.text = MediaPublisher.formatBytes(stats.bytes)
        val storage = StorageTools.deviceStorage(this)
        freeSpaceView.text = MediaPublisher.formatBytes(storage.freeBytes)
        storageBar.progress = if (storage.totalBytes > 0L) {
            ((storage.usedBytes * 100L) / storage.totalBytes).toInt().coerceIn(0, 100)
        } else {
            0
        }
        librarySubtitle.text = "${completed.size} item${if (completed.size == 1) "" else "s"} · " +
            "${MediaPublisher.formatBytes(completedBytes)} saved"
        renderRecent(completed)

        val active = tasks.filter { it.status != DownloadStatus.COMPLETED }
            .sortedByDescending { it.createdAt }
        val pendingActive = active.count {
            it.status == DownloadStatus.QUEUED ||
                it.status == DownloadStatus.DOWNLOADING ||
                it.status == DownloadStatus.MERGING ||
                it.status == DownloadStatus.PAUSED
        }
        if (active.isEmpty()) {
            activeRow.visibility = View.GONE
        } else {
            activeRow.visibility = View.VISIBLE
            val task = active.first()
            activeTitleView.text = when {
                pendingActive > 0 && active.size > 1 -> "Downloading · +${active.size - 1} more"
                pendingActive > 0 -> "Downloading"
                else -> "Download needs attention"
            }
            progressBar.progress = task.progress.coerceIn(0, 100)
            progressBar.isIndeterminate = task.status == DownloadStatus.MERGING && task.progress >= 99
            val line = when (task.status) {
                DownloadStatus.QUEUED -> "Queued"
                DownloadStatus.DOWNLOADING -> buildString {
                    append("${task.progress}%")
                    if (task.speed.isNotBlank()) append(" · ${task.speed}")
                    if (task.etaSeconds >= 0) append(" · ${formatMs(task.etaSeconds * 1000L)} left")
                }
                DownloadStatus.MERGING -> task.message.ifBlank { "Merging…" }
                DownloadStatus.PAUSED -> "Paused — tap to resume"
                DownloadStatus.FAILED -> "Failed — tap to view"
                DownloadStatus.COMPLETED -> task.message
            }
            progressText.text = "${task.title.take(38).ifBlank { "Video" }} · $line  ·  tap to open"
            if (pendingActive == 0 && active.any { it.status == DownloadStatus.FAILED }) {
                progressBar.progressTintList = ColorStateList.valueOf(dangerColor)
            } else {
                progressBar.progressTintList = ColorStateList.valueOf(accentColor)
            }
        }

        val latestCompleted = tasks.filter { it.status == DownloadStatus.COMPLETED }
            .maxOfOrNull { it.completedAt } ?: 0L
        if (latestCompleted > lastCompletionSeenAt) {
            lastCompletionSeenAt = latestCompleted
            if (isForeground && !fullScreenShowing && !ProManager.isPro(this)) {
                handler.postDelayed({ maybeShowCompletionAd() }, 900L)
            }
        }
    }

    private fun renderRecent(completed: List<DownloadTask>) {
        if (!::recentContainer.isInitialized) return
        recentContainer.removeAllViews()
        val recent = completed.sortedByDescending { it.completedAt }.take(3)
        if (recent.isEmpty()) {
            recentContainer.addView(
                uiLabel(
                    "Nothing saved yet. Your finished downloads will show up here for quick playback.",
                    12.5f,
                    mutedColor,
                ).apply {
                    background = roundedDrawable(panelAltColor, 16, lineColor)
                    setPadding(dp(14), dp(14), dp(14), dp(14))
                    setLineSpacing(dp(2).toFloat(), 1f)
                },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
            )
            return
        }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedDrawable(panelColor, 22, lineColor)
            setPadding(dp(8), dp(4), dp(8), dp(4))
        }
        recent.forEachIndexed { index, task ->
            if (index > 0) {
                card.addView(
                    View(this).apply { setBackgroundColor(lineColor) },
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)).apply {
                        setMargins(dp(8), 0, dp(8), 0)
                    },
                )
            }
            val playable = task.outputMime.lowercase(Locale.US).let {
                it.startsWith("video/") || it.startsWith("audio/") || it.isEmpty()
            }
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(8), dp(10), dp(8), dp(10))
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    if (playable) {
                        startActivity(
                            Intent(this@MainActivity, PlayerActivity::class.java)
                                .putExtra(PlayerActivity.EXTRA_TASK_ID, task.id),
                        )
                    } else {
                        openLibrary()
                    }
                }
            }
            row.addView(
                iconView(R.drawable.ic_play_circle, 18, accentColor).apply {
                    background = roundedDrawable(palette.selectedBg, 12)
                    setPadding(dp(10), dp(10), dp(10), dp(10))
                    layoutParams = LinearLayout.LayoutParams(dp(42), dp(42))
                },
            )
            val column = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(11), 0, dp(8), 0)
                addView(
                    uiLabel(task.title.ifBlank { task.outputName.ifBlank { "Video" } }, 14f, textColor, bold = true).apply {
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                    },
                )
                val detail = buildString {
                    if (task.sizeBytes > 0) append(MediaPublisher.formatBytes(task.sizeBytes))
                    val whenText = formatShortDate(task.completedAt)
                    if (whenText.isNotBlank()) {
                        if (isNotEmpty()) append(" · ")
                        append(whenText)
                    }
                    if (task.optionLabel.isNotBlank()) {
                        if (isNotEmpty()) append(" · ")
                        append(task.optionLabel.take(30))
                    }
                }
                addView(
                    uiLabel(detail, 11.5f, mutedColor).apply {
                        setPadding(0, dp(3), 0, 0)
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                    },
                )
            }
            row.addView(column, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(iconView(R.drawable.ic_chevron_right, 18, mutedColor))
            card.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        recentContainer.addView(
            card,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
        )
    }

    private fun openDownloads() {
        startActivity(Intent(this, DownloadsActivity::class.java))
    }

    // ---- Settings / theme / save location -----------------------------------

    private fun updateSaveLocationUi() {
        if (!::saveLocationView.isInitialized) return
        val labelText = MediaPublisher.saveLocationLabel(this)
        val custom = MediaPublisher.hasCustomSaveFolder(this)
        saveLocationView.text = "Saving to $labelText  ·  ${if (custom) "custom folder" else "default"}  ·  tap to change"
        saveLocationView.setTextColor(if (custom) accentColor else mutedColor)
    }

    private fun showSaveLocationDialog() {
        val custom = MediaPublisher.hasCustomSaveFolder(this)
        val builder = AlertDialog.Builder(this)
            .setTitle("Save downloads to")
            .setMessage("Current folder: ${MediaPublisher.saveLocationLabel(this)}\n\nPick any folder with Android's folder picker. If that folder becomes unavailable, VIDZORA falls back to Downloads/VIDZORA automatically.")
            .setPositiveButton("Choose folder") { _, _ -> openFolderPicker() }
            .setNegativeButton("Cancel", null)
        if (custom) {
            builder.setNeutralButton("Use default") { _, _ ->
                MediaPublisher.clearCustomSaveFolder(this)
                updateSaveLocationUi()
                Toast.makeText(this, "Downloads will save to Downloads/VIDZORA", Toast.LENGTH_SHORT).show()
            }
        }
        builder.show()
    }

    private fun openFolderPicker() {
        folderPickerFailed = false
        try {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
                addFlags(
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                        Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION,
                )
            }
            startActivityForResult(intent, REQ_SAVE_TREE)
        } catch (_: Exception) {
            folderPickerFailed = true
            Toast.makeText(this, "This device doesn't have a folder picker", Toast.LENGTH_SHORT).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_SAVE_TREE && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            val name = MediaPublisher.setCustomSaveFolder(this, uri)
            if (name != null) {
                updateSaveLocationUi()
                Toast.makeText(this, "New downloads will save to $name", Toast.LENGTH_SHORT).show()
            } else {
                showError("Couldn't use that folder. Try another one.")
            }
        }
    }

    // ---- Onboarding & supported platforms -----------------------------------

    private fun showOnboardingDialog() {
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
            .putBoolean(PrefsKeys.ONBOARDING_SEEN, true)
            .apply()
        val message = buildString {
            append("Copy a link from the app you're watching, then come back and tap Paste → Download to fetch its formats.\n\n")
            append("YouTube: Share → Copy link (or ⋮ → Copy link)\n")
            append("TikTok: Share → Copy link\n")
            append("Instagram / Reels: ⋮ or paper-plane → Copy link\n")
            append("Facebook: Share → Copy link\n")
            append("X (Twitter): Share → Copy link\n")
            append("Reddit: Share → Copy link\n")
            append("Pinterest: Share → Copy link\n")
            append("Vimeo, Twitch clips, Dailymotion, SoundCloud and many more: Share → Copy link\n\n")
            append("Fastest way from any app: tap Share → VIDZORA. A single shared link starts fetching automatically; Pro can batch several shared links at once.\n\n")
            append("HD (1080p+) needs one short rewarded ad per download, or go Pro to remove ads and unlock HD/4K + batch downloads. Lower qualities and MP3 are free.\n\nOnly download videos you have the right to keep — VIDZORA does not bypass DRM or access restrictions.")
        }
        AlertDialog.Builder(this)
            .setTitle("How to copy a video link")
            .setMessage(message)
            .setPositiveButton("Got it", null)
            .show()
    }

    // ---- Pro (Google Play Billing) ------------------------------------------

    private fun showProUpsell(reason: String) {
        AlertDialog.Builder(this)
            .setTitle("VIDZORA Pro")
            .setMessage(
                "$reason\n\nUnlock once to remove ads, get HD/4K formats without rewarded ads, " +
                    "and batch download up to 25 links.",
            )
            .setPositiveButton("See VIDZORA Pro") { _, _ -> openPro(reason) }
            .setNegativeButton("Not now", null)
            .show()
    }

    private fun onProActivated() {
        lastProState = true
        appOpenAd = null
        interstitialAd = null
        rewardedAd = null
        rewardedInterstitialAd = null
        if (::adView.isInitialized && !adViewDestroyed) {
            adViewDestroyed = true
            try {
                adView.visibility = View.GONE
                adView.destroy()
            } catch (_: Exception) {
            }
        }
        renderProUi()
        if (::hdNote.isInitialized) {
            renderQualityOptions()
            updateHdNote()
        }
        refreshMainState()
        Toast.makeText(this, "VIDZORA Pro unlocked — ads removed", Toast.LENGTH_LONG).show()
    }

    private fun checkProStateOnResume() {
        val pro = ProManager.isPro(this)
        if (pro != lastProState) {
            if (pro) {
                onProActivated()
            } else {
                lastProState = false
                renderProUi()
                if (::hdNote.isInitialized) {
                    renderQualityOptions()
                    updateHdNote()
                }
            }
        }
        if (pro) {
            ProManager.refreshPurchasesSilently()
        } else if (!adsInitialized && !adsInitializing) {
            gatherConsent()
        }
    }

    // ---- Support & feedback -------------------------------------------------

    private fun showSupportDialog() {
        val options = arrayOf(
            "Report a broken link",
            "Request a new platform (Facebook, X, Pinterest, Reddit…)",
            "Copy diagnostics for support",
        )
        AlertDialog.Builder(this)
            .setTitle("Support & feedback")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> openGitHubIssue("Broken link report", buildBrokenLinkBody())
                    1 -> openGitHubIssue(
                        "Platform request",
                        "Platform I'd like VIDZORA to support:\n\n\n" +
                            "Example link (optional):\n\n\n" +
                            "Notes:\n\n\n" +
                            diagnosticsText(),
                    )
                    2 -> {
                        copyToClipboard("VIDZORA diagnostics", diagnosticsText())
                        Toast.makeText(this, "Diagnostics copied to clipboard", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun diagnosticsText(): String = buildString {
        append("App: VIDZORA ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})\n")
        append("Device: ${Build.MANUFACTURER} ${Build.MODEL}\n")
        append("Android: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})\n")
        append("Pro: ${ProManager.isPro(this@MainActivity)}\n")
        append("Save folder: ${MediaPublisher.saveLocationLabel(this@MainActivity)}\n")
        append("Theme: ${ThemeMode.from(this@MainActivity).label}")
    }

    private fun buildBrokenLinkBody(): String {
        val link = currentUrl.ifBlank { urlInput.text?.toString()?.trim().orEmpty() }
        val title = currentVideo?.title.orEmpty()
        return buildString {
            append("Link that didn't work:\n")
            append(link.ifBlank { "(paste the link here)" })
            append("\n\n")
            if (title.isNotBlank()) {
                append("Video title: $title\n")
            }
            append("What happened? (e.g. error message, wrong quality, private/region-locked):\n\n\n")
            append(diagnosticsText())
        }
    }

    private fun openGitHubIssue(title: String, body: String) {
        val url = "https://github.com/akinbinujames8-ux/clippull/issues/new?title=${Uri.encode(title)}&body=${Uri.encode(body)}"
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) {
            copyToClipboard("VIDZORA feedback", "$title\n\n$body\n\n$url")
            Toast.makeText(this, "Couldn't open GitHub — details copied to clipboard", Toast.LENGTH_LONG).show()
        }
    }

    // ---- Status / error helpers --------------------------------------------

    private fun setStatus(message: String?) {
        if (!::statusView.isInitialized) return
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
        if (::errorView.isInitialized) errorView.visibility = View.GONE
    }

    private fun hideResult() {
        resultCard.visibility = View.GONE
        currentInfoFile = null
        currentVideo = null
        qualityOptions = emptyList()
        subtitleOptions = emptyList()
        subtitleChoice = -1
        trimStartMs = -1L
        trimEndMs = -1L
        selectedQualityIndex = 0
        if (::qualityList.isInitialized) qualityList.removeAllViews()
        setStatus(null)
    }

    // ---- Automatic app updates ---------------------------------------------

    private fun cleanupOldUpdateFiles() {
        Thread {
            try {
                val updates = File(filesDir, "updates")
                updates.listFiles()?.forEach { file ->
                    val match = Regex("""(?:clippull|vidzora)-(\d+)\.apk(?:\.part)?""").matchEntire(file.name)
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
        File(File(filesDir, "updates"), "vidzora-${update.versionCode}.apk")

    private fun checkForUpdatesManually() {
        if (updateCheckRunning) {
            Toast.makeText(this, "Checking for updates…", Toast.LENGTH_SHORT).show()
            return
        }
        val known = pendingUpdate
        if (known != null) {
            if (updateApkFile(known).isFile) {
                handleUpdateViewClick()
            } else {
                if (isOnMeteredNetwork()) allowMeteredUpdate = true
                showUpdateStatus("Downloading update ${known.versionName}…")
                scheduleUpdateTick(0L)
            }
            return
        }
        manualUpdateCheck = true
        lastUpdateCheckAt = 0L
        showUpdateStatus("Checking for updates…")
        checkForUpdates()
    }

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
                    setRequestProperty("User-Agent", "vidzora-android/${BuildConfig.VERSION_NAME}")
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
                val manual = manualUpdateCheck
                manualUpdateCheck = false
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
                } else if (manual) {
                    if (checked) {
                        showUpdateStatus(null)
                        Toast.makeText(
                            this@MainActivity,
                            "VIDZORA ${BuildConfig.VERSION_NAME} is up to date",
                            Toast.LENGTH_SHORT,
                        ).show()
                    } else {
                        showUpdateStatus("Couldn't check for updates — check your connection and try again")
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
        if (fetching || batchRunning || DownloadManager.isBusy()) {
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
                setRequestProperty("User-Agent", "vidzora-android/${BuildConfig.VERSION_NAME}")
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
        if (fetching || DownloadManager.isBusy() || fullScreenShowing) return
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
                "Android needs permission to install VIDZORA updates. " +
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
                    "Open Settings and allow installs for VIDZORA",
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
            showUpdateStatus("Opening installer for VIDZORA ${update.versionName}…")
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
        if (ProManager.isPro(this)) return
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
                override fun onConsentInfoUpdateFailure(requestError: FormError) {
                    if (info.canRequestAds()) initializeAdsIfNeeded()
                }
            },
        )

        if (info.canRequestAds()) initializeAdsIfNeeded()
        Log.i(AD_LOG_TAG, "Consent status=${info.consentStatus} canRequestAds=${info.canRequestAds()}")
    }

    private fun initializeAdsIfNeeded() {
        if (ProManager.isPro(this)) return
        if (adsInitialized || adsInitializing || isFinishing || isDestroyed) return
        adsInitializing = true
        MobileAds.initialize(this) {
            adsInitializing = false
            if (isFinishing || isDestroyed) return@initialize
            if (ProManager.isPro(this@MainActivity)) return@initialize
            adsInitialized = true
            loadBanner()
            loadAppOpen()
            loadInterstitial()
            loadRewarded()
            loadRewardedInterstitial()
        }
    }

    private fun loadBanner() {
        if (ProManager.isPro(this)) return
        if (!::adView.isInitialized || adViewDestroyed) return
        if (isFinishing || isDestroyed) return
        if (adView.visibility != View.VISIBLE) adView.visibility = View.VISIBLE
        adView.adListener = object : AdListener() {
            override fun onAdLoaded() {
                Log.i(AD_LOG_TAG, "Banner loaded")
            }

            override fun onAdFailedToLoad(error: LoadAdError) {
                Log.w(
                    AD_LOG_TAG,
                    "Banner failed: code=${error.code} domain=${error.domain} message=${error.message}",
                )
            }
        }
        adView.post {
            if (isFinishing || isDestroyed || ProManager.isPro(this) || adViewDestroyed) return@post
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
        if (!adsInitialized || ProManager.isPro(this) || appOpenAd != null || loadingAppOpen) return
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
                    if (isFinishing || isDestroyed || ProManager.isPro(this@MainActivity)) return
                    appOpenAd = ad
                    maybeShowAppOpen()
                }

                override fun onAdFailedToLoad(loadAdError: LoadAdError) {
                    Log.w(AD_LOG_TAG, "App Open failed: code=${loadAdError.code} domain=${loadAdError.domain} message=${loadAdError.message}")
                    loadingAppOpen = false
                    if (!isFinishing && !isDestroyed && !ProManager.isPro(this@MainActivity)) {
                        handler.postDelayed({ loadAppOpen() }, RETRY_MS)
                    }
                }
            },
        )
    }

    private fun maybeShowAppOpen() {
        if (ProManager.isPro(this)) return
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

    // ---- Rewarded interstitial (new unit, after a download finishes) --------

    private fun loadRewardedInterstitial() {
        if (!adsInitialized || ProManager.isPro(this) || rewardedInterstitialAd != null || loadingRewardedInterstitial) return
        if (isFinishing || isDestroyed) return
        loadingRewardedInterstitial = true
        RewardedInterstitialAd.load(
            this,
            BuildConfig.ADMOB_REWARDED_INTERSTITIAL_ID,
            AdRequest.Builder().build(),
            object : RewardedInterstitialAdLoadCallback() {
                override fun onAdLoaded(ad: RewardedInterstitialAd) {
                    loadingRewardedInterstitial = false
                    if (isFinishing || isDestroyed || ProManager.isPro(this@MainActivity)) return
                    rewardedInterstitialAd = ad
                }

                override fun onAdFailedToLoad(loadAdError: LoadAdError) {
                    Log.w(AD_LOG_TAG, "Rewarded interstitial failed: code=${loadAdError.code} domain=${loadAdError.domain} message=${loadAdError.message}")
                    loadingRewardedInterstitial = false
                    if (!isFinishing && !isDestroyed && !ProManager.isPro(this@MainActivity)) {
                        handler.postDelayed({ loadRewardedInterstitial() }, RETRY_MS)
                    }
                }
            },
        )
    }

    private fun maybeShowCompletionAd() {
        if (ProManager.isPro(this)) return
        if (!isForeground || fullScreenShowing) return
        if (isFinishing || isDestroyed) return
        val now = System.currentTimeMillis()
        if (now - lastInterstitialShownAt < INTERSTITIAL_COOLDOWN_MS) return
        val rewardedInterstitial = rewardedInterstitialAd
        if (rewardedInterstitial != null) {
            showRewardedInterstitial(rewardedInterstitial)
            return
        }
        val interstitial = interstitialAd
        if (interstitial != null) {
            showInterstitialAd(interstitial)
            return
        }
        loadRewardedInterstitial()
        loadInterstitial()
    }

    private fun showRewardedInterstitial(ad: RewardedInterstitialAd) {
        val now = System.currentTimeMillis()
        rewardedInterstitialAd = null
        lastInterstitialShownAt = now
        lastFullScreenAdShownAt = now
        fullScreenShowing = true
        wentBackgroundAt = 0L
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                endFullScreen()
                loadRewardedInterstitial()
                loadInterstitial()
            }

            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                endFullScreen()
                loadRewardedInterstitial()
            }
        }
        ad.show(this) { _ ->
            grantHdBonus()
            Toast.makeText(
                this,
                "Reward earned: your next HD download skips the ad",
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    // ---- Interstitial ad (fallback after a download finishes) ----------------

    private fun loadInterstitial() {
        if (!adsInitialized || ProManager.isPro(this) || interstitialAd != null || loadingInterstitial) return
        if (isFinishing || isDestroyed) return
        loadingInterstitial = true
        InterstitialAd.load(
            this,
            BuildConfig.ADMOB_INTERSTITIAL_ID,
            AdRequest.Builder().build(),
            object : InterstitialAdLoadCallback() {
                override fun onAdLoaded(ad: InterstitialAd) {
                    loadingInterstitial = false
                    if (isFinishing || isDestroyed || ProManager.isPro(this@MainActivity)) return
                    interstitialAd = ad
                }

                override fun onAdFailedToLoad(loadAdError: LoadAdError) {
                    Log.w(AD_LOG_TAG, "Interstitial failed: code=${loadAdError.code} domain=${loadAdError.domain} message=${loadAdError.message}")
                    loadingInterstitial = false
                    if (!isFinishing && !isDestroyed && !ProManager.isPro(this@MainActivity)) {
                        handler.postDelayed({ loadInterstitial() }, RETRY_MS)
                    }
                }
            },
        )
    }

    private fun showInterstitialAd(ad: InterstitialAd) {
        val now = System.currentTimeMillis()
        interstitialAd = null
        lastInterstitialShownAt = now
        lastFullScreenAdShownAt = now
        fullScreenShowing = true
        wentBackgroundAt = 0L

        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                endFullScreen()
                loadInterstitial()
                loadRewardedInterstitial()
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
        if (!adsInitialized || ProManager.isPro(this) || rewardedAd != null || loadingRewarded) return
        if (isFinishing || isDestroyed) return
        loadingRewarded = true
        RewardedAd.load(
            this,
            BuildConfig.ADMOB_REWARDED_ID,
            AdRequest.Builder().build(),
            object : RewardedAdLoadCallback() {
                override fun onAdLoaded(ad: RewardedAd) {
                    loadingRewarded = false
                    if (isFinishing || isDestroyed || ProManager.isPro(this@MainActivity)) return
                    rewardedAd = ad
                    val pending = rewardedPending
                    if (pending != null) {
                        rewardedPending = null
                        handler.removeCallbacks(rewardedTimeout)
                        requestRewardedAd(pending)
                    }
                }

                override fun onAdFailedToLoad(loadAdError: LoadAdError) {
                    Log.w(AD_LOG_TAG, "Rewarded failed: code=${loadAdError.code} domain=${loadAdError.domain} message=${loadAdError.message}")
                    loadingRewarded = false
                    if (!isFinishing && !isDestroyed && !ProManager.isPro(this@MainActivity)) {
                        handler.postDelayed({ loadRewarded() }, RETRY_MS)
                    }
                }
            },
        )
    }

    private fun requestRewardedAd(callback: (Boolean) -> Unit) {
        if (ProManager.isPro(this)) {
            callback(true)
            return
        }
        if (isFinishing || isDestroyed || fullScreenShowing) {
            callback(false)
            return
        }
        val ad = rewardedAd
        if (ad == null) {
            rewardedPending?.invoke(false)
            rewardedPending = callback
            loadRewarded()
            handler.removeCallbacks(rewardedTimeout)
            handler.postDelayed(rewardedTimeout, REWARD_LOAD_TIMEOUT_MS)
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

    override fun onStart() {
        super.onStart()
        DownloadManager.addListener(downloadListener)
        refreshMainState()
        updateSaveLocationUi()
    }

    override fun onStop() {
        super.onStop()
        DownloadManager.removeListener(downloadListener)
    }

    override fun onPause() {
        super.onPause()
        isForeground = false
        if (!fullScreenShowing) {
            wentBackgroundAt = System.currentTimeMillis()
            appOpenEligible = false
        }
        if (::adView.isInitialized && !adViewDestroyed) adView.pause()
    }

    override fun onResume() {
        super.onResume()
        if (::adView.isInitialized && !adViewDestroyed && !ProManager.isPro(this)) adView.resume()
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
        checkProStateOnResume()
        updateSaveLocationUi()
        refreshMainState()
        maybeShowAppOpen()
        if (returning) maybeCheckForUpdates()
        maybeLaunchUpdateInstaller()
    }

    override fun onDestroy() {
        DownloadManager.removeListener(downloadListener)
        handler.removeCallbacksAndMessages(null)
        if (::adView.isInitialized && !adViewDestroyed) { adViewDestroyed = true; adView.destroy() }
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
        private const val KEY_STORAGE_ASKED = "storage_permission_asked"

        private const val REQ_SAVE_TREE = 4117
        private const val REQ_POST_NOTIFICATIONS = 4118
        private const val REQ_WRITE_STORAGE = 4119

        private const val AD_LOG_TAG = "VIDZORA-Ads"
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
        private const val REWARD_LOAD_TIMEOUT_MS = 12_000L
        private const val INTERSTITIAL_COOLDOWN_MS = 60_000L
        private const val BACKGROUND_RESUME_MS = 15_000L
        private const val APP_OPEN_COOLDOWN_MS = 15 * 60_000L

        private const val HD_MIN_HEIGHT = 1080
    }
}

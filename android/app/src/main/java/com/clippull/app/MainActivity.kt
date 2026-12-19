package com.clippull.app

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.app.DownloadManager
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.DownloadListener
import android.webkit.JavascriptInterface
import android.webkit.URLUtil
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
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
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.FormError
import com.google.android.ump.UserMessagingPlatform
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class MainActivity : Activity() {

    private lateinit var webView: WebView
    private lateinit var adView: AdView
    private lateinit var loadingView: TextView
    private var dialogShown = false
    private var loadRetryCount = 0
    private var pageFailed = false

    private val reloadRunnable = Runnable {
        if (isFinishing || isDestroyed || !isForeground) return@Runnable
        webView.loadUrl(currentSiteUrl())
    }
    private val recoverRunnable = Runnable {
        if (isFinishing || isDestroyed || !isForeground) return@Runnable
        Thread {
            val discovered = fetchDiscoveredSiteUrl()
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (discovered != null) {
                    activeSiteUrl = discovered
                    getSharedPreferences(PREFS, MODE_PRIVATE)
                        .edit()
                        .putString(KEY_LAST_URL, discovered)
                        .apply()
                }
                webView.loadUrl(currentSiteUrl())
            }
        }.start()
    }
    private val updateRetryRunnable = Runnable { maybeShowUpdateDialog() }

    private val handler = Handler(Looper.getMainLooper())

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
    private var appOpenEligible = false
    private var isForeground = false
    private var firstResume = true
    private var wentBackgroundAt = 0L
    private var lastAppOpenShownAt = 0L
    private var lastInterstitialShownAt = 0L

    private var errorPageShowing = false
    private var activeSiteUrl = ""
    private var pendingUpdate: UpdateInfo? = null
    private var updateDialogShowing = false
    private var lastUpdatePromptAt = 0L
    private var lastUpdatePromptCode = 0
    private var lastUpdateCheckAt = 0L

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        lastAppOpenShownAt = prefs.getLong(KEY_APP_OPEN_SHOWN_AT, 0L)
        lastUpdatePromptAt = prefs.getLong(KEY_UPDATE_PROMPT_AT, 0L)
        lastUpdatePromptCode = prefs.getInt(KEY_UPDATE_PROMPT_CODE, 0)
        activeSiteUrl = BuildConfig.SITE_URL

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        webView = WebView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f,
            )
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                mediaPlaybackRequiresUserGesture = false
                loadWithOverviewMode = true
                useWideViewPort = true
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                userAgentString = "$userAgentString ClippullApp/${BuildConfig.VERSION_NAME}"
            }
            addJavascriptInterface(AdBridge(), "Clippull")
            webViewClient = ClippullClient()
            webChromeClient = WebChromeClient()
            setDownloadListener(DownloadListener { url, _, contentDisposition, mimeType, _ ->
                enqueueDownload(url, contentDisposition, mimeType)
            })
        }

        adView = AdView(this).apply {
            adUnitId = BuildConfig.ADMOB_BANNER_ID
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        }

        root.addView(webView)
        root.addView(adView)

        val settingsButton = TextView(this).apply {
            text = "⚙"
            textSize = 20f
            setTextColor(0xB3FFFFFF.toInt())
            setPadding(28, 16, 28, 16)
            setOnClickListener { showServerDialog() }
        }

        val container = FrameLayout(this)
        container.addView(
            root,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )

        loadingView = TextView(this).apply {
            text = "Loading clippull…"
            textSize = 16f
            gravity = Gravity.CENTER
            setTextColor(0xFFE2E8F0.toInt())
            setBackgroundColor(Color.rgb(11, 18, 32))
        }
        container.addView(
            loadingView,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )

        container.addView(
            settingsButton,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.END,
            ).apply {
                topMargin = 12
                rightMargin = 8
            },
        )
        setContentView(container)

        resolveInitialSite()
        gatherConsent()
        handler.postDelayed({
            if (!isFinishing && !isDestroyed) checkForUpdates()
        }, UPDATE_CHECK_START_DELAY_MS)
    }

    private fun resolveInitialSite() {
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        val override = prefs.getString(KEY_URL, null)?.trim()?.trimEnd('/')?.takeIf { it.isNotBlank() }
        val lastKnown = prefs.getString(KEY_LAST_URL, null)?.trim()?.trimEnd('/')
            ?.takeIf { it.startsWith("https://") }
        if (lastKnown != null) activeSiteUrl = lastKnown
        Thread {
            val discovered = fetchDiscoveredSiteUrl()
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                when {
                    discovered != null -> {
                        activeSiteUrl = discovered
                        prefs.edit().putString(KEY_LAST_URL, discovered).apply()
                    }
                    override != null -> activeSiteUrl = override
                }
                webView.loadUrl(currentSiteUrl())
            }
        }.start()
    }

    private fun fetchDiscoveredSiteUrl(): String? {
        return try {
            val conn = (URL(SERVER_URL_DISCOVERY_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000
                readTimeout = 5000
                instanceFollowRedirects = true
                setRequestProperty("Cache-Control", "no-cache")
            }
            try {
                if (conn.responseCode !in 200..299) return null
                val value = conn.inputStream.bufferedReader().use { it.readText() }
                    .trim()
                    .lineSequence()
                    .firstOrNull()
                    ?.trim()
                    .orEmpty()
                if (value.startsWith("https://") && value.length < 200) value.trimEnd('/') else null
            } finally {
                conn.disconnect()
            }
        } catch (_: Exception) {
            null
        }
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
                    UserMessagingPlatform.loadAndShowConsentFormIfRequired(this@MainActivity) { formError: FormError? ->
                        if (formError != null) {
                            // Consent form couldn't be shown; only request ads if allowed.
                        }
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

    // ---- Interstitial ad (after a download is queued) -----------------------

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

    // ---- Rewarded ad (HD unlock, triggered from the web UI) -----------------

    inner class AdBridge {
        @JavascriptInterface
        fun requestRewarded() {
            runOnUiThread { showRewarded() }
        }

        @JavascriptInterface
        fun downloadFile(url: String, filename: String) {
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (!isSiteFileUrl(url)) {
                    Toast.makeText(
                        this@MainActivity,
                        "Could not start the download",
                        Toast.LENGTH_SHORT,
                    ).show()
                    return@runOnUiThread
                }
                enqueueDownload(url, null, null, filename)
            }
        }

        @JavascriptInterface
        fun pasteFromClipboard() {
            runOnUiThread {
                if (!::webView.isInitialized || isFinishing || isDestroyed) return@runOnUiThread
                val text = readClipboardText()
                webView.evaluateJavascript(
                    "window.__clippullPaste && window.__clippullPaste(${JSONObject.quote(text)})",
                    null,
                )
            }
        }
    }

    private fun readClipboardText(): String {
        return try {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clip = clipboard.primaryClip ?: return ""
            if (clip.itemCount == 0) return ""
            clip.getItemAt(0).coerceToText(this)?.toString().orEmpty()
        } catch (error: Exception) {
            ""
        }
    }

    private fun isSiteFileUrl(url: String): Boolean {
        val uri = Uri.parse(url)
        val site = Uri.parse(currentSiteUrl())
        val scheme = uri.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") return false
        if (uri.host != site.host) return false
        val path = uri.path ?: return false
        return path.startsWith("/api/jobs/") && path.endsWith("/file")
    }

    private fun sanitizeFilename(raw: String?): String? {
        val name = raw?.trim()?.trim('"') ?: return null
        if (name.isEmpty()) return null
        val cleaned = name
            .replace(Regex("""[\\/:*?"<>|\p{Cntrl}]"""), "_")
            .trim('.', ' ')
            .take(120)
        return cleaned.takeIf { it.isNotBlank() }
    }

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

    private fun showRewarded() {
        if (isFinishing || isDestroyed) return
        if (fullScreenShowing) {
            sendRewardResult(false)
            return
        }
        val ad = rewardedAd
        if (ad == null) {
            loadRewarded()
            sendRewardResult(false)
            return
        }
        rewardedAd = null
        rewardedEarned = false
        fullScreenShowing = true
        wentBackgroundAt = 0L

        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                if (!rewardedEarned) sendRewardResult(false)
                rewardedEarned = false
                endFullScreen()
                loadRewarded()
            }

            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                rewardedEarned = false
                sendRewardResult(false)
                endFullScreen()
                loadRewarded()
            }
        }
        ad.show(this) {
            rewardedEarned = true
            sendRewardResult(true)
        }
    }

    private fun sendRewardResult(rewarded: Boolean) {
        if (!::webView.isInitialized) return
        webView.evaluateJavascript(
            "window.__clippullReward && window.__clippullReward($rewarded)",
            null,
        )
    }

    private fun endFullScreen() {
        fullScreenShowing = false
        wentBackgroundAt = 0L
        maybeShowUpdateDialog()
    }

    // ---- WebView plumbing ---------------------------------------------------

    private fun currentSiteUrl(): String = activeSiteUrl.ifBlank { BuildConfig.SITE_URL }

    private fun showServerDialog() {
        if (isFinishing) return
        val input = EditText(this).apply {
            setText(currentSiteUrl())
            setSingleLine()
            setSelection(text.length)
        }

        AlertDialog.Builder(this)
            .setTitle("Server URL")
            .setMessage("Point the app at your clippull server.")
            .setView(input)
            .setPositiveButton("Save") { _, _ ->
                val value = input.text.toString().trim().trimEnd('/')
                if (value.startsWith("https://") || value.startsWith("http://")) {
                    activeSiteUrl = value
                    getSharedPreferences(PREFS, MODE_PRIVATE)
                        .edit()
                        .putString(KEY_URL, value)
                        .putString(KEY_LAST_URL, value)
                        .apply()
                    dialogShown = false
                    errorPageShowing = false
                    pageFailed = false
                    loadRetryCount = 0
                    loadingView.text = "Loading clippull…"
                    loadingView.visibility = View.VISIBLE
                    webView.loadUrl(value)
                } else {
                    Toast.makeText(this, "Enter an http(s) URL", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun enqueueDownload(
        url: String,
        contentDisposition: String?,
        mimeType: String?,
        preferredName: String? = null,
    ) {
        try {
            val filename = sanitizeFilename(preferredName)
                ?: URLUtil.guessFileName(url, contentDisposition, mimeType)
            val request = DownloadManager.Request(Uri.parse(url)).apply {
                mimeType?.let { setMimeType(it) }
                addRequestHeader("User-Agent", webView.settings.userAgentString)
                setTitle(filename)
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, filename)
            }
            (getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(request)
            Toast.makeText(this, "Downloading $filename", Toast.LENGTH_SHORT).show()
            handler.postDelayed({ maybeShowInterstitial() }, INTERSTITIAL_DELAY_MS)
        } catch (error: Exception) {
            Toast.makeText(this, "Could not start the download", Toast.LENGTH_SHORT).show()
        }
    }

    private inner class ClippullClient : WebViewClient() {

        override fun shouldOverrideUrlLoading(
            view: WebView,
            request: WebResourceRequest,
        ): Boolean {
            val target = request.url
            val siteHost = Uri.parse(currentSiteUrl()).host
            if (target.host == siteHost) return false
            return try {
                startActivity(Intent(Intent.ACTION_VIEW, target))
                true
            } catch (error: Exception) {
                false
            }
        }

        override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
            pageFailed = false
            errorPageShowing = false
        }

        override fun onReceivedError(
            view: WebView,
            request: WebResourceRequest,
            error: WebResourceError,
        ) {
            if (!request.isForMainFrame) return
            pageFailed = true
            if (loadRetryCount < MAX_LOAD_RETRIES) {
                loadRetryCount++
                handler.removeCallbacks(reloadRunnable)
                handler.postDelayed(reloadRunnable, LOAD_RETRY_MS)
                return
            }
            if (!dialogShown) {
                dialogShown = true
                if (::loadingView.isInitialized) loadingView.visibility = View.GONE
                showServerDialog()
            }
        }

        override fun onPageFinished(view: WebView?, url: String?) {
            if (pageFailed || view == null) return
            view.evaluateJavascript(ERROR_PAGE_PROBE_JS) { result ->
                if (pageFailed || isFinishing || isDestroyed) return@evaluateJavascript
                if (result != null && result.contains("clippull-error-page")) {
                    errorPageShowing = true
                    if (::loadingView.isInitialized) {
                        loadingView.text = "Reconnecting…"
                        loadingView.visibility = View.VISIBLE
                    }
                    handler.removeCallbacks(recoverRunnable)
                    handler.postDelayed(recoverRunnable, ERROR_PAGE_RETRY_MS)
                    return@evaluateJavascript
                }
                errorPageShowing = false
                dialogShown = false
                loadRetryCount = 0
                if (::loadingView.isInitialized) {
                    loadingView.text = "Loading clippull…"
                    loadingView.visibility = View.GONE
                }
            }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (::webView.isInitialized && webView.canGoBack()) {
            webView.goBack()
        } else {
            super.onBackPressed()
        }
    }

    override fun onPause() {
        super.onPause()
        isForeground = false
        if (!fullScreenShowing) {
            wentBackgroundAt = System.currentTimeMillis()
            appOpenEligible = false
        }
        if (::webView.isInitialized) webView.onPause()
        if (::adView.isInitialized) adView.pause()
    }

    override fun onResume() {
        super.onResume()
        if (::webView.isInitialized) webView.onResume()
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
        if (::webView.isInitialized && (errorPageShowing || pageFailed)) {
            handler.removeCallbacks(recoverRunnable)
            handler.removeCallbacks(reloadRunnable)
            handler.postDelayed(if (errorPageShowing) recoverRunnable else reloadRunnable, 400L)
        }
        maybeShowAppOpen()
        if (returning) maybeCheckForUpdates()
        maybeShowUpdateDialog()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        if (::adView.isInitialized) adView.destroy()
        if (::webView.isInitialized) webView.destroy()
        super.onDestroy()
    }

    private data class UpdateInfo(
        val versionCode: Int,
        val versionName: String,
        val apkUrl: String,
    )

    companion object {
        private const val PREFS = "settings"
        private const val KEY_URL = "site_url"
        private const val KEY_LAST_URL = "last_site_url"
        private const val KEY_APP_OPEN_SHOWN_AT = "app_open_shown_at"
        private const val KEY_UPDATE_PROMPT_AT = "update_prompt_at"
        private const val KEY_UPDATE_PROMPT_CODE = "update_prompt_code"

        private const val SERVER_URL_DISCOVERY_URL =
            "https://github.com/akinbinujames8-ux/clippull/releases/latest/download/server-url.txt"
        private const val ERROR_PAGE_RETRY_MS = 5000L
        private const val ERROR_PAGE_PROBE_JS =
            "(function(){var t=((document.title||'')+' '+((document.body&&document.body.innerText)||'')).slice(0,800);" +
                "return /Error 1033|Cloudflare Tunnel error|Error 502|Bad gateway|502 Bad Gateway|Error 530|temporarily unavailable/i.test(t)" +
                "?'clippull-error-page':'ok';})()"

        private const val UPDATE_MANIFEST_URL =
            "https://github.com/akinbinujames8-ux/clippull/releases/latest/download/clippull-version.json"
        private const val UPDATE_APK_URL =
            "https://github.com/akinbinujames8-ux/clippull/releases/latest/download/clippull-android.apk"
        private const val UPDATE_CHECK_START_DELAY_MS = 3000L
        private const val UPDATE_CHECK_INTERVAL_MS = 6 * 60 * 60 * 1000L
        private const val UPDATE_PROMPT_COOLDOWN_MS = 24 * 60 * 60 * 1000L
        private const val UPDATE_PROMPT_RETRY_MS = 4000L
        private const val MAX_LOAD_RETRIES = 3
        private const val LOAD_RETRY_MS = 3000L

        private const val RETRY_MS = 30_000L
        private const val INTERSTITIAL_DELAY_MS = 900L
        private const val INTERSTITIAL_COOLDOWN_MS = 60_000L
        private const val BACKGROUND_RESUME_MS = 15_000L
        private const val APP_OPEN_COOLDOWN_MS = 15 * 60_000L
    }
}

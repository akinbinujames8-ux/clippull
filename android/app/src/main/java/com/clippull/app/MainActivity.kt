package com.clippull.app

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.view.Gravity
import android.view.ViewGroup
import android.webkit.DownloadListener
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
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.MobileAds

class MainActivity : Activity() {

    private lateinit var webView: WebView
    private lateinit var adView: AdView
    private var dialogShown = false

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MobileAds.initialize(this) {}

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
                userAgentString = "$userAgentString ClippullApp/1.0"
            }
            webViewClient = ClippullClient()
            webChromeClient = WebChromeClient()
            setDownloadListener(DownloadListener { url, _, contentDisposition, mimeType, _ ->
                enqueueDownload(url, contentDisposition, mimeType)
            })
            loadUrl(currentSiteUrl())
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

        adView.post {
            val widthDp = (resources.displayMetrics.widthPixels / resources.displayMetrics.density).toInt()
            adView.setAdSize(AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(this, widthDp))
            adView.loadAd(AdRequest.Builder().build())
        }
    }

    private fun currentSiteUrl(): String =
        getSharedPreferences(PREFS, MODE_PRIVATE)
            .getString(KEY_URL, null)
            ?.takeIf { it.isNotBlank() }
            ?: BuildConfig.SITE_URL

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
                    getSharedPreferences(PREFS, MODE_PRIVATE)
                        .edit()
                        .putString(KEY_URL, value)
                        .apply()
                    dialogShown = false
                    webView.loadUrl(value)
                } else {
                    Toast.makeText(this, "Enter an http(s) URL", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun enqueueDownload(url: String, contentDisposition: String?, mimeType: String?) {
        try {
            val filename = URLUtil.guessFileName(url, contentDisposition, mimeType)
            val request = DownloadManager.Request(Uri.parse(url)).apply {
                mimeType?.let { setMimeType(it) }
                addRequestHeader("User-Agent", webView.settings.userAgentString)
                setTitle(filename)
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, filename)
            }
            (getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(request)
            Toast.makeText(this, "Downloading $filename", Toast.LENGTH_SHORT).show()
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

        override fun onReceivedError(
            view: WebView,
            request: WebResourceRequest,
            error: WebResourceError,
        ) {
            if (request.isForMainFrame && !dialogShown) {
                dialogShown = true
                showServerDialog()
            }
        }

        override fun onPageFinished(view: WebView?, url: String?) {
            dialogShown = false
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
        if (::webView.isInitialized) webView.onPause()
        if (::adView.isInitialized) adView.pause()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        if (::webView.isInitialized) webView.onResume()
        if (::adView.isInitialized) adView.resume()
    }

    override fun onDestroy() {
        if (::adView.isInitialized) adView.destroy()
        if (::webView.isInitialized) webView.destroy()
        super.onDestroy()
    }

    companion object {
        private const val PREFS = "settings"
        private const val KEY_URL = "site_url"
    }
}

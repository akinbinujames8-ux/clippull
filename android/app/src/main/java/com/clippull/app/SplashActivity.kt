package com.clippull.app

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlin.math.roundToInt

/**
 * Lightweight branded splash: emerald forest gradient, animated logo mark,
 * VIDZORA wordmark and tagline. Finishes into MainActivity within a second.
 */
class SplashActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private var launched = false
    private val launchRunnable = Runnable { launchMain() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }

        val root = FrameLayout(this).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(0xFF0A3B27.toInt(), 0xFF07271C.toInt(), 0xFF04100B.toInt()),
            )
        }

        val glow = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                gradientType = GradientDrawable.RADIAL_GRADIENT
                colors = intArrayOf(0x5510B981, 0x2210B981, 0x0010B981)
                setGradientCenter(0.5f, 0.5f)
                gradientRadius = dp(170).toFloat()
            }
        }
        root.addView(
            glow,
            FrameLayout.LayoutParams(dp(340), dp(340), Gravity.CENTER),
        )

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }

        val logo = VidzoraLogoView(this, 108).apply {
            alpha = 0f
            scaleX = 0.86f
            scaleY = 0.86f
        }
        column.addView(logo)

        val wordmark = brandWordmark(38f, Color.WHITE, 0.2f).apply {
            gravity = Gravity.CENTER
            alpha = 0f
            translationY = dp(12).toFloat()
            setPadding(dp(6), dp(20), 0, 0)
        }
        column.addView(wordmark)

        val accentLine = View(this).apply {
            background = roundedDrawable(Brand.EMERALD, 4)
            alpha = 0f
        }
        column.addView(
            accentLine,
            LinearLayout.LayoutParams(dp(34), dp(3)).apply { topMargin = dp(12) },
        )

        val tagline = uiLabel(Brand.TAGLINE, 14f, Brand.MINT).apply {
            gravity = Gravity.CENTER
            letterSpacing = 0.05f
            alpha = 0f
            translationY = dp(10).toFloat()
            setPadding(0, dp(14), 0, 0)
        }
        column.addView(tagline)

        root.addView(
            column,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER,
            ),
        )

        val footnote = uiLabel("ON-DEVICE VIDEO DOWNLOADER", 10f, 0x99A7F3D0.toInt()).apply {
            letterSpacing = 0.16f
            gravity = Gravity.CENTER
            alpha = 0f
        }
        root.addView(
            footnote,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL,
            ).apply { bottomMargin = dp(42) },
        )

        setContentView(root)

        logo.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(560)
            .setInterpolator(DecelerateInterpolator())
            .start()
        wordmark.animate()
            .alpha(1f)
            .translationY(0f)
            .setStartDelay(110)
            .setDuration(460)
            .setInterpolator(DecelerateInterpolator())
            .start()
        accentLine.animate()
            .alpha(1f)
            .setStartDelay(260)
            .setDuration(380)
            .start()
        tagline.animate()
            .alpha(1f)
            .translationY(0f)
            .setStartDelay(240)
            .setDuration(460)
            .setInterpolator(DecelerateInterpolator())
            .start()
        footnote.animate()
            .alpha(1f)
            .setStartDelay(480)
            .setDuration(420)
            .start()

        handler.postDelayed(launchRunnable, 1080L)
    }

    private fun launchMain() {
        if (launched || isFinishing || isDestroyed) return
        launched = true
        startActivity(Intent(this, MainActivity::class.java))
        @Suppress("DEPRECATION")
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
        finish()
    }

    override fun onDestroy() {
        handler.removeCallbacks(launchRunnable)
        super.onDestroy()
    }
}

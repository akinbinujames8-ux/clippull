package com.clippull.app

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/**
 * VIDZORA Pro page. Purchases and restores are handled entirely by the real
 * Google Play Billing client in [ProManager]; the UI never fakes a successful
 * payment and never invents a price when Google Play has none.
 */
class ProActivity : Activity() {
    private lateinit var palette: Palette
    private lateinit var root: LinearLayout
    private lateinit var priceNote: TextView
    private lateinit var unlockButton: Button
    private lateinit var restoreButton: Button
    private lateinit var activeCard: LinearLayout
    private lateinit var purchaseCard: LinearLayout
    private lateinit var reasonView: TextView
    private lateinit var statusView: TextView

    private var priceLabel: String? = null
    private var priceError: String? = null
    private var priceRequested = false
    private var busy = false
    private var reason = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        palette = AppTheme.palette(this)
        AppTheme.applyWindow(this, palette)
        ProManager.init(applicationContext)
        reason = intent?.getStringExtra(EXTRA_REASON).orEmpty()
        buildUi()
        setContentView(root)
        AppTheme.applyInsets(root)
    }

    override fun onResume() {
        super.onResume()
        renderState()
        if (!ProManager.isPro(this) && !priceRequested) {
            priceRequested = true
            loadPrice()
        }
    }

    private fun buildUi() {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(palette.bg)
        }
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(28))
        }

        // Header
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(
            iconButton(R.drawable.ic_arrow_back, palette, backgroundTint = palette.panel, content = "Back").apply {
                setOnClickListener { finish() }
            },
        )
        header.addView(
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), 0, 0, 0)
                addView(uiLabel("VIDZORA Pro", 25f, palette.text, bold = true))
                addView(
                    uiLabel("More freedom. Fewer limits.", 12f, palette.muted).apply {
                        setPadding(0, dp(3), 0, 0)
                    },
                )
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )
        content.addView(header)

        // Hero
        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = brandGradient(26)
            setPadding(dp(18), dp(20), dp(18), dp(20))
        }
        hero.addView(
            LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(
                    iconView(R.drawable.ic_pro, 26, Color.WHITE).apply {
                        background = roundedDrawable(0x33FFFFFF, 16)
                        setPadding(dp(11), dp(11), dp(11), dp(11))
                        layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
                    },
                )
                addView(
                    LinearLayout(this@ProActivity).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(dp(13), 0, 0, 0)
                        addView(uiLabel("VIDZORA Pro", 22f, Color.WHITE, bold = true))
                        addView(
                            uiLabel("Your videos. Your world. Unlimited.", 12.5f, Brand.MINT).apply {
                                setPadding(0, dp(3), 0, 0)
                            },
                        )
                    },
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
                )
            },
        )
        reasonView = uiLabel(reason, 13f, 0xE6FFFFFF.toInt()).apply {
            setPadding(0, dp(14), 0, 0)
            setLineSpacing(dp(2).toFloat(), 1f)
            visibility = if (reason.isBlank()) View.GONE else View.VISIBLE
        }
        hero.addView(reasonView)
        content.addView(hero, topParams(20))

        // Benefits
        content.addView(sectionTitle("Everything in Pro"), topParams(24))
        val benefits = card()
        listOf(
            Triple(R.drawable.ic_close, "Ad-free experience", "No banners, interstitials, app-open or rewarded ads."),
            Triple(R.drawable.ic_play_circle, "HD & 4K unlocked", "Download high-resolution video without watching an ad."),
            Triple(R.drawable.ic_library, "Batch downloads", "Fetch and queue up to 25 links at once."),
            Triple(R.drawable.ic_check, "Every free feature", "Player, trimmer, subtitles, library and storage tools."),
            Triple(R.drawable.ic_privacy, "Same on-device privacy", "Your links and files never leave your phone."),
        ).forEachIndexed { index, (icon, title, subtitle) ->
            benefits.addView(benefitRow(icon, title, subtitle))
            if (index < 4) benefits.addView(divider())
        }
        content.addView(benefits, topParams(10))

        // Comparison
        content.addView(sectionTitle("Free vs Pro"), topParams(24))
        val compare = card()
        compare.addView(comparisonHeader())
        listOf(
            Triple("Ads", "Banner & full-screen", "None"),
            Triple("HD & 4K", "Rewarded ad per download", "Unlocked"),
            Triple("Batch links", "Single link", "Up to 25"),
            Triple("Built-in player", "Included", "Included"),
            Triple("Trimmer & subtitles", "Included", "Included"),
            Triple("On-device downloads", "Included", "Included"),
            Triple("Automatic updates", "Included", "Included"),
        ).forEachIndexed { index, row ->
            compare.addView(comparisonRow(row.first, row.second, row.third, highlight = index < 3))
            if (index < 6) compare.addView(divider())
        }
        content.addView(compare, topParams(10))

        // Active state card (Pro users)
        activeCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedDrawable(palette.selectedBg, 22, palette.accent)
            setPadding(dp(18), dp(18), dp(18), dp(18))
            visibility = View.GONE
        }
        activeCard.addView(
            LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(iconView(R.drawable.ic_check_circle, 26, palette.accent))
                addView(
                    uiLabel("Pro is active on this device", 17f, palette.text, bold = true).apply {
                        setPadding(dp(10), 0, 0, 0)
                    },
                )
            },
        )
        activeCard.addView(
            uiLabel(
                "Thank you for supporting VIDZORA. Ads are removed, HD/4K formats are unlocked " +
                    "and batch downloads are enabled for this Google account.",
                13f,
                palette.muted,
            ).apply {
                setPadding(0, dp(9), 0, 0)
                setLineSpacing(dp(2).toFloat(), 1f)
            },
        )
        content.addView(activeCard, topParams(22))

        // Purchase card (free users)
        purchaseCard = card().apply {
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }
        purchaseCard.addView(uiLabel("Get VIDZORA Pro", 18f, palette.text, bold = true))
        purchaseCard.addView(
            uiLabel("One-time purchase on this Google account. No subscription.", 12.5f, palette.muted).apply {
                setPadding(0, dp(4), 0, 0)
            },
        )
        unlockButton = uiButton("Unlock VIDZORA Pro", palette, primary = true).apply {
            textSize = 15f
            minHeight = dp(52)
            minimumHeight = dp(52)
            setOnClickListener { startPurchase() }
        }
        purchaseCard.addView(
            unlockButton,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(16)
            },
        )
        priceNote = uiLabel("Checking price with Google Play…", 12f, palette.muted).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(9), 0, 0)
        }
        purchaseCard.addView(priceNote)
        restoreButton = uiButton("Restore purchases", palette, primary = false).apply {
            textSize = 13.5f
            minHeight = dp(44)
            minimumHeight = dp(44)
            setOnClickListener { restorePurchase() }
        }
        purchaseCard.addView(
            restoreButton,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(10)
            },
        )
        statusView = uiLabel("", 12.5f, palette.accent, bold = true).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(10), 0, 0)
            visibility = View.GONE
        }
        purchaseCard.addView(statusView)
        content.addView(purchaseCard, topParams(16))

        // Fine print
        content.addView(
            uiLabel(
                "Purchases and restores are processed securely by Google Play Billing. " +
                    "The price shown is set by Google Play for your country and shown before you confirm payment. " +
                    "For refunds, payment methods and billing help, use Google Play. See Terms of use and Privacy policy in Settings.",
                11.5f,
                palette.muted,
            ).apply {
                setPadding(dp(4), dp(18), dp(4), 0)
                setLineSpacing(dp(2).toFloat(), 1f)
            },
        )

        scroll.addView(
            content,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
        )
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
    }

    private fun topParams(topDp: Int): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { topMargin = dp(topDp) }

    private fun sectionTitle(text: String): TextView =
        uiLabel(text, 13f, palette.muted, bold = true).apply {
            letterSpacing = 0.08f
            setPadding(dp(4), 0, 0, 0)
        }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = roundedDrawable(palette.panel, 20, palette.line)
        setPadding(dp(14), dp(6), dp(14), dp(6))
    }

    private fun divider(): View = View(this).apply {
        setBackgroundColor(palette.line)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1))
    }

    private fun benefitRow(iconRes: Int, title: String, subtitle: String): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(2), dp(12), dp(2), dp(12))
        }
        row.addView(
            iconView(iconRes, 18, palette.accent).apply {
                background = roundedDrawable(palette.panelAlt, 12)
                setPadding(dp(9), dp(9), dp(9), dp(9))
                layoutParams = LinearLayout.LayoutParams(dp(36), dp(36))
            },
        )
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, 0, 0)
            addView(uiLabel(title, 14.5f, palette.text, bold = true))
            addView(
                uiLabel(subtitle, 11.5f, palette.muted).apply {
                    setPadding(0, dp(2), 0, 0)
                },
            )
        }
        row.addView(column, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        return row
    }

    private fun comparisonHeader(): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(2), dp(12), dp(2), dp(10))
        }
        row.addView(
            uiLabel("Feature", 11.5f, palette.muted, bold = true),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.1f),
        )
        row.addView(
            uiLabel("Free", 11.5f, palette.muted, bold = true).apply { gravity = Gravity.CENTER },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )
        row.addView(
            uiLabel("Pro", 11.5f, palette.accent, bold = true).apply { gravity = Gravity.CENTER },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.9f),
        )
        return row
    }

    private fun comparisonRow(feature: String, free: String, pro: String, highlight: Boolean): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(2), dp(11), dp(2), dp(11))
        }
        row.addView(
            uiLabel(feature, 13f, palette.text, bold = true).apply { maxLines = 2 },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.1f),
        )
        row.addView(
            uiLabel(free, 11.5f, palette.muted).apply {
                gravity = Gravity.CENTER
                maxLines = 2
                setPadding(dp(4), 0, dp(4), 0)
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )
        val proChip = TextView(this).apply {
            text = pro
            textSize = 11.5f
            gravity = Gravity.CENTER
            includeFontPadding = false
            maxLines = 2
            setTextColor(if (highlight) palette.accent else palette.text)
            typeface = android.graphics.Typeface.create(
                "sans-serif-medium",
                if (highlight) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL,
            )
            background = if (highlight) roundedDrawable(palette.selectedBg, 10, palette.accent) else null
            setPadding(dp(6), dp(5), dp(6), dp(5))
        }
        row.addView(
            proChip,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.9f),
        )
        return row
    }

    private fun loadPrice() {
        ProManager.loadPrice { price, error ->
            priceLabel = price
            priceError = error
            renderState()
        }
    }

    private fun renderState() {
        val pro = ProManager.isPro(this)
        activeCard.visibility = if (pro) View.VISIBLE else View.GONE
        purchaseCard.visibility = if (pro) View.GONE else View.VISIBLE
        if (pro) return

        val price = priceLabel
        unlockButton.text = if (!price.isNullOrBlank()) "Unlock VIDZORA Pro · $price" else "Unlock VIDZORA Pro"
        priceNote.text = when {
            busy -> "Opening Google Play…"
            !price.isNullOrBlank() -> "One-time price shown by Google Play."
            priceError != null -> priceError
            else -> "Checking price with Google Play…"
        }
        priceNote.setTextColor(if (priceError != null && price == null && !busy) palette.muted else palette.muted)
        unlockButton.isEnabled = !busy
        unlockButton.alpha = if (busy) 0.6f else 1f
        restoreButton.isEnabled = !busy
    }

    private fun startPurchase() {
        if (busy) return
        if (ProManager.isPro(this)) {
            renderState()
            return
        }
        busy = true
        renderState()
        ProManager.purchase(this) { success, message ->
            if (isFinishing || isDestroyed) return@purchase
            busy = false
            renderState()
            if (success) {
                renderState()
                AlertDialog.Builder(this)
                    .setTitle("VIDZORA Pro unlocked")
                    .setMessage(message)
                    .setPositiveButton("Continue", null)
                    .show()
            } else {
                AlertDialog.Builder(this)
                    .setTitle("Couldn't unlock Pro")
                    .setMessage(message)
                    .setPositiveButton("OK", null)
                    .show()
            }
        }
    }

    private fun restorePurchase() {
        if (busy) return
        busy = true
        renderState()
        ProManager.restore(this) { success, message ->
            if (isFinishing || isDestroyed) return@restore
            busy = false
            renderState()
            AlertDialog.Builder(this)
                .setTitle(if (success) "Pro restored" else "Restore purchases")
                .setMessage(message)
                .setPositiveButton("OK", null)
                .show()
        }
    }

    companion object {
        const val EXTRA_REASON = "reason"
    }
}

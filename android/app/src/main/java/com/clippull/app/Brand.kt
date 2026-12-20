package com.clippull.app

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Brand {
    const val NAME = "VIDZORA"
    const val TAGLINE = "Your videos. Your world."
    const val REPO_URL = "https://github.com/akinbinujames8-ux/clippull"
    const val ISSUES_URL = "$REPO_URL/issues/new"
    const val PLAY_STORE_URL = "https://play.google.com/store/apps/details?id=com.clippull.app"

    val heroColors = intArrayOf(0xFF063D2A.toInt(), 0xFF0B8F5A.toInt(), 0xFF10B981.toInt())
    const val MINT = 0xFFA7F3D0.toInt()
    const val EMERALD = 0xFF10B981.toInt()
    const val FOREST = 0xFF063D2A.toInt()
}

fun Context.brandGradient(radiusDp: Int = 22): GradientDrawable = GradientDrawable(
    GradientDrawable.Orientation.TL_BR,
    Brand.heroColors,
).apply {
    cornerRadius = dp(radiusDp).toFloat()
}

fun Context.brandCard(
    palette: Palette,
    radiusDp: Int = 20,
    color: Int = palette.panel,
    stroke: Int? = palette.line,
): GradientDrawable = roundedDrawable(color, radiusDp, stroke)

fun Context.iconView(resId: Int, sizeDp: Int, tint: Int): ImageView =
    ImageView(this).apply {
        setImageResource(resId)
        imageTintList = ColorStateList.valueOf(tint)
        scaleType = ImageView.ScaleType.CENTER_INSIDE
        layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
    }

fun Context.iconButton(
    resId: Int,
    palette: Palette,
    tint: Int = palette.text,
    backgroundTint: Int = palette.panelAlt,
    sizeDp: Int = 42,
    content: String? = null,
): ImageView =
    ImageView(this).apply {
        setImageResource(resId)
        imageTintList = ColorStateList.valueOf(tint)
        scaleType = ImageView.ScaleType.CENTER_INSIDE
        background = roundedDrawable(backgroundTint, 14)
        setPadding(dp(10), dp(10), dp(10), dp(10))
        isClickable = true
        isFocusable = true
        contentDescription = content
        layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
    }

fun Context.brandWordmark(sizeSp: Float = 22f, color: Int, spacing: Float = 0.14f): TextView =
    TextView(this).apply {
        text = Brand.NAME
        textSize = sizeSp
        setTextColor(color)
        includeFontPadding = false
        letterSpacing = spacing
        typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
    }

fun Context.sectionHeader(
    title: String,
    palette: Palette,
    action: String? = null,
    onAction: (() -> Unit)? = null,
): LinearLayout {
    val row = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    row.addView(
        uiLabel(title, 17f, palette.text, bold = true),
        LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
    )
    if (!action.isNullOrBlank()) {
        val actionView = uiLabel(action, 12f, palette.accent, bold = true).apply {
            setPadding(dp(10), dp(6), 0, dp(6))
            isClickable = onAction != null
            isFocusable = onAction != null
            setOnClickListener { onAction?.invoke() }
        }
        row.addView(actionView)
    }
    return row
}

fun Context.statTile(value: String, caption: String, palette: Palette): LinearLayout =
    LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        background = roundedDrawable(palette.panelAlt, 16)
        setPadding(dp(8), dp(13), dp(8), dp(12))
        addView(uiLabel(value, 20f, palette.text, bold = true))
        addView(
            uiLabel(caption, 10f, palette.muted).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(3), 0, 0)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            },
        )
    }

fun Context.chipView(text: String, palette: Palette, selected: Boolean = false): TextView =
    TextView(this).apply {
        this.text = text
        textSize = 12f
        setTextColor(if (selected) palette.accent else palette.muted)
        typeface = Typeface.create("sans-serif-medium", if (selected) Typeface.BOLD else Typeface.NORMAL)
        background = if (selected) {
            roundedDrawable(palette.selectedBg, 20, palette.accent)
        } else {
            roundedDrawable(palette.panelAlt, 20, palette.line)
        }
        setPadding(dp(12), dp(7), dp(12), dp(7))
        isClickable = true
        isFocusable = true
    }

fun Context.statusChip(status: DownloadStatus, palette: Palette): TextView {
    val (label, color) = when (status) {
        DownloadStatus.QUEUED -> "Queued" to palette.muted
        DownloadStatus.DOWNLOADING -> "Downloading" to palette.accent
        DownloadStatus.MERGING -> "Finishing" to palette.accent
        DownloadStatus.PAUSED -> "Paused" to palette.muted
        DownloadStatus.COMPLETED -> "Completed" to palette.accent
        DownloadStatus.FAILED -> "Failed" to palette.danger
    }
    return TextView(this).apply {
        text = label
        textSize = 10f
        setTextColor(color)
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        background = roundedDrawable(
            if (status == DownloadStatus.FAILED) 0x1FFFA0A0 else palette.selectedBg,
            20,
        )
        setPadding(dp(9), dp(4), dp(9), dp(4))
        includeFontPadding = false
    }
}

fun Context.emptyBlock(iconRes: Int, title: String, body: String, palette: Palette): LinearLayout =
    LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(dp(18), dp(34), dp(18), dp(30))
        addView(
            iconView(iconRes, 38, palette.accent).apply {
                background = roundedDrawable(palette.selectedBg, 24)
                setPadding(dp(12), dp(12), dp(12), dp(12))
                layoutParams = LinearLayout.LayoutParams(dp(62), dp(62))
            },
        )
        addView(
            uiLabel(title, 17f, palette.text, bold = true).apply {
                setPadding(0, dp(14), 0, 0)
                gravity = Gravity.CENTER
            },
        )
        addView(
            uiLabel(body, 13f, palette.muted).apply {
                gravity = Gravity.CENTER
                setPadding(dp(8), dp(7), dp(8), 0)
                setLineSpacing(dp(2).toFloat(), 1f)
            },
        )
    }


/**
 * Minimal lightweight wrapping layout for platform chips. Avoids pulling in a
 * Flexbox dependency while keeping the home screen tidy on narrow phones.
 */
class FlowLayout(context: Context, private val gapDp: Int = 8) : ViewGroup(context) {
    private val gapPx: Int = context.dp(gapDp)

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val widthSize = MeasureSpec.getSize(widthMeasureSpec)
        val available = (widthSize - paddingLeft - paddingRight).coerceAtLeast(0)
        val childSpec = MeasureSpec.makeMeasureSpec(available, MeasureSpec.AT_MOST)
        var lineWidth = 0
        var lineHeight = 0
        var totalHeight = 0
        for (index in 0 until childCount) {
            val child = getChildAt(index)
            if (child.visibility == GONE) continue
            child.measure(childSpec, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
            val childWidth = child.measuredWidth
            val childHeight = child.measuredHeight
            if (lineWidth > 0 && lineWidth + gapPx + childWidth > available) {
                totalHeight += lineHeight + gapPx
                lineWidth = 0
                lineHeight = 0
            }
            if (lineWidth > 0) lineWidth += gapPx
            lineWidth += childWidth
            lineHeight = maxOf(lineHeight, childHeight)
        }
        totalHeight += lineHeight
        val measuredHeight = totalHeight + paddingTop + paddingBottom
        setMeasuredDimension(
            resolveSize(widthSize, widthMeasureSpec),
            resolveSize(measuredHeight, heightMeasureSpec),
        )
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        val available = (right - left - paddingLeft - paddingRight).coerceAtLeast(0)
        var x = paddingLeft
        var y = paddingTop
        var lineHeight = 0
        for (index in 0 until childCount) {
            val child = getChildAt(index)
            if (child.visibility == GONE) continue
            val childWidth = child.measuredWidth
            val childHeight = child.measuredHeight
            if (x > paddingLeft && x + childWidth > paddingLeft + available) {
                x = paddingLeft
                y += lineHeight + gapPx
                lineHeight = 0
            }
            child.layout(x, y, x + childWidth, y + childHeight)
            x += childWidth + gapPx
            lineHeight = maxOf(lineHeight, childHeight)
        }
    }
}

fun Context.platformChip(name: String, palette: Palette, onClick: () -> Unit): TextView =
    chipView(name, palette).apply {
        setTextColor(palette.text)
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        background = roundedDrawable(palette.panel, 20, palette.line)
        setPadding(dp(13), dp(8), dp(13), dp(8))
        setOnClickListener { onClick() }
    }

enum class NavTab(val label: String, val iconRes: Int) {
    HOME("Home", R.drawable.ic_nav_home),
    DOWNLOADS("Downloads", R.drawable.ic_nav_downloads),
    HISTORY("History", R.drawable.ic_nav_history),
    SETTINGS("Settings", R.drawable.ic_nav_settings),
}

fun Activity.openTab(tab: NavTab) {
    val target = when (tab) {
        NavTab.HOME -> MainActivity::class.java
        NavTab.DOWNLOADS -> DownloadsActivity::class.java
        NavTab.HISTORY -> HistoryActivity::class.java
        NavTab.SETTINGS -> SettingsActivity::class.java
    }
    if (this::class.java == target) return
    val intent = Intent(this, target)
    if (tab == NavTab.HOME) {
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    } else {
        intent.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
    }
    startActivity(intent)
    if (this !is MainActivity) finish()
    @Suppress("DEPRECATION")
    overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
}

fun Context.bottomNav(selected: NavTab, palette: Palette): LinearLayout {
    val wrapper = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = roundedDrawable(palette.panel, 0)
    }
    wrapper.addView(
        View(this).apply { setBackgroundColor(palette.line) },
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)),
    )
    val row = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(8), dp(7), dp(8), dp(7))
    }
    NavTab.entries.forEach { tab ->
        val active = tab == selected
        val item = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(0, dp(2), 0, dp(2))
            isClickable = true
            isFocusable = true
            contentDescription = tab.label
            setOnClickListener {
                if (!active) (context as? Activity)?.openTab(tab)
            }
        }
        val iconHolder = FrameLayout(this).apply {
            background = if (active) roundedDrawable(palette.selectedBg, 14) else null
            setPadding(dp(8), dp(5), dp(8), dp(5))
        }
        iconHolder.addView(
            iconView(tab.iconRes, 21, if (active) palette.accent else palette.muted),
            FrameLayout.LayoutParams(dp(21), dp(21), Gravity.CENTER),
        )
        item.addView(iconHolder)
        item.addView(
            uiLabel(tab.label, 10f, if (active) palette.accent else palette.muted, bold = active).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(3), 0, 0)
            },
        )
        row.addView(item, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
    }
    wrapper.addView(row)
    return wrapper
}

fun Context.openPro(reason: String? = null) {
    startActivity(
        Intent(this, ProActivity::class.java).apply {
            if (!reason.isNullOrBlank()) putExtra(ProActivity.EXTRA_REASON, reason)
        },
    )
}

fun Context.openStorage() {
    startActivity(Intent(this, StorageActivity::class.java))
}

fun Context.openLibrary() {
    startActivity(Intent(this, GalleryActivity::class.java))
}

fun formatShortDate(millis: Long): String =
    if (millis <= 0L) "" else SimpleDateFormat("MMM d, HH:mm", Locale.US).format(Date(millis))

fun formatDay(millis: Long): String {
    if (millis <= 0L) return ""
    val now = System.currentTimeMillis()
    val day = 24 * 60 * 60 * 1000L
    return when {
        millis >= now - day -> "Today"
        millis >= now - 2 * day -> "Yesterday"
        else -> SimpleDateFormat("MMM d, yyyy", Locale.US).format(Date(millis))
    }
}

/**
 * VIDZORA mark: an emerald gradient tile with a play symbol and video-frame
 * brackets. Drawn in code so the same mark scales from 24 dp to the splash.
 */
class VidzoraLogoView(context: Context, private val sizeDp: Int = 40) : View(context) {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val triangle = Path()
    private val bracket = Path()

    init {
        layoutParams = LinearLayout.LayoutParams(context.dp(sizeDp), context.dp(sizeDp))
        contentDescription = "VIDZORA logo"
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val size = context.dp(sizeDp)
        setMeasuredDimension(size, size)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val s = minOf(width, height).toFloat()
        if (s <= 0f) return
        val inset = s * 0.035f
        val rect = RectF(inset, inset, s - inset, s - inset)
        fill.shader = LinearGradient(
            rect.left,
            rect.top,
            rect.right,
            rect.bottom,
            Brand.heroColors,
            null,
            Shader.TileMode.CLAMP,
        )
        canvas.drawRoundRect(rect, s * 0.28f, s * 0.28f, fill)
        fill.shader = null

        stroke.color = 0x33FFFFFF
        stroke.strokeWidth = s * 0.018f
        canvas.drawRoundRect(rect, s * 0.28f, s * 0.28f, stroke)

        stroke.color = Brand.MINT
        stroke.strokeWidth = s * 0.048f
        bracket.reset()
        bracket.moveTo(s * 0.285f, s * 0.415f)
        bracket.lineTo(s * 0.285f, s * 0.285f)
        bracket.lineTo(s * 0.415f, s * 0.285f)
        bracket.moveTo(s * 0.715f, s * 0.585f)
        bracket.lineTo(s * 0.715f, s * 0.715f)
        bracket.lineTo(s * 0.585f, s * 0.715f)
        canvas.drawPath(bracket, stroke)

        fill.color = Color.WHITE
        triangle.reset()
        triangle.moveTo(s * 0.425f, s * 0.335f)
        triangle.lineTo(s * 0.705f, s * 0.5f)
        triangle.lineTo(s * 0.425f, s * 0.665f)
        triangle.close()
        canvas.drawPath(triangle, fill)

        fill.color = Brand.MINT
        canvas.drawCircle(s * 0.715f, s * 0.285f, s * 0.036f, fill)
    }
}

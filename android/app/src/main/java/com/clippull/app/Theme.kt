package com.clippull.app

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

object PrefsKeys {
    const val FILE = "settings"
    const val THEME = "theme_mode"
    const val SAVE_TREE_URI = "save_tree_uri"
    const val SAVE_FOLDER_NAME = "save_folder_name"
    const val SUBTITLES_ENABLED = "subtitles_enabled"
    const val ONBOARDING_SEEN = "onboarding_seen"
    const val HD_BONUS_UNLOCKS = "hd_bonus_unlocks"
    const val POST_NOTIFICATIONS_ASKED = "post_notifications_asked"
}

fun Context.appPrefs(): SharedPreferences = getSharedPreferences(PrefsKeys.FILE, Context.MODE_PRIVATE)

enum class ThemeMode(val key: String, val label: String) {
    DARK("dark", "Dark"),
    LIGHT("light", "Light"),
    AMOLED("amoled", "AMOLED black");

    companion object {
        fun from(context: Context): ThemeMode {
            val key = context.appPrefs().getString(PrefsKeys.THEME, DARK.key)
            return entries.firstOrNull { it.key == key } ?: DARK
        }
    }
}

data class Palette(
    val mode: ThemeMode,
    val bg: Int,
    val panel: Int,
    val panelAlt: Int,
    val line: Int,
    val text: Int,
    val muted: Int,
    val accent: Int,
    val accentInk: Int,
    val danger: Int,
    val selectedBg: Int,
    val track: Int,
    val isLight: Boolean,
    val dialogTheme: Int,
)

object AppTheme {
    fun palette(mode: ThemeMode): Palette = when (mode) {
        ThemeMode.DARK -> Palette(
            mode = mode,
            bg = 0xFF08090C.toInt(),
            panel = 0xFF12141A.toInt(),
            panelAlt = 0xFF1A1D24.toInt(),
            line = 0x18FFFFFF,
            text = 0xFFF2F4F0.toInt(),
            muted = 0xFF8B918A.toInt(),
            accent = 0xFFB6FF4D.toInt(),
            accentInk = 0xFF101405.toInt(),
            danger = 0xFFFF7A6B.toInt(),
            selectedBg = 0x1FB6FF4D,
            track = 0x33FFFFFF,
            isLight = false,
            dialogTheme = android.R.style.Theme_DeviceDefault_Dialog_Alert,
        )
        ThemeMode.LIGHT -> Palette(
            mode = mode,
            bg = 0xFFF4F6F0.toInt(),
            panel = 0xFFFFFFFF.toInt(),
            panelAlt = 0xFFEDF1E6.toInt(),
            line = 0x1A000000,
            text = 0xFF12160D.toInt(),
            muted = 0xFF5F6858.toInt(),
            accent = 0xFF3E7B00.toInt(),
            accentInk = 0xFFFFFFFF.toInt(),
            danger = 0xFFB3261E.toInt(),
            selectedBg = 0x1F3E7B00,
            track = 0x22000000,
            isLight = true,
            dialogTheme = android.R.style.Theme_DeviceDefault_Light_Dialog_Alert,
        )
        ThemeMode.AMOLED -> Palette(
            mode = mode,
            bg = 0xFF000000.toInt(),
            panel = 0xFF070809.toInt(),
            panelAlt = 0xFF101210.toInt(),
            line = 0x22FFFFFF,
            text = 0xFFF2F4F0.toInt(),
            muted = 0xFF8B918A.toInt(),
            accent = 0xFFB6FF4D.toInt(),
            accentInk = 0xFF101405.toInt(),
            danger = 0xFFFF7A6B.toInt(),
            selectedBg = 0x1FB6FF4D,
            track = 0x33FFFFFF,
            isLight = false,
            dialogTheme = android.R.style.Theme_DeviceDefault_Dialog_Alert,
        )
    }

    @Suppress("DEPRECATION")
    fun applyWindow(activity: Activity, palette: Palette) {
        activity.window.statusBarColor = palette.bg
        activity.window.navigationBarColor = palette.bg
        val flags = if (palette.isLight) {
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        } else {
            0
        }
        activity.window.decorView.systemUiVisibility = flags
    }
}

fun Context.dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

fun Context.roundedDrawable(color: Int, radiusDp: Int, strokeColor: Int? = null): GradientDrawable =
    GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        setColor(color)
        cornerRadius = dp(radiusDp).toFloat()
        if (strokeColor != null) setStroke(dp(1), strokeColor)
    }

fun Context.uiLabel(text: String, sizeSp: Float, color: Int, bold: Boolean = false): TextView =
    TextView(this).apply {
        this.text = text
        textSize = sizeSp
        setTextColor(color)
        if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
    }

fun Context.uiButton(text: String, palette: Palette, primary: Boolean): Button =
    Button(this).apply {
        this.text = text
        isAllCaps = false
        textSize = 14f
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setTextColor(if (primary) palette.accentInk else palette.text)
        background = if (primary) {
            roundedDrawable(palette.accent, 12)
        } else {
            roundedDrawable(palette.panel, 12, palette.line)
        }
        stateListAnimator = null
        minHeight = dp(42)
        minimumHeight = dp(42)
        minWidth = 0
        minimumWidth = 0
        setPadding(dp(12), 0, dp(12), 0)
    }

fun Context.rowParams(width: Int, height: Int, topMarginDp: Int = 0): LinearLayout.LayoutParams =
    LinearLayout.LayoutParams(width, height).apply { topMargin = dp(topMarginDp) }

fun Context.weightedParams(weight: Float, rightMarginDp: Int = 0): LinearLayout.LayoutParams =
    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight).apply {
        rightMargin = dp(rightMarginDp)
    }

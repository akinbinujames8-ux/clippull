package com.clippull.app

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

object PrefsKeys {
    const val FILE = "settings"
    const val THEME = "theme_mode"
    const val SAVE_TREE_URI = "save_tree_uri"
    const val SAVE_FOLDER_NAME = "save_folder_name"
    const val SUBTITLES_ENABLED = "subtitles_enabled"
    const val ONBOARDING_SEEN = "onboarding_seen"
    const val HD_BONUS_UNLOCKS = "hd_bonus_unlocks"
    const val POST_NOTIFICATIONS_ASKED = "post_notifications_asked"
    const val DEFAULT_QUALITY = "default_quality"
    const val WIFI_ONLY = "wifi_only"
    const val NOTIFICATIONS = "notifications_enabled"
}

fun Context.appPrefs(): SharedPreferences = getSharedPreferences(PrefsKeys.FILE, Context.MODE_PRIVATE)

enum class ThemeMode(val key: String, val label: String) {
    SYSTEM("system", "System"),
    LIGHT("light", "Light"),
    DARK("dark", "Dark");

    companion object {
        fun from(context: Context): ThemeMode {
            val key = context.appPrefs().getString(PrefsKeys.THEME, SYSTEM.key)
            return when (key) {
                "light" -> LIGHT
                "dark", "amoled" -> DARK
                else -> SYSTEM
            }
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
    private fun isSystemDark(context: Context): Boolean =
        (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES

    fun palette(context: Context): Palette {
        val chosen = ThemeMode.from(context)
        val effective = when (chosen) {
            ThemeMode.SYSTEM -> if (isSystemDark(context)) ThemeMode.DARK else ThemeMode.LIGHT
            else -> chosen
        }
        return paletteFor(effective)
    }

    private fun paletteFor(mode: ThemeMode): Palette = when (mode) {
        ThemeMode.LIGHT -> Palette(
            mode = ThemeMode.LIGHT,
            bg = 0xFFF4F9F6.toInt(),
            panel = 0xFFFFFFFF.toInt(),
            panelAlt = 0xFFEAF3EE.toInt(),
            line = 0x1A0B1F16,
            text = 0xFF0B1F16.toInt(),
            muted = 0xFF5C7266.toInt(),
            accent = 0xFF0B8F5A.toInt(),
            accentInk = 0xFFFFFFFF.toInt(),
            danger = 0xFFB3261E.toInt(),
            selectedBg = 0x1F0B8F5A,
            track = 0x22000000,
            isLight = true,
            dialogTheme = android.R.style.Theme_DeviceDefault_Light_Dialog_Alert,
        )
        else -> Palette(
            mode = ThemeMode.DARK,
            bg = 0xFF07110D.toInt(),
            panel = 0xFF0E1B15.toInt(),
            panelAlt = 0xFF14251D.toInt(),
            line = 0x22FFFFFF,
            text = 0xFFF3F8F4.toInt(),
            muted = 0xFF93A89C.toInt(),
            accent = 0xFF3DDC97.toInt(),
            accentInk = 0xFF04140C.toInt(),
            danger = 0xFFFF7A7A.toInt(),
            selectedBg = 0x263DDC97,
            track = 0x33FFFFFF,
            isLight = false,
            dialogTheme = android.R.style.Theme_DeviceDefault_Dialog_Alert,
        )
    }

    fun applyWindow(activity: Activity, palette: Palette) {
        val window = activity.window
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.isAppearanceLightStatusBars = palette.isLight
        controller.isAppearanceLightNavigationBars = palette.isLight
    }

    /**
     * Android 15 draws apps edge-to-edge. Apply the system-bar insets to the
     * root so content never hides behind the status or navigation bars.
     */
    fun applyInsets(root: View) {
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(0, bars.top, 0, bars.bottom)
            insets
        }
        ViewCompat.requestApplyInsets(root)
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
        includeFontPadding = false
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
            roundedDrawable(palette.accent, 14)
        } else {
            roundedDrawable(palette.panel, 14, palette.line)
        }
        stateListAnimator = null
        minHeight = dp(46)
        minimumHeight = dp(46)
        minWidth = 0
        minimumWidth = 0
        setPadding(dp(14), 0, dp(14), 0)
    }

fun Context.rowParams(width: Int, height: Int, topMarginDp: Int = 0): LinearLayout.LayoutParams =
    LinearLayout.LayoutParams(width, height).apply { topMargin = dp(topMarginDp) }

fun Context.weightedParams(weight: Float, rightMarginDp: Int = 0): LinearLayout.LayoutParams =
    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight).apply {
        rightMargin = dp(rightMarginDp)
    }

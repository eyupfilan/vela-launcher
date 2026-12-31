package com.eyupfilan.velalauncher.ui

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Color
import android.os.Build
import androidx.core.graphics.ColorUtils
import com.eyupfilan.velalauncher.data.AccentMode

data class VelaPalette(
    val accent: Int,
    val accentSoft: Int,
    val glassFill: Int,
    val glassFillStrong: Int,
    val glassStroke: Int,
    val scrimTop: Int,
    val scrimBottom: Int,
    val overlayBackdrop: Int,
    val textPrimary: Int,
    val textSecondary: Int,
    val textTertiary: Int,
    val isLightWallpaper: Boolean
)

/**
 * Extracts a harmonious Material You-style palette from the real system wallpaper
 * (API 27+ WallpaperColors) with zero bitmap reading permissions needed.
 */
object ThemeEngine {

    fun resolve(context: Context, mode: AccentMode): VelaPalette {
        var wallpaperDark = true
        var autoAccent = Color.parseColor("#7BD5F5")

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            try {
                val wm = WallpaperManager.getInstance(context)
                val colors = wm.getWallpaperColors(WallpaperManager.FLAG_SYSTEM)
                if (colors != null) {
                    val primary = colors.primaryColor.toArgb()
                    val secondary = colors.secondaryColor?.toArgb()
                    val tertiary = colors.tertiaryColor?.toArgb()
                    val lum = ColorUtils.calculateLuminance(primary)
                    wallpaperDark = lum < 0.55

                    val candidate = tertiary ?: secondary ?: primary
                    autoAccent = boostVibrancyForDarkSurface(candidate)
                }
            } catch (_: Exception) {
                // Fallback gracefully on live wallpapers / restricted devices
            }
        }

        val accent = when (mode) {
            AccentMode.AUTO -> autoAccent
            AccentMode.ICE -> Color.parseColor("#7BD5F5")
            AccentMode.AMBER -> Color.parseColor("#FFC56B")
            AccentMode.EMERALD -> Color.parseColor("#6CE0B3")
            AccentMode.LAVENDER -> Color.parseColor("#B79CFF")
        }

        val accentSoft = ColorUtils.setAlphaComponent(accent, 52)
        val glassBase = if (wallpaperDark) Color.rgb(16, 22, 34) else Color.rgb(18, 22, 30)
        val glassFill = ColorUtils.setAlphaComponent(glassBase, if (wallpaperDark) 118 else 148)
        val glassFillStrong = ColorUtils.setAlphaComponent(glassBase, 198)
        val glassStroke = Color.argb(if (wallpaperDark) 58 else 76, 255, 255, 255)

        val scrimTop = Color.argb(if (wallpaperDark) 88 else 118, 4, 8, 16)
        val scrimBottom = Color.argb(if (wallpaperDark) 142 else 168, 4, 8, 16)
        val overlayBackdrop = Color.argb(176, 7, 11, 18)

        return VelaPalette(
            accent = accent,
            accentSoft = accentSoft,
            glassFill = glassFill,
            glassFillStrong = glassFillStrong,
            glassStroke = glassStroke,
            scrimTop = scrimTop,
            scrimBottom = scrimBottom,
            overlayBackdrop = overlayBackdrop,
            textPrimary = Color.WHITE,
            textSecondary = Color.argb(200, 255, 255, 255),
            textTertiary = Color.argb(132, 255, 255, 255),
            isLightWallpaper = !wallpaperDark
        )
    }

    private fun boostVibrancyForDarkSurface(color: Int): Int {
        val hsl = FloatArray(3)
        ColorUtils.colorToHSL(color, hsl)
        hsl[1] = hsl[1].coerceIn(0.45f, 0.88f)
        hsl[2] = hsl[2].coerceIn(0.64f, 0.78f)
        return ColorUtils.HSLToColor(hsl)
    }
}

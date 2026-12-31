package com.eyupfilan.velalauncher.data

import android.content.pm.LauncherApps
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Process
import android.util.LruCache
import kotlin.math.min

/**
 * Memory-bounded icon cache (hard 6 MB cap).
 * Uses clean Canvas clipPath + aspect-preserving scaling so AdaptiveIconDrawables
 * on One UI / MIUI / Pixel never stretch, clip, or distort.
 */
object IconCache {

    private const val MAX_CACHE_BYTES = 6 * 1024 * 1024

    private val cache = object : LruCache<String, Bitmap>(MAX_CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    fun get(componentKey: String): Bitmap? = cache.get(componentKey)

    fun loadSync(
        launcherApps: LauncherApps,
        app: AppInfo,
        densityDpi: Int,
        iconSizePx: Int
    ): Bitmap? {
        cache.get(app.componentKey)?.let { return it }
        val size = iconSizePx.coerceIn(72, 168)
        return try {
            val list = launcherApps.getActivityList(app.packageName, Process.myUserHandle())
            val info = list.firstOrNull { it.componentName.className == app.activityName }
                ?: list.firstOrNull()
                ?: return null
            val drawable = info.getIcon(densityDpi) ?: info.getBadgedIcon(densityDpi) ?: return null
            val bmp = renderCleanIcon(drawable, size)
            cache.put(app.componentKey, bmp)
            bmp
        } catch (_: Exception) {
            null
        }
    }

    private fun renderCleanIcon(drawable: Drawable, size: Int): Bitmap {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val rect = RectF(0f, 0f, size.toFloat(), size.toFloat())
        val radius = size * 0.27f
        val clipPath = Path().apply { addRoundRect(rect, radius, radius, Path.Direction.CW) }

        canvas.save()
        canvas.clipPath(clipPath)

        if (drawable is AdaptiveIconDrawable) {
            // Draw background & foreground with exact safe-zone padding so OEM icons stay crisp
            val bg = drawable.background
            val fg = drawable.foreground
            val extra = (size * 0.22f).toInt()
            if (bg != null) {
                bg.setBounds(-extra, -extra, size + extra, size + extra)
                bg.draw(canvas)
            } else {
                canvas.drawColor(Color.rgb(26, 32, 46))
            }
            if (fg != null) {
                fg.setBounds(-extra, -extra, size + extra, size + extra)
                fg.draw(canvas)
            }
        } else {
            val iw = drawable.intrinsicWidth.takeIf { it > 0 } ?: size
            val ih = drawable.intrinsicHeight.takeIf { it > 0 } ?: size
            val scale = min(size.toFloat() / iw, size.toFloat() / ih) * 0.90f
            val dw = (iw * scale).toInt()
            val dh = (ih * scale).toInt()
            val left = (size - dw) / 2
            val top = (size - dh) / 2
            drawable.setBounds(left, top, left + dw, top + dh)
            drawable.draw(canvas)
        }
        canvas.restore()

        // Delicate rim highlight so light & dark icons pop evenly on any wallpaper
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = (size * 0.016f).coerceAtLeast(1f)
            color = Color.argb(44, 255, 255, 255)
        }
        val inset = stroke.strokeWidth * 0.5f
        canvas.drawRoundRect(RectF(inset, inset, size - inset, size - inset), radius, radius, stroke)

        return out
    }

    fun removePackage(packageName: String) {
        val prefix = "$packageName/"
        for (k in cache.snapshot().keys) {
            if (k.startsWith(prefix)) cache.remove(k)
        }
    }

    fun trimToHalf() = cache.trimToSize(MAX_CACHE_BYTES / 2)
    fun clear() = cache.evictAll()
}

package com.eyupfilan.velalauncher.data

import android.content.pm.LauncherApps
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Process
import android.util.LruCache

/**
 * Memory-bounded icon cache that rasterizes every app icon exactly once into a compact
 * squircle-masked ARGB_8888 Bitmap. Total heap budget is strictly capped at 6 MB.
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
        val size = iconSizePx.coerceIn(64, 168)
        return try {
            val activityList = launcherApps.getActivityList(app.packageName, Process.myUserHandle())
            val info = activityList.firstOrNull { it.componentName.className == app.activityName }
                ?: activityList.firstOrNull()
                ?: return null
            val drawable = info.getBadgedIcon(densityDpi) ?: return null
            val bmp = renderSquircleIcon(drawable, size)
            cache.put(app.componentKey, bmp)
            bmp
        } catch (_: Exception) {
            null
        }
    }

    private fun renderSquircleIcon(drawable: Drawable, size: Int): Bitmap {
        val raw = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val rawCanvas = Canvas(raw)

        if (drawable is AdaptiveIconDrawable) {
            drawable.setBounds(0, 0, size, size)
            drawable.draw(rawCanvas)
        } else {
            val pad = (size * 0.04f).toInt()
            drawable.setBounds(pad, pad, size - pad, size - pad)
            drawable.draw(rawCanvas)
        }

        // Apply crisp smooth squircle mask with subtle 1px inner sheen
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val radius = size * 0.30f
        val rect = RectF(0f, 0f, size.toFloat(), size.toFloat())
        val path = Path().apply { addRoundRect(rect, radius, radius, Path.Direction.CW) }

        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        paint.shader = BitmapShader(raw, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            setLocalMatrix(Matrix())
        }
        canvas.drawPath(path, paint)

        val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = (size * 0.018f).coerceAtLeast(1f)
            color = Color.argb(46, 255, 255, 255)
        }
        val inset = border.strokeWidth * 0.5f
        canvas.drawRoundRect(
            RectF(inset, inset, size - inset, size - inset),
            radius,
            radius,
            border
        )

        raw.recycle()
        return out
    }

    fun removePackage(packageName: String) {
        val prefix = "$packageName/"
        val keys = cache.snapshot().keys
        for (k in keys) {
            if (k.startsWith(prefix)) cache.remove(k)
        }
    }

    fun trimToHalf() {
        cache.trimToSize(MAX_CACHE_BYTES / 2)
    }

    fun clear() {
        cache.evictAll()
    }
}

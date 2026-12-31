package com.eyupfilan.velalauncher.ui

import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import android.view.View

/**
 * Applies hardware-accelerated GPU blur via RenderEffect (Android 12+ API 31+)
 * with zero CPU bitmap copying. Falls back gracefully to no-op on older versions.
 */
object VelaBlurHelper {

    fun setBlur(target: View, radiusPx: Float, enabled: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        if (!enabled || radiusPx <= 0.5f) {
            target.setRenderEffect(null)
        } else {
            val r = radiusPx.coerceIn(0.5f, 44f)
            target.setRenderEffect(
                RenderEffect.createBlurEffect(r, r, Shader.TileMode.CLAMP)
            )
        }
    }
}

package com.eyupfilan.velalauncher

import android.app.Application
import android.content.ComponentCallbacks2
import com.eyupfilan.velalauncher.data.IconCache

class VelaApp : Application() {

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        when {
            level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
                level >= ComponentCallbacks2.TRIM_MEMORY_COMPLETE -> IconCache.clear()
            level >= ComponentCallbacks2.TRIM_MEMORY_MODERATE -> IconCache.trimToHalf()
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        IconCache.clear()
    }
}

package com.eyupfilan.velalauncher

import android.content.pm.LauncherApps
import android.graphics.drawable.Drawable
import android.os.Process
import android.util.LruCache

/**
 * Lightweight in-memory LRU cache for app icons to keep memory bounded
 * and eliminate PackageManager IPC jank while scrolling at 120Hz.
 */
object IconCache {
    private const val MAX_ICONS = 160
    private val cache = LruCache<String, Drawable>(MAX_ICONS)

    fun get(componentKey: String): Drawable? = cache.get(componentKey)

    fun load(launcherApps: LauncherApps, app: AppInfo, densityDpi: Int): Drawable? {
        cache.get(app.componentKey)?.let { return it }
        return try {
            val activityList = launcherApps.getActivityList(app.packageName, Process.myUserHandle())
            val info = activityList.firstOrNull { it.componentName.className == app.activityName }
                ?: activityList.firstOrNull()
            val drawable = info?.getBadgedIcon(densityDpi)
            if (drawable != null) {
                cache.put(app.componentKey, drawable)
            }
            drawable
        } catch (_: Exception) {
            null
        }
    }

    fun removePackage(packageName: String) {
        val snapshot = cache.snapshot()
        snapshot.keys.filter { it.startsWith("$packageName/") }.forEach { cache.remove(it) }
    }

    fun clear() {
        cache.evictAll()
    }
}

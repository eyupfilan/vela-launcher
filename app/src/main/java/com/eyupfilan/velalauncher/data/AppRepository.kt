package com.eyupfilan.velalauncher.data

import android.content.Context
import android.content.pm.LauncherApps
import android.os.Process
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Loads launchable apps off the main thread, applies focal/hidden state,
 * and pre-seeds smart default focal apps on first launch so the home canvas
 * immediately looks curated and calm.
 */
class AppRepository(
    context: Context,
    private val launcherApps: LauncherApps,
    private val prefs: VelaPrefs
) {
    private val selfPackage = context.packageName

    suspend fun loadAllApps(iconSizePx: Int, densityDpi: Int): List<AppInfo> =
        withContext(Dispatchers.Default) {
            val user = Process.myUserHandle()
            val raw = launcherApps.getActivityList(null, user)
                .filter { it.applicationInfo.packageName != selfPackage }

            val base = raw.map { info ->
                val label = info.label?.toString().orEmpty().ifBlank { info.applicationInfo.packageName }
                AppInfo(
                    packageName = info.applicationInfo.packageName,
                    activityName = info.componentName.className,
                    label = label,
                    foldedLabel = TurkishIndex.fold(label),
                    bucket = TurkishIndex.bucketFor(label)
                )
            }.sortedWith(
                compareBy<AppInfo> {
                    val idx = TurkishIndex.ALPHABET.indexOf(it.bucket)
                    if (idx >= 0) idx else 999
                }.thenBy { it.foldedLabel }
            )

            // Auto-seed 5 balanced focal apps once on very first launch
            if (!prefs.hasSeededFocal && base.isNotEmpty()) {
                val seeded = pickDefaultFocal(base)
                prefs.focalKeys = seeded.map { it.componentKey }
                prefs.hasSeededFocal = true
            }

            val focalSet = prefs.focalKeys.toSet()
            val hiddenSet = prefs.hiddenKeys

            val enriched = base.map { app ->
                app.copy(
                    isFocal = app.componentKey in focalSet,
                    isHidden = app.componentKey in hiddenSet
                )
            }

            // Warm cache for focal apps first so first frame renders crisp icons immediately
            for (app in enriched) {
                if (app.isFocal) {
                    IconCache.loadSync(launcherApps, app, densityDpi, iconSizePx)
                }
            }
            enriched
        }

    private fun pickDefaultFocal(apps: List<AppInfo>): List<AppInfo> {
        val preferredGroups = listOf(
            listOf("dialer", "phone", "telecom", "incall"),
            listOf("whatsapp", "messaging", "mms", "telegram", "messages"),
            listOf("camera", "cam"),
            listOf("chrome", "browser", "firefox", "brave", "opera", "edge", "sbrowser"),
            listOf("gallery", "photos", "settings")
        )
        val chosen = mutableListOf<AppInfo>()
        val usedKeys = mutableSetOf<String>()
        for (keywords in preferredGroups) {
            val match = apps.firstOrNull { app ->
                app.componentKey !in usedKeys && keywords.any { kw ->
                    app.packageName.lowercase().contains(kw) || app.foldedLabel.contains(kw)
                }
            }
            if (match != null) {
                chosen.add(match)
                usedKeys.add(match.componentKey)
            }
        }
        if (chosen.size < 5) {
            for (app in apps) {
                if (chosen.size >= 5) break
                if (app.componentKey !in usedKeys) {
                    chosen.add(app)
                    usedKeys.add(app.componentKey)
                }
            }
        }
        return chosen.take(5)
    }
}

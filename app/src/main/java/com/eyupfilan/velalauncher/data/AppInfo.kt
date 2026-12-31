package com.eyupfilan.velalauncher.data

import android.content.ComponentName

data class AppInfo(
    val packageName: String,
    val activityName: String,
    val label: String,
    val foldedLabel: String,
    val bucket: String,
    val isFocal: Boolean = false,
    val isHidden: Boolean = false
) {
    val componentKey: String = "$packageName/$activityName"

    fun toComponentName(): ComponentName = ComponentName(packageName, activityName)
}

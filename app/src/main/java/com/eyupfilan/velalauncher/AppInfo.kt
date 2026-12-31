package com.eyupfilan.velalauncher

import android.content.ComponentName

data class AppInfo(
    val packageName: String,
    val activityName: String,
    val label: String
) {
    val componentKey: String = "$packageName/$activityName"

    fun toComponentName(): ComponentName = ComponentName(packageName, activityName)
}

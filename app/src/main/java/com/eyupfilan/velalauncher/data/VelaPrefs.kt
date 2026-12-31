package com.eyupfilan.velalauncher.data

import android.content.Context
import android.content.SharedPreferences

enum class FocalStyle(val id: String) {
    ICONS("icons"),
    ICON_LABEL("icon_label"),
    TEXT("text");

    companion object {
        fun fromId(id: String?): FocalStyle = entries.firstOrNull { it.id == id } ?: ICONS
    }
}

enum class AccentMode(val id: String) {
    AUTO("auto"),
    ICE("ice"),
    AMBER("amber"),
    EMERALD("emerald"),
    LAVENDER("lavender");

    companion object {
        fun fromId(id: String?): AccentMode = entries.firstOrNull { it.id == id } ?: AUTO
    }
}

data class SavedWidget(
    val appWidgetId: Int,
    val heightDp: Int
)

/**
 * Zero-overhead SharedPreferences wrapper for Vela Launcher settings and layout state.
 */
class VelaPrefs(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var hasSeededFocal: Boolean
        get() = prefs.getBoolean(KEY_SEEDED, false)
        set(value) = prefs.edit().putBoolean(KEY_SEEDED, value).apply()

    var focalKeys: List<String>
        get() {
            val raw = prefs.getString(KEY_FOCAL, "").orEmpty()
            return if (raw.isBlank()) emptyList() else raw.split("|").filter { it.isNotBlank() }
        }
        set(value) {
            prefs.edit().putString(KEY_FOCAL, value.joinToString("|")).apply()
        }

    var hiddenKeys: Set<String>
        get() {
            val raw = prefs.getString(KEY_HIDDEN, "").orEmpty()
            return if (raw.isBlank()) emptySet() else raw.split("|").filter { it.isNotBlank() }.toSet()
        }
        set(value) {
            prefs.edit().putString(KEY_HIDDEN, value.joinToString("|")).apply()
        }

    var focalStyle: FocalStyle
        get() = FocalStyle.fromId(prefs.getString(KEY_FOCAL_STYLE, FocalStyle.ICONS.id))
        set(value) = prefs.edit().putString(KEY_FOCAL_STYLE, value.id).apply()

    var accentMode: AccentMode
        get() = AccentMode.fromId(prefs.getString(KEY_ACCENT_MODE, AccentMode.AUTO.id))
        set(value) = prefs.edit().putString(KEY_ACCENT_MODE, value.id).apply()

    var isEdgeLeft: Boolean
        get() = prefs.getBoolean(KEY_EDGE_LEFT, false)
        set(value) = prefs.edit().putBoolean(KEY_EDGE_LEFT, value).apply()

    var showSmartStrip: Boolean
        get() = prefs.getBoolean(KEY_SMART_STRIP, true)
        set(value) = prefs.edit().putBoolean(KEY_SMART_STRIP, value).apply()

    var enableBlur: Boolean
        get() = prefs.getBoolean(KEY_BLUR, true)
        set(value) = prefs.edit().putBoolean(KEY_BLUR, value).apply()

    var savedWidgets: List<SavedWidget>
        get() {
            val raw = prefs.getString(KEY_WIDGETS, "").orEmpty()
            if (raw.isBlank()) return emptyList()
            return raw.split(",").mapNotNull { entry ->
                val parts = entry.split(":")
                val id = parts.getOrNull(0)?.toIntOrNull() ?: return@mapNotNull null
                val h = parts.getOrNull(1)?.toIntOrNull() ?: 160
                SavedWidget(id, h.coerceIn(96, 420))
            }
        }
        set(value) {
            val serialized = value.joinToString(",") { "${it.appWidgetId}:${it.heightDp}" }
            prefs.edit().putString(KEY_WIDGETS, serialized).apply()
        }

    companion object {
        private const val PREFS_NAME = "vela_v1_prefs"
        private const val KEY_SEEDED = "seeded_focal"
        private const val KEY_FOCAL = "focal_keys"
        private const val KEY_HIDDEN = "hidden_keys"
        private const val KEY_FOCAL_STYLE = "focal_style"
        private const val KEY_ACCENT_MODE = "accent_mode"
        private const val KEY_EDGE_LEFT = "edge_left"
        private const val KEY_SMART_STRIP = "smart_strip"
        private const val KEY_BLUR = "enable_blur"
        private const val KEY_WIDGETS = "saved_widgets"
    }
}

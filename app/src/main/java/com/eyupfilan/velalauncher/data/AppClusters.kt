package com.eyupfilan.velalauncher.data

/**
 * Automatically groups installed apps into serene offline Bento clusters
 * without needing any network permission or manual folder sorting.
 */
object AppClusters {

    enum class Cluster(val title: String) {
        PINNED("Seçili"),
        COMM("İletişim"),
        MEDIA("Medya & Kamera"),
        TOOLS("Araçlar & Ağ"),
        OTHER("Uygulamalar")
    }

    fun group(apps: List<AppInfo>): List<Pair<Cluster, List<AppInfo>>> {
        val visible = apps.filter { !it.isHidden }
        val pinned = visible.filter { it.isFocal }
        val comm = mutableListOf<AppInfo>()
        val media = mutableListOf<AppInfo>()
        val tools = mutableListOf<AppInfo>()
        val other = mutableListOf<AppInfo>()

        for (app in visible) {
            val key = "${app.packageName} ${app.foldedLabel}".lowercase()
            when {
                matchesAny(key, COMM_KEYS) -> comm.add(app)
                matchesAny(key, MEDIA_KEYS) -> media.add(app)
                matchesAny(key, TOOL_KEYS) -> tools.add(app)
                else -> other.add(app)
            }
        }

        return buildList {
            if (pinned.isNotEmpty()) add(Cluster.PINNED to pinned)
            if (comm.isNotEmpty()) add(Cluster.COMM to comm)
            if (media.isNotEmpty()) add(Cluster.MEDIA to media)
            if (tools.isNotEmpty()) add(Cluster.TOOLS to tools)
            if (other.isNotEmpty()) add(Cluster.OTHER to other)
        }
    }

    private fun matchesAny(haystack: String, needles: List<String>): Boolean =
        needles.any { haystack.contains(it) }

    private val COMM_KEYS = listOf(
        "whatsapp", "telegram", "signal", "discord", "instagram", "twitter", "x.",
        "dialer", "phone", "telecom", "call", "telefon", "rehber", "contact",
        "message", "messaging", "mms", "sms", "mesaj", "gmail", "mail", "outlook", "meet", "zoom", "tiktok", "facebook", "snapchat"
    )

    private val MEDIA_KEYS = listOf(
        "camera", "kamera", "gallery", "galeri", "photo", "fotograf",
        "youtube", "spotify", "music", "muzik", "netflix", "video", "player", "podcast", "radio", "radyo", "sound", "ses kayit", "recorder", "twitch"
    )

    private val TOOL_KEYS = listOf(
        "chrome", "browser", "tarayici", "firefox", "brave", "opera", "edge", "samsung.android.app.sbrowser",
        "maps", "harita", "navigat", "clock", "saat", "alarm", "calendar", "takvim",
        "calc", "hesap", "notes", "notlar", "keep", "files", "dosya", "setting", "ayar",
        "store", "vending", "play store", "weather", "hava", "bank", "ziraat", "garanti", "isbank", "enpara", "papara"
    )
}

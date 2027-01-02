package com.pisces312.streamclip.util

/** Fixed navigation categories; saved tab ordering remains effective within each group. */
enum class Workspace { VIDEO, AUDIO, TOOLS, SETTINGS }

object MainNavigation {
    fun workspace(tab: String): Workspace = when (tab) {
        "trim", "trim2", "merge", "compress", "native_compress" -> Workspace.VIDEO
        "extract", "audio_compress", "audio_editor" -> Workspace.AUDIO
        "metadata", "custom" -> Workspace.TOOLS
        "settings" -> Workspace.SETTINGS
        else -> error("Unknown tab: $tab")
    }

    fun groupedOrder(order: List<String>): List<String> =
        Workspace.entries.flatMap { group ->
            order.filter { it != "native_compress" && workspace(it) == group }.distinct()
        }

    fun tabs(order: List<String>, group: Workspace): List<String> =
        order.filter { workspace(it) == group }
}

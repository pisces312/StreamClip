package com.pisces312.streamclip.util

import org.junit.Assert.*
import org.junit.Test

class MainNavigationTest {
    @Test fun groupsAllFeaturesWithoutDroppingTabs() {
        val saved = listOf("settings", "merge", "audio_editor", "metadata", "trim",
            "extract", "compress", "native_compress", "audio_compress", "custom")
        val grouped = MainNavigation.groupedOrder(saved)
        assertEquals(saved.toSet() - "native_compress", grouped.toSet())
        assertEquals(saved.size - 1, grouped.size)
        assertEquals(listOf("merge", "trim", "compress"), MainNavigation.tabs(grouped, Workspace.VIDEO))
        assertEquals(listOf("audio_editor", "extract", "audio_compress"), MainNavigation.tabs(grouped, Workspace.AUDIO))
        assertEquals(listOf("metadata", "custom"), MainNavigation.tabs(grouped, Workspace.TOOLS))
        assertEquals(listOf("settings"), MainNavigation.tabs(grouped, Workspace.SETTINGS))
    }
    @Test fun legacyTrimMappingAndReleaseFeatures() {
        assertEquals(Workspace.VIDEO, MainNavigation.workspace("trim2"))
        val release = listOf("trim", "extract", "metadata", "settings")
        assertEquals(release, MainNavigation.groupedOrder(release))
    }
}

package com.forgetwolf.miquidass.core

import org.junit.Assert.*
import org.junit.Test

class ConfigurationTest {
    private val enabled = SettingsSnapshot(topDown = true)
    @Test fun additiveWallpaperSettingPreservesExistingPreferences() {
        assertEquals(SettingsSnapshot(true, true, false), SettingsSnapshot.decode(mapOf(
            Configuration.SCHEMA to 1, Configuration.TOP_DOWN to true, Configuration.LEGACY_NATIVE to true,
        )))
        assertEquals(SettingsSnapshot(true, true, true), SettingsSnapshot.decode(mapOf(
            Configuration.SCHEMA to 1, Configuration.TOP_DOWN to true,
            Configuration.LEGACY_NATIVE to true, Configuration.WALLPAPER_FIX to true,
        )))
        assertEquals(SettingsSnapshot(), SettingsSnapshot.decode(999, true, true, true))
        assertFalse(SettingsSnapshot.decode(mapOf(
            Configuration.SCHEMA to 1, Configuration.WALLPAPER_FIX to "true",
        )).wallpaperFix)
    }
    @Test fun unknownConfigurationSchemaDisablesModifications() {
        assertEquals(SettingsSnapshot(), SettingsSnapshot.decode(999, true, true))
        assertEquals(enabled, SettingsSnapshot.decode(1, true, false))
    }

    @Test fun malformedOrMissingPreferenceValuesNeverEnableFeatures() {
        assertEquals(SettingsSnapshot(), SettingsSnapshot.decode(emptyMap<String, Any>()))
        assertEquals(SettingsSnapshot(), SettingsSnapshot.decode(mapOf(
            Configuration.SCHEMA to "1", Configuration.TOP_DOWN to true,
        )))
        assertEquals(SettingsSnapshot(), SettingsSnapshot.decode(mapOf(
            Configuration.SCHEMA to 1, Configuration.TOP_DOWN to "true",
        )))
    }
}

package com.forgetwolf.miquidass.core

import org.junit.Assert.*
import org.junit.Test

class ConfigurationTest {
    private val enabled = SettingsSnapshot(topDown = true)
    @Test fun scrollOptOutIsAdditiveAndDoesNotResetExistingFeatures() {
        val existing = mapOf(Configuration.SCHEMA to 1, Configuration.TOP_DOWN to true,
            Configuration.LEGACY_NATIVE to true, Configuration.WALLPAPER_FIX to true)
        assertEquals(SettingsSnapshot(true, true, true, false), SettingsSnapshot.decode(existing))
        assertEquals(SettingsSnapshot(true, true, true, true), SettingsSnapshot.decode(existing +
            (Configuration.DISABLE_KEYGUARD_SCROLL to true)))
        assertFalse(SettingsSnapshot.decode(existing + (Configuration.DISABLE_KEYGUARD_SCROLL to "true")).disableKeyguardScroll)
        assertEquals(SettingsSnapshot(), SettingsSnapshot.decode(version = 999, topDown = true, legacyNative = true, wallpaperFix = true, disableKeyguardScroll = true))
    }
    @Test fun additiveWallpaperSettingPreservesExistingPreferences() {
        assertEquals(SettingsSnapshot(true, true, false), SettingsSnapshot.decode(mapOf(
            Configuration.SCHEMA to 1, Configuration.TOP_DOWN to true, Configuration.LEGACY_NATIVE to true,
        )))
        assertEquals(SettingsSnapshot(true, true, true), SettingsSnapshot.decode(mapOf(
            Configuration.SCHEMA to 1, Configuration.TOP_DOWN to true,
            Configuration.LEGACY_NATIVE to true, Configuration.WALLPAPER_FIX to true,
        )))
        assertEquals(SettingsSnapshot(), SettingsSnapshot.decode(version = 999, topDown = true, legacyNative = true, wallpaperFix = true))
        assertFalse(SettingsSnapshot.decode(mapOf(
            Configuration.SCHEMA to 1, Configuration.WALLPAPER_FIX to "true",
        )).wallpaperFix)
    }
    @Test fun unknownConfigurationSchemaDisablesModifications() {
        assertEquals(SettingsSnapshot(), SettingsSnapshot.decode(version = 999, topDown = true, legacyNative = true))
        assertEquals(enabled, SettingsSnapshot.decode(version = 1, topDown = true, legacyNative = false))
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

    @Test fun whiteTextRecoveryIsOptInForExistingConfigurations() {
        val existing = mapOf(Configuration.SCHEMA to 1, Configuration.TOP_DOWN to true,
            Configuration.LEGACY_NATIVE to true, Configuration.WALLPAPER_FIX to true,
            Configuration.DISABLE_KEYGUARD_SCROLL to true)
        assertEquals(SettingsSnapshot(true, true, true, true), SettingsSnapshot.decode(existing))
        assertEquals(SettingsSnapshot(true, true, true, true, true), SettingsSnapshot.decode(existing +
            (Configuration.LOCKSCREEN_WHITE_TEXT_FIX to true)))
    }

    @Test fun whiteTextRecoveryCanBeEnabledWithoutPlacementOrLegacyCards() {
        assertEquals(SettingsSnapshot(lockscreenWhiteTextFix = true), SettingsSnapshot.decode(mapOf(
            Configuration.SCHEMA to 1, Configuration.LOCKSCREEN_WHITE_TEXT_FIX to true,
        )))
    }

    @Test fun invalidWhiteTextPreferenceDoesNotEnableRecovery() {
        assertFalse(SettingsSnapshot.decode(mapOf(
            Configuration.SCHEMA to 1, Configuration.LOCKSCREEN_WHITE_TEXT_FIX to "true",
        )).lockscreenWhiteTextFix)
        assertFalse(SettingsSnapshot.decode(version = 999, topDown = false, legacyNative = false, wallpaperFix = false, disableKeyguardScroll = false, lockscreenWhiteTextFix = true).lockscreenWhiteTextFix)
    }

    @Test fun booleanPayloadRoundTripsAllFeatureCombinations() {
        for (bits in 0 until 128) {
            val snapshot = SettingsSnapshot(
                topDown = bits and 1 != 0,
                legacyNative = bits and 2 != 0,
                wallpaperFix = bits and 4 != 0,
                disableKeyguardScroll = bits and 8 != 0,
                lockscreenWhiteTextFix = bits and 16 != 0,
                hideLockscreenFingerprint = bits and 32 != 0,
                nativeMotionExperiment = bits and 64 != 0,
            )
            val values = snapshot.booleans() + (Configuration.SCHEMA to Configuration.VERSION)
            assertEquals(snapshot, SettingsSnapshot.decode(values))
        }
    }

    @Test fun nativeMotionExperimentDefaultsOffAndRejectsMalformedOrUnknownSchema() {
        val existing = mapOf(Configuration.SCHEMA to 1, Configuration.TOP_DOWN to true)
        assertFalse(SettingsSnapshot.decode(existing).nativeMotionExperiment)
        assertEquals(SettingsSnapshot(topDown = true, nativeMotionExperiment = true),
            SettingsSnapshot.decode(existing + (Configuration.NATIVE_MOTION_EXPERIMENT to true)))
        assertFalse(SettingsSnapshot.decode(existing + (Configuration.NATIVE_MOTION_EXPERIMENT to "true")).nativeMotionExperiment)
        assertEquals(SettingsSnapshot(), SettingsSnapshot.decode(mapOf(Configuration.SCHEMA to 999,
            Configuration.NATIVE_MOTION_EXPERIMENT to true)))
    }

    @Test fun fingerprintHidingIsIndependentOptInAndRejectsMalformedOrUnknownSchema() {
        val existing = mapOf(Configuration.SCHEMA to 1, Configuration.TOP_DOWN to true)
        assertFalse(SettingsSnapshot.decode(existing).hideLockscreenFingerprint)
        assertEquals(SettingsSnapshot(topDown = true, hideLockscreenFingerprint = true),
            SettingsSnapshot.decode(existing + (Configuration.HIDE_LOCKSCREEN_FINGERPRINT to true)))
        assertFalse(SettingsSnapshot.decode(existing + (Configuration.HIDE_LOCKSCREEN_FINGERPRINT to "true")).hideLockscreenFingerprint)
        assertEquals(SettingsSnapshot(), SettingsSnapshot.decode(mapOf(Configuration.SCHEMA to 999,
            Configuration.HIDE_LOCKSCREEN_FINGERPRINT to true)))
    }
}

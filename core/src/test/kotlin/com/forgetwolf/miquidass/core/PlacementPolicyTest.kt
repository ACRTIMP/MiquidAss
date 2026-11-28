package com.forgetwolf.miquidass.core

import org.junit.Assert.*
import org.junit.Test

class PlacementPolicyTest {
    private val enabled = SettingsSnapshot(topDown = true)
    private val awake = PlacementEnvironment(true, true, false, true, 719f, 1878f, 19f)

    @Test fun usesDynamicBoundaryInHostCoordinates() {
        assertEquals(700f, PlacementPolicy.target(enabled, awake))
        assertEquals(1000f, PlacementPolicy.target(enabled, awake.copy(contentTop = 1019f)))
    }

    @Test fun neverChangesShadeAodOrUnsupportedStates() {
        listOf(
            awake.copy(isKeyguard = false), awake.copy(isInteractive = false),
            awake.copy(isFullAod = true), awake.copy(isList = false),
        ).forEach { assertNull(PlacementPolicy.target(enabled, it)) }
        assertNull(PlacementPolicy.target(SettingsSnapshot(), awake))
    }

    @Test fun rejectsInvalidOrNotYetMeasuredGeometry() {
        listOf(
            awake.copy(contentTop = 0f), awake.copy(contentTop = Float.NaN),
            awake.copy(contentBottom = Float.POSITIVE_INFINITY),
            awake.copy(contentBottom = 500f), awake.copy(scrimPadding = -1f),
            awake.copy(scrimPadding = 1000f),
        ).forEach { assertNull(PlacementPolicy.target(enabled, it)) }
    }

    @Test fun appearanceSettingCannotChangePlacement() {
        assertEquals(PlacementPolicy.target(enabled, awake),
            PlacementPolicy.target(enabled.copy(legacyNative = true), awake))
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

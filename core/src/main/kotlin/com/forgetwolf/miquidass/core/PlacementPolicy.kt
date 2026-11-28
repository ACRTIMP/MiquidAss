package com.forgetwolf.miquidass.core

/** All values use the host's pixel coordinate space, never fixed screen dimensions. */
data class PlacementEnvironment(
    val isKeyguard: Boolean,
    val isInteractive: Boolean,
    val isFullAod: Boolean,
    val isList: Boolean,
    val contentTop: Float,
    val contentBottom: Float,
    val scrimPadding: Float,
)

object PlacementPolicy {
    /** Null means execute/preserve the current system implementation. */
    fun target(settings: SettingsSnapshot, environment: PlacementEnvironment): Float? {
        if (!settings.topDown || !environment.isKeyguard || !environment.isInteractive ||
            environment.isFullAod || !environment.isList) return null
        val top = environment.contentTop
        val bottom = environment.contentBottom
        val padding = environment.scrimPadding
        if (!top.isFinite() || !bottom.isFinite() || !padding.isFinite() ||
            top <= 0f || bottom <= top || padding < 0f || padding > top) return null
        return top - padding
    }
}

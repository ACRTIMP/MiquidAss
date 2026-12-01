package com.forgetwolf.miquidass.core.legacy

/** Extracted decisions from H3 Builder.handleProgressBar/applyStandardTemplate.
 * No template construction, text formatting, theme, or notification delivery is duplicated.
 */
object H3BuilderRules {
    data class Input(val hideProgress: Boolean, val progressMax: Int, val indeterminate: Boolean,
        val hasText: Boolean, val allowTextWithProgress: Boolean)
    data class Lines(val showProgress: Boolean, val showText: Boolean) {
        val hasSecondLine: Boolean get() = showProgress || showText
    }

    fun lines(input: Input): Lines {
        val progress = !input.hideProgress && (input.progressMax != 0 || input.indeterminate)
        return Lines(progress, input.hasText && (!progress || input.allowTextWithProgress))
    }
}

package com.forgetwolf.miquidass.hook.cards

/** Logical start coordinates and the host's measured width, independent of screen animations. */
internal object CardActionIndent {
    fun compute(bodyStart: Int, listStart: Int, listPadding: Int, buttonMargin: Int,
                buttonPadding: Int, innerWidth: Int, usedWidth: Int): Int? {
        val values = listOf(bodyStart, listStart, listPadding, buttonMargin, buttonPadding, innerWidth, usedWidth)
        if (values.any { it < 0 } || usedWidth > innerWidth) return null
        val indent = bodyStart.toLong() - listStart - listPadding - buttonMargin - buttonPadding
        if (indent !in 0..Int.MAX_VALUE.toLong()) return null
        // Match H4's strict comparison: equality also removes the optional indentation.
        return if (innerWidth.toLong() - usedWidth > indent) indent.toInt() else 0
    }
}

/** A later host write wins; never restore a baseline captured by an earlier measurement. */
internal data class CardActionIndentWrite(val host: Int, val applied: Int) {
    fun restore(current: Int): Int = if (current == applied) host else current
}

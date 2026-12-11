package com.forgetwolf.miquidass.hook.cards

/** H3 group inputs; H4 still measures children and interpolates expansion from these inputs. */
internal data class GroupHeaderInputs(val collapsed: Int, val header: Int, val translation: Int) {
    companion object {
        fun from(collapsed: Int, additional: Int, contentMargin: Int): GroupHeaderInputs {
            require(collapsed > 0 && additional >= 0 && contentMargin >= 0)
            val header = Math.addExact(collapsed, additional)
            return GroupHeaderInputs(collapsed, header, Math.subtractExact(contentMargin, collapsed))
        }
    }
}

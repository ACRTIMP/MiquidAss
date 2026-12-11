package com.forgetwolf.miquidass.hook.cards

import android.view.View
import com.forgetwolf.miquidass.hook.compat.HostAccess

/** Inspected instance relationships, not resource-ID or app-name guesses. Does not create views. */
internal class CardHostRoleResolver(private val access: HostAccess) {
    fun resolve(row: Any, root: View): CardRole {
        for ((name, private) in listOf("mPrivateLayout" to true, "mPublicLayout" to false)) {
            val content = access.nullableField(row, name) ?: continue
            if (access.nullableField(content, "mHeadsUpChild") === root) return CardRole.HEADS_UP
            if (access.nullableField(content, "mContractedChild") === root)
                return if (private) CardRole.PRIVATE_CONTRACTED else CardRole.PUBLIC_CONTRACTED
            if (access.nullableField(content, "mExpandedChild") === root)
                return if (private) CardRole.PRIVATE_EXPANDED else CardRole.PUBLIC_EXPANDED
        }
        val container = access.nullableField(row, "mChildrenContainer") ?: return CardRole.UNKNOWN
        if (access.nullableField(container, "mMinimizedGroupHeader") === root) return CardRole.MINIMIZED_HEADER
        if (access.nullableField(container, "mGroupHeader") === root) {
            if (access.field(container, "mIsMinimized") == true) return CardRole.MINIMIZED_HEADER
            return CardRole.GROUP_HEADER
        }
        return CardRole.UNKNOWN
    }
}

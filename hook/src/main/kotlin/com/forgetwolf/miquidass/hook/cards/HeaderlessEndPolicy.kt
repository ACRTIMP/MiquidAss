package com.forgetwolf.miquidass.hook.cards

/** Logical-end coordinates. Existing image reservations are a lower bound, never added twice. */
internal object HeaderlessEndPolicy {
    data class Branch(val innerEnd: Long, val maximumEnd: Long)

    fun margin(hostEnd: Int, buttonSpace: Int, branches: List<Branch>): Int? {
        if (branches.isEmpty()) return null
        val margins = branches.map { margin(hostEnd, buttonSpace, it.innerEnd, it.maximumEnd) ?: return null }
        return margins.maxOrNull()?.takeIf { result -> branches.all { result.toLong() <= it.maximumEnd } }
    }

    fun margin(hostEnd: Int, buttonSpace: Int, existingInnerEnd: Long, maximumEnd: Long): Int? {
        if (hostEnd < 0 || buttonSpace < 0 || existingInnerEnd < 0 || maximumEnd < 0) return null
        val result = maxOf(hostEnd.toLong(), buttonSpace.toLong() - existingInnerEnd)
        return result.takeIf { it <= maximumEnd && it <= Int.MAX_VALUE }?.toInt()
    }
}

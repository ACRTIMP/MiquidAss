package com.forgetwolf.miquidass.hook.placement

import com.forgetwolf.miquidass.hook.placement.port.Hyper3Visibility
import org.junit.Assert.*
import org.junit.Test

class Hyper3VisibilityTest {
    @Test fun restoresLatestHostIntentAfterLeavingLegacyMode() {
        val normalOwner = Any()
        val numberOwner = Any()
        val values = mutableMapOf<Any, Float>()
        lateinit var bridge: Hyper3Visibility
        fun normal(owner: Any, alpha: Float, animate: Boolean) {
            values[owner] = (bridge.normalArguments(owner, alpha, animate)?.get(0) as? Float) ?: alpha
        }
        fun number(owner: Any, alpha: Float) {
            values[owner] = (bridge.numberArguments(owner, alpha)?.get(0) as? Float) ?: alpha
        }
        bridge = Hyper3Visibility(::normal, ::number)
        normal(normalOwner, 0f, false)
        number(numberOwner, 1f)
        bridge.enable()
        assertEquals(1f, values[normalOwner]!!, 0f)
        assertEquals(0f, values[numberOwner]!!, 0f)
        normal(normalOwner, 0.4f, true)
        number(numberOwner, 0.8f)
        assertEquals(1f, values[normalOwner]!!, 0f)
        bridge.disable()
        assertEquals(0.4f, values[normalOwner]!!, 0f)
        assertEquals(0.8f, values[numberOwner]!!, 0f)
        bridge.enable()
        bridge.disable()
        assertEquals(0.4f, values[normalOwner]!!, 0f)
        assertEquals(0.8f, values[numberOwner]!!, 0f)
    }
}

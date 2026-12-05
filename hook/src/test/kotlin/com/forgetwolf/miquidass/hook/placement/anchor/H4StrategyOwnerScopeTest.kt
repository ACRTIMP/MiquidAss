package com.forgetwolf.miquidass.hook.placement.anchor

import org.junit.Assert.*
import org.junit.Test

class H4StrategyOwnerScopeTest {
    @Test fun matchesOnlyTheCurrentStrategyAndExactArguments() {
        val scope = H4StrategyOwnerScope()
        val vm = Any(); val strategy = Any(); val before = Any(); val after = Any()
        scope.enter()
        scope.select(vm, strategy, listOf(before, after))
        assertSame(vm, scope.owner(strategy, listOf(before, after)))
        assertNull(scope.owner(Any(), listOf(before, after)))
        assertNull(scope.owner(strategy, listOf(after, before)))
        assertNull(scope.owner(strategy, listOf(after)))
        scope.exit()
        assertNull(scope.owner(strategy, listOf(before, after)))
    }
    @Test fun nestedFailureMasksOuterOwnerAndFinallyRestoresIt() {
        val scope = H4StrategyOwnerScope()
        val vm = Any(); val strategy = Any(); val input = Any()
        scope.enter()
        scope.select(vm, strategy, listOf(input))
        try {
            scope.enter()
            assertNull(scope.owner(strategy, listOf(input)))
        } finally { scope.exit() }
        assertSame(vm, scope.owner(strategy, listOf(input)))
        scope.exit()
        assertNull(scope.owner(strategy, listOf(input)))
    }
    @Test fun nestedOwnersAndOtherThreadsCannotBorrowTheOuterOwner() {
        val scope = H4StrategyOwnerScope()
        val vm = Any(); val inner = Any(); val strategy = Any(); val input = Any()
        scope.enter(); scope.select(vm, strategy, listOf(input))
        scope.enter(); scope.select(inner, strategy, listOf(input))
        assertSame(inner, scope.owner(strategy, listOf(input)))
        var other: Any? = vm
        Thread { other = scope.owner(strategy, listOf(input)) }.also { it.start(); it.join() }
        assertNull(other)
        scope.exit()
        assertSame(vm, scope.owner(strategy, listOf(input)))
        scope.exit()
    }
}

package com.forgetwolf.miquidass.hook.placement.port

import org.junit.Assert.*
import org.junit.Test

class TopEventScopeTest {
    private val handsUp = TopEventTargetPolicy.Event.HANDS_UP
    private val click = TopEventTargetPolicy.Event.CLICK_SHOW_LIST
    private val receiver = Any()
    private fun callback(scope: TopEventScope<Any>, event: TopEventTargetPolicy.Event = handsUp) {
        scope.enterCallback()
        scope.selectCallback(receiver, event, 1277f)
    }

    @Test fun onlyImmediateMatchingCallbackCanConsumeIntentOnce() {
        val scope = TopEventScope<Any>(); val intent = Any()
        scope.enterEmit(); scope.select(intent); callback(scope)
        assertNull(scope.consume(Any()))
        val frame = scope.consume(receiver)!!
        assertSame(intent, frame.intent)
        assertEquals(1277f, frame.target!!, 0f)
        assertNull(scope.consume(receiver))
        scope.exit()
        callback(scope)
        assertNull(scope.consume(receiver)!!.intent)
        scope.exit(); scope.exit()
    }

    @Test fun unrelatedEmitAndNestedCallbackMaskOuterNumber() {
        val scope = TopEventScope<Any>(); val intent = Any()
        scope.enterEmit(); scope.select(intent)
        scope.enterEmit(); callback(scope)
        assertNull(scope.consume(receiver)!!.intent)
        scope.exit(); scope.exit()
        callback(scope)
        callback(scope)
        assertNull(scope.consume(receiver)!!.intent)
        scope.exit()
        assertSame(intent, scope.consume(receiver)!!.intent)
        scope.exit(); scope.exit()
    }

    @Test fun clickOrFailedCallbackCannotPassIntentToAnotherSibling() {
        for (failed in listOf(false, true)) {
            val scope = TopEventScope<Any>()
            scope.enterEmit(); scope.select(Any())
            if (failed) scope.enterCallback() else callback(scope, click)
            if (failed) assertNull(scope.consume(receiver)) else assertNull(scope.consume(receiver)!!.intent)
            scope.exit()
            callback(scope)
            assertNull(scope.consume(receiver)!!.intent)
            scope.exit(); scope.exit()
        }
    }

    @Test fun exceptionOrSuspensionExitDoesNotAuthorizeAResumedInvocation() {
        val scope = TopEventScope<Any>()
        scope.enterEmit(); scope.select(Any())
        try { throw IllegalStateException("host failure") } catch (_: IllegalStateException) { } finally { scope.exit() }
        scope.enterEmit() // A resumed emit lacks a valid info and remains empty.
        callback(scope)
        assertNull(scope.consume(receiver)!!.intent)
        scope.exit(); scope.exit()
        callback(scope)
        assertNull(scope.consume(receiver)!!.intent)
        scope.clear()
        assertNull(scope.consume(receiver))
    }

    @Test fun nestedNumberRestoresOuterAndContextsStayOnTheirThread() {
        val scope = TopEventScope<Any>(); val outer = Any(); val inner = Any()
        scope.enterEmit(); scope.select(outer)
        scope.enterEmit(); scope.select(inner); callback(scope)
        assertSame(inner, scope.consume(receiver)!!.intent)
        scope.exit(); scope.exit()
        var otherIntent: Any? = outer
        val thread = Thread { callback(scope); otherIntent = scope.consume(receiver)!!.intent; scope.clear() }
        thread.start(); thread.join()
        assertNull(otherIntent)
        callback(scope)
        assertSame(outer, scope.consume(receiver)!!.intent)
        scope.exit(); scope.exit()
    }
}

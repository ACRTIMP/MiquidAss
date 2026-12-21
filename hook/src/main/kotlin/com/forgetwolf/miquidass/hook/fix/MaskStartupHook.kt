package com.forgetwolf.miquidass.hook.fix

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.PowerManager
import android.view.Display
import com.forgetwolf.miquidass.hook.engine.BaseHook

/** Repair only the stale initial sample; native callbacks still own every later mask state. */
internal class MaskStartupHook(private val engine: BaseHook) {
    private val scope = MaskStartupScope()

    fun install(loader: ClassLoader): AutoCloseable? {
        val handle = engine.transaction("mask.startup") {
            val flow = loader.loadClass("com.miui.keyguard.biometrics.faceunlock.MiuiFaceMaskInteractor\$keyguardActiveFlow\$1")
            val owner = loader.loadClass("com.miui.keyguard.biometrics.faceunlock.MiuiFaceMaskInteractor")
            val monitor = loader.loadClass("com.android.keyguard.stub.MiuiKeyguardUpdateMonitorStub")
            val label = flow.getDeclaredField("label").apply { isAccessible = true }
            val ownerField = flow.getDeclaredField("this\$0").apply { isAccessible = true }
            val monitorField = owner.getDeclaredField("updateMonitor").apply { isAccessible = true }
            val contextField = owner.getDeclaredField("context").apply { isAccessible = true }
            val interactive = monitor.getDeclaredMethod("isDeviceInteractive")
            val invoke = flow.getDeclaredMethod("invokeSuspend", Any::class.java)
            check(label.type == Int::class.javaPrimitiveType && ownerField.type == owner &&
                monitorField.type == monitor && contextField.type == Context::class.java &&
                interactive.returnType == Boolean::class.javaPrimitiveType && invoke.returnType == Any::class.java)
            // Keep Context in a paired frame alongside permission, never in a process-wide owner.
            val contexts = ThreadLocal<MutableList<Context?>>()
            scopedAfter(invoke, "initialization", enter = { chain ->
                scope.enter()
                val stack = contexts.get() ?: mutableListOf<Context?>().also { contexts.set(it) }
                stack.add(null) // Mask outer calls even if reflection below fails.
                val self = requireNotNull(chain.thisObject)
                if (label.getInt(self) == 0) {
                    val current = ownerField.get(self)
                    stack[stack.lastIndex] = contextField.get(current) as Context
                    scope.select(requireNotNull(monitorField.get(current)))
                }
                Unit
            }, transform = { _, _, original -> original }, leave = { _, _, _ ->
                try { scope.leave() } finally {
                    val stack = contexts.get()
                    if (stack != null) {
                        if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex)
                        if (stack.isEmpty()) contexts.remove()
                    }
                }
            })
            after(interactive, "initial-interactive-sample") { chain, original ->
                // Consume even a true result. This cannot correct a later read in this invocation.
                if (!scope.consume(requireNotNull(chain.thisObject)) || original != false) original
                else {
                    val context = contexts.get()?.lastOrNull()
                    val power = context?.getSystemService(PowerManager::class.java)
                    val display = context?.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)
                    if (display?.state == Display.STATE_ON && power?.isInteractive == true) {
                        engine.log("mask.startup corrected initial interactive sample; display=ON powerInteractive=true")
                        true
                    } else original
                }
            }
        } ?: return null
        return AutoCloseable { try { handle.close() } finally { scope.clear() } }
    }
}

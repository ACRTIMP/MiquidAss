package com.forgetwolf.miquidass.hook.engine

import android.util.Log
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import java.lang.reflect.Executable
import java.util.concurrent.ConcurrentHashMap

/**
 * Independently written adapter informed by Medovik's BaseHook responsibilities: named
 * interceptors, diagnostics and transactional installation. No Medovik runtime dependency.
 * Original integration reference: com.forgetwolf.medovik.libhook.base.BaseHook / HookBridge.
 */
class BaseHook(private val module: XposedModule) {
    data class Replacement(val value: Any?)
    data class ArgumentScope<T>(val arguments: Array<Any?>?, val state: T)
    private val warned = ConcurrentHashMap.newKeySet<String>()

    fun log(message: String) = module.log(Log.INFO, "MiquidAss", message)

    fun failure(id: String, error: Throwable) {
        if (warned.add(id)) {
            // Keep a content-free failure marker available even without framework verbose logs.
            Log.w("MiquidAss", "$id: preserving system behavior; error=${error.javaClass.simpleName}")
            module.log(Log.ERROR, "MiquidAss", "$id: preserving system behavior", error)
        }
    }

    fun transaction(id: String, install: Installation.() -> Unit): AutoCloseable? {
        val installation = Installation(id)
        return try {
            installation.install()
            log("$id: installed ${installation.handles.size} interceptors (device verification pending)")
            installation
        } catch (error: Exception) {
            installation.close()
            failure("$id.install", error)
            null
        } catch (error: LinkageError) {
            installation.close()
            failure("$id.link", error)
            null
        }
    }

    inner class Installation(private val id: String) : AutoCloseable {
        internal val handles = mutableListOf<XposedInterface.HookHandle>()

        /** Observe without replacing arguments/results, including host exceptions. */
        fun observe(target: Executable, suffix: String, callback: (XposedInterface.Chain, String) -> Unit) {
            fun report(chain: XposedInterface.Chain, phase: String) {
                try { callback(chain, phase) }
                catch (error: Exception) { failure("$id.$suffix.observe", error) }
                catch (error: LinkageError) { failure("$id.$suffix.observe-link", error) }
            }
            val handle = module.hook(target).setId("miquidass.$id.$suffix").intercept { chain ->
                report(chain, "before")
                var completed = false
                try {
                    val result = chain.proceed()
                    completed = true
                    result
                } finally { report(chain, if (completed) "after" else "throw") }
            }
            handles += handle
        }

        fun arguments(target: Executable, suffix: String, callback: (XposedInterface.Chain) -> Array<Any?>?) {
            val handle = module.hook(target).setId("miquidass.$id.$suffix").intercept { chain ->
                val args = try {
                    callback(chain)
                } catch (error: Exception) {
                    failure("$id.$suffix", error)
                    null
                } catch (error: LinkageError) {
                    failure("$id.$suffix.link", error)
                    null
                }
                // The host executes exactly once, and its exceptions are not retried.
                if (args == null) chain.proceed() else chain.proceed(args)
            }
            handles += handle
        }

        /** Paired argument adaptation around one host call, including void methods/constructors. */
        fun <T> scopedArguments(target: Executable, suffix: String,
                                enter: (XposedInterface.Chain) -> ArgumentScope<T>,
                                leave: (XposedInterface.Chain, T?, Boolean) -> Unit) {
            val handle = module.hook(target).setId("miquidass.$id.$suffix").intercept { chain ->
                var arguments: Array<Any?>? = null
                ScopedInvocation.run({ enter(chain).also { arguments = it.arguments }.state },
                    { val selected = arguments; if (selected == null) chain.proceed() else chain.proceed(selected) },
                    { _, original -> original },
                    { context, completed -> leave(chain, context, completed) },
                    { phase, error -> failure("$id.$suffix.$phase", error) })
            }
            handles += handle
        }

        /** Null means proceed once; Replacement(null) intentionally skips with a null result. */
        fun replace(target: Executable, suffix: String, callback: (XposedInterface.Chain) -> Replacement?) {
            val handle = module.hook(target).setId("miquidass.$id.$suffix").intercept { chain ->
                val replacement = try {
                    callback(chain)
                } catch (error: Exception) {
                    failure("$id.$suffix", error)
                    null
                } catch (error: LinkageError) {
                    failure("$id.$suffix.link", error)
                    null
                }
                if (replacement == null) chain.proceed() else replacement.value
            }
            handles += handle
        }

        fun after(target: Executable, suffix: String, callback: (XposedInterface.Chain, Any?) -> Any?) {
            val handle = module.hook(target).setId("miquidass.$id.$suffix").intercept { chain ->
                // Never catch proceed() and call it again: the original may have side effects.
                val original = chain.proceed()
                try {
                    callback(chain, original)
                } catch (error: Exception) {
                    failure("$id.$suffix", error)
                    original
                } catch (error: LinkageError) {
                    failure("$id.$suffix.link", error)
                    original
                }
            }
            handles += handle
        }

        /** Paired context around exactly ONE original call; after-errors preserve its result. */
        fun <T> scopedAfter(target: Executable, suffix: String,
                            enter: (XposedInterface.Chain) -> T,
                            transform: (XposedInterface.Chain, T?, Any?) -> Any?,
                            leave: (XposedInterface.Chain, T?, Boolean) -> Unit) {
            val handle = module.hook(target).setId("miquidass.$id.$suffix").intercept { chain ->
                ScopedInvocation.run({ enter(chain) }, { chain.proceed() },
                    { context, original -> transform(chain, context, original) },
                    { context, completed -> leave(chain, context, completed) },
                    { phase, error -> failure("$id.$suffix.$phase", error) })
            }

            handles += handle
        }

        override fun close() {
            handles.asReversed().forEach { handle ->
                try { handle.unhook() } catch (error: Exception) { failure("$id.unhook", error) }
                catch (error: LinkageError) { failure("$id.unhook-link", error) }
            }
            handles.clear()
        }
    }
}

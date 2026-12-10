package com.forgetwolf.miquidass.hook.fix.color

import android.content.Context
import android.util.Log
import android.view.View
import com.forgetwolf.miquidass.hook.diagnostics.DiagnosticRecorder
import com.forgetwolf.miquidass.hook.engine.BaseHook

/** AOD direct paint -> normal content binding. No color writes or layout/scroll changes here. */
class NativeColorRecoveryHook(private val engine: BaseHook, diagnostics: Boolean) {
    private val registry = ColorRecoveryRegistry()
    private val trace = if (diagnostics) DiagnosticRecorder(240) { Log.i("MiquidAssColor", "[COLOR] $it") } else null
    @Volatile private var closed = false

    private fun log(event: String, reason: String) {
        try { trace?.record(event, reason) } catch (_: Exception) { } catch (_: LinkageError) { }
    }
    private inline fun safely(event: String, action: () -> Unit) {
        try { if (!closed) action() }
        catch (error: Exception) { report(event, error) }
        catch (error: LinkageError) { report(event, error) }
    }
    private fun report(event: String, error: Throwable) {
        log("failure", "source=$event error=${error.javaClass.simpleName}")
        try { engine.failure("fix.native-color.$event", error) } catch (_: Exception) { } catch (_: LinkageError) { }
    }

    fun install(loader: ClassLoader): AutoCloseable? {
        val host = NativeColorRecoveryHost(loader)
        val handle = engine.transaction("fix.native-color") {
            after(host.paint, "paint") { chain, result ->
                safely("paint") {
                    if (host.mainThread()) {
                        val root = chain.getArg(0) as? View
                        val wrapper = chain.getArg(1)
                        val context = chain.getArg(2) as? Context
                        if (root != null && wrapper != null && context != null) {
                            val paint = host.paintOwner(root, wrapper, context)
                            if (paint != null) {
                                val owner = paint.owner
                                if (registry.painted(owner.row, owner.controller, owner.entry, owner.sbn, paint.slot, root, wrapper))
                                    log("paint", "outcome=registered row=${System.identityHashCode(owner.row)} slot=${paint.slot}")
                            }
                        }
                    }
                }
                result
            }
            after(host.publication, "publication") { chain, result ->
                safely("publication") {
                    val controller = chain.thisObject!!
                    val candidates = registry.candidates(controller)
                    // No repair obligation: do not resolve host Lazy dependencies during startup.
                    if (candidates.isNotEmpty() && host.mainThread() && host.phase(controller, entering = false)) {
                        candidates.forEach { (row, record) ->
                            safely("candidate") {
                                val owner = host.current(row, record)
                                if (owner == null) {
                                    registry.discard(row, record)
                                    log("skip", "reason=identity-or-scope-changed")
                                } else if (host.hostRestoring(owner)) {
                                    log("skip", "reason=host-aod-content")
                                } else if (registry.submit(row, record)) {
                                    try {
                                        host.rebind(owner)
                                        log("rebind", "outcome=submitted row=${System.identityHashCode(row)}")
                                    } catch (error: Throwable) {
                                        registry.release(row, record)
                                        throw error
                                    } finally {
                                        registry.submissionReturned(row, record)
                                    }
                                } else log("skip", "reason=already-submitted")
                            }
                        }
                    } else if (candidates.isNotEmpty()) log("skip", "reason=phase-style-material-or-thread")
                }
                result
            }
            observe(host.completion, "complete") { chain, phase ->
                if (phase == "before") safely("complete") {
                    if (host.mainThread() && registry.hasRecords()) {
                        val task = chain.thisObject!!
                        val (row, entry) = host.taskOwner(task)
                        val owner = host.owner(row)
                        // Read mRunningTask here, before the host clears it. requestRebind only
                        // queues work, so capturing a task when submitting would be premature.
                        if (owner.entry === entry && host.activeTask(task, entry)) {
                            val flags = if (host.phase(owner.controller, entering = false) &&
                                host.normalTaskContext(task, row)) host.completedFlags(task) else 0
                            // An AOD-context completion settles no slots, but the finished request
                            // must not block a later normal publication from retrying recovery.
                            if (registry.completed(row, entry, owner.sbn, flags))
                                log("complete", "outcome=host-content-applied row=${System.identityHashCode(row)}")
                        }
                    }
                }
            }
            after(host.error, "error") { chain, result ->
                safely("error") {
                    if (host.mainThread() && registry.hasRecords()) {
                        val (row, entry) = host.taskOwner(chain.thisObject!!)
                        if (registry.failed(row, entry))
                            log("failure", "source=host-bind outcome=released-until-next-publication")
                    }
                }
                result
            }
            after(host.cancellation, "cancel") { chain, result ->
                safely("cancel") {
                    if (host.mainThread() && registry.hasRecords()) {
                        val task = chain.thisObject!!
                        val (row, entry) = host.taskOwner(task)
                        if (host.activeTask(task, entry) && registry.cancelled(row, entry))
                            log("cancel", "outcome=released-until-next-publication")
                    }
                }
                result
            }
        } ?: return null
        log("install", "installed=true route=host-content-rebind")
        return AutoCloseable { closed = true; handle.close(); registry.clear() }
    }
}

package com.forgetwolf.miquidass.hook.engine

/** Exactly-once original invocation, with independent context cleanup and observation failures. */
internal object ScopedInvocation {
    fun <T> run(enter: () -> T, proceed: () -> Any?, transform: (T?, Any?) -> Any?,
                leave: (T?, Boolean) -> Unit, failed: (String, Throwable) -> Unit): Any? {
        val context = try { enter() }
            catch (error: Exception) { failed("enter", error); null }
            catch (error: LinkageError) { failed("enter-link", error); null }
        var completed = false
        try {
            val original = proceed()
            completed = true
            return try { transform(context, original) }
                catch (error: Exception) { failed("transform", error); original }
                catch (error: LinkageError) { failed("transform-link", error); original }
        } finally {
            try { leave(context, completed) }
            catch (error: Exception) { failed("leave", error) }
            catch (error: LinkageError) { failed("leave-link", error) }
        }
    }
}

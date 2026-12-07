package com.forgetwolf.miquidass.hook.placement.anchor

/** Optional feedback/observation failures, including their reporters, cannot own the host call. */
internal object H4FailureIsolation {
    fun finish(cleanup: () -> Unit, complete: () -> Unit, observe: () -> Unit,
               failed: (String, Throwable) -> Unit) {
        attempt({ failed("cleanup", it) }, cleanup)
        attempt({ failed("complete", it) }, complete)
        attempt({ failed("observe", it) }, observe)
    }

    fun <T> attempt(failed: (Throwable) -> Unit = {}, action: () -> T): T? = try {
        action()
    } catch (error: Exception) {
        report(failed, error); null
    } catch (error: LinkageError) {
        report(failed, error); null
    }

    private fun report(failed: (Throwable) -> Unit, error: Throwable) {
        try { failed(error) }
        catch (_: Exception) { }
        catch (_: LinkageError) { }
    }
}

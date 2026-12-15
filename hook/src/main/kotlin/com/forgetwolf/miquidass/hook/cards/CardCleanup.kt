package com.forgetwolf.miquidass.hook.cards

/** Independent restoration/unhook steps must continue after a host contract fails. */
internal class CardCleanup(private val report: (String, Throwable) -> Unit) {
    fun run(name: String, action: () -> Unit) {
        try { action() }
        catch (error: Exception) { failed(name, error) }
        catch (error: LinkageError) { failed(name, error) }
    }

    private fun failed(name: String, error: Throwable) {
        try { report(name, error) }
        catch (_: Exception) { }
        catch (_: LinkageError) { }
    }
}

package com.forgetwolf.miquidass.hook.placement.anchor

/** One outstanding mode-refresh request. Host phase values remain owned by the host. */
internal class H4StateFeedbackPolicy {
    data class Ticket(val id: Long, val owner: Any, val expectedFullAod: Boolean)
    private data class Pending(val ticket: Ticket, var completed: Boolean, var submitting: Boolean = false)
    private var sequence = 0L
    private var pending: Pending? = null

    @Synchronized fun begin(owner: Any, expectedFullAod: Boolean): Ticket =
        Ticket(++sequence, owner, expectedFullAod).also { pending = Pending(it, false) }

    /** A newer screen supersedes the old intent even if resolving its owner fails. */
    fun beginResolvingOwner(expectedFullAod: Boolean, resolve: () -> Any): Ticket {
        val previous = current()
        val owner = try { resolve() }
            catch (error: Exception) { previous?.let(::cancel); throw error }
            catch (error: LinkageError) { previous?.let(::cancel); throw error }
        return begin(owner, expectedFullAod)
    }

    @Synchronized fun complete(ticket: Ticket, successful: Boolean) {
        val current = pending?.takeIf { it.ticket === ticket } ?: return
        if (successful) current.completed = true else pending = null
    }

    @Synchronized fun current(): Ticket? = pending?.ticket

    /** Reserve before emission: synchronous reentry cannot submit the same ticket twice. */
    @Synchronized fun reserve(ticket: Ticket, fullAod: Boolean, eligible: Boolean): Boolean {
        val current = pending?.takeIf { it.ticket === ticket } ?: return false
        if (!current.completed || current.submitting || !eligible || fullAod != ticket.expectedFullAod) return false
        current.submitting = true
        return true
    }

    /** Accepted means enqueued by the host, NOT that downstream mode calculation has finished. */
    @Synchronized fun submitted(ticket: Ticket, accepted: Boolean) {
        val current = pending?.takeIf { it.ticket === ticket } ?: return
        if (accepted) pending = null else current.submitting = false
    }

    @Synchronized fun cancel(ticket: Ticket) {
        if (pending?.ticket === ticket) pending = null
    }

    @Synchronized fun clear() { pending = null }
}

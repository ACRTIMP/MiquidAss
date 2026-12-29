package com.forgetwolf.miquidass.hook.placement.anchor

/** Design prototype only. No runtime hook instantiates this model. */
internal class H4SpaceRecoveryModel {
    enum class Intent { LIST, NUMBER }
    enum class Phase { LOCKSCREEN, OCCLUDED, FULL_AOD, BOUNCER }
    enum class Stage { WAITING, RESERVED, ENQUEUED, CONSUMING }

    /** An actual retained StateFlow object, never just a transform result. */
    class Publication(val owner: Any, val generation: Long, val rootTop: Int, val localTop: Int,
                      val source: Any = owner, val bottom: Int = 1878, val animated: Boolean = false)
    /** Calculation is evidence about source eligibility; it does not replace StateFlow state. */
    class Candidate(val state: Publication)
    class BottomPass internal constructor(val publication: Publication, internal val revision: Long)
    data class Snapshot(val publication: Publication, val intent: Intent, val own: Int)
    class Request(val id: Long, val snapshot: Snapshot, val afterGeneration: Long)
    class Submission(val request: Request, val publication: Publication, val position: H4PositionPolicy.Position)
    data class Readiness(val phase: Phase, val defaultList: Boolean, val idle: Boolean,
                         val range: Int, val currentIntent: Intent)

    private var sequence = 0L
    private var owner: Any? = null
    private var last: Snapshot? = null
    private var publication: Publication? = null
    private var applied: Publication? = null
    private var topOwner: Publication? = null
    private var bottomOwner: Publication? = null
    private var effectiveBottom: Int? = null
    private var layoutRevision = 0L
    private var candidate: Candidate? = null
    private var pending: Request? = null
    private var submission: Submission? = null
    private var stage = Stage.WAITING

    fun current() = pending
    fun stage() = stage.takeIf { pending != null }

    /** Called only for an actual managed, settled layout. Polluted host own is never saved here. */
    fun settled(snapshot: Snapshot): Boolean {
        val p = snapshot.publication
        if (pending != null || snapshot.own < 0 || !valid(p)) return false
        if (owner !== p.owner) {
            cancel()
            owner = p.owner
            last = null
            publication = null
            applied = null
        }
        val current = publication
        if (current != null && (p.generation < current.generation ||
                (p.generation == current.generation && p !== current))) return false
        last = snapshot
        publication = p
        applied = p
        topOwner = p
        bottomOwner = p
        effectiveBottom = p.bottom
        layoutRevision++
        return true
    }

    /** A boundary without managed history must not invent a recovery request. */
    fun invalidate(expectedOwner: Any): Request? {
        if (owner !== expectedOwner) return null
        val snapshot = pending?.snapshot ?: last ?: return null
        val fresh = Request(++sequence, snapshot,
            publication?.generation ?: snapshot.publication.generation)
        pending = fresh
        submission = null
        applied = null
        candidate = null
        layoutRevision++ // Do not accept a bottom scope opened before this loss window.
        stage = Stage.WAITING
        return fresh
    }

    fun published(p: Publication): Boolean {
        if (owner !== p.owner || !valid(p)) return false
        val old = publication
        if (old != null && (p.generation < old.generation ||
                (p.generation == old.generation && p !== old))) return false
        if (p === old) return true
        publication = p
        applied = null
        topOwner = null
        bottomOwner = null
        effectiveBottom = null
        layoutRevision++
        candidate = null
        submission = null // An old queued/consuming submission no longer authorizes a write.
        stage = Stage.WAITING
        return true
    }

    /** The future adapter must prove this association; numeric equality alone cannot supply it. */
    fun layoutApplied(p: Publication, actualPadding: Int): Boolean {
        if (publication !== p || p.localTop != actualPadding) return false
        if (pending?.let { p.generation <= it.afterGeneration } == true) return false
        applied = p
        topOwner = p
        bottomOwner = p
        effectiveBottom = p.bottom
        layoutRevision++
        return true
    }

    /** An authenticated onLayout scope owns bottom only, never the top application. */
    fun beginBottomLayout(currentState: Publication): BottomPass? {
        if (publication !== currentState) return null
        applied = null
        bottomOwner = null
        effectiveBottom = null
        submission = null
        stage = Stage.WAITING
        return BottomPass(currentState, ++layoutRevision)
    }

    fun finishBottomLayout(pass: BottomPass, currentState: Publication, actual: Int,
                           expectedEffective: Int, environment: Any, successful: Boolean): Boolean {
        val p = pass.publication
        if (!successful || layoutRevision != pass.revision || publication !== p || currentState !== p ||
            environment !== p.source || actual != expectedEffective || actual < 0) return false
        bottomOwner = p
        effectiveBottom = actual
        layoutRevision++ // A duplicate or outer nested completion cannot acknowledge again.
        return true
    }

    fun calculated(c: Candidate): Boolean {
        if (c.state.owner !== owner || !valid(c.state)) return false
        candidate = c
        return true
    }

    /** Any uncorrelated padding/bottom write revokes ownership, even if its value is equal. */
    fun layoutWrittenOutsidePublication() {
        topOwner = null
        bottomOwner = null
        effectiveBottom = null
        layoutRevision++
        applied = null
        submission = null
        stage = Stage.WAITING
    }

    /**
     * No collector replay: revalidate the retained object only while its original layout lease
     * survives. The adapter must observe every padding/bottom writer and sample currentState
     * from the actual Flow on the main thread. Otherwise this path must remain disabled.
     */
    fun revalidateRetained(request: Request, currentState: Publication, c: Candidate,
                           actualPadding: Int, actualBottom: Int, ready: Readiness): Boolean {
        val p = publication ?: return false
        val next = c.state
        if (pending !== request || stage != Stage.WAITING || currentState !== p ||
            topOwner !== p || bottomOwner !== p || candidate !== c || !ready.defaultList || !ready.idle ||
            ready.phase != Phase.LOCKSCREEN || ready.currentIntent != request.snapshot.intent ||
            next.generation <= request.afterGeneration ||
            next.owner !== p.owner || next.source !== p.source ||
            next.rootTop != p.rootTop || next.localTop != p.localTop ||
            next.bottom != p.bottom || next.animated != p.animated ||
            actualPadding != p.localTop || actualBottom != effectiveBottom) return false
        applied = p
        return true
    }

    fun reserve(ready: Readiness): Submission? {
        val request = pending ?: return null
        if (superseded(ready, request)) {
            cancel()
            return null
        }
        if (stage != Stage.WAITING || !ready.idle || ready.range < 0 ||
            ready.phase != Phase.LOCKSCREEN || ready.currentIntent != request.snapshot.intent) return null
        // NUMBER coordinates and FULL_AOD endpoints are deliberately not guessed by this prototype.
        if (request.snapshot.intent != Intent.LIST) return null
        val p = publication?.takeIf { applied === it && it.owner === owner } ?: return null
        // applied is either a new collector acknowledgement or request-scoped retained proof.
        val desired = request.snapshot.own.coerceAtMost(ready.range)
        val target = (p.rootTop.toLong() - desired.toLong()).toFloat()
        if (!H4PositionPolicy.validTarget(target) ||
            (p.rootTop.toFloat() - target).toDouble() != desired.toDouble()) return null
        val result = Submission(request, p, H4PositionPolicy.Position(p.rootTop, target, desired))
        submission = result
        stage = Stage.RESERVED
        return result
    }

    /** Accepted means queued, never completed. Consumer may run synchronously inside tryEmit. */
    fun submitted(s: Submission, accepted: Boolean) {
        if (!matches(s) || stage != Stage.RESERVED) return
        if (accepted) stage = Stage.ENQUEUED else {
            submission = null
            stage = Stage.WAITING
        }
    }

    /** Recheck at the actual owned consumer, before submitting either target or origin. */
    fun beginConsumer(s: Submission, ready: Readiness): H4PositionPolicy.Position? {
        if (!matches(s) || stage !in setOf(Stage.RESERVED, Stage.ENQUEUED)) return null
        if (!ready.defaultList || !ready.idle || ready.phase != Phase.LOCKSCREEN ||
            ready.currentIntent != s.request.snapshot.intent || ready.range < s.position.desiredOwn) {
            // This is a known consumer rejection, not an unobserved queued request.
            cancel()
            return null
        }
        stage = Stage.CONSUMING
        return s.position
    }

    /** This acknowledgement belongs to one actual consumer, not its emitter. */
    fun completed(s: Submission, successful: Boolean) {
        if (!matches(s) || stage != Stage.CONSUMING) return
        if (successful) last = Snapshot(s.publication, s.request.snapshot.intent, s.position.desiredOwn)
        else last = null // Do not build the next request from a failed/partially applied position.
        pending = null
        submission = null
        stage = Stage.WAITING
    }

    /** New gesture/click/screen ownership, settings, unlock or owner replacement wins. */
    fun cancel() {
        pending = null
        submission = null
        last = null
        applied = null
        topOwner = null
        bottomOwner = null
        effectiveBottom = null
        layoutRevision++
        candidate = null
        stage = Stage.WAITING
    }

    private fun matches(s: Submission) = pending === s.request && submission === s &&
        publication === s.publication && applied === s.publication && owner === s.publication.owner

    private fun superseded(ready: Readiness, request: Request) = !ready.defaultList ||
        ready.currentIntent != request.snapshot.intent || ready.phase == Phase.BOUNCER ||
        ready.phase == Phase.FULL_AOD

    private fun valid(p: Publication) = p.generation > 0 && p.rootTop > 0 && p.localTop >= 0
}

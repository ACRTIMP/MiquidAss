package com.forgetwolf.miquidass.hook.scroll.p0

/** Per-thread, per-framework-loader evidence cache. Class resolution never initializes a class. */
internal class P0FrameworkFrames(
    val loader: ClassLoader?,
    val hostLoader: ClassLoader?,
    val moduleLoader: ClassLoader?,
    private val limit: Int = 128,
) {
    enum class Verdict(val reason: String) {
        OWNED("framework_loader_owned"), DIFFERENT("different_loader"),
        MISSING("resolution_failed"), UNAVAILABLE("framework_loader_unavailable"),
        UNISOLATED("framework_loader_not_isolated"), LIMIT("framework_cache_limit"),
        REENTRY("framework_resolution_reentry")
    }
    private val cache = linkedMapOf<String, Verdict>()
    private var resolving = false
    var resolutionAttempts = 0
        private set
    var cacheHits = 0
        private set
    val cacheSize get() = cache.size
    val isolated get() = loader != null && loader !== hostLoader && loader !== moduleLoader
    fun ownedNames(): List<String> = cache.filterValues { it == Verdict.OWNED }.keys.toList()

    fun classify(name: String): Verdict {
        if (loader == null) return Verdict.UNAVAILABLE
        if (!isolated) return Verdict.UNISOLATED
        cache[name]?.let { cacheHits++; return it }
        if (resolving) return Verdict.REENTRY
        if (cache.size >= limit) return Verdict.LIMIT
        resolving = true
        val result = try {
            resolutionAttempts++
            if (Class.forName(name, false, loader).classLoader === loader) Verdict.OWNED else Verdict.DIFFERENT
        } catch (_: Exception) { Verdict.MISSING }
        catch (_: LinkageError) { Verdict.MISSING }
        finally { resolving = false }
        cache[name] = result // Negative results are also cached; no repeated hot-path resolution.
        return result
    }
}

package com.forgetwolf.miquidass.hook

import android.os.Build
import com.forgetwolf.miquidass.hook.fix.WallpaperTargetFix
import com.forgetwolf.miquidass.hook.fix.LockscreenFingerprintIconHook
import com.forgetwolf.miquidass.hook.fix.MaskStartupHook
import com.forgetwolf.miquidass.hook.fix.color.NativeColorRecoveryHook
import com.forgetwolf.miquidass.core.Configuration
import com.forgetwolf.miquidass.core.SettingsSnapshot
import com.forgetwolf.miquidass.hook.engine.BaseHook
// Retained for source comparison; no longer installed.
// import com.forgetwolf.miquidass.hook.placement.Hyper3PlacementHook
import com.forgetwolf.miquidass.hook.placement.anchor.H4AnchorHook
import com.forgetwolf.miquidass.hook.placement.anchor.NativeMotionExperimentHook
import com.forgetwolf.miquidass.hook.diagnostics.ClockStateDiagnostics
import com.forgetwolf.miquidass.hook.diagnostics.GeometryTraceDiagnostics
import com.forgetwolf.miquidass.hook.diagnostics.NumberResetDiagnostics
import com.forgetwolf.miquidass.hook.diagnostics.NotificationIdentityDiag
import com.forgetwolf.miquidass.hook.diagnostics.NotificationTemplateDiag
import com.forgetwolf.miquidass.hook.diagnostics.HeadsUpLifecycleDiag
import com.forgetwolf.miquidass.hook.diagnostics.WallpaperDiag
import com.forgetwolf.miquidass.hook.diagnostics.WallpaperStartupDiag
import com.forgetwolf.miquidass.hook.cards.Hyper3NativeCardHook
import com.forgetwolf.miquidass.hook.scroll.KeyguardScrollHook
// import com.forgetwolf.miquidass.hook.scroll.p0.P0StageOneHook
// import com.forgetwolf.miquidass.hook.scroll.p0.P0ContentHook
// Paused with the expand auto-scroll feature; see the install block below.
// import com.forgetwolf.miquidass.hook.scroll.expand.ExpandVisibilityHook
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface.PackageReadyParam

class ModuleEntry : XposedModule() {
    private var initialized = false
    private var installed: AutoCloseable? = null
    private var diagnostics: AutoCloseable? = null
    private var geometryDiagnostics: AutoCloseable? = null
    private var numberResetDiagnostics: AutoCloseable? = null
    private var wallpaperDiag: AutoCloseable? = null
    private var wallpaperStartupDiag: AutoCloseable? = null
    private var wallpaperFix: AutoCloseable? = null
    private var fingerprintIcon: AutoCloseable? = null
    private var maskStartup: AutoCloseable? = null
    private var colorRecovery: AutoCloseable? = null
    private var notificationIdentity: AutoCloseable? = null
    private var notificationTemplates: AutoCloseable? = null
    private var headsUpLifecycle: AutoCloseable? = null
    private var disableScroll: AutoCloseable? = null
    private var nativeCards: AutoCloseable? = null
    private var p0Experiment: AutoCloseable? = null
    private var expandVisibility: AutoCloseable? = null

    override fun onPackageReady(param: PackageReadyParam) {
        if (initialized || !param.isFirstPackage || param.packageName != "com.android.systemui") return
        initialized = true
        val engine = BaseHook(this)
        val audit = HookAuditProfile.parse(BuildConfig.HOOK_AUDIT_PROFILE)
        android.util.Log.i("MiquidAssDiag", "hookAuditProfile=$audit")
        // No preferences, host lookup or hooks in the module-loading control.
        if (audit == HookAuditProfile.ENTRY_ONLY) return
        android.util.Log.i("MiquidAssDiag", "alpha16 entered SystemUI; sdk=${Build.VERSION.SDK_INT}")
        try {
            // Install before placement/configuration can resolve host dependencies during startup.
            if (audit.diagnostics && Build.VERSION.SDK_INT == 37) {
                try { wallpaperStartupDiag = WallpaperStartupDiag(engine).install(param.classLoader) }
                catch (error: Exception) { engine.failure("wallpaper-startup.initialize", error) }
                catch (error: LinkageError) { engine.failure("wallpaper-startup.link", error) }
                try {
                    wallpaperDiag = WallpaperDiag(engine).install(param.classLoader)
                    android.util.Log.i("MiquidAssDiag", "alpha16 wallpaperDiagInstalled=${wallpaperDiag != null}")
                } catch (error: Exception) {
                    engine.failure("wallpaper-diagnostics.initialize", error)
                } catch (error: LinkageError) {
                    engine.failure("wallpaper-diagnostics.link", error)
                }
            }
            val preferences = getRemotePreferences(Configuration.GROUP)
            val snapshot = SettingsSnapshot.decode(preferences.all)
            android.util.Log.i("MiquidAssDiag", "alpha16 configuration topDown=${snapshot.topDown} nativeCards=${snapshot.legacyNative} disableScroll=${snapshot.disableKeyguardScroll} whiteTextFix=${snapshot.lockscreenWhiteTextFix}")
            engine.log("loaded; sdk=${Build.VERSION.SDK_INT}; requested=$snapshot; configuration is latched until SystemUI restart")
            engine.log("p0 requestedStage=${BuildConfig.P0_STAGE} topDown=${snapshot.topDown}; legacyStageIgnored=true; placementRoute=${if (snapshot.nativeMotionExperiment) "NATIVE_MOTION_EXPERIMENT" else "H4_ANCHOR"}")
            if (audit.placement && snapshot.topDown && Build.VERSION.SDK_INT == 37) {
                // 2026-12-05: H4 capacity/compact/content/stacking + top anchor inputs.
                // Old H3 capacity and P0 A/F/W are retained below, but cannot run together.
                val effectiveDisableScroll = audit.otherFeatures && snapshot.disableKeyguardScroll
                engine.log("hookAuditProfile=$audit effectiveDisableScroll=$effectiveDisableScroll")
                // Install before placement can resolve any lazy host dependencies.
                try { maskStartup = MaskStartupHook(engine).install(param.classLoader) }
                catch (error: Exception) { engine.failure("mask-startup.initialize", error) }
                catch (error: LinkageError) { engine.failure("mask-startup.link", error) }
                try { installed = if (snapshot.nativeMotionExperiment)
                    NativeMotionExperimentHook(engine, effectiveDisableScroll).install(param.classLoader)
                else H4AnchorHook(engine, effectiveDisableScroll, audit.diagnostics).install(param.classLoader) }
                catch (error: Exception) { engine.failure("h4-anchor.initialize", error) }
                catch (error: LinkageError) { engine.failure("h4-anchor.link", error) }
                if (installed == null) { maskStartup?.close(); maskStartup = null }
                engine.log("placementRoute=${if (snapshot.nativeMotionExperiment) "NATIVE_MOTION_EXPERIMENT" else "H4_ANCHOR"} installed=${installed != null} legacyAFWInstalled=false")
                /* Retired installation path (do not enable alongside H4AnchorHook):
                val placement = Hyper3PlacementHook(engine)
                try { installed = placement.install(param.classLoader) }
                catch (error: Exception) { engine.failure("placement.initialize", error) }
                catch (error: LinkageError) { engine.failure("placement.link", error) }
                if (BuildConfig.P0_STAGE in 1..3 && installed != null) {
                    try {
                        val aHook = P0StageOneHook(engine, placement::p0Scope, snapshot.disableKeyguardScroll, snapshot.topDown, BuildConfig.P0_STAGE)
                        val aHandle = aHook.install(param.classLoader)
                        if (aHandle != null) {
                            if (BuildConfig.P0_STAGE == 1) p0Experiment = aHandle
                            else {
                                var fHandle: AutoCloseable? = null
                                try { fHandle = P0ContentHook(engine, aHook, BuildConfig.P0_STAGE, placement::p0DiagnosticFields).install(param.classLoader) }
                                finally { if (fHandle == null) aHandle.close() }
                                fHandle?.let { f -> p0Experiment = AutoCloseable { try { f.close() } finally { aHandle.close() } } }
                            }
                        }
                    } catch (error: Exception) { engine.failure("p0.initialize", error) }
                    catch (error: LinkageError) { engine.failure("p0.link", error) }
                }
                engine.log("p0 stage=${BuildConfig.P0_STAGE} enabledComponents=${if (p0Experiment == null) "none" else if (BuildConfig.P0_STAGE == 3) "AFW" else if (BuildConfig.P0_STAGE == 2) "AF" else "A"} " +
                    "installed=${p0Experiment != null} wProbeOnly=${BuildConfig.P0_STAGE == 2} wApplied=false")
                */
                // Paused 2026-12-04: with the module disabled, HyperOS 4 keyguard does not scroll
                // the list after a row/group is expanded (matches the !onKeyguard guard in
                // h4ass-dpsk.md 6.1). Keep the implementation for later, but do not install it
                // so expansion stays in place like native.
                // if (BuildConfig.P0_STAGE == 3 && p0Experiment != null && !snapshot.disableKeyguardScroll) {
                //     try { expandVisibility = ExpandVisibilityHook(engine, placement::keyguardOwner).install(param.classLoader) }
                //     catch (error: Exception) { engine.failure("expand.initialize", error) }
                //     catch (error: LinkageError) { engine.failure("expand.link", error) }
                // }
                engine.log("expand stage=3 paused=1 installed=${expandVisibility != null}; native-keyguard-has-no-expand-scroll")
            } else if (audit.placement && snapshot.topDown) {
                engine.log("placement: unsupported SDK; preserving system behavior")
            }
            if (audit.diagnostics && snapshot.topDown && Build.VERSION.SDK_INT == 37) {
                if (installed != null) {
                    try { numberResetDiagnostics = NumberResetDiagnostics(engine).install(param.classLoader) }
                    catch (error: Exception) { engine.failure("number-reset-diagnostics.initialize", error) }
                    catch (error: LinkageError) { engine.failure("number-reset-diagnostics.link", error) }
                }
                // Also install in diagnostics-only builds, without secretly enabling placement.
                // Separate transaction: optional observation cannot roll back placement hooks.
                android.util.Log.i("MiquidAssDiag", "alpha16 placementInstalled=${installed != null}; starting diagnostic installation")
                try { diagnostics = ClockStateDiagnostics(engine).install(param.classLoader, installed != null) }
                catch (error: Exception) {
                    android.util.Log.w("MiquidAssDiag", "Diagnostic initialization failed: ${error.javaClass.simpleName}; placement unchanged")
                    engine.failure("diagnostics.initialize", error)
                }
                catch (error: LinkageError) {
                    android.util.Log.w("MiquidAssDiag", "Diagnostic linkage failed: ${error.javaClass.simpleName}; placement unchanged")
                    engine.failure("diagnostics.link", error)
                }
                // Independent observation; cannot roll back or modify placement.
                try { geometryDiagnostics = GeometryTraceDiagnostics(engine).install(param.classLoader) }
                catch (error: Exception) { engine.failure("geometry-diagnostics.initialize", error) }
                catch (error: LinkageError) { engine.failure("geometry-diagnostics.link", error) }
            }
            if (audit.otherFeatures && Build.VERSION.SDK_INT == 37) {
                try { wallpaperFix = WallpaperTargetFix(engine, snapshot.wallpaperFix).install(param.classLoader) }
                catch (error: Exception) { engine.failure("wallpaper-fix.initialize", error) }
                catch (error: LinkageError) { engine.failure("wallpaper-fix.link", error) }

            }
            // Independent feature; isolation profiles install no repair hooks.
            if (audit.otherFeatures && snapshot.hideLockscreenFingerprint && Build.VERSION.SDK_INT == 37) {
                try { fingerprintIcon = LockscreenFingerprintIconHook(engine).install(param.classLoader) }
                catch (error: Exception) { engine.failure("fingerprint-icon.initialize", error) }
                catch (error: LinkageError) { engine.failure("fingerprint-icon.link", error) }
                engine.log("fingerprintIconInstalled=${fingerprintIcon != null}")
            }
            if (audit.otherFeatures && snapshot.lockscreenWhiteTextFix && Build.VERSION.SDK_INT == 37) {
                try { colorRecovery = NativeColorRecoveryHook(engine, audit.diagnostics).install(param.classLoader) }
                catch (error: Exception) { engine.failure("native-color.initialize", error) }
                catch (error: LinkageError) { engine.failure("native-color.link", error) }
                engine.log("nativeColorRecoveryInstalled=${colorRecovery != null}; route=host-content-rebind")
            }
            if (audit.otherFeatures && snapshot.disableKeyguardScroll && Build.VERSION.SDK_INT == 37) {
                try {
                    disableScroll = KeyguardScrollHook(engine).install(param.classLoader)
                    android.util.Log.i("MiquidAssDiag", "alpha16 keyguardScrollInstalled=${disableScroll != null}")
                }
                catch (error: Exception) { engine.failure("keyguard-scroll.initialize", error) }
                catch (error: LinkageError) { engine.failure("keyguard-scroll.link", error) }
            }
            if (audit.otherFeatures && snapshot.legacyNative && Build.VERSION.SDK_INT == 37) {
                try {
                    nativeCards = Hyper3NativeCardHook(engine).install(param.classLoader)
                    android.util.Log.i("MiquidAssDiag", "alpha16 nativeCardsInstalled=${nativeCards != null}")
                } catch (error: Exception) {
                    engine.failure("native-cards.initialize", error)
                } catch (error: LinkageError) {
                    engine.failure("native-cards.link", error)
                }
            } else if (audit.otherFeatures && snapshot.legacyNative) {
                engine.log("native cards: unsupported SDK; preserving system behavior")
            }
            if (audit.diagnostics && Build.VERSION.SDK_INT == 37) {
                // Identity-only probe: package/key/channel/group summary, wrapper and chevron class.
                try { notificationTemplates = NotificationTemplateDiag(engine).install(param.classLoader) }
                catch (error: Exception) { engine.failure("template-diagnostics.initialize", error) }
                catch (error: LinkageError) { engine.failure("template-diagnostics.link", error) }
                try { headsUpLifecycle = HeadsUpLifecycleDiag(engine).install(param.classLoader) }
                catch (error: Exception) { engine.failure("hun-diagnostics.initialize", error) }
                catch (error: LinkageError) { engine.failure("hun-diagnostics.link", error) }
                try {
                    notificationIdentity = NotificationIdentityDiag(engine).install(param.classLoader)
                    android.util.Log.i("MiquidAssDiag", "alpha16 cardIdentityInstalled=${notificationIdentity != null}")
                } catch (error: Exception) {
                    engine.failure("card-identity.initialize", error)
                } catch (error: LinkageError) {
                    engine.failure("card-identity.link", error)
                }
            }
        } catch (error: Exception) {
            android.util.Log.w("MiquidAssDiag", "Module initialization failed: ${error.javaClass.simpleName}")
            engine.failure("module.initialize", error)
        } catch (error: LinkageError) {
            android.util.Log.w("MiquidAssDiag", "Module linkage failed: ${error.javaClass.simpleName}")
            engine.failure("module.link", error)
        }
    }
}

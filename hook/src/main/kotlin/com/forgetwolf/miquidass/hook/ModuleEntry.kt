package com.forgetwolf.miquidass.hook

import android.os.Build
import com.forgetwolf.miquidass.core.Configuration
import com.forgetwolf.miquidass.core.SettingsSnapshot
import com.forgetwolf.miquidass.hook.engine.BaseHook
import com.forgetwolf.miquidass.hook.placement.Hyper3PlacementHook
import com.forgetwolf.miquidass.hook.diagnostics.ClockStateDiagnostics
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface.PackageReadyParam

class ModuleEntry : XposedModule() {
    private var initialized = false
    private var installed: AutoCloseable? = null
    private var diagnostics: AutoCloseable? = null

    override fun onPackageReady(param: PackageReadyParam) {
        if (initialized || !param.isFirstPackage || param.packageName != "com.android.systemui") return
        initialized = true
        val engine = BaseHook(this)
        android.util.Log.i("MiquidAssDiag", "alpha07 entered SystemUI; sdk=${Build.VERSION.SDK_INT}")
        try {
            val preferences = getRemotePreferences(Configuration.GROUP)
            val snapshot = SettingsSnapshot.decode(preferences.all)
            android.util.Log.i("MiquidAssDiag", "alpha07 configuration topDown=${snapshot.topDown}")
            engine.log("loaded; sdk=${Build.VERSION.SDK_INT}; requested=$snapshot; configuration is latched until SystemUI restart")
            if (snapshot.topDown && Build.VERSION.SDK_INT == 37) {
                installed = Hyper3PlacementHook(engine).install(param.classLoader)
                // Separate transaction: optional observation cannot roll back placement hooks.
                android.util.Log.i("MiquidAssDiag", "alpha07 placementInstalled=${installed != null}; starting diagnostic installation")
                try { diagnostics = ClockStateDiagnostics(engine).install(param.classLoader, installed != null) }
                catch (error: Exception) {
                    android.util.Log.w("MiquidAssDiag", "Diagnostic initialization failed: ${error.javaClass.simpleName}; placement unchanged")
                    engine.failure("diagnostics.initialize", error)
                }
                catch (error: LinkageError) {
                    android.util.Log.w("MiquidAssDiag", "Diagnostic linkage failed: ${error.javaClass.simpleName}; placement unchanged")
                    engine.failure("diagnostics.link", error)
                }
            } else if (snapshot.topDown) {
                engine.log("placement: unsupported SDK; preserving system behavior")
            }
            if (snapshot.legacyNative) engine.log("legacy templates: unavailable; preserving system cards")
        } catch (error: Exception) {
            android.util.Log.w("MiquidAssDiag", "Module initialization failed: ${error.javaClass.simpleName}")
            engine.failure("module.initialize", error)
        } catch (error: LinkageError) {
            android.util.Log.w("MiquidAssDiag", "Module linkage failed: ${error.javaClass.simpleName}")
            engine.failure("module.link", error)
        }
    }
}

package com.forgetwolf.miquidass.hook

import android.os.Build
import com.forgetwolf.miquidass.core.Configuration
import com.forgetwolf.miquidass.core.SettingsSnapshot
import com.forgetwolf.miquidass.hook.engine.BaseHook
import com.forgetwolf.miquidass.hook.placement.TopDownPlacementHook
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface.PackageReadyParam

class ModuleEntry : XposedModule() {
    private var initialized = false
    private var installed: AutoCloseable? = null

    override fun onPackageReady(param: PackageReadyParam) {
        if (initialized || !param.isFirstPackage || param.packageName != "com.android.systemui") return
        initialized = true
        val engine = BaseHook(this)
        try {
            val preferences = getRemotePreferences(Configuration.GROUP)
            val snapshot = SettingsSnapshot.decode(preferences.all)
            engine.log("loaded; sdk=${Build.VERSION.SDK_INT}; requested=$snapshot; configuration is latched until SystemUI restart")
            if (snapshot.topDown && Build.VERSION.SDK_INT == 37) {
                installed = TopDownPlacementHook(engine, snapshot).install(param.classLoader)
            } else if (snapshot.topDown) {
                engine.log("placement: unsupported SDK; preserving system behavior")
            }
            if (snapshot.legacyNative) engine.log("legacy templates: unavailable in alpha01; preserving system cards")
        } catch (error: Exception) {
            engine.failure("module.initialize", error)
        } catch (error: LinkageError) {
            engine.failure("module.link", error)
        }
    }
}

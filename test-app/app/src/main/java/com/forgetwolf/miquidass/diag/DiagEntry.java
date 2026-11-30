package com.forgetwolf.miquidass.diag;

import android.os.Bundle;
import android.util.Log;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModuleInterface.PackageReadyParam;

/**
 * Diagnostic-only LSPosed module.
 *
 * It installs observation hooks and never changes arguments or return values. The only
 * output is logcat (tag: MiquidAssDiag) plus the LSPosed module log.
 */
public final class DiagEntry extends XposedModule {
    private static final String TAG = "MiquidAssDiag";

    @Override
    public void onPackageReady(PackageReadyParam param) {
        if (!param.isFirstPackage() || !"com.android.systemui".equals(param.getPackageName())) {
            return;
        }
        ClassLoader cl = param.getClassLoader();
        log("loaded; sdk=" + android.os.Build.VERSION.SDK_INT + "; package=" + param.getPackageName());
        installAll(cl);
        log("all hook attempts finished");
    }

    private void installAll(ClassLoader cl) {
        install(cl,
                "com.android.systemui.keyguard.KeyguardViewMediator",
                "setShowingLocked",
                new Class<?>[]{boolean.class, boolean.class, String.class},
                "setShowingLocked",
                chain -> {
                    Object self = chain.getThisObject();
                    List<Object> a = chain.getArgs();
                    log("setShowingLocked.before showing=" + a.get(0)
                            + " aod=" + a.get(1)
                            + " reason=" + a.get(2)
                            + " mShowing=" + field(self, "mShowing")
                            + " mAodShowing=" + field(self, "mAodShowing")
                            + " mDozing=" + field(self, "mDozing")
                            + " mOccluded=" + field(self, "mOccluded"));
                    try {
                        Object result = chain.proceed();
                        log("setShowingLocked.after mShowing=" + field(self, "mShowing")
                                + " mAodShowing=" + field(self, "mAodShowing"));
                        return result;
                    } catch (Throwable t) {
                        log("setShowingLocked.throw " + t);
                        throw t;
                    }
                });

        install(cl,
                "com.android.keyguard.injector.KeyguardViewMediatorInjector$updateActivityLockScreenState$1",
                "run",
                new Class<?>[]{},
                "updateActivityLockScreenState.run",
                chain -> {
                    Object self = chain.getThisObject();
                    Object injector = field(self, "this$0");
                    log("updateActivityLockScreenState.before showing=" + field(self, "$showing")
                            + " aod=" + field(self, "$aodShowing")
                            + " reason=" + field(self, "$reason")
                            + " mKeyguardShowing=" + field(injector, "mKeyguardShowing")
                            + " needDelay=" + needDelay(injector));
                    try {
                        Object result = chain.proceed();
                        log("updateActivityLockScreenState.after mKeyguardShowing="
                                + field(injector, "mKeyguardShowing"));
                        return result;
                    } catch (Throwable t) {
                        log("updateActivityLockScreenState.throw " + t);
                        throw t;
                    }
                });

        install(cl,
                "com.android.keyguard.wallpaper.MiuiKeyguardWallPaperManager",
                "needDelaySetWallPaper",
                new Class<?>[]{},
                "needDelaySetWallPaper",
                chain -> {
                    Object result = chain.proceed();
                    log("needDelaySetWallPaper.result=" + result);
                    return result;
                });

        install(cl,
                "com.miui.keyguard.biometrics.MiuiBiometricUnlockController",
                "setWallpaperAsTarget",
                new Class<?>[]{boolean.class},
                "setWallpaperAsTarget",
                chain -> {
                    Object arg = chain.getArgs().get(0);
                    log("setWallpaperAsTarget.before arg=" + arg + " stack=" + stack());
                    try {
                        Object result = chain.proceed();
                        log("setWallpaperAsTarget.after arg=" + arg);
                        return result;
                    } catch (Throwable t) {
                        log("setWallpaperAsTarget.throw " + t);
                        throw t;
                    }
                });

        install(cl,
                "com.android.systemui.keyguard.KeyguardViewMediator",
                "doKeyguardLocked",
                new Class<?>[]{Bundle.class, boolean.class},
                "doKeyguardLocked",
                chain -> {
                    Object self = chain.getThisObject();
                    List<Object> a = chain.getArgs();
                    log("doKeyguardLocked.before bundle=" + a.get(0)
                            + " z=" + a.get(1)
                            + " mShowing=" + field(self, "mShowing")
                            + " mOccluded=" + field(self, "mOccluded"));
                    try {
                        Object result = chain.proceed();
                        log("doKeyguardLocked.after mShowing=" + field(self, "mShowing"));
                        return result;
                    } catch (Throwable t) {
                        log("doKeyguardLocked.throw " + t);
                        throw t;
                    }
                });

        install(cl,
                "com.android.systemui.keyguard.KeyguardViewMediator",
                "handleHide",
                new Class<?>[]{},
                "handleHide",
                chain -> {
                    Object self = chain.getThisObject();
                    log("handleHide.before mShowing=" + field(self, "mShowing")
                            + " mOccluded=" + field(self, "mOccluded")
                            + " stack=" + stack());
                    try {
                        Object result = chain.proceed();
                        log("handleHide.after");
                        return result;
                    } catch (Throwable t) {
                        log("handleHide.throw " + t);
                        throw t;
                    }
                });
    }

    private interface Action {
        Object run(XposedInterface.Chain chain) throws Throwable;
    }

    private void install(ClassLoader cl,
                         String className,
                         String methodName,
                         Class<?>[] parameterTypes,
                         String id,
                         Action action) {
        try {
            Class<?> cls = Class.forName(className, false, cl);
            Method method = cls.getDeclaredMethod(methodName, parameterTypes);
            method.setAccessible(true);
            hook(method).setId("miquidass.diag." + id).intercept(action::run);
            log("hook.ok " + id);
        } catch (Throwable t) {
            log("hook.fail " + id + " " + t);
        }
    }

    private static Object field(Object object, String name) {
        if (object == null) {
            return null;
        }
        Class<?> cls = object.getClass();
        while (cls != null) {
            try {
                Field f = cls.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(object);
            } catch (NoSuchFieldException e) {
                cls = cls.getSuperclass();
            } catch (Throwable t) {
                return "ERR:" + t;
            }
        }
        return null;
    }

    private static String needDelay(Object injector) {
        Object manager = field(injector, "miuiKeyguardWallPaperManager");
        if (manager == null) {
            return "null";
        }
        try {
            Method m = manager.getClass().getDeclaredMethod("needDelaySetWallPaper");
            m.setAccessible(true);
            return String.valueOf(m.invoke(manager));
        } catch (Throwable t) {
            return "ERR:" + t;
        }
    }

    private static String stack() {
        try {
            String[] lines = Log.getStackTraceString(new Throwable()).split("\n");
            StringBuilder sb = new StringBuilder();
            int count = Math.min(lines.length, 12);
            for (int i = 0; i < count; i++) {
                if (i > 0) sb.append(" | ");
                sb.append(lines[i].trim());
            }
            return sb.toString();
        } catch (Throwable t) {
            return "stack-error:" + t;
        }
    }

    private void log(String message) {
        Log.i(TAG, message);
        try {
            log(Log.INFO, TAG, message);
        } catch (Throwable ignored) {
            // Logcat is sufficient if the framework log bridge is unavailable.
        }
    }
}

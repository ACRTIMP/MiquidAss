package com.forgetwolf.miquidass.hook.fix

import android.content.Context
import android.graphics.Bitmap
import com.forgetwolf.miquidass.hook.engine.BaseHook
import java.lang.ref.WeakReference
import java.util.WeakHashMap
import java.util.concurrent.atomic.AtomicBoolean

/** Adapt only known FOD bitmap decodes, never visibility, touch, authentication or animation state. */
internal class LockscreenFingerprintIconHook(private val engine: BaseHook) {
    fun install(loader: ClassLoader): AutoCloseable? {
        val path = "com.miui.keyguard.biometrics.fod."
        val internal = loader.loadClass(path + "MiuiGxzwAnimView\$MiuiGxzwAnimViewInternal")
        val frame = loader.loadClass(path + "MiuiGxzwFrameAnimation")
        val manager = loader.loadClass(path + "MiuiGxzwAnimManager")
        val frameField = internal.getDeclaredField("mMiuiGxzwFrameAnimation").apply { isAccessible = true }
        val managerField = internal.getDeclaredField("mMiuiGxzwAnimManager").apply { isAccessible = true }
        val auth = manager.getDeclaredField("mKeyguardAuthen").apply { isAccessible = true }
        val enrolling = manager.getDeclaredField("mEnrolling").apply { isAccessible = true }
        val context = frame.getDeclaredField("mContext").apply { isAccessible = true }
        val decode = frame.getDeclaredMethod("decodeBitmap", Any::class.java, Boolean::class.javaPrimitiveType!!)
        check(frameField.type == frame && managerField.type == manager)
        check(auth.type == Boolean::class.javaPrimitiveType && enrolling.type == Boolean::class.javaPrimitiveType)
        check(Context::class.java.isAssignableFrom(context.type) && decode.returnType == Bitmap::class.java)
        // Decode runs on workers. Weak keys and values avoid retaining host views/contexts.
        val owners = WeakHashMap<Any, WeakReference<Any>>()
        val reported = AtomicBoolean()
        val constructor = internal.getDeclaredConstructor(Context::class.java, android.os.Handler::class.java)
        return engine.transaction("fingerprint-icon") {
            after(constructor, "owner") { chain, result ->
                val owner = chain.thisObject!!
                val renderer = requireNotNull(frameField.get(owner))
                val state = requireNotNull(managerField.get(owner))
                synchronized(owners) { owners[renderer] = WeakReference(state) }
                result
            }
            after(decode, "bitmap") { chain, result ->
                val bitmap = result as? Bitmap
                val id = chain.args[0] as? Int
                val renderer = chain.thisObject!!
                val state = synchronized(owners) { owners[renderer]?.get() }
                if (bitmap == null || id == null || state == null || !auth.getBoolean(state) || enrolling.getBoolean(state)) {
                    result
                } else {
                    val resources = (context.get(renderer) as Context).resources
                    if (!FingerprintIconPolicy.hide(true, false, resources.getResourcePackageName(id), resources.getResourceEntryName(id))) {
                        result
                    } else {
                        // Do not erase/recycle the host bitmap: it may be shared by the host.
                        Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888).apply {
                            density = bitmap.density
                            if (reported.compareAndSet(false, true)) engine.log("fingerprint-icon: first lockscreen bitmap hidden")
                        }
                    }
                }
            }
        }
    }
}

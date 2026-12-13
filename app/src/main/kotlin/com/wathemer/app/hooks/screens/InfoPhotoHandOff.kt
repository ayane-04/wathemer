// Full photo's hand-off to WhatsApp's photo viewer: the viewer's photo flies from the full photo as drawn and back onto it, a rectangle both ways.
package com.wathemer.app.hooks.screens

import android.app.Activity
import android.app.SharedElementCallback
import android.content.Intent
import android.graphics.Matrix
import android.graphics.RectF
import android.os.Bundle
import android.os.Parcelable
import android.os.SystemClock
import android.view.View
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.glass.activityOf
import com.wathemer.app.util.PhotoViewers
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedHelpers
import java.lang.ref.WeakReference

internal object InfoPhotoHandOff {

    private const val NAME = "screens/infoFullPhoto/viewer"

    private const val RECTANGLE = "$NAME/rectangle"

    /** WhatsApp hands the photo over and starts the viewer in one call, so a launch this long after is not the one that carries it. */
    private const val PENDING_MS = 1000L

    /** The page whose photo was handed over last, until the launch that carries it. */
    private var from: WeakReference<Activity>? = null

    private var at = 0L

    private var installed = false

    private val callback = object : SharedElementCallback() {
        override fun onMapSharedElements(names: MutableList<String>?, sharedElements: MutableMap<String, View>?) {
            val map = sharedElements ?: return
            try {
                take(map)
            } catch (t: Throwable) {
                HookLog.fail(NAME, t)
            }
        }

        // The flight view draws nothing and the viewer draws its own picture, so the framework's copy of the view is never needed.
        override fun onCaptureSharedElementSnapshot(sharedElement: View?, viewToGlobalMatrix: Matrix?, screenBounds: RectF?): Parcelable? =
            if (sharedElement != null && InfoFullPhoto.isFlightView(sharedElement)) null
            else super.onCaptureSharedElementSnapshot(sharedElement, viewToGlobalMatrix, screenBounds)
    }

    /** The launch hook, installed only with Full photo; every launch passes it, and only the one that carries the photo is changed. */
    fun install() {
        if (installed) return
        installed = true
        try {
            XposedHelpers.findAndHookMethod(
                Activity::class.java, "startActivityForResult", Intent::class.java, Int::class.javaPrimitiveType, Bundle::class.java,
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        try {
                            before(param)
                        } catch (t: Throwable) {
                            HookLog.fail(NAME, t)
                        }
                    }
                },
            )
            HookLog.arm(NAME, "Activity.startActivityForResult")
        } catch (t: Throwable) {
            HookLog.skip(NAME, "no hook on Activity.startActivityForResult, so the viewer keeps WhatsApp's round flight: $t")
        }
    }

    /** Listens to [a]'s next launches; a page's own listener is the one its launches read. */
    fun listen(a: Activity) {
        runCatching { a.setExitSharedElementCallback(callback) }.onFailure { HookLog.fail(NAME, it) }
    }

    /** Puts the flight view over the drawn photo where WhatsApp named a view of its small photo, as the framework maps the flight. */
    private fun take(map: MutableMap<String, View>) {
        for (key in map.keys.toList()) {
            val shared = map[key] ?: continue
            val a = activityOf(shared) ?: continue
            val ours = InfoFullPhoto.handOffFor(shared) ?: continue
            map[key] = ours
            from = WeakReference(a)
            at = SystemClock.uptimeMillis()
            HookLog.hit(NAME, "the photo viewer flies from the full photo")
        }
    }

    /** The launch that carries a handed-over photo takes WhatsApp's own rectangle for its flight. */
    private fun before(param: XC_MethodHook.MethodHookParam) {
        val a = param.thisObject as? Activity ?: return
        val f = from?.get() ?: return
        if (f !== a) return
        from = null
        if (SystemClock.uptimeMillis() - at > PENDING_MS) return
        val intent = param.args[0] as? Intent ?: return
        if (!PhotoViewers.takesRectangle(intent.component?.className, intent.hasExtra(PhotoViewers.RETURN_NAME))) return
        intent.putExtra(PhotoViewers.RECTANGULAR, true)
        intent.putExtra(PhotoViewers.CIRCULAR, false)
        HookLog.hit(RECTANGLE, intent.component?.shortClassName ?: "")
    }
}

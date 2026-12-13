// Swaps WhatsApp's logo on its notifications for the user's own, found by resource name and never by id; every other small icon stays.
package com.wathemer.app.hooks

import android.app.Application
import android.app.Notification
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import com.wathemer.app.settings.prefs.Prefs
import com.wathemer.app.util.NotifyIcon
import com.wathemer.app.util.NotifyIconCodec
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import java.lang.reflect.Method
import java.util.concurrent.ConcurrentHashMap

object NotificationLook {

    private val xprefs: ModulePrefs.WtPrefs by lazy { ModulePrefs.open() }

    @Volatile private var hostPackage = ""
    @Volatile private var resources: Resources? = null

    /** The hidden setter, found once; without it the field is written. */
    @Volatile private var setter: Method? = null

    /** Whether each small icon id is WhatsApp's logo, so the name is looked up once per id. */
    private val logoIds = ConcurrentHashMap<Int, Boolean>()

    /** The last saved text and what it decoded to, so a notification costs a comparison and no decode. */
    private class Held(val text: String, val bitmap: Bitmap?)

    @Volatile private var held: Held? = null

    /** Installed at start and always on: the choice is read as each notification is built, so a change needs no restart. */
    fun install(app: Application) {
        hostPackage = app.packageName
        resources = app.resources
        setter = runCatching { XposedHelpers.findMethodExact(Notification::class.java, "setSmallIcon", Icon::class.java) }.getOrNull()
        val hooks = XposedBridge.hookAllMethods(Notification.Builder::class.java, "build", object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                val notification = param.result as? Notification ?: return
                try {
                    restyle(notification)
                } catch (t: Throwable) {
                    HookLog.fail("notif/icon", t)
                }
            }
        })
        check(hooks.isNotEmpty()) { "no Notification.Builder.build to hook" }
    }

    private fun restyle(n: Notification) {
        xprefs.reload()
        val kind = NotifyIcon.kindOf(xprefs.getString(Prefs.KEY_NOTIF_ICON, ""))
        if (kind == NotifyIcon.Kind.STOCK) return
        val current = n.smallIcon ?: return
        if (!isLogo(current)) return
        val bitmap = bitmapFor(xprefs.getString(Prefs.KEY_NOTIF_ICON_MASK, "").orEmpty())
        if (bitmap == null) {
            HookLog.skip("notif/icon", "the saved picture is missing or does not read")
            return
        }
        // A new Icon each time: a parcel swaps an Icon's bitmap for a shared copy, so none is shared between notifications.
        val own = Icon.createWithBitmap(bitmap)
        val put = setter
        if (put != null) put.invoke(n, own) else XposedHelpers.setObjectField(n, "mSmallIcon", own)
        check(n.smallIcon === own) { "the small icon did not take" }
        n.extras.putBoolean(NotifyIcon.EXTRA_PREFER_SMALL_ICON, true)
        HookLog.hit("notif/icon", "${kind.name.lowercase()} over ${NotifyIcon.LOGO_ENTRY}")
    }

    private fun isLogo(icon: Icon): Boolean {
        if (icon.type != Icon.TYPE_RESOURCE) return false
        val res = resources ?: return false
        val id = icon.resId
        val pkg = icon.resPackage
        if (pkg != hostPackage) return false
        return logoIds.getOrPut(id) {
            try {
                NotifyIcon.isLogo(pkg, hostPackage, res.getResourceTypeName(id), res.getResourceEntryName(id))
            } catch (_: Resources.NotFoundException) {
                false
            }
        }
    }

    private fun bitmapFor(text: String): Bitmap? {
        val known = held
        if (known != null && known.text == text) return known.bitmap
        val made = NotifyIconCodec.decode(text)
        held = Held(text, made)
        return made
    }
}

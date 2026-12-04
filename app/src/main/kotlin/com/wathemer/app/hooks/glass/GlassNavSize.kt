// iOS style's tab bar at Apple's size: the bar as tall as Apple's, its labels Apple's semibold, the icons where Apple centres them.
package com.wathemer.app.hooks.glass

import android.graphics.Rect
import android.graphics.Typeface
import android.util.Log
import android.util.TypedValue
import android.view.MotionEvent
import android.view.TouchDelegate
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.wathemer.app.glass.GlassView
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.waId
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import java.lang.reflect.Method
import kotlin.math.roundToInt

internal object GlassNavSize {

    private const val BAR_CLASS = "com.whatsapp.ui.wds.components.bottombar.WDSBottomBar"

    /** WhatsApp Business inflates Material's own bar, never [BAR_CLASS]. */
    private const val MATERIAL_BAR_CLASS = "com.google.android.material.bottomnavigation.BottomNavigationView"

    /** Apple's bar, its row inset included. */
    private const val BAR_DP = 62f

    /** The icon box's top: Apple centres the icon this far down, less half of WhatsApp's box. */
    private const val ICON_TOP_DP = 9.7f

    /** Under the labels: Apple's column sits centred, so the label's box ends this far above the bar's bottom. */
    private const val LABEL_BOTTOM_DP = 11.4f

    /** Apple's tab labels, unscaled by the font size setting as Material's and Apple's both are. */
    private const val LABEL_DP = 10f

    private const val LABEL_WEIGHT = 600

    /** Apple's tabs stand this far in from the bar's ends, its gap plus half the pill's extra width, so an end tab's pill sits centred. */
    private const val ROW_IN_DP = 8f

    private val hookedClasses = HashSet<Class<*>>()
    private var smallId = 0
    private var largeId = 0
    private var homeBarId = 0
    private var loggedThrow = false

    /** Before the home screen inflates its bar, which takes its height from the minimum its constructor sets. */
    fun install(classLoader: ClassLoader) {
        if (!IOS_STYLE) return
        val cls = runCatching { XposedHelpers.findClass(BAR_CLASS, classLoader) }.getOrNull()
        if (cls == null) {
            HookLog.skip("glass/navSize", "the bottom bar class was not found")
        } else {
            hookShape(cls, false)
            HookLog.arm("glass/navSize")
        }
        // Builds that rename Material's bar have no such class, and their home bar is the one above.
        val material = runCatching { XposedHelpers.findClass(MATERIAL_BAR_CLASS, classLoader) }.getOrNull() ?: return
        hookShape(material, true)
        HookLog.arm("glass/navSize/material")
    }

    /** After every constructor of [cls]; [homeOnly] keeps a shared class to its own instances carrying the home bar's id. */
    private fun hookShape(cls: Class<*>, homeOnly: Boolean) {
        XposedBridge.hookAllConstructors(
            cls,
            object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val bar = param.thisObject as? View ?: return
                    try {
                        if (homeOnly && !isHomeBar(bar, cls)) return
                        shape(bar)
                    } catch (t: Throwable) {
                        failOnce(t)
                    }
                }
            },
        )
    }

    /** Exactly [cls], never a subclass (those are hooked on their own), carrying the home bar's id from the inflater. */
    private fun isHomeBar(bar: View, cls: Class<*>): Boolean {
        if (bar.javaClass !== cls) return false
        if (homeBarId == 0) homeBarId = bar.resources.waId("bottom_nav", bar.context.packageName)
        return homeBarId != 0 && bar.id == homeBarId
    }

    /** The bar's height, its tabs' padding and the row's ends; idempotent, and fine off the main thread before the bar attaches. */
    private fun shape(bar: View) {
        val d = bar.resources.displayMetrics.density
        bar.minimumHeight = (BAR_DP * d).roundToInt()
        callInt(bar, "setItemPaddingTop", (ICON_TOP_DP * d).roundToInt())
        callInt(bar, "setItemPaddingBottom", (LABEL_BOTTOM_DP * d).roundToInt())
        (bar as? ViewGroup)?.let { g ->
            menuOf(g)?.let { insetRow(it) }
            // Another module's own delegate is left alone.
            if (g.touchDelegate == null) g.touchDelegate = EndTabs(g)
        }
    }

    /** The bar's row of tabs: Material's menu view, its one child group. */
    private fun menuOf(bar: ViewGroup): ViewGroup? {
        for (i in 0 until bar.childCount) {
            val c = bar.getChildAt(i) as? ViewGroup ?: continue
            if (c is GlassView) continue
            return c
        }
        return null
    }

    /** The row stands in from both ends of the bar, and Material spreads the tabs over what is left. */
    private fun insetRow(menu: ViewGroup) {
        val px = (ROW_IN_DP * menu.resources.displayMetrics.density).roundToInt()
        val lp = menu.layoutParams as? ViewGroup.MarginLayoutParams ?: return
        if (lp.leftMargin == px && lp.rightMargin == px && lp.marginStart == px && lp.marginEnd == px) return
        lp.leftMargin = px
        lp.rightMargin = px
        lp.marginStart = px
        lp.marginEnd = px
        menu.layoutParams = lp
    }

    /** A touch in the bar's ends, outside every tab, goes to the end tab, as Apple's bar takes it; nothing passes to the chats behind. */
    private class EndTabs(private val bar: ViewGroup) : TouchDelegate(Rect(), bar) {
        private var target: View? = null

        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (event.actionMasked == MotionEvent.ACTION_DOWN) target = endTabAt(event.x)
            val t = target ?: return false
            val menu = t.parent as? View ?: return false
            // The event arrives in the bar's coordinates; the tab takes it in its own.
            val ox = (menu.left - bar.scrollX + t.left - menu.scrollX).toFloat()
            val oy = (menu.top - bar.scrollY + t.top - menu.scrollY).toFloat()
            event.offsetLocation(-ox, -oy)
            val handled = try {
                t.dispatchTouchEvent(event)
            } finally {
                event.offsetLocation(ox, oy)
            }
            val a = event.actionMasked
            if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) target = null
            return handled
        }

        /** The outermost tab on the side of [x], or null when [x] is over the row. */
        private fun endTabAt(x: Float): View? {
            val menu = menuOf(bar) ?: return null
            val left = (menu.left - bar.scrollX).toFloat()
            val right = (menu.right - bar.scrollX).toFloat()
            if (x >= left && x < right) return null
            var best: View? = null
            for (i in 0 until menu.childCount) {
                val c = menu.getChildAt(i) ?: continue
                if (c.visibility != View.VISIBLE || c.width <= 0 || !c.isEnabled) continue
                val b = best
                if (b == null || (x < left && c.left < b.left) || (x >= right && c.right > b.right)) best = c
            }
            return best
        }
    }

    private fun callInt(target: Any, name: String, value: Int) {
        val m = runCatching { target.javaClass.getMethod(name, Int::class.javaPrimitiveType) }.getOrNull() ?: return
        m.invoke(target, value)
    }

    /** One tab: its labels now, and again after every selection change, which restyles them. */
    fun armItem(item: View) {
        if (!IOS_STYLE) return
        if (smallId == 0) {
            val pkg = item.context.packageName
            smallId = item.resources.waId("navigation_bar_item_small_label_view", pkg)
            largeId = item.resources.waId("navigation_bar_item_large_label_view", pkg)
        }
        applyLabels(item)
        (item.parent as? ViewGroup)?.let { insetRow(it) }
        val m = setCheckedOf(item.javaClass) ?: return
        if (!hookedClasses.add(m.declaringClass)) return
        XposedBridge.hookMethod(
            m,
            object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val v = param.thisObject as? View ?: return
                    try {
                        applyLabels(v)
                    } catch (t: Throwable) {
                        failOnce(t)
                    }
                }
            },
        )
    }

    /** The first setChecked(boolean) declared below the framework, walking up from the tab's own class. */
    private fun setCheckedOf(cls: Class<*>): Method? {
        var c: Class<*>? = cls
        while (c != null && !c.name.startsWith("android.") && !c.name.startsWith("java.")) {
            val m = runCatching { c.getDeclaredMethod("setChecked", Boolean::class.javaPrimitiveType) }.getOrNull()
            if (m != null) return m
            c = c.superclass
        }
        return null
    }

    /** Both labels at Apple's size and weight, with no line height of their own; written only when they differ. */
    private fun applyLabels(item: View) {
        val px = LABEL_DP * item.resources.displayMetrics.density
        for (id in intArrayOf(smallId, largeId)) {
            if (id == 0) continue
            val tv = item.findViewById<View>(id) as? TextView ?: continue
            if (tv.textSize != px) tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, px)
            val tf = com.wathemer.app.hooks.FontSwap.weightBase(tv.typeface) ?: Typeface.DEFAULT
            if (tf.weight != LABEL_WEIGHT) tv.typeface = Typeface.create(tf, LABEL_WEIGHT, tf.isItalic)
            if (tv.lineSpacingExtra != 0f || tv.lineSpacingMultiplier != 1f) tv.setLineSpacing(0f, 1f)
        }
    }

    private fun failOnce(t: Throwable) {
        if (loggedThrow) return
        loggedThrow = true
        Log.w("WaThemer.NavSize", "tab bar sizing threw", t)
        HookLog.fail("glass/navSize", t)
    }
}

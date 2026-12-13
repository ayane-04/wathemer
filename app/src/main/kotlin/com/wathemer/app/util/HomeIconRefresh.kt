// Run as root in app_process for Refresh home screen, never inside the app: asks HyperOS to drop its styled copy of WhatsApp's icon and redraw its icons.
// HyperOS keeps these calls out of the SDK, so each is found by name and shape and may simply be missing.
package com.wathemer.app.util

import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.lang.reflect.Modifier

object HomeIconRefresh {

    /** The theme part HyperOS names when the icons of a theme change. */
    const val ICON_FLAG = 8L

    /** HyperOS's icon engine, the one its launcher styles every app icon through. */
    const val ICON_ENGINE = "miui.content.res.IconCustomizer"

    /** Where the theme message has lived; the first that loads is used. */
    val CONFIG_CLASSES: List<String> = listOf("android.content.res.MiuiConfiguration", "miui.content.res.MiuiConfiguration")

    /** Prints one line per step, in the shape HomeIcon.parseRefresh reads; the arguments are the packages whose styled icon is dropped. */
    @JvmStatic
    fun main(args: Array<String>) {
        for (pkg in args) println("WT refresh clear $pkg " + clear(ICON_ENGINE, pkg))
        println("WT refresh config " + config(CONFIG_CLASSES))
    }

    /** Drops the styled icon HyperOS keeps for [pkg]: "ok", "none" when there is no such call, or "fail" with why. */
    fun clear(engine: String, pkg: String): String {
        val cls = load(engine) ?: return "none"
        val m = findStatic(cls, "clearCustomizedIcons") { it.size == 1 && it[0] == String::class.java } ?: return "none"
        return call { m.invoke(null, pkg) }
    }

    /** Sends the theme message for icons through the first class in [names] that has it. */
    fun config(names: List<String>): String {
        for (name in names) {
            val cls = load(name) ?: continue
            val m = findStatic(cls, "sendThemeConfigurationChangeMsg") { it.size == 1 && it[0] in NUMBER_TYPES } ?: continue
            val arg: Any = if (m.parameterTypes[0] in LONG_TYPES) ICON_FLAG else ICON_FLAG.toInt()
            return call { m.invoke(null, arg) }
        }
        return "none"
    }

    private val LONG_TYPES: Set<Class<*>?> = setOf(Long::class.javaPrimitiveType, Long::class.javaObjectType)
    private val NUMBER_TYPES: Set<Class<*>?> = LONG_TYPES + setOf(Int::class.javaPrimitiveType, Int::class.javaObjectType)

    /** The static method of [cls] called [name] whose parameter types [fits] accepts, made callable; null when there is none. */
    fun findStatic(cls: Class<*>, name: String, fits: (Array<Class<*>>) -> Boolean): Method? = try {
        cls.declaredMethods.firstOrNull { it.name == name && Modifier.isStatic(it.modifiers) && fits(it.parameterTypes) }
            ?.also { it.isAccessible = true }
    } catch (_: Throwable) {
        null
    }

    private fun load(name: String): Class<*>? = try {
        Class.forName(name)
    } catch (_: Throwable) {
        null
    }

    /** "ok", or "fail" with the cause's class and message on one line. */
    private fun call(block: () -> Unit): String = try {
        block()
        "ok"
    } catch (t: Throwable) {
        val cause = (t as? InvocationTargetException)?.targetException ?: t
        ("fail " + cause.javaClass.simpleName + ": " + (cause.message ?: "")).replace('\n', ' ').trim()
    }
}

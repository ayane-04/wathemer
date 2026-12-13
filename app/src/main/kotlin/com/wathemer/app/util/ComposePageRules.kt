// When a WhatsApp Compose page's own fill gives way to the wallpaper, as rules the harness can hold without Android.
package com.wathemer.app.util

import java.lang.reflect.Field
import java.lang.reflect.Modifier
import java.util.IdentityHashMap

object ComposePageRules {

    /** FragmentTransaction's add command. */
    const val OP_ADD = 1

    /** FragmentTransaction's replace command. */
    const val OP_REPLACE = 2

    private const val FUNCTION0 = "kotlin.jvm.functions.Function0"
    private const val FUNCTION3 = "kotlin.jvm.functions.Function3"
    private const val TEXT = "java.lang.String"
    private val PRIMITIVES = setOf("int", "long", "float", "double", "boolean", "byte", "short", "char", "void")

    /** Packages whose objects never lead to a Compose owner, so the walk does not open them. */
    private val SEALED = listOf("java.", "javax.", "kotlin.", "kotlinx.", "android.", "dalvik.", "sun.", "jdk.")

    /** The ARGB of a packed Compose colour in sRGB, whose low half is empty; null for any other colour space. */
    fun srgbArgb(packed: Long): Int? = if ((packed and 0xFFFFFFFFL) == 0L) (packed ushr 32).toInt() else null

    /** True for an opaque sRGB colour the wallpaper clears; anything else keeps its fill. */
    fun clears(packed: Long, isShell: (Int) -> Boolean): Boolean {
        val argb = srgbArgb(packed) ?: return false
        return (argb ushr 24) == 0xFF && isShell(argb)
    }

    /** A top bar's colours clear only as one shell colour, the bar and its scrolled state alike. */
    fun barClears(container: Long, scrolled: Long, isShell: (Int) -> Boolean): Boolean =
        container == scrolled && clears(container, isShell)

    /** A page is the Activity's own window over the wallpaper, shown by a replace or with nothing of the window under it. */
    fun isPage(ownWindow: Boolean, wallpaper: Boolean, op: Int, shownBelow: Boolean): Boolean =
        ownWindow && wallpaper && (op == OP_REPLACE || !shownBelow)

    /** A Scaffold's answer: none while its view is detached, else what its page already settled, else its own facts. */
    fun pageAnswer(attached: Boolean, settled: Boolean?, facts: () -> Boolean): Boolean? =
        if (!attached) null else settled ?: facts()

    /** A top bar follows its page, and one that comes before any answer settles the page as kept. */
    fun barSettles(settled: Boolean?): Boolean = settled ?: false

    /** Runs [steps] in order and stops at the first that fails, so no hook is armed without those before it; how many held. */
    fun armInOrder(steps: List<() -> Boolean>): Int {
        var armed = 0
        for (step in steps) {
            if (!step()) break
            armed++
        }
        return armed
    }

    /** Something shown under the page in its parent; the wallpaper's and the glass's own views are no page. */
    fun anyShownBelow(below: List<Sibling>, ownTagPrefix: String): Boolean =
        below.any { it.shown && !it.glass && !(it.tag is String && it.tag.startsWith(ownTagPrefix)) }

    /** What the page test reads of each view under the page. */
    class Sibling(val shown: Boolean, val glass: Boolean, val tag: Any?)

    /** The Scaffold: thirteen parameters, the four slots of one type, then its content, three ints and the two colours. */
    fun isScaffoldShape(p: List<String>): Boolean =
        p.size == 13 && p.take(7).none { it in PRIMITIVES } && p.subList(3, 7).toSet().size == 1 && p[7] == FUNCTION3 &&
            p.subList(8, 11).all { it == "int" } && p[11] == "long" && p[12] == "long"

    /** The top bar: sixteen parameters, three texts, a click and its actions, a height, four ints, the colour and a flag. */
    fun isTopBarShape(p: List<String>): Boolean =
        p.size == 16 && p.take(4).none { it in PRIMITIVES } && p.subList(4, 7).all { it == TEXT } && p[7] == FUNCTION0 &&
            p[8] == FUNCTION3 && p[9] == "float" && p.subList(10, 14).all { it == "int" } && p[14] == "long" && p[15] == "boolean"

    /** The bar's colours copy: an instance method of five colours that returns its own class. */
    fun isBarColoursShape(p: List<String>, returnType: String, declaringClass: String, isStatic: Boolean): Boolean =
        !isStatic && p.size == 5 && p.all { it == "long" } && returnType == declaringClass

    /** The transaction's add op: a fragment, a tag, the container and then the command. */
    fun isAddOpShape(p: List<String>): Boolean =
        p == listOf("androidx.fragment.app.Fragment", TEXT, "int", "int")

    /** The Composer among the candidate parameters: the interface with by far the most methods, else null. */
    fun composerIndex(methodCounts: List<Int>): Int? {
        val best = methodCounts.maxOrNull() ?: return null
        if (best < 10 || methodCounts.count { it == best } != 1) return null
        val next = methodCounts.filter { it != best }.maxOrNull() ?: 0
        return if (best >= 2 * next) methodCounts.indexOf(best) else null
    }

    /** True for a class of the platform or the language runtimes, which the walk reads but never opens. */
    fun isSealedName(name: String): Boolean = SEALED.any { name.startsWith(it) }

    /** The fields from [root] to the one object [accept] takes within [depth] hops; null when none, two, or more than [budget] reads. */
    fun pathTo(root: Any, depth: Int, accept: (Any) -> Boolean, budget: Int = 6000): List<Field>? {
        val seen = IdentityHashMap<Any, Boolean>()
        seen[root] = true
        var level = listOf(root to emptyList<Field>())
        var found: Any? = null
        var foundPath: List<Field>? = null
        var reads = 0
        for (d in 1..depth) {
            val next = ArrayList<Pair<Any, List<Field>>>()
            for ((obj, path) in level) {
                for (f in fieldsOf(obj.javaClass)) {
                    if (++reads > budget) return null
                    val v = runCatching { f.get(obj) }.getOrNull() ?: continue
                    if (seen.put(v, true) != null) continue
                    if (accept(v)) {
                        if (found == null) {
                            found = v
                            foundPath = path + f
                        } else if (found !== v) return null
                        continue
                    }
                    if (sealed(v)) continue
                    next.add(v to path + f)
                }
            }
            level = next
        }
        return foundPath
    }

    /** Follows [path] from [root]; null when a link is missing or unreadable. */
    fun follow(root: Any, path: List<Field>): Any? {
        var cur: Any? = root
        for (f in path) {
            val obj = cur ?: return null
            if (!f.declaringClass.isInstance(obj)) return null
            cur = runCatching { f.get(obj) }.getOrNull()
        }
        return cur
    }

    private val fieldCache = HashMap<Class<*>, List<Field>>()

    /** Every object-typed instance field of [cls] and its supers, readable; kept per class. */
    private fun fieldsOf(cls: Class<*>): List<Field> = synchronized(fieldCache) {
        fieldCache.getOrPut(cls) {
            val out = ArrayList<Field>()
            var c: Class<*>? = cls
            while (c != null && c != Any::class.java) {
                for (f in c.declaredFields) {
                    if (Modifier.isStatic(f.modifiers) || f.type.isPrimitive) continue
                    if (runCatching { f.isAccessible = true }.isSuccess) out.add(f)
                }
                c = c.superclass
            }
            out
        }
    }

    private fun sealed(v: Any): Boolean {
        val c = v.javaClass
        return c.isArray || isSealedName(c.name)
    }
}

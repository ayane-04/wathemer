// Reads the Updates tab's model objects into plain entries, by the shape of their fields since WhatsApp renames them every build.
package com.wathemer.app.hooks.screens

import android.content.Context
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.concurrent.ConcurrentHashMap

internal class StatusReader(
    app: Context,
    /** The contact item class (ContactStatusDataItem) and its status info class (StatusInfo), found by their printed names. */
    private val itemClass: Class<*>,
    private val infoClass: Class<*>,
) {

    private val names = StatusNames(app)
    private var infoField: Field? = null
    private var jidField: Field? = null
    private var rawString: Method? = null
    private val ownKinds = ConcurrentHashMap<Class<*>, Boolean>()

    /** The fields from an item to the contact's phone jid, found once; empty when the item holds none. */
    private var phonePath: List<Field>? = null

    /** This account's own status item among the model's constructor arguments: the one that prints as MyStatusDataItem. */
    fun mineOf(args: Array<Any?>): Any? {
        for (a in args) {
            if (a == null || a is List<*> || a is Set<*> || a is Boolean) continue
            val own = ownKinds[a.javaClass] ?: printsAsOwn(a)?.also { ownKinds[a.javaClass] = it } ?: continue
            if (own) return a
        }
        return null
    }

    /** Null when the object could not be asked, so a later one of its class is asked again. */
    private fun printsAsOwn(a: Any): Boolean? = try {
        a.toString().startsWith(OWN_PRINT)
    } catch (t: Throwable) {
        null
    }

    /** The state the lists describe; contacts whose jid cannot be read are left out. */
    fun read(newUpdates: List<Any?>, viewedUpdates: List<Any?>, own: Any?): StatusSnapshot {
        val out = ArrayList<StatusEntry>(minOf(newUpdates.size + viewedUpdates.size, MAX_ENTRIES))
        for (item in newUpdates) {
            if (out.size >= MAX_ENTRIES) break
            entry(item)?.let { out.add(it) }
        }
        for (item in viewedUpdates) {
            if (out.size >= MAX_ENTRIES) break
            entry(item)?.let { out.add(it) }
        }
        val mine = own?.let { infoIn(it, 0) }?.let { count(it.toString(), " total=") } ?: 0
        // An own status is drawn as an unseen ring: the account has something up.
        return StatusSnapshot(mine, mine, out)
    }

    private fun entry(item: Any?): StatusEntry? {
        if (item == null || !itemClass.isInstance(item)) return null
        val info = infoIn(item, 0) ?: return null
        val key = rawOf(info) ?: return null
        val text = info.toString()
        val total = count(text, " total=") ?: return null
        val unseen = count(text, "unreadCount=") ?: 0
        // The photo file is named by the phone number when WhatsApp knows it for a lid jid, else by the jid itself.
        val phone = phoneRaw(item)
        // A lid with no known number has nothing to look up: its digits are not a phone number.
        val name = if (phone == null && key.endsWith("@lid")) UNKNOWN_NAME else names.of((phone ?: key).substringBefore('@'))
        return StatusEntry(key, phone ?: key, name, total, unseen.coerceAtMost(total))
    }

    /** The status info held by [holder] or, one level down, by something it holds; null when it has none. */
    private fun infoIn(holder: Any, depth: Int): Any? {
        infoField?.takeIf { it.declaringClass.isInstance(holder) }?.get(holder)?.let { return it }
        var k: Class<*>? = holder.javaClass
        while (k != null && k != Any::class.java) {
            for (f in k.declaredFields) {
                if (Modifier.isStatic(f.modifiers) || f.type != infoClass) continue
                f.isAccessible = true
                infoField = f
                f.get(holder)?.let { return it }
            }
            k = k.superclass
        }
        if (depth >= 1) return null
        // Not held by the item itself: a build may keep it inside a state object the item holds.
        k = holder.javaClass
        while (k != null && k != Any::class.java) {
            for (f in k.declaredFields) {
                if (Modifier.isStatic(f.modifiers) || !worthEntering(f.type)) continue
                f.isAccessible = true
                f.get(holder)?.let { inner -> infoIn(inner, depth + 1)?.let { return it } }
            }
            k = k.superclass
        }
        return null
    }

    /** The jid's raw string, the form WhatsApp's own viewer is started with. */
    private fun rawOf(info: Any): String? {
        var f = jidField
        if (f == null) {
            f = info.javaClass.declaredFields.firstOrNull { !Modifier.isStatic(it.modifiers) && isJid(it.type) } ?: return null
            f.isAccessible = true
            jidField = f
        }
        return rawString(f.get(info))
    }

    private fun rawString(jid: Any?): String? {
        if (jid == null) return null
        val m = rawString ?: baseJid(jid.javaClass).getMethod("getRawString").also { rawString = it }
        return m.invoke(jid) as? String
    }

    /** Jid itself: a subclass can override getRawString, and its Method would refuse the other subclasses. */
    private fun baseJid(c: Class<*>): Class<*> {
        var k: Class<*>? = c
        while (k != null) {
            if (k.name.endsWith(JID_SUFFIX)) return k
            k = k.superclass
        }
        return c
    }

    /** The contact's phone jid, which the item reaches through its contact object and that object's data. */
    private fun phoneRaw(item: Any): String? {
        val path = phonePath ?: (findPhone(item.javaClass, HashSet(), 0) ?: emptyList()).also { phonePath = it }
        if (path.isEmpty()) return null
        var o: Any? = item
        for (f in path) o = f.get(o) ?: return null
        return rawString(o)
    }

    /** Depth first through the fields' types, declaration order, so the contact (the item's first field) is tried before the messages. */
    private fun findPhone(from: Class<*>, seen: HashSet<Class<*>>, depth: Int): List<Field>? {
        if (depth > 3 || !seen.add(from)) return null
        var k: Class<*>? = from
        while (k != null && k != Any::class.java) {
            for (f in k.declaredFields) {
                if (Modifier.isStatic(f.modifiers) || !worthEntering(f.type)) continue
                f.isAccessible = true
                if (f.type.name == PHONE_JID) return listOf(f)
                if (f.type == infoClass) continue
                findPhone(f.type, seen, depth + 1)?.let { return listOf(f) + it }
            }
            k = k.superclass
        }
        return null
    }

    private fun worthEntering(c: Class<*>): Boolean {
        if (c.isPrimitive || c.isArray) return false
        val n = c.name
        return !(n.startsWith("java.") || n.startsWith("android.") || n.startsWith("kotlin.") || n.startsWith("androidx."))
    }

    private fun isJid(c: Class<*>): Boolean {
        var k: Class<*>? = c
        while (k != null) {
            if (k.name.endsWith(JID_SUFFIX)) return true
            k = k.superclass
        }
        return false
    }

    /** The number after [label] in the info's printed form, which names its counts. */
    private fun count(text: String, label: String): Int? {
        val at = text.indexOf(label)
        if (at < 0) return null
        var i = at + label.length
        var n = 0
        var digits = 0
        while (i < text.length && text[i] in '0'..'9' && digits < 9) {
            n = n * 10 + (text[i] - '0')
            i++
            digits++
        }
        return if (digits == 0) null else n
    }

    private companion object {
        /** New before viewed, as WhatsApp orders them; each contact costs a view and a photo, so a long tail is not taken. */
        const val MAX_ENTRIES = 60
        const val OWN_PRINT = "MyStatusDataItem("
        const val JID_SUFFIX = ".jid.Jid"
        const val PHONE_JID = "com.whatsapp.infra.core.jid.PhoneUserJid"
        const val UNKNOWN_NAME = "Contact"
    }
}

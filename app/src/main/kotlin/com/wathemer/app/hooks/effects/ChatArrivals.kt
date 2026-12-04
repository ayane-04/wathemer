// The one watch on the open chat's adapter for added messages, shared by every feature that reacts to a new message.
package com.wathemer.app.hooks.effects

import android.database.DataSetObserver
import android.view.View
import android.widget.BaseAdapter
import android.widget.ListAdapter
import android.widget.ListView
import com.wathemer.app.hooks.HookLog
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedHelpers
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.lang.reflect.Modifier

internal object ChatArrivals {

    /** One message added to the open chat; [label] is its toString (key, chat, type) and [near] says the chat rests where it shows. */
    fun interface Listener {
        fun onArrived(list: ListView, msg: Any, label: String, near: Boolean)
    }

    private const val CONVERSATION_LIST = "com.whatsapp.conversation.ConversationListViewImpl"
    private const val IMMUTABLE_LIST = "com.google.common.collect.ImmutableList"

    /** More messages than this added at once is a bulk delivery, not someone typing. */
    private const val AT_ONCE = 3

    /** How many rows from the end the chat may rest at and still be showing a message that was just added. */
    private const val NEAR_END_ROWS = 3

    /** Messages remembered so none is offered twice. */
    private const val RECENT = 24

    private class Heard(val name: String, val listener: Listener)

    private val listeners = ArrayList<Heard>(2)
    private var hooked = false
    private var watching: WeakReference<ListAdapter>? = null
    private var chatList: WeakReference<ListView>? = null
    private val recent = arrayOfNulls<String>(RECENT)
    private var recentAt = 0
    private val fresh = arrayOfNulls<String>(AT_ONCE)

    /** The list of the chat that is open now, or null. */
    fun list(): ListView? = chatList?.get()

    /** True for the list a conversation shows its messages in. */
    fun isChatList(v: View): Boolean = v.javaClass.name == CONVERSATION_LIST

    /** The row of the newest message, or null when it is off screen; positions count the footers, which come after the messages. */
    fun newestRow(lv: ListView): View? {
        val at = lv.count - 1 - lv.footerViewsCount - lv.firstVisiblePosition
        return if (at in 0 until lv.childCount) lv.getChildAt(at) else null
    }

    /** Starts [l] hearing every message added to the open chat, ahead of the others when [first]; its failures are logged under [name]. */
    fun listen(name: String, l: Listener, first: Boolean = false) {
        if (first) listeners.add(0, Heard(name, l)) else listeners.add(Heard(name, l))
        if (hooked) return
        hooked = true
        hookAdapters()
    }

    // ── New messages ──

    /** ListView.setAdapter is the framework's own door to the chat list's adapter, so no obfuscated name is needed to reach it. */
    private fun hookAdapters() {
        XposedHelpers.findAndHookMethod(
            ListView::class.java, "setAdapter", ListAdapter::class.java,
            object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val list = param.thisObject as? ListView ?: return
                    if (list.javaClass.name != CONVERSATION_LIST) return
                    val adapter = param.args[0] as? ListAdapter ?: return
                    runCatching { watch(list, adapter) }.onFailure { failOnce("arrivals/watch", it) }
                }
            },
        )
    }

    private fun watch(list: ListView, adapter: ListAdapter) {
        chatList = WeakReference(list)
        if (watching?.get() === adapter) return
        val slot = slotOf(adapter)
        if (slot == null) {
            HookLog.skip("arrivals/list", "no list of added messages on ${adapter.javaClass.name}")
            return
        }
        watching = WeakReference(adapter)
        adapter.registerDataSetObserver(Watch(WeakReference(list), slot))
        HookLog.hit("arrivals/adapter", slot.owner.javaClass.name)
    }

    /** Where the adapter keeps the messages added since its cursor loaded, and the object holding it. */
    private class Slot(val owner: Any, val field: Field)

    private val fieldOf = HashMap<Class<*>, Field?>()

    /** The adapter's own list of added messages: its one ImmutableList field, found on it or on the adapter it wraps. */
    private fun slotOf(adapter: Any): Slot? {
        var at: Any? = adapter
        repeat(3) {
            val o = at ?: return null
            listField(o.javaClass)?.let { return Slot(o, it) }
            at = wrapped(o)
        }
        return null
    }

    private fun listField(cls: Class<*>): Field? = fieldOf.getOrPut(cls) {
        var c: Class<*>? = cls
        while (c != null && c != Any::class.java && c != BaseAdapter::class.java) {
            val hits = c.declaredFields.filter { !Modifier.isStatic(it.modifiers) && it.type.name == IMMUTABLE_LIST }
            if (hits.size == 1) return@getOrPut hits[0].apply { isAccessible = true }
            if (hits.size > 1) return@getOrPut null
            c = c.superclass
        }
        null
    }

    /** The adapter a facade hands every call to: its one field of an adapter type. */
    private fun wrapped(o: Any): Any? {
        val f = o.javaClass.declaredFields.filter { !Modifier.isStatic(it.modifiers) && BaseAdapter::class.java.isAssignableFrom(it.type) }.singleOrNull() ?: return null
        f.isAccessible = true
        return f.get(o)
    }

    /** Sees every change of the chat's adapter and acts only when its list of added messages has grown. */
    private class Watch(private val list: WeakReference<ListView>, private val slot: Slot) : DataSetObserver() {
        private var seen = added()?.size ?: 0

        private fun added(): List<*>? = slot.field.get(slot.owner) as? List<*>

        override fun onChanged() {
            runCatching {
                val all = added() ?: return
                val n = all.size
                if (n <= seen) {
                    seen = n
                    return
                }
                val from = seen
                seen = n
                if (n - from > AT_ONCE) return
                val lv = list.get() ?: return
                arrived(lv, all, from, n)
            }.onFailure { failOnce("arrivals/look", it) }
        }
    }

    private fun arrived(lv: ListView, all: List<*>, from: Int, to: Int) {
        // Entered before any check, so a message skipped now is not offered when the list is handed over again.
        var any = false
        for (i in from until to) {
            val label = all[i]?.toString()
            fresh[i - from] = if (label != null && remember(label)) label else null
            if (fresh[i - from] != null) any = true
        }
        if (!any || !lv.isAttachedToWindow || !lv.isShown || lv.windowVisibility != View.VISIBLE) return
        val near = nearEnd(lv, to - from)
        for (i in from until to) {
            val label = fresh[i - from] ?: continue
            val msg = all[i] ?: continue
            for (h in listeners) {
                runCatching { h.listener.onArrived(lv, msg, label, near) }.onFailure { failOnce("${h.name}/look", it) }
            }
        }
    }

    /** A chat resting well above its last rows is not showing the message, and a chat with no rows yet is still loading. */
    private fun nearEnd(lv: ListView, added: Int): Boolean {
        val last = lv.lastVisiblePosition
        return last >= 0 && last >= lv.count - added - NEAR_END_ROWS
    }

    /** The chat a message belongs to, read from the message's own toString, which names it as chatJid. */
    fun chatOf(label: String): String {
        val a = label.indexOf("chatJid=")
        val b = if (a < 0) -1 else label.indexOf(')', a)
        return if (b > a) label.substring(a + 8, b) else ""
    }

    /** False when [label] was already seen; the ring is small because a message is only ever offered a moment after it arrives. */
    private fun remember(label: String): Boolean {
        for (s in recent) if (s == label) return false
        recent[recentAt] = label
        recentAt = (recentAt + 1) % RECENT
        return true
    }
}

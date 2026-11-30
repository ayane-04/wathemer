// The home tabs' order: the places a user arranges, the two presets, and the sort the hook applies to WhatsApp's list.
package com.wathemer.app.util

/** Stored as tab keys joined by commas; blank follows New Glass Style, and [WHATSAPP_OWN] leaves WhatsApp's order alone. */
object TabOrder {

    /** One place in the bar; WhatsApp fills some places with one of several ids, so each carries them all. */
    enum class Tab(val key: String, val title: String, val ids: IntArray) {
        CHATS("chats", "Chats", intArrayOf(200)),
        UPDATES("updates", "Updates", intArrayOf(300)),
        COMMUNITIES("communities", "Communities", intArrayOf(600, 1000, 1300, 1400)),
        CALLS("calls", "Calls", intArrayOf(400, 800)),
        YOU("you", "You", intArrayOf(900)),
    }

    val WHATSAPP: List<Tab> = listOf(Tab.CHATS, Tab.UPDATES, Tab.COMMUNITIES, Tab.CALLS, Tab.YOU)

    /** WhatsApp for iOS's order. */
    val IOS: List<Tab> = listOf(Tab.UPDATES, Tab.CALLS, Tab.COMMUNITIES, Tab.CHATS, Tab.YOU)

    const val FOLLOW_STYLE = ""

    /** The WhatsApp preset: nothing is reordered, so Business keeps its own order too. */
    const val WHATSAPP_OWN = "whatsapp"

    /** WhatsApp's own sort keys for its tabs, in the consumer app and in Business. */
    val CONSUMER_SORT: Map<Int, Int> = mapOf(200 to 1, 300 to 2, 600 to 3, 1000 to 3, 1300 to 3, 1400 to 3, 400 to 4, 800 to 4, 900 to 5)

    val BUSINESS_SORT: Map<Int, Int> = mapOf(200 to 1, 400 to 2, 300 to 3, 700 to 4, 800 to 4, 900 to 5)

    private const val CHATS_ID = 200

    fun encode(order: List<Tab>): String = order.joinToString(",") { it.key }

    /** Every tab exactly once, or null: a sentinel, or a value this build cannot read whole. */
    fun decode(value: String?): List<Tab>? {
        if (value.isNullOrBlank() || value == WHATSAPP_OWN) return null
        val tabs = value.split(',').map { k -> Tab.entries.firstOrNull { it.key == k.trim() } ?: return null }
        return if (tabs.size == Tab.entries.size && tabs.toSet().size == tabs.size) tabs else null
    }

    /** The order the bar takes, or null for WhatsApp's own. */
    fun effective(value: String?, newStyle: Boolean): List<Tab>? =
        decode(value) ?: if (newStyle && value != WHATSAPP_OWN) IOS else null

    /** The order the settings page lists. */
    fun shown(value: String?, newStyle: Boolean): List<Tab> = effective(value, newStyle) ?: WHATSAPP

    /** Each id's place in [order]. */
    fun rank(order: List<Tab>): Map<Int, Int> {
        val out = HashMap<Int, Int>()
        order.forEachIndexed { i, tab -> for (id in tab.ids) out[id] = i }
        return out
    }

    /** [ids] in [rank]'s order, or null to leave the list as it is; an id [rank] does not know keeps to the tab before it. */
    fun arrange(ids: List<Int>, sort: Map<Int, Int>, rank: Map<Int, Int>): List<Int>? {
        // WhatsApp sorts Chats first and reverses the list for a right-to-left language; anything else is another module's order.
        val rtl = when (CHATS_ID) {
            ids.firstOrNull() -> false
            ids.lastOrNull() -> true
            else -> return null
        }
        val ltr = if (rtl) ids.asReversed() else ids
        // Only WhatsApp's own sort is reordered, so another module's order stays as it is.
        if (!sortedBy(ltr, sort)) return null
        val groups = ArrayList<MutableList<Int>>()
        for (id in ltr) {
            if (id in rank || groups.isEmpty()) groups.add(mutableListOf(id)) else groups.last().add(id)
        }
        val ordered = groups.sortedBy { rank[it.first()] ?: Int.MAX_VALUE }.flatten()
        val out = if (rtl) ordered.asReversed() else ordered
        if (out == ids || out.sorted() != ids.sorted()) return null
        return out
    }

    /** Whether the ids [sort] knows rise through [ids] as WhatsApp sorts them; ids it does not know are a module's and skipped. */
    private fun sortedBy(ids: List<Int>, sort: Map<Int, Int>): Boolean {
        var last = Int.MIN_VALUE
        for (id in ids) {
            val k = sort[id] ?: continue
            if (k < last) return false
            last = k
        }
        return true
    }
}

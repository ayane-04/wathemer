// The home tabs' order: the places a user arranges, the two presets, the sort the hook applies to WhatsApp's list, and what the You tab row forces.
package com.wathemer.app.util

/** Stored as tab keys joined by commas; blank follows New Glass Style, and [WHATSAPP_OWN] leaves WhatsApp's order alone. */
object TabOrder {

    /** One place in the bar; WhatsApp fills some places with one of several ids, so each carries them all. */
    enum class Tab(val key: String, val title: String, val ids: IntArray) {
        CHATS("chats", "Chats", intArrayOf(200)),
        UPDATES("updates", "Updates", intArrayOf(300)),
        COMMUNITIES("communities", "Communities", intArrayOf(600, 1300, 1400, 1500)),
        CALLS("calls", "Calls", intArrayOf(400, 800)),
        YOU("you", "You", intArrayOf(900)),
    }

    val WHATSAPP: List<Tab> = listOf(Tab.CHATS, Tab.UPDATES, Tab.COMMUNITIES, Tab.CALLS, Tab.YOU)

    /** WhatsApp for iOS's order. */
    val IOS: List<Tab> = listOf(Tab.UPDATES, Tab.CALLS, Tab.COMMUNITIES, Tab.CHATS, Tab.YOU)

    const val FOLLOW_STYLE = ""

    /** The WhatsApp preset: nothing is reordered, so Business keeps its own order too. */
    const val WHATSAPP_OWN = "whatsapp"

    /** The You tab row: Default leaves the tab to New Glass Style, Show puts it in the bar, Hide takes it out. */
    const val YOU_DEFAULT = 0
    const val YOU_SHOW = 1
    const val YOU_HIDE = 2

    /** WhatsApp's setting for its own You tab: six and seven put it last in the bottom bar, other values elsewhere or nowhere. */
    const val YOU_TAB_SETTING = 18564

    private const val NO_TAB = 0
    private const val BOTTOM_TAB = 6

    /** The bottom tab without the toolbar's camera, kept when the server already sends it. */
    private const val BOTTOM_TAB_NO_CAMERA = 7

    /** WhatsApp's own sort keys for its tabs, in the consumer app and in Business. */
    val CONSUMER_SORT: Map<Int, Int> = mapOf(200 to 1, 300 to 2, 600 to 3, 1300 to 3, 1400 to 3, 1500 to 3, 400 to 4, 800 to 4, 900 to 5)

    val BUSINESS_SORT: Map<Int, Int> = mapOf(200 to 1, 400 to 2, 300 to 3, 700 to 4, 800 to 4, 900 to 5)

    private const val CHATS_ID = 200

    fun encode(order: List<Tab>): String = order.joinToString(",") { it.key }

    /** Every tab exactly once, or null: a sentinel, or a value this build cannot read whole. */
    fun decode(value: String?): List<Tab>? {
        if (value.isNullOrBlank() || value == WHATSAPP_OWN) return null
        val tabs = value.split(',').map { k -> Tab.entries.firstOrNull { it.key == k.trim() } ?: return null }
        return if (tabs.size == Tab.entries.size && tabs.toSet().size == tabs.size) tabs else null
    }

    /** New Glass Style as the hooks read it: it counts only while the glass is on. */
    fun newStyle(glass: Boolean, iosStyle: Boolean): Boolean = glass && iosStyle

    /** The order the bar takes, or null for WhatsApp's own. */
    fun effective(value: String?, newStyle: Boolean): List<Tab>? =
        decode(value) ?: if (newStyle && value != WHATSAPP_OWN) IOS else null

    /** The order the settings page lists. */
    fun shown(value: String?, newStyle: Boolean): List<Tab> = effective(value, newStyle) ?: WHATSAPP

    /** Whether the You tab row changes the setting at all; Default leaves it to WhatsApp outside New Glass Style. */
    fun youTabActs(choice: Int, newStyle: Boolean): Boolean = choice == YOU_SHOW || choice == YOU_HIDE || newStyle

    /** What [YOU_TAB_SETTING] should read as when the server sent [server], or null to keep the server's value. */
    fun youTabValue(choice: Int, newStyle: Boolean, server: Int): Int? = when {
        !youTabActs(choice, newStyle) -> null
        choice == YOU_HIDE -> if (server == NO_TAB) null else NO_TAB
        else -> if (server == BOTTOM_TAB || server == BOTTOM_TAB_NO_CAMERA) null else BOTTOM_TAB
    }

    /** The page of [tab] among [shown], the ids the bar holds in page order; -1 when the bar holds none of its ids. */
    fun pageOf(shown: List<Int>, tab: Tab): Int = shown.indexOfFirst { it in tab.ids }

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

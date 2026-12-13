// WhatsApp's redesign rows: the server settings each row holds, the guard under Liquid Glass, and the one table every forced setting answers from.
package com.wathemer.app.util

import java.util.TreeMap

/** Each row is a key on this phone holding Default, Classic or New: Default installs nothing, Classic holds the old look, New turns the redesign on. */
object Redesign {

    /** A row's stored choice; anything else reads as Default. */
    enum class Choice(val id: String, val label: String) {
        DEFAULT("default", "Default"),
        CLASSIC("classic", "Classic"),
        NEW("new", "New"),
        ;

        companion object {
            fun of(id: String?): Choice = entries.firstOrNull { it.id == id } ?: DEFAULT
        }
    }

    /** One row: its key, the on/off settings it holds, those only New turns on, its number setting, and whether the guard holds it under glass. */
    class Row(
        val key: String,
        val title: String,
        val switches: IntArray,
        val guarded: Boolean,
        val alsoNew: IntArray = IntArray(0),
        val number: Int = NO_NUMBER,
    )

    /** A row with no number setting. */
    const val NO_NUMBER = 0

    /** The Account page's newer layout: already on for some accounts, so only New touches it. */
    const val ACCOUNT_PAGE = 25831

    /** WhatsApp's own split of the call log into Today and Recent, which Call log groups turns on. */
    const val TODAY_AND_RECENT = 21141

    /** The Buttons setting reads 1 as the shape morph and anything else as the shrink. */
    const val CLASSIC_NUMBER = 0
    const val NEW_NUMBER = 1

    /** Call log groups' choice that asks for WhatsApp's split. */
    private const val TODAY = "today"

    val TAB_BAR = Row("redesign_tab_bar", "Tab bar", intArrayOf(36795, 37936, 37953), guarded = true)
    val SETTINGS = Row("redesign_settings", "Settings", intArrayOf(36715, 36740, 41988, 36717, 36739, 42257), guarded = true, alsoNew = intArrayOf(ACCOUNT_PAGE))
    val CHAT_BAR = Row("redesign_chat_bar", "Chat bar", intArrayOf(36699), guarded = true)
    val TRAY = Row("redesign_tray", "Emoji and sticker tray", intArrayOf(41596), guarded = true)
    val CONTACTS_TAB = Row("redesign_contacts_tab", "Contacts tab", intArrayOf(31329), guarded = true)
    val BUTTONS = Row("redesign_buttons", "Buttons", IntArray(0), guarded = false, number = 25156)

    val ROWS: List<Row> = listOf(TAB_BAR, SETTINGS, CHAT_BAR, TRAY, CONTACTS_TAB, BUTTONS)

    /** WhatsApp's own edge-to-edge handling of the chat, the Home bar and the bottom sheets; held off under Liquid Glass, which was built without it. */
    val EDGE_TO_EDGE: List<Int> = listOf(36793, 36794, 20744)

    /** What a ledger line calls them. */
    const val EDGE_TO_EDGE_TITLE = "Edge to edge"

    /** The row as it acts: under Liquid Glass the guard holds a guarded row at Classic whatever it says. */
    fun acting(row: Row, choice: Choice, glass: Boolean): Choice = if (glass && row.guarded) Choice.CLASSIC else choice

    /** Whether WhatsApp's newer contact pickers are forced on, which the options built on the old list give way to. */
    fun newPickers(settings: Choice, glass: Boolean): Boolean = acting(SETTINGS, settings, glass) == Choice.NEW

    /** Whether New acts on [row]; the settings page greys New where it cannot, and keeps the stored choice. */
    fun newActs(row: Row, glass: Boolean): Boolean = acting(row, Choice.NEW, glass) == Choice.NEW

    /** Whether [choice] acts differently from Default on [row], which is what the Customize Screens page counts. */
    fun changed(row: Row, choice: Choice, glass: Boolean): Boolean = acting(row, choice, glass) != acting(row, Choice.DEFAULT, glass)

    /** Every answer the server-setting hooks give, from the stored rows, the two glass switches as stored, the You tab row and Call log groups; under glass the edge-to-edge numbers read off. */
    fun table(choice: (Row) -> Choice, glass: Boolean, newStyle: Boolean, youTab: Int, callGroups: String?): Table {
        val switches = TreeMap<Int, Boolean>()
        val numbers = TreeMap<Int, Int>()
        for (row in ROWS) {
            val on = when (acting(row, choice(row), glass)) {
                Choice.DEFAULT -> continue
                Choice.CLASSIC -> false
                Choice.NEW -> true
            }
            for (id in row.switches) switches[id] = on
            if (on) for (id in row.alsoNew) switches[id] = true
            if (row.number != NO_NUMBER) numbers[row.number] = if (on) NEW_NUMBER else CLASSIC_NUMBER
        }
        // Without glass WhatsApp's own answer stands.
        if (glass) for (id in EDGE_TO_EDGE) switches[id] = false
        if (ScreenOptions.valid(ScreenOptions.CALLS_GROUPS, callGroups) == TODAY) switches[TODAY_AND_RECENT] = true
        // New Glass Style means nothing with the glass off, as in the glass's own read of it.
        val style = glass && newStyle
        return Table(switches, numbers, TabOrder.youTabActs(youTab, style), youTab, style)
    }

    /** The answers for one process; the funnel and the getter are hooked only for a table that holds something for them. */
    class Table internal constructor(
        switches: Map<Int, Boolean>,
        numbers: Map<Int, Int>,
        private val youActs: Boolean,
        private val youTab: Int,
        private val newStyle: Boolean,
    ) {
        /** The on/off settings held, by number, in order. */
        val switches: Map<Int, Boolean> = TreeMap(switches)

        /** The number settings held, by number, in order; the You tab's rule is apart, since it answers from what the server sent. */
        val numbers: Map<Int, Int> = TreeMap(numbers)

        // From the sorted copies, which the binary searches below need.
        private val switchIds = this.switches.keys.toIntArray()
        private val switchValues = this.switches.values.toBooleanArray()
        private val numberIds = this.numbers.keys.toIntArray()
        private val numberValues = this.numbers.values.toIntArray()

        /** Whether the boolean funnel needs its hook. */
        val hooksSwitches: Boolean get() = switchIds.isNotEmpty()

        /** Whether the number getter needs its hook. */
        val hooksNumbers: Boolean get() = numberIds.isNotEmpty() || youActs

        /** Whether the You tab's rule answers its setting, which the ledger names apart from the held numbers. */
        val answersYouTab: Boolean get() = youActs

        /** What on/off setting [id] should read as, or null to keep WhatsApp's answer; every boolean read asks. */
        fun switch(id: Int): Boolean? {
            val i = switchIds.binarySearch(id)
            return if (i < 0) null else switchValues[i]
        }

        /** What number setting [id] should read as when WhatsApp answered [server], or null to keep it; every number read asks. */
        fun number(id: Int, server: Int): Int? {
            if (id == TabOrder.YOU_TAB_SETTING) return if (youActs) TabOrder.youTabValue(youTab, newStyle, server) else null
            val i = numberIds.binarySearch(id)
            return if (i < 0) null else numberValues[i]
        }
    }
}

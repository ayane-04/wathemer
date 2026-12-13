// The server-setting hooks' ledger: the numbers each process names, the one line each earns at its first read, and the claims behind them.
package com.wathemer.app.util

import java.util.concurrent.atomic.AtomicIntegerArray

object ServerLedger {

    /** The ledger name every server-setting line starts with. */
    const val LOG = "server"

    /** Settings that can move a glassed screen: logged as WhatsApp answers them and never held. */
    val LOGGED: List<Int> = listOf(30939, 19215, 37775)

    /** The group a logged setting's line names. */
    const val LOGGED_GROUP = "can move glassed screens"

    /** The group the You tab's line names. */
    const val YOU_TAB = "You tab"

    /** One ledger line: the name it is filed under and the words after it. */
    class Line(val name: String, val detail: String)

    /** How an answer reads in a line. */
    fun answer(value: Any?): String = when (value) {
        true -> "on"
        false -> "off"
        else -> value.toString()
    }

    /** What a line names as the owner of [id]: its redesign row, Call log groups, the You tab, the edge-to-edge group or the logged group. */
    fun groupOf(id: Int): String = when {
        id == Redesign.TODAY_AND_RECENT -> ScreenOptions.CALLS_GROUPS.title
        id == TabOrder.YOU_TAB_SETTING -> YOU_TAB
        id in Redesign.EDGE_TO_EDGE -> Redesign.EDGE_TO_EDGE_TITLE
        id in LOGGED -> LOGGED_GROUP
        else -> Redesign.ROWS.firstOrNull { r -> id in r.switches || id in r.alsoNew || id == r.number }?.title ?: "unlisted"
    }

    /** What the look at the end says: the numbers nobody read, or that every one was. */
    fun unseenText(unseen: List<Int>): String =
        if (unseen.isEmpty()) "every number named was read" else "never read: " + unseen.joinToString(" ")

    /** The numbers one table names, each with its held answer and a claim taken at its first read. */
    class Book(table: Redesign.Table) {

        // Sorted for the binary search every boolean read makes; the table's own answers, then the logged numbers with none.
        private val switchIds: IntArray = (table.switches.keys + LOGGED).toSortedSet().toIntArray()

        private val held: Array<Boolean?> = Array(switchIds.size) { table.switch(switchIds[it]) }

        private val switchClaims = FirstReads(switchIds.size)

        private val numberIds: IntArray =
            (table.numbers.keys + if (table.answersYouTab) listOf(TabOrder.YOU_TAB_SETTING) else emptyList()).toSortedSet().toIntArray()

        private val numberClaims = FirstReads(numberIds.size)

        /** The on/off numbers this book names, in order. */
        val switches: List<Int> get() = switchIds.toList()

        /** The numbers the getter may answer, in order. */
        val numbers: List<Int> get() = numberIds.toList()

        /** The place of on/off setting [id], or -1 when it is neither held nor logged; every boolean read asks. */
        fun switchSlot(id: Int): Int {
            val i = switchIds.binarySearch(id)
            return if (i < 0) -1 else i
        }

        /** What the setting at [slot] is held at, or null for one that is only logged. */
        fun held(slot: Int): Boolean? = held[slot]

        /** The line the setting at [slot] earns the first time it is read, as [read]; null after that. */
        fun switchLine(slot: Int, read: Any?): Line? {
            if (!switchClaims.claim(slot)) return null
            val id = switchIds[slot]
            val h = held[slot]
            val words = if (h == null) "read as ${answer(read)}" else "read as ${answer(read)}, held ${answer(h)}"
            return Line("$LOG/$id", "$words (${groupOf(id)})")
        }

        /** The place of number setting [id], or -1 when the getter leaves it alone; every number read asks. */
        fun numberSlot(id: Int): Int {
            val i = numberIds.binarySearch(id)
            return if (i < 0) -1 else i
        }

        /** The line the number at [slot] earns the first time it is read, as [read], with what the table [answered]; null after that. */
        fun numberLine(slot: Int, read: Int, answered: Int?): Line? {
            if (!numberClaims.claim(slot)) return null
            val id = numberIds[slot]
            val words = if (answered == null) "read as $read, kept" else "read as $read, held $answered"
            return Line("$LOG/$id", "$words (${groupOf(id)})")
        }

        /** The named numbers nobody read, those of a hook that is in place only: the on/off ones, then the numbers. */
        fun unseen(switchesHooked: Boolean, numbersHooked: Boolean): List<Int> {
            val out = ArrayList<Int>()
            if (switchesHooked) for (slot in switchClaims.unclaimed()) out.add(switchIds[slot])
            if (numbersHooked) for (slot in numberClaims.unclaimed()) out.add(numberIds[slot])
            return out
        }

        /** How many on/off numbers are held and how many only logged, for the funnel's arm line. */
        fun switchesSummary(): String = "held ${held.count { it != null }}, logged ${held.count { it == null }}"

        /** The numbers the getter answers, for its arm line. */
        fun numbersSummary(): String = numberIds.joinToString(" ") { "$it (${groupOf(it)})" }
    }
}

/** A fixed set of slots, each claimed once from any thread, so a ledger line is written once per slot. */
class FirstReads(size: Int) {

    private val claimed = AtomicIntegerArray(size)

    /** True only for the call that claims [slot]. */
    fun claim(slot: Int): Boolean = claimed.get(slot) == 0 && claimed.compareAndSet(slot, 0, 1)

    /** The slots nobody has claimed, in order. */
    fun unclaimed(): List<Int> = (0 until claimed.length()).filter { claimed.get(it) == 0 }
}

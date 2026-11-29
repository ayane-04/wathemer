package com.wathemer.app.settings.nav

import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateList

/** In-memory nav stack on a SnapshotStateList. Must stay behind [rememberNavController]'s saver or rotation drops the user back to the root. */
class NavController(initial: List<Screen> = listOf(Screen.CategoryList)) {
    // Never empty (current reads last()): a garbage restore falls back to the root instead of throwing.
    private val _stack: SnapshotStateList<Screen> =
        mutableStateListOf(*initial.ifEmpty { listOf(Screen.CategoryList) }.toTypedArray())

    val current: Screen get() = _stack.last()

    val depth: Int get() = _stack.size

    fun canPop(): Boolean = _stack.size > 1

    fun push(screen: Screen) {
        // A second tap before the first frame would stack the same page twice.
        if (_stack.last() == screen) return
        _stack.add(screen)
    }

    /** True when a screen came off the stack and back is consumed; false at the root. */
    fun pop(): Boolean {
        if (!canPop()) return false
        _stack.removeAt(_stack.lastIndex)
        return true
    }

    /** Replaces the whole stack: a hand-off from another app must not land on top of wherever the user last was. */
    fun replaceAll(screens: List<Screen>) {
        val next = screens.ifEmpty { listOf(Screen.CategoryList) }
        _stack.clear()
        _stack.addAll(next)
    }

    /** Opens a page over its own parents, so back walks up the tree instead of to wherever the user came from. */
    fun open(target: Screen) = replaceAll(target.chain)

    /** The stack for [NavSaver] and the page switch. A copy, so neither can hand out the live list. */
    internal fun snapshot(): List<Screen> = _stack.toList()
}

/** Saves screen names, never ordinals: enum edits shift ordinals and a stale bundle would restore somewhere else. Unknown names are dropped. */
private val NavSaver: Saver<NavController, List<String>> = Saver(
    save = { it.snapshot().map(Screen::name) },
    restore = { names ->
        NavController(names.mapNotNull { n -> Screen.entries.firstOrNull { it.name == n } })
    },
)

@Composable
fun rememberNavController(): NavController = rememberSaveable(saver = NavSaver) { NavController() }

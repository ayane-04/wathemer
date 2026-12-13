// One absolute deadline for every caller, started by the first to ask, so a hundred waits never add up to more than one.
package com.wathemer.app.util

import java.util.concurrent.atomic.AtomicLong

class SharedDeadline(private val budgetNanos: Long, private val clock: () -> Long = System::nanoTime) {

    /** The deadline on [clock]'s scale; 0 until the first call of [left]. */
    private val until = AtomicLong(0L)

    /** Nanoseconds left of the one budget: the first call starts it, and no later call ever starts it again. */
    fun left(): Long {
        val now = clock()
        var end = until.get()
        if (end == 0L) {
            val mine = (now + budgetNanos).let { if (it == 0L) 1L else it }
            end = if (until.compareAndSet(0L, mine)) mine else until.get()
        }
        return (end - now).coerceAtLeast(0L)
    }

    val started: Boolean get() = until.get() != 0L
}

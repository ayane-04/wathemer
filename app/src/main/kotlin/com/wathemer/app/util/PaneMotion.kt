// When a glass pane captures on every frame rather than on its heartbeat; pure, so the harness can hold it.
package com.wathemer.app.util

object PaneMotion {

    /** Inside [windowMs] of the pane's own last change, or of the last scroll behind it while its page is not paused. */
    fun moving(nowMs: Long, changeMs: Long, scrollMs: Long, windowMs: Long, paused: Boolean): Boolean =
        nowMs - changeMs < windowMs || (!paused && nowMs - scrollMs < windowMs)
}

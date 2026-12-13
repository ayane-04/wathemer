// Whether a restart really happened: only a host that is down counts, so a relaunch that stopped nothing is never reported as one.
package com.wathemer.app.util

object RestartRules {

    /** The first Android release where killBackgroundProcesses reaches only the caller's own processes. */
    const val PLAIN_KILL_ENDS = 34

    /** What the bar says when App info cannot be opened for the user to Force stop. */
    const val NOT_RESTARTED_MESSAGE = "WhatsApp was not restarted. Force stop it in App info."

    /** What the Toast says over the App info page. */
    const val APP_INFO_TOAST = "WhatsApp was not restarted. Tap Force stop."

    /** Whether the first host, the one that is relaunched, is down: su stopped it, it already was stopped, or below Android 14 the plain kill is trusted as best effort. */
    fun restarted(sdk: Int, stoppedByRoot: List<Boolean>, hostStopped: Boolean): Boolean =
        sdk < PLAIN_KILL_ENDS || stoppedByRoot.firstOrNull() == true || hostStopped
}

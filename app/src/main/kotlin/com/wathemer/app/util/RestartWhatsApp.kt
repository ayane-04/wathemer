package com.wathemer.app.util

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log

/** Kills every installed host and relaunches the first; needs KILL_BACKGROUND_PROCESSES. Keep the launcher intent vanilla or WA gets locked to portrait. */
object RestartWhatsApp {

    private const val TAG = "WaThemer.Restart"

    enum class Result {
        SUCCESS,
        NOT_INSTALLED,
        LAUNCH_FAILED,
        NOT_RESTARTED,
    }

    /** Installed hosts, in HostPackages order; an absent one has no launch intent. */
    private fun installedHosts(context: Context): List<String> =
        HostPackages.ALL.filter { context.packageManager.getLaunchIntentForPackage(it) != null }

    /** Best-effort restart. The relaunch stays inside the worker: the kill must finish first, and su can block on the root prompt. */
    fun restart(context: Context, onResult: (Result) -> Unit) {
        // One store serves both hosts, so a write dirties every installed one and all of them are killed.
        val hosts = installedHosts(context)
        if (hosts.isEmpty()) {
            Log.w(TAG, "no launch intent for any host; not installed?")
            onResult(Result.NOT_INSTALLED)
            return
        }
        // Only one can be brought to the front, so the first installed host wins and the rest come back cold.
        val launchIntent = context.packageManager.getLaunchIntentForPackage(hosts.first())
        if (launchIntent == null) {
            onResult(Result.NOT_INSTALLED)
            return
        }
        // Hold the application context; the relaunch can land after the caller's Activity is gone.
        val app = context.applicationContext

        // Non-root kill, a cheap binder call; a no-op while WA is foreground, and on Android 14 and later always.
        for (pkg in hosts) tryKillBackgroundProcesses(context, pkg)

        Thread({
            // Root force-stop, silent without su; blocks until su returns, so the process is gone below here.
            val stopped = hosts.map { tryRootForceStop(it) }
            // Read after su, so its stop shows too; a host the user force stopped by hand is down as well.
            val hostStopped = isStopped(app, hosts.first())
            val main = Handler(Looper.getMainLooper())
            if (!RestartRules.restarted(Build.VERSION.SDK_INT, stopped, hostStopped)) {
                // A relaunch now would only bring the old process forward.
                Log.w(TAG, "nothing stopped ${hosts.first()}; not relaunching")
                main.post { onResult(Result.NOT_RESTARTED) }
                return@Thread
            }

            // Small delay to let the kill propagate before we relaunch.
            main.postDelayed({
                try {
                    // Vanilla launcher intent; NewTask is required, nothing else gets added.
                    launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    app.startActivity(launchIntent)
                    onResult(Result.SUCCESS)
                } catch (t: Throwable) {
                    Log.e(TAG, "launch failed", t)
                    onResult(Result.LAUNCH_FAILED)
                }
            }, 250L)
        }, "wathemer-restart").start()
    }

    /** Opens the first installed host's App info page, where the user can tap Force stop; false when nothing opens it. */
    fun openAppInfo(context: Context): Boolean {
        val pkg = installedHosts(context).firstOrNull() ?: return false
        return try {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", pkg, null))
            context.applicationContext.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (t: Throwable) {
            Log.w(TAG, "App info of $pkg did not open", t)
            false
        }
    }

    private fun tryKillBackgroundProcesses(context: Context, pkg: String) {
        try {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            am?.killBackgroundProcesses(pkg)
            Log.i(TAG, "killBackgroundProcesses($pkg) called")
        } catch (t: Throwable) {
            Log.w(TAG, "killBackgroundProcesses($pkg) failed: $t")
        }
    }

    /** Blocking. Call it off the main thread. See the note on [restart]. True only when su ran it and it exited 0. */
    private fun tryRootForceStop(pkg: String): Boolean {
        try {
            val proc = Runtime.getRuntime().exec(arrayOf("su", "-c", "am force-stop $pkg"))
            val exit = proc.waitFor()
            if (exit == 0) {
                Log.i(TAG, "su force-stop $pkg succeeded")
                return true
            }
            Log.i(TAG, "su force-stop $pkg exited $exit (not rooted or denied)")
        } catch (t: Throwable) {
            Log.i(TAG, "su not available: ${t.message} (not rooted)")
        }
        return false
    }

    /** Whether the package is in the stopped state, which a force stop leaves and a launch clears; false when it cannot be read. */
    private fun isStopped(context: Context, pkg: String): Boolean = try {
        (context.packageManager.getApplicationInfo(pkg, 0).flags and ApplicationInfo.FLAG_STOPPED) != 0
    } catch (t: Throwable) {
        Log.w(TAG, "stopped state of $pkg unreadable: $t")
        false
    }
}

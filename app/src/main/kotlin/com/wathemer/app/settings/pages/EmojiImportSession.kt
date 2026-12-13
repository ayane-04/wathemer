// The emoji import that outlives the page that starts it: one at a time, off the main thread, its progress for the dialog and what it came to.
package com.wathemer.app.settings.pages

import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.widget.Toast
import androidx.compose.runtime.mutableStateOf
import com.wathemer.app.settings.prefs.EmojiSetLibrary
import com.wathemer.app.settings.prefs.Prefs
import com.wathemer.app.util.EmojiGuide
import com.wathemer.app.util.EmojiSets
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

object EmojiImportSession {

    private const val TAG = "WaThemer.EmojiImport"

    /** A count reaches the dialog at most this often, as a store download's does. */
    internal const val TICK_MS = 250L

    /** The box, in pixels, the report's strip is decoded for. */
    private const val STRIP_WIDTH = 1080
    private const val STRIP_HEIGHT = 192

    private const val RUNNING = 0
    private const val STOPPING = 1
    private const val KEEPING = 2

    sealed interface State {
        data object Idle : State

        /** [line] says what is being done and [done] of [total] fills the bar, which runs on its own while [total] is 0; [keeping] once Stop changes nothing. */
        data class Running(
            val step: EmojiSetLibrary.Step,
            val line: String,
            val done: Long,
            val total: Long,
            val stopping: Boolean = false,
            val keeping: Boolean = false,
        ) : State

        /** Waits here until a page shows it. */
        class Finished(val outcome: Outcome) : State
    }

    /** What an import came to: [message] says it in one line; a set made from pictures also has its report's [lines], its [strip] and whether it is [inUse]. */
    class Outcome(val result: EmojiSetLibrary.ImportResult, val message: String, val lines: List<String>, val strip: Bitmap?, val inUse: Boolean) {
        val entry: EmojiSets.Imported? get() = (result as? EmojiSetLibrary.ImportResult.Done)?.entry
    }

    // Process-wide, so a page that is left and opened again finds the import where it was.
    val state = mutableStateOf<State>(State.Idle)

    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newCachedThreadPool { r -> Thread(r, "wathemer-emoji-import").apply { isDaemon = true } }
    private val current = AtomicReference<Job?>(null)
    private val watching = AtomicInteger(0)

    /** From a start until its outcome is in. */
    val running: Boolean get() = current.get() != null

    /** Starts importing [pick]; false, and nothing started, while another import runs. [prefs] is held only until this one ends. */
    fun start(context: Context, prefs: Prefs, pick: EmojiSetLibrary.Pick): Boolean {
        val job = Job()
        if (!current.compareAndSet(null, job)) return false
        val app = context.applicationContext ?: context
        state.value = State.Running(EmojiSetLibrary.Step.COPYING, EmojiGuide.PROGRESS_COPYING, 0, 0)
        worker.execute { job.run(app, prefs, pick) }
        return true
    }

    /** Asks the import to stop at its next picture; nothing once its set is being kept. */
    fun stop() {
        val job = current.get() ?: return
        if (!job.stop()) return
        val shown = state.value as? State.Running ?: return
        state.value = shown.copy(stopping = true)
    }

    /** Counts the pages that can show what an import comes to; an outcome nobody is there to see becomes a toast. */
    fun watch(on: Boolean) {
        if (on) watching.incrementAndGet() else watching.decrementAndGet()
    }

    /** What finished, handed to the one page that asks first. */
    fun take(): Outcome? {
        val finished = state.value as? State.Finished ?: return null
        state.value = State.Idle
        return finished.outcome
    }

    /** Whether a count is shown: a new step and the end of a count always are, one in between once [TICK_MS] have passed since the last. */
    internal fun shows(step: EmojiSetLibrary.Step, shownStep: EmojiSetLibrary.Step?, now: Long, shownAt: Long, done: Long, total: Long): Boolean =
        step != shownStep || now - shownAt >= TICK_MS || done == total

    /** What the dialog says while [step] runs, [done] of [total] when it counts. */
    internal fun lineOf(step: EmojiSetLibrary.Step, done: Long, total: Long): String = when (step) {
        EmojiSetLibrary.Step.COPYING -> EmojiGuide.PROGRESS_COPYING
        EmojiSetLibrary.Step.MAKING -> EmojiGuide.progressMaking(done.toInt(), total.toInt())
        EmojiSetLibrary.Step.REMAKING -> EmojiGuide.progressRemaking(done.toInt(), total.toInt())
        EmojiSetLibrary.Step.CHECKING -> EmojiGuide.PROGRESS_CHECKING
    }

    /** Puts a result into words off the main thread: the report's lines look suggestions up and its strip is a decode. */
    internal fun outcomeOf(context: Context, prefs: Prefs, result: EmojiSetLibrary.ImportResult): Outcome {
        val done = result as? EmojiSetLibrary.ImportResult.Done
        val report = done?.report
        val lines = if (done != null && report != null) runCatching { EmojiGuide.reportLines(done.entry.name, report, done.replaced) }.getOrDefault(emptyList()) else emptyList()
        val strip = if (done != null && lines.isNotEmpty()) EmojiSetLibrary.preview(context, done.entry, STRIP_WIDTH, STRIP_HEIGHT) else null
        val inUse = done != null && prefs.emojiSet == done.entry.id
        return Outcome(result, lines.firstOrNull() ?: EmojiSetLibrary.importMessage(result), lines, strip, inUse)
    }

    private fun finish(app: Context, job: Job, outcome: Outcome) {
        if (!current.compareAndSet(job, null)) return
        if (watching.get() > 0) {
            state.value = State.Finished(outcome)
        } else {
            state.value = State.Idle
            Toast.makeText(app, outcome.message, Toast.LENGTH_LONG).show()
        }
    }

    private class Job : EmojiSetLibrary.Watch {
        private val flag = AtomicInteger(RUNNING)
        private var shownStep: EmojiSetLibrary.Step? = null
        private var shownAt = 0L

        fun stop(): Boolean = flag.compareAndSet(RUNNING, STOPPING)

        override fun stopped(): Boolean = flag.get() == STOPPING

        override fun commit(): Boolean {
            if (!flag.compareAndSet(RUNNING, KEEPING)) return false
            show(EmojiSetLibrary.Step.CHECKING, EmojiGuide.PROGRESS_CHECKING, 0, 0)
            return true
        }

        override fun step(step: EmojiSetLibrary.Step, done: Long, total: Long) {
            val now = SystemClock.uptimeMillis()
            if (!shows(step, shownStep, now, shownAt, done, total)) return
            shownStep = step
            shownAt = now
            show(step, lineOf(step, done, total), done, total)
        }

        // The flags are read where the state is written, so a count posted before a Stop never takes the Stop back.
        private fun show(step: EmojiSetLibrary.Step, line: String, done: Long, total: Long) {
            main.post {
                if (current.get() === this) state.value = State.Running(step, line, done, total, flag.get() == STOPPING, flag.get() == KEEPING)
            }
        }

        fun run(app: Context, prefs: Prefs, pick: EmojiSetLibrary.Pick) {
            val outcome = try {
                val result = try {
                    EmojiSetLibrary.importPick(app, prefs, pick, this)
                } catch (e: Throwable) {
                    Log.w(TAG, "import threw: $e")
                    EmojiSetLibrary.ImportResult.Unreadable
                }
                outcomeOf(app, prefs, result)
            } catch (e: Throwable) {
                Log.w(TAG, "the outcome threw: $e")
                Outcome(EmojiSetLibrary.ImportResult.Unreadable, EmojiSetLibrary.importMessage(EmojiSetLibrary.ImportResult.Unreadable), emptyList(), null, false)
            }
            // Always handed back, so a page never waits on an import that has ended.
            main.post { finish(app, this, outcome) }
        }
    }
}

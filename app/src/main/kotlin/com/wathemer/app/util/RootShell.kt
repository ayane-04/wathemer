// Runs a script through su for the settings app and hands back what it printed; the hooks never call it.
package com.wathemer.app.util

import android.util.Log
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.TimeUnit

object RootShell {

    private const val TAG = "WaThemer.Root"

    /** More than any of the scripts print; a runaway one is cut here. */
    private const val MAX_OUTPUT = 64 * 1024

    /** [started] is false when there is no su to run; [exit] is -1 when the run was killed for taking too long. */
    class Result(val started: Boolean, val exit: Int, val output: String, val timedOut: Boolean)

    /** Blocking, so call it off the main thread; the wait covers the root manager's own prompt, and a run past [timeoutMs] is killed. */
    fun run(script: String, timeoutMs: Long): Result {
        val process = try {
            ProcessBuilder("su").redirectErrorStream(true).start()
        } catch (e: IOException) {
            Log.i(TAG, "no su: ${e.message}")
            return Result(started = false, exit = -1, output = "", timedOut = false)
        }
        val out = ByteArrayOutputStream()
        val reader = Thread({ drain(process.inputStream, out) }, "wathemer-root-out").apply {
            isDaemon = true
            start()
        }
        try {
            process.outputStream.use { it.write(script.toByteArray(Charsets.UTF_8)) }
        } catch (e: IOException) {
            // A refused su closes its input before reading it; the exit code says the rest.
            Log.i(TAG, "su did not take the script: ${e.message}")
        }
        val finished = try {
            process.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            false
        }
        if (!finished) process.destroyForcibly()
        reader.join(1_000)
        val text = synchronized(out) { out.toString(Charsets.UTF_8.name()) }
        val exit = if (finished) process.exitValue() else -1
        Log.i(TAG, "su exit $exit, ${text.length} chars" + if (finished) "" else ", killed after $timeoutMs ms")
        return Result(started = true, exit = exit, output = text, timedOut = !finished)
    }

    private fun drain(input: InputStream, out: ByteArrayOutputStream) {
        val buf = ByteArray(4096)
        try {
            input.use {
                while (true) {
                    val n = it.read(buf)
                    if (n < 0) break
                    synchronized(out) { if (out.size() < MAX_OUTPUT) out.write(buf, 0, minOf(n, MAX_OUTPUT - out.size())) }
                }
            }
        } catch (_: IOException) {
            // The process was killed under the read; what came before it is kept.
        }
    }
}

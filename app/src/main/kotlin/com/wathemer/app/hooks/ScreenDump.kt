// A temporary screen recorder for the theming audit: each screen's view tree to a file, never any text.
package com.wathemer.app.hooks

import android.app.Activity
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.DrawableContainer
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.NinePatchDrawable
import android.view.View
import android.view.ViewGroup
import android.view.ViewStub
import android.widget.ImageView
import android.widget.TextView
import com.wathemer.app.hooks.glass.forcedBgLabels
import de.robv.android.xposed.XposedBridge
import java.io.File

internal object ScreenDump {

    private const val TAG = "WaThemerDump"

    /** A debugging aid: on only in a build made for an audit, never in a release. */
    private const val ENABLED = false

    private const val MAX_LINES = 6000

    /** A screen seen again with the same tree says nothing new; a different one, up to this many per screen, does. */
    private const val PER_SCREEN = 4

    private const val DELAY_MS = 2500L

    private var seq = 0
    private val perScreen = HashMap<String, Int>()
    private val seen = HashSet<Int>()
    private val at = IntArray(2)

    fun install() {
        if (!ENABLED) return
        ActivityLifecycle.onResumed("screenDump") { a ->
            val decor = runCatching { a.window?.decorView }.getOrNull() ?: return@onResumed
            decor.postDelayed({ runCatching { dump(a, decor) }.onFailure { log("dump threw: $it") } }, DELAY_MS)
        }
        log("screen recorder on")
    }

    private fun dump(a: Activity, decor: View) {
        if (!decor.isAttachedToWindow) return
        val name = a.javaClass.name
        val n = perScreen[name] ?: 0
        if (n >= PER_SCREEN) return
        val out = StringBuilder()
        val lines = intArrayOf(0)
        var sig = name.hashCode()
        fun walk(v: View, depth: Int) {
            if (lines[0] >= MAX_LINES) return
            if (v is ViewStub) return
            sig = sig * 31 + v.javaClass.name.hashCode() * 7 + v.id + v.visibility
            out.append(describe(v, depth)).append('\n')
            lines[0]++
            if (v.visibility == View.GONE) return
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i) ?: continue, depth + 1)
        }
        walk(decor, 0)
        if (!seen.add(sig)) return
        perScreen[name] = n + 1
        val file = String.format("%03d-%s.txt", ++seq, a.javaClass.simpleName)
        val header = "# $name  lines=${lines[0]}\n"
        val dir = File(a.getExternalFilesDir(null), "wathemer-dumps")
        val text = header + out
        Thread {
            runCatching {
                dir.mkdirs()
                File(dir, file).writeText(text)
            }.onFailure { log("write threw: $it") }
        }.start()
        log("saved $file (${lines[0]} views)")
    }

    private fun describe(v: View, depth: Int): String {
        val sb = StringBuilder()
        repeat(depth) { sb.append("  ") }
        sb.append(v.javaClass.name.substringAfterLast('.'))
        val id = if (v.id != View.NO_ID) runCatching { v.resources.getResourceEntryName(v.id) }.getOrNull() else null
        if (id != null) sb.append(" #").append(id)
        v.getLocationOnScreen(at)
        sb.append(" [").append(at[0]).append(',').append(at[1]).append(' ').append(v.width).append('x').append(v.height).append(']')
        when (v.visibility) {
            View.GONE -> sb.append(" GONE")
            View.INVISIBLE -> sb.append(" INVISIBLE")
        }
        if (v.alpha < 1f) sb.append(" a=").append(String.format("%.2f", v.alpha))
        v.background?.let { sb.append(" bg=").append(drawable(it, 0)) }
        v.foreground?.let { sb.append(" fg=").append(drawable(it, 0)) }
        v.backgroundTintList?.let { sb.append(" bgTint=").append(hex(it.defaultColor)) }
        if (v.clipToOutline) sb.append(" clipOutline")
        if (v.elevation > 0f) sb.append(" elev=").append(String.format("%.1f", v.elevation))
        synchronized(forcedBgLabels) { forcedBgLabels[v] }?.let { sb.append(" ours=").append(it) }
        if (v is TextView) sb.append(" text=").append(hex(v.currentTextColor)).append(" len=").append(v.text?.length ?: 0)
        if (v is ImageView) v.drawable?.let { sb.append(" img=").append(drawable(it, 0)) }
        return sb.toString()
    }

    private fun drawable(d: Drawable, depth: Int): String {
        if (depth > 3) return "..."
        val name = d.javaClass.name.substringAfterLast('.')
        return when (d) {
            is ColorDrawable -> "Color${hex(d.color)}"
            is GradientDrawable -> {
                val fill = d.color?.defaultColor?.let { hex(it) } ?: d.colors?.joinToString("/") { hex(it) } ?: "none"
                "Gradient($fill r=${runCatching { d.cornerRadius }.getOrDefault(0f)})"
            }
            is InsetDrawable -> "Inset(${d.drawable?.let { drawable(it, depth + 1) }})"
            is LayerDrawable -> "$name[" + (0 until d.numberOfLayers).joinToString(",") { i ->
                d.getDrawable(i)?.let { drawable(it, depth + 1) } ?: "null"
            } + "]"
            is DrawableContainer -> "$name(${runCatching { drawable(d.current, depth + 1) }.getOrDefault("null")})"
            is NinePatchDrawable -> "NinePatch"
            is BitmapDrawable -> "Bitmap(${d.bitmap?.width}x${d.bitmap?.height})"
            else -> name
        } + if (d.alpha in 0..254) "@${d.alpha}" else ""
    }

    private fun hex(c: Int): String = String.format("#%08X", c)

    private fun log(msg: String) = XposedBridge.log("[$TAG] $msg")
}

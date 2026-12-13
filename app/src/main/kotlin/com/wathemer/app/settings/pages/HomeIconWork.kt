// The home screen icon's work in the settings app: the picture layer, the staged module, the root runs and the icons the page previews.
package com.wathemer.app.settings.pages

import android.content.Context
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.DisplayMetrics
import android.util.Log
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import com.wathemer.app.settings.prefs.Prefs
import com.wathemer.app.util.HomeIcon
import com.wathemer.app.util.HomeIconRefresh
import com.wathemer.app.util.RootShell
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

object HomeIconWork {

    private const val TAG = "WaThemer.HomeIcon"

    /** Long enough for a root manager's own prompt to be answered. */
    private const val ROOT_TIMEOUT_MS = 60_000L

    /** True while a root run is on. Kept for the process, so it outlives the page and an Activity a theme refresh recreates. */
    val busy = mutableStateOf(false)

    /** The last run's line, shown under Apply and Refresh home screen. */
    val result = mutableStateOf<String?>(null)

    /** Counts finished runs, so the icon the phone shows now is read again after each. */
    val runs = mutableIntStateOf(0)

    fun dir(context: Context): File = File(context.filesDir, "home_icon")

    /** The background layer made from the chosen picture; the original is not kept. */
    fun pictureFile(context: Context): File = File(dir(context), "picture.png")

    /** What Apply copies into the module, written here first so root only ever copies whole files. */
    fun stageDir(context: Context): File = File(dir(context), "module")

    /** Whether HyperOS's icon engine is on this phone; Refresh home screen has nothing to ask without it. Found, not started. */
    val hyperOs: Boolean by lazy { runCatching { Class.forName(HomeIconRefresh.ICON_ENGINE, false, HomeIconWork::class.java.classLoader) }.isSuccess }

    // ── The picture ──

    /** Makes the layer from a cropped square: the square fills the part a launcher shows and its edges stretch out to the layer's. */
    fun makePicture(context: Context, cropped: File): Boolean {
        val src = BitmapFactory.decodeFile(cropped.path) ?: return false
        val size = HomeIcon.LAYER.toFloat()
        val layer = Bitmap.createBitmap(HomeIcon.LAYER, HomeIcon.LAYER, Bitmap.Config.ARGB_8888)
        try {
            val side = minOf(src.width, src.height).toFloat()
            val scale = HomeIcon.VISIBLE / side
            val m = Matrix().apply {
                setTranslate(-(src.width - side) / 2f, -(src.height - side) / 2f)
                postScale(scale, scale)
                postTranslate(HomeIcon.INSET.toFloat(), HomeIcon.INSET.toFloat())
            }
            val paint = Paint(Paint.FILTER_BITMAP_FLAG)
            paint.shader = BitmapShader(src, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).also { it.setLocalMatrix(m) }
            Canvas(layer).drawRect(0f, 0f, size, size, paint)
            val dest = pictureFile(context)
            dest.parentFile?.mkdirs()
            // Beside the old one, then moved over it, so a failed write keeps the picture that was there.
            val part = File(dest.path + ".part")
            val written = FileOutputStream(part).use { layer.compress(Bitmap.CompressFormat.PNG, 100, it) }
            if (!written) {
                part.delete()
                return false
            }
            Files.move(part.toPath(), dest.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            return true
        } finally {
            src.recycle()
            layer.recycle()
        }
    }

    // ── Apply and Refresh ──

    /** Lays the stored choice on both apps through root and records what took; the whole run finishes even if the page is left. */
    suspend fun apply(context: Context, prefs: Prefs, onMessage: (String) -> Unit) {
        if (busy.value) return
        busy.value = true
        result.value = null
        withContext(NonCancellable) {
            val app = context.applicationContext
            val choice = HomeIcon.choice(prefs.homeIcon, HomeIcon.pictureAllowed(Build.VERSION.SDK_INT))
            val colour = prefs.homeIconColour ?: HomeIcon.PRESETS[0]
            val logo = prefs.homeIconLogo
            val picture = pictureFile(app)
            val plan = HomeIcon.plan(choice, colour, logo)
            val stamp = picture.lastModified()
            val run = withContext(Dispatchers.IO) { runApply(app, plan, picture) }
            val line = when (run) {
                is Ran.Refused -> run.why
                is Ran.Answered -> {
                    val outcome = HomeIcon.parse(run.output, plan)
                    // An app whose step failed is left at WhatsApp's own, so the choice is recorded only where one took.
                    if (outcome.root) {
                        prefs.homeIconApplied = if (outcome.hosts.any { it.state == HomeIcon.State.DONE }) HomeIcon.descriptor(choice, colour, logo, stamp) else ""
                    }
                    outcome.label?.let { Log.i(TAG, "picture label: $it") }
                    // An Apply that took nowhere takes its module and overlays off, or a later boot could lay what the page calls WhatsApp's own.
                    val undone = if (HomeIcon.undo(outcome, plan)) withContext(Dispatchers.IO) { HomeIcon.parse(printed(runRoot(HomeIcon.clearScript())), HomeIcon.CLEAR) } else null
                    undone?.let { Log.i(TAG, "undo: root ${it.root}, module ${it.module}, ${it.hosts.map { h -> h.state }}") }
                    HomeIcon.summary(outcome, plan, undone)
                }
            }
            Log.i(TAG, "apply $choice: $line")
            result.value = line
            runs.intValue++
            busy.value = false
            onMessage(line)
        }
    }

    /** Asks HyperOS to reload WhatsApp's icon; nothing restarts. */
    suspend fun refresh(context: Context, onMessage: (String) -> Unit) {
        if (busy.value) return
        busy.value = true
        result.value = null
        withContext(NonCancellable) {
            val apk = context.applicationInfo.sourceDir
            val line = withContext(Dispatchers.IO) {
                val script = runCatching { HomeIcon.refreshScript(apk) }.getOrNull()
                if (script == null) "WaThemer's own file path cannot be passed to the shell." else when (val run = runRoot(script)) {
                    is Ran.Refused -> run.why
                    is Ran.Answered -> {
                        val answer = HomeIcon.parseRefresh(run.output)
                        Log.i(TAG, "refresh cleared ${answer.cleared}, theme message ${answer.config}, broadcast ${answer.broadcast}")
                        HomeIcon.refreshSummary(answer)
                    }
                }
            }
            Log.i(TAG, "refresh: $line")
            result.value = line
            runs.intValue++
            busy.value = false
            onMessage(line)
        }
    }

    private sealed interface Ran {
        class Refused(val why: String) : Ran
        class Answered(val output: String) : Ran
    }

    /** What a run printed; a refused one printed nothing, which reads as no root. */
    private fun printed(ran: Ran): String = (ran as? Ran.Answered)?.output ?: ""

    private fun runApply(context: Context, plan: HomeIcon.Plan, picture: File): Ran {
        val script = try {
            if (plan.clears) {
                HomeIcon.clearScript()
            } else {
                if (plan.background == HomeIcon.Picture && !picture.canRead()) return Ran.Refused("Choose a picture first.")
                if (!stage(context, plan, picture)) return Ran.Refused("Couldn't write the module's files. Storage may be full.")
                HomeIcon.installScript(stageDir(context).absolutePath)
            }
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "script refused: ${e.message}")
            return Ran.Refused("WaThemer's own folder path cannot be passed to the shell.")
        }
        return runRoot(script)
    }

    private fun runRoot(script: String): Ran {
        val run = RootShell.run(script, ROOT_TIMEOUT_MS)
        return when {
            // KernelSU hides su from an app it has not allowed, so a missing su can mean either.
            !run.started -> Ran.Refused("No root for WaThemer. Allow it in your root manager, then try again.")
            run.timedOut -> Ran.Refused("The root manager did not answer. Allow WaThemer there, then try again.")
            else -> Ran.Answered(run.output)
        }
    }

    /** Writes the module's files into the stage folder, the old ones cleared first. */
    private fun stage(context: Context, plan: HomeIcon.Plan, picture: File): Boolean = try {
        val dir = stageDir(context)
        dir.deleteRecursively()
        if (!dir.mkdirs()) error("no stage folder")
        File(dir, HomeIcon.PROP_FILE).writeText(HomeIcon.moduleProp())
        File(dir, HomeIcon.SERVICE_FILE).writeText(HomeIcon.serviceScript(context.packageName))
        File(dir, HomeIcon.APPLY_FILE).writeText(HomeIcon.applyScript(plan))
        if (plan.background == HomeIcon.Picture) picture.copyTo(File(dir, HomeIcon.PICTURE_FILE), overwrite = true)
        true
    } catch (t: Throwable) {
        Log.w(TAG, "stage failed: $t")
        false
    }

    // ── The icons the page shows ──

    /** WhatsApp's own icon and its two layers, read from its APK with no overlay over them, so they stay stock whatever is applied. */
    class Original(private val res: Resources, private val icon: Int, private val background: Int, private val foreground: Int) {
        fun icon(): Drawable? = load(icon)
        fun background(): Drawable? = load(background)
        fun foreground(): Drawable? = load(foreground)

        // A new drawable each time: one inside two icons at once would share its bounds.
        private fun load(id: Int): Drawable? = if (id == 0) null else runCatching { res.getDrawableForDensity(id, DisplayMetrics.DENSITY_XXXHIGH, null) }.getOrNull()
    }

    /** The first installed app's layers; null when neither app is installed or its APK cannot be read. */
    fun original(context: Context): Original? {
        val pm = runCatching { context.packageManager }.getOrNull() ?: return null
        for (host in HomeIcon.HOSTS) {
            val found = runCatching {
                val apk = pm.getApplicationInfo(host.pkg, 0).sourceDir
                val info = pm.getPackageArchiveInfo(apk, 0)?.applicationInfo ?: return@runCatching null
                info.sourceDir = apk
                info.publicSourceDir = apk
                val res = pm.getResourcesForApplication(info)
                Original(res, info.icon, id(res, host.background, host.pkg), id(res, host.foreground, host.pkg))
            }.getOrNull()
            if (found != null) return found
        }
        return null
    }

    private fun id(res: Resources, resource: String, pkg: String): Int =
        res.getIdentifier(resource.substringAfter('/'), resource.substringBefore('/'), pkg)

    /** The icon Android serves for the first installed app now, overlays included; null when neither app is installed. */
    fun liveIcon(context: Context, px: Int): Bitmap? {
        val pm = runCatching { context.packageManager }.getOrNull() ?: return null
        for (host in HomeIcon.HOSTS) {
            val drawn = runCatching {
                val info = pm.getApplicationInfo(host.pkg, 0)
                val res = pm.getResourcesForApplication(info)
                render(res.getDrawableForDensity(info.icon, DisplayMetrics.DENSITY_XXXHIGH, null) ?: return@runCatching null, px)
            }.getOrNull()
            if (drawn != null) return drawn
        }
        return null
    }

    /** The icon [plan] would make, drawn the way Android shapes an adaptive icon on this phone. */
    fun planned(original: Original?, plan: HomeIcon.Plan, picture: Bitmap?, res: Resources, px: Int): Bitmap? {
        if (plan.clears) {
            val icon = original?.icon() ?: return render(AdaptiveIconDrawable(ColorDrawable(HomeIcon.WHATSAPP_GREEN), ColorDrawable(0)), px)
            return render(icon, px)
        }
        val back: Drawable = when (val b = plan.background) {
            is HomeIcon.Fill -> ColorDrawable(b.argb)
            HomeIcon.Picture -> BitmapDrawable(res, picture ?: return null)
            null -> original?.background() ?: ColorDrawable(HomeIcon.WHATSAPP_GREEN)
        }
        val front: Drawable = when (val f = plan.foreground) {
            is HomeIcon.Fill -> ColorDrawable(f.argb)
            HomeIcon.Picture -> BitmapDrawable(res, picture ?: return null)
            null -> original?.foreground() ?: ColorDrawable(0)
        }
        return render(AdaptiveIconDrawable(back, front), px)
    }

    /** The picture layer, small, for the previews. */
    fun pictureBitmap(context: Context): Bitmap? = runCatching { BitmapFactory.decodeFile(pictureFile(context).path) }.getOrNull()

    private fun render(drawable: Drawable, px: Int): Bitmap {
        val out = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        drawable.setBounds(0, 0, px, px)
        drawable.draw(Canvas(out))
        return out
    }
}

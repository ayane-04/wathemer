// The Theme from a photo route: the picker and crop, the reads off the main thread, and an Apply that has checked all thirteen pairs.
package com.wathemer.app.settings.pages

import android.app.Activity
import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import com.wathemer.app.hooks.wallpaper.BitmapDecoder
import com.wathemer.app.settings.components.ConfirmDialog
import com.wathemer.app.settings.components.NoticeDialog
import com.wathemer.app.settings.photo.Dim
import com.wathemer.app.settings.photo.PhotoAnalysis
import com.wathemer.app.settings.photo.PhotoInput
import com.wathemer.app.settings.photo.PhotoLook
import com.wathemer.app.settings.photo.PhotoStyle
import com.wathemer.app.settings.photo.PhotoThemeDoc
import com.wathemer.app.settings.photo.PhotoThemeDoc.Backdrop
import com.wathemer.app.settings.photo.SystemPalette
import com.wathemer.app.settings.prefs.Prefs
import com.wathemer.app.settings.prefs.ThemeFile
import com.wathemer.app.settings.prefs.ThemeLibrary
import com.wathemer.app.settings.prefs.WallpaperAsset
import com.wathemer.app.settings.preview.LocalPreviewWallpaper
import com.wathemer.app.settings.preview.ThemeSnapshot
import com.wathemer.app.settings.preview.snapshotFromPrefs
import com.wathemer.app.settings.tonal.LocalPageHost
import com.yalantis.ucrop.UCrop
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "WaThemer.PhotoTheme"
private const val CROP_PREFIX = "ucrop_photo_"
private const val NAME_PHOTO = "Theme from a photo"
private const val NAME_SYSTEM = "Material You"

/** Runs [block] and gives null when it throws; a cancellation passes through, so leaving the page ends the work instead of being logged as a failure. */
private inline fun <T : Any> orNull(what: String, block: () -> T?): T? = try {
    block()
} catch (e: CancellationException) {
    throw e
} catch (e: Throwable) {
    Log.w(TAG, "$what failed: $e")
    null
}

@Composable
fun PhotoThemeRoute() {
    val host = LocalPageHost.current
    val prefs = host.prefs
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var source by rememberSaveable { mutableStateOf(SOURCE_PHOTO) }
    var photoPath by rememberSaveable { mutableStateOf<String?>(null) }
    var photoStamp by rememberSaveable { mutableStateOf(0L) }
    var styleIndex by rememberSaveable { mutableStateOf(0) }
    // Which seed is the accent, kept for each style apart.
    val accents = listOf(rememberSaveable { mutableStateOf(0) }, rememberSaveable { mutableStateOf(0) }, rememberSaveable { mutableStateOf(0) })
    var backdropChoice by rememberSaveable { mutableStateOf(if (prefs.glassEnabled) CHOICE_GLASS else CHOICE_DIM) }
    var chatPreview by rememberSaveable { mutableStateOf(true) }

    var confirming by remember { mutableStateOf(false) }
    var showChecks by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<List<String>>(emptyList()) }

    // The picture goes through the same crop as the wallpaper's, so it is the screen's shape when it is read and when it is applied.
    val cropLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        when {
            result.resultCode == Activity.RESULT_OK && result.data != null -> {
                val cropped = UCrop.getOutput(result.data!!)?.path
                if (cropped == null) {
                    Log.w(TAG, "crop returned OK with no output Uri")
                    host.onLongMessage("Couldn't read the cropped image.")
                } else {
                    for (a in accents) a.value = 0
                    photoPath = cropped
                    photoStamp += 1
                }
            }
            result.resultCode == UCrop.RESULT_ERROR -> {
                Log.w(TAG, "crop failed: ${result.data?.let { UCrop.getError(it) }}")
                host.onLongMessage("Couldn't crop that image. Try another one.")
            }
        }
    }
    val pickLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            // A pick that never came back left its crop behind; the one in use stays.
            context.cacheDir.listFiles()?.forEach { if (it.name.startsWith(CROP_PREFIX) && it.absolutePath != photoPath) it.delete() }
            val temp = File(context.cacheDir, "$CROP_PREFIX${System.currentTimeMillis()}.png")
            val dm = context.resources.displayMetrics
            val intent = UCrop.of(uri, Uri.fromFile(temp))
                .withAspectRatio(dm.widthPixels.toFloat(), dm.heightPixels.toFloat())
                .withMaxResultSize(dm.widthPixels, dm.heightPixels)
                .getIntent(context)
            cropLauncher.launch(intent)
        }
    }

    // The wallpaper in use, or its private master when the public copy is gone.
    val ownWallpaper: String? = remember(photoStamp) {
        prefs.wallpaperPath?.takeIf { it.isNotBlank() && File(it).canRead() }
            ?: WallpaperAsset.masterFile(context).takeIf { it.canRead() }?.absolutePath
    }

    // The photo is read once per pick, so flipping to Material You and back costs nothing.
    val photoRead by produceState<PhotoRead>(PhotoRead.Idle, photoPath, photoStamp) {
        val path = photoPath
        if (path == null) {
            value = PhotoRead.Idle
            return@produceState
        }
        value = PhotoRead.Working
        value = withContext(Dispatchers.Default) {
            orNull("reading the photo") {
                val picked = accents.map { it.value }
                val work = PhotoInput.read(File(path))
                ensureActive()
                val analysis = work?.let { PhotoAnalysis.of(it) }
                ensureActive()
                if (analysis == null) {
                    PhotoRead.Failed
                } else {
                    val made = LinkedHashMap<PhotoStyle, PhotoLook>()
                    for (s in PhotoStyle.entries) {
                        ensureActive()
                        made[s] = analysis.look(s, picked[s.ordinal])
                    }
                    PhotoRead.Photo(analysis, made)
                }
            }
        } ?: PhotoRead.Failed
    }
    val systemRead by produceState<PhotoRead>(PhotoRead.Idle, source) {
        if (source != SOURCE_SYSTEM || value is PhotoRead.System) return@produceState
        value = PhotoRead.Working
        val look = withContext(Dispatchers.Default) { orNull("reading the system colours") { SystemPalette.read(context) } }
        value = if (look != null) PhotoRead.System(look) else PhotoRead.Failed
    }
    val now = if (source == SOURCE_SYSTEM) systemRead else photoRead
    // From the photo's own read, not what is showing, or flipping to Material You and back would drop the accents tapped.
    val photo = photoRead as? PhotoRead.Photo
    val looks = remember(photo) { mutableStateMapOf<PhotoStyle, PhotoLook>().also { map -> photo?.looks?.let { map.putAll(it) } } }
    val style = PhotoStyle.entries[styleIndex.coerceIn(0, PhotoStyle.entries.size - 1)]

    // Decoded off the main thread, small, for the cells; the preview card decodes its own.
    val seam = LocalPreviewWallpaper.current
    val picture by produceState<ImageBitmap?>(null, photoPath, photoStamp, seam) {
        value = null
        val path = photoPath ?: return@produceState
        value = withContext(Dispatchers.IO) { (seam ?: BitmapDecoder.decodeScaled(File(path), 240, 240))?.asImageBitmap() }
    }

    // Material You leaves the wallpaper alone, so say when the colours would not read over it.
    val behind by produceState<Dim?>(null, systemRead, source, ownWallpaper) {
        value = null
        val text = (systemRead as? PhotoRead.System)?.look?.colors?.getValue(Prefs.KEY_TEXT)
        val path = ownWallpaper
        if (source != SOURCE_SYSTEM || text == null || path == null || !prefs.wallpaperEnabled || prefs.glassEnabled) return@produceState
        value = withContext(Dispatchers.Default) {
            orNull("measuring the wallpaper") {
                val work = PhotoInput.read(File(path))
                ensureActive()
                work?.let { PhotoAnalysis.wallpaperDim(it, text) }
            }
        }
    }

    val view = PhotoView(
        source = source,
        read = now,
        looks = looks,
        style = style,
        accent = accents[style.ordinal].value,
        backdropChoice = backdropChoice,
        picture = picture,
        photoChosen = photoPath != null,
        hasOwnWallpaper = ownWallpaper != null,
        raiseDimTo = behind?.percent?.takeIf { it > prefs.wallpaperDim },
        chatPreview = chatPreview,
    )
    // Reusing the wallpaper in use keeps its blur; a new picture starts sharp.
    val blur = if (photoPath != null && photoPath == ownWallpaper) prefs.wallpaperBlur else 0

    // The theme over this phone's own settings, built the way Apply builds it, so the preview and the result cannot differ.
    val shown by produceState<ThemeSnapshot?>(null, view.look, view.backdrop, view.dim, blur, photoPath) {
        val l = view.look
        if (l == null) {
            value = null
            return@produceState
        }
        val backdrop = view.backdrop
        val dim = view.dim
        val path = if (view.withPicture) photoPath else null
        value = withContext(Dispatchers.IO) {
            orNull("building the preview") {
                val doc = PhotoThemeDoc.build(ThemeLibrary.capture(prefs, NAME_PHOTO, false), l, NAME_PHOTO, backdrop, dim, blur, 0L)
                ThemeLibrary.previewPrefs(prefs, doc, path)?.let { snapshotFromPrefs(it) }
            }
        }
    }

    fun pickAccent(s: PhotoStyle, index: Int) {
        val analysis = photo?.analysis ?: return
        accents[s.ordinal].value = index
        scope.launch {
            val made = withContext(Dispatchers.Default) { analysis.look(s, index) }
            // A later tap may have moved on while this one was computing.
            if (accents[s.ordinal].value == index) looks[s] = made
        }
    }

    fun applyNow(l: PhotoLook) {
        val name = if (source == SOURCE_SYSTEM) NAME_SYSTEM else NAME_PHOTO
        val wanted = view.withPicture
        val image = if (wanted) photoPath?.let { File(it) } else null
        scope.launch {
            busy = true
            // Leaving the page must not cut an apply in half.
            withContext(NonCancellable) {
                val report = applyLook(context, prefs, host.snapshot, l, name, view.backdrop, view.dim, blur, wanted, image)
                host.onMessage(report.message)
                if (report.notes.isNotEmpty()) notice = report.notes
                busy = false
            }
        }
    }

    val actions = PhotoActions(
        onSource = { source = it },
        onChoose = { runCatching { pickLauncher.launch("image/*") }.onFailure { host.onMessage("No image picker on this phone.") } },
        onUseMine = {
            for (a in accents) a.value = 0
            photoPath = ownWallpaper
            photoStamp += 1
        },
        onStyle = { styleIndex = it.ordinal },
        onAccent = { pickAccent(style, it) },
        onBackdrop = { backdropChoice = it },
        onChatPreview = { chatPreview = it },
        onChecks = { showChecks = true },
        onApply = {
            when {
                busy -> host.onMessage("Still finishing the last one.")
                // Asked here, as the Wallpaper page asks, so the confirm is never followed by a refusal.
                view.withPicture && !WallpaperAsset.hasAllFilesAccess() -> {
                    host.onLongMessage("Allow all-files access for the wallpaper, then apply again.")
                    WallpaperAsset.requestAllFilesAccess(context)
                }
                else -> confirming = true
            }
        },
    )

    PhotoThemeContent(view, shown ?: host.snapshot.value, actions)

    val ready = view.look
    if (confirming && ready != null) {
        ConfirmDialog(
            title = "Apply this theme?",
            body = remember(ready, view.backdrop, view.dim) { applyText(prefs, ready, view.backdrop, view.dim) },
            confirmLabel = "Apply",
            onConfirm = {
                confirming = false
                applyNow(ready)
            },
            onDismiss = { confirming = false },
        )
    }
    if (showChecks && ready != null) ChecksDialog(ready) { showChecks = false }
    if (notice.isNotEmpty()) NoticeDialog(notice) { notice = emptyList() }
}

/** Writes [look] as a theme file and applies it; the user's own look stays as the undo copy while the phone still holds what this page applied last. */
private suspend fun applyLook(
    context: Context,
    prefs: Prefs,
    snapshot: MutableState<ThemeSnapshot>,
    look: PhotoLook,
    name: String,
    backdrop: Backdrop,
    dim: Int,
    blur: Int,
    wanted: Boolean,
    photo: File?,
): ApplyReport {
    val file = File(context.cacheDir, "photo_theme.wathemer")
    return try {
        // The theme file drops a picture it cannot read and still switches the wallpaper on, which would wipe the user's.
        if (wanted && (photo == null || !withContext(Dispatchers.IO) { photo.canRead() && photo.length() > 0 })) {
            return ApplyReport("That photo can't be read any more. Choose it again.", emptyList())
        }
        val written = withContext(Dispatchers.IO) {
            val doc = PhotoThemeDoc.build(ThemeLibrary.capture(prefs, name, false), look, name, backdrop, dim, blur, System.currentTimeMillis())
            FileOutputStream(file).use { ThemeFile.write(it, doc, photo) }
        }
        if (!written) return ApplyReport("Couldn't prepare that theme.", emptyList())
        applyThemeFile(context, prefs, snapshot, file, keepUndo = true, ownLook = true)
    } catch (e: Throwable) {
        Log.w(TAG, "apply failed: $e")
        ApplyReport("Couldn't apply that theme.", emptyList())
    } finally {
        file.delete()
    }
}

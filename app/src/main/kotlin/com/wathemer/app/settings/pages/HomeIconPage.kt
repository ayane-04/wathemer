// The Home screen icon page: WhatsApp's own, a colour or your picture, laid on WhatsApp's real icon through root by Apply.
package com.wathemer.app.settings.pages

import android.app.Activity
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.wathemer.app.settings.nav.Screen
import com.wathemer.app.settings.picker.ColorPickerSheet
import com.wathemer.app.settings.prefs.Prefs
import com.wathemer.app.settings.registry.Setting
import com.wathemer.app.settings.tonal.ActionRow
import com.wathemer.app.settings.tonal.ColourRow
import com.wathemer.app.settings.tonal.Glyph
import com.wathemer.app.settings.tonal.LocalHighlight
import com.wathemer.app.settings.tonal.LocalPageHost
import com.wathemer.app.settings.tonal.NoteRow
import com.wathemer.app.settings.tonal.PickCell
import com.wathemer.app.settings.tonal.PrefValue
import com.wathemer.app.settings.tonal.TonalColors
import com.wathemer.app.settings.tonal.TonalDims
import com.wathemer.app.settings.tonal.TonalPage
import com.wathemer.app.settings.tonal.TonalType
import com.wathemer.app.settings.tonal.actionRow
import com.wathemer.app.settings.tonal.rememberFlash
import com.wathemer.app.settings.tonal.rememberPref
import com.wathemer.app.settings.tonal.switchRow
import com.wathemer.app.util.HomeIcon
import com.yalantis.ucrop.UCrop
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "WaThemer.HomeIcon"
private const val CROP_PREFIX = "ucrop_homeicon_"

private val PreviewHeight = 176.dp
private val PreviewIconSize = 88.dp
private val PreviewCaptionGap = 10.dp
private val CellIconSize = 52.dp
private val SwatchCircle = 36.dp
private val SwatchTop = 14.dp

/** The Icons row names what the last Apply laid, which is what the phone shows. */
internal fun homeIconLabel(prefs: Prefs): String = HomeIcon.label(HomeIcon.appliedChoice(prefs.homeIconApplied))

@Composable
fun HomeIconRoute() {
    val host = LocalPageHost.current
    val prefs = host.prefs
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val choice = rememberPref({ HomeIcon.choice(prefs.homeIcon, HomeIcon.pictureAllowed(Build.VERSION.SDK_INT)) }, { prefs.homeIcon = it })
    var pictureStamp by remember { mutableLongStateOf(HomeIconWork.pictureFile(context).lastModified()) }
    var making by remember { mutableStateOf(false) }

    val cropLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        when {
            result.resultCode == Activity.RESULT_OK && result.data != null -> {
                val cropped = UCrop.getOutput(result.data!!)?.path
                if (cropped == null) {
                    Log.w(TAG, "crop returned OK with no output Uri")
                    host.onLongMessage("Couldn't read the cropped image.")
                } else {
                    making = true
                    scope.launch {
                        // The picture and the choice belong together, so leaving the page does not stop half of it.
                        withContext(NonCancellable) {
                            val app = context.applicationContext
                            val made = withContext(Dispatchers.IO) {
                                val ok = runCatching { HomeIconWork.makePicture(app, File(cropped)) }
                                    .onFailure { Log.w(TAG, "picture failed: $it") }
                                    .getOrDefault(false)
                                File(cropped).delete()
                                ok
                            }
                            making = false
                            if (made) {
                                pictureStamp = HomeIconWork.pictureFile(app).lastModified()
                                if (choice.value != HomeIcon.PICTURE) choice.set(HomeIcon.PICTURE)
                            } else {
                                host.onLongMessage("Couldn't make the picture. Try another one.")
                            }
                        }
                    }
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
            // A pick that never came back left its crop behind.
            context.cacheDir.listFiles()?.forEach { if (it.name.startsWith(CROP_PREFIX)) it.delete() }
            val temp = File(context.cacheDir, "$CROP_PREFIX${System.currentTimeMillis()}.png")
            // PNG, so a picture with its own clear parts keeps them.
            val options = UCrop.Options().apply { setCompressionFormat(Bitmap.CompressFormat.PNG) }
            val intent = UCrop.of(uri, Uri.fromFile(temp))
                .withAspectRatio(1f, 1f)
                .withMaxResultSize(HomeIcon.CROP, HomeIcon.CROP)
                .withOptions(options)
                .getIntent(context)
            runCatching { cropLauncher.launch(intent) }.onFailure { host.onLongMessage("Couldn't open the crop screen.") }
        }
    }

    HomeIconContent(
        choice = choice,
        pictureStamp = pictureStamp,
        making = making,
        onChoose = { runCatching { pickLauncher.launch("image/*") }.onFailure { host.onLongMessage("No image picker on this phone.") } },
        onApply = { scope.launch { HomeIconWork.apply(context, prefs, host.onMessage) } },
        onRefresh = { scope.launch { HomeIconWork.refresh(context, host.onMessage) } },
    )
}

/** The page without its launchers, so a preview can draw it; [pictureStamp] is the picture file's time, 0 when there is none. */
@Composable
internal fun HomeIconContent(
    choice: PrefValue<String>,
    pictureStamp: Long,
    making: Boolean,
    onChoose: () -> Unit,
    onApply: () -> Unit,
    onRefresh: () -> Unit,
) {
    val host = LocalPageHost.current
    val prefs = host.prefs
    val context = LocalContext.current
    val colour = rememberPref({ prefs.homeIconColour ?: HomeIcon.PRESETS[0] }, { prefs.homeIconColour = it })
    val logo = rememberPref({ prefs.homeIconLogo }, { prefs.homeIconLogo = it })
    val busy by HomeIconWork.busy
    val result by HomeIconWork.result
    val runs by HomeIconWork.runs
    val pictureAllowed = HomeIcon.pictureAllowed(Build.VERSION.SDK_INT)
    val hasPicture = pictureStamp > 0L
    val density = LocalDensity.current
    val bigPx = with(density) { PreviewIconSize.roundToPx() }
    val cellPx = with(density) { CellIconSize.roundToPx() }

    // Off the main thread: WhatsApp's stock layers once, the picture once per pick, the icon on the phone after every run.
    val original by produceState<HomeIconWork.Original?>(null) { value = withContext(Dispatchers.IO) { HomeIconWork.original(context) } }
    val picture by produceState<Bitmap?>(null, pictureStamp) {
        value = if (pictureStamp > 0L) withContext(Dispatchers.IO) { HomeIconWork.pictureBitmap(context) } else null
    }
    val now by produceState<ImageBitmap?>(null, runs) {
        value = withContext(Dispatchers.IO) { HomeIconWork.liveIcon(context, bigPx)?.asImageBitmap() }
    }
    val plan = HomeIcon.plan(choice.value, colour.value, logo.value)
    val after by produceState<ImageBitmap?>(null, original, picture, choice.value, colour.value, logo.value) {
        value = withContext(Dispatchers.Default) { HomeIconWork.planned(original, plan, picture, context.resources, bigPx)?.asImageBitmap() }
    }
    val cells by produceState<List<ImageBitmap?>>(emptyList(), original, picture, colour.value, logo.value) {
        value = withContext(Dispatchers.Default) {
            HomeIcon.CHOICES.map { c ->
                if (c == HomeIcon.PICTURE && picture == null) null
                else HomeIconWork.planned(original, HomeIcon.plan(c, colour.value, logo.value), picture, context.resources, cellPx)?.asImageBitmap()
            }
        }
    }
    val applied = remember(runs) { prefs.homeIconApplied }
    val waiting = HomeIcon.descriptor(choice.value, colour.value, logo.value, pictureStamp) != applied

    TonalPage(Screen.ExtrasHomeIcon, preview = { IconPreview(now, after) }, previewHeight = PreviewHeight) {
        block("choices", settings = listOf(Setting.HOME_ICON_CHOICE)) {
            ChoiceCells(choice.value, cells, pictureAllowed) { picked ->
                if (picked != choice.value) choice.set(picked)
                if (picked == HomeIcon.PICTURE && !hasPicture) onChoose()
            }
        }
        if (choice.value == HomeIcon.COLOUR) {
            group { tile(Setting.HOME_ICON_COLOUR, Setting.HOME_ICON_COLOUR) { BackgroundColourRow(colour) } }
            block("swatches") { Swatches(colour, prefs.primary) }
        }
        if (choice.value == HomeIcon.PICTURE) {
            group {
                actionRow(
                    "picture",
                    { if (hasPicture) "Choose another picture" else Setting.HOME_ICON_PICTURE.title },
                    summary = { if (making) "Working" else null },
                    glyph = Glyph.Plus,
                    setting = Setting.HOME_ICON_PICTURE,
                ) { if (!making && pictureAllowed) onChoose() }
                switchRow(Setting.HOME_ICON_LOGO, checked = { logo.value }, onCheckedChange = { logo.set(it) }, enabled = { pictureAllowed })
            }
        }
        group {
            actionRow(
                "apply",
                { Setting.HOME_ICON_APPLY.title },
                summary = { if (busy) "Working" else if (waiting) "Not on the phone yet" else if (applied.isEmpty()) null else "Applied" },
                glyph = Glyph.Check,
                setting = Setting.HOME_ICON_APPLY,
            ) { if (!busy && !making) onApply() }
            tile("refresh", Setting.HOME_ICON_REFRESH) {
                // Only HyperOS has a refresh to ask for, so elsewhere the row stays dim.
                Box(Modifier.alpha(if (HomeIconWork.hyperOs) 1f else TonalDims.DimmedAlpha)) {
                    ActionRow(
                        Setting.HOME_ICON_REFRESH.title,
                        summary = if (HomeIconWork.hyperOs) null else "Needs HyperOS",
                        glyph = Glyph.Reset,
                    ) {
                        if (!HomeIconWork.hyperOs) host.onMessage("Refresh home screen needs HyperOS.")
                        else if (!busy) onRefresh()
                    }
                }
            }
        }
        note("result") { result?.let { NoteRow(it) } }
        note("root") { NoteRow("Needs root.") }
        note("theme") { if (HomeIconWork.hyperOs) NoteRow("Your HyperOS theme's own WhatsApp icon wins over this.") }
        note("themed") { NoteRow("Themed icons show WhatsApp's own glyph.") }
        note("android") { if (HomeIcon.PICTURE_ALLOWED && !pictureAllowed) NoteRow("Your picture needs Android 14 or newer.") }
    }
}

/** The icon the phone shows now beside the one Apply would make. */
@Composable
private fun IconPreview(now: ImageBitmap?, after: ImageBitmap?) {
    Row(
        Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(TonalDims.PreviewRadius))
            .background(TonalColors.PreviewBg),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PreviewIcon(now, "Now", "The icon now")
        PreviewIcon(after, "After Apply", "The icon after Apply")
    }
}

@Composable
private fun PreviewIcon(icon: ImageBitmap?, caption: String, description: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(PreviewCaptionGap)) {
        IconImage(icon, PreviewIconSize, description)
        Text(caption, style = TonalType.PickLabel)
    }
}

/** A drawn icon, or an empty square of its size while it loads or when there is none. */
@Composable
private fun IconImage(icon: ImageBitmap?, size: Dp, description: String?) {
    if (icon == null) {
        Box(Modifier.size(size).clip(RoundedCornerShape(size / 4)).background(TonalColors.Track))
    } else {
        Image(
            icon,
            contentDescription = description,
            modifier = Modifier.size(size),
        )
    }
}

/** WhatsApp's own, Colour and Your picture, each drawn as the icon it makes; [pictureAllowed] false dims Your picture and takes no touch. */
@Composable
private fun ChoiceCells(selected: String, icons: List<ImageBitmap?>, pictureAllowed: Boolean, onPick: (String) -> Unit) {
    val flash = rememberFlash(LocalHighlight.current == Setting.HOME_ICON_CHOICE)
    Column(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(TonalDims.GridGap)) {
        Text(
            Setting.HOME_ICON_CHOICE.title,
            style = TonalType.Heading,
            modifier = Modifier.padding(start = TonalDims.HeadingStart, top = TonalDims.HeadingTop).semantics { heading() },
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(TonalDims.GridGap)) {
            HomeIcon.CHOICES.forEachIndexed { i, c ->
                val enabled = c != HomeIcon.PICTURE || pictureAllowed
                val dim by animateFloatAsState(
                    targetValue = if (enabled) 1f else TonalDims.DimmedAlpha,
                    animationSpec = tween(TonalDims.DimMillis, easing = TonalDims.Emphasized),
                    label = "dim",
                )
                PickCell(
                    label = HomeIcon.label(c),
                    selected = c == selected,
                    onClick = { onPick(c) },
                    modifier = Modifier.weight(1f).graphicsLayer { alpha = dim },
                    flash = { flash.value },
                    labelLines = 2,
                    enabled = enabled,
                ) {
                    IconImage(icons.getOrNull(i), CellIconSize, null)
                }
            }
        }
    }
}

/** The colour row that opens the picker; the colour is used as it is picked, opacity included. */
@Composable
private fun BackgroundColourRow(colour: PrefValue<Int>) {
    val host = LocalPageHost.current
    val prefs = host.prefs
    var picking by remember { mutableStateOf(false) }
    ColourRow(Setting.HOME_ICON_COLOUR, colour.value, global = null, onClick = { picking = true }, onReset = {})
    if (picking) {
        val recents = remember { prefs.recents }
        ColorPickerSheet(
            title = Setting.HOME_ICON_COLOUR.title,
            initialColor = colour.value,
            recents = recents,
            onDismiss = { picking = false },
            onApply = { picked ->
                colour.set(picked)
                prefs.pushRecent(picked)
                picking = false
            },
        )
    }
}

/** The Accent and the three ready colours; a tap copies one in, and the icon does not follow the Accent after that. */
@Composable
private fun Swatches(colour: PrefValue<Int>, accent: Int) {
    val swatches = listOf("Accent" to accent) + HomeIcon.PRESET_NAMES.zip(HomeIcon.PRESETS)
    Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(TonalDims.GridGap)) {
        for ((name, argb) in swatches) {
            PickCell(
                label = name,
                selected = colour.value == argb,
                onClick = { if (colour.value != argb) colour.set(argb) },
                modifier = Modifier.weight(1f),
                artHeight = Dp.Unspecified,
            ) {
                Box(Modifier.padding(top = SwatchTop).size(SwatchCircle).clip(CircleShape).background(Color(argb)))
            }
        }
    }
}

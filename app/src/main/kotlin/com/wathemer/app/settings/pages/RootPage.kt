// The landing page: the live preview, search, the one-time What moved card, and every top-level destination with its state.
package com.wathemer.app.settings.pages

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import com.wathemer.app.BuildConfig
import com.wathemer.app.settings.UiFlags
import com.wathemer.app.settings.components.restartWhatsApp
import com.wathemer.app.settings.nav.Screen
import com.wathemer.app.settings.prefs.Prefs
import com.wathemer.app.settings.prefs.ThemeLibrary
import com.wathemer.app.settings.preview.ThemeSnapshot
import com.wathemer.app.settings.preview.WaPreview
import com.wathemer.app.settings.preview.WaPreviewKind
import com.wathemer.app.settings.tonal.Glyph
import com.wathemer.app.settings.tonal.GlyphIcon
import com.wathemer.app.settings.tonal.LocalPageHost
import com.wathemer.app.settings.tonal.MenuAction
import com.wathemer.app.settings.tonal.PageTitle
import com.wathemer.app.settings.tonal.PreviewCard
import com.wathemer.app.settings.tonal.TonalColors
import com.wathemer.app.settings.tonal.TonalDims
import com.wathemer.app.settings.tonal.TonalPage
import com.wathemer.app.settings.tonal.TonalPress
import com.wathemer.app.settings.tonal.TonalType
import com.wathemer.app.settings.tonal.designHeightOf
import com.wathemer.app.settings.tonal.pageRow
import com.wathemer.app.settings.tonal.reseed
import com.wathemer.app.store.StoreConfig
import com.wathemer.app.store.StoreFiles
import com.wathemer.app.update.isNewerVersion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val MovedLines = listOf(
    "Ticks are now together in Chats > Ticks",
    "Row dividers moved to Home screen > Chat list",
    "Use iOS icon pack moved to Extras > Icons",
)

/** Kept apart from [MovedLines]: it has a flag of its own, so a card dismissed long ago shows this line alone. */
private const val ScreensMovedLine = "Customize Screens moved from Liquid Glass to the main page, with Tab order in it"

/** [listState] is for previews that start scrolled. */
@Composable
fun RootPage(listState: LazyListState = rememberLazyListState()) {
    val context = LocalContext.current
    var themeCount by remember { mutableIntStateOf(-1) }
    var storeHint by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        val (count, hint) = withContext(Dispatchers.IO) {
            val slots = runCatching { ThemeLibrary.list(context) }.getOrDefault(emptyList())
            slots.size to storeHintOf(context, slots)
        }
        themeCount = count
        storeHint = hint
    }
    RootContent(listState, { themeCount }, { storeHint })
}

/** The page without the library read, so a preview can hand it a count and a store hint. */
@Composable
internal fun RootContent(listState: LazyListState, themeCountOf: () -> Int, storeHint: () -> String?) {
    val host = LocalPageHost.current
    val prefs = host.prefs
    val snapshot = host.snapshot
    val context = LocalContext.current
    var themed by remember { mutableStateOf(prefs.hasGlobalTheme()) }
    // From the last check only; opening this screen never goes to the network.
    val newer = isNewerVersion(prefs.updateVersion, BuildConfig.VERSION_NAME)
    val menu = remember(themed) {
        buildList {
            add(MenuAction("Restart WhatsApp") { restartWhatsApp(context, host.onMessage) })
            add(MenuAction(Screen.Updates.title) { host.nav.push(Screen.Updates) })
            // A reset, not a toggle: there is no "on" state, only accumulated choices to clear.
            if (themed) {
                add(
                    MenuAction("Reset to stock WhatsApp") {
                        prefs.resetToStock()
                        themed = false
                        snapshot.reseed(prefs)
                        host.onMessage("Reset to stock.")
                    },
                )
            }
        }
    }
    TonalPage(
        screen = Screen.CategoryList,
        showBack = false,
        title = PageTitle.Wordmark,
        menu = menu,
        preview = {
            PreviewCard(TonalDims.PreviewRoot, Color(snapshot.value.background), designHeightOf(WaPreviewKind.HomeFull)) {
                WaPreview(WaPreviewKind.HomeFull, snapshot.value)
            }
        },
        previewHeight = TonalDims.PreviewRoot,
        listState = listState,
    ) {
        block("search") { SearchPill { host.searching = true } }
        block("moved") { MovedBlock() }
        heading("Appearance", root = true)
        group {
            pageRow(Screen.GlobalColors, state = { snapshot.value.let { detectPresetName(it.primary, it.background, it.text) } })
            pageRow(Screen.Homescreen)
            pageRow(Screen.Chat)
            pageRow(Screen.GlassScreens, summary = { changesInScreens(prefs) ?: Screen.GlassScreens.summary })
            pageRow(Screen.Wallpaper, state = { wallpaperState(snapshot.value) })
            pageRow(Screen.LiquidGlass, state = { glassState(prefs, snapshot.value) })
            pageRow(Screen.Extras)
        }
        heading("Themes", root = true)
        group {
            pageRow(
                Screen.Themes,
                state = {
                    val themeCount = themeCountOf()
                    when {
                        themeCount < 0 -> null
                        themeCount == 0 -> "None"
                        else -> "$themeCount"
                    }
                },
            )
            pageRow(Screen.ThemeStore, state = storeHint)
            if (newer) pageRow(Screen.Updates, state = { prefs.updateVersion }, title = "Update available")
        }
        group { pageRow(Screen.Donate) }
    }
}

private fun wallpaperState(snap: ThemeSnapshot): String {
    val hasImage = !snap.wallpaperPath.isNullOrBlank()
    return when {
        snap.wallpaperEnabled && hasImage -> "On"
        hasImage -> "Off"
        else -> "Not set"
    }
}

// The dependency in the row itself, before the tap.
private fun glassState(prefs: Prefs, snap: ThemeSnapshot): String = when {
    prefs.glassEnabled -> "On"
    snap.wallpaperEnabled && !snap.wallpaperPath.isNullOrBlank() -> "Off"
    else -> "Needs a wallpaper"
}

/** From the summary the last store visit left, never the network: updates waiting for saved themes, else the store's size. */
private fun storeHintOf(context: Context, slots: List<ThemeLibrary.Slot>): String? {
    val summary = StoreFiles.readSummary(context, StoreConfig.TARGET.storeId) ?: return null
    val held = HashMap<String, Int>()
    for (slot in slots) slot.doc.store?.let { ref -> held[ref.id] = maxOf(ref.version, held[ref.id] ?: 0) }
    val updates = held.count { (id, version) -> (summary.latest[id] ?: 0) > version }
    return when {
        updates == 1 -> "1 update"
        updates > 1 -> "$updates updates"
        summary.themes > 0 -> "${summary.themes}"
        else -> null
    }
}

internal fun detectPresetName(primary: Int, background: Int, text: Int): String = when {
    primary == Prefs.DEFAULT_PRIMARY && background == Prefs.DEFAULT_BACKGROUND && text == Prefs.DEFAULT_TEXT -> "Stock"
    else -> PRESETS.firstOrNull { it.primary == primary && it.background == background && it.text == text }?.label ?: "Custom"
}

// ── Search pill ──

/** The field-shaped button that opens the search overlay. */
@Composable
internal fun SearchPill(onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(TonalDims.SearchPillHeight)
            .clip(RoundedCornerShape(TonalDims.SearchPillHeight / 2))
            .background(TonalColors.Raised)
            .clickable(interactionSource = null, indication = TonalPress, role = Role.Button, onClick = onClick)
            .padding(horizontal = TonalDims.SearchPillPadH),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TonalDims.SearchPillGap),
    ) {
        GlyphIcon(Glyph.Search, TonalColors.Muted, TonalDims.SearchPillGlyph)
        Text(SEARCH_LABEL, style = TonalType.SearchHint)
    }
}

// ── What moved ──

// The block stays in the list when dismissed and draws nothing, so the shell leaves no gap where the card was.
@Composable
private fun MovedBlock() {
    val context = LocalContext.current
    AnimatedVisibility(
        visible = !UiFlags.movedDismissed.value || !UiFlags.screensMovedDismissed.value,
        exit = fadeOut(tween(TonalDims.MovedFadeMillis)) + scaleOut(tween(TonalDims.MovedScaleMillis), TonalDims.MovedScaleTo),
    ) {
        MovedCard { UiFlags.dismissMoved(context) }
    }
}

/** The one-time note about settings that changed place; [onDismiss] is the close button. */
@Composable
internal fun MovedCard(onDismiss: () -> Unit) {
    // Taken once, so the lines stay while the card fades out after the flags flip.
    val lines = remember {
        buildList {
            if (!UiFlags.movedDismissed.value) addAll(MovedLines)
            if (!UiFlags.screensMovedDismissed.value) add(ScreensMovedLine)
        }
    }
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(TonalDims.MovedRadius)).background(TonalColors.CoralTonal)) {
        Column(Modifier.padding(horizontal = TonalDims.MovedPadH, vertical = TonalDims.MovedPadV)) {
            Text(
                "What moved",
                style = TonalType.MovedTitleStyle,
                modifier = Modifier.padding(end = TonalDims.MovedTitleEnd, bottom = TonalDims.MovedTitleGap).semantics { heading() },
            )
            Column(verticalArrangement = Arrangement.spacedBy(TonalDims.MovedLineGap)) {
                for (line in lines) MovedLine(line)
            }
        }
        MovedClose(onDismiss, Modifier.align(Alignment.TopEnd))
    }
}

@Composable
private fun MovedLine(text: String) {
    Text(
        text,
        style = TonalType.MovedLine,
        modifier = Modifier
            .drawBehind {
                val d = TonalDims.MovedBullet.toPx()
                val x = if (layoutDirection == LayoutDirection.Rtl) size.width - d / 2f else d / 2f
                // On the middle of the first line, so a larger font keeps the bullet with its text.
                val y = TonalType.MovedLine.lineHeight.toPx() / 2f + TonalDims.MovedBulletDrop.toPx()
                drawCircle(TonalColors.Coral, radius = d / 2f, center = Offset(x, y))
            }
            .padding(start = TonalDims.MovedLineStart),
    )
}

// The visible circle is smaller than a fingertip, so the touch target grows around it.
@Composable
private fun MovedClose(onClick: () -> Unit, modifier: Modifier) {
    val reach = (TonalDims.BarButton - TonalDims.MovedClose) / 2
    Box(
        modifier
            .padding(top = TonalDims.MovedCloseInset - reach, end = TonalDims.MovedCloseInset - reach)
            .size(TonalDims.BarButton)
            .clickable(
                interactionSource = null,
                indication = ripple(bounded = false, radius = TonalDims.MovedClose / 2),
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { contentDescription = "Dismiss" },
        contentAlignment = Alignment.Center,
    ) {
        GlyphIcon(Glyph.Close, TonalColors.MovedClose, TonalDims.MovedCloseGlyph)
    }
}

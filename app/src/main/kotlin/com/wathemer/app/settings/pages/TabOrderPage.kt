// The Tab order page: the home tabs in the order the bar will take, moved by dragging, the two presets, and the You tab row.
package com.wathemer.app.settings.pages

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.wathemer.app.settings.nav.Screen
import com.wathemer.app.settings.prefs.Prefs
import com.wathemer.app.settings.registry.Setting
import com.wathemer.app.settings.tonal.GroupScope
import com.wathemer.app.settings.tonal.LocalPageHost
import com.wathemer.app.settings.tonal.NoteRow
import com.wathemer.app.settings.tonal.PrefValue
import com.wathemer.app.settings.tonal.SideSwitch
import com.wathemer.app.settings.tonal.TilePosition
import com.wathemer.app.settings.tonal.TonalColors
import com.wathemer.app.settings.tonal.TonalDims
import com.wathemer.app.settings.tonal.TonalPage
import com.wathemer.app.settings.tonal.TonalShapes
import com.wathemer.app.settings.tonal.TonalType
import com.wathemer.app.settings.tonal.actionRow
import com.wathemer.app.settings.tonal.rememberPref
import com.wathemer.app.util.TabOrder
import kotlin.math.roundToInt

@Composable
fun GlassTabOrderPage() {
    val prefs = LocalPageHost.current.prefs
    val stored = rememberPref({ prefs.glassTabOrder }, { prefs.glassTabOrder = it })
    val youTab = rememberPref({ prefs.glassYouTab }, { prefs.glassYouTab = it })
    // An untouched order means iOS's under New Glass Style with the glass on, so the list shows what the bar would show.
    val order = remember { mutableStateListOf<TabOrder.Tab>().apply { addAll(TabOrder.shown(stored.value, TabOrder.newStyle(prefs.glassEnabled, prefs.glassIosStyle))) } }
    TonalPage(Screen.GlassTabOrder) {
        block("tabs") { TabList(order) { write(stored, TabOrder.encode(order)) } }
        group {
            preset(Setting.TAB_ORDER_WHATSAPP, TabOrder.WHATSAPP) { pick(stored, order, TabOrder.WHATSAPP_OWN, TabOrder.WHATSAPP) }
            preset(Setting.TAB_ORDER_IOS, TabOrder.IOS) { pick(stored, order, TabOrder.encode(TabOrder.IOS), TabOrder.IOS) }
        }
        block("youTab", settings = listOf(Setting.TAB_ORDER_YOU_TAB)) { YouTabChoice(youTab) }
        note("skipped") { NoteRow("Tabs your WhatsApp doesn't have are skipped.") }
    }
}

/** The order as the Customize Screens page lists it under its row. */
internal fun tabOrderSummary(prefs: Prefs): String =
    TabOrder.shown(prefs.glassTabOrder, TabOrder.newStyle(prefs.glassEnabled, prefs.glassIosStyle)).joinToString(", ") { it.title }

private fun GroupScope.preset(setting: Setting, tabs: List<TabOrder.Tab>, onClick: () -> Unit) {
    actionRow(setting, title = { setting.title }, summary = { tabs.joinToString(", ") { it.title } }, setting = setting, onClick = onClick)
}

private fun pick(stored: PrefValue<String>, order: SnapshotStateList<TabOrder.Tab>, value: String, tabs: List<TabOrder.Tab>) {
    write(stored, value)
    order.clear()
    order.addAll(tabs)
}

/** Every write asks for a WhatsApp restart, so an unchanged value is not written. */
private fun write(stored: PrefValue<String>, value: String) {
    if (stored.value != value) stored.set(value)
}

/** In the order of TabOrder's YOU_ values, which the pref stores. */
private val YouTabLabels = listOf("Default", "Show", "Hide")

private const val YouTabNote = "Default shows the tab with New Glass Style and leaves it to WhatsApp otherwise. " +
    "WaEnhancer's \"New Settings Style\" option sets the same WhatsApp setting and may decide it when WaEnhancer is installed."

/** WhatsApp's own You tab in one pill, with what else can set it written under it. */
@Composable
private fun YouTabChoice(youTab: PrefValue<Int>) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(TonalDims.GridGap)) {
        Text(
            Setting.TAB_ORDER_YOU_TAB.title,
            style = TonalType.Heading,
            modifier = Modifier.padding(start = TonalDims.HeadingStart, top = TonalDims.HeadingTop).semantics { heading() },
        )
        SideSwitch(YouTabLabels, youTab.value) { if (youTab.value != it) youTab.set(it) }
        NoteRow(YouTabNote)
    }
}

/** The tabs as one group of tiles; a tile moves by its handle, or by TalkBack's move actions. */
@Composable
private fun TabList(order: SnapshotStateList<TabOrder.Tab>, onMoved: () -> Unit) {
    val gapPx = with(LocalDensity.current) { TonalDims.TileGap.toPx() }
    var rowPx by remember { mutableFloatStateOf(0f) }
    var dragged by remember { mutableStateOf<TabOrder.Tab?>(null) }
    var offset by remember { mutableFloatStateOf(0f) }
    var before by remember { mutableStateOf<List<TabOrder.Tab>>(emptyList()) }

    fun start(tab: TabOrder.Tab) {
        dragged = tab
        offset = 0f
        before = order.toList()
    }

    fun follow(tab: TabOrder.Tab, dy: Float) {
        val slot = rowPx + gapPx
        if (slot <= 0f) return
        offset += dy
        val from = order.indexOf(tab)
        val to = (from + (offset / slot).roundToInt()).coerceIn(0, order.lastIndex)
        if (to != from) {
            order.removeAt(from)
            order.add(to, tab)
            offset -= (to - from) * slot
        }
        // Past either end the tile only leans, so it cannot be pulled away from the group.
        val at = order.indexOf(tab)
        offset = offset.coerceIn(if (at == 0) -slot * 0.3f else -slot, if (at == order.lastIndex) slot * 0.3f else slot)
    }

    fun end() {
        dragged = null
        offset = 0f
        if (order.toList() != before) onMoved()
    }

    fun move(from: Int, to: Int) {
        if (to !in order.indices) return
        order.add(to, order.removeAt(from))
        onMoved()
    }

    Column(verticalArrangement = Arrangement.spacedBy(TonalDims.TileGap)) {
        order.forEachIndexed { index, tab ->
            key(tab) {
                val lifted = dragged == tab
                val shape = TonalShapes.of(if (lifted) TilePosition.Only else positionOf(index, order.size))
                Row(
                    Modifier
                        .zIndex(if (lifted) 1f else 0f)
                        .graphicsLayer { translationY = if (lifted) offset else 0f }
                        .fillMaxWidth()
                        .onSizeChanged { rowPx = it.height.toFloat() }
                        .shadow(if (lifted) 6.dp else 0.dp, shape)
                        .clip(shape)
                        .background(if (lifted) TonalColors.Raised else TonalColors.Tile)
                        .semantics(mergeDescendants = true) {
                            customActions = listOfNotNull(
                                if (index > 0) CustomAccessibilityAction("Move up") { move(index, index - 1); true } else null,
                                if (index < order.lastIndex) CustomAccessibilityAction("Move down") { move(index, index + 1); true } else null,
                            )
                        }
                        .heightIn(min = TonalDims.RowMinCompact)
                        .padding(start = TonalDims.RowPadH),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(tab.title, style = TonalType.RowTitle, modifier = Modifier.weight(1f))
                    DragHandle(
                        Modifier.pointerInput(tab) {
                            detectDragGestures(
                                onDragStart = { start(tab) },
                                onDragEnd = { end() },
                                onDragCancel = { end() },
                            ) { change, amount ->
                                change.consume()
                                follow(tab, amount.y)
                            }
                        },
                    )
                }
            }
        }
    }
}

private fun positionOf(index: Int, size: Int): TilePosition = when {
    size == 1 -> TilePosition.Only
    index == 0 -> TilePosition.First
    index == size - 1 -> TilePosition.Last
    else -> TilePosition.Middle
}

/** Three short bars, the usual sign that a row can be dragged, in a target wide enough for a thumb. */
@Composable
private fun DragHandle(modifier: Modifier) {
    Box(modifier.size(56.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(20.dp, 14.dp)) {
            val stroke = 2.dp.toPx()
            for (i in 0..2) {
                val y = stroke / 2 + i * (size.height - stroke) / 2
                drawLine(TonalColors.Subtle, Offset(0f, y), Offset(size.width, y), stroke, StrokeCap.Round)
            }
        }
    }
}

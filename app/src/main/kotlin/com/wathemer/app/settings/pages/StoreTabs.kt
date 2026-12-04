// The theme store's tab strip: a tab per list with its count, the selected one underlined and kept in view.
package com.wathemer.app.settings.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.wathemer.app.settings.tonal.TonalColors
import com.wathemer.app.settings.tonal.TonalPress
import com.wathemer.app.settings.tonal.TonalType
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.first

private val StripHeight = 48.dp
private val StripPad = 8.dp
private val TabMargin = 2.dp
private val TabPad = 12.dp
private val CountGap = 6.dp
private val Hairline = 1.dp
private val IndicatorHeight = 3.dp
private val IndicatorRadius = 3.dp

/** The strip's memory between frames: where each tab was placed, and whether it has scrolled once. */
private class StripPlaces {
    /** By tab id: the tab's offset from the start edge of the row and its width, margins included, in pixels. */
    val spans = HashMap<String, IntArray>()
    var scrolled = false
}

/** One strip under the bar; the selected tab is brought into view when the strip first shows and whenever the selection moves. */
@Composable
internal fun StoreTabStrip(tabs: List<StoreTab>, selected: String, onSelect: (String) -> Unit) {
    val scroll = rememberScrollState()
    val places = remember { StripPlaces() }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val pad = with(LocalDensity.current) { StripPad.roundToPx() }
    LaunchedEffect(selected, tabs) {
        // After a frame and once the strip has a width, every tab has been placed and its span is current.
        withFrameNanos { }
        snapshotFlow { scroll.viewportSize }.first { it > 0 }
        val span = places.spans[selected] ?: return@LaunchedEffect
        val from = span[0]
        val to = span[0] + span[1] + 2 * pad
        val target = when {
            from < scroll.value -> from
            to > scroll.value + scroll.viewportSize -> to - scroll.viewportSize
            else -> scroll.value
        }
        // The first move is a jump, so the strip opens where it belongs instead of sliding there.
        if (target != scroll.value) {
            if (places.scrolled) scroll.animateScrollTo(target) else scroll.scrollTo(target)
        }
        places.scrolled = true
    }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = StripHeight)
            .background(TonalColors.Bg)
            .drawBehind {
                val line = Hairline.roundToPx().toFloat()
                drawRect(TonalColors.Line9, topLeft = Offset(0f, size.height - line), size = Size(size.width, line))
            }
            .horizontalScroll(scroll)
            .padding(horizontal = StripPad)
            .selectableGroup(),
    ) {
        for (tab in tabs) {
            key(tab.id) {
                StripTab(tab, tab.id == selected, rtl, places, onSelect)
            }
        }
    }
}

@Composable
private fun StripTab(tab: StoreTab, on: Boolean, rtl: Boolean, places: StripPlaces, onSelect: (String) -> Unit) {
    Row(
        Modifier
            .onPlaced { c ->
                val row = c.parentLayoutCoordinates ?: return@onPlaced
                val x = c.positionInParent().x.roundToInt()
                val w = c.size.width
                val span = places.spans.getOrPut(tab.id) { IntArray(2) }
                span[0] = if (rtl) row.size.width - x - w else x
                span[1] = w
            }
            .padding(horizontal = TabMargin)
            .heightIn(min = StripHeight)
            .drawBehind {
                if (on) {
                    // Square at the bottom, where it lies over the strip's hairline.
                    val h = IndicatorHeight.roundToPx().toFloat()
                    val r = IndicatorRadius.toPx()
                    val top = size.height - h
                    clipRect(top = top) {
                        drawRoundRect(TonalColors.Coral, topLeft = Offset(0f, top), size = Size(size.width, h + r), cornerRadius = CornerRadius(r))
                    }
                }
            }
            .selectable(selected = on, interactionSource = null, indication = TonalPress, role = Role.Tab, onClick = { onSelect(tab.id) })
            .semantics { contentDescription = "${tab.label}, ${tab.count}" }
            .padding(horizontal = TabPad),
        horizontalArrangement = Arrangement.spacedBy(CountGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(tab.label, style = if (on) TonalType.TabLabelSelected else TonalType.TabLabel, maxLines = 1, softWrap = false)
        Text(tab.count.toString(), style = if (on) TonalType.TabCountSelected else TonalType.TabCount, maxLines = 1, softWrap = false)
    }
}

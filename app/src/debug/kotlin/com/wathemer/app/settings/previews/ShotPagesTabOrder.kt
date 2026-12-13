// Debug only: the Tab order page with the You tab row on each choice, in both glass styles, at a large font and on a short screen.
package com.wathemer.app.settings.previews

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.tooling.preview.Preview
import com.wathemer.app.settings.nav.Screen
import com.wathemer.app.settings.pages.GlassTabOrderPage
import com.wathemer.app.settings.tonal.LocalPageHost
import com.wathemer.app.util.TabOrder

private val TabOrderStack = Screen.GlassTabOrder.chain

private const val TALL = "spec:width=412dp,height=1400dp,dpi=320"
private const val SHORT = "spec:width=360dp,height=640dp,dpi=320"

// The page as the mock store has it: New Glass Style on, Default chosen, and the note under the pill.
@Preview(name = "00 tab order you default", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_TabOrderYouDefault() = PreviewHost(TabOrderStack) { GlassTabOrderPage() }

@Preview(name = "00 tab order you show", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_TabOrderYouShow() = PreviewHost(TabOrderStack) {
    val host = LocalPageHost.current
    remember { host.prefs.glassYouTab = TabOrder.YOU_SHOW }
    GlassTabOrderPage()
}

@Preview(name = "00 tab order you hide", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_TabOrderYouHide() = PreviewHost(TabOrderStack) {
    val host = LocalPageHost.current
    remember { host.prefs.glassYouTab = TabOrder.YOU_HIDE }
    GlassTabOrderPage()
}

// New Glass Style off: WhatsApp's own order is listed, and Show still puts the tab in the bar.
@Preview(name = "00 tab order you show own style", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_TabOrderYouShowOwnStyle() = PreviewHost(TabOrderStack) {
    val host = LocalPageHost.current
    remember {
        host.prefs.glassIosStyle = false
        host.prefs.glassYouTab = TabOrder.YOU_SHOW
    }
    GlassTabOrderPage()
}

// Liquid Glass off with New Glass Style still stored on: an untouched order lists WhatsApp's, as the hook applies.
@Preview(name = "00 tab order glass off", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_TabOrderGlassOff() = PreviewHost(TabOrderStack) {
    val host = LocalPageHost.current
    remember { host.prefs.glassEnabled = false }
    GlassTabOrderPage()
}

@Preview(name = "00 tab order large font", widthDp = 412, heightDp = 1400, fontScale = 2f, device = TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_TabOrderLargeFont() = PreviewHost(TabOrderStack) {
    val host = LocalPageHost.current
    remember { host.prefs.glassYouTab = TabOrder.YOU_HIDE }
    GlassTabOrderPage()
}

// A short phone: the page scrolls and the pill with its note sits below the presets.
@Preview(name = "00 tab order short", widthDp = 360, heightDp = 640, device = SHORT, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_TabOrderShort() = PreviewHost(TabOrderStack) { GlassTabOrderPage() }

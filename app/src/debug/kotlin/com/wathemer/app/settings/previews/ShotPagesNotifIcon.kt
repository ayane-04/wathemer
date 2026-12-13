// Debug only: the Notification icon page as the mock store has it, with a saved picture, at a large font, and opened through the real root.
package com.wathemer.app.settings.previews

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.tooling.preview.Preview
import com.wathemer.app.settings.nav.Screen
import com.wathemer.app.settings.pages.ExtrasNotificationIconPage
import com.wathemer.app.settings.tonal.LocalPageHost
import com.wathemer.app.util.NotifyIcon
import com.wathemer.app.util.NotifyIconCodec
import com.wathemer.app.util.NotifySilhouette
import kotlin.math.sqrt

private val NotifIconStack = listOf(Screen.CategoryList, Screen.Extras, Screen.ExtrasIcons, Screen.ExtrasNotificationIcon)

private const val TALL = "spec:width=412dp,height=1400dp,dpi=320"

/** A ring made through the same maker the page uses, so the saved picture is one the hook could read. */
private fun ringMask(): String {
    val side = 120
    val pixels = IntArray(side * side) { 0xFFFFFFFF.toInt() }
    for (y in 0 until side) for (x in 0 until side) {
        val d = sqrt((x + 0.5f - side / 2f) * (x + 0.5f - side / 2f) + (y + 0.5f - side / 2f) * (y + 0.5f - side / 2f))
        if (d in 26f..42f) pixels[y * side + x] = 0xFF000000.toInt()
    }
    val made = NotifySilhouette.make(pixels, side, side) as NotifySilhouette.Result.Ok
    return NotifyIconCodec.encode(made.mask.pixels).orEmpty()
}

@Preview(name = "00 notification icon", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_NotificationIcon() = PreviewHost(NotifIconStack) { ExtrasNotificationIconPage() }

// Your picture is chosen: the preview and the tile show it, and WhatsApp's own is one tap away.
@Preview(name = "00 notification icon own", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_NotificationIconOwn() = PreviewHost(NotifIconStack) {
    val host = LocalPageHost.current
    remember { host.prefs.chooseNotifIcon(NotifyIcon.CHOICE_OWN, ringMask()) }
    ExtrasNotificationIconPage()
}

@Preview(name = "00 notification icon large font", widthDp = 412, heightDp = 1400, fontScale = 2f, device = TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_NotificationIconLargeFont() = PreviewHost(NotifIconStack) { ExtrasNotificationIconPage() }

@Preview(name = "00 routed ExtrasNotificationIcon", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Routed_ExtrasNotificationIcon() = RootHost(Screen.ExtrasNotificationIcon)

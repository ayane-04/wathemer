// Debug only: the Home screen icon page with each choice picked, and the page opened through the real root.
package com.wathemer.app.settings.previews

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.tooling.preview.Preview
import com.wathemer.app.settings.nav.Screen
import com.wathemer.app.settings.pages.HomeIconContent
import com.wathemer.app.settings.tonal.LocalPageHost
import com.wathemer.app.settings.tonal.PrefValue
import com.wathemer.app.util.HomeIcon

private val HomeIconStack = listOf(Screen.CategoryList, Screen.Extras, Screen.ExtrasIcons, Screen.ExtrasHomeIcon)

/** The renderer has no package manager, so WhatsApp's icon shows as its empty square. */
@Composable
private fun HomeIconShot(choice: String) = PreviewHost(HomeIconStack) {
    val host = LocalPageHost.current
    val value = remember { PrefValue(choice) { host.prefs.homeIcon = it } }
    HomeIconContent(value, pictureStamp = 0L, making = false, onChoose = {}, onApply = {}, onRefresh = {})
}

@Preview(name = "00 home icon own", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_HomeIconOwn() = HomeIconShot(HomeIcon.OWN)

@Preview(name = "00 home icon colour", widthDp = 412, heightDp = 1100, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_HomeIconColour() = HomeIconShot(HomeIcon.COLOUR)

@Preview(name = "00 home icon picture", widthDp = 412, heightDp = 1100, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_HomeIconPicture() = HomeIconShot(HomeIcon.PICTURE)

@Preview(name = "00 routed ExtrasHomeIcon", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Routed_ExtrasHomeIcon() = RootHost(Screen.ExtrasHomeIcon)

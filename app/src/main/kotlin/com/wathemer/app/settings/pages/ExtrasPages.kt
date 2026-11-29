// The Extras pages: Fonts, Icons, Effects and WaEnhancer, with the bundled font list and the label the font rows share.
package com.wathemer.app.settings.pages

import androidx.compose.runtime.Composable
import com.wathemer.app.R
import com.wathemer.app.settings.nav.Screen
import com.wathemer.app.settings.prefs.Prefs
import com.wathemer.app.settings.registry.Setting
import com.wathemer.app.settings.tonal.LocalPageHost
import com.wathemer.app.settings.tonal.TonalPage
import com.wathemer.app.settings.tonal.pageRow
import com.wathemer.app.settings.tonal.pickerRow
import com.wathemer.app.settings.tonal.rememberPref
import com.wathemer.app.settings.tonal.switchRow

// ── Extras ──

/** Everything here is read once at hook install, so changes need a WhatsApp restart. */
@Composable
fun ExtrasPage() {
    val prefs = LocalPageHost.current.prefs
    TonalPage(Screen.Extras) {
        group {
            pageRow(Screen.ExtrasFonts, state = { fontLabel(prefs) })
            pageRow(Screen.ExtrasIcons)
            pageRow(Screen.ExtrasEffects)
            pageRow(Screen.ExtrasWae)
        }
    }
}

// ── Fonts ──

@Composable
fun ExtrasFontsPage() {
    val host = LocalPageHost.current
    val prefs = host.prefs
    val mono = rememberPref({ prefs.fontMapMonospace }, { prefs.fontMapMonospace = it })
    TonalPage(Screen.ExtrasFonts) {
        group {
            pickerRow(Setting.FONTS_TYPEFACE, value = { fontLabel(prefs) }) { host.nav.push(Screen.FontPicker) }
            switchRow(Setting.FONTS_ALSO_RESTYLE_MONOSPACE, checked = { mono.value }, onCheckedChange = { mono.set(it) })
        }
    }
}

/** Bundled ofl fonts. `id` must match res/font/<id>_regular.ttf because the hook resolves by name. */
internal data class FontChoice(val id: String, val label: String, val res: Int)

internal val FONT_CHOICES = listOf(
    FontChoice("inter",   "Inter",         R.font.inter_regular),
    FontChoice("poppins", "Poppins",       R.font.poppins_regular),
    FontChoice("nunito",  "Nunito",        R.font.nunito_regular),
    FontChoice("rubik",   "Rubik",         R.font.rubik_regular),
    FontChoice("lato",    "Lato",          R.font.lato_regular),
    FontChoice("lora",    "Lora (serif)",  R.font.lora_regular),
    FontChoice("arvo",    "Arvo (serif)",  R.font.arvo_regular),
)

internal const val FONT_SAMPLE = "The quick brown fox 1234"

/** The face the Fonts rows name, read from prefs each time a page opens. */
internal fun fontLabel(prefs: Prefs): String {
    val fontChoice = prefs.customFont
    return when {
        fontChoice.isBlank() -> "System default"
        fontChoice == "user" -> prefs.fontUserName.ifBlank { "Your font" }
        else -> FONT_CHOICES.firstOrNull { it.id == fontChoice }?.label ?: fontChoice
    }
}

// ── Icons, Effects and WaEnhancer ──

@Composable
fun ExtrasIconsPage() {
    val prefs = LocalPageHost.current.prefs
    val iconPack = rememberPref({ prefs.iosIconPack }, { prefs.iosIconPack = it })
    TonalPage(Screen.ExtrasIcons) {
        group {
            // The previews draw their own glyphs, so none of them changes with this switch.
            switchRow(Setting.ICONS_USE_IOS_ICON_PACK, checked = { iconPack.value }, onCheckedChange = { iconPack.set(it) })
        }
    }
}

@Composable
fun ExtrasEffectsPage() {
    val prefs = LocalPageHost.current.prefs
    val snow = rememberPref({ prefs.effectSnow }, { prefs.effectSnow = it })
    TonalPage(Screen.ExtrasEffects) {
        group {
            switchRow(Setting.FX_SNOWFALL, checked = { snow.value }, onCheckedChange = { snow.set(it) })
        }
    }
}

@Composable
fun ExtrasWaePage() {
    val prefs = LocalPageHost.current.prefs
    val waeCompat = rememberPref({ prefs.waeCompat }, { prefs.waeCompat = it })
    TonalPage(Screen.ExtrasWae) {
        group {
            switchRow(Setting.WAE_COMPATIBILITY, checked = { waeCompat.value }, onCheckedChange = { waeCompat.set(it) })
        }
    }
}

// The Tonal glyph set: vector icons, the chip tone each category wears, and the logo.
package com.wathemer.app.settings.tonal

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.wathemer.app.R
import com.wathemer.app.settings.components.AppAccent
import com.wathemer.app.settings.nav.Screen

/** White templates, so always draw them tinted; the key is the name a page declares for its glyph. */
enum class Glyph(val key: String, @param:DrawableRes val res: Int) {
    Back("back", R.drawable.tn_back),
    Menu("menu", R.drawable.tn_menu),
    Search("search", R.drawable.tn_search),
    Close("close", R.drawable.tn_close),
    Info("info", R.drawable.tn_info),
    Check("check", R.drawable.tn_check),
    Reset("reset", R.drawable.tn_reset),
    Plus("plus", R.drawable.tn_plus),
    Colours("colours", R.drawable.tn_colours),
    Home("home", R.drawable.tn_home),
    Chats("chats", R.drawable.tn_chats),
    Wallpaper("wallpaper", R.drawable.tn_wallpaper),
    Glass("glass", R.drawable.tn_glass),
    Extras("extras", R.drawable.tn_extras),
    Themes("themes", R.drawable.tn_themes),
    Store("store", R.drawable.tn_store),
    Donate("donate", R.drawable.tn_donate),
    Qr("qr", R.drawable.tn_qr),
    Coffee("coffee", R.drawable.tn_coffee),
    Eth("eth", R.drawable.tn_eth),
    Unread("unread", R.drawable.tn_unread),
    Selection("selection", R.drawable.tn_selection),
    StatusBar("statusbar", R.drawable.tn_statusbar),
    ChatList("chatlist", R.drawable.tn_chatlist),
    SearchBar("searchbar", R.drawable.tn_searchbar),
    BottomNav("bottomnav", R.drawable.tn_bottomnav),
    Header("header", R.drawable.tn_header),
    Fab("fab", R.drawable.tn_fab),
    MiniFab("minifab", R.drawable.tn_minifab),
    Bubbles("bubbles", R.drawable.tn_bubbles),
    Ticks("ticks", R.drawable.tn_ticks),
    Compose("compose", R.drawable.tn_compose),
    ChatHeader("chatheader", R.drawable.tn_chatheader),
    Quotes("quotes", R.drawable.tn_quotes),
    Misc("misc", R.drawable.tn_misc),
    Tray("tray", R.drawable.tn_tray),
    ChatWalls("chatwalls", R.drawable.tn_chatwalls),
    Surface("surface", R.drawable.tn_surface),
    Edges("edges", R.drawable.tn_edges),
    Effects("effects", R.drawable.tn_effects),
    Advanced("advanced", R.drawable.tn_advanced),
    Fonts("fonts", R.drawable.tn_fonts),
    Icons("icons", R.drawable.tn_icons),
    Fx("fx", R.drawable.tn_fx),
    Wae("wae", R.drawable.tn_wae),
    Save("save", R.drawable.tn_save),
    Folder("folder", R.drawable.tn_folder),
    Undo("undo", R.drawable.tn_undo),
    Cloud("cloud", R.drawable.tn_cloud),
    Link("link", R.drawable.tn_link),
    Updates("updates", R.drawable.tn_updates),
    NewChat("newchat", R.drawable.tn_newchat),
    Calls("calls", R.drawable.tn_calls),
    Communities("communities", R.drawable.tn_communities),
    Profile("profile", R.drawable.tn_profile),
    Screens("screens", R.drawable.tn_screens),
    Sort("sort", R.drawable.tn_sort),
    Swap("swap", R.drawable.tn_swap),
    Arrow("arrow", R.drawable.tn_arrow),
    ChevronRight("chevronright", R.drawable.tn_chevron_right);

    companion object {
        private val index = entries.associateBy { it.key }

        fun byKey(key: String?): Glyph? = key?.let { index[it] }
    }
}

/** Chip fill and glyph colour for one category. */
@Immutable
data class Tone(val fill: Color, val glyph: Color) {
    companion object {
        val Default = Tone(AppAccent.copy(alpha = 0.15f), Color(0xFFD98B7F))

        private val byKey = mapOf(
            "colours" to Tone(AppAccent.copy(alpha = 0.20f), Color(0xFFE88A7C)),
            "home" to Tone(Color(0xFFC68054).copy(alpha = 0.18f), Color(0xFFE3A27E)),
            "chats" to Tone(Color(0xFFC95C4A).copy(alpha = 0.18f), Color(0xFFE59486)),
            "wallpaper" to Tone(Color(0xFFC8A878).copy(alpha = 0.17f), Color(0xFFD8BD92)),
            "glass" to Tone(Color(0xFFC18F7C).copy(alpha = 0.18f), Color(0xFFDCB0A1)),
            "extras" to Tone(Color(0xFFC98C56).copy(alpha = 0.16f), Color(0xFFE2A882)),
            "themes" to Tone(Color(0xFFC9684E).copy(alpha = 0.18f), Color(0xFFE1997F)),
            "store" to Tone(Color(0xFFC8985C).copy(alpha = 0.17f), Color(0xFFD9B486)),
            "donate" to Tone(Color(0xFFC75F7E).copy(alpha = 0.18f), Color(0xFFE59AB0)),
            "screens" to Tone(Color(0xFFB07C9E).copy(alpha = 0.18f), Color(0xFFD2A5C6)),
        )

        /** The tone of a top-level page by its glyph key; any other page gets the default. */
        fun forKey(key: String?): Tone = byKey[key] ?: Default

        /** The tone of the top-level page a page sits under (itself, if it is one); the root and Updates get the default. */
        fun forScreen(screen: Screen): Tone = forKey(screen.chain.getOrNull(1)?.glyph)
    }
}

@Composable
fun GlyphIcon(glyph: Glyph, tint: Color, size: Dp = 24.dp, modifier: Modifier = Modifier) {
    Icon(painterResource(glyph.res), contentDescription = null, modifier = modifier.size(size), tint = tint)
}

@Composable
fun GlyphChip(glyph: Glyph, tone: Tone) {
    Box(Modifier.size(TonalDims.ChipSize).background(tone.fill, CircleShape), contentAlignment = Alignment.Center) {
        GlyphIcon(glyph, tone.glyph, TonalDims.ChipGlyph)
    }
}

/** The logo in its own colours, so it takes no tint. */
@Composable
fun Wordmark(height: Dp, modifier: Modifier = Modifier) {
    Image(painterResource(R.drawable.tn_wordmark), contentDescription = null, modifier = modifier.height(height))
}

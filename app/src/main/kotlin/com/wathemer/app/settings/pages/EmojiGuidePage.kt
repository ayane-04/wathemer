// The emoji guide page: the steps, the rules, the template and import buttons, what a whole set takes, and the way to the full list.
package com.wathemer.app.settings.pages

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import com.wathemer.app.settings.nav.Screen
import com.wathemer.app.settings.registry.Setting
import com.wathemer.app.settings.tonal.Glyph
import com.wathemer.app.settings.tonal.LocalPageHost
import com.wathemer.app.settings.tonal.NoteRow
import com.wathemer.app.settings.tonal.TonalPage
import com.wathemer.app.settings.tonal.actionRow
import com.wathemer.app.util.EmojiGuide
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What the guide pages show that comes from the table, worked out once off the main thread, since reading the table takes long. */
internal object EmojiGuidePrep {
    /** The note on what a whole set takes, and the row that opens the list. */
    class Counts(val wholeSet: String, val seeAll: String)

    @Volatile
    var counts: Counts? = null
        private set

    @Volatile
    var sections: List<EmojiGuide.Section>? = null
        private set

    /** Works both out, then they are kept; the first time it reads the table, so never on the main thread. */
    fun prepare(): Counts {
        val made = counts ?: Counts(EmojiGuide.WHOLE_SET, EmojiGuide.seeAll(EmojiGuide.count())).also { counts = it }
        if (sections == null) sections = EmojiGuide.sections("")
        return made
    }
}

/** Extras > Emoji > How to make an emoji set. */
@Composable
fun ExtrasEmojiGuidePage() {
    val host = LocalPageHost.current
    val importer = rememberEmojiSetImport()
    val save = rememberTemplateSaver(EmojiGuide.TEMPLATE_FILE) { out -> EmojiGuide.writeTemplate(out) }
    val counts by produceState(EmojiGuidePrep.counts) {
        if (value == null) value = withContext(Dispatchers.Default) { EmojiGuidePrep.prepare() }
    }
    EmojiGuideContent(counts, onSaveTemplate = save, onImport = { importer.start() }, onSeeAll = { host.nav.push(Screen.ExtrasEmojiList) })
    importer.Dialogs()
}

/** The page without its actions, so a preview can draw it; [counts] is null until the table has been read. */
@Composable
internal fun EmojiGuideContent(counts: EmojiGuidePrep.Counts?, onSaveTemplate: () -> Unit, onImport: () -> Unit, onSeeAll: () -> Unit) {
    TonalPage(Screen.ExtrasEmojiGuide) {
        heading("Three steps")
        group { tile("steps") { GuideSteps(EmojiGuide.STEPS) } }
        heading("Rules")
        group { tile("rules") { GuideRules(EmojiGuide.RULES) } }
        group {
            actionRow("save", { "Save template" }, glyph = Glyph.Save, setting = Setting.EMOJI_SAVE_TEMPLATE) { onSaveTemplate() }
            actionRow("import", { Setting.EMOJI_IMPORT_SET.title }, glyph = Glyph.Plus) { onImport() }
        }
        // An empty note takes no room, so the page has no gap while the figures load.
        note("whole") { counts?.let { NoteRow(it.wholeSet) } }
        group {
            actionRow("all", { counts?.seeAll ?: EmojiGuide.SEE_ALL }, summary = { EmojiGuide.SEE_ALL_SUMMARY }, glyph = Glyph.Tray) { onSeeAll() }
        }
    }
}

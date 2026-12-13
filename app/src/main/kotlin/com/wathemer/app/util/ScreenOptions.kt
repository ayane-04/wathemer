// The Customize Screens options: one list both the settings app and the hooks read, so a key or a choice lives in one place.
package com.wathemer.app.util

/** Every option stores its choice id under its key on this phone; the first choice is today's look and installs nothing. */
object ScreenOptions {

    enum class Page { Chats, Updates, NewChat, Calls, Communities, SettingsInfo, ChatScreen }

    class Choice(val id: String, val label: String)

    class Option(val key: String, val title: String, val page: Page, vararg choices: Choice) {
        val choices: List<Choice> = choices.toList()
        val default: String get() = choices[0].id
    }

    private fun c(id: String, label: String) = Choice(id, label)

    // ── Chats ──
    val LIST_STYLE = Option("screens_list_style", "List style", Page.Chats, c("card", "Card"), c("tiles", "Tiles"))
    val CHAT_PHOTO_SHAPE = Option(
        "screens_chat_photo_shape", "Profile photo shape", Page.Chats,
        c("whatsapp", "Default"), c("circle", "Circle"), c("squircle", "Squircle"),
    )
    val UNREAD = Option("screens_unread", "Unread indicator", Page.Chats, c("count", "Count"), c("dot", "Dot"), c("glow", "Glow"), c("bar", "Edge bar"))
    val TITLE = Option("screens_title", "Title", Page.Chats, c("large", "Large"), c("compact", "Compact"))
    val HEADER_BUTTONS = Option(
        "screens_header_buttons", "Header buttons", Page.Chats,
        c("off", "Off"), c("single", "Single pill"), c("separate", "Separate pills"),
    )
    val ARCHIVED = Option("screens_archived", "Archived row", Page.Chats, c("row", "Row"), c("pill", "Pill"))
    val SEARCH_POSITION = Option("screens_search_position", "Search bar", Page.Chats, c("top", "Top"), c("bottom", "Bottom"))
    val CHIPS = Option("screens_chips", "Filter chips", Page.Chats, c("pills", "Glass pills"), c("segmented", "Segmented"))
    val CHATS_STATUS = Option(
        "screens_chats_status", "Statuses on Chats", Page.Chats,
        c("off", "Off"), c("whatsapp", "WhatsApp's own strip"), c("circles", "Circles row"), c("stack", "Avatar stack"), c("cards", "Cards row"),
    )
    val CHATS_STATUS_PLACE = Option("screens_chats_status_place", "Strip placement", Page.Chats, c("card", "In the card"), c("above", "Above the card"))

    // ── Updates ──
    val STATUS_LAYOUT = Option(
        "screens_status_layout", "Status layout", Page.Updates,
        c("auto", "Default"), c("cards", "Cards"), c("list", "List"), c("list_thumbs", "List with thumbnails"),
        c("thumb_list", "Thumbnail list"), c("circles", "Circles"),
    )
    val CARD_SIZE = Option("screens_status_card_size", "Card size", Page.Updates, c("normal", "Normal"), c("large", "Large"))
    val CARD_CORNERS = Option("screens_status_card_corners", "Card corners", Page.Updates, c("rounded", "Rounded"), c("pill", "Pill"))
    val CARD_NAMES = Option("screens_status_card_names", "Card names", Page.Updates, c("on", "On the card"), c("under", "Under the card"))
    val STATUS_PHOTO_SHAPE = Option("screens_status_photo_shape", "Photo shape", Page.Updates, c("circle", "Circle"), c("squircle", "Squircle"))
    val STATUS_RING = Option("screens_status_ring", "Ring", Page.Updates, c("whatsapp", "Default"), c("gradient", "Gradient"))

    // ── New chat ──
    val PICKER_TITLE = Option("screens_picker_title", "Title", Page.NewChat, c("bar", "In the bar"), c("large", "Big title"))
    val PICKER_NEW_ROWS = Option("screens_picker_new_rows", "New rows", Page.NewChat, c("rows", "Rows"), c("tiles", "Tiles"), c("chips", "Chips"))
    val PICKER_SECTIONS = Option("screens_picker_sections", "Section titles", Page.NewChat, c("plain", "Plain"), c("capsules", "Capsules"))
    val PICKER_LETTERS = Option("screens_picker_letters", "Letters", Page.NewChat, c("thumb", "Scroll thumb"), c("rail", "Letter rail"))

    // ── Calls ──
    val CALLS_STYLE = Option("screens_calls_style", "List style", Page.Calls, c("card", "Card"), c("sections", "Section cards"))
    val CALLS_ACTIONS = Option("screens_calls_actions", "Call actions", Page.Calls, c("discs", "Discs"), c("shelf", "Glass shelf"))
    val CALLS_BUTTON = Option("screens_calls_button", "Call button", Page.Calls, c("plain", "Plain"), c("chip", "Glass chip"))
    val CALLS_MISSED = Option("screens_calls_missed", "Missed calls", Page.Calls, c("red", "Red name"), c("tinted", "Tinted tile"))
    val CALLS_GROUPS = Option("screens_calls_groups", "Call log groups", Page.Calls, c("whatsapp", "Default"), c("today", "Today and Recent"))

    // ── Communities ──
    val COMMUNITIES_STYLE = Option("screens_communities_style", "List style", Page.Communities, c("card", "Card"), c("per", "Community cards"))

    // ── Settings and info ──
    val SETTINGS_LIST = Option("screens_settings_list", "Settings list", Page.SettingsInfo, c("one", "One card"), c("grouped", "Grouped cards"))
    val SETTINGS_ICONS = Option("screens_settings_icons", "Settings icons", Page.SettingsInfo, c("whatsapp", "Default"), c("rounded", "Rounded squares"))
    val INFO_HEADER = Option(
        "screens_info_header", "Contact/Group info header", Page.SettingsInfo,
        c("circle", "Photo circle"), c("backdrop", "Photo backdrop"), c("full", "Full photo"),
    )
    val INFO_BUTTONS = Option("screens_info_buttons", "Contact/Group info buttons", Page.SettingsInfo, c("round", "Round"), c("tiles", "Tiles"))
    val PAGE_TITLES = Option("screens_page_titles", "Page titles", Page.SettingsInfo, c("bar", "Bar"), c("large", "Large title"))
    val MEDIA_TILES = Option("screens_media_tiles", "Contact/Group media tiles", Page.SettingsInfo, c("square", "Square"), c("rounded", "Rounded"))

    // ── Chat screen ──
    val CHAT_HEADER = Option(
        "screens_chat_header", "Header style", Page.ChatScreen,
        c("off", "Off"), c("capsule", "Capsule"), c("separate", "Separate buttons"), c("full", "Full bar"),
    )
    val CHAT_INPUT = Option("screens_chat_input", "Input bar", Page.ChatScreen, c("pill", "One pill"), c("round", "Round buttons"))
    val CHAT_SEND = Option("screens_chat_send", "Send button", Page.ChatScreen, c("circle", "Circle"), c("rounded", "Rounded square"))
    val CHAT_NAME = Option("screens_chat_name", "Contact name", Page.ChatScreen, c("left", "Left"), c("centred", "Centred"))
    val CHAT_SPACING = Option("screens_chat_spacing", "Message spacing", Page.ChatScreen, c("standard", "Standard"), c("roomy", "Roomy"))
    val CHAT_DATE = Option("screens_chat_date", "Date pill", Page.ChatScreen, c("glass", "Glass pill"), c("text", "Text only"))
    val CHAT_CORNERS = Option("screens_chat_corners", "Bubble corners", Page.ChatScreen, c("round", "Round"), c("soft", "Soft"))

    val ALL: List<Option> = listOf(
        LIST_STYLE, CHAT_PHOTO_SHAPE, UNREAD, TITLE, HEADER_BUTTONS, ARCHIVED, SEARCH_POSITION, CHIPS, CHATS_STATUS, CHATS_STATUS_PLACE,
        STATUS_LAYOUT, CARD_SIZE, CARD_CORNERS, CARD_NAMES, STATUS_PHOTO_SHAPE, STATUS_RING,
        PICKER_TITLE, PICKER_NEW_ROWS, PICKER_SECTIONS, PICKER_LETTERS,
        CALLS_STYLE, CALLS_ACTIONS, CALLS_BUTTON, CALLS_MISSED, CALLS_GROUPS,
        COMMUNITIES_STYLE,
        SETTINGS_LIST, SETTINGS_ICONS, INFO_HEADER, INFO_BUTTONS, PAGE_TITLES, MEDIA_TILES,
        CHAT_HEADER, CHAT_INPUT, CHAT_SEND, CHAT_NAME, CHAT_SPACING, CHAT_DATE, CHAT_CORNERS,
    )

    /** Options that act only under some choices of other options on their page; the settings page greys them otherwise. */
    val NEEDS: Map<Option, List<Pair<Option, Set<String>>>> = mapOf(
        CHATS_STATUS_PLACE to listOf(CHATS_STATUS to setOf("circles", "cards"), LIST_STYLE to setOf("card")),
        CARD_SIZE to listOf(STATUS_LAYOUT to setOf("auto", "cards")),
        CARD_CORNERS to listOf(STATUS_LAYOUT to setOf("auto", "cards")),
        CARD_NAMES to listOf(STATUS_LAYOUT to setOf("auto", "cards")),
    )

    /** Single choices that act only under some choices of other options on their page; the settings page greys their cell otherwise. */
    val CHOICE_NEEDS: Map<Pair<Option, String>, List<Pair<Option, Set<String>>>> = mapOf(
        (CHATS_STATUS to "stack") to listOf(TITLE to setOf("large")),
    )

    /** Choices that only shape the cards behind the tab lists; with Cards behind lists off they grey out and do not apply. */
    val NEEDS_CARDS: Set<Pair<Option, String>> = setOf(
        LIST_STYLE to "tiles", CALLS_STYLE to "sections", COMMUNITIES_STYLE to "per", CHATS_STATUS_PLACE to "card",
    )

    /** Choices built for glass that work without it once their screen's plain caller exists; a line goes when its caller lands. */
    private val NOT_YET_PLAIN: Set<Pair<Option, String>> = emptySet()

    /** Choices that need Liquid Glass, by nature or until their plain caller exists; with glass off they grey out and do not apply. */
    val NEEDS_GLASS: Set<Pair<Option, String>> = beyondFirst(
        LIST_STYLE, TITLE, HEADER_BUTTONS, ARCHIVED, SEARCH_POSITION, CHATS_STATUS_PLACE, PICKER_TITLE,
        CALLS_STYLE, CALLS_ACTIONS, CALLS_BUTTON, COMMUNITIES_STYLE, SETTINGS_LIST, CHAT_HEADER, CHAT_INPUT, CHAT_CORNERS,
    ) + (CHATS_STATUS to "stack") + (INFO_HEADER to "full") + NOT_YET_PLAIN

    /** Choices built on WhatsApp's older contact picker list, which the redesign's Settings row at New replaces. */
    val NEEDS_OLD_PICKER: Set<Pair<Option, String>> = beyondFirst(PICKER_NEW_ROWS, PICKER_SECTIONS, PICKER_LETTERS)

    /** Why a choice cannot act; [what] is how the log names it. */
    enum class Need(val what: String) { GLASS("Liquid Glass"), CARDS("Cards behind lists"), OLD_PICKER("WhatsApp's older contact picker") }

    /** The need [choice] lacks, or null when it acts; [cards] is the stored switch, which counts only with glass. */
    fun unmet(option: Option, choice: String, glass: Boolean, cards: Boolean, settings: Redesign.Choice): Need? {
        val pair = option to choice
        return when {
            // The picker first: it holds whether or not a plain caller exists.
            pair in NEEDS_OLD_PICKER && Redesign.newPickers(settings, glass) -> Need.OLD_PICKER
            !glass && (pair in NEEDS_GLASS || pair in NEEDS_CARDS) -> Need.GLASS
            !cards && pair in NEEDS_CARDS -> Need.CARDS
            else -> null
        }
    }

    /** The choice the hooks act on: one that lacks a need gives way to its option's first choice that does not, else to the default. */
    fun applied(option: Option, value: String, glass: Boolean, cards: Boolean, settings: Redesign.Choice): String {
        if (unmet(option, value, glass, cards, settings) == null) return value
        return option.choices.firstOrNull { unmet(option, it.id, glass, cards, settings) == null }?.id ?: option.default
    }

    /** The need (Liquid Glass or the older picker) that stops every choice past the first; the cards switch only greys cells. */
    fun blocker(option: Option, glass: Boolean, cards: Boolean, settings: Redesign.Choice): Need? =
        stoppedBy(option.choices.drop(1).map { unmet(option, it.id, glass, cards, settings) })

    /** The one need every entry of [needs] names, unless it is the cards' or some entry names none or another. */
    fun stoppedBy(needs: List<Need?>): Need? = needs.toSet().singleOrNull()?.takeIf { it != Need.CARDS }

    /** Whether Liquid Glass alone keeps every option on [page] from acting, so the Customize Screens page greys the page's row. */
    fun pageNeedsGlass(page: Page, glass: Boolean, cards: Boolean, settings: Redesign.Choice): Boolean =
        onPage(page).all { blocker(it, glass, cards, settings) == Need.GLASS }

    /** Whether the stored [value] changes the screen: a choice past the first that acts and is not Off's twin in the glass style in use. */
    fun changed(option: Option, value: String?, glass: Boolean, cards: Boolean, settings: Redesign.Choice, iosStyle: Boolean): Boolean {
        val chosen = valid(option, value)
        val acts = applied(option, chosen, glass, cards, settings)
        return chosen != option.default && acts != option.default && acts != offTwin(option, iosStyle)
    }

    /** Every choice of [options] but the first, which is WhatsApp's own look. */
    private fun beyondFirst(vararg options: Option): Set<Pair<Option, String>> =
        options.flatMap { o -> o.choices.drop(1).map { o to it.id } }.toSet()

    /** Options whose Off is each glass style's own look: the choice it equals in WaThemer's glass, then in New Glass Style; the page hides it. */
    val OFF_LOOK: Map<Option, Pair<String, String>> = mapOf(
        CHAT_HEADER to ("capsule" to "separate"),
        HEADER_BUTTONS to ("single" to "separate"),
    )

    /** The choice that looks the same as Off in the glass style in use; the settings page leaves it out. */
    fun offTwin(option: Option, iosStyle: Boolean): String? = OFF_LOOK[option]?.let { if (iosStyle) it.second else it.first }

    fun onPage(page: Page): List<Option> = ALL.filter { it.page == page }

    /** [value] when it is one of [option]'s choices, else its default: a value from an older or newer build never reaches a hook. */
    fun valid(option: Option, value: String?): String = if (option.choices.any { it.id == value }) value!! else option.default

    /** The preview picture for one choice, named so the settings app finds it by key and id. */
    fun previewName(option: Option, choice: Choice): String = previewName(option, choice.id)

    fun previewName(option: Option, choiceId: String): String = "cs_" + option.key.removePrefix("screens_") + "_" + choiceId
}

package com.wathemer.app.settings.nav

/** Every settings page, parents before children; the names are saved state, never rename one. */
enum class Screen(
    val title: String,
    val parent: Screen?,
    val summary: String = "",
    val glyph: String? = null,
    val searchable: Boolean = true,
) {
    CategoryList("WaThemer", null, searchable = false),
    GlobalColors("Colours", CategoryList, "Accent, background, text", glyph = "colours"),
    GlobalColorsUnread("Unread badges", GlobalColors, "Unread accent, unread count text", glyph = "unread"),
    GlobalColorsToolbar("Selection mode", GlobalColors, "Selection bar background, icons, count text", glyph = "selection"),
    StatusBar("Status bar", GlobalColors, "Off while a wallpaper is set", glyph = "statusbar"),
    Homescreen("Home screen", CategoryList, "Chat list, search bar, bottom navigation", glyph = "home"),
    HomeChatList("Chat list", Homescreen, "Row colours, row dividers", glyph = "chatlist"),
    HomeSearchBar("Search bar", Homescreen, "Outer background, inner pill, text", glyph = "searchbar"),
    HomeBottomNav("Bottom navigation", Homescreen, "Bar, active pill, icons, labels", glyph = "bottomnav"),
    HomeHeader("Header", Homescreen, "Toolbar background, icons, WhatsApp logo", glyph = "header"),
    HomeFab("FAB", Homescreen, "Background, icon", glyph = "fab"),
    HomeMiniFab("Meta AI mini-fab", Homescreen, "Background, label", glyph = "minifab"),
    Chat("Chats", CategoryList, "Bubbles, ticks, compose bar, header", glyph = "chats"),
    ChatBubbles("Bubbles", Chat, "Incoming, outgoing, bubble shape", glyph = "bubbles"),
    ChatIncoming("Incoming bubbles", ChatBubbles, "Background, text, timestamp"),
    ChatOutgoing("Outgoing bubbles", ChatBubbles, "Background, text, timestamp"),
    ChatBubbleShapes("Bubble shape", ChatBubbles, searchable = false),
    ChatTicks("Ticks", Chat, "read and delivered colours", glyph = "ticks"),
    ChatTickStyles("Tick style", ChatTicks, searchable = false),
    ChatCompose("Input & compose bar", Chat, "Bar, entry text, send button, icons", glyph = "compose"),
    ChatHeader("Header & toolbar", Chat, "Bar fill, title, subtitle, icons", glyph = "chatheader"),
    ChatQuote("Quote & replies", Chat, "Quote bar, background, text", glyph = "quotes"),
    ChatMisc("Misc", Chat, "Forwarded label, media caption, links", glyph = "misc"),
    ChatTray("Emoji & sticker tray", Chat, "Panel, tab bar, icons", glyph = "tray"),
    Wallpaper("Wallpaper", CategoryList, "dim, blur, chat wallpapers", glyph = "wallpaper"),
    ChatWallpapers("Chat wallpapers", Wallpaper, glyph = "chatwalls"),
    LiquidGlass("Liquid Glass", CategoryList, "New Glass Style, surface, edges, tab order", glyph = "glass"),
    GlassSurface("Surface", LiquidGlass, "Blur, tint, dim, corners, glow", glyph = "surface"),
    GlassEdges("Edges", LiquidGlass, "Refraction, highlights, bevel, shadow", glyph = "edges"),
    GlassEffects("Effects", LiquidGlass, "Animations, and glass in more places", glyph = "effects"),
    GlassAdvanced("Advanced", LiquidGlass, glyph = "advanced"),
    GlassTabOrder("Tab order", LiquidGlass, "The order of the tabs in the bottom bar", glyph = "bottomnav"),
    Extras("Extras", CategoryList, "Fonts, icons, snowfall, WaEnhancer", glyph = "extras"),
    ExtrasFonts("Fonts", Extras, "Typeface, monospace", glyph = "fonts"),
    FontPicker("Font", ExtrasFonts, searchable = false),
    ExtrasIcons("Icons", Extras, "iOS icon pack", glyph = "icons"),
    ExtrasEffects("Effects", Extras, "Snowfall", glyph = "fx"),
    ExtrasWae("WaEnhancer", Extras, "Compatibility", glyph = "wae"),
    Themes("Saved themes", CategoryList, "save, open, undo", glyph = "themes"),
    ThemeStore("Theme store", CategoryList, glyph = "store"),
    Updates("Updates", CategoryList);

    /** From the root's page down to this one: the stack a search result opens. */
    val chain: List<Screen> get() = generateSequence(this) { it.parent }.toList().asReversed()

    /** Titles of the ancestors, root excluded: where this page lives. */
    val path: List<String> get() = chain.drop(1).dropLast(1).map { it.title }
}

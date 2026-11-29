package com.wathemer.app.hooks

/** Stock WhatsApp colours rewritten to user tokens, one list per token and mode. Keys are 24-bit RGB with no alpha; WA varies alpha at runtime. */
object ColorSeeds {

    /** WA brand greens + light-bubble cream, the same by day and night. All rewritten to user's `primary` token. */
    val PRIMARY: List<Int> = listOf(
        0x00a884,  // WA standard tint (most-used)
        0x1da457,
        0x21c063,
        0x1daa61,
        0x25d366,  // WA brand
        0x1b864b,
        0x144d37,
        0x1b8755,
        0x15603e,
        0xd9fdd3,  // light bubble bg (outgoing bubble in light mode)
        0x008069,  // tab indicator
        0x128c7e,  // legacy WA teal
        0x103529,  // deep green container
    )

    /** WA dark surfaces, the night set. Rewritten to user's `background` token. */
    val BACKGROUND: List<Int> = listOf(
        // WaEnhancer's classic set
        0x0b141a,
        0x111b21,
        0x0a1014,
        0x12181c,
        0x20272b,
        0x000000,  // true black (overlays, deep surfaces)
        0x10161a,
        // the high-frequency hits in the build these seeds were read from
        0x182229,  // composer bar
        0x888888,  // mid-grey surface
        0x3e474d,  // elevated container
    )

    /** WA primary text colours, the night set. White must stay here, not in BACKGROUND, so translucent-white ripples follow the text token. */
    val TEXT: List<Int> = listOf(
        0xeaedee,
        0xf7f8fa,
        0xffffff,  // pure white text + ripple base
        0xe9edef,  // WA primary text
        0x8696a0,  // secondary text, boosted to primary text
        0x8d9599,  // WDS secondary text, boosted the same way
    )

    /** Light surfaces WhatsApp paints by day, for the background token. White is a surface here and a text seed at night. */
    val BACKGROUND_DAY: List<Int> = listOf(
        0xffffff,  // surface base, cards, incoming bubble, glyphs on accent
        0xf7f5f3,  // raised surface
        0xf5f1eb,  // chat page
        0xf7f8fa,  // light content on dark chrome
        0xeaedee,  // light fill
        0xf1f2f4,  // light surface
    )

    /** Dark inks WhatsApp paints by day, for the text token. Black stays here so translucent-black ripples follow it. */
    val TEXT_DAY: List<Int> = listOf(
        0x0a1014,  // primary text
        0x12181c,  // entry text
        0x111b21,  // dividers, pressed overlays, ticks
        0x000000,  // Material on-surface, translucent ripples
        0x20272b,  // dark tooltip, popup and preview fills
        0x5b6368,  // secondary text
        0x6c757a,  // secondary text and icons
        0x8d9599,  // hints and icon tints
        0x8696a0,  // chat list date, forced by the glass option
        0x0b1820,  // translucent icon tints
    )

    /** Every seed across the three night lists; membership means some pass may rewrite that colour. */
    private val ALL: HashSet<Int> by lazy { (PRIMARY + BACKGROUND + TEXT).toHashSet() }

    /** The same union for the day set. */
    private val ALL_DAY: HashSet<Int> by lazy { (PRIMARY + BACKGROUND_DAY + TEXT_DAY).toHashSet() }

    /** A token equal to ANOTHER token's seed is rewritten again on a later pass; one blue step off is invisible and ends the cycle. */
    fun dodgeCollision(argb: Int, own: List<Int>): Int = dodge(argb, own, ALL)

    /** The same shift against the day seeds; ColorMap applies it by day only, so the stored token stays as picked. */
    fun dodgeDayCollision(argb: Int, own: List<Int>): Int = dodge(argb, own, ALL_DAY)

    private fun dodge(argb: Int, own: List<Int>, all: Set<Int>): Int {
        var rgb = argb and 0xFFFFFF
        val alpha = argb and 0xFF000000.toInt()
        var guard = 0
        while (guard++ < 8 && rgb !in own && rgb in all) rgb = if (rgb < 0x800000) rgb + 1 else rgb - 1
        return alpha or rgb
    }
}

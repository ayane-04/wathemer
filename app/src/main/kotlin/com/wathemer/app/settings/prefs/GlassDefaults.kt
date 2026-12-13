// The shipped Liquid Glass values, in one place: the getter default, the install fallback and Restore all read them.
package com.wathemer.app.settings.prefs

object GlassDefaults {

    /** Backdrop blur in dp. */
    const val BLUR = 9

    /** Tint alpha out of 255, applied to the channel the wallpaper's luma picks. */
    const val TINT = 8

    /** Refraction ceiling in dp. */
    const val DISPLACE = 25

    /** Bevel band as a percent of the surface's smaller side. */
    const val BEVEL = 20

    /** Card corner radius in dp; also the ceiling on the lensing band. */
    const val RADIUS = 20

    /** Transmitted-backdrop gamma as a percent; below 100 lifts the darks. */
    const val GAMMA = 75

    /** Transmitted-backdrop saturation as a percent; 100 is off. */
    const val SATURATION = 110

    /** Rim stroke alpha out of 100. */
    const val RIM = 13

    /** Rim stroke width in dp. */
    const val RIM_WIDTH = 2

    /** Rim gradient angle in degrees; both ends of that axis light up. */
    const val RIM_ANGLE = 90

    /** Grouped continuations flatten their top corner toward the message above. */
    const val BUBBLE_MERGE = true

    /** The tint carries a whisper of the wallpaper's dominant hue; off is the neutral grey. */
    const val HUED_TINT = true

    /** The wallpaper copies are shrunk and blurred in linear light, so bright detail spreads as light rather than darkening. */
    const val LINEAR_COPY = true

    /** Darkening on the very edge under the highlight, as a percent; 0 is off. */
    const val EDGE_SHADOW = 15

    /** How strongly bright backdrop detail glows through the glass, as a percent; 0 is off. */
    const val GLOW = 50

    /** How far the glass pulls the bright parts of what it shows toward a ceiling, as a percent; 0 is off. */
    const val BRIGHT_CAP = 60

    /** How much sharp, bent backdrop shows at the very edge of a surface over the frost, as a percent; 0 is off. */
    const val EDGE_CLARITY = 25

    /** Edge clarity on the panes that show live content too; it costs a pass per pane, so it is asked for. */
    const val LIVE_CLARITY = false

    /** The photo viewer's top strip and footer as live glass over the picture. */
    const val MEDIA_VIEWER = true

    /** The active tab's pill flows between tabs instead of blinking across. */
    const val NAV_DROPLET = true

    /** The glass cards behind the Chats, Updates, Communities and Calls lists. */
    const val LIST_CARDS = true

    /** The tab pages' cards run on under the tab bar, which shows the list through its glass. */
    const val IMMERSIVE_NAV = false

    /** Apple's glass instead of ours, on the surfaces it has reached; experimental. */
    const val IOS_STYLE = false

    /** Surfaces assemble their lens as they appear. */
    const val ASSEMBLE = true

    /** The wallpaper copies behind bubbles, pills and menus follow the Backdrop blur slider like the panes. */
    const val ONE_BLUR = true

    /** The small pills carry the bubbles' rim light and lens instead of a flat film. */
    const val SMALL_OPTICS = true

    /** A menu's glass rises out of the button that opened it and sinks back when it closes. */
    const val POPUP_MORPH = true

    /** The selected chat row carries the bubbles' rim light and lens instead of a flat film. */
    const val ROW_OPTICS = true

    /** A mask bubble pack shapes the glass; colour artwork packs draw as themselves either way. */
    const val SHAPED_BUBBLES = true

    /** Chat bubbles are glass; off draws the user's own bubble colours and shape while the rest stays glass. */
    const val GLASS_BUBBLES = true

    /** The user's bubble colours tint the bubbles' glass; off keeps the one shared tint. */
    const val BUBBLE_TINT = false

    /** Glass with only the wallpaper behind it redraws when that wallpaper changes, not whenever something else scrolls. */
    const val STILL_SKIPS_SCROLL = true
}

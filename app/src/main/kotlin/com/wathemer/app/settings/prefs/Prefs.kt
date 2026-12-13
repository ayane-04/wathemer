package com.wathemer.app.settings.prefs

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.wathemer.app.hooks.ColorSeeds
import com.wathemer.app.util.EmojiSets
import com.wathemer.app.util.FillGradient
import com.wathemer.app.util.IconBalance
import com.wathemer.app.util.IconPacks
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/** SharedPreferences wrapper for every setting the module reads; key names are a cross-process ABI (add, never rename), and writes stay synchronous commit(), never apply(), so a save is durable before the setter returns. */
class Prefs(
    private val sp: SharedPreferences,
    private val context: Context,
    /** True when the framework served this store; false means writes land in a private file no hook reads, and the UI must say so. */
    val moduleStoreActive: Boolean = true,
) {

    /** What [reconcileFreshInstall] did; writeFailed means the store refused the clear and the old settings are still there. */
    data class InstallReconcile(
        val cleared: Int,
        val backup: String?,
        val writeFailed: Boolean,
        /** Framework store not visible this run; no marker written, so the check runs again next launch. */
        val deferred: Boolean = false,
    )

    /** One-shot clear of any settings a prior install left in the framework store; the filesDir marker never outlives the package. Backs up to prefs_before_reset.json first. */
    fun reconcileFreshInstall(): InstallReconcile? {
        val marker = File(context.filesDir, "install.marker")
        if (marker.exists()) return null
        // Must defer with no marker while the store is invisible: a marker here suppresses the check forever.
        if (!moduleStoreActive) {
            return InstallReconcile(cleared = 0, backup = null, writeFailed = false, deferred = true)
        }
        val existing = runCatching { sp.all }
            .onFailure { Log.w(TAG, "reconcile: sp.all threw, reading the store as empty: $it") }
            .getOrNull().orEmpty()
        var backup: String? = null
        var writeFailed = false
        if (existing.isNotEmpty()) {
            backup = runCatching {
                val json = JSONObject()
                for ((k, v) in existing) {
                    // Typed: a restore that turns an Int colour into a String is worse than no backup.
                    val entry = JSONObject()
                    entry.put("type", v?.javaClass?.simpleName ?: "null")
                    entry.put("value", if (v is Set<*>) JSONArray(v.toList()) else v)
                    json.put(k, entry)
                }
                val f = File(context.filesDir, "prefs_before_reset.json")
                f.writeText(json.toString(2))
                f.absolutePath
            }.getOrNull()
            // commit(), not apply(): the return value is the only signal the store refused the clear.
            writeFailed = !runCatching { sp.edit().clear().commit() }.getOrDefault(false)
        }
        // Marker only when the clear worked, or a refused clear is never tried again.
        if (!writeFailed) runCatching { marker.writeText("1") }
            .onFailure { Log.w(TAG, "reconcile: install.marker not written: $it") }
        return InstallReconcile(existing.size, backup, writeFailed)
    }

    /** One-shot fix for removing mbwa_4: bubble-style prefs are 1-based BubbleStyles.ALL indexes, so any removal needs a migration like this. Defers while moduleStoreActive is false. */
    fun migrateRemovedBubbleStyle4(): Int? {
        if (!moduleStoreActive) return null
        if (sp.getBoolean(KEY_MIGRATED_BUBBLE_STYLE_4, false)) return 0
        var changed = 0
        for (key in listOf(BUBBLE_STYLE_INCOMING, BUBBLE_STYLE_OUTGOING)) {
            val old = sp.getInt(key, 0)
            val new = when {
                old == REMOVED_BUBBLE_STYLE_INDEX -> 0
                old > REMOVED_BUBBLE_STYLE_INDEX -> old - 1
                else -> old
            }
            if (new != old) { commitInt(key, new); changed++ }
        }
        commitChecked(
            KEY_MIGRATED_BUBBLE_STYLE_4,
            runCatching { sp.edit().putBoolean(KEY_MIGRATED_BUBBLE_STYLE_4, true).commit() }
                .onFailure { Log.w(TAG, "bubble-style marker threw: $it") }
                .getOrDefault(false),
        )
        return changed
    }

    // The three globals dodge other tokens' seeds on write, or the substitution rewrites them a second time.
    var primary: Int
        get() = sp.getInt(KEY_PRIMARY, DEFAULT_PRIMARY)
        set(value) { commitInt(KEY_PRIMARY, ColorSeeds.dodgeCollision(value, ColorSeeds.PRIMARY)) }

    var background: Int
        get() = sp.getInt(KEY_BACKGROUND, DEFAULT_BACKGROUND)
        set(value) { commitInt(KEY_BACKGROUND, ColorSeeds.dodgeCollision(value, ColorSeeds.BACKGROUND)) }

    var text: Int
        get() = sp.getInt(KEY_TEXT, DEFAULT_TEXT)
        set(value) { commitInt(KEY_TEXT, ColorSeeds.dodgeCollision(value, ColorSeeds.TEXT)) }

    var chatListDivider: Boolean
        get() = sp.getBoolean(KEY_CHATLIST_DIVIDER, false)
        set(value) { commitBoolean(KEY_CHATLIST_DIVIDER, value) }

    var effectSnow: Boolean
        get() = sp.getBoolean(KEY_EFFECT_SNOW, false)
        set(value) { commitBoolean(KEY_EFFECT_SNOW, value) }

    var messageEffects: Boolean
        get() = sp.getBoolean(KEY_MESSAGE_EFFECTS, false)
        set(value) { commitBoolean(KEY_MESSAGE_EFFECTS, value) }

    var messageEffectsEveryTime: Boolean
        get() = sp.getBoolean(KEY_MESSAGE_EFFECTS_EVERY_TIME, false)
        set(value) { commitBoolean(KEY_MESSAGE_EFFECTS_EVERY_TIME, value) }

    /** A blurred copy of the photo behind the photo viewer's bars; the hook reads it as each viewer opens, and a theme never carries it. */
    var photoViewerBackdrop: Boolean
        get() = sp.getBoolean(KEY_PHOTO_VIEWER_BACKDROP, false)
        set(value) { commitBoolean(KEY_PHOTO_VIEWER_BACKDROP, value) }

    /** Without glass, the call bar and a voice message's bar in a plain capsule; off keeps WhatsApp's own bars, and a theme never carries it. */
    var barPlates: Boolean
        get() = sp.getBoolean(KEY_BAR_PLATES, false)
        set(value) { commitBoolean(KEY_BAR_PLATES, value) }

    /** What the wallpaper does when a message arrives, one of [REACT_WALLPAPER_IDS]; Off is the absent key, and a theme never carries it. */
    var reactWallpaper: String
        get() = sp.getString(KEY_REACT_WALLPAPER, REACT_OFF)?.takeIf { it in REACT_WALLPAPER_IDS } ?: REACT_OFF
        set(value) { commitStringOrRemove(KEY_REACT_WALLPAPER, value.takeIf { it != REACT_OFF }) }

    /** A highlight along the new bubble's glass edge. */
    var reactBubbleGlint: Boolean
        get() = sp.getBoolean(KEY_REACT_BUBBLE_GLINT, false)
        set(value) { commitBoolean(KEY_REACT_BUBBLE_GLINT, value) }

    /** A highlight along the compose bar's glass edge. */
    var reactComposerGlint: Boolean
        get() = sp.getBoolean(KEY_REACT_COMPOSER_GLINT, false)
        set(value) { commitBoolean(KEY_REACT_COMPOSER_GLINT, value) }

    /** The Chats list row that got a message shimmers, and the Chats tab pulses from another tab. */
    var reactChatsList: Boolean
        get() = sp.getBoolean(KEY_REACT_CHATS_LIST, false)
        set(value) { commitBoolean(KEY_REACT_CHATS_LIST, value) }

    /** Whether messages in groups start a reaction. */
    var reactGroups: Boolean
        get() = sp.getBoolean(KEY_REACT_GROUPS, true)
        set(value) { commitBoolean(KEY_REACT_GROUPS, value) }

    /** [REACT_EVERY_MESSAGE] or [REACT_EVERY_15S]. */
    var reactRate: String
        get() = sp.getString(KEY_REACT_RATE, REACT_EVERY_MESSAGE)?.takeIf { it == REACT_EVERY_15S } ?: REACT_EVERY_MESSAGE
        set(value) { commitStringOrRemove(KEY_REACT_RATE, value.takeIf { it == REACT_EVERY_15S }) }

    /** Styles the surfaces WaEnhancer adds or reveals; read once at hook install, so it takes effect on the next WhatsApp start. */
    var waeCompat: Boolean
        get() = sp.getBoolean(KEY_WAE_COMPAT, true)
        set(value) { commitBoolean(KEY_WAE_COMPAT, value) }

    /** Repairs stores from builds that allowed a token equal to another token's seed; idempotent and cheap. */
    fun migrateCollidingTokens(): Int {
        var fixed = 0
        for ((key, own) in listOf(
            KEY_PRIMARY to ColorSeeds.PRIMARY,
            KEY_BACKGROUND to ColorSeeds.BACKGROUND,
            KEY_TEXT to ColorSeeds.TEXT,
        )) {
            if (!sp.contains(key)) continue
            val v = sp.getInt(key, 0)
            val d = ColorSeeds.dodgeCollision(v, own)
            if (d != v) {
                commitInt(key, d)
                fixed++
            }
        }
        return fixed
    }

    /** Global unread accent: the chat list badge, and the nav badge under glass. 0 = the primary token, or the frost under glass. */
    var unreadAccent: Int
        get() = sp.getInt(KEY_UNREAD_ACCENT, 0)
        set(value) { commitInt(KEY_UNREAD_ACCENT, value) }

    /** Global unread count colour on the same badges; 0 = the text token, or white under glass. */
    var unreadCountText: Int
        get() = sp.getInt(KEY_UNREAD_COUNT_TEXT, 0)
        set(value) { commitInt(KEY_UNREAD_COUNT_TEXT, value) }

    // ── Wallpaper ─────────────────────────────────────
    /** Wallpaper master toggle. Activation is sticky per process: turning this off mid-session leaves isWallpaperActive set until WhatsApp restarts. */
    var wallpaperEnabled: Boolean
        get() = sp.getBoolean(KEY_WALLPAPER_ENABLED, false)
        set(value) { commitBoolean(KEY_WALLPAPER_ENABLED, value) }

    /** Absolute path to the cropped wallpaper, JPEG bytes under a .png name. Null = no wallpaper picked. */
    var wallpaperPath: String?
        get() = sp.getString(KEY_WALLPAPER_PATH, null)
        set(value) { commitStringOrRemove(KEY_WALLPAPER_PATH, value) }

    /** Dim overlay alpha as percent (0..100). 0 = no overlay. */
    var wallpaperDim: Int
        get() = sp.getInt(KEY_WALLPAPER_DIM, 0)
        set(value) { commitInt(KEY_WALLPAPER_DIM, value.coerceIn(0, 100)) }

    /** RenderEffect blur radius in px (0..150); a RenderEffect is free per frame, and the glass blurs on its own. */
    var wallpaperBlur: Int
        get() = sp.getInt(KEY_WALLPAPER_BLUR, 0)
        set(value) { commitInt(KEY_WALLPAPER_BLUR, value.coerceIn(0, 150)) }

    /** Only enable for homescreen: a chat with no picture of its own shows the chat screen wallpaper, else WhatsApp's. Read as each chat opens; a theme never carries it. */
    var wallpaperHomeOnly: Boolean
        get() = sp.getBoolean(KEY_WALLPAPER_HOME_ONLY, false)
        set(value) { commitBoolean(KEY_WALLPAPER_HOME_ONLY, value) }

    /** Liquid Glass master switch. Read once at hook-install time, so it only takes effect on the next WhatsApp start. */
    var glassEnabled: Boolean
        get() = sp.getBoolean(KEY_GLASS_ENABLED, false)
        set(value) { commitBoolean(KEY_GLASS_ENABLED, value) }

    /** Backdrop blur radius in dp (4..40): the panes' blur, and the copies' too while they follow the slider. */
    var glassBlur: Int
        get() = sp.getInt(KEY_GLASS_BLUR, GlassDefaults.BLUR)
        set(value) { commitInt(KEY_GLASS_BLUR, value.coerceIn(4, 40)) }

    /** Tint alpha 0..80 on the channel the wallpaper's luma picks: white over a dark wallpaper, black over a bright one. */
    var glassTint: Int
        get() = sp.getInt(KEY_GLASS_TINT, GlassDefaults.TINT)
        set(value) { commitInt(KEY_GLASS_TINT, value.coerceIn(0, 80)) }

    /** Refraction amplitude ceiling in dp (0..60). 0 disables the lensing at the edges. */
    var glassDisplace: Int
        get() = sp.getInt(KEY_GLASS_DISPLACE, GlassDefaults.DISPLACE)
        set(value) { commitInt(KEY_GLASS_DISPLACE, value.coerceIn(0, 60)) }

    /** Bevel band as a percent of the surface's smaller side (5..40). Capped by corner radius. */
    var glassBevel: Int
        get() = sp.getInt(KEY_GLASS_BEVEL, GlassDefaults.BEVEL)
        set(value) { commitInt(KEY_GLASS_BEVEL, value.coerceIn(5, 40)) }

    /** Card corner radius in dp (0..40). */
    var glassRadius: Int
        get() = sp.getInt(KEY_GLASS_RADIUS, GlassDefaults.RADIUS)
        set(value) { commitInt(KEY_GLASS_RADIUS, value.coerceIn(0, 40)) }

    /** Transmitted-backdrop gamma as a percent (30..100). Below 100 lifts the darks; 100 is off and reads flattest. */
    var glassGamma: Int
        get() = sp.getInt(KEY_GLASS_GAMMA, GlassDefaults.GAMMA)
        set(value) { commitInt(KEY_GLASS_GAMMA, value.coerceIn(30, 100)) }

    /** Transmitted-backdrop saturation as a percent (100..200). 100 is off; blur and the dim drain colour and this puts it back. */
    var glassSaturation: Int
        get() = sp.getInt(KEY_GLASS_SATURATION, GlassDefaults.SATURATION)
        set(value) { commitInt(KEY_GLASS_SATURATION, value.coerceIn(100, 200)) }

    /** Rim highlight strength 0..100, the alpha of the edge stroke. 0 is off and draws nothing. */
    var glassRim: Int
        get() = sp.getInt(KEY_GLASS_RIM, GlassDefaults.RIM)
        set(value) { commitInt(KEY_GLASS_RIM, value.coerceIn(0, 100)) }

    /** Rim stroke width in dp (1..4). Thin is the point; wide stops reading as an edge. */
    var glassRimWidth: Int
        get() = sp.getInt(KEY_GLASS_RIM_WIDTH, GlassDefaults.RIM_WIDTH)
        set(value) { commitInt(KEY_GLASS_RIM_WIDTH, value.coerceIn(1, 4)) }

    /** Rim gradient angle in degrees (0..360); both ends of that axis light up. */
    var glassRimAngle: Int
        get() = sp.getInt(KEY_GLASS_RIM_ANGLE, GlassDefaults.RIM_ANGLE)
        set(value) { commitInt(KEY_GLASS_RIM_ANGLE, value.coerceIn(0, 360)) }

    /** The wallpaper copies follow the Backdrop blur slider, so bubbles, pills and menus blur with the panes. */
    var glassOneBlur: Boolean
        get() = sp.getBoolean(KEY_GLASS_ONE_BLUR, GlassDefaults.ONE_BLUR)
        set(value) { commitBoolean(KEY_GLASS_ONE_BLUR, value) }

    /** The small pills run the bubble program: the same rim light and lens as the bubbles beside them. */
    var glassSmallOptics: Boolean
        get() = sp.getBoolean(KEY_GLASS_SMALL_OPTICS, GlassDefaults.SMALL_OPTICS)
        set(value) { commitBoolean(KEY_GLASS_SMALL_OPTICS, value) }

    /** A menu's glass rises out of the button that opened it, drawn in the Activity's window. */
    var glassPopupMorph: Boolean
        get() = sp.getBoolean(KEY_GLASS_POPUP_MORPH, GlassDefaults.POPUP_MORPH)
        set(value) { commitBoolean(KEY_GLASS_POPUP_MORPH, value) }

    /** The selected chat row runs the bubble program: the same rim light and lens as the pills beside it. */
    var glassRowOptics: Boolean
        get() = sp.getBoolean(KEY_GLASS_ROW_OPTICS, GlassDefaults.ROW_OPTICS)
        set(value) { commitBoolean(KEY_GLASS_ROW_OPTICS, value) }

    /** Grouped-message merging on glass bubbles: continuations flatten the top corner on the sender's side. */
    var glassBubbleMerge: Boolean
        get() = sp.getBoolean(KEY_GLASS_BUBBLE_MERGE, GlassDefaults.BUBBLE_MERGE)
        set(value) { commitBoolean(KEY_GLASS_BUBBLE_MERGE, value) }

    /** Under glass a mask bubble pack becomes the glass silhouette; colour artwork packs are always drawn as themselves. */
    var glassShapedBubbles: Boolean
        get() = sp.getBoolean(KEY_GLASS_SHAPED_BUBBLES, GlassDefaults.SHAPED_BUBBLES)
        set(value) { commitBoolean(KEY_GLASS_SHAPED_BUBBLES, value) }

    /** Chat bubbles are glass while Liquid Glass is on; off draws the user's own bubble colours and shape. */
    var glassBubbles: Boolean
        get() = sp.getBoolean(KEY_GLASS_BUBBLES, GlassDefaults.GLASS_BUBBLES)
        set(value) { commitBoolean(KEY_GLASS_BUBBLES, value) }

    /** Glass with only the wallpaper behind it skips the redraws another view's scrolling would ask of it. */
    var glassStillSkipsScroll: Boolean
        get() = sp.getBoolean(KEY_GLASS_STILL_SKIPS_SCROLL, GlassDefaults.STILL_SKIPS_SCROLL)
        set(value) { commitBoolean(KEY_GLASS_STILL_SKIPS_SCROLL, value) }

    /** The glass tint carries a whisper of the wallpaper's dominant hue; off is the neutral grey. */
    var glassHuedTint: Boolean
        get() = sp.getBoolean(KEY_GLASS_HUED_TINT, GlassDefaults.HUED_TINT)
        set(value) { commitBoolean(KEY_GLASS_HUED_TINT, value) }

    /** Shrink and blur the wallpaper copies in linear light, so bright detail spreads as light. */
    var glassLinearCopy: Boolean
        get() = sp.getBoolean(KEY_GLASS_LINEAR_COPY, GlassDefaults.LINEAR_COPY)
        set(value) { commitBoolean(KEY_GLASS_LINEAR_COPY, value) }

    /** Darkening on the very edge under the highlight as a percent (0..30); 0 is off. */
    var glassEdgeShadow: Int
        get() = sp.getInt(KEY_GLASS_EDGE_SHADOW, GlassDefaults.EDGE_SHADOW)
        set(value) { commitInt(KEY_GLASS_EDGE_SHADOW, value.coerceIn(0, 30)) }

    /** How strongly bright backdrop detail glows through the glass, as a percent (0..100); 0 is off. */
    var glassGlow: Int
        get() = sp.getInt(KEY_GLASS_GLOW, GlassDefaults.GLOW)
        set(value) { commitInt(KEY_GLASS_GLOW, value.coerceIn(0, 100)) }

    /** How far bright backdrop is dimmed under glass, as a percent (0..100); 0 is off. */
    var glassBrightCap: Int
        get() = sp.getInt(KEY_GLASS_BRIGHT_CAP, GlassDefaults.BRIGHT_CAP)
        set(value) { commitInt(KEY_GLASS_BRIGHT_CAP, value.coerceIn(0, 100)) }

    /** Sharp, bent wallpaper at the very edge of a pane, as a percent (0..100); 0 is off. */
    var glassEdgeClarity: Int
        get() = sp.getInt(KEY_GLASS_EDGE_CLARITY, GlassDefaults.EDGE_CLARITY)
        set(value) { commitInt(KEY_GLASS_EDGE_CLARITY, value.coerceIn(0, 100)) }

    /** Edge clarity on the panes that show live content too, at a pass per pane. */
    var glassLiveClarity: Boolean
        get() = sp.getBoolean(KEY_GLASS_LIVE_CLARITY, GlassDefaults.LIVE_CLARITY)
        set(value) { commitBoolean(KEY_GLASS_LIVE_CLARITY, value) }

    /** The photo viewer's strips as live glass. */
    var glassMediaViewer: Boolean
        get() = sp.getBoolean(KEY_GLASS_MEDIA_VIEWER, GlassDefaults.MEDIA_VIEWER)
        set(value) { commitBoolean(KEY_GLASS_MEDIA_VIEWER, value) }

    /** The active tab's pill flows between tabs instead of blinking across. */
    var glassNavDroplet: Boolean
        get() = sp.getBoolean(KEY_GLASS_NAV_DROPLET, GlassDefaults.NAV_DROPLET)
        set(value) { commitBoolean(KEY_GLASS_NAV_DROPLET, value) }

    /** The glass cards behind the Chats, Updates, Communities and Calls lists; off leaves their rows on the wallpaper. */
    var glassTabCards: Boolean
        get() = sp.getBoolean(KEY_GLASS_TAB_CARDS, GlassDefaults.LIST_CARDS)
        set(value) { commitBoolean(KEY_GLASS_TAB_CARDS, value) }

    /** The tab pages' cards run on under the tab bar, which shows the list through its glass. */
    var glassImmersiveNav: Boolean
        get() = sp.getBoolean(KEY_GLASS_IMMERSIVE_NAV, GlassDefaults.IMMERSIVE_NAV)
        set(value) { commitBoolean(KEY_GLASS_IMMERSIVE_NAV, value) }

    /** Apple's glass instead of ours, on the surfaces it has reached; experimental. */
    var glassIosStyle: Boolean
        get() = sp.getBoolean(KEY_GLASS_IOS_STYLE, GlassDefaults.IOS_STYLE)
        set(value) { commitBoolean(KEY_GLASS_IOS_STYLE, value) }

    /** The bubble colours tint the bubbles' glass, in both glass styles. */
    var glassBubbleTint: Boolean
        get() = sp.getBoolean(KEY_GLASS_BUBBLE_TINT, GlassDefaults.BUBBLE_TINT)
        set(value) { commitBoolean(KEY_GLASS_BUBBLE_TINT, value) }

    /** The home tabs' order, kept on this phone: a theme never moves someone's tabs. */
    var glassTabOrder: String
        get() = sp.getString(KEY_GLASS_TAB_ORDER, "") ?: ""
        set(value) { commitStringOrRemove(KEY_GLASS_TAB_ORDER, value.ifBlank { null }) }

    /** The You tab row, 0 Default, 1 Show, 2 Hide, kept on this phone like the tab order; any other value reads as Default, never as Hide. */
    var glassYouTab: Int
        get() = sp.getInt(KEY_GLASS_YOU_TAB, 0).takeIf { it in 0..2 } ?: 0
        set(value) { commitInt(KEY_GLASS_YOU_TAB, value.takeIf { it in 0..2 } ?: 0) }

    /** A Customize Screens choice, kept on this phone like the tab order. */
    fun screenOption(key: String, default: String): String = sp.getString(key, default) ?: default

    /** Writing the default removes the key, so an untouched option stays absent. */
    fun setScreenOption(key: String, value: String, default: String) {
        commitStringOrRemove(key, value.takeIf { it != default })
    }

    /** Surfaces assemble their lens as they appear rather than arriving whole. */
    var glassAssemble: Boolean
        get() = sp.getBoolean(KEY_GLASS_ASSEMBLE, GlassDefaults.ASSEMBLE)
        set(value) { commitBoolean(KEY_GLASS_ASSEMBLE, value) }


    /** Look for a new release when the Updates page opens, at most once a day after an answered check. */
    var updateAutoCheck: Boolean
        get() = sp.getBoolean(KEY_UPDATE_AUTO_CHECK, true)
        set(value) { commitBoolean(KEY_UPDATE_AUTO_CHECK, value) }

    /** Epoch millis of the last answered check; the throttle is the only reader. */
    var updateLastCheck: Long
        get() = sp.getLong(KEY_UPDATE_LAST_CHECK, 0L)
        set(value) { commitLong(KEY_UPDATE_LAST_CHECK, value) }

    /** The newest release seen, cached so the screen opens with an answer instead of a spinner. */
    var updateVersion: String
        get() = sp.getString(KEY_UPDATE_VERSION, "") ?: ""
        set(value) { commitStringOrRemove(KEY_UPDATE_VERSION, value.ifBlank { null }) }

    var updateNotes: String
        get() = sp.getString(KEY_UPDATE_NOTES, "") ?: ""
        set(value) { commitStringOrRemove(KEY_UPDATE_NOTES, value.ifBlank { null }) }

    var updateUrl: String
        get() = sp.getString(KEY_UPDATE_URL, "") ?: ""
        set(value) { commitStringOrRemove(KEY_UPDATE_URL, value.ifBlank { null }) }

    var updateAsset: String
        get() = sp.getString(KEY_UPDATE_ASSET, "") ?: ""
        set(value) { commitStringOrRemove(KEY_UPDATE_ASSET, value.ifBlank { null }) }

    /** Byte length from the release listing, so a cached release keeps its download length check. An Int: a small Long re-imports as an Int and then fails to read. */
    var updateSize: Int
        get() = sp.getInt(KEY_UPDATE_SIZE, 0)
        set(value) { commitInt(KEY_UPDATE_SIZE, value) }

    /** The home screen icon's choice as stored, read through HomeIcon.choice; only this app reads it. */
    var homeIcon: String
        get() = sp.getString(KEY_HOME_ICON, "") ?: ""
        set(value) { commitStringOrRemove(KEY_HOME_ICON, value.ifEmpty { null }) }

    /** The Colour choice's colour, null until one is picked. */
    var homeIconColour: Int?
        get() = if (sp.contains(KEY_HOME_ICON_COLOUR)) sp.getInt(KEY_HOME_ICON_COLOUR, 0) else null
        set(value) { if (value == null) commitStringOrRemove(KEY_HOME_ICON_COLOUR, null) else commitInt(KEY_HOME_ICON_COLOUR, value) }

    /** Your picture keeps WhatsApp's logo on top of it. */
    var homeIconLogo: Boolean
        get() = sp.getBoolean(KEY_HOME_ICON_LOGO, true)
        set(value) { commitBoolean(KEY_HOME_ICON_LOGO, value) }

    /** What the last Apply laid on the phone, as HomeIcon.descriptor writes it; empty is WhatsApp's own. */
    var homeIconApplied: String
        get() = sp.getString(KEY_HOME_ICON_APPLIED, "") ?: ""
        set(value) { commitStringOrRemove(KEY_HOME_ICON_APPLIED, value.ifEmpty { null }) }

    /** JSON list of chat wallpapers, written here and parsed by the hook through the same library; never part of a theme. */
    var chatWallpapers: String
        get() = sp.getString(KEY_CHAT_WALLPAPERS, "") ?: ""
        set(value) { commitStringOrRemove(KEY_CHAT_WALLPAPERS, value.ifBlank { null }) }

    /** Monotonic chat wallpaper stamp. A removal must never free a stamp: WhatsApp names its cached copy by it. */
    var chatWallpaperSeq: Int
        get() = sp.getInt(KEY_CHAT_WALLPAPER_SEQ, 0)
        set(value) { commitInt(KEY_CHAT_WALLPAPER_SEQ, value) }

    /** The chat screen wallpaper in the chat wallpaper list's shape, written and parsed through the same library; never part of a theme. */
    var chatScreenWallpaper: String
        get() = sp.getString(KEY_CHAT_SCREEN_WALLPAPER, "") ?: ""
        set(value) { commitStringOrRemove(KEY_CHAT_SCREEN_WALLPAPER, value.ifBlank { null }) }

    /** The Chat themes switch; off means no menu item, no hook and no chat theme applied. Not part of a theme. */
    var chatThemesEnabled: Boolean
        get() = sp.getBoolean(KEY_CHAT_THEMES_ENABLED, false)
        set(value) { commitBoolean(KEY_CHAT_THEMES_ENABLED, value) }

    /** JSON list of chat themes, written here and parsed by the hook through the same library; never part of a theme. */
    var chatThemes: String
        get() = sp.getString(KEY_CHAT_THEMES, "") ?: ""
        set(value) { commitStringOrRemove(KEY_CHAT_THEMES, value.ifBlank { null }) }

    /** Monotonic chat theme stamp. A removal must never free one: the open chat compares stamps to see its theme change. */
    var chatThemeSeq: Int
        get() = sp.getInt(KEY_CHAT_THEME_SEQ, 0)
        set(value) { commitInt(KEY_CHAT_THEME_SEQ, value) }

    /** The chosen pack's id, "" for WhatsApp's own; kept while the pack is not imported, so it comes back when fetched. */
    var iconPack: String
        get() = IconPacks.choice(sp.getString(KEY_ICON_PACK, null), sp.getBoolean(KEY_IOS_ICON_PACK, false))
        set(value) { commitIconPack(value) }

    /** JSON list of imported icon packs, written here and read by the hook through the same parser; never part of a theme. */
    var iconPacks: String
        get() = sp.getString(KEY_ICON_PACKS, "") ?: ""
        set(value) { commitStringOrRemove(KEY_ICON_PACKS, value.ifBlank { null }) }

    /** Monotonic icon pack stamp. A removal must never free one: WhatsApp's cached copy is named by it. */
    var iconPackSeq: Int
        get() = sp.getInt(KEY_ICON_PACK_SEQ, 0)
        set(value) { commitInt(KEY_ICON_PACK_SEQ, value) }

    /** The chosen emoji set's id, "" for WhatsApp's own; kept while the set is not on this phone, so it comes back when fetched. */
    var emojiSet: String
        get() = EmojiSets.choice(sp.getString(KEY_EMOJI_SET, null))
        set(value) { commitStringOrRemove(KEY_EMOJI_SET, EmojiSets.choice(value).ifEmpty { null }) }

    /** JSON list of the emoji sets kept here, written by the settings app and read by the hook through the same parser; never part of a theme. */
    var emojiSets: String
        get() = sp.getString(KEY_EMOJI_SETS, "") ?: ""
        set(value) { commitStringOrRemove(KEY_EMOJI_SETS, value.ifBlank { null }) }

    /** Monotonic emoji set stamp. A removal must never free one: WhatsApp's copy and its map are named by it. */
    var emojiSetSeq: Int
        get() = sp.getInt(KEY_EMOJI_SET_SEQ, 0)
        set(value) { commitInt(KEY_EMOJI_SET_SEQ, value) }

    /** The set's pictures as a percent of the size WhatsApp draws them at; kept on this phone like the set itself. */
    var emojiSize: Int
        get() = EmojiSets.clampSize(sp.getInt(KEY_EMOJI_SIZE, EmojiSets.SIZE_DEFAULT))
        set(value) { commitInt(KEY_EMOJI_SIZE, EmojiSets.clampSize(value)) }

    /** The pack's tab bar icons as a percent of their own size; kept on this phone like the tab order. */
    var iconSizeTab: Int
        get() = IconBalance.clampSize(sp.getInt(KEY_ICON_SIZE_TAB, IconBalance.SIZE_DEFAULT))
        set(value) { commitInt(KEY_ICON_SIZE_TAB, IconBalance.clampSize(value)) }

    /** Every other pack icon as a percent of its own size, together so they keep their sizes against each other. */
    var iconSizeApp: Int
        get() = IconBalance.clampSize(sp.getInt(KEY_ICON_SIZE_APP, IconBalance.SIZE_DEFAULT))
        set(value) { commitInt(KEY_ICON_SIZE_APP, IconBalance.clampSize(value)) }

    /** What the notification small icon is: empty for WhatsApp's own, "own" for a picture the user made, "b:" and a shape id for a built-in one; no theme carries it. */
    val notifIcon: String
        get() = sp.getString(KEY_NOTIF_ICON, "") ?: ""

    /** The picture behind [notifIcon] as text; it stays while the choice goes back to WhatsApp's own, so the picture can be picked again. */
    val notifIconMask: String
        get() = sp.getString(KEY_NOTIF_ICON_MASK, "") ?: ""

    /** The choice and its picture in one commit, so the hook never reads the one without the other. */
    fun chooseNotifIcon(choice: String, mask: String) {
        commitChecked(
            KEY_NOTIF_ICON,
            sp.edit().apply {
                if (mask.isEmpty()) remove(KEY_NOTIF_ICON_MASK) else putString(KEY_NOTIF_ICON_MASK, mask)
                if (choice.isEmpty()) remove(KEY_NOTIF_ICON) else putString(KEY_NOTIF_ICON, choice)
            }.commit(),
        )
        Log.i(TAG, "chooseNotifIcon ${choice.ifEmpty { "WhatsApp's own" }}, picture ${mask.length} chars")
    }

    /** Rewrites the retired flag and retired pack ids as their successors; true when it changed anything. Both read alike, so no restart is owed. */
    fun migrateIconPack(): Boolean {
        if (!moduleStoreActive) return false
        val flagged = sp.contains(KEY_IOS_ICON_PACK)
        val stored = sp.getString(KEY_ICON_PACK, null)
        val wanted = IconPacks.choice(stored, sp.getBoolean(KEY_IOS_ICON_PACK, false))
        val current = if (stored.isNullOrBlank()) IconPacks.DEFAULT else stored
        if (!flagged && wanted == current) return false
        val ok = runCatching {
            sp.edit().apply {
                if (wanted.isEmpty()) remove(KEY_ICON_PACK) else putString(KEY_ICON_PACK, wanted)
                remove(KEY_IOS_ICON_PACK)
            }.commit()
        }.getOrDefault(false)
        if (!ok) Log.w(TAG, "migrateIconPack: the store refused the write")
        return ok
    }

    /** Global font: "" = stock, a bundled id resolves to res/font/<id>_regular.ttf, "user" = user-supplied file. Structural, so it survives presets. */
    var customFont: String
        get() = sp.getString(KEY_CUSTOM_FONT, "") ?: ""
        set(value) { commitStringOrRemove(KEY_CUSTOM_FONT, value.ifBlank { null }) }

    /** Also remap the monospace family to the custom font. User-gated: it can affect fixed-width surfaces beyond the OTP field. */
    var fontMapMonospace: Boolean
        get() = sp.getBoolean(KEY_FONT_MAP_MONOSPACE, false)
        set(value) { commitBoolean(KEY_FONT_MAP_MONOSPACE, value) }

    /** Selected user font's filename inside the settings app's fonts dir. Blank = none selected. */
    var fontUserFile: String
        get() = sp.getString(KEY_FONT_USER_FILE, "") ?: ""
        set(value) { commitStringOrRemove(KEY_FONT_USER_FILE, value.ifBlank { null }) }

    /** Display name of the selected user font, parsed from its name table at import. */
    var fontUserName: String
        get() = sp.getString(KEY_FONT_USER_NAME, "") ?: ""
        set(value) { commitStringOrRemove(KEY_FONT_USER_NAME, value.ifBlank { null }) }

    /** Import stamp of the selected user font; WhatsApp keys its cached copy on it. */
    var fontUserStamp: Int
        get() = sp.getInt(KEY_FONT_USER_STAMP, 0)
        set(value) { commitInt(KEY_FONT_USER_STAMP, value) }

    /** JSON list of imported fonts; settings-side only, the hook reads the three keys above. */
    var fontUserLibrary: String
        get() = sp.getString(KEY_FONT_USER_LIBRARY, "") ?: ""
        set(value) { commitStringOrRemove(KEY_FONT_USER_LIBRARY, value.ifBlank { null }) }

    /** Monotonic import counter. Removal must never free a stamp: WhatsApp's cache file is named by it. */
    var fontUserSeq: Int
        get() = sp.getInt(KEY_FONT_USER_SEQ, 0)
        set(value) { commitInt(KEY_FONT_USER_SEQ, value) }

    /** Status-bar theming toggle. setStatusBarColor is a no-op on A15 at targetSdk 36, so the inset is painted directly. Mutually exclusive with wallpaper. */
    var systemBarsEnabled: Boolean
        get() = sp.getBoolean(KEY_SYSTEM_BARS_ENABLED, false)
        set(value) { commitBoolean(KEY_SYSTEM_BARS_ENABLED, value) }

    /** Auto-pick light/dark bar icons by luminance, via WindowInsetsController, the one bar API still alive on A15. Default on. */
    var systemBarAutoIcons: Boolean
        get() = sp.getBoolean(KEY_SYSTEM_BAR_AUTO_ICONS, true)
        set(value) { commitBoolean(KEY_SYSTEM_BAR_AUTO_ICONS, value) }

    /** True when the key is actually stored. A getter cannot tell you: it answers with a default, and an unset global means "substitute nothing". */
    fun isSet(key: String): Boolean = sp.contains(key)

    /** Override token by key; 0 means not overridden, which callers read as "use global". */
    fun getOverride(key: String): Int = sp.getInt(key, 0)

    /** Generic setter; 0 clears the override. The hook side reads these through the framework store. */
    fun setOverride(key: String, value: Int) {
        commitInt(key, value)
    }

    /** Stores a colour picked for an override and returns what was stored: 00000000 becomes [INVISIBLE_OVERRIDE], and a fill goes solid. */
    fun applyOverride(key: String, picked: Int): Int {
        if (key in FillGradient.FILL_KEYS) return applyFill(key, picked, null)
        val stored = if (picked == 0) INVISIBLE_OVERRIDE else picked
        setOverride(key, stored)
        return stored
    }

    /** Stores a picked fill in one commit, a gradient when [to] is given, and returns the first colour as stored; 00000000 at either end is kept as [INVISIBLE_OVERRIDE]. */
    fun applyFill(key: String, from: Int, to: Int? = null, dir: Int = FillGradient.DIR_DOWN, mode: Int = FillGradient.MODE_INSIDE): Int {
        val stored = if (from == 0) INVISIBLE_OVERRIDE else from
        val fill = key in FillGradient.FILL_KEYS
        val end = to?.takeIf { fill }?.let { if (it == 0) INVISIBLE_OVERRIDE else it }
        val ok = sp.edit().apply {
            putInt(key, stored)
            if (end != null) {
                putInt(FillGradient.toKey(key), end)
                putInt(FillGradient.dirKey(key), dir.takeIf { it in FillGradient.DIR_DOWN..FillGradient.DIR_DOWN_LEFT } ?: FillGradient.DIR_DOWN)
                // Only a bubble has a mode, so any other fill never holds one.
                if (key in FillGradient.BUBBLE_KEYS) {
                    putInt(FillGradient.modeKey(key), if (mode == FillGradient.MODE_SCREEN) mode else FillGradient.MODE_INSIDE)
                } else {
                    remove(FillGradient.modeKey(key))
                }
            } else if (fill) {
                remove(FillGradient.toKey(key))
                remove(FillGradient.dirKey(key))
                remove(FillGradient.modeKey(key))
            }
        }.commit()
        commitChecked(key, ok)
        Log.i(TAG, "applyFill $key = #%08x".format(stored) + (end?.let { " to #%08x".format(it) } ?: " solid"))
        return stored
    }

    /** Clears a fill and its gradient in one commit, so it follows the global colour again. */
    fun clearFill(key: String) {
        val ok = sp.edit().apply {
            remove(key)
            if (key in FillGradient.FILL_KEYS) {
                remove(FillGradient.toKey(key))
                remove(FillGradient.dirKey(key))
                remove(FillGradient.modeKey(key))
            }
        }.commit()
        commitChecked(key, ok)
        Log.i(TAG, "clearFill $key")
    }

    /** Comma-separated list of ARGB ints, most-recent first, capped at MAX_RECENTS. */
    var recents: List<Int>
        get() = sp.getString(KEY_RECENTS, null)
            ?.split(",")
            ?.mapNotNull { it.trim().toIntOrNull() }
            ?: emptyList()
        set(value) { commitString(KEY_RECENTS, value.joinToString(",")) }

    fun pushRecent(color: Int) {
        val next = (listOf(color) + recents.filter { it != color }).take(MAX_RECENTS)
        recents = next
    }

    /** Reset colours to stock by removing keys, never writing: any non-zero global re-arms the substitution. Structural prefs stay. */
    fun resetToStock() {
        val ok = sp.edit().apply {
            remove(KEY_PRIMARY); remove(KEY_BACKGROUND); remove(KEY_TEXT)
            remove(KEY_UNREAD_ACCENT); remove(KEY_UNREAD_COUNT_TEXT)
            ALL_COLOR_OVERRIDE_KEYS.forEach { remove(it) }
            FillGradient.KEYS.forEach { remove(it) }
        }.commit()
        commitChecked("resetToStock", ok)
        if (ok) Log.i(TAG, "resetToStock: cleared globals + ${ALL_COLOR_OVERRIDE_KEYS.size} overrides")
    }

    /** True when the background token is actually set; [background] falls back to a default, so never compare against that. */
    fun hasBackgroundToken(): Boolean = sp.contains(KEY_BACKGROUND)

    /** True when at least one global token is set, i.e. the app-wide substitution is active. */
    fun hasGlobalTheme(): Boolean =
        sp.contains(KEY_PRIMARY) || sp.contains(KEY_BACKGROUND) || sp.contains(KEY_TEXT)

    /** Set the three globals and clear every colour override and gradient in one commit, so a preset leaves no colour token stale. */
    fun applyPresetFull(primary: Int, background: Int, text: Int) {
        val ok = sp.edit().apply {
            putInt(KEY_PRIMARY, primary)
            putInt(KEY_BACKGROUND, background)
            putInt(KEY_TEXT, text)
            remove(KEY_UNREAD_ACCENT)
            remove(KEY_UNREAD_COUNT_TEXT)
            ALL_COLOR_OVERRIDE_KEYS.forEach { remove(it) }
            FillGradient.KEYS.forEach { remove(it) }
        }.commit()
        commitChecked("applyPresetFull", ok)
        if (ok) Log.i(TAG, "applyPresetFull: globals set + ${ALL_COLOR_OVERRIDE_KEYS.size} colour overrides cleared (primary=#%08x bg=#%08x text=#%08x)".format(primary, background, text))
    }

    /** Write a whole theme in one commit: [clear] is removed, then [values] written. Keys outside [THEME_WRITABLE_KEYS] are refused, so a shared file cannot reach any other setting. */
    fun applyThemeWrite(clear: Collection<String>, values: Map<String, Any>): Boolean {
        val (removes, puts) = themeEdits(clear, values)
        val ok = sp.edit().apply {
            removes.forEach { remove(it) }
            for ((k, v) in puts) {
                when (v) {
                    is Int -> putInt(k, v)
                    is Boolean -> putBoolean(k, v)
                    is String -> putString(k, v)
                }
            }
        }.commit()
        commitChecked("applyThemeWrite", ok)
        if (ok) Log.i(TAG, "applyThemeWrite: cleared ${clear.size}, wrote ${values.size}")
        return ok
    }

    /** A store wallpaper's path, switch and Dim in one commit, so a hook reload sees all of it or none. */
    fun applyWallpaperWrite(path: String, dim: Int): Boolean {
        val ok = sp.edit().apply {
            putString(KEY_WALLPAPER_PATH, path)
            putBoolean(KEY_WALLPAPER_ENABLED, true)
            putInt(KEY_WALLPAPER_DIM, dim.coerceIn(0, 100))
        }.commit()
        commitChecked("applyWallpaperWrite", ok)
        if (ok) Log.i(TAG, "applyWallpaperWrite: dim ${dim.coerceIn(0, 100)}")
        return ok
    }

    /** A copy in memory with a theme's edits on it, for previews; never write through it, a setter still owes a restart. */
    fun previewWith(clear: Collection<String>, values: Map<String, Any>): Prefs? {
        val all = runCatching { sp.all }.getOrNull() ?: return null
        val (removes, puts) = themeEdits(clear, values)
        val map = HashMap<String, Any?>(all)
        removes.forEach { map.remove(it) }
        map.putAll(puts)
        return Prefs(MemoryPrefs(map), context, moduleStoreActive = false)
    }

    /** Snapshots the store to filesDir, which no framework owns; a snapshot import is the recovery path for a framework swap. */
    fun exportForMigration(): Int? {
        // The private fallback is not the store the hooks read; a snapshot of it would overwrite a good one.
        if (!moduleStoreActive) return null
        return runCatching {
            val all = sp.all
            if (all.isEmpty()) return null
            val json = JSONObject()
            for ((k, v) in all) {
                // Same typed shape as prefs_before_reset.json, so one reader can take either file.
                val entry = JSONObject()
                entry.put("type", v?.javaClass?.simpleName ?: "null")
                entry.put("value", if (v is Set<*>) JSONArray(v.toList()) else v)
                json.put(k, entry)
            }
            val dest = File(context.filesDir, EXPORT_FILE)
            val part = File(context.filesDir, "$EXPORT_FILE.part")
            // Via .part: a kill mid-write must not leave a truncated file where a whole one was.
            part.writeText(json.toString())
            if (!part.renameTo(dest)) {
                dest.delete()
                check(part.renameTo(dest))
            }
            all.size
        }.onFailure { Log.w(TAG, "exportForMigration failed: $it") }.getOrNull()
    }

    /** What [importSnapshotIfEmpty] found. [warn] is the case the UI must say out loud. */
    data class SnapshotImport(val imported: Int, val source: String?, val warn: Boolean)

    /** One-shot restore of an empty store from the filesDir snapshot; must run before the reconcile, whose own backup it would otherwise import straight back. */
    fun importSnapshotIfEmpty(): SnapshotImport? {
        if (!moduleStoreActive) return null
        val current = runCatching { sp.all }
            .onFailure { Log.w(TAG, "import: sp.all threw, reading the store as empty: $it") }
            .getOrNull().orEmpty()
        if (current.isNotEmpty()) return null
        val marker = File(context.filesDir, "install.marker")
        val source = listOf(EXPORT_FILE, "prefs_before_reset.json")
            .map { File(context.filesDir, it) }
            .firstOrNull { it.length() > 0 }
        if (source == null) {
            // A marker with nothing behind it means an update from a build that never exported.
            return SnapshotImport(0, null, warn = marker.exists())
        }
        val entries = runCatching { JSONObject(source.readText()) }
            .onFailure { Log.w(TAG, "import: unreadable snapshot ${source.name}: $it") }
            .getOrNull() ?: return SnapshotImport(0, source.name, warn = true)
        var wrote = 0
        val e = sp.edit()
        for (key in entries.keys()) {
            val entry = entries.optJSONObject(key) ?: continue
            val value = entry.opt("value") ?: continue
            when (value) {
                is Int -> { e.putInt(key, value); wrote++ }
                is Long -> if (entry.optString("type") == "Integer") { e.putInt(key, value.toInt()); wrote++ }
                           else { e.putLong(key, value); wrote++ }
                is Boolean -> { e.putBoolean(key, value); wrote++ }
                is String -> { e.putString(key, value); wrote++ }
                is JSONArray -> {
                    val set = (0 until value.length()).mapTo(mutableSetOf()) { value.getString(it) }
                    e.putStringSet(key, set); wrote++
                }
                else -> Log.w(TAG, "import: $key carries ${value.javaClass.simpleName}, skipped")
            }
        }
        val ok = e.commit()
        commitChecked("importSnapshot", ok)
        if (ok) {
            // Renamed, not deleted: the bytes stay recoverable and the import can never run twice.
            runCatching { source.renameTo(File(context.filesDir, "${source.name}.imported")) }
                .onSuccess { if (!it) Log.w(TAG, "importSnapshot: ${source.name} not renamed; an emptied store would import it again") }
                .onFailure { Log.w(TAG, "importSnapshot: rename threw: $it") }
            Log.i(TAG, "importSnapshot: $wrote settings from ${source.name}")
        }
        return SnapshotImport(if (ok) wrote else 0, source.name, warn = !ok)
    }

    /** Logs a refused commit; a landed one reports to [onWrite] unless its key owes no restart. */
    private fun commitChecked(key: String, ok: Boolean) {
        if (!ok) Log.w(TAG, "commit FAILED for $key: the framework service call failed")
        else if (key !in NO_RESTART_KEYS) onWrite?.invoke()
    }

    private fun commitInt(key: String, value: Int) {
        commitChecked(key, sp.edit().putInt(key, value).commit())
        Log.i(TAG, "commitInt $key = #%08x -> ${if (moduleStoreActive) "framework store" else "private fallback, no hook reads it"}".format(value))
    }

    private fun commitLong(key: String, value: Long) {
        commitChecked(key, sp.edit().putLong(key, value).commit())
    }

    private fun commitString(key: String, value: String) {
        commitChecked(key, sp.edit().putString(key, value).commit())
    }

    private fun commitBoolean(key: String, value: Boolean) {
        commitChecked(key, sp.edit().putBoolean(key, value).commit())
        Log.i(TAG, "commitBoolean $key = $value")
    }

    /** One commit for the pack and the retired flag, so choosing Default cannot leave the flag standing for iOS. */
    private fun commitIconPack(value: String) {
        val id = value.trim()
        commitChecked(
            KEY_ICON_PACK,
            sp.edit().apply {
                if (id.isEmpty()) remove(KEY_ICON_PACK) else putString(KEY_ICON_PACK, id)
                remove(KEY_IOS_ICON_PACK)
            }.commit(),
        )
        Log.i(TAG, "commitIconPack ${id.ifEmpty { "default" }}")
    }

    private fun commitStringOrRemove(key: String, value: String?) {
        commitChecked(
            key,
            sp.edit().apply {
                if (value == null) remove(key) else putString(key, value)
            }.commit(),
        )
        Log.i(TAG, "commitStringOrRemove $key = ${if (key in QUIET_KEYS) "${value?.length ?: 0} chars" else value}")
    }



    companion object {
        private const val TAG = "WaThemer.Prefs"

        /** Raised by commitChecked for each landed write outside [NO_RESTART_KEYS]; the settings app uses it to know a restart is owed. */
        var onWrite: (() -> Unit)? = null

        /** Writes here owe WhatsApp no restart: this app alone reads them, the hook reads them as a chat, a photo viewer or a notification opens or as WhatsApp comes back, or the pack or emoji choice's own write raises it. */
        val NO_RESTART_KEYS = setOf(
            KEY_HOME_ICON, KEY_HOME_ICON_COLOUR, KEY_HOME_ICON_LOGO, KEY_HOME_ICON_APPLIED,
            KEY_UPDATE_AUTO_CHECK, KEY_UPDATE_LAST_CHECK, KEY_UPDATE_VERSION, KEY_UPDATE_NOTES, KEY_UPDATE_URL,
            KEY_UPDATE_ASSET, KEY_UPDATE_SIZE, KEY_RECENTS, KEY_CHAT_WALLPAPERS, KEY_CHAT_WALLPAPER_SEQ,
            KEY_CHAT_THEMES, KEY_CHAT_THEME_SEQ, KEY_ICON_PACKS, KEY_ICON_PACK_SEQ,
            KEY_EMOJI_SETS, KEY_EMOJI_SET_SEQ, KEY_EMOJI_SIZE,
            KEY_PHOTO_VIEWER_BACKDROP,
            KEY_WALLPAPER_HOME_ONLY,
            KEY_CHAT_SCREEN_WALLPAPER,
            KEY_NOTIF_ICON, KEY_NOTIF_ICON_MASK,
        )

        const val FILE = "com.wathemer.app_prefs"

        /** The standing snapshot in filesDir, rewritten on every launch and stop; an empty store imports it once and renames it. */
        const val EXPORT_FILE = "prefs_export.json"

        const val KEY_CHATLIST_DIVIDER = "chatlist_divider"
        const val KEY_EFFECT_SNOW = "effect_snow"
        const val KEY_MESSAGE_EFFECTS = "message_effects"
        const val KEY_MESSAGE_EFFECTS_EVERY_TIME = "message_effects_every_time"
        const val KEY_PHOTO_VIEWER_BACKDROP = "photo_viewer_backdrop"
        const val KEY_BAR_PLATES = "bar_plates"

        // Reactions to a new message. Kept on this phone: they cost frames, so a theme never switches them on.
        const val KEY_REACT_WALLPAPER = "react_wallpaper"
        const val KEY_REACT_BUBBLE_GLINT = "react_bubble_glint"
        const val KEY_REACT_COMPOSER_GLINT = "react_composer_glint"
        const val KEY_REACT_CHATS_LIST = "react_chats_list"
        const val KEY_REACT_GROUPS = "react_groups"
        const val KEY_REACT_RATE = "react_rate"

        const val REACT_OFF = "off"

        /** The wallpaper reactions in the order the settings page lists them, Off first. */
        val REACT_WALLPAPER_IDS: List<String> = listOf(REACT_OFF, "ripple", "heat", "wobble", "breath", "nudge")

        const val REACT_EVERY_MESSAGE = "every"
        const val REACT_EVERY_15S = "15s"

        const val KEY_WAE_COMPAT = "waenhancer_compat"

        const val KEY_PRIMARY = "primary_color"
        const val KEY_BACKGROUND = "background_color"
        const val KEY_TEXT = "text_color"
        const val KEY_RECENTS = "recent_colors"

        // Global unread tokens: the chat list badges, and the nav badge under glass.
        const val KEY_UNREAD_ACCENT = "unread_accent"
        const val KEY_UNREAD_COUNT_TEXT = "unread_count_text"

        // Per-element override keys, 0 = use global. Verify new ids against a runtime UI dump, not layout names.

        // Chat list
        const val OVR_CHATLIST_BG = "override_chatlist_bg"
        const val OVR_ROW_NAME = "override_row_name"
        const val OVR_ROW_PREVIEW = "override_row_preview"
        const val OVR_ROW_TIMESTAMP = "override_row_timestamp"

        // Search bar (chat list header pill)
        const val OVR_SEARCH_BAR_BG = "override_search_bar_bg"       // my_search_bar outer
        const val OVR_SEARCH_INNER_BG = "override_search_bar_inner_bg" // search_bar_inner_layout
        const val OVR_SEARCH_ICON = "override_search_icon"            // WDSIcon magnifier
        const val OVR_SEARCH_TEXT = "override_search_text"            // "Ask Meta AI or Search" text + hint

        // Tab bar (bottom nav)
        const val OVR_NAVBAR_BG = "override_navbar_bg"
        const val OVR_NAVBAR_DIVIDER = "override_navbar_divider"
        const val OVR_TAB_ACTIVE_PILL = "override_tab_active_pill"
        const val OVR_TAB_ICON = "override_tab_icon"
        const val OVR_TAB_ACTIVE_LABEL = "override_tab_active_label"
        const val OVR_TAB_INACTIVE_LABEL = "override_tab_inactive_label"
        // The icon pack. Structural, not a colour override, so it survives preset switches.
        const val KEY_ICON_PACK = "icon_pack"

        // Imported icon packs. They belong to one phone and join no theme set.
        const val KEY_ICON_PACKS = "icon_packs"
        const val KEY_ICON_PACK_SEQ = "icon_pack_seq"

        // The emoji set. The choice owes a restart, the list, its counter and the size do not, and a theme carries none of them.
        const val KEY_EMOJI_SET = "emoji_set"
        const val KEY_EMOJI_SETS = "emoji_sets"
        const val KEY_EMOJI_SET_SEQ = "emoji_set_seq"
        const val KEY_EMOJI_SIZE = "emoji_size"

        // The two icon size choices. Personal like the tab order, so no theme carries them.
        const val KEY_ICON_SIZE_TAB = "icon_size_tab"
        const val KEY_ICON_SIZE_APP = "icon_size_app"

        // The notification icon and its picture. Personal like the sizes, and the hook reads them as each notification is built.
        const val KEY_NOTIF_ICON = "notif_icon"
        const val KEY_NOTIF_ICON_MASK = "notif_icon_mask"

        /** The retired on and off flag for the old iOS pack, still read so an older store keeps its look. */
        const val KEY_IOS_ICON_PACK = "ios_icon_pack"

        // Global font swap. Structural: excluded from ALL_COLOR_OVERRIDE_KEYS so it survives presets.
        const val KEY_CUSTOM_FONT = "custom_font"
        const val KEY_FONT_MAP_MONOSPACE = "font_map_monospace"
        const val KEY_FONT_USER_FILE = "font_user_file"
        const val KEY_FONT_USER_NAME = "font_user_name"
        const val KEY_FONT_USER_STAMP = "font_user_stamp"
        const val KEY_FONT_USER_LIBRARY = "font_user_library"
        const val KEY_FONT_USER_SEQ = "font_user_seq"

        // Status bar. The names say "system_bars" on purpose: they are on-disk pref names, never rename them.
        const val KEY_SYSTEM_BARS_ENABLED = "system_bars_enabled"
        const val KEY_SYSTEM_BAR_AUTO_ICONS = "system_bar_auto_icons"
        const val OVR_STATUS_BAR_BG = "override_status_bar_bg"

        // Header (toolbar)
        const val OVR_TOOLBAR_BG = "override_toolbar_bg"
        const val OVR_TOOLBAR_ICONS = "override_toolbar_icons"
        const val OVR_WHATSAPP_LOGO = "override_whatsapp_logo"

        // FAB + Meta AI mini-fab. Do not add a mini_fab_icon key: tinting that icon never works.
        const val OVR_FAB_BG = "override_fab_bg"
        const val OVR_FAB_ICON = "override_fab_icon"
        const val OVR_MINI_FAB_BG = "override_mini_fab_bg"
        const val OVR_MINI_FAB_LABEL = "override_mini_fab_label"

        // Chat bubbles: bg + text + timestamp, per side.
        const val BUBBLE_LEFT_BG    = "bubble_left"        // incoming bubble bg
        const val BUBBLE_RIGHT_BG   = "bubble_right"       // outgoing bubble bg
        const val BUBBLE_LEFT_TEXT  = "bubble_left_text"   // incoming message text
        const val BUBBLE_RIGHT_TEXT = "bubble_right_text"  // outgoing message text
        const val BUBBLE_LEFT_DATE  = "bubble_left_date"   // incoming timestamp
        const val BUBBLE_RIGHT_DATE = "bubble_right_date"  // outgoing timestamp

        // Bubble shapes: 0 = stock, else a 1-based index into BubbleStyles.ALL. Do not restate the range; the registry owns it.
        const val BUBBLE_STYLE_INCOMING = "bubble_style_incoming"
        const val BUBBLE_STYLE_OUTGOING = "bubble_style_outgoing"

        // Receipt ticks: 0 = stock, else a 1-based index into TickStyles. Colour art, so the tick colour tokens stand down.
        const val TICK_STYLE = "tick_style"

        /** The 1-based index mbwa_4 occupied before it was removed. See [migrateRemovedBubbleStyle4]. */
        private const val REMOVED_BUBBLE_STYLE_INDEX = 4
        private const val KEY_MIGRATED_BUBBLE_STYLE_4 = "migrated_bubble_style_4"

        // Compose/input bar tokens. One shared side-icon tint on purpose: WA itself uses a single attr for them all.
        const val COMPOSE_BAR_BG      = "compose_bar_bg"
        const val COMPOSE_ENTRY_TEXT  = "compose_entry_text"
        const val COMPOSE_SEND_BG     = "compose_send_bg"   // send/mic FAB background
        const val COMPOSE_SEND_ICON   = "compose_send_icon" // mic->send icon swap (voice_note_btn + send)
        const val COMPOSE_ICON_TINT   = "compose_icon_tint" // emoji/attach/camera/payment (side icons only)

        // Emoji and sticker tray, non-glass only: the panel, its tab bar, its icons.
        const val TRAY_BG         = "tray_bg"
        const val TRAY_HEADER_BG  = "tray_header_bg"
        const val TRAY_ICON_TINT  = "tray_icon_tint"

        // Quote/reply tokens. QUOTE_BG_COLOR != 0 also arms the quoted_message_frame NinePatch leak kill.
        const val QUOTE_BAR_COLOR       = "quote_bar_color"
        const val QUOTE_BG_COLOR        = "quote_bg_color"
        const val QUOTE_TEXT_COLOR      = "quote_text_color"
        // Misc: the Ticks page takes the two tick colours, the Misc page the other three.
        const val TICK_SEEN_COLOR       = "tick_seen_color"       // the blue double tick of a read message
        const val TICK_UNSEEN_COLOR     = "tick_unseen_color"     // the grey single tick of sent and double tick of delivered
        const val FORWARDED_LABEL_COLOR = "forwarded_label_color" // conversation_row_top_text_attribute
        const val MEDIA_CAPTION_COLOR   = "media_caption_color"   // caption (image/video bubbles)
        const val LINK_COLOR            = "link_color"            // clickable links, via the span base's updateDrawState hook

        // Conversation header title + subtitle; both ids recur on other screens, which take the colours too.
        const val CHAT_HEADER_TITLE    = "chat_header_title"    // conversation_contact_name (TextEmojiLabel)
        const val CHAT_HEADER_SUBTITLE = "chat_header_subtitle" // conversation_contact_status (TextEmojiLabel)

        // CHAT_TOOLBAR_* for pages named *Conversation*; OVR_TOOLBAR_* for pages named *HomeActivity* and ContactInfo, and its icons for the drilled-in pages.
        const val CHAT_TOOLBAR_BG    = "chat_toolbar_bg"
        const val CHAT_TOOLBAR_ICONS = "chat_toolbar_icons"

        // Long-press selection toolbar; the same action_mode_bar id serves Home and Conversation.
        const val OVR_ACTION_MODE_BG           = "override_action_mode_bg"           // action_mode_bar (ActionBarContextView) bg
        const val OVR_ACTION_MODE_ICONS        = "override_action_mode_icons"        // close X + ActionMenuItemView icons
        const val OVR_ACTION_MODE_TITLE        = "override_action_mode_title"        // action_bar_title (the selection count)
        const val OVR_ACTION_MODE_CLOSE_RIPPLE = "override_action_mode_close_ripple" // close button's check-state ripple (WA green by default)

        // ── Wallpaper ─────────────────────────────────
        // Asset lives at /sdcard/Download/WaThemer/wallpaper.png; the MediaScanner scan after save is mandatory for A13+ cross-UID resolution.
        const val KEY_WALLPAPER_ENABLED = "wallpaper_enabled"
        const val KEY_WALLPAPER_PATH    = "wallpaper_path"
        const val KEY_WALLPAPER_DIM     = "wallpaper_dim"
        const val KEY_WALLPAPER_BLUR    = "wallpaper_blur"
        const val KEY_WALLPAPER_HOME_ONLY = "wallpaper_home_only"

        // Liquid Glass
        const val KEY_GLASS_ENABLED  = "glass_enabled"
        const val KEY_GLASS_BLUR     = "glass_blur"
        const val KEY_GLASS_TINT     = "glass_tint"
        const val KEY_GLASS_DISPLACE = "glass_displace"
        const val KEY_GLASS_BEVEL    = "glass_bevel"
        const val KEY_GLASS_RADIUS   = "glass_radius"
        const val KEY_GLASS_GAMMA    = "glass_gamma"
        const val KEY_GLASS_SATURATION = "glass_saturation"
        const val KEY_GLASS_RIM      = "glass_rim"
        const val KEY_GLASS_RIM_WIDTH = "glass_rim_width"
        const val KEY_GLASS_RIM_ANGLE = "glass_rim_angle"
        const val KEY_GLASS_BUBBLE_MERGE = "glass_bubble_merge"
        const val KEY_GLASS_HUED_TINT = "glass_hued_tint"
        const val KEY_GLASS_LINEAR_COPY = "glass_linear_copy"
        const val KEY_GLASS_EDGE_SHADOW = "glass_edge_shadow"
        const val KEY_GLASS_GLOW = "glass_glow"
        const val KEY_GLASS_BRIGHT_CAP = "glass_bright_cap"
        const val KEY_GLASS_EDGE_CLARITY = "glass_edge_clarity"
        const val KEY_GLASS_LIVE_CLARITY = "glass_live_clarity"
        const val KEY_GLASS_NAV_DROPLET = "glass_nav_droplet"
        const val KEY_GLASS_TAB_CARDS = "glass_tab_cards"
        const val KEY_GLASS_IMMERSIVE_NAV = "glass_immersive_nav"
        const val KEY_GLASS_IOS_STYLE = "glass_ios_style"
        const val KEY_GLASS_TAB_ORDER = "glass_tab_order"
        const val KEY_GLASS_YOU_TAB = "glass_you_tab"
        const val KEY_GLASS_ASSEMBLE = "glass_assemble"
        const val KEY_GLASS_ONE_BLUR = "glass_one_blur"
        const val KEY_GLASS_SMALL_OPTICS = "glass_small_optics"
        const val KEY_GLASS_POPUP_MORPH = "glass_popup_morph"
        const val KEY_GLASS_ROW_OPTICS = "glass_row_optics"
        const val KEY_GLASS_SHAPED_BUBBLES = "glass_shaped_bubbles"
        const val KEY_GLASS_BUBBLES = "glass_bubbles"
        const val KEY_GLASS_STILL_SKIPS_SCROLL = "glass_still_skips_scroll"
        const val KEY_GLASS_MEDIA_VIEWER = "glass_media_viewer"
        const val KEY_GLASS_BUBBLE_TINT = "glass_bubble_tint"

        // ── Updates ───────────────────────────────────
        // Settings-app only; the hook never reads these and a theme file can never write them.
        const val KEY_UPDATE_AUTO_CHECK = "update_auto_check"
        const val KEY_UPDATE_LAST_CHECK = "update_last_check"
        const val KEY_UPDATE_VERSION    = "update_version"
        const val KEY_UPDATE_NOTES      = "update_notes"
        const val KEY_UPDATE_URL        = "update_url"
        const val KEY_UPDATE_ASSET      = "update_asset"
        const val KEY_UPDATE_SIZE       = "update_size"

        // The home screen icon. Only this app reads these, a theme never carries them, and Reset to stock leaves them.
        const val KEY_HOME_ICON         = "home_icon"
        const val KEY_HOME_ICON_COLOUR  = "home_icon_colour"
        const val KEY_HOME_ICON_LOGO    = "home_icon_logo"
        const val KEY_HOME_ICON_APPLIED = "home_icon_applied"

        // Per-chat wallpapers. A jid is a fact about one phone, so neither key joins a theme set.
        const val KEY_CHAT_WALLPAPERS    = "chat_wallpapers"
        const val KEY_CHAT_WALLPAPER_SEQ = "chat_wallpaper_seq"

        // The chat screen wallpaper. Its file lives on this phone beside the chats' pictures, so it joins no theme set either.
        const val KEY_CHAT_SCREEN_WALLPAPER = "chat_screen_wallpaper"

        // Per-chat themes. Like the wallpapers they belong to one phone and join no theme set.
        const val KEY_CHAT_THEMES_ENABLED = "chat_themes_enabled"
        const val KEY_CHAT_THEMES         = "chat_themes"
        const val KEY_CHAT_THEME_SEQ      = "chat_theme_seq"

        /** Lists of chats, the chat screen wallpaper, imported packs and emoji sets: their length is logged, never their text. */
        private val QUIET_KEYS = setOf(KEY_CHAT_WALLPAPERS, KEY_CHAT_SCREEN_WALLPAPER, KEY_CHAT_THEMES, KEY_ICON_PACKS, KEY_EMOJI_SETS)

        /** Every colour override key; [applyPresetFull] clears these and the gradient keys. Every new colour key must be added here; structural keys stay out so presets keep them. */
        val ALL_COLOR_OVERRIDE_KEYS: List<String> = listOf(
            // Chat list
            OVR_CHATLIST_BG, OVR_ROW_NAME, OVR_ROW_PREVIEW, OVR_ROW_TIMESTAMP,
            // Search bar
            OVR_SEARCH_BAR_BG, OVR_SEARCH_INNER_BG, OVR_SEARCH_ICON, OVR_SEARCH_TEXT,
            // Tab bar
            OVR_NAVBAR_BG, OVR_NAVBAR_DIVIDER, OVR_TAB_ACTIVE_PILL, OVR_TAB_ICON,
            OVR_TAB_ACTIVE_LABEL, OVR_TAB_INACTIVE_LABEL,
            // Header (home toolbar)
            OVR_TOOLBAR_BG, OVR_TOOLBAR_ICONS, OVR_WHATSAPP_LOGO,
            // FAB + mini-fab
            OVR_FAB_BG, OVR_FAB_ICON, OVR_MINI_FAB_BG, OVR_MINI_FAB_LABEL,
            // Bubbles (colours only, shape excluded by design)
            BUBBLE_LEFT_BG, BUBBLE_RIGHT_BG, BUBBLE_LEFT_TEXT, BUBBLE_RIGHT_TEXT,
            BUBBLE_LEFT_DATE, BUBBLE_RIGHT_DATE,
            // Compose / input bar, and the emoji tray
            COMPOSE_BAR_BG, COMPOSE_ENTRY_TEXT,
            COMPOSE_SEND_BG, COMPOSE_SEND_ICON, COMPOSE_ICON_TINT,
            TRAY_BG, TRAY_HEADER_BG, TRAY_ICON_TINT,
            // Chat header + chat toolbar
            CHAT_HEADER_TITLE, CHAT_HEADER_SUBTITLE, CHAT_TOOLBAR_BG, CHAT_TOOLBAR_ICONS,
            // Selection / action mode
            OVR_ACTION_MODE_BG, OVR_ACTION_MODE_ICONS, OVR_ACTION_MODE_TITLE,
            OVR_ACTION_MODE_CLOSE_RIPPLE,
            // Quote / reply
            QUOTE_BAR_COLOR, QUOTE_BG_COLOR, QUOTE_TEXT_COLOR,
            // Misc
            TICK_SEEN_COLOR, TICK_UNSEEN_COLOR, FORWARDED_LABEL_COLOR,
            MEDIA_CAPTION_COLOR, LINK_COLOR,
            // System bars (colours only, enabled / AUTO_ICONS toggles excluded by design)
            OVR_STATUS_BAR_BG,
        )

        /** The colour keys a theme file carries. Derived from the override list, so a new colour key joins it by itself. */
        val THEME_COLOR_KEYS: List<String> =
            listOf(KEY_PRIMARY, KEY_BACKGROUND, KEY_TEXT, KEY_UNREAD_ACCENT, KEY_UNREAD_COUNT_TEXT) +
                ALL_COLOR_OVERRIDE_KEYS

        /** The on/off keys of a theme file's flags section; the glass switch travels in the glass section, and anything true of one device stays out. */
        val THEME_FLAG_KEYS: List<String> = listOf(
            KEY_CHATLIST_DIVIDER, KEY_EFFECT_SNOW,
            KEY_SYSTEM_BARS_ENABLED, KEY_SYSTEM_BAR_AUTO_ICONS, KEY_FONT_MAP_MONOSPACE,
        )

        /** The glass tuning keys, switches and sliders alike; the writable set takes them from this list. */
        val THEME_GLASS_KEYS: List<String> = listOf(
            KEY_GLASS_BLUR, KEY_GLASS_TINT, KEY_GLASS_DISPLACE, KEY_GLASS_BEVEL, KEY_GLASS_RADIUS,
            KEY_GLASS_GAMMA, KEY_GLASS_RIM, KEY_GLASS_RIM_WIDTH, KEY_GLASS_RIM_ANGLE,
            KEY_GLASS_BUBBLE_MERGE, KEY_GLASS_SATURATION,
            KEY_GLASS_HUED_TINT, KEY_GLASS_LINEAR_COPY, KEY_GLASS_EDGE_SHADOW, KEY_GLASS_GLOW, KEY_GLASS_BRIGHT_CAP, KEY_GLASS_EDGE_CLARITY,
            KEY_GLASS_LIVE_CLARITY, KEY_GLASS_NAV_DROPLET, KEY_GLASS_IMMERSIVE_NAV, KEY_GLASS_IOS_STYLE, KEY_GLASS_ASSEMBLE,
            KEY_GLASS_ONE_BLUR, KEY_GLASS_SMALL_OPTICS, KEY_GLASS_POPUP_MORPH, KEY_GLASS_ROW_OPTICS,
            KEY_GLASS_SHAPED_BUBBLES, KEY_GLASS_STILL_SKIPS_SCROLL, KEY_GLASS_MEDIA_VIEWER, KEY_GLASS_BUBBLES,
            KEY_GLASS_BUBBLE_TINT, KEY_GLASS_TAB_CARDS,
        )

        /** The glass controls New Glass Style ignores: its pages grey them out and WhatsApp takes their shipped values. */
        val NEW_STYLE_IGNORED: Set<String> = setOf(
            KEY_GLASS_TINT, KEY_GLASS_HUED_TINT, KEY_GLASS_BRIGHT_CAP, KEY_GLASS_SATURATION, KEY_GLASS_GAMMA, KEY_GLASS_GLOW,
            KEY_GLASS_DISPLACE, KEY_GLASS_EDGE_CLARITY, KEY_GLASS_LIVE_CLARITY, KEY_GLASS_RIM, KEY_GLASS_RIM_WIDTH,
            KEY_GLASS_RIM_ANGLE, KEY_GLASS_BEVEL, KEY_GLASS_EDGE_SHADOW, KEY_GLASS_ROW_OPTICS, KEY_GLASS_SMALL_OPTICS,
        )

        /** Every key an imported theme may touch. A key missing here is unreachable from a theme file, which is the whole guarantee. */
        val THEME_WRITABLE_KEYS: Set<String> = (
            THEME_COLOR_KEYS + THEME_FLAG_KEYS + listOf(
                BUBBLE_STYLE_INCOMING, BUBBLE_STYLE_OUTGOING, TICK_STYLE,
                // A theme sets or clears the pack and clears the retired flag; it never writes the library.
                KEY_ICON_PACK, KEY_IOS_ICON_PACK,
                KEY_WALLPAPER_ENABLED, KEY_WALLPAPER_PATH, KEY_WALLPAPER_DIM, KEY_WALLPAPER_BLUR,
                KEY_CUSTOM_FONT, KEY_FONT_USER_FILE, KEY_FONT_USER_NAME, KEY_FONT_USER_STAMP,
                // Carried in the glass section; a theme with no live wallpaper writes it off.
                KEY_GLASS_ENABLED,
            ) + THEME_GLASS_KEYS +
                // The gradient keys are no colours, so no colour list holds them and only this set lets a theme write them.
                FillGradient.KEYS
            ).toSet()

        /** WA's own dark-mode colours, mostly UI display fallbacks. Not settings-only: SystemBars and WallpaperImage read them hook-side, so grep before repurposing. */
        const val DEFAULT_PRIMARY = 0xFF00A884.toInt()      // WA standard tint (teal-green)
        const val DEFAULT_BACKGROUND = 0xFF0B141A.toInt()   // WA dark surface
        const val DEFAULT_TEXT = 0xFFE9EDEF.toInt()         // WA primary text

        const val MAX_RECENTS = 12

        /** A picked fully transparent override, kept apart from 0, which means not overridden; alpha 0 draws nothing either way. */
        const val INVISIBLE_OVERRIDE = 0x00000001

        /** The edits a theme write makes: refused keys dropped, a key both cleared and written left to the write. */
        internal fun themeEdits(clear: Collection<String>, values: Map<String, Any>): Pair<List<String>, Map<String, Any>> {
            val rejected = (clear + values.keys).filterNot { it in THEME_WRITABLE_KEYS }
            if (rejected.isNotEmpty()) Log.w(TAG, "applyThemeWrite: refused ${rejected.size} key(s) outside the theme set: $rejected")
            // Skip a key that is also being written, so the outcome cannot depend on editor ordering.
            val removes = clear.filter { it in THEME_WRITABLE_KEYS && it !in values }
            val puts = LinkedHashMap<String, Any>()
            for ((k, v) in values) {
                if (k !in THEME_WRITABLE_KEYS) continue
                when (v) {
                    is Int, is Boolean, is String -> puts[k] = v
                    // Dropping an unexpected type beats writing a wrong one under a key a hook reads.
                    else -> Log.w(TAG, "applyThemeWrite: $k carries ${v.javaClass.simpleName}, not a pref type")
                }
            }
            return removes to puts
        }

        /** Where the picker opens for an override: the global when unset, and 00000000 for [INVISIBLE_OVERRIDE]. */
        fun pickerStart(value: Int, fallback: Int): Int = when (value) {
            0 -> fallback
            INVISIBLE_OVERRIDE -> 0
            else -> value
        }

        /** [remote] is the framework's store; null means no framework answered and writes land where no hook reads. */
        fun open(context: Context, remote: SharedPreferences?): Prefs {
            if (remote == null) {
                Log.w(TAG, "framework store unavailable; falling back to MODE_PRIVATE")
                return Prefs(context.getSharedPreferences(FILE, Context.MODE_PRIVATE), context, moduleStoreActive = false)
            }
            return Prefs(remote, context, moduleStoreActive = true)
        }
    }
}

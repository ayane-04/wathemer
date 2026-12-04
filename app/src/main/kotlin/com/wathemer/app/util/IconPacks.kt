// Icon packs: the slots a pack may fill, how a stored choice reads, and the list of imported packs.
package com.wathemer.app.util

import org.json.JSONArray
import org.json.JSONObject

object IconPacks {

    /** The stored choice for WhatsApp's own icons. */
    const val DEFAULT = ""

    /** What the retired on and off flag reads as when it is on. */
    const val LEGACY_FLAG_PACK = "cleanline"

    /** Ids of retired packs and what each reads as; the empty text is Default. */
    private val RETIRED: Map<String, String> = mapOf("ios" to LEGACY_FLAG_PACK, "pirate" to DEFAULT)

    /** The canonical form of a stored or carried id: a retired id becomes the pack that replaced it, anything else is kept as it is. */
    fun canonical(id: String?): String {
        val s = id?.trim().orEmpty()
        return RETIRED[s] ?: s
    }

    /** An id no imported pack may take: a retired one, since a stored copy of it reads as its successor. */
    fun reserved(id: String?): Boolean = id in RETIRED

    /** The tab slots; each may carry a selected picture beside the idle one. */
    val TAB_SLOTS: List<String> = listOf("nav_updates", "nav_calls", "nav_comm", "nav_chats", "nav_you")

    /** The tab slots and the main-screen icons; a pack decodes these ahead, any other slot when it is first asked for. */
    val SHIPPED: List<String> = TAB_SLOTS + listOf(
        "camera", "search", "menu", "rupee", "compose", "back", "videocall", "call", "attach", "emoji", "emoji_sticker",
        "mic", "send", "keyboard", "message", "clear", "mute", "mute_chat", "pin", "reply", "forward", "delete", "qr", "download",
    )

    // ── Coverage slots (generated from the icon inventory; the art for them is drawn separately) ──
    /** Slots for the icons WhatsApp shows through the rest of the app; a pack that lacks one leaves WhatsApp's glyph. */
    val COVERAGE: List<String> = listOf(
        "accessibility", "accounts_center", "ad_group", "add", "add_circle", "add_to_home_screen", "add_to_photos", "ai_chat",
        "ai_content_label", "ai_face", "ai_memory", "ai_sparkle", "airplane", "album", "align_justify", "archive",
        "arrow_circle_up", "arrow_down", "arrow_down_right", "arrow_hook_right", "arrow_right", "arrow_up", "arrow_up_right",
        "article", "assignment", "at_sign", "atom", "audio_wave", "avatar", "background_replace", "backspace", "bank",
        "banknote", "bar_chart", "barcode", "beach_umbrella", "bell", "bell_clock", "bell_clock_off", "bells_stacked",
        "birthday_cake", "block", "bluetooth", "blur", "boat", "bolt", "bolt_circle", "book_open", "bookmark", "bookmark_off",
        "briefcase", "brightness", "brightness_high", "brightness_low", "broadcast", "brush", "brush_ai", "bug", "building",
        "bundle_chats", "calendar", "calendar_add", "calendar_search", "call_add", "call_dropdown", "call_end", "call_incoming",
        "call_link", "call_log", "call_made", "call_missed", "call_outgoing", "call_received", "camera_add", "camera_dual",
        "camera_flip", "camera_reply", "camera_stack", "cancel_circle", "captions_off", "car", "caret_down", "caret_right",
        "caret_up", "carousel", "cart_add", "catalog", "category", "celebration", "cell_tower", "channel_add", "channels",
        "chat_double", "chat_help", "chat_lock", "chat_unlock", "check", "check_box", "check_circle", "check_circle_dashed",
        "check_circle_multi", "check_square", "checkbox", "checkbox_indeterminate", "checklist", "chevron_circle_double_right",
        "chevron_circle_down", "chevron_circle_right", "chevron_down", "chevron_left", "chevron_right", "chevron_up",
        "circle_dot", "circle_outline", "clock", "clock_sparkle", "close", "closed_caption", "cloud", "cloud_download",
        "cloud_off", "cloud_upload", "code", "collection", "colorize", "comedy_mask", "comma", "community", "community_add",
        "compass", "connections", "contacts", "copy", "countdown_timer", "coupon", "credit_card", "credit_card_add",
        "credit_card_error", "crop_16_9", "crop_9_16", "crop_rotate", "crop_shape_circle", "crop_shape_heart",
        "crop_shape_square", "crop_shape_star", "currency_aed", "currency_egp", "currency_hkd", "currency_idr", "currency_real",
        "currency_try", "currency_twd", "current_location", "custom_list", "cut", "cutout", "dangerous", "dashboard",
        "data_sharing", "data_usage", "delete_sweep", "delivery_truck", "deselect_all", "devices", "dialpad", "diamond",
        "dictation", "digits", "disappearing_timer", "document", "document_add", "document_audio", "document_scanner", "dollar",
        "doodle_pattern", "doodle_pattern_off", "dot", "double_check", "double_chevron_down", "download_circle", "download_done",
        "drag_handle", "dumbbell", "edit", "edit_circle", "edit_lines", "edit_note", "email", "emoji_sparkle", "eraser", "error",
        "event", "exclamation", "exit", "expand_all", "explicit_badge", "eye", "eye_off", "face_laughing", "face_sad",
        "face_surprised", "fast_forward", "fastfood", "filter", "filter_list", "fingerprint", "flag", "flash_auto", "flash_off",
        "flask", "flower", "folder", "folder_move", "folder_shared", "food_beverage", "format_bold", "format_italic",
        "format_strikethrough", "forward_10s", "fullscreen", "fullscreen_exit", "fx_bulge", "fx_chromatic", "fx_cool_fade",
        "fx_cool_grain", "fx_dream", "fx_dual", "fx_fade", "fx_fisheye", "fx_flip", "fx_glitch", "fx_goof", "fx_grain",
        "fx_kaleidoscope", "fx_mirror", "fx_nervous", "fx_original", "fx_pixel", "fx_prism", "fx_retro", "fx_soft_blur",
        "fx_soft_pixel", "fx_tears", "fx_tunnel", "fx_vhs", "game_controller", "gavel", "gif", "gif_edit", "gift", "glasses",
        "globe", "globe_search", "grid", "grid_add", "grid_lines", "group", "group_add", "group_circles", "group_pending",
        "groups", "hamburger", "hand_heart", "hand_raised", "hand_raised_off", "hand_stop", "handyman", "hanger", "hash", "hd",
        "hd_check", "hd_failed", "hd_label", "headphones", "headset", "heart", "heart_off", "heart_pulse", "help_circle",
        "history", "history_error", "hologram", "home_work", "hospital", "hotel", "hourglass", "id_card", "image", "image_add",
        "image_ai", "image_broken", "image_frame", "image_remove", "inbox", "inbox_separated", "info_circle", "info_i", "key",
        "label", "label_off", "laptop", "layout_grid_2x2", "layout_grid_2x3", "layout_horizontal", "layout_one_over_two",
        "layout_three_stacked", "layout_two_one_two", "layout_two_stacked", "layout_vertical", "layouts", "leaderboard",
        "light_mode", "lightbulb", "lightbulb_sparkle", "line_chart", "link", "link_off", "list_bullets", "list_check",
        "list_numbered", "live_location", "live_wallpaper", "location_person", "location_pin", "location_pin_star", "login",
        "low_light_off", "magic_wand", "mail", "mail_open", "mail_send", "map", "mark_chat_unread", "media_folder",
        "media_quality", "megaphone", "megaphone_off", "menu_open", "message_unsupported", "message_waiting", "minimize",
        "minus", "money_off", "moon", "more_horizontal", "motion_photo", "motion_photo_error", "motion_photo_pause",
        "motorcycle", "music_note", "music_only", "music_shape_cassette", "music_shape_lyrics", "music_shape_polaroids",
        "music_shape_vinyl", "my_location", "nature", "near_me", "near_me_off", "newspaper", "north_west", "notes",
        "open_in_full", "open_in_new", "padlock", "padlock_body", "padlock_check", "padlock_person", "padlock_shackle",
        "padlock_sparkle", "palette", "parental_controls", "party_popper", "passkey", "password", "paste", "pause",
        "pause_circle", "payments", "pencil_ai", "person", "person_add", "person_cancel", "person_check", "person_circle",
        "person_circle_add", "person_circle_off", "person_off", "person_pending", "person_remove", "person_reply",
        "person_search", "person_settings", "person_shield", "person_transfer", "person_warning", "phone_blocked", "phone_check",
        "phone_message", "phone_shake", "phone_waves", "photo_add", "photo_library", "picture_in_picture", "pin_list",
        "pin_meta_one", "pin_off", "pin_star", "pip_exit", "pizza", "play", "play_circle", "play_circle_sparkle", "podcast",
        "poll", "power", "premium", "premium_check", "presets", "price_tag", "progress_ring", "qr_scan", "quality_max",
        "quality_max_failed", "quality_original", "quality_sd", "question_mark", "quick_actions", "quote", "reaction_add",
        "real", "real_estate", "receipt", "receipt_delivered", "receipt_pending", "receipt_sent", "receive_from_mobile",
        "recurring_payment", "reels", "refresh", "remove_circle", "rename", "repeat", "replay", "report_message", "reset",
        "restaurant", "rewind_10s", "robot", "rotate_left", "schedule_send", "school", "screen_share", "search_off",
        "search_sparkle", "select_all", "send_ai", "send_to_mobile", "settings_gear", "shape_circle", "shape_heart",
        "shape_square", "shape_star", "shapes", "share", "shield", "shield_alert", "shield_check", "shield_info", "shield_lock",
        "shield_person", "shield_security", "shopping_bag", "shopping_cart", "side_panel", "sim_card", "slash_command",
        "smartphone", "smiley_bubble", "sms", "sort", "spa", "sparkles", "speaker_view", "sports_soccer", "square_dashed",
        "star", "star_off", "status_add", "status_ring", "sticker_add", "sticker_outline", "sticker_pack", "sticker_pack_add",
        "sticker_reaction_love", "sticker_reaction_sad", "sticker_reaction_wow", "sticker_reply", "sticker_search",
        "sticker_suggestion", "sticky_note", "stop", "stop_circle", "store", "store_search", "suggested_groups", "summarize_ai",
        "swap_horizontal", "symbols", "sync", "table", "template_cards", "template_tool", "text_aa", "text_align_center",
        "text_align_left", "text_align_right", "text_background", "text_search", "text_tool", "third_party_chat", "thumb_down",
        "thumb_up", "thumbs_up_down", "timeline_completed", "timeline_open", "timeline_progress", "toggle", "toolbox",
        "touch_gesture", "tractor", "transfer_ownership", "trash_bin_body", "trash_bin_lid", "trending_up", "triangle_right",
        "trophy", "tune", "unarchive", "unbundle_groups", "undo", "upload", "verified_badge", "verified_badge_add",
        "verified_badge_remove", "video_call_add", "video_library", "video_off", "videocall_dropdown", "videocall_incoming",
        "videocall_missed", "videocall_outgoing", "view_once", "view_once_digit", "view_once_one", "view_once_ring",
        "voice_chat", "voice_chat_dropdown", "voicemail", "volume_off", "volume_up", "wallet", "wallpaper", "warning", "watch",
        "waving_hand", "wifi", "workspaces", "wrong_location",
    )

    /** The coverage slots that exist in two looks, an idle one and an `_on` one. */
    private val COVERAGE_TWINS: List<String> = listOf(
        "add_to_photos", "at_sign", "bolt", "broadcast", "check", "check_circle", "checkbox", "circle_outline", "clock",
        "community", "cutout", "emoji_sticker", "filter", "hd", "heart", "moon", "motion_photo", "mute", "my_location", "pin",
        "power", "quality_max", "repeat", "star", "sticker_outline", "text_background", "third_party_chat", "view_once",
    )

    /** The coverage slots that point one way. */
    private val COVERAGE_DIRECTIONAL: List<String> = listOf(
        "arrow_down_right", "arrow_hook_right", "arrow_right", "arrow_up_right", "backspace", "call_missed", "camera_reply",
        "caret_right", "chat_double", "chevron_circle_double_right", "chevron_circle_right", "chevron_left", "chevron_right",
        "custom_list", "data_sharing", "exit", "fast_forward", "folder_move", "forward_10s", "key", "login", "menu_open",
        "north_west", "open_in_new", "passkey", "person_reply", "person_transfer", "receive_from_mobile", "rewind_10s",
        "schedule_send", "send_ai", "send_to_mobile", "side_panel", "sticker_reply", "sticky_note", "text_align_left",
        "text_align_right", "transfer_ownership", "triangle_right", "unbundle_groups", "undo", "videocall_missed", "volume_off",
    )
    // ── End of generated slots ──

    /** Every slot a pack may fill; one it leaves empty stays WhatsApp's own glyph. */
    val SLOTS: List<String> = SHIPPED + COVERAGE

    /** The slots that may carry an `_on` picture beside the idle one: the tabs and the toggles. */
    val TWIN_SLOTS: List<String> = TAB_SLOTS + COVERAGE_TWINS

    private val SLOT_SET: Set<String> = SLOTS.toHashSet()

    private val TWIN_SET: Set<String> = TWIN_SLOTS.toHashSet()

    fun isSlot(id: String): Boolean = id in SLOT_SET

    fun isTab(slot: String): Boolean = slot in TAB_SLOTS

    fun hasTwin(slot: String): Boolean = slot in TWIN_SET

    /** Slots whose picture points one way, so it mirrors in right-to-left layouts; a twin follows its slot. */
    val DIRECTIONAL: Set<String> = (listOf("back") + COVERAGE_DIRECTIONAL).toHashSet()

    fun isDirectional(key: String): Boolean = key.removeSuffix(SELECTED_SUFFIX) in DIRECTIONAL

    private const val SELECTED_SUFFIX = "_on"

    /** The key a twin slot's `_on` picture lives under. */
    fun selectedOf(slot: String): String = slot + SELECTED_SUFFIX

    /** The slot a key belongs to: the key itself, or for a twin's `_on` picture the slot it sits beside. */
    fun idleOf(key: String): String = key.removeSuffix(SELECTED_SUFFIX)

    /** Ids are lowercase words joined by dashes, the same rule the theme store holds its ids to. */
    val ID = Regex("^[a-z0-9][a-z0-9-]{0,39}$")

    /** The drawable name of a choice's picture in the Icons picker; only Default's ships with the app. */
    fun previewName(pack: String): String = "ip_${pack}_preview"

    /** What the stored pair reads as: the new key wins, the retired on and off flag stands for [LEGACY_FLAG_PACK], nothing is Default. */
    fun choice(stored: String?, legacyFlag: Boolean): String {
        val s = canonical(stored)
        return if (s.isNotEmpty()) s else if (legacyFlag && stored.isNullOrBlank()) LEGACY_FLAG_PACK else DEFAULT
    }

    /** The pack a choice names among the [imported] ids; a missing or removed one reads as Default. */
    fun resolve(choice: String, imported: Collection<String>): String {
        val c = canonical(choice)
        return when {
            c.isEmpty() -> DEFAULT
            c in imported -> c
            else -> DEFAULT
        }
    }

    /** The most packs a phone keeps. */
    const val MAX_IMPORTED = 20

    /** One imported pack: [file] is in the settings app's pack dir, [stamp] is never reused, [version] is the store's, 0 for a pick. */
    data class Imported(val id: String, val name: String, val file: String, val stamp: Int, val version: Int = 0)

    /** The list the settings app stores and the hook reads; anything unreadable is dropped, never repaired. */
    fun parseImported(json: String?): List<Imported> = runCatching {
        val arr = JSONArray(if (json.isNullOrBlank()) "[]" else json)
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val id = o.optString("id")
            val file = o.optString("file")
            val stamp = o.optInt("stamp", 0)
            if (!ID.matches(id) || reserved(id) || file.isBlank() || stamp <= 0) return@mapNotNull null
            Imported(id, o.optString("name").ifBlank { id }, file, stamp, o.optInt("version", 0).coerceAtLeast(0))
        }.distinctBy { it.id }
    }.getOrDefault(emptyList())

    fun serializeImported(list: List<Imported>): String {
        val arr = JSONArray()
        list.forEach { p ->
            val o = JSONObject().put("id", p.id).put("name", p.name).put("file", p.file).put("stamp", p.stamp)
            if (p.version > 0) o.put("version", p.version)
            arr.put(o)
        }
        return arr.toString()
    }
}

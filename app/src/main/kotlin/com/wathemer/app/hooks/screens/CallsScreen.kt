// The Calls and Communities tabs' options: cards per section, the actions shelf, call chips and missed calls; the call log groups answer in ServerSettings.
package com.wathemer.app.hooks.screens

import android.app.Application
import android.content.res.Resources
import android.view.View
import com.wathemer.app.glass.GlassView
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.dispatch.ViewThemeDispatcher
import com.wathemer.app.hooks.glass.IOS_STYLE
import com.wathemer.app.hooks.glass.PageCard
import com.wathemer.app.hooks.glass.glassTint
import com.wathemer.app.hooks.glass.isNight
import com.wathemer.app.hooks.waId
import com.wathemer.app.util.ScreenOptions

/** The ids these options key on, resolved once at start; a 0 stands the part that needs it down. */
internal object CallsIds {
    var callsList = 0
    var callRow = 0
    var contactName = 0
    var voiceCall = 0
    var videoCall = 0
    var e2eeText = 0
    var footerRule = 0
    var clientBanner = 0
    var qpBanner = 0
    var loading = 0
    var subject = 0
    var viewMore = 0
    var creationBanner = 0

    fun resolve(res: Resources, pkg: String) {
        callsList = res.waId("calls_recyclerView", pkg)
        callRow = res.waId("call_row_container", pkg)
        contactName = res.waId("contact_name", pkg)
        voiceCall = res.waId("voice_call", pkg)
        videoCall = res.waId("video_call", pkg)
        e2eeText = res.waId("e2ee_main_text", pkg)
        footerRule = res.waId("list_footer_gray_divider", pkg)
        clientBanner = res.waId("calls_client_banner", pkg)
        qpBanner = res.waId("banner", pkg)
        loading = res.waId("search_loading_state", pkg)
        subject = res.waId("community_subject", pkg)
        viewMore = res.waId("view_more", pkg)
        creationBanner = res.waId("simplified_creation_banner", pkg)
    }
}

internal object CallsScreen {

    private var flatDiscs = false

    private var discHit = false

    fun install(app: Application) {
        if (!ScreenOpts.anyOn(ScreenOptions.Page.Calls) && !ScreenOpts.anyOn(ScreenOptions.Page.Communities)) return
        CallsIds.resolve(app.resources, app.packageName)
        flatDiscs = ScreenOpts.on(ScreenOptions.CALLS_ACTIONS)
        val sections = ScreenOpts.on(ScreenOptions.CALLS_STYLE)
        if (sections) HookLog.arm("screens/calls/sections")
        if (flatDiscs) {
            HookLog.arm("screens/calls/discs")
            // With cards per section the strip is already a tile, so no panel of its own is built.
            if (!sections) HookLog.arm("screens/calls/shelf")
        }
        if (ScreenOpts.on(ScreenOptions.CALLS_MISSED)) {
            if (CallsIds.callRow == 0 || CallsIds.contactName == 0) {
                HookLog.skip("screens/calls/missed", "the call row ids are unresolved")
            } else if (!ScreenOpts.glass && CallsIds.callsList == 0) {
                HookLog.skip("screens/calls/missed", "the Calls list's id is unresolved")
            } else {
                HookLog.arm("screens/calls/missed")
                // Without glass no page card seats the backdrop, so the list does as it attaches.
                if (!ScreenOpts.glass) ViewThemeDispatcher.onId(CallsIds.callsList) { v -> CallsSeat.seatPlain(v) }
            }
        }
        if (ScreenOpts.on(ScreenOptions.COMMUNITIES_STYLE)) {
            if (CallsIds.subject == 0 || CallsIds.viewMore == 0) {
                HookLog.skip("screens/communities/cards", "the community row ids are unresolved")
            } else {
                HookLog.arm("screens/communities/cards")
            }
        }
        if (ScreenOpts.on(ScreenOptions.CALLS_BUTTON)) step("calls/chips") { CallsChips.install() }
    }

    private inline fun step(name: String, block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            HookLog.fail("screens/$name", t)
        }
    }

    /** Called with the card just made for the Calls or Communities page: the options of this area draw from the list's own background. */
    fun seat(card: PageCard, glass: GlassView) = CallsSeat.seat(card, glass)

    /** The fill for a strip disc on a shelf, quieter than a disc on the bare card; null leaves the disc as it is. */
    fun discTint(v: View): Int? {
        if (!flatDiscs) return null
        if (!discHit) {
            discHit = true
            HookLog.hit("screens/calls/discs", "strip discs on the quieter tint")
        }
        if (IOS_STYLE) return if (isNight(v)) FLAT_DISC_DARK else FLAT_DISC_LIGHT
        return glassTint(FLAT_DISC_ALPHA)
    }

    private const val FLAT_DISC_ALPHA = 24

    private const val FLAT_DISC_DARK = 0x14FFFFFF

    private const val FLAT_DISC_LIGHT = 0x0A000000
}

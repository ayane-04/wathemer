// The Chats page's top: the compact title, the Archived pill and the search bar at the bottom.
package com.wathemer.app.hooks.screens

import android.app.Application
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.glass.ChatsPage
import com.wathemer.app.hooks.glass.chatsPages
import com.wathemer.app.hooks.glass.tagKey
import java.lang.ref.WeakReference

/** What one chats page has been given, kept in a tag on the page's host so it goes with the page. */
internal class HeaderState {
    var title: WeakReference<TextView>? = null
    var clearance = 0
    var compactNow = false
    val rows = ArrayList<WeakReference<View>>(2)
    var pill: PillViews? = null
    var fit = 0
    var pending = 0
    var pendingRuns = 0
    var undecidedSince = 0L
    var bottomApplied = false
    var barMargin = 0
    var extra = 0
}

/** The facade the shared glass files call: each seam is one line there and answers "nothing changed" with every option at its default. */
internal object ChatsHeaderScreen {

    private val stateTag = tagKey("wathemer-chats-header")

    /** Options: TITLE, ARCHIVED, SEARCH_POSITION. */
    fun install(app: Application) {
        ChatsTitleRow.arm(app)
        ChatsSearchBottom.arm()
    }

    fun peek(host: View): HeaderState? = host.getTag(stateTag) as? HeaderState

    fun stateOf(host: View): HeaderState = peek(host) ?: HeaderState().also { host.setTag(stateTag, it) }

    /** Called as the page's title is built, before it is added: may restyle [tv] and [lp] in place. */
    fun dressTitle(container: ViewGroup, tv: TextView, lp: LinearLayout.LayoutParams, clearance: Int) {
        if (!ChatsTitleRow.active) return
        try {
            ChatsTitleRow.dress(container, tv, lp, clearance)
        } catch (t: Throwable) {
            HookLog.fail("screens/chatsTitle", t)
        }
    }

    /** Places the Updates, Calls or Communities title; with the Title option at Large it only keeps [large] as the top margin. */
    fun placeTabTitle(tv: TextView, lp: ViewGroup.MarginLayoutParams, large: Int, compactH: Int): Boolean =
        ChatsTitleRow.placeTab(tv, lp, large, compactH)

    /** One pass per global layout, before the list reads its own top; the title row and the search bar fail apart. */
    fun sync() {
        if (!ChatsTitleRow.active && !ChatsSearchBottom.active) return
        try {
            ChatsSearchBottom.begin()
        } catch (t: Throwable) {
            failBar(t)
        }
        for (page in chatsPages.values.toMutableList()) {
            val host = page.host.get() ?: continue
            val st = stateOf(host)
            try {
                ChatsTitleRow.syncPage(host, st)
            } catch (t: Throwable) {
                failRow(t)
            }
            try {
                ChatsSearchBottom.syncPage(page, host, st)
            } catch (t: Throwable) {
                failBar(t)
            }
        }
        try {
            ChatsSearchBottom.end()
        } catch (t: Throwable) {
            failBar(t)
        }
    }

    /** The first throw switches that half off for the process and gives its pages back; the other half carries on. */
    private fun failRow(t: Throwable) {
        HookLog.fail("screens/chatsTitle", t)
        runCatching { ChatsTitleRow.stop() }
    }

    private fun failBar(t: Throwable) {
        HookLog.fail("screens/searchBottom", t)
        runCatching { ChatsSearchBottom.stop() }
    }

    /** Pixels the page's rows and card give up at the bottom for the search bar; 0 unless it sits there. */
    fun bottomExtra(page: ChatsPage): Int {
        if (!ChatsSearchBottom.active) return 0
        val st = peek(page.host.get() ?: return 0) ?: return 0
        return if (st.bottomApplied) st.extra else 0
    }

    /** Pixels the floating buttons sit higher by, tweened as the Chats page comes and goes. */
    fun fabExtra(): Int = ChatsSearchBottom.fabExtra()

    /** How far the home search bar rests from its layout place; the fly-in reads this. */
    fun searchShift(bar: View): Int = ChatsSearchBottom.restShift(bar)

    /** Glides the incoming bar home from the search field's place when it rests at the bottom; false leaves the stock glide. */
    fun glideHome(bar: View, fieldCenter: Float, durationMs: Long): Boolean = ChatsSearchBottom.glideHome(bar, fieldCenter, durationMs)

    /** The farthest a hand-off may travel before it is refused as a wrong reading. */
    fun handOffLimit(heightPx: Int): Float = ChatsSearchBottom.handOffLimit(heightPx)
}

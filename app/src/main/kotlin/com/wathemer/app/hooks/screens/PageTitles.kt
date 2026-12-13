// Large titles on Archived, Locked chats, Starred, Broadcast lists, Events and Scheduled messages; under glass Back and the actions sit on two glass pills.
package com.wathemer.app.hooks.screens

import android.app.Activity
import android.app.Application
import android.content.Context
import android.graphics.Typeface
import android.text.TextUtils
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.wathemer.app.hooks.ActivityLifecycle
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.dispatch.ViewThemeDispatcher
import com.wathemer.app.hooks.glass.TITLE_SP
import com.wathemer.app.hooks.glass.activityOf
import com.wathemer.app.hooks.glass.dp
import com.wathemer.app.hooks.glass.frost
import com.wathemer.app.hooks.glass.insideId
import com.wathemer.app.hooks.glass.logOnce
import com.wathemer.app.hooks.glass.primaryTextColor
import com.wathemer.app.hooks.glass.syncHeaderButtons
import com.wathemer.app.hooks.glass.tagKey
import com.wathemer.app.hooks.waId
import java.lang.ref.WeakReference
import kotlin.math.abs

internal object PageTitles {

    /** Read by the folder header on every pass, so it stays a plain field. */
    @JvmField var armed = false

    private const val ARCHIVED = "com.whatsapp.conversation.conversationslist.ArchivedConversationsActivity"

    private const val LOCKED = "com.whatsapp.conversation.conversationslist.LockedConversationsActivity"

    private const val STARRED = "com.whatsapp.conversation.conversationrow.message.StarredMessagesActivity"

    private const val BROADCAST = "com.whatsapp.conversation.delegate.broadcastlisthome.BroadcastListHomeActivity"

    private const val EVENTS = "com.whatsapp.eventsv2.ui.list.EventListActivity"

    private const val SCHEDULED = "com.whatsapp.conversation.scheduledmessages.ScheduledMessagesActivity"

    private val PAGES = setOf(ARCHIVED, LOCKED, STARRED, BROADCAST, EVENTS, SCHEDULED)

    private const val MIN_TITLE_SP = 24f

    private const val NOTICE_RADIUS_DP = 18f

    /** On the decor: this window carries a large title, so its band and capsule are not drawn. */
    private val titledTag = tagKey("wathemer-page-titled")

    private val noticeTag = tagKey("wathemer-archived-notice")

    private var toolbarId = 0

    /** The last window asked about: every `title` in the app attaches here, and one Activity answers for all of its views. */
    private var askedContext: WeakReference<Context>? = null

    private var askedArchived = false

    /** Per-page state: the pass runs on every layout of the window, so it writes only on a change. */
    private class Bar(val title: TextView) {
        var sig = Long.MIN_VALUE
        var fitKey = 0
    }

    fun install(app: Application) {
        val res = app.resources
        val pkg = app.packageName
        toolbarId = res.waId("toolbar", pkg)
        if (toolbarId == 0) {
            HookLog.skip("screens/pageTitles", "toolbar did not resolve")
            return
        }
        armed = true
        HookLog.arm("screens/pageTitles")
        ActivityLifecycle.onCreated("screensPageTitles") { a ->
            if (a.javaClass.name in PAGES) {
                runCatching { dress(a) }.onFailure { HookLog.fail("screens/pageTitles", it) }
            }
        }
        // The Archived page's explanation line: its id is generic, so the page is picked by its Activity; its notice is glass.
        val titleId = res.waId("title", pkg)
        if (titleId != 0 && ScreenOpts.glass) ViewThemeDispatcher.onId(titleId) { v -> runCatching { notice(v) }.onFailure { logOnce("archived notice threw: $it") } }
    }

    /** From the folder header: a page with a large title has no band and no capsule, as its buttons carry the glass. */
    fun ownsHeader(anchor: View): Boolean = armed && anchor.rootView?.getTag(titledTag) != null

    private fun dress(a: Activity) {
        val content = a.findViewById<View>(android.R.id.content) as? FrameLayout
        val toolbar = content?.findViewById<View>(toolbarId) as? ViewGroup
        val column = toolbar?.parent as? LinearLayout
        // The scaffold: a vertical column that is the content frame's own child, bar first and the screen under it.
        if (content == null || toolbar == null || column == null || column.orientation != LinearLayout.VERTICAL || column.parent !== content) {
            HookLog.skip("screens/pageTitles", "${a.javaClass.simpleName} has no toolbar column")
            return
        }
        val ctx = a
        val title = TextView(ctx).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, TITLE_SP)
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(primaryTextColor(ctx))
            includeFontPadding = false
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            // The same insets as the home title, so the two read as one family.
            setPadding(dp(16f).toInt(), dp(2f).toInt(), dp(16f).toInt(), dp(10f).toInt())
        }
        column.addView(title, column.indexOfChild(toolbar) + 1, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val bar = Bar(title)
        readTitle(a, toolbar, title)
        hideBarTitles(toolbar)
        val sync = Runnable { runCatching { syncBar(a, content, column, toolbar, bar) }.onFailure { logOnce("page title bar threw: $it") } }
        // The window's observer ends with the window; this page is the only owner.
        val observer = column.viewTreeObserver
        observer.addOnGlobalLayoutListener(object : ViewTreeObserver.OnGlobalLayoutListener {
            override fun onGlobalLayout() {
                if (column.isAttachedToWindow) sync.run()
            }
        })
        // Selection mode hides the toolbar without a layout, so a change of its shown state runs the pass too.
        observer.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            private var shown = true

            override fun onPreDraw(): Boolean {
                if (column.isAttachedToWindow && toolbar.isShown != shown) {
                    shown = !shown
                    sync.run()
                }
                return true
            }
        })
        content.rootView.setTag(titledTag, true)
        HookLog.hit("screens/pageTitles", a.javaClass.simpleName)
        logOnce("page title armed on ${a.javaClass.simpleName}")
    }

    /** The big title's words: the bar's own title when it has one, else the Activity's. */
    private fun readTitle(a: Activity, toolbar: ViewGroup, title: TextView) {
        if (!title.text.isNullOrEmpty()) return
        for (i in 0 until toolbar.childCount) {
            val c = toolbar.getChildAt(i) as? TextView ?: continue
            if (!c.text.isNullOrBlank()) {
                title.text = c.text
                return
            }
        }
        a.title?.takeIf { it.isNotBlank() }?.let { title.text = it }
    }

    private fun syncBar(a: Activity, content: FrameLayout, column: LinearLayout, toolbar: ViewGroup, bar: Bar) {
        val title = bar.title
        // Read before the bar's copy goes: a title the page sets late still arrives here.
        readTitle(a, toolbar, title)
        hideBarTitles(toolbar)
        var searching = false
        var sig = toolbar.width * 31L + toolbar.height
        sig = sig * 31 + if (toolbar.isShown) 1 else 0
        for (i in 0 until toolbar.childCount) {
            val c = toolbar.getChildAt(i) ?: continue
            if (c is TextView) continue
            if (c.isShown && c.javaClass.name.contains("SearchView")) searching = true
            sig = sig * 31 + c.left + c.width * 7L + c.visibility
            if (c is ViewGroup) sig = sig * 31 + c.childCount
        }
        // Gone while the search field takes the bar, hidden in place while selection mode's own bar covers it.
        val want = when {
            searching -> View.GONE
            !toolbar.isShown -> View.INVISIBLE
            else -> View.VISIBLE
        }
        if (title.visibility != want) title.visibility = want
        fit(title, column, bar)
        // Without glass Back and the actions stay as WhatsApp draws them.
        if (!ScreenOpts.glass || bar.sig == sig) return
        bar.sig = sig
        syncHeaderButtons(content, toolbar, null, column)
    }

    /** The bar's own small title, GONE as the home bar hides its titles, so the bar lays out without it. */
    private fun hideBarTitles(toolbar: ViewGroup) {
        for (i in 0 until toolbar.childCount) {
            val c = toolbar.getChildAt(i) as? TextView ?: continue
            if (c.visibility != View.GONE) c.visibility = View.GONE
        }
    }

    /** Shrinks a long title only as far as it needs, measured at full size so the last fit never matters. */
    private fun fit(title: TextView, column: View, bar: Bar) {
        val text = title.text
        val avail = column.width - title.paddingLeft - title.paddingRight
        if (avail <= 0 || text.isNullOrEmpty()) return
        val key = text.hashCode() * 31 + avail
        if (bar.fitKey == key) return
        bar.fitKey = key
        val dm = title.resources.displayMetrics
        val top = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, TITLE_SP, dm)
        val low = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, MIN_TITLE_SP, dm)
        val paint = title.paint
        val kept = paint.textSize
        paint.textSize = top
        val needed = paint.measureText(text, 0, text.length)
        paint.textSize = kept
        val px = if (needed <= avail) top else (top * avail / needed).coerceAtLeast(low)
        if (abs(title.textSize - px) > 0.5f) title.setTextSize(TypedValue.COMPLEX_UNIT_PX, px)
    }

    // ── The Archived page's explanation line ───────────────────────────────────────

    private fun inArchived(v: View): Boolean {
        val c = v.context
        if (askedContext?.get() !== c) {
            askedArchived = activityOf(v)?.javaClass?.name == ARCHIVED
            askedContext = WeakReference(c)
        }
        return askedArchived
    }

    // The explanation line as a glass notice; its hairline goes.
    private fun notice(v: View) {
        if (!armed || v !is TextView || v.getTag(noticeTag) != null) return
        if (!inArchived(v)) return
        // The popup menu's rows carry the same id in the same Activity, so only the page's own list row counts.
        if (!insideId(v, android.R.id.list, 6) || v.rootView !== activityOf(v)?.window?.decorView) return
        v.setTag(noticeTag, true)
        val d = v.resources.displayMetrics.density
        v.setPadding((18f * d).toInt(), (11f * d).toInt(), (18f * d).toInt(), (11f * d).toInt())
        (v.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
            lp.setMargins((6f * d).toInt(), (4f * d).toInt(), (6f * d).toInt(), (6f * d).toInt())
            v.layoutParams = lp
        }
        // The hairline sits beside it in the same row; at attach it has no size yet, so it is found by what it is.
        (v.parent as? ViewGroup)?.let { row ->
            for (i in 0 until row.childCount) {
                val k = row.getChildAt(i) ?: continue
                if (k !== v && k.javaClass == View::class.java) k.visibility = View.INVISIBLE
            }
        }
        val apply = Runnable {
            runCatching { frost(v, allowSquare = true, ignorePadding = true, radiusOverride = v.dp(NOTICE_RADIUS_DP), forceLabel = "archived notice") }
        }
        apply.run()
        v.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> apply.run() }
        logOnce("archived notice dressed")
    }
}

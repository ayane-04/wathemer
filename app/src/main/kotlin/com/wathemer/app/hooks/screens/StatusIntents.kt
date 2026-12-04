// The Intents a tap on the strip starts: WhatsApp's own status viewer, own-status page and status composer.
package com.wathemer.app.hooks.screens

import android.app.Activity
import android.content.Intent

internal object StatusIntents {

    private const val VIEWER = "com.whatsapp.status.playback.StatusPlaybackActivity"
    private const val MINE = "com.whatsapp.status.playback.MyStatusesActivity"
    private const val COMPOSER = "com.whatsapp.status.composer.ConsolidatedStatusComposerActivity"

    /** The viewer for one contact with what WhatsApp's own Chats strip sends, so it runs on through the contacts after it. */
    fun viewer(a: Activity, jid: String): Intent = Intent().setClassName(a.packageName, VIEWER)
        .putExtra("jid", jid)
        .putExtra("is_chaining_allowed", true)
        .putExtra("should_chain_viewed_statuses", true)
        .putExtra("allow_my_status_in_chain", true)
        .putExtra("is_from_chats_tab", true)

    /** This account's own statuses, or WhatsApp's composer when it has none up. */
    fun mine(a: Activity, hasStatus: Boolean): Intent = Intent().setClassName(a.packageName, if (hasStatus) MINE else COMPOSER)
}

// The statuses the Updates tab last built, read off its own model objects and handed to every strip view that is up.
package com.wathemer.app.hooks.screens

import android.app.Application
import android.os.Handler
import android.os.Looper
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.dexkit.Deobfuscator
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import org.luckypray.dexkit.query.FindMethod
import org.luckypray.dexkit.query.matchers.MethodMatcher
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors

/** One contact with a status: the viewer's jid, the jid its picture file is named by, the name, and how many statuses are up and unseen. */
internal class StatusEntry(val key: String, val photoKey: String, val name: String, val total: Int, val unseen: Int)

/** Everything a strip shows at one moment. */
internal class StatusSnapshot(val mineTotal: Int, val mineUnseen: Int, val contacts: List<StatusEntry>) {
    /** What the views compare, so a state sent again unchanged redraws nothing. */
    val signature: String = buildString {
        append(mineTotal).append(':').append(mineUnseen)
        for (e in contacts) append('|').append(e.key).append(':').append(e.total).append(':').append(e.unseen).append(':').append(e.name)
    }
}

/** A view that follows the feed; called on the main thread. */
internal interface StatusListener {
    fun onStatus(snapshot: StatusSnapshot)
}

internal object StatusFeed {

    private const val MODEL_KEY = "screens_status_model_v1"
    private const val ITEM_KEY = "screens_status_item_v1"
    private const val INFO_KEY = "screens_status_info_v1"

    /** The last state built, or null until the Updates tab has built one. */
    @Volatile var current: StatusSnapshot? = null
        private set

    /** The word under this account's own circle; English, since the build strips the resource names WhatsApp's own is looked up by. */
    const val MINE_LABEL = "My status"

    private val listeners = CopyOnWriteArrayList<StatusListener>()
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "WaThemer-status-feed").apply { isDaemon = true; priority = Thread.MIN_PRIORITY } }
    private var failedOnce = false

    @Volatile private var reader: StatusReader? = null

    fun add(l: StatusListener) {
        if (!listeners.contains(l)) listeners.add(l)
    }

    fun remove(l: StatusListener) {
        listeners.remove(l)
    }

    /** Hooks the Updates model's constructor; false when a class is not found, so nothing is added to the page. */
    fun install(app: Application): Boolean {
        val model = classPrinting(app, MODEL_KEY, "StatusListUpdates(myStatus=")
        val item = classPrinting(app, ITEM_KEY, "ContactStatusDataItem(statusInfo=")
        val info = classPrinting(app, INFO_KEY, "StatusInfo[jid=")
        // Saved even on a miss, so an unresolved build does not search again on every start.
        Deobfuscator.saveCache()
        if (model == null || item == null || info == null) return false
        reader = StatusReader(app, item, info)
        XposedBridge.hookAllConstructors(
            model,
            object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    try {
                        offer(param.args)
                    } catch (t: Throwable) {
                        fail(t)
                    }
                }
            },
        )
        HookLog.arm("screens/statusFeed", "${model.name} ${item.name} ${info.name}")
        return true
    }

    /** The class whose toString prints [text]: data classes print their own names, which survive obfuscation. */
    private fun classPrinting(app: Application, key: String, text: String): Class<*>? =
        Deobfuscator.loadUniqueMethod(app, app.classLoader, key) { bridge ->
            bridge.findMethod(FindMethod.create().matcher(MethodMatcher.create().name("toString").addUsingString(text)))
        }?.declaringClass

    /** On the model's thread: copies what it was given and leaves the reading of it to ours. */
    private fun offer(args: Array<Any?>) {
        val lists = ArrayList<List<Any?>>(2)
        for (a in args) {
            if (a is List<*>) lists.add(ArrayList<Any?>(a))
            if (lists.size == 2) break
        }
        if (lists.size < 2) return
        val r = reader ?: return
        val own = r.mineOf(args)
        worker.execute {
            try {
                publish(r.read(lists[0], lists[1], own))
            } catch (t: Throwable) {
                fail(t)
            }
        }
    }

    private fun publish(s: StatusSnapshot) {
        main.post {
            current = s
            if (!HookLog.isHit("screens/statusFeed")) HookLog.hit("screens/statusFeed", "${s.contacts.size} contacts")
            // Sent even when unchanged: the views drop it by signature, and ask again for photos that were missing.
            for (l in listeners) l.onStatus(s)
        }
    }

    private fun fail(t: Throwable) {
        if (failedOnce) return
        failedOnce = true
        HookLog.fail("screens/statusFeed", t)
    }
}

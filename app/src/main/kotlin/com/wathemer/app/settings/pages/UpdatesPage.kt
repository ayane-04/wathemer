// The Updates page: the newest release against this build, the download behind it, and the Telegram links.
package com.wathemer.app.settings.pages

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.wathemer.app.BuildConfig
import com.wathemer.app.settings.nav.Screen
import com.wathemer.app.settings.prefs.Prefs
import com.wathemer.app.settings.registry.Setting
import com.wathemer.app.settings.tonal.Glyph
import com.wathemer.app.settings.tonal.LocalPageHost
import com.wathemer.app.settings.tonal.NoteRow
import com.wathemer.app.settings.tonal.TonalPage
import com.wathemer.app.settings.tonal.actionRow
import com.wathemer.app.settings.tonal.rememberPref
import com.wathemer.app.settings.tonal.switchRow
import com.wathemer.app.update.Release
import com.wathemer.app.update.Updates
import com.wathemer.app.update.isNewerVersion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The cached release, so the screen opens with an answer rather than a spinner. */
private fun cachedRelease(prefs: Prefs): Release? =
    prefs.updateVersion.takeIf { it.isNotBlank() }?.let {
        Release(it, prefs.updateNotes, prefs.updateUrl, prefs.updateAsset, prefs.updateSize.toLong())
    }

@Composable
fun UpdatesPage() {
    val host = LocalPageHost.current
    val prefs = host.prefs
    val onMessage = host.onMessage
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var latest by remember { mutableStateOf(cachedRelease(prefs)) }
    var checking by remember { mutableStateOf(false) }
    val auto = rememberPref({ prefs.updateAutoCheck }, { prefs.updateAutoCheck = it })

    // Asked only when a download starts, and never blocking: the row below reports the same state.
    val askNotify = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }

    fun check(manual: Boolean) {
        if (checking) return
        checking = true
        scope.launch {
            val found = withContext(Dispatchers.IO) { Updates.latest() }
            checking = false
            if (found == null) {
                if (manual) onMessage("Couldn't reach GitHub.")
                return@launch
            }
            prefs.updateLastCheck = System.currentTimeMillis()
            prefs.updateVersion = found.version
            prefs.updateNotes = found.notes
            prefs.updateUrl = found.assetUrl
            prefs.updateAsset = found.assetName
            prefs.updateSize = found.size.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
            latest = found
            if (manual && !isNewerVersion(found.version, BuildConfig.VERSION_NAME)) {
                onMessage("You're up to date.")
            }
        }
    }

    // One automatic check per visit, and only once DAY_MS has passed since the last answered check.
    LaunchedEffect(Unit) {
        if (prefs.updateAutoCheck && System.currentTimeMillis() - prefs.updateLastCheck > DAY_MS) {
            check(manual = false)
        }
    }

    fun install() {
        val release = latest ?: return
        val have = Updates.downloaded(context, release)
        if (have != null) {
            context.startActivity(Updates.installIntent(context, have))
            return
        }
        if (Updates.inFlight.value != null) return
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(
                context, Manifest.permission.POST_NOTIFICATIONS,
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            askNotify.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        // Process-scoped: the copy, the toast and the notification outlive this screen and a rotation.
        Updates.startDownload(context, release)
    }

    UpdatesContent(
        latest = latest,
        checking = checking,
        // Read from the process, not remembered here: a rotation rebuilds this screen while the copy is still running.
        downloading = { Updates.inFlight.value != null },
        // Re-read per recomposition: a cleared cache, or the next download, can take the file away.
        ready = { latest?.let { Updates.downloaded(context, it) } != null },
        auto = { auto.value },
        onAuto = { auto.set(it) },
        onCheck = { check(manual = true) },
        onInstall = { install() },
        onChannel = { openLink(context, "https://t.me/wathemer", onMessage) },
        onChat = { openLink(context, "https://t.me/wathemer_chat", onMessage) },
    )
}

/** The page without its network and launcher, so a preview can hand it a release and a state for each row. */
@Composable
internal fun UpdatesContent(
    latest: Release?,
    checking: Boolean,
    downloading: () -> Boolean,
    ready: () -> Boolean,
    auto: () -> Boolean,
    onAuto: (Boolean) -> Unit,
    onCheck: () -> Unit,
    onInstall: () -> Unit,
    onChannel: () -> Unit,
    onChat: () -> Unit,
) {
    val newer = latest?.let { isNewerVersion(it.version, BuildConfig.VERSION_NAME) } == true
    val notes = latest?.notes.orEmpty()
    TonalPage(Screen.Updates) {
        group {
            actionRow(
                "status",
                title = {
                    when {
                        checking -> "Checking"
                        newer -> "Version ${latest?.version} is out"
                        else -> "Up to date"
                    }
                },
                summary = { "You have ${BuildConfig.VERSION_NAME}" },
                glyph = Glyph.Cloud,
                onClick = onCheck,
            )
            if (newer) {
                actionRow(
                    "install",
                    title = {
                        when {
                            ready() -> "Install ${latest?.version}"
                            downloading() -> "Downloading"
                            else -> "Download ${latest?.version}"
                        }
                    },
                    glyph = Glyph.Save,
                    onClick = onInstall,
                )
            }
            switchRow(Setting.UPDATES_CHECK_AUTOMATICALLY, checked = auto, onCheckedChange = onAuto)
        }
        if (newer && notes.isNotBlank()) {
            heading("What changed")
            note("notes") { NoteRow(notes.take(NOTES_LIMIT)) }
        }
        heading("Telegram")
        group {
            actionRow(
                Setting.UPDATES_UPDATES_CHANNEL,
                title = { Setting.UPDATES_UPDATES_CHANNEL.title },
                summary = { Setting.UPDATES_UPDATES_CHANNEL.subtitle },
                glyph = Glyph.Link,
                setting = Setting.UPDATES_UPDATES_CHANNEL,
                onClick = onChannel,
            )
            actionRow(
                Setting.UPDATES_CHAT_GROUP,
                title = { Setting.UPDATES_CHAT_GROUP.title },
                summary = { Setting.UPDATES_CHAT_GROUP.subtitle },
                glyph = Glyph.Chats,
                setting = Setting.UPDATES_CHAT_GROUP,
                onClick = onChat,
            )
        }
    }
}

/** An https t.me link, so it opens in Telegram when it is installed and in a browser when it is not. */
private fun openLink(context: Context, url: String, onMessage: (String) -> Unit) {
    runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }.onFailure { onMessage("No app can open links.") }
}

private const val DAY_MS = 24L * 60 * 60 * 1000

/** Release notes can run to pages; the rest is on the releases page. */
private const val NOTES_LIMIT = 1500

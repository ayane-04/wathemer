// Installs each screen's options; every installer stands down unless one of its own options is changed.
package com.wathemer.app.hooks.screens

import android.app.Application
import com.wathemer.app.hooks.HookLog

internal object ScreensHook {

    fun install(app: Application) {
        step("chatsList") { ChatsListScreen.install(app) }
        step("chatsHeader") { ChatsHeaderScreen.install(app) }
        step("headerButtons") { HeaderButtons.install() }
        step("statusOnChats") { StatusOnChats.install(app) }
        step("updates") { UpdatesScreen.install(app) }
        step("newChat") { NewChatScreen.install(app) }
        step("calls") { CallsScreen.install(app) }
        step("settingsInfo") { SettingsInfoScreen.install(app) }
        step("chat") { ChatScreen.install(app) }
    }

    private inline fun step(name: String, block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            HookLog.fail("screens/$name", t)
        }
    }
}

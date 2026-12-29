package com.codeframe78.twentyfourseven.player.data

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.codeframe78.twentyfourseven.player.RadioApplication
import kotlinx.coroutines.runBlocking

/** Starts the closed-app mention monitor again after a restart or an app update, when the user has it turned on. */
class ChatMonitorResumeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val container = (context.applicationContext as RadioApplication).appContainer
        runBlocking { container.communityNotificationRepository.reconcileForegroundChatMonitor() }
    }
}

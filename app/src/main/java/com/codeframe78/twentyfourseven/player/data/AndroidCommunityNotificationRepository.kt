package com.codeframe78.twentyfourseven.player.data

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import com.codeframe78.twentyfourseven.player.MainActivity
import com.codeframe78.twentyfourseven.player.R
import com.codeframe78.twentyfourseven.player.domain.ChatMentionEvent
import com.codeframe78.twentyfourseven.player.domain.ChatMentionSnapshot
import com.codeframe78.twentyfourseven.player.domain.ChatMentionTracker
import com.codeframe78.twentyfourseven.player.domain.CommunityNotificationRepository
import com.codeframe78.twentyfourseven.player.domain.CommunityNotificationState
import com.codeframe78.twentyfourseven.player.domain.ForegroundMonitorStop
import com.codeframe78.twentyfourseven.player.domain.ForegroundMonitorStopReason
import com.codeframe78.twentyfourseven.player.domain.StationId
import com.codeframe78.twentyfourseven.player.domain.canonicalized
import com.codeframe78.twentyfourseven.player.domain.toSupportedStationIdOrNull
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class AndroidCommunityNotificationRepository internal constructor(
    private val preferences: SharedPreferences,
    private val notifier: ChatMentionNotifier,
    private val monitorController: ForegroundChatMonitorController,
    private val notificationsBlocked: () -> Boolean = { false },
) : CommunityNotificationRepository {
    internal constructor(
        context: Context,
        notifier: ChatMentionNotifier = AndroidChatMentionNotifier(context.applicationContext),
        preferencesName: String = PREFERENCES_NAME,
        monitorController: ForegroundChatMonitorController =
            AndroidForegroundChatMonitorController(context.applicationContext),
    ) : this(
        context.getSharedPreferences(preferencesName, Context.MODE_PRIVATE),
        notifier,
        monitorController,
        { context.applicationContext.areChatMentionNotificationsBlocked() },
    )

    private val settings = MutableStateFlow(readSettings())
    private val trackers = mutableMapOf<StationId, ChatMentionTracker>()

    override fun observeSettings(): Flow<CommunityNotificationState> = settings.asStateFlow()

    override suspend fun setChatMentionsEnabled(stationId: StationId, enabled: Boolean) {
        val canonicalStationId = stationId.canonicalized()
        val updatedIds = settings.value.chatMentionStationIds.toMutableSet().apply {
            if (enabled) add(canonicalStationId) else remove(canonicalStationId)
        }
        val stopMonitor = !enabled && settings.value.foregroundMonitorStationId == canonicalStationId
        writeSettings(
            settings.value.copy(
                chatMentionStationIds = updatedIds,
                foregroundMonitorStationId = if (stopMonitor) null else settings.value.foregroundMonitorStationId,
                monitorStop = settings.value.monitorStop?.takeUnless { !enabled && it.stationId == canonicalStationId },
            ),
        )
        if (stopMonitor) monitorController.stop(canonicalStationId)
        if (!enabled) synchronized(trackers) { trackers.remove(canonicalStationId) }
    }

    override suspend fun setForegroundChatMonitorEnabled(stationId: StationId, enabled: Boolean) {
        val canonicalStationId = stationId.canonicalized()
        if (enabled) {
            writeSettings(settings.value.copy(foregroundMonitorStationId = canonicalStationId, monitorStop = null))
            if (!monitorController.start(canonicalStationId)) {
                stopForegroundChatMonitor(canonicalStationId, ForegroundMonitorStopReason.NotStarted)
            }
        } else if (settings.value.foregroundMonitorStationId == canonicalStationId) {
            writeSettings(settings.value.copy(foregroundMonitorStationId = null))
            monitorController.stop(canonicalStationId)
        }
    }

    override suspend fun stopForegroundChatMonitor(stationId: StationId, reason: ForegroundMonitorStopReason) {
        val canonicalStationId = stationId.canonicalized()
        if (settings.value.foregroundMonitorStationId != canonicalStationId) return
        writeSettings(
            settings.value.copy(
                foregroundMonitorStationId = null,
                monitorStop = ForegroundMonitorStop(reason, canonicalStationId),
            ),
        )
        monitorController.stop(canonicalStationId)
    }

    override suspend fun reconcileForegroundChatMonitor() {
        val monitored = settings.value.foregroundMonitorStationId ?: return
        if (monitorController.isRunning()) return
        if (notificationsBlocked()) {
            stopForegroundChatMonitor(monitored, ForegroundMonitorStopReason.NotificationsBlocked)
            return
        }
        // Android may refuse a start from the background. The setting stays on and the next chance tries again.
        monitorController.start(monitored)
    }

    override fun processChatSnapshot(snapshot: ChatMentionSnapshot) {
        if (!settings.value.chatMentionsEnabled(snapshot.stationId)) return
        // The Player UI and the foreground monitor both deliver snapshots, from different threads.
        val mentions = synchronized(trackers) {
            trackers.getOrPut(snapshot.stationId, ::ChatMentionTracker).accept(snapshot)
        }
        mentions.forEach(notifier::show)
    }

    private fun readSettings(): CommunityNotificationState {
        val stationIds = preferences.getStringSet(KEY_CHAT_MENTION_STATIONS, emptySet()).orEmpty()
            .mapNotNull(String::toSupportedStationIdOrNull)
            .toSet()
        val storedStation = preferences.getString(KEY_FOREGROUND_MONITOR_STATION, null)
        val monitoredStation = storedStation?.toSupportedStationIdOrNull()
        val stop = if (storedStation != null && monitoredStation == null) {
            ForegroundMonitorStop(ForegroundMonitorStopReason.StationUnavailable, null)
        } else {
            preferences.getString(KEY_MONITOR_STOP_REASON, null)
                ?.let { stored -> ForegroundMonitorStopReason.entries.firstOrNull { it.name == stored } }
                ?.let { reason ->
                    ForegroundMonitorStop(
                        reason,
                        preferences.getString(KEY_MONITOR_STOP_STATION, null)?.toSupportedStationIdOrNull(),
                    )
                }
        }
        val state = CommunityNotificationState(stationIds, monitoredStation, stop)
        writePreferences(state)
        return state
    }

    private fun writeSettings(updated: CommunityNotificationState) {
        settings.value = updated
        writePreferences(updated)
    }

    private fun writePreferences(updated: CommunityNotificationState) {
        preferences.edit()
            .putStringSet(KEY_CHAT_MENTION_STATIONS, updated.chatMentionStationIds.map { it.value }.toSet())
            .putString(KEY_FOREGROUND_MONITOR_STATION, updated.foregroundMonitorStationId?.value)
            .putString(KEY_MONITOR_STOP_REASON, updated.monitorStop?.reason?.name)
            .putString(KEY_MONITOR_STOP_STATION, updated.monitorStop?.stationId?.value)
            .apply()
    }

    internal companion object {
        const val EXTRA_CHAT_STATION_ID = "community_chat_station_id"
        const val CHAT_MENTION_CHANNEL_ID = "community_chat_mentions"
        private const val PREFERENCES_NAME = "community_notifications"
        private const val KEY_CHAT_MENTION_STATIONS = "chat_mention_stations"
        private const val KEY_FOREGROUND_MONITOR_STATION = "foreground_monitor_station"
        private const val KEY_MONITOR_STOP_REASON = "foreground_monitor_stop_reason"
        private const val KEY_MONITOR_STOP_STATION = "foreground_monitor_stop_station"
    }
}

/** Whether Android would drop a Chat mention notification: all of the app's, or this channel's, are off. */
internal fun chatMentionNotificationsBlocked(appNotificationsEnabled: Boolean, channelImportance: Int?): Boolean =
    !appNotificationsEnabled || channelImportance == NotificationManager.IMPORTANCE_NONE

internal fun Context.areChatMentionNotificationsBlocked(): Boolean {
    val manager = getSystemService(NotificationManager::class.java)
    return chatMentionNotificationsBlocked(
        manager.areNotificationsEnabled(),
        manager.getNotificationChannel(AndroidCommunityNotificationRepository.CHAT_MENTION_CHANNEL_ID)?.importance,
    )
}

internal interface ForegroundChatMonitorController {
    fun start(stationId: StationId): Boolean

    fun stop(stationId: StationId)

    /** Whether the monitor service is running, or has just been asked to start, in this process. */
    fun isRunning(): Boolean
}

private class AndroidForegroundChatMonitorController(
    private val context: Context,
) : ForegroundChatMonitorController {
    override fun start(stationId: StationId): Boolean = runCatching {
        context.startForegroundService(ChatMentionMonitorService.startIntent(context, stationId))
    }.isSuccess.also { started -> if (started) ChatMentionMonitorService.isRunning = true }

    override fun isRunning(): Boolean = ChatMentionMonitorService.isRunning

    override fun stop(stationId: StationId) {
        context.stopService(ChatMentionMonitorService.stopIntent(context, stationId))
    }
}

internal fun interface ChatMentionNotifier {
    fun show(event: ChatMentionEvent)
}

private class AndroidChatMentionNotifier(
    private val context: Context,
) : ChatMentionNotifier {
    private val manager = context.getSystemService(NotificationManager::class.java)

    override fun show(event: ChatMentionEvent) {
        ensureChannel()
        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val intent = Intent(context, MainActivity::class.java).apply {
            putExtra(AndroidCommunityNotificationRepository.EXTRA_CHAT_STATION_ID, event.stationId.value)
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val contentIntent = PendingIntent.getActivity(
            context,
            event.stationId.value.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = Notification.Builder(context, AndroidCommunityNotificationRepository.CHAT_MENTION_CHANNEL_ID)
            .setSmallIcon(R.drawable.app_icon_monochrome)
            .setContentTitle("${event.stationName} Chat mention")
            .setContentText("${event.authorDisplayName} mentioned you in Chat.")
            .setCategory(Notification.CATEGORY_MESSAGE)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setAutoCancel(true)
            .setContentIntent(contentIntent)
            .build()
        manager.notify(event.stationId.value.hashCode(), notification)
    }

    private fun ensureChannel() {
        manager.createNotificationChannel(
            NotificationChannel(
                AndroidCommunityNotificationRepository.CHAT_MENTION_CHANNEL_ID,
                "Chat mentions",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "Mentions of your signed-in station name in Chat"
                lockscreenVisibility = Notification.VISIBILITY_PRIVATE
            },
        )
    }
}

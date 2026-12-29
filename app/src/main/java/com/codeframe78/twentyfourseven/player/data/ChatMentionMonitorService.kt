package com.codeframe78.twentyfourseven.player.data

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import com.codeframe78.twentyfourseven.player.RadioApplication
import com.codeframe78.twentyfourseven.player.R
import com.codeframe78.twentyfourseven.player.domain.AuthRepository
import com.codeframe78.twentyfourseven.player.domain.AuthStatus
import com.codeframe78.twentyfourseven.player.domain.ChatLoadStatus
import com.codeframe78.twentyfourseven.player.domain.ChatMentionSnapshot
import com.codeframe78.twentyfourseven.player.domain.ChatRepository
import com.codeframe78.twentyfourseven.player.domain.CommunityNotificationRepository
import com.codeframe78.twentyfourseven.player.domain.CommunitySafetyRepository
import com.codeframe78.twentyfourseven.player.domain.ForegroundMonitorStopReason
import com.codeframe78.twentyfourseven.player.domain.StationId
import com.codeframe78.twentyfourseven.player.domain.canonicalized
import com.codeframe78.twentyfourseven.player.domain.stationCatalogName
import com.codeframe78.twentyfourseven.player.domain.toSupportedStationIdOrNull
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.coroutines.CoroutineContext

/**
 * A visible, user-started monitor for one opted-in station chat. While the user leaves it on it is started again
 * after a restart or app update. Its permanent Android notification includes no Chat text.
 */
class ChatMentionMonitorService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var monitorJob: Job? = null
    private val refreshLock = Mutex()

    private val container get() = (application as RadioApplication).appContainer
    private val monitor by lazy {
        ForegroundChatMentionMonitor(
            chat = container.chatRepository,
            auth = container.authRepository,
            safety = container.communitySafetyRepository,
            notifications = container.communityNotificationRepository,
            notificationsBlocked = { areChatMentionNotificationsBlocked() },
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopFromUserAction(intent.stationId(), startId)
            return START_NOT_STICKY
        }

        val stationId = intent?.stationId() ?: runBlocking {
            container.communityNotificationRepository.observeSettings().first().foregroundMonitorStationId
        } ?: run {
            stopMonitoring(startId)
            return START_NOT_STICKY
        }
        // Android 12 and later can refuse to promote a service the system restarted in the background. The setting
        // stays on, and opening the app starts the monitor again.
        val promoted = runCatching { startForeground(NOTIFICATION_ID, monitorNotification(stationId)) }.isSuccess
        if (!promoted) {
            isRunning = false
            stopMonitoring(startId)
            return START_NOT_STICKY
        }
        isRunning = true
        monitorJob?.cancel()
        monitorJob = serviceScope.launch {
            runChatMentionMonitor(
                monitor = monitor,
                stationId = stationId,
                notifications = container.communityNotificationRepository,
                refreshLock = refreshLock,
                serviceThread = Dispatchers.Main.immediate,
                pollIntervalMillis = POLL_INTERVAL_MILLIS,
                stopService = { stopMonitoring(startId) },
            )
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        isRunning = false
        monitorJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun stopFromUserAction(stationId: StationId?, startId: Int) {
        monitorJob?.cancel()
        if (stationId == null) {
            stopMonitoring(startId)
            return
        }
        monitorJob = serviceScope.launch {
            container.communityNotificationRepository.setForegroundChatMonitorEnabled(stationId, false)
            withContext(Dispatchers.Main.immediate) { stopMonitoring(startId) }
        }
    }

    /** A start that arrived after [startId], even one not yet delivered, keeps the service alive. */
    private fun stopMonitoring(startId: Int) {
        monitorJob?.cancel()
        monitorJob = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf(startId)
    }

    private fun monitorNotification(stationId: StationId): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(
                MONITOR_CHANNEL_ID,
                "Chat mention monitor",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Keeps an opted-in station chat monitor active"
                setShowBadge(false)
            },
        )
        val stopIntent = PendingIntent.getService(
            this,
            stationId.value.hashCode(),
            stopIntent(this, stationId),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Builder(this, MONITOR_CHANNEL_ID)
            .setSmallIcon(R.drawable.app_icon_monochrome)
            .setContentTitle("Monitoring chat mentions")
            .setContentText("${stationLabel(stationId)} · checks about once a minute")
            .setCategory(Notification.CATEGORY_SERVICE)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, "Stop", stopIntent).build())
            .build()
    }

    private fun Intent.stationId(): StationId? =
        getStringExtra(EXTRA_STATION_ID)?.toSupportedStationIdOrNull()

    companion object {
        /** False in a new process until the service has been started again. */
        @Volatile
        internal var isRunning = false

        private const val ACTION_START = "com.codeframe78.twentyfourseven.player.action.START_CHAT_MENTION_MONITOR"
        private const val ACTION_STOP = "com.codeframe78.twentyfourseven.player.action.STOP_CHAT_MENTION_MONITOR"
        private const val EXTRA_STATION_ID = "chat_mention_monitor_station_id"
        private const val MONITOR_CHANNEL_ID = "community_chat_monitor"
        private const val NOTIFICATION_ID = 3107
        private const val POLL_INTERVAL_MILLIS = 60_000L

        fun startIntent(context: Context, stationId: StationId): Intent =
            Intent(context, ChatMentionMonitorService::class.java)
                .setAction(ACTION_START)
                .putExtra(EXTRA_STATION_ID, stationId.canonicalized().value)

        fun stopIntent(context: Context, stationId: StationId): Intent =
            Intent(context, ChatMentionMonitorService::class.java)
                .setAction(ACTION_STOP)
                .putExtra(EXTRA_STATION_ID, stationId.canonicalized().value)
    }
}

/**
 * Polls until the monitor must stop, then ends the service. A job cancelled for a newer start leaves the service
 * alone: the stop runs on [serviceThread], where starts are delivered, and only if this job is still in charge.
 */
internal suspend fun runChatMentionMonitor(
    monitor: ForegroundChatMentionMonitor,
    stationId: StationId,
    notifications: CommunityNotificationRepository,
    refreshLock: Mutex,
    serviceThread: CoroutineContext,
    pollIntervalMillis: Long,
    stopService: () -> Unit,
) {
    var stopReason: ForegroundMonitorStopReason? = null
    // The monitor is shared between starts, and a cancelled job can still be inside a refresh.
    while (
        refreshLock.withLock {
            monitor.refresh(stationId).also { keepGoing -> if (!keepGoing) stopReason = monitor.stopReason }
        }
    ) {
        delay(pollIntervalMillis)
    }
    withContext(serviceThread) {
        stopReason?.let { reason -> notifications.stopForegroundChatMonitor(stationId, reason) }
        stopService()
    }
}

/** Runs one refresh and returns false when the monitor must stop. */
internal class ForegroundChatMentionMonitor(
    private val chat: ChatRepository,
    private val auth: AuthRepository,
    private val safety: CommunitySafetyRepository,
    private val notifications: CommunityNotificationRepository,
    private val elapsedRealtimeMillis: () -> Long = { System.nanoTime() / 1_000_000 },
    private val notificationsBlocked: () -> Boolean = { false },
) {
    private var monitored: StationId? = null
    private var sessionCheckedAt: Long? = null
    private var refreshed = false

    /** Why the monitor can no longer work, once [refresh] has said to stop. Null when the user turned it off. */
    var stopReason: ForegroundMonitorStopReason? = null
        private set

    suspend fun refresh(stationId: StationId): Boolean {
        val canonicalStationId = stationId.canonicalized()
        // Switching the monitor to another station reuses this instance, and nothing learnt about the last one holds.
        if (canonicalStationId != monitored) {
            monitored = canonicalStationId
            sessionCheckedAt = null
            refreshed = false
        }
        stopReason = null
        val settings = notifications.observeSettings().first()
        if (
            !settings.foregroundMonitorEnabled(canonicalStationId) ||
            !settings.chatMentionsEnabled(canonicalStationId)
        ) return false

        val communitySafety = safety.observeSafety().first()
        if (!communitySafety.canViewCommunityContent) return stopBecause(ForegroundMonitorStopReason.CommunityContentHidden)

        // Not on the first pass: turning the monitor on is what asks for the notification permission.
        if (refreshed && notificationsBlocked()) return stopBecause(ForegroundMonitorStopReason.NotificationsBlocked)
        refreshed = true

        auth.restoreSession(canonicalStationId)
        // The chat is read without the session, so only asking the station shows that it has ended the sign-in.
        val now = elapsedRealtimeMillis()
        val checkedAt = sessionCheckedAt
        if (checkedAt == null || now - checkedAt >= SESSION_CHECK_INTERVAL_MILLIS) {
            sessionCheckedAt = now
            auth.verifySession(canonicalStationId)
        }
        val authState = auth.observeAuth(canonicalStationId).first()
        val displayName = authState.displayName
        when (authState.status) {
            // A sign-in still under way says nothing yet; the next pass asks again.
            AuthStatus.Restoring, AuthStatus.LoadingChallenge, AuthStatus.SigningIn -> return true
            AuthStatus.SignedIn -> Unit
            else -> return stopBecause(ForegroundMonitorStopReason.SignedOut)
        }
        if (displayName.isNullOrBlank()) return stopBecause(ForegroundMonitorStopReason.SignedOut)

        chat.refresh(canonicalStationId)
        val chatState = chat.observeCachedChat(canonicalStationId).first()
        if (chatState.status == ChatLoadStatus.Ready) {
            notifications.processChatSnapshot(
                ChatMentionSnapshot(
                    stationId = canonicalStationId,
                    stationName = stationLabel(canonicalStationId),
                    signedInDisplayName = displayName,
                    messages = chatState.messages,
                    blockedAuthorDisplayNames = communitySafety.blockedUsers
                        .asSequence()
                        .filter { it.stationId == canonicalStationId }
                        .map { it.displayName }
                        .toSet(),
                ),
            )
        }
        return true
    }

    private fun stopBecause(reason: ForegroundMonitorStopReason): Boolean {
        stopReason = reason
        return false
    }
}

private const val SESSION_CHECK_INTERVAL_MILLIS = 10 * 60_000L

internal fun stationLabel(stationId: StationId): String = stationCatalogName(stationId) ?: "Station chat"

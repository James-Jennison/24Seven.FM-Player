package com.codeframe78.twentyfourseven.player.data

import com.codeframe78.twentyfourseven.player.domain.AbuseReportState
import com.codeframe78.twentyfourseven.player.domain.AbuseReportSubmission
import com.codeframe78.twentyfourseven.player.domain.AbuseReportTarget
import com.codeframe78.twentyfourseven.player.domain.AgeGateStatus
import com.codeframe78.twentyfourseven.player.domain.AuthRepository
import com.codeframe78.twentyfourseven.player.domain.AuthState
import com.codeframe78.twentyfourseven.player.domain.AuthStatus
import com.codeframe78.twentyfourseven.player.domain.ChatLoadStatus
import com.codeframe78.twentyfourseven.player.domain.ChatMentionSnapshot
import com.codeframe78.twentyfourseven.player.domain.ChatMessage
import com.codeframe78.twentyfourseven.player.domain.ChatRepository
import com.codeframe78.twentyfourseven.player.domain.ChatState
import com.codeframe78.twentyfourseven.player.domain.CommunityNotificationRepository
import com.codeframe78.twentyfourseven.player.domain.CommunityNotificationState
import com.codeframe78.twentyfourseven.player.domain.CommunitySafetyRepository
import com.codeframe78.twentyfourseven.player.domain.CommunitySafetyState
import com.codeframe78.twentyfourseven.player.domain.ForegroundMonitorStopReason
import com.codeframe78.twentyfourseven.player.domain.StationId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ForegroundChatMentionMonitorTest {
    @Test
    fun `refreshes and processes a snapshot only for opted-in signed-in station`() = runTest {
        val stationId = StationId("sst")
        val chat = FakeChatRepository(
            ChatState(stationId, ChatLoadStatus.Ready, listOf(ChatMessage("Friend", "Hello Listener"))),
        )
        val auth = FakeAuthRepository(AuthState(stationId, AuthStatus.SignedIn, "Listener"))
        val notifications = FakeNotifications(stationId)
        val monitor = ForegroundChatMentionMonitor(chat, auth, FakeSafetyRepository(visibleSafety()), notifications)

        assertTrue(monitor.refresh(stationId))
        assertEquals(stationId, auth.restoredStation)
        assertEquals(stationId, chat.refreshedStation)
        assertEquals(1, notifications.snapshots.size)
        assertEquals("Listener", notifications.snapshots.single().signedInDisplayName)
    }

    @Test
    fun `stops without fetching when closed-app monitor is disabled`() = runTest {
        val stationId = StationId("sst")
        val chat = FakeChatRepository(ChatState(stationId))
        val monitor = ForegroundChatMentionMonitor(
            chat,
            FakeAuthRepository(AuthState(stationId, AuthStatus.SignedIn, "Listener")),
            FakeSafetyRepository(visibleSafety()),
            FakeNotifications(stationId, monitorEnabled = false),
        )

        assertFalse(monitor.refresh(stationId))
        assertEquals(null, chat.refreshedStation)
    }

    @Test
    fun `stops once the station has ended the session, asking again only every ten minutes`() = runTest {
        val stationId = StationId("sst")
        var now = 0L
        val chat = FakeChatRepository(ChatState(stationId, ChatLoadStatus.Ready))
        val auth = FakeAuthRepository(AuthState(stationId, AuthStatus.SignedIn, "Listener"))
        val monitor = ForegroundChatMentionMonitor(
            chat,
            auth,
            FakeSafetyRepository(visibleSafety()),
            FakeNotifications(stationId),
            elapsedRealtimeMillis = { now },
        )
        assertTrue(monitor.refresh(stationId))
        now += 60_000L
        assertTrue(monitor.refresh(stationId))
        assertEquals(1, auth.verifications)

        auth.stationEndsSession = true
        now += 9 * 60_000L
        assertFalse(monitor.refresh(stationId))
        assertEquals(2, auth.verifications)
    }

    @Test
    fun `switching the monitored station checks the new station's session at once`() = runTest {
        val sst = StationId("sst")
        val dfm = StationId("dfm")
        val auth = FakeAuthRepository(AuthState(sst, AuthStatus.SignedIn, "Listener"))
        val notifications = FakeNotifications(sst)
        val monitor = ForegroundChatMentionMonitor(
            FakeChatRepository(ChatState(sst, ChatLoadStatus.Ready)),
            auth,
            FakeSafetyRepository(visibleSafety()),
            notifications,
            elapsedRealtimeMillis = { 0L },
        )
        assertTrue(monitor.refresh(sst))

        notifications.switchMonitorTo(dfm)
        auth.stationEndsSession = true
        assertFalse(monitor.refresh(dfm))
        assertEquals(2, auth.verifications)
        assertEquals(ForegroundMonitorStopReason.SignedOut, monitor.stopReason)
    }

    @Test
    fun `says why it can no longer work`() = runTest {
        val stationId = StationId("sst")
        fun monitor(status: AuthStatus, safety: CommunitySafetyState = visibleSafety(), blocked: Boolean = false) =
            ForegroundChatMentionMonitor(
                FakeChatRepository(ChatState(stationId)),
                FakeAuthRepository(AuthState(stationId, status, "Listener")),
                FakeSafetyRepository(safety),
                FakeNotifications(stationId),
                notificationsBlocked = { blocked },
            )

        monitor(AuthStatus.Expired).let {
            assertFalse(it.refresh(stationId))
            assertEquals(ForegroundMonitorStopReason.SignedOut, it.stopReason)
        }
        monitor(AuthStatus.SignedIn, safety = CommunitySafetyState()).let {
            assertFalse(it.refresh(stationId))
            assertEquals(ForegroundMonitorStopReason.CommunityContentHidden, it.stopReason)
        }
        // The first pass runs while the notification permission may still be being asked for.
        monitor(AuthStatus.SignedIn, blocked = true).let {
            assertTrue(it.refresh(stationId))
            assertFalse(it.refresh(stationId))
            assertEquals(ForegroundMonitorStopReason.NotificationsBlocked, it.stopReason)
        }
    }

    @Test
    fun `a sign-in still under way does not stop the monitor`() = runTest {
        val stationId = StationId("sst")
        val chat = FakeChatRepository(ChatState(stationId))
        val monitor = ForegroundChatMentionMonitor(
            chat,
            FakeAuthRepository(AuthState(stationId, AuthStatus.SigningIn)),
            FakeSafetyRepository(visibleSafety()),
            FakeNotifications(stationId),
        )

        assertTrue(monitor.refresh(stationId))
        assertEquals(null, chat.refreshedStation)
    }

    @Test
    fun `a job cancelled for a newer start does not end the service`() = runTest {
        val stationId = StationId("sst")
        val notifications = FakeNotifications(stationId)
        var job: Job? = null
        // The newer start cancels this job after the refresh's last suspension, so the refresh still returns.
        val monitor = ForegroundChatMentionMonitor(
            FakeChatRepository(ChatState(stationId)),
            FakeAuthRepository(AuthState(stationId, AuthStatus.SignedIn, "Listener")),
            FakeSafetyRepository(visibleSafety()),
            notifications,
            notificationsBlocked = {
                job?.cancel()
                true
            },
        )
        assertTrue(monitor.refresh(stationId))
        var stops = 0

        job = launch(start = CoroutineStart.LAZY) {
            runChatMentionMonitor(
                monitor,
                stationId,
                notifications,
                Mutex(),
                coroutineContext.minusKey(Job),
                60_000L,
            ) { stops++ }
        }
        job.join()

        assertEquals(0, stops)
    }

    @Test
    fun `a new start refreshes only after the last one has left the shared monitor`() = runTest {
        val sst = StationId("sst")
        val dfm = StationId("dfm")
        val release = CompletableDeferred<Unit>()
        val restored = mutableListOf<StationId>()
        val auth = object : AuthRepository by FakeAuthRepository(AuthState(sst, AuthStatus.SigningIn)) {
            override suspend fun restoreSession(stationId: StationId) {
                restored += stationId
                if (stationId == sst) release.await()
            }
        }
        val notifications = FakeNotifications(sst)
        val shared = ForegroundChatMentionMonitor(
            FakeChatRepository(ChatState(sst)),
            auth,
            FakeSafetyRepository(visibleSafety()),
            notifications,
        )
        val lock = Mutex()
        fun start(stationId: StationId) = launch {
            runChatMentionMonitor(shared, stationId, notifications, lock, coroutineContext.minusKey(Job), 60_000L) {}
        }

        val first = start(sst)
        runCurrent()
        notifications.switchMonitorTo(dfm)
        val second = start(dfm)
        runCurrent()
        assertEquals(listOf(sst), restored)

        release.complete(Unit)
        first.cancel()
        runCurrent()
        assertEquals(listOf(sst, dfm), restored)
        second.cancel()
    }

    @Test
    fun `the permanent notification names a station as the catalogue does`() {
        BootstrapStationRepository().availableStations().forEach { station ->
            assertEquals(station.name, stationLabel(station.id))
        }
    }

    private fun visibleSafety() = CommunitySafetyState(
        ageGateStatus = AgeGateStatus.Adult,
        acceptedTermsVersion = "2026-07-18",
        communityContentVisible = true,
    )

    private class FakeChatRepository(initial: ChatState) : ChatRepository {
        private val state = MutableStateFlow(initial)
        var refreshedStation: StationId? = null

        override fun observeChat(stationId: StationId): Flow<ChatState> = state

        override fun observeCachedChat(stationId: StationId): Flow<ChatState> = state

        override suspend fun refresh(stationId: StationId) {
            refreshedStation = stationId
        }

        override suspend fun sendMessage(stationId: StationId, message: String) = Unit

        override suspend fun loadEmoticons(stationId: StationId) = Unit
    }

    private class FakeAuthRepository(initial: AuthState) : AuthRepository {
        var restoredStation: StationId? = null
        var verifications = 0
        var stationEndsSession = false
        private val state = MutableStateFlow(initial)

        override fun observeAuth(stationId: StationId): Flow<AuthState> = state

        override suspend fun verifySession(stationId: StationId) {
            verifications++
            if (stationEndsSession) state.value = AuthState(stationId, AuthStatus.Expired)
        }

        override suspend fun restoreSession(stationId: StationId) {
            restoredStation = stationId
        }

        override suspend fun refreshChallenge(stationId: StationId) = Unit

        override suspend fun signIn(stationId: StationId, username: String, password: String, securityCode: String) = Unit

        override suspend fun signOut(stationId: StationId) = Unit
    }

    private class FakeSafetyRepository(private val state: CommunitySafetyState) : CommunitySafetyRepository {
        override fun observeSafety(): Flow<CommunitySafetyState> = flowOf(state)

        override fun observeReport(): Flow<AbuseReportState> = flowOf(AbuseReportState())

        override suspend fun submitAgeScreen(year: Int, month: Int, day: Int) = Unit

        override suspend fun acceptTerms() = Unit

        override suspend fun setCommunityContentVisible(visible: Boolean) = Unit

        override suspend fun acknowledgeMessageActionsHint() = Unit

        override suspend fun blockUser(stationId: StationId, displayName: String) = Unit

        override suspend fun unblockUser(stationId: StationId, displayName: String) = Unit

        override suspend fun beginReport(stationId: StationId, target: AbuseReportTarget) = Unit

        override suspend fun submitReport(submission: AbuseReportSubmission) = Unit

        override fun reportEmailComposerResult(opened: Boolean) = Unit

        override fun dismissReport() = Unit
    }

    private class FakeNotifications(stationId: StationId, monitorEnabled: Boolean = true) : CommunityNotificationRepository {
        private var settings = CommunityNotificationState(
            chatMentionStationIds = setOf(stationId),
            foregroundMonitorStationId = if (monitorEnabled) stationId else null,
        )
        val snapshots = mutableListOf<ChatMentionSnapshot>()

        override fun observeSettings(): Flow<CommunityNotificationState> = flowOf(settings)

        fun switchMonitorTo(stationId: StationId) {
            settings = CommunityNotificationState(
                chatMentionStationIds = settings.chatMentionStationIds + stationId,
                foregroundMonitorStationId = stationId,
            )
        }

        override suspend fun setChatMentionsEnabled(stationId: StationId, enabled: Boolean) = Unit

        override fun processChatSnapshot(snapshot: ChatMentionSnapshot) {
            snapshots += snapshot
        }
    }
}

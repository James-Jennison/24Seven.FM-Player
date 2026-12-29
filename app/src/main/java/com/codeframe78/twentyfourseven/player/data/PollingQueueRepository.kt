package com.codeframe78.twentyfourseven.player.data

import com.codeframe78.twentyfourseven.player.domain.QueueLoadStatus
import com.codeframe78.twentyfourseven.player.domain.QueueRepository
import com.codeframe78.twentyfourseven.player.domain.QueueState
import com.codeframe78.twentyfourseven.player.domain.StationId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

class PollingQueueRepository internal constructor(
    private val remote: QueueRemoteDataSource,
    private val pollIntervalMillis: Long = MINIMUM_POLL_INTERVAL_MILLIS,
    private val elapsedRealtimeMillis: () -> Long = { System.nanoTime() / 1_000_000 },
) : QueueRepository {
    private val states = ConcurrentHashMap<StationId, MutableStateFlow<QueueState>>()
    private val locks = ConcurrentHashMap<StationId, Mutex>()
    private val lastAttempts = ConcurrentHashMap<StationId, Long>()

    constructor() : this(PlayerQueueRemoteDataSource())

    init {
        require(pollIntervalMillis >= MINIMUM_POLL_INTERVAL_MILLIS)
    }

    override fun observeQueue(stationId: StationId): Flow<QueueState> = channelFlow {
        val state = state(stationId)
        if (state.value.status == QueueLoadStatus.Unavailable) {
            state.value = state.value.copy(status = QueueLoadStatus.Loading)
        }
        val forwarding = launch { state.collect { send(it) } }
        try {
            while (currentCoroutineContext().isActive) {
                refresh(stationId)
                // Another caller, or a queue read made to verify a request, may have moved the next allowed read.
                delay(millisUntilRead(stationId, pollIntervalMillis).takeIf { it > 0 } ?: pollIntervalMillis)
            }
        } finally {
            forwarding.cancel()
        }
    }

    override suspend fun refresh(stationId: StationId) {
        locks.getOrPut(stationId, ::Mutex).withLock {
            val now = elapsedRealtimeMillis()
            val lastAttempt = lastAttempts[stationId]
            if (lastAttempt != null && now - lastAttempt < MINIMUM_POLL_INTERVAL_MILLIS) return
            lastAttempts[stationId] = now
            val state = state(stationId)
            // Rows already on screen are left as they are: they are only marked stale when a read fails.
            if (state.value.status != QueueLoadStatus.Ready) {
                state.value = state.value.copy(
                    status = QueueLoadStatus.Loading,
                    errorMessage = null,
                    isStale = false,
                    notice = null,
                )
            }
            // A started read always finishes, even when its observer goes away: the result reaches the next
            // observer through the shared state, and the station still sees one read per interval.
            runCatching { withContext(NonCancellable) { remote.fetch(stationId) } }
                .onSuccess { payload ->
                    state.value = readyState(stationId, payload)
                }
                .onFailure {
                    if (state.value.status == QueueLoadStatus.Ready) {
                        state.value = state.value.copy(
                            isStale = true,
                            errorMessage = "Cached Queue data could not be refreshed.",
                            notice = null,
                        )
                    } else {
                        state.value = QueueState(
                            stationId = stationId,
                            status = QueueLoadStatus.Error,
                            errorMessage = "Queue and history could not be refreshed.",
                        )
                    }
                }
        }
    }

    override suspend fun refreshWhenAllowed(stationId: StationId) {
        val waitMillis = millisUntilRead(stationId, MINIMUM_POLL_INTERVAL_MILLIS)
        if (waitMillis > 0) {
            val state = state(stationId)
            // Not under the station lock, so as not to wait for a read in progress: the change has to be atomic.
            state.update { it.copy(notice = WAITING_NOTICE) }
            try {
                delay(waitMillis)
            } catch (cancellation: CancellationException) {
                state.update { it.copy(notice = null) }
                throw cancellation
            }
        }
        refresh(stationId)
    }

    /**
     * Takes a queue the Player has just read for another purpose, so that it is shown without a second read. It
     * counts as this interval's read.
     */
    internal suspend fun publish(stationId: StationId, payload: QueuePayload) {
        locks.getOrPut(stationId, ::Mutex).withLock {
            lastAttempts[stationId] = elapsedRealtimeMillis()
            state(stationId).value = readyState(stationId, payload)
        }
    }

    private fun readyState(stationId: StationId, payload: QueuePayload) = QueueState(
        stationId = stationId,
        status = QueueLoadStatus.Ready,
        upcoming = payload.upcoming.take(VISIBLE_TRACK_LIMIT),
        recentlyPlayed = payload.recentlyPlayed.take(VISIBLE_TRACK_LIMIT),
    )

    private fun millisUntilRead(stationId: StationId, intervalMillis: Long): Long =
        lastAttempts[stationId]?.let { it + intervalMillis - elapsedRealtimeMillis() }?.coerceAtLeast(0L) ?: 0L

    override suspend fun currentQueue(stationId: StationId): QueueState = state(stationId).value

    private fun state(stationId: StationId): MutableStateFlow<QueueState> =
        states.getOrPut(stationId) { MutableStateFlow(QueueState(stationId)) }

    internal companion object {
        const val MINIMUM_POLL_INTERVAL_MILLIS = 60_000L
        const val VISIBLE_TRACK_LIMIT = 30
        const val WAITING_NOTICE = "The queue can be read once a minute. It will refresh shortly."
    }
}

package com.codeframe78.twentyfourseven.player.domain

import kotlinx.coroutines.flow.Flow

enum class ListenerActivityLoadStatus { Idle, Loading, Ready, Error }

enum class MembershipTier { Unknown, Standard, Vip, Rip }

enum class RequestReadiness { Unknown, Ready, Waiting }

data class RequestHistoryEntry(
    val position: Int,
    val trackSummary: String,
    val requestedAtLabel: String,
    val albumTitle: String? = null,
    val albumId: String? = null,
    val artworkUrl: String? = null,
)

data class ListenerActivityState(
    val stationId: StationId,
    val status: ListenerActivityLoadStatus = ListenerActivityLoadStatus.Idle,
    val membershipTier: MembershipTier = MembershipTier.Unknown,
    val requestReadiness: RequestReadiness = RequestReadiness.Unknown,
    val waitMinutes: Int? = null,
    val recentRequests: List<RequestHistoryEntry> = emptyList(),
    val errorMessage: String? = null,
    /** The member's station rank as the station words it, such as an administrator's title. */
    val rankTitle: String? = null,
    /** Seconds until the listener's earliest queued request should start, when one is queued. */
    val queuedRequestWaitSeconds: Int? = null,
    /** The device's monotonic clock when this was read, so the waits above can be counted down from it. */
    val loadedAtElapsedMillis: Long? = null,
) {
    /** The request wait left at [nowElapsedMillis], in whole minutes; zero once the reported wait has passed. */
    fun remainingWaitMinutes(nowElapsedMillis: Long): Int? = waitMinutes?.let { reported ->
        (reported - ageMillis(nowElapsedMillis) / 60_000L).coerceAtLeast(0L).toInt()
    }

    /** Seconds until the queued request should start, or null once that time is more than a minute past. */
    fun remainingQueuedWaitSeconds(nowElapsedMillis: Long): Int? = queuedRequestWaitSeconds?.let { reported ->
        val left = reported - ageMillis(nowElapsedMillis) / 1_000L
        if (left < -60L) null else left.coerceAtLeast(0L).toInt()
    }

    private fun ageMillis(nowElapsedMillis: Long): Long =
        loadedAtElapsedMillis?.let { (nowElapsedMillis - it).coerceAtLeast(0L) } ?: 0L
}

interface ListenerActivityRepository {
    fun observeActivity(stationId: StationId): Flow<ListenerActivityState>
    suspend fun refresh(stationId: StationId)
    suspend fun clear(stationId: StationId)
}

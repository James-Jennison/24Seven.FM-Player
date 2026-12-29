package com.codeframe78.twentyfourseven.player.domain

import kotlinx.coroutines.flow.Flow

enum class QueueLoadStatus { Unavailable, Loading, Ready, Error }

data class QueueTrack(
    val position: Int,
    val displayTitle: String,
    val songId: String? = null,
    val albumId: String? = null,
    val artistName: String? = null,
    val albumTitle: String? = null,
    val durationLabel: String? = null,
    val artworkUrl: String? = null,
    val requesterName: String? = null,
    val requestMessage: String? = null,
)

data class HistoryTrack(
    val displayTitle: String,
    val songId: String? = null,
    val albumId: String? = null,
    val artistName: String? = null,
    val albumTitle: String? = null,
    val durationLabel: String? = null,
    val artworkUrl: String? = null,
    val requesterName: String? = null,
    val requestMessage: String? = null,
)

data class QueueState(
    val stationId: StationId,
    val status: QueueLoadStatus = QueueLoadStatus.Unavailable,
    val upcoming: List<QueueTrack> = emptyList(),
    val recentlyPlayed: List<HistoryTrack> = emptyList(),
    val errorMessage: String? = null,
    val isStale: Boolean = false,
    /** Why a refresh the listener asked for has not happened yet. */
    val notice: String? = null,
)

interface QueueRepository {
    fun observeQueue(stationId: StationId): Flow<QueueState>
    suspend fun refresh(stationId: StationId)

    /** A refresh the listener asked for: it says so while it has to wait, then reads as soon as it may. */
    suspend fun refreshWhenAllowed(stationId: StationId) = refresh(stationId)
    suspend fun currentQueue(stationId: StationId): QueueState
}

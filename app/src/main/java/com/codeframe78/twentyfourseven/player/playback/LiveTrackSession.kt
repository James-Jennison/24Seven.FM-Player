package com.codeframe78.twentyfourseven.player.playback

import com.codeframe78.twentyfourseven.player.domain.NowPlayingDetailsRepository
import com.codeframe78.twentyfourseven.player.domain.NowPlayingState
import com.codeframe78.twentyfourseven.player.domain.Station
import com.codeframe78.twentyfourseven.player.domain.StationId
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The track the stream says is on air, and the station's details for it. The details are read once, then again a
 * few times while the read fails or the station still describes another track.
 */
internal class LiveTrackSession(
    private val scope: CoroutineScope,
    private val details: NowPlayingDetailsRepository,
    private val isStillPlaying: (StationId) -> Boolean,
    private val onUpdate: (NowPlayingState) -> Unit,
) {
    private var current: NowPlayingState? = null
    private var detailsJob: Job? = null

    /** Returns false when the stream repeats the title already on air. */
    fun onStreamTitle(nowPlaying: NowPlayingState): Boolean {
        val stationId = nowPlaying.stationId ?: return false
        val title = nowPlaying.displayTitle ?: return false
        if (current?.stationId == stationId && current?.displayTitle == title) return false
        detailsJob?.cancel()
        current = nowPlaying
        onUpdate(nowPlaying)
        detailsJob = scope.launch { readDetails(stationId, title, nowPlaying) }
        return true
    }

    /** Shows the track again after the player's items were replaced with ones that only name the station. */
    fun reapply() {
        current?.let(onUpdate)
    }

    fun clear() {
        detailsJob?.cancel()
        current = null
    }

    private suspend fun readDetails(stationId: StationId, title: String, streamed: NowPlayingState) {
        var shown = streamed
        repeat(DETAIL_ATTEMPTS) { attempt ->
            if (attempt > 0) delay(DETAIL_RETRY_MILLIS * attempt)
            val found = try {
                details.fetchNowPlaying(stationId)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                null
            }
            if (!isStillPlaying(stationId)) return
            if (found != null) {
                val enriched = shown.withStationDetails(found)
                if (enriched != shown) {
                    shown = enriched
                    current = enriched
                    onUpdate(enriched)
                }
                if (found.describes(title)) return
            }
        }
    }

    internal companion object {
        const val DETAIL_ATTEMPTS = 4
        /** The official feed asks to be read no more than every ten seconds. */
        const val DETAIL_RETRY_MILLIS = 10_000L
    }
}

/** The track's own cover, or the station's picture: never the cover left over from the previous track. */
internal fun sessionArtworkUrl(nowPlaying: NowPlayingState, stations: List<Station>): String? =
    preferredArtworkUrl(nowPlaying.artworkUrl, stations.firstOrNull { it.id == nowPlaying.stationId }?.logoUrl)

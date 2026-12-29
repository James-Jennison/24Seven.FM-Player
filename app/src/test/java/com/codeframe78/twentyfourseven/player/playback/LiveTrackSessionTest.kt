package com.codeframe78.twentyfourseven.player.playback

import com.codeframe78.twentyfourseven.player.data.BootstrapStationRepository
import com.codeframe78.twentyfourseven.player.domain.NowPlayingDetailsRepository
import com.codeframe78.twentyfourseven.player.domain.NowPlayingState
import com.codeframe78.twentyfourseven.player.domain.StationId
import java.io.IOException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LiveTrackSessionTest {
    private val station = StationId("sst")
    private val stations = BootstrapStationRepository().availableStations()
    private val streamed = NowPlayingState(station, displayTitle = "Composer - Opening")
    private val matching = NowPlayingState(station, track = "Opening", artworkUrl = "https://example.test/opening.jpg")
    private val previous = NowPlayingState(
        station,
        track = "Finale",
        artworkUrl = "https://example.test/finale.jpg",
        listenerCount = 7,
    )

    @Test
    fun `a new title without live art shows the station logo`() {
        assertEquals(stations.first { it.id == station }.logoUrl, sessionArtworkUrl(streamed, stations))
        assertEquals(matching.artworkUrl, sessionArtworkUrl(streamed.copy(artworkUrl = matching.artworkUrl), stations))
    }

    @Test
    fun `a failed details read is retried and then enriches the track`() = runTest {
        val updates = mutableListOf<NowPlayingState>()
        val source = Details(null, matching, failFirst = true)
        val session = session(source, updates)

        assertTrue(session.onStreamTitle(streamed))
        runCurrent()
        assertEquals(1, source.calls)
        assertEquals(listOf(streamed), updates)

        advanceUntilIdle()

        assertEquals(matching.artworkUrl, updates.last().artworkUrl)
        assertEquals(2, source.calls)
    }

    @Test
    fun `another track's artwork is not applied while the station catches up`() = runTest {
        val updates = mutableListOf<NowPlayingState>()
        val source = Details(previous, matching)
        session(source, updates).onStreamTitle(streamed)

        advanceUntilIdle()

        assertTrue(updates.none { it.artworkUrl == previous.artworkUrl })
        assertEquals(matching.artworkUrl, updates.last().artworkUrl)
        assertEquals(2, source.calls)
    }

    @Test
    fun `retries are bounded`() = runTest {
        val source = Details(previous)
        session(source, mutableListOf()).onStreamTitle(streamed)

        advanceUntilIdle()

        assertEquals(LiveTrackSession.DETAIL_ATTEMPTS, source.calls)
    }

    @Test
    fun `a repeated title is ignored but the track can be shown again`() = runTest {
        val updates = mutableListOf<NowPlayingState>()
        val session = session(Details(matching), updates)
        session.onStreamTitle(streamed)
        advanceUntilIdle()
        val enriched = updates.last()

        assertFalse(session.onStreamTitle(streamed))
        updates.clear()
        session.reapply()

        assertEquals(listOf(enriched), updates)
    }

    private fun TestScope.session(source: Details, updates: MutableList<NowPlayingState>) =
        LiveTrackSession(this, source, { true }) { updates += it }

    private class Details(
        private vararg val answers: NowPlayingState?,
        private val failFirst: Boolean = false,
    ) : NowPlayingDetailsRepository {
        var calls = 0

        override suspend fun fetchNowPlaying(stationId: StationId): NowPlayingState? {
            val call = calls++
            if (call == 0 && failFirst) throw IOException("offline")
            return answers[minOf(call, answers.lastIndex)]
        }
    }
}

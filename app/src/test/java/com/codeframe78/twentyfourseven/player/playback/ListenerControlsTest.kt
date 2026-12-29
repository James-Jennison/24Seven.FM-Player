package com.codeframe78.twentyfourseven.player.playback

import com.codeframe78.twentyfourseven.player.data.BootstrapStationRepository
import com.codeframe78.twentyfourseven.player.domain.PlaybackController
import com.codeframe78.twentyfourseven.player.domain.PlaybackState
import com.codeframe78.twentyfourseven.player.domain.PlaybackStatus
import com.codeframe78.twentyfourseven.player.domain.Station
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ListenerControlsTest {
    @Test
    fun `the first tap stops audio that a new controller has not reported yet`() = runTest {
        val controller = ConnectingController()
        val controls = ListenerControls(BootstrapStationRepository(), { controller }, scope = backgroundScope)

        controls.togglePlayback()
        runCurrent()
        assertEquals(0, controller.plays + controller.stops)

        controller.connect(PlaybackStatus.Playing)
        runCurrent()
        assertEquals(1, controller.stops)
        assertEquals(0, controller.plays)
    }

    @Test
    fun `the widget and tile show the service's state until a connected controller takes over`() = runTest {
        val created = MutableStateFlow<PlaybackController?>(null)
        val service = MutableStateFlow(PlaybackState(status = PlaybackStatus.Playing))
        val seen = mutableListOf<PlaybackState>()
        backgroundScope.launch { surfacePlaybackState(created, service).toList(seen) }
        runCurrent()
        assertEquals(listOf(PlaybackStatus.Playing), seen.map { it.status })

        val controller = ConnectingController()
        created.value = controller
        runCurrent()
        // Its default idle state is not an answer, so nothing changes until it has connected.
        assertEquals(listOf(PlaybackStatus.Playing), seen.map { it.status })

        controller.connect(PlaybackStatus.Buffering)
        runCurrent()
        assertEquals(PlaybackStatus.Buffering, seen.last().status)
    }

    private class ConnectingController : PlaybackController {
        private val connected = CompletableDeferred<Unit>()
        private val current = MutableStateFlow(PlaybackState())
        override val state: StateFlow<PlaybackState> = current
        var plays = 0
        var stops = 0

        fun connect(status: PlaybackStatus) {
            current.value = PlaybackState(status = status)
            connected.complete(Unit)
        }

        override suspend fun awaitReady() = connected.await()
        override fun selectStation(station: Station) = Unit
        override fun play() {
            plays++
        }
        override fun pause() = Unit
        override fun stop() {
            stops++
        }
        override fun setSleepTimer(durationMillis: Long) = Unit
        override fun cancelSleepTimer() = Unit
    }
}

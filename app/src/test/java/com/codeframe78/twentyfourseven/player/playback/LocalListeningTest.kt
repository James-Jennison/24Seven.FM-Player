package com.codeframe78.twentyfourseven.player.playback

import androidx.media3.common.Player
import com.codeframe78.twentyfourseven.player.domain.PlaybackStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalListeningTest {
    private val castIntents = mutableListOf<Boolean>()
    private val listening = LocalListening(castIntents::add)

    @Test
    fun `stop reaches this device even when the cast session handles it`() {
        val stopped = mutableListOf<String>()

        listening.stop(stopCast = { stopped.add("cast") }, stopLocal = { stopped.add("local") })

        assertEquals(listOf("cast", "local"), stopped)
        assertTrue(listening.isStopped)
    }

    @Test
    fun `a pause outside the app or the sleep timer leaves nothing for cast to start`() {
        listening.play()
        listening.onPlayWhenReadyChanged(false)
        assertEquals(false, castIntents.last())

        listening.play()
        listening.onSleepTimerExpired { false }
        assertEquals(false, castIntents.last())
        assertFalse(listening.playRequested)
    }

    @Test
    fun `audio started or resumed outside the app is wanted`() {
        listening.onPlayingChanged(true)
        assertTrue(listening.playRequested)
        assertEquals(true, castIntents.last())

        listening.onStoppedElsewhere()
        assertFalse(listening.playRequested)

        listening.onPlayWhenReadyChanged(true)
        assertTrue(listening.playRequested)
    }

    @Test
    fun `a stopped player that keeps its error shows as idle`() {
        assertEquals(PlaybackStatus.Idle, status(Player.STATE_IDLE, hasError = true, isStopped = true))
        assertEquals(PlaybackStatus.Error, status(Player.STATE_IDLE, hasError = true))
    }

    @Test
    fun `recovery is shown while the service reconnects and after it gives up`() {
        assertEquals(PlaybackStatus.Connecting, status(Player.STATE_BUFFERING, recovery = RecoveryPhase.Reconnecting))
        assertEquals(
            PlaybackStatus.WaitingForNetwork,
            status(Player.STATE_BUFFERING, recovery = RecoveryPhase.WaitingForNetwork),
        )
        assertEquals(PlaybackStatus.Error, status(Player.STATE_IDLE, recovery = RecoveryPhase.Failed))
        assertEquals(PlaybackStatus.Paused, status(Player.STATE_ENDED))
    }

    private fun status(
        playbackState: Int,
        hasError: Boolean = false,
        isStopped: Boolean = false,
        recovery: RecoveryPhase = RecoveryPhase.None,
    ) = localPlaybackStatus(
        playbackState = playbackState,
        isPlaying = false,
        hasError = hasError,
        isStopped = isStopped,
        recovery = recovery,
        playRequested = !isStopped,
        isFallback = false,
    )
}

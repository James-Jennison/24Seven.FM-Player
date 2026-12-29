package com.codeframe78.twentyfourseven.player.playback

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.MediaBrowser
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import androidx.media3.session.SessionToken
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.Futures
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RadioPlaybackServiceTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    @Test
    fun sessionHidesFallbackNavigationAndReconnectsAfterServiceStop() {
        val serviceIntent = Intent(context, RadioPlaybackService::class.java)
        assertNotNull(context.startService(serviceIntent))

        connectController().useOnMainThread { controller ->
            val commands = controller.availableCommands
            assertNotNull(controller.sessionActivity)
            assertTrue(commands.contains(Player.COMMAND_PLAY_PAUSE))
            assertFalse(commands.contains(Player.COMMAND_SEEK_TO_NEXT))
            assertFalse(commands.contains(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM))
            assertFalse(commands.contains(Player.COMMAND_SEEK_TO_PREVIOUS))
            assertFalse(commands.contains(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM))
        }

        assertTrue(context.stopService(serviceIntent))
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()

        connectController().useOnMainThread { controller ->
            assertTrue(controller.availableCommands.contains(Player.COMMAND_PLAY_PAUSE))
        }
    }

    @Test
    fun mediaBrowserListsThePublicStationCatalog() {
        val serviceIntent = Intent(context, RadioPlaybackService::class.java)
        assertNotNull(context.startService(serviceIntent))
        val token = SessionToken(context, ComponentName(context, RadioPlaybackService::class.java))
        val browser = MediaBrowser.Builder(context, token).buildAsync()
            .get(CONNECTION_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        try {
            lateinit var rootFuture: ListenableFuture<androidx.media3.session.LibraryResult<androidx.media3.common.MediaItem>>
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                rootFuture = browser.getLibraryRoot(null)
            }
            val root = rootFuture.get(CONNECTION_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            assertTrue(root.resultCode == androidx.media3.session.LibraryResult.RESULT_SUCCESS)
            val rootItem = requireNotNull(root.value)
            lateinit var childrenFuture: ListenableFuture<androidx.media3.session.LibraryResult<com.google.common.collect.ImmutableList<androidx.media3.common.MediaItem>>>
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                childrenFuture = browser.getChildren(rootItem.mediaId, 0, 10, null)
            }
            val children = childrenFuture.get(CONNECTION_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            val stationItems = requireNotNull(children.value)

            assertTrue(children.resultCode == androidx.media3.session.LibraryResult.RESULT_SUCCESS)
            assertTrue(stationItems.size == 5)
            assertTrue(stationItems.all { it.mediaMetadata.isPlayable == true })
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync { browser.release() }
            context.stopService(serviceIntent)
        }
    }

    @Test
    fun mediaBrowserSearchIsAnswered() {
        val answered = CountDownLatch(1)
        var matches = -1
        val token = SessionToken(context, ComponentName(context, RadioPlaybackService::class.java))
        val browser = MediaBrowser.Builder(context, token)
            .setListener(
                object : MediaBrowser.Listener {
                    override fun onSearchResultChanged(
                        browser: MediaBrowser,
                        query: String,
                        itemCount: Int,
                        params: androidx.media3.session.MediaLibraryService.LibraryParams?,
                    ) {
                        matches = itemCount
                        answered.countDown()
                    }
                },
            )
            .buildAsync()
            .get(CONNECTION_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        try {
            InstrumentationRegistry.getInstrumentation().runOnMainSync { browser.search("adagio", null) }
            assertTrue(answered.await(CONNECTION_TIMEOUT_SECONDS, TimeUnit.SECONDS))
            assertTrue(matches == 1)
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync { browser.release() }
        }
    }

    /** A local one-second file stands in for a live stream that the server closes. */
    @Test
    fun anEndedStreamIsReopenedUntilStop() {
        val stream = java.io.File(context.cacheDir, "ending-stream.wav").apply { writeBytes(silentWav(seconds = 1)) }
        val controller = connectController()
        val loads = CountDownLatch(2)
        try {
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                controller.addListener(
                    object : Player.Listener {
                        override fun onPlaybackStateChanged(playbackState: Int) {
                            if (playbackState == Player.STATE_READY) loads.countDown()
                        }
                    },
                )
                controller.setMediaItem(
                    androidx.media3.common.MediaItem.Builder()
                        .setMediaId("sst:0")
                        .setUri(android.net.Uri.fromFile(stream))
                        .build(),
                )
                controller.prepare()
                controller.play()
            }
            assertTrue(loads.await(30L, TimeUnit.SECONDS))

            InstrumentationRegistry.getInstrumentation().runOnMainSync { controller.stop() }
            Thread.sleep(3_000L)
            var state = Player.STATE_BUFFERING
            var error: Any? = null
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                state = controller.playbackState
                error = controller.playerError
            }
            assertTrue(state == Player.STATE_IDLE)
            assertTrue(error == null)
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync { controller.release() }
            stream.delete()
        }
    }

    private fun silentWav(seconds: Int): ByteArray {
        val sampleRate = 8_000
        val dataSize = sampleRate * 2 * seconds
        return java.nio.ByteBuffer.allocate(44 + dataSize).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            .put("RIFF".toByteArray()).putInt(36 + dataSize).put("WAVE".toByteArray())
            .put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1)
            .putInt(sampleRate).putInt(sampleRate * 2).putShort(2).putShort(16)
            .put("data".toByteArray()).putInt(dataSize)
            .array()
    }

    @Test
    fun customCommandStartsTimerAndManualStopCancelsIt() {
        context.getSharedPreferences(SLEEP_TIMER_PREFERENCES_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        val controller = connectController()
        try {
            var supportsTimerCommands = false
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                supportsTimerCommands =
                    controller.availableSessionCommands.contains(SleepTimerSessionContract.setCommand) &&
                    controller.availableSessionCommands.contains(SleepTimerSessionContract.cancelCommand)
            }
            assertTrue(supportsTimerCommands)

            lateinit var commandResult: ListenableFuture<SessionResult>
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                commandResult = controller.sendCustomCommand(
                    SleepTimerSessionContract.setCommand,
                    SleepTimerSessionContract.setArguments(60_000L),
                )
            }
            assertTrue(commandResult.get(CONNECTION_TIMEOUT_SECONDS, TimeUnit.SECONDS).resultCode == SessionResult.RESULT_SUCCESS)
            assertTrue(awaitTimerState(controller) { it.isActive })

            InstrumentationRegistry.getInstrumentation().runOnMainSync { controller.stop() }
            assertTrue(awaitTimerState(controller) { !it.isActive })
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync { controller.release() }
            context.getSharedPreferences(SLEEP_TIMER_PREFERENCES_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        }
    }

    @Test
    fun castHandoffStopsLocalPlaybackWithoutCancellingTheTimer() {
        context.getSharedPreferences(SLEEP_TIMER_PREFERENCES_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        val controller = connectController()
        try {
            lateinit var timerResult: ListenableFuture<SessionResult>
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                timerResult = controller.sendCustomCommand(
                    SleepTimerSessionContract.setCommand,
                    SleepTimerSessionContract.setArguments(60_000L),
                )
            }
            assertTrue(timerResult.get(CONNECTION_TIMEOUT_SECONDS, TimeUnit.SECONDS).resultCode == SessionResult.RESULT_SUCCESS)
            assertTrue(awaitTimerState(controller) { it.isActive })

            lateinit var handoffResult: ListenableFuture<SessionResult>
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                handoffResult = controller.sendCustomCommand(
                    CastHandoffSessionContract.stopLocalPlaybackCommand,
                    Bundle.EMPTY,
                )
            }
            assertTrue(handoffResult.get(CONNECTION_TIMEOUT_SECONDS, TimeUnit.SECONDS).resultCode == SessionResult.RESULT_SUCCESS)
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            var timerStillActive = false
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                timerStillActive = SleepTimerSessionContract.state(controller.sessionExtras).isActive
            }
            assertTrue(timerStillActive)
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                controller.sendCustomCommand(SleepTimerSessionContract.cancelCommand, Bundle.EMPTY)
                controller.release()
            }
            context.getSharedPreferences(SLEEP_TIMER_PREFERENCES_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        }
    }

    @Test
    fun activeTimerRestoresWhenPlaybackServiceIsRecreated() {
        val serviceIntent = Intent(context, RadioPlaybackService::class.java)
        val preferences = context.getSharedPreferences(SLEEP_TIMER_PREFERENCES_NAME, Context.MODE_PRIVATE)
        preferences.edit().clear().commit()
        assertNotNull(context.startService(serviceIntent))
        val firstController = connectController()
        try {
            lateinit var commandResult: ListenableFuture<SessionResult>
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                commandResult = firstController.sendCustomCommand(
                    SleepTimerSessionContract.setCommand,
                    SleepTimerSessionContract.setArguments(60_000L),
                )
            }
            assertTrue(commandResult.get(CONNECTION_TIMEOUT_SECONDS, TimeUnit.SECONDS).resultCode == SessionResult.RESULT_SUCCESS)
            assertTrue(awaitTimerState(firstController) { it.isActive })
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync { firstController.release() }
        }

        assertTrue(context.stopService(serviceIntent))
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()

        val restoredController = connectController()
        try {
            assertTrue(awaitTimerState(restoredController) { it.isActive && it.remainingMillis <= 60_000L })
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                restoredController.sendCustomCommand(SleepTimerSessionContract.cancelCommand, Bundle.EMPTY)
            }
            assertTrue(awaitTimerState(restoredController) { !it.isActive })
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync { restoredController.release() }
            preferences.edit().clear().commit()
        }
    }

    @Test
    fun timerExpiryPublishesExpiryAndClearsActiveState() {
        val preferences = context.getSharedPreferences(SLEEP_TIMER_PREFERENCES_NAME, Context.MODE_PRIVATE)
        preferences.edit().clear().commit()
        val expired = CountDownLatch(1)
        val controller = connectController(
            object : MediaController.Listener {
                @androidx.annotation.OptIn(markerClass = [UnstableApi::class])
                override fun onCustomCommand(
                    controller: MediaController,
                    command: androidx.media3.session.SessionCommand,
                    args: Bundle,
                ) = if (command == SleepTimerSessionContract.expiredCommand) {
                    expired.countDown()
                    Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                } else {
                    Futures.immediateFuture(SessionResult(SessionError.ERROR_NOT_SUPPORTED))
                }
            },
        )
        try {
            lateinit var commandResult: ListenableFuture<SessionResult>
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                commandResult = controller.sendCustomCommand(
                    SleepTimerSessionContract.setCommand,
                    SleepTimerSessionContract.setArguments(60_000L),
                )
            }
            assertTrue(commandResult.get(CONNECTION_TIMEOUT_SECONDS, TimeUnit.SECONDS).resultCode == SessionResult.RESULT_SUCCESS)
            assertTrue(awaitTimerState(controller) { it.isActive })
            assertTrue(expired.await(65L, TimeUnit.SECONDS))
            assertTrue(awaitTimerState(controller) { !it.isActive })
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync { controller.release() }
            preferences.edit().clear().commit()
        }
    }

    private fun connectController(
        listener: MediaController.Listener? = null,
    ): MediaController {
        val token = SessionToken(context, ComponentName(context, RadioPlaybackService::class.java))
        val builder = MediaController.Builder(context, token)
        if (listener != null) builder.setListener(listener)
        return builder.buildAsync()
            .get(CONNECTION_TIMEOUT_SECONDS, TimeUnit.SECONDS)
    }

    private fun MediaController.useOnMainThread(block: (MediaController) -> Unit) {
        try {
            InstrumentationRegistry.getInstrumentation().runOnMainSync { block(this) }
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync { release() }
        }
    }

    private fun awaitTimerState(
        controller: MediaController,
        predicate: (com.codeframe78.twentyfourseven.player.domain.SleepTimerState) -> Boolean,
    ): Boolean {
        repeat(50) {
            var matches = false
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                matches = predicate(SleepTimerSessionContract.state(controller.sessionExtras))
            }
            if (matches) return true
            Thread.sleep(100L)
        }
        return false
    }

    private companion object {
        const val CONNECTION_TIMEOUT_SECONDS = 10L
    }
}

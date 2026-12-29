package com.codeframe78.twentyfourseven.player.ui

import androidx.compose.foundation.lazy.LazyListState
import com.codeframe78.twentyfourseven.player.data.chatMentionNotificationsBlocked
import com.codeframe78.twentyfourseven.player.domain.SentChatMessage
import com.codeframe78.twentyfourseven.player.domain.StationId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ChatComposerTest {
    @Test
    fun `the counter counts what the station counts`() {
        assertEquals(261, stationChatLength("\uD83D\uDCAB".repeat(29)))
        assertEquals(5, stationChatLength("  caf\u00e9!  "))
    }

    @Test
    fun `a new row moves a reader on the newest line and leaves one reading older lines`() {
        val atNewest = ChatListMemory("a", 0)
        assertFalse(atNewest.follow(LazyListState(), "a", null))
        assertTrue(atNewest.follow(LazyListState(), "b", null))

        val readingOlder = ChatListMemory("a", 0)
        assertFalse(readingOlder.follow(LazyListState(firstVisibleItemIndex = 7), "b", null))
        // Their own message is always shown to them.
        assertTrue(readingOlder.follow(LazyListState(firstVisibleItemIndex = 7), "c", SentChatMessage(1, "mine")))
    }

    @Test
    fun `turning a mention switch on asks for notification permission`() {
        var requests = 0
        val changes = mutableListOf<Boolean>()
        val actions = CommunitySafetyActions(
            onSetChatMentionsEnabled = { _, enabled -> changes += enabled },
            onSetForegroundChatMentionMonitorEnabled = { _, enabled -> changes += enabled },
        ).requestingNotificationPermission { requests++ }

        actions.onSetChatMentionsEnabled(StationId("sst"), true)
        actions.onSetForegroundChatMentionMonitorEnabled(StationId("sst"), true)
        actions.onSetChatMentionsEnabled(StationId("sst"), false)
        actions.onSetForegroundChatMentionMonitorEnabled(StationId("sst"), false)

        assertEquals(2, requests)
        assertEquals(listOf(true, true, false, false), changes)
    }

    @Test
    fun `notifications are blocked when the app or the mention channel is off`() {
        assertTrue(chatMentionNotificationsBlocked(appNotificationsEnabled = false, channelImportance = null))
        assertTrue(chatMentionNotificationsBlocked(appNotificationsEnabled = true, channelImportance = 0))
        assertFalse(chatMentionNotificationsBlocked(appNotificationsEnabled = true, channelImportance = null))
        assertFalse(chatMentionNotificationsBlocked(appNotificationsEnabled = true, channelImportance = 3))
    }

    @Test
    fun `the privacy notice names the feed list the app reads from 24seven fm`() {
        assertTrue(File("../PRIVACY.md").readText().contains("https://24seven.fm/station-feeds.json"))
    }
}

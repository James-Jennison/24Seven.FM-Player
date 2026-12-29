package com.codeframe78.twentyfourseven.player.ui

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.staticCompositionLocalOf
import com.codeframe78.twentyfourseven.player.data.toStationChatWire
import com.codeframe78.twentyfourseven.player.domain.SentChatMessage
import com.codeframe78.twentyfourseven.player.domain.StationId

/** Keeps the unsent chat text where it outlives the Chat screen. */
internal val LocalChatDraftChange = staticCompositionLocalOf<(StationId, String) -> Unit> { { _, _ -> } }

/** The length the station counts: each character outside Latin-1 is sent as several. */
internal fun stationChatLength(draft: String): Int = draft.trim().toStationChatWire().length

/** What the chat list last showed, so a newer row can be told apart from a redraw. */
internal class ChatListMemory(private var headKey: String?, var sentSequence: Int) {
    /**
     * A list keeps the row it was showing when newer ones arrive above it. Someone reading the newest line, or
     * whose own message has just appeared, is taken to the new one; someone reading older lines is left there.
     */
    fun follow(listState: LazyListState, newHeadKey: String?, sent: SentChatMessage?): Boolean {
        val ownSend = (sent?.sequence ?: 0) != sentSequence
        if (!ownSend && newHeadKey == headKey) return false
        headKey = newHeadKey
        sentSequence = sent?.sequence ?: 0
        val follows = ownSend || (listState.firstVisibleItemIndex == 0 && !listState.isScrollInProgress)
        if (follows) listState.requestScrollToItem(0)
        return follows
    }
}

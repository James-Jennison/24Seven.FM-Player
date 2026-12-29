package com.codeframe78.twentyfourseven.player.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FavoriteTracksScreenLogicTest {
    @Test
    fun `the last loaded row moves down only while the ranking goes on`() {
        assertTrue(canMoveDown(index = 49, loaded = 50, hasMore = true))
        assertFalse(canMoveDown(index = 49, loaded = 50, hasMore = false))
        assertTrue(canMoveDown(index = 0, loaded = 50, hasMore = false))
        assertFalse(canMoveDown(index = -1, loaded = 50, hasMore = true))
    }

    @Test
    fun `a count without a stated total still says only part of the list is loaded`() {
        assertEquals("50 tracks loaded", favoriteCountLabel(50, 50, null, filtered = false, hasMore = true))
        assertEquals("2 matches in 50 tracks loaded", favoriteCountLabel(2, 50, null, filtered = true, hasMore = true))
        assertEquals("50 of 1500 tracks loaded", favoriteCountLabel(50, 50, 1500, filtered = false, hasMore = true))
        assertEquals("50 tracks", favoriteCountLabel(50, 50, null, filtered = false))
    }
}

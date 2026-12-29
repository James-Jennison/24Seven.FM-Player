package com.codeframe78.twentyfourseven.player.ui

import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SmileySizeTest {
    @Test
    fun `wide smileys move at the size they are shown`() {
        assertEquals(IntSize(132, 59), movingSmileySize(IntSize(132, 59)))
        assertEquals(IntSize(101, 45), movingSmileySize(IntSize(101, 45)))
    }

    @Test
    fun `large moving smileys stay within the memory limit and keep their shape`() {
        assertEquals(IntSize(100, 100), movingSmileySize(IntSize(192, 192)))
        val wide = movingSmileySize(IntSize(192, 85))
        assertTrue(wide.width * wide.height <= MAX_MOVING_AREA)
        assertEquals(192f / 85f, wide.width.toFloat() / wide.height, 0.05f)
        assertEquals(1, movingSmileySize(IntSize(100_000, 1)).height)
    }
}

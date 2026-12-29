package com.codeframe78.twentyfourseven.player.ui

import com.codeframe78.twentyfourseven.player.domain.MembersState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class OnlineCountsLabelTest {
    @Test
    fun `website visitors are not reported as listeners`() {
        val label = onlineCountsLabel(MembersState(visitors = 906, totalMembers = 5))

        assertEquals("906 visitors on the site · 0 members online · 5 members overall", label)
        assertFalse(label.contains("listening"))
    }
}

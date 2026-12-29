package com.codeframe78.twentyfourseven.player.data

import com.codeframe78.twentyfourseven.player.domain.PrivateMessageFolder
import com.codeframe78.twentyfourseven.player.domain.StationId
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StationPrivateMessagesRemoteDataSourceTest {
    private val station = StationId("sst")
    private val form = PrivateMessageForm(
        recipient = "Listener",
        subject = "",
        body = "",
        hiddenFields = listOf("u" to "57", "op" to "sendmsg"),
        saveCopyValue = "1",
    )

    @Test
    fun `sends one message and confirms it from the Sent folder`() = runTest {
        val pages = FakeStationPages { _, _, _ ->
            PrivateMessageFixtures.folderPage(firstSubject = "Hello", firstCorrespondent = "Listener")
        }

        val outcome = StationPrivateMessagesRemoteDataSource(pages).send(station, form, "Hello", "A short note")

        assertEquals(PrivateMessageSendOutcome.Sent, outcome)
        assertEquals(
            listOf("subject" to "Hello", "message" to "A short note", "savecopy" to "1", "u" to "57", "op" to "sendmsg"),
            pages.posted.single(),
        )
        assertEquals(
            listOf(
                "POST /modules.php?name=Private_Messages",
                "GET /modules.php?name=Private_Messages&folder=outbox&p=1",
            ),
            pages.requests,
        )
    }

    @Test
    fun `a message the Sent folder does not show is unconfirmed and is not sent again`() = runTest {
        val pages = FakeStationPages { _, _, _ -> PrivateMessageFixtures.folderPage(firstSubject = "Something else") }

        val outcome = StationPrivateMessagesRemoteDataSource(pages).send(station, form, "Hello", "A short note")

        assertEquals(PrivateMessageSendOutcome.Unconfirmed, outcome)
        assertEquals(1, pages.posted.size)
    }

    @Test
    fun `a 403 with a visitor home page ends the session and asks for sign-in`() = runTest {
        val pages = refusingPages(home = VISITOR_HOME)

        val failure = runCatching {
            StationPrivateMessagesRemoteDataSource(pages).loadFolder(station, PrivateMessageFolder.Inbox, 1)
        }.exceptionOrNull()

        assertTrue(failure is PrivateMessagesSignInRequiredException)
        assertTrue(pages.expired)
    }

    @Test
    fun `a 403 with a signed-in home page is a load error and keeps the session`() = runTest {
        val pages = refusingPages(home = MEMBER_HOME)

        val failure = runCatching {
            StationPrivateMessagesRemoteDataSource(pages).loadFolder(station, PrivateMessageFolder.Inbox, 1)
        }.exceptionOrNull()

        assertTrue(failure is StationHttpException)
        assertFalse(pages.expired)
    }

    @Test
    fun `a refused send ends the session only for a visitor`() = runTest {
        val visitor = refusingPages(home = VISITOR_HOME)
        val member = refusingPages(home = MEMBER_HOME)

        val signedOut = runCatching {
            StationPrivateMessagesRemoteDataSource(visitor).send(station, form, "Hello", "A short note")
        }.exceptionOrNull()
        val refused = runCatching {
            StationPrivateMessagesRemoteDataSource(member).send(station, form, "Hello", "A short note")
        }.exceptionOrNull()

        assertTrue(signedOut is PrivateMessagesSignInRequiredException)
        assertTrue(visitor.expired)
        assertTrue(refused is PrivateMessagesRefusedException)
        assertFalse(member.expired)
    }

    private fun refusingPages(home: String) = FakeStationPages { _, path, _ ->
        if (path == "/") home else throw StationHttpException(403)
    }

    @Test
    fun `a name the station does not know never addresses a message to someone else`() = runTest {
        // The station answers an unknown name with the signed-in member's own profile and form.
        val pages = FakeStationPages { _, path, _ ->
            if ("op=userinfo" in path) {
                "<html><body><a href=\"modules.php?name=Private_Messages&amp;file=index&amp;mode=post&amp;u=57\">PM</a></body></html>"
            } else {
                PrivateMessageFixtures.formPage(recipient = "Member")
            }
        }

        assertNull(StationPrivateMessagesRemoteDataSource(pages).messageForm(station, "NoSuchMember"))
    }

    @Test
    fun `a known member's profile leads to that member's message form`() = runTest {
        val pages = FakeStationPages { _, path, _ ->
            if ("op=userinfo" in path) {
                "<html><body><a href=\"modules.php?name=Private_Messages&amp;file=index&amp;mode=post&amp;u=4821\">PM</a></body></html>"
            } else {
                PrivateMessageFixtures.formPage(recipient = "Listener", memberNumber = "4821")
            }
        }

        val found = StationPrivateMessagesRemoteDataSource(pages).messageForm(station, "listener")

        assertEquals("Listener", found?.recipient)
        assertEquals("GET /modules.php?name=Private_Messages&file=index&mode=post&u=4821", pages.requests.last())
    }

    @Test
    fun `a profile page without a message link falls back to the profile card's member number`() = runTest {
        val pages = FakeStationPages { _, path, _ ->
            when {
                "op=userinfo" in path -> "<html><body><p>Forum profile</p></body></html>"
                "hoverCardAJAX" in path -> "{\"profile\":{\"id\":4821,\"username\":\"Listener\"}}"
                else -> PrivateMessageFixtures.formPage(recipient = "Listener", memberNumber = "4821")
            }
        }

        val found = StationPrivateMessagesRemoteDataSource(pages).messageForm(station, "Listener")

        assertEquals("Listener", found?.recipient)
        assertEquals("GET /modules.php?name=Private_Messages&file=index&mode=post&u=4821", pages.requests.last())
    }

    @Test
    fun `a message is posted in the form's character set`() = runTest {
        val latin = java.nio.charset.Charset.forName("windows-1252")
        val pages = FakeStationPages { _, path, _ ->
            when {
                "op=userinfo" in path ->
                    "<a href=\"modules.php?name=Private_Messages&amp;mode=post&amp;u=4821\">PM</a>"
                "mode=post" in path -> PrivateMessageFixtures.formPage(recipient = "Listener", memberNumber = "4821")
                else -> PrivateMessageFixtures.folderPage(firstSubject = "Hello", firstCorrespondent = "Listener")
            }
        }
        pages.declaredCharset = java.nio.charset.StandardCharsets.ISO_8859_1
        val source = StationPrivateMessagesRemoteDataSource(pages)

        val found = source.messageForm(station, "Listener")!!
        source.send(station, found, "Hello", "A short note")

        assertEquals(latin, found.charset)
        assertEquals(listOf(latin), pages.postedCharsets)
        // Accents and curly quotes fit; anything else goes as a reference, as a browser sends it.
        assertEquals("\u00e9 \u2019 &#128512;", numericReferences("\u00e9 \u2019 \uD83D\uDE00", latin))
    }

    private companion object {
        const val VISITOR_HOME = "<a href='/modules.php?name=Your_Account&op=new_user'>Register</a>"
        const val MEMBER_HOME = "<a href='/modules.php?name=Your_Account&op=logout'>Logout</a>"
    }
}

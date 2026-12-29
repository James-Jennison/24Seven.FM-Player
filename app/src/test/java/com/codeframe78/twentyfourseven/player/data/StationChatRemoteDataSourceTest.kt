package com.codeframe78.twentyfourseven.player.data

import com.codeframe78.twentyfourseven.player.domain.StationId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpCookie
import java.net.HttpURLConnection
import java.net.URI

class StationChatRemoteDataSourceTest {
    private val requested = mutableListOf<URI>()

    @Test
    fun `sends from a home page as large as the live stations serve`() = runTest {
        val messages = source(home = homePage(INPUT_FRAME, LIVE_HOME_PAGE_CHARACTERS)).send(stationId, "hello all")

        assertEquals("hello all", messages.single().messageText)
        assertEquals(listOf("/", VIEW_PATH, INPUT_PATH, VIEW_PATH), requested.map(URI::getPath))
    }

    @Test
    fun `reads a chat feed larger than the old limit`() = runTest {
        val messages = source(view = feed("hello all") + " ".repeat(200_000)).fetch(stationId)

        assertEquals("hello all", messages.single().messageText)
    }

    @Test
    fun `a signed-out chat form is reported as signed out and posts nothing`() = runTest {
        val error = failure { source(home = homePage(LOGIN_FRAME, 1_000)).send(stationId, "hello all") }

        assertTrue(error.toString(), error is ChatSendException.NotSignedIn)
        assertEquals(listOf("/"), requested.map(URI::getPath))
    }

    @Test
    fun `a home page that fails is reported as not posted`() = runTest {
        val error = failure { source(homeStatus = 500).send(stationId, "hello all") }

        assertTrue(error.toString(), error is ChatSendException.NotPosted)
        assertEquals(listOf("/"), requested.map(URI::getPath))
    }

    @Test
    fun `a post the feed does not show is reported as unconfirmed`() = runTest {
        val error = failure { source(view = feed("something else")).send(stationId, "hello all") }

        assertTrue(error.toString(), error is ChatSendException.NotConfirmed)
    }

    @Test
    fun `no saved session makes no request`() = runTest {
        val error = failure { source(signedIn = false).send(stationId, "hello all") }

        assertTrue(error.toString(), error is ChatSendException.NotSignedIn)
        assertFalse(requested.isNotEmpty())
    }

    @Test
    fun `an older identical line of the sender does not confirm a send`() = runTest {
        val old = feed("hello all", at = "29 Dec 26 - 10:00:00")

        val error = failure { source(viewBefore = old, view = old).send(stationId, "hello all") }

        assertTrue(error.toString(), error is ChatSendException.NotConfirmed)
    }

    @Test
    fun `a new row beside the older identical line confirms a send`() = runTest {
        val old = row("hello all", "29 Dec 26 - 10:00:00")
        val new = row("hello all", "29 Dec 26 - 10:05:00")

        val messages = source(viewBefore = page(old), view = page(new + old)).send(stationId, "hello all")

        assertEquals(2, messages.size)
    }

    @Test
    fun `a chat that cannot be read before posting posts nothing`() = runTest {
        val error = failure { source(viewBeforeStatus = 500).send(stationId, "hello all") }

        assertTrue(error.toString(), error is ChatSendException.NotPosted)
        assertEquals(listOf("/", VIEW_PATH), requested.map(URI::getPath))
    }

    @Test
    fun `a chat that cannot be read after posting is unconfirmed, not unsent`() = runTest {
        val error = failure { source(viewAfterStatus = 500).send(stationId, "hello all") }

        assertTrue(error.toString(), error is ChatSendException.NotConfirmed)
        assertEquals(1, requested.count { it.path == INPUT_PATH })
    }

    @Test
    fun `the signed-out chat form expires that station's session only`() = runTest {
        failure { source(home = homePage(LOGIN_FRAME, 1_000)).send(stationId, "hello all") }

        assertEquals(ProtectedSessionValidity.Expired, sessions.observeValidity(stationId).first())
        assertEquals(ProtectedSessionValidity.Unknown, sessions.observeValidity(StationId("afm")).first())
    }

    @Test
    fun `an unreadable chat form keeps the session`() = runTest {
        failure { source(home = homePage("<p>maintenance</p>", 1_000)).send(stationId, "hello all") }

        assertEquals(ProtectedSessionValidity.Active, sessions.observeValidity(stationId).first())
        assertEquals("Listener", sessions.displayName(stationId))
    }

    private suspend fun failure(block: suspend () -> Unit): Throwable =
        runCatching { block() }.exceptionOrNull() ?: throw AssertionError("The send did not fail")

    private var sessions = StationAuthSessionCoordinator(InMemoryAuthSessionStore())

    private fun source(
        home: String = homePage(INPUT_FRAME, 1_000),
        homeStatus: Int = 200,
        view: String = feed("hello all"),
        viewBefore: String = page(""),
        viewBeforeStatus: Int = 200,
        viewAfterStatus: Int = 200,
        signedIn: Boolean = true,
    ): StationChatRemoteDataSource {
        sessions = StationAuthSessionCoordinator(InMemoryAuthSessionStore())
        if (signedIn) {
            sessions.cookieManager(stationId, ORIGIN).cookieStore.add(
                URI(ORIGIN),
                HttpCookie("user", "test").apply { path = "/"; domain = URI(ORIGIN).host; secure = true },
            )
            // A signed-in station also has its account name saved.
            sessions.persistAuthenticated(stationId, ORIGIN, "Listener")
        }
        var posted = false
        var reads = 0
        return StationChatRemoteDataSource(sessions = sessions) { uri ->
            requested += uri
            when (uri.path) {
                "/" -> FakeConnection(uri, homeStatus, home)
                INPUT_PATH -> FakeConnection(uri, 200, "<html></html>").also { posted = true }
                // A plain fetch is a single read of the current feed.
                VIEW_PATH -> when {
                    posted -> FakeConnection(uri, viewAfterStatus, view)
                    reads++ == 0 && requested.first().path == "/" -> FakeConnection(uri, viewBeforeStatus, viewBefore)
                    else -> FakeConnection(uri, 200, view)
                }
                else -> throw IOException("Unexpected ${uri.path}")
            }
        }
    }

    private fun homePage(frame: String, characters: Int): String =
        "<html><body>$frame".let { it + "x".repeat((characters - it.length).coerceAtLeast(0)) }

    private fun feed(message: String, at: String = "29 Dec 26 - 10:00:00") = page(row(message, at))

    private fun page(rows: String) =
        """<html><head><title>ClearChat View</title></head><body class="station-sst view">$rows</body></html>"""

    private fun row(message: String, at: String) =
        """<div class="msg-row"><span class="nick">Listener:</span> <span class="say" title="Posted $at">$message</span></div>"""

    private class FakeConnection(uri: URI, private val status: Int, private val body: String) :
        HttpURLConnection(uri.toURL()) {
        override fun connect() = Unit
        override fun disconnect() = Unit
        override fun usingProxy() = false
        override fun getResponseCode() = status
        override fun getHeaderFields(): Map<String?, List<String>> = emptyMap()
        override fun getContentType() = "text/html; charset=ISO-8859-1"
        override fun getInputStream(): InputStream = ByteArrayInputStream(body.toByteArray(Charsets.ISO_8859_1))
    }

    private companion object {
        val stationId = StationId("sst")
        const val ORIGIN = "https://streamingsoundtracks.com/"
        const val INPUT_PATH = "/modules/ClearChat/block-files/input.php"
        const val VIEW_PATH = "/modules/ClearChat/block-files/view.php"
        const val INPUT_FRAME =
            "<iframe name=inputframe src='modules/ClearChat/block-files/input.php?username=Listener&userpw=test'></iframe>"
        const val LOGIN_FRAME = "<iframe name=inputframe src='modules/ClearChat/block-files/login.php'></iframe>"

        /** StreamingSoundtracks.com's signed-out home page on December 29, 2026. */
        const val LIVE_HOME_PAGE_CHARACTERS = 194_596
    }
}

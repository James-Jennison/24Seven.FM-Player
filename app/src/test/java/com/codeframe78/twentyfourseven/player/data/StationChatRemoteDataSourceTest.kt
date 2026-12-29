package com.codeframe78.twentyfourseven.player.data

import com.codeframe78.twentyfourseven.player.domain.StationId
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
        assertEquals(listOf("/", INPUT_PATH, VIEW_PATH), requested.map(URI::getPath))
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

    private suspend fun failure(block: suspend () -> Unit): Throwable =
        runCatching { block() }.exceptionOrNull() ?: throw AssertionError("The send did not fail")

    private fun source(
        home: String = homePage(INPUT_FRAME, 1_000),
        homeStatus: Int = 200,
        view: String = feed("hello all"),
        signedIn: Boolean = true,
    ): StationChatRemoteDataSource {
        val sessions = StationAuthSessionCoordinator(InMemoryAuthSessionStore())
        if (signedIn) {
            sessions.cookieManager(stationId, ORIGIN).cookieStore.add(
                URI(ORIGIN),
                HttpCookie("user", "test").apply { path = "/"; domain = URI(ORIGIN).host; secure = true },
            )
        }
        return StationChatRemoteDataSource(sessions = sessions) { uri ->
            requested += uri
            when (uri.path) {
                "/" -> FakeConnection(uri, homeStatus, home)
                INPUT_PATH -> FakeConnection(uri, 200, "<html></html>")
                VIEW_PATH -> FakeConnection(uri, 200, view)
                else -> throw IOException("Unexpected ${uri.path}")
            }
        }
    }

    private fun homePage(frame: String, characters: Int): String =
        "<html><body>$frame".let { it + "x".repeat((characters - it.length).coerceAtLeast(0)) }

    private fun feed(message: String) =
        """<div class="msg-row"><span class="nick">Listener:</span> <span class="say">$message</span></div>"""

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

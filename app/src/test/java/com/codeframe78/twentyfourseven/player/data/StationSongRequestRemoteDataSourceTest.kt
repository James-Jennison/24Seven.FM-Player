package com.codeframe78.twentyfourseven.player.data

import com.codeframe78.twentyfourseven.player.domain.RequestSearchField
import com.codeframe78.twentyfourseven.player.domain.RequestSearchTarget
import com.codeframe78.twentyfourseven.player.domain.RequestableTrack
import com.codeframe78.twentyfourseven.player.domain.RequestSuggestionMode
import com.codeframe78.twentyfourseven.player.domain.StationId
import com.codeframe78.twentyfourseven.player.domain.QueueTrack
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpCookie
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URL

class StationSongRequestRemoteDataSourceTest {
    @Test
    fun `optional message is posted once after accepted request`() = runTest {
        val store = InMemoryAuthSessionStore().apply {
            save(
                stationId,
                "streamingsoundtracks.com",
                listOf(HttpCookie("session", "protected").apply {
                    domain = "streamingsoundtracks.com"
                    path = "/"
                    secure = true
                }),
                "Listener",
            )
        }
        val connections = mutableListOf<FakeConnection>()
        val remote = StationSongRequestRemoteDataSource(
            sessionStore = store,
            requestQueueVerifier = queuedRequestVerifier,
        ) { uri ->
            when (connections.size) {
                0 -> FakeConnection(
                    uri.toURL(),
                    "",
                    status = HttpURLConnection.HTTP_MOVED_TEMP,
                    location = "http://www.streamingsoundtracks.com:80/modules.php?name=Album&action=writemessage&asin=B00005BG8G&id=2055716",
                )
                1 -> FakeConnection(
                    uri.toURL(),
                    """
                        Your request has successfully been delivered to the DJ application.
                        <form action="/modules.php?name=Album&amp;action=submitmessage&amp;asin=B00005BG8G&amp;id=2055716">
                          <textarea name="msg"></textarea>
                          <input name="send" type="submit" value="Send">
                          <input name="remLen" value="80" readonly>
                          <input name="messageToken" type="hidden" value="station-issued">
                        </form>
                    """.trimIndent(),
                )
                else -> FakeConnection(uri.toURL(), "Your message has been saved.")
            }.also(connections::add)
        }

        val result = remote.submit(
            stationId,
            RequestableTrack("B00005BG8G", "263260", "Just Testing", eligible = true),
            "Great choice!",
        )

        assertTrue(result is RequestSubmissionResult.Submitted)
        assertEquals(3, connections.size)
        assertEquals("GET", connections[0].requestMethod)
        assertTrue(connections[0].url.file.contains("songID=263260"))
        assertEquals(
            "https://streamingsoundtracks.com/modules.php?name=Album&asin=B00005BG8G",
            connections[0].capturedRequestProperties["Referer"],
        )
        assertEquals("https", connections[1].url.protocol)
        assertEquals("POST", connections[2].requestMethod)
        assertEquals(
            "/modules.php?name=Album&action=submitmessage&asin=B00005BG8G&id=2055716",
            connections[2].url.file,
        )
        assertEquals(
            "send=Send&remLen=67&messageToken=station-issued&msg=Great+choice%21",
            connections[2].postedBody.toString(Charsets.UTF_8.name()),
        )
        assertEquals(
            "https://streamingsoundtracks.com/modules.php?name=Album&action=writemessage&asin=B00005BG8G&id=2055716",
            connections[2].capturedRequestProperties["Referer"],
        )
        assertEquals("https://streamingsoundtracks.com", connections[2].capturedRequestProperties["Origin"])
    }

    @Test
    fun `random suggestions use the verified station parameters`() = runTest {
        val connections = mutableListOf<FakeConnection>()
        val response = """
            <table><tr>
              <td><a href="/modules.php?name=Req&amp;asin=ALBUM_1&amp;songID=12345"><img src="/modules/SAM/images/requestbutton_request.png"></a></td>
              <td><a href="/modules.php?name=Album&amp;asin=ALBUM_1"><img src="/images/cover/040/ALBUM_1.jpg"></a></td>
              <td><b>Example Album - Composer</b><br>8. Suggested Track (1:24)</td>
            </tr></table>
        """.trimIndent()
        val remote = StationSongRequestRemoteDataSource { uri ->
            FakeConnection(uri.toURL(), response).also(connections::add)
        }

        val random = remote.suggest(stationId, RequestSuggestionMode.Random)
        val leastPlayed = remote.suggest(stationId, RequestSuggestionMode.LeastPlayed)

        assertEquals("Suggested Track", random.tracks.single().title)
        assertEquals("Suggested Track", leastPlayed.tracks.single().title)
        assertTrue(connections[0].url.query.contains("random=1"))
        assertTrue(connections[1].url.query.contains("randomleast=1"))
        assertTrue(connections.all { it.url.query.contains("searchpgstart=1") })
    }

    @Test
    fun `all search modes preserve station result shapes and artist refinements`() = runTest {
        val connections = mutableListOf<FakeConnection>()
        val albumRow = """
            <table><tr><td><a href="/modules.php?name=Album&amp;asin=ALBUM_1">Example Album</a></td><td>2004</td></tr></table>
        """.trimIndent()
        val artistRow = """
            <table><tr><td><a href="/modules.php?name=Requests&amp;postartistsearch=true&amp;artist=Example+Composer">Example Composer</a></td><td>Soundtrack</td></tr></table>
        """.trimIndent()
        val remote = StationSongRequestRemoteDataSource { uri ->
            val response = when {
                uri.rawQuery.orEmpty().contains("postartistsearch=true") -> albumRow
                uri.rawQuery.orEmpty().contains("searchby=artist") -> artistRow
                uri.rawQuery.orEmpty().contains("searchby=genre") -> artistRow
                else -> albumRow
            }
            FakeConnection(uri.toURL(), response).also(connections::add)
        }

        val results = RequestSearchField.entries.associateWith { field ->
            remote.search(stationId, "Example", field).results.single()
        }
        val artistAlbums = remote.loadArtistAlbums(stationId, "Example Composer")

        assertEquals(RequestSearchTarget.Album("ALBUM_1"), results.getValue(RequestSearchField.Title).target)
        assertEquals(RequestSearchTarget.Album("ALBUM_1"), results.getValue(RequestSearchField.Album).target)
        assertEquals(
            RequestSearchTarget.Artist("Example Composer"),
            results.getValue(RequestSearchField.Artist).target,
        )
        assertEquals(
            RequestSearchTarget.Artist("Example Composer"),
            results.getValue(RequestSearchField.Genre).target,
        )
        assertEquals(RequestSearchTarget.Album("ALBUM_1"), artistAlbums.single().target)
        RequestSearchField.entries.forEachIndexed { index, field ->
            assertTrue(connections[index].url.query.contains("searchby=${field.wireValue}"))
        }
        assertTrue(connections.last().url.query.contains("postartistsearch=true"))
        assertTrue(connections.last().url.query.contains("artist=Example+Composer"))
    }

    @Test
    fun `optional message does not wait for the rest of a large accepted page`() = runTest {
        val store = sessionStore()
        val connections = mutableListOf<FakeConnection>()
        val acceptedPrefix = """
            Your request has successfully been delivered to the DJ application.
            <form action="/modules.php?name=Album&amp;action=submitmessage&amp;asin=B00005BG8G&amp;id=2055716">
              <textarea name="msg"></textarea>
              <input name="send" type="submit" value="Send">
              <input name="remLen" value="80" readonly>
            </form>
        """.trimIndent()
        val remote = StationSongRequestRemoteDataSource(
            sessionStore = store,
            requestQueueVerifier = queuedRequestVerifier,
        ) { uri ->
            when (connections.size) {
                0 -> FakeConnection(uri.toURL(), acceptedPrefix + "x".repeat(1_000_000))
                else -> FakeConnection(uri.toURL(), "Your message has been saved." + "x".repeat(1_000_000))
            }.also(connections::add)
        }

        val result = remote.submit(stationId, track(), "M10 Android app test")

        assertEquals(
            RequestSubmissionResult.Submitted(
                "The request is confirmed in Queue. The optional message was saved.",
            ),
            result,
        )
        assertEquals(2, connections.size)
        assertEquals("POST", connections[1].requestMethod)
    }

    @Test
    fun `site navigation form does not preempt the accepted request message form`() = runTest {
        val connections = mutableListOf<FakeConnection>()
        val response = """
            <form action="/modules.php?name=Search&amp;action=submitmessage"><input name="send" value="Send"></form>
            Your request has successfully been delivered to the DJ application.
            <form action="/modules.php?name=Album&amp;action=submitmessage&amp;asin=B00005BG8G&amp;id=2055716">
              <textarea name="msg"></textarea>
              <input name="send" type="submit" value="Send">
              <input name="remLen" value="80" readonly>
            </form>
        """.trimIndent()
        val remote = StationSongRequestRemoteDataSource(
            sessionStore = sessionStore(),
            requestQueueVerifier = queuedRequestVerifier,
        ) { uri ->
            when (connections.size) {
                0 -> FakeConnection(uri.toURL(), response)
                else -> FakeConnection(uri.toURL(), "Your message has been saved.")
            }.also(connections::add)
        }

        assertEquals(
            RequestSubmissionResult.Submitted(
                "The request is confirmed in Queue. The optional message was saved.",
            ),
            remote.submit(stationId, track(), "M10 Android app test"),
        )
        assertEquals(2, connections.size)
        assertEquals("POST", connections[1].requestMethod)
    }

    @Test
    fun `post success cooldown does not preempt the accepted request message form`() = runTest {
        val connections = mutableListOf<FakeConnection>()
        val response = """
            Request Wait: 60 Minutes
            Your request has successfully been delivered to the DJ application.
            <form action="/modules.php?name=Album&amp;action=submitmessage&amp;asin=B00005BG8G&amp;id=2055716">
              <textarea name="msg"></textarea>
              <input name="send" type="submit" value="Send">
              <input name="remLen" value="80" readonly>
            </form>
        """.trimIndent()
        val remote = StationSongRequestRemoteDataSource(
            sessionStore = sessionStore(),
            requestQueueVerifier = queuedRequestVerifier,
        ) { uri ->
            when (connections.size) {
                0 -> FakeConnection(uri.toURL(), response)
                else -> FakeConnection(uri.toURL(), "Your message has been saved.")
            }.also(connections::add)
        }

        assertTrue(remote.submit(stationId, track(), "M10 Android app test") is RequestSubmissionResult.Submitted)
        assertEquals(2, connections.size)
        assertEquals("POST", connections[1].requestMethod)
    }

    @Test
    fun `the redesigned acknowledgement with a send button is accepted and its message posted`() = runTest {
        val connections = mutableListOf<FakeConnection>()
        val remote = StationSongRequestRemoteDataSource(
            sessionStore = sessionStore(),
            requestQueueVerifier = queuedRequestVerifier,
        ) { uri ->
            when (connections.size) {
                0 -> FakeConnection(uri.toURL(), redesignedPage(REDESIGNED_ACKNOWLEDGEMENT))
                else -> FakeConnection(uri.toURL(), "Your message has been saved.")
            }.also(connections::add)
        }

        val result = remote.submit(stationId, track(), "Thanks")

        assertTrue(result is RequestSubmissionResult.Submitted)
        assertEquals(2, connections.size)
        assertEquals("POST", connections[1].requestMethod)
        assertEquals(
            "/modules.php?name=Album&action=submitmessage&asin=B00005BG8G&id=2084353",
            connections[1].url.file,
        )
        assertEquals("send=Send&remLen=74&msg=Thanks", connections[1].postedBody.toString(Charsets.UTF_8.name()))
    }

    @Test
    fun `a blank message posts nothing and other buttons on the form are never sent`() = runTest {
        val connections = mutableListOf<FakeConnection>()
        val page = redesignedPage(
            REDESIGNED_ACKNOWLEDGEMENT.replace("</form>", "<button name=\"preview\" value=\"1\">Preview</button></form>"),
        )
        val remote = StationSongRequestRemoteDataSource(
            sessionStore = sessionStore(),
            requestQueueVerifier = queuedRequestVerifier,
        ) { uri ->
            when (connections.size) {
                0, 1 -> FakeConnection(uri.toURL(), page)
                else -> FakeConnection(uri.toURL(), "Your message has been saved.")
            }.also(connections::add)
        }

        assertTrue(remote.submit(stationId, track(), "") is RequestSubmissionResult.Submitted)
        assertEquals(1, connections.size)

        assertTrue(remote.submit(stationId, track(), "Thanks") is RequestSubmissionResult.Submitted)
        assertEquals("send=Send&remLen=74&msg=Thanks", connections[2].postedBody.toString(Charsets.UTF_8.name()))
    }

    @Test
    fun `the redesigned acknowledgement without its message form is not accepted`() = runTest {
        val remote = StationSongRequestRemoteDataSource(sessionStore = sessionStore()) { uri ->
            FakeConnection(
                uri.toURL(),
                redesignedPage("<p>Your request has been sent to the DJ application.</p>"),
            )
        }

        assertTrue(runCatching { remote.submit(stationId, track(), "") }.exceptionOrNull() is IOException)
    }

    @Test
    fun `the station-wide wait in the page header is not read as a refusal`() = runTest {
        val remote = StationSongRequestRemoteDataSource(sessionStore = sessionStore()) { uri ->
            FakeConnection(uri.toURL(), redesignedPage("<h2>Something the Player does not know</h2>"))
        }

        val outcome = runCatching { remote.submit(stationId, track(), "") }

        assertTrue(outcome.exceptionOrNull() is IOException)
        assertTrue(outcome.getOrNull() !is RequestSubmissionResult.Rejected)
    }

    @Test
    fun `the request page's standing text is not read as a refusal`() = runTest {
        val standingText = """
            <section class="requests-intro"><h1>Request Music</h1>
              <div class="request-summary">
                <div class="request-stat"><span>Member Wait</span><strong>20 minutes</strong></div>
                <div class="request-stat"><span>VIP Wait</span><strong>1 minute</strong></div>
              </div>
              <p class="request-note">Request waits depend on queue length</p></section>
            <section class="requests-guidelines"><ul>
              <li>Choose an artist and album that are not already in the <a href="/q">queue</a>.</li>
            </ul></section>
        """.trimIndent()
        val remote = StationSongRequestRemoteDataSource(sessionStore = sessionStore()) { uri ->
            FakeConnection(uri.toURL(), redesignedPage(standingText))
        }

        val outcome = runCatching { remote.submit(stationId, track(), "") }

        assertEquals("Unrecognized station request confirmation", outcome.exceptionOrNull()?.message)
    }

    @Test
    fun `a later page of results is asked for by its start`() = runTest {
        val connections = mutableListOf<FakeConnection>()
        val page = """
            <div>248 artists in 3 pages: <a href="/modules.php?name=Requests&amp;searchpgstart=1">1</a> <b>2</b>
              <a href="/modules.php?name=Requests&amp;searchpgstart=193">3</a></div>
        """.trimIndent()
        val remote = StationSongRequestRemoteDataSource(sessionStore = sessionStore()) { uri ->
            FakeConnection(uri.toURL(), page).also(connections::add)
        }

        val result = remote.search(stationId, "john", RequestSearchField.Artist, start = 97)

        assertTrue(connections.single().url.query.contains("searchpgstart=97&"))
        assertEquals(248, result.totalResults)
        assertEquals(193, result.nextStart)
    }

    @Test
    fun `wait wording outside the header is still a refusal`() = runTest {
        val remote = StationSongRequestRemoteDataSource(sessionStore = sessionStore()) { uri ->
            FakeConnection(uri.toURL(), redesignedPage("<p>Request Wait 12 Minutes</p>"))
        }

        val result = remote.submit(stationId, track(), "")

        assertEquals(
            RequestSubmissionResult.Rejected("The station reports that this account must wait before requesting again."),
            result,
        )
    }

    @Test
    fun `sign-in wording elsewhere on an accepted page does not expire the session`() = runTest {
        val store = sessionStore()
        val connections = mutableListOf<FakeConnection>()
        val response = """
            <a href="/modules.php?name=Discord">Log in to the community Discord</a>
            Your request has successfully been delivered to the DJ application.
            <form action="/modules.php?name=Album&amp;action=submitmessage&amp;asin=B00005BG8G&amp;id=2055716">
              <textarea name="msg"></textarea>
              <input name="send" type="submit" value="Send">
              <input name="remLen" value="80" readonly>
            </form>
        """.trimIndent()
        val remote = StationSongRequestRemoteDataSource(
            sessionStore = store,
            requestQueueVerifier = queuedRequestVerifier,
        ) { uri -> FakeConnection(uri.toURL(), response).also(connections::add) }

        assertTrue(remote.submit(stationId, track(), "") is RequestSubmissionResult.Submitted)
        assertEquals("Listener", store.loadDisplayName(stationId))
    }

    @Test
    fun `sign-in prompt without an acknowledgement still requires authentication`() = runTest {
        val store = sessionStore()
        val remote = StationSongRequestRemoteDataSource(
            sessionStore = store,
            requestQueueVerifier = queuedRequestVerifier,
        ) { uri -> FakeConnection(uri.toURL(), "You must log in before you can request a track.") }

        assertEquals(RequestSubmissionResult.AuthenticationRequired, remote.submit(stationId, track(), ""))
        assertEquals(null, store.loadDisplayName(stationId))
    }

    @Test
    fun `message form without explicit request success is not posted`() = runTest {
        val connections = mutableListOf<FakeConnection>()
        val response = """
            <form action="/modules.php?name=Album&amp;action=submitmessage&amp;asin=B00005BG8G&amp;id=2055716">
              <textarea name="msg"></textarea>
              <input name="send" type="submit" value="Send">
              <input name="remLen" value="80" readonly>
            </form>
        """.trimIndent()
        val remote = StationSongRequestRemoteDataSource(sessionStore = sessionStore()) { uri ->
            FakeConnection(uri.toURL(), response).also(connections::add)
        }

        val failure = runCatching {
            remote.submit(stationId, track(), "M10 Android app test")
        }.exceptionOrNull()

        assertTrue(failure is IOException)
        assertEquals("Unrecognized station request confirmation", failure?.message)
        assertEquals(1, connections.size)
        assertEquals("GET", connections.single().requestMethod)
    }

    @Test
    fun `generic success text without the authenticated message form is not accepted`() = runTest {
        val connections = mutableListOf<FakeConnection>()
        val remote = StationSongRequestRemoteDataSource(sessionStore = sessionStore()) { uri ->
            FakeConnection(uri.toURL(), "Request successful").also(connections::add)
        }

        val failure = runCatching {
            remote.submit(stationId, track(), "M10 Android app test")
        }.exceptionOrNull()

        assertTrue(failure is IOException)
        assertEquals("Unrecognized station request confirmation", failure?.message)
        assertEquals(1, connections.size)
    }

    @Test
    fun `station acknowledgement without a queue match is not reported as submitted`() = runTest {
        val response = """
            Your request has successfully been delivered to the DJ application.
            <form action="/modules.php?name=Album&amp;action=submitmessage&amp;asin=B00005BG8G&amp;id=2055716">
              <textarea name="msg"></textarea>
              <input name="send" type="submit" value="Send">
              <input name="remLen" value="80" readonly>
            </form>
        """.trimIndent()
        val remote = StationSongRequestRemoteDataSource(
            sessionStore = sessionStore(),
            requestQueueVerifier = RequestQueueVerifier { _, _ -> RequestQueueVerification.NotVisible },
        ) { uri -> FakeConnection(uri.toURL(), response) }

        assertEquals(
            RequestSubmissionResult.Unconfirmed(
                "The station acknowledged the request, but it is not yet visible in Queue. It was not retried.",
            ),
            remote.submit(stationId, track(), ""),
        )
    }

    @Test
    fun `optional message is submitted before an unconfirmed queue check`() = runTest {
        val connections = mutableListOf<FakeConnection>()
        val response = """
            Your request has successfully been delivered to the DJ application.
            <form action="/modules.php?name=Album&amp;action=submitmessage&amp;asin=B00005BG8G&amp;id=2055716">
              <textarea name="msg"></textarea>
              <input name="send" type="submit" value="Send">
              <input name="remLen" value="80" readonly>
            </form>
        """.trimIndent()
        val remote = StationSongRequestRemoteDataSource(
            sessionStore = sessionStore(),
            requestQueueVerifier = RequestQueueVerifier { _, _ -> RequestQueueVerification.NotVisible },
        ) { uri ->
            val body = if (connections.isEmpty()) response else "Your message has been saved."
            FakeConnection(uri.toURL(), body).also(connections::add)
        }

        assertEquals(
            RequestSubmissionResult.Unconfirmed(
                "The station acknowledged the request, but it is not yet visible in Queue. " +
                    "It was not retried. The optional message was saved.",
            ),
            remote.submit(stationId, track(), "Great choice!"),
        )
        assertEquals(2, connections.size)
        assertEquals("POST", connections[1].requestMethod)
    }

    @Test
    fun `queue verification matches the current SST album and title shape`() = runTest {
        val verifier = StationRequestQueueVerifier(
            object : QueueRemoteDataSource {
                override suspend fun fetch(stationId: StationId) = QueuePayload(
                    upcoming = listOf(
                        QueueTrack(
                            position = 4,
                            displayTitle = "Just Testing",
                            albumId = "B00005BG8G",
                            artistName = "Example Composer",
                            albumTitle = "Example Album",
                        ),
                    ),
                    recentlyPlayed = emptyList(),
                )
            },
        )

        assertEquals(RequestQueueVerification.Queued, verifier.verify(stationId, track()))
    }

    @Test
    fun `queue verification hands over the queue it read`() = runTest {
        val payload = QueuePayload(upcoming = listOf(QueueTrack(1, "Other")), recentlyPlayed = emptyList())
        val received = mutableListOf<Pair<StationId, QueuePayload>>()
        val verifier = StationRequestQueueVerifier(
            remote = object : QueueRemoteDataSource {
                override suspend fun fetch(stationId: StationId) = payload
            },
            onQueueRead = { station, queue -> received += station to queue },
        )

        verifier.verify(stationId, track())

        assertEquals(listOf(stationId to payload), received)
    }

    @Test
    fun `large rejection page is classified before the response limit`() = runTest {
        val store = sessionStore()
        val connections = mutableListOf<FakeConnection>()
        val remote = StationSongRequestRemoteDataSource(sessionStore = store) { uri ->
            FakeConnection(
                uri.toURL(),
                "<h1>Request Failed</h1><p>This track was played recently.</p>" + "x".repeat(1_000_000),
            ).also(connections::add)
        }

        val result = remote.submit(stationId, track(), "M10 Android app test")

        assertTrue(result is RequestSubmissionResult.Rejected)
        assertEquals(1, connections.size)
    }

    @Test
    fun `indeterminate request does not guess message id or retry song`() = runTest {
        val store = sessionStore()
        val connections = mutableListOf<FakeConnection>()
        val remote = StationSongRequestRemoteDataSource(sessionStore = store) { uri ->
            FakeConnection(uri.toURL(), "", responseFailure = SocketTimeoutException("slow response"))
                .also(connections::add)
        }

        val failure = runCatching {
            remote.submit(stationId, track(), "M10 Android app test")
        }.exceptionOrNull()

        assertTrue(failure is SocketTimeoutException)
        assertEquals(1, connections.size)
        assertEquals("GET", connections[0].requestMethod)
        assertTrue(connections[0].url.file.contains("name=Req"))
    }

    private fun sessionStore() = InMemoryAuthSessionStore().apply {
        save(
            stationId,
            "streamingsoundtracks.com",
            listOf(HttpCookie("session", "protected").apply {
                domain = "streamingsoundtracks.com"
                path = "/"
                secure = true
            }),
            "Listener",
        )
    }

    /** The header figures every station page has carried since the November 2026 redesign, around [body]. */
    private fun redesignedPage(body: String) = """
        <html><body>
        <section class="np-header station-sst"><div class="np-center"><div class="np-stats td03">
          <div class="np-stat"><span class="np-stat-label">In Queue</span><strong>00h 16m</strong></div>
          <div class="np-stat"><span class="np-stat-label">Request Wait</span><a href="/modules.php?name=Requests"><strong>20m <small>· VIP 1m</small></strong></a></div>
        </div></div></section>
        $body
        </body></html>
    """.trimIndent()

    private fun track() = RequestableTrack("B00005BG8G", "263260", "Just Testing", eligible = true)

    private companion object {
        val queuedRequestVerifier = RequestQueueVerifier { _, _ -> RequestQueueVerification.Queued }
        val stationId = StationId("sst")
        const val REDESIGNED_ACKNOWLEDGEMENT = """
            <h2>Request Received</h2>
            <p>Your request has been sent to the DJ application. You can add a message while it waits in the queue.</p>
            <form action="/modules.php?name=Album&amp;action=submitmessage&amp;asin=B00005BG8G&amp;id=2084353" method="post">
              <textarea name="msg"></textarea>
              <button name="send" type="submit" value="Send">Send</button>
              <input name="remLen" type="text" value="80">
            </form>
        """
    }

    private class FakeConnection(
        url: URL,
        private val response: String,
        private val status: Int = HTTP_OK,
        private val location: String? = null,
        private val responseFailure: Exception? = null,
    ) : HttpURLConnection(url) {
        val postedBody = ByteArrayOutputStream()
        val capturedRequestProperties = mutableMapOf<String, String>()
        override fun connect() = Unit
        override fun disconnect() = Unit
        override fun usingProxy() = false
        override fun getResponseCode() = responseFailure?.let { throw it } ?: status
        override fun getContentType() = "text/html; charset=UTF-8"
        override fun getInputStream() = ByteArrayInputStream(response.toByteArray())
        override fun getOutputStream() = postedBody
        override fun getHeaderFields(): MutableMap<String?, MutableList<String>> = mutableMapOf()
        override fun getHeaderField(name: String?): String? = if (name.equals("Location", true)) location else null
        override fun setRequestProperty(key: String, value: String) {
            capturedRequestProperties[key] = value
        }
    }
}

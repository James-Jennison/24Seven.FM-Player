package com.codeframe78.twentyfourseven.player.data

import com.codeframe78.twentyfourseven.player.domain.RequestSearchField
import com.codeframe78.twentyfourseven.player.domain.RequestSearchResult
import com.codeframe78.twentyfourseven.player.domain.RequestSuggestionMode
import com.codeframe78.twentyfourseven.player.domain.RequestableTrack
import com.codeframe78.twentyfourseven.player.domain.RequestTrackIdentity
import com.codeframe78.twentyfourseven.player.domain.StationId
import com.codeframe78.twentyfourseven.player.domain.TrackRequestAvailabilityResolver
import com.codeframe78.twentyfourseven.player.domain.canonicalized
import com.codeframe78.twentyfourseven.player.domain.MAX_REQUEST_MESSAGE_CHARACTERS
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup
import java.io.IOException
import java.net.CookieManager
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets

internal sealed interface RequestSubmissionResult {
    data class Submitted(val message: String) : RequestSubmissionResult
    data class Unconfirmed(val message: String) : RequestSubmissionResult
    data class Rejected(val message: String) : RequestSubmissionResult
    data object AuthenticationRequired : RequestSubmissionResult
}

internal sealed interface RequestQueueVerification {
    data object Queued : RequestQueueVerification
    data object NotVisible : RequestQueueVerification
    data object Unavailable : RequestQueueVerification
}

internal fun interface RequestQueueVerifier {
    suspend fun verify(stationId: StationId, track: RequestableTrack): RequestQueueVerification
}

internal class StationRequestQueueVerifier(
    private val remote: QueueRemoteDataSource = PlayerQueueRemoteDataSource(),
    private val onQueueRead: suspend (StationId, QueuePayload) -> Unit = { _, _ -> },
) : RequestQueueVerifier {
    override suspend fun verify(
        stationId: StationId,
        track: RequestableTrack,
    ): RequestQueueVerification = runCatching {
        val payload = remote.fetchForVerification(stationId)
        onQueueRead(stationId, payload)
        val queued = payload.upcoming.any { candidate ->
            TrackRequestAvailabilityResolver.matches(
                track.identity,
                RequestTrackIdentity(
                    songId = candidate.songId,
                    albumId = candidate.albumId,
                    title = candidate.displayTitle,
                    artist = candidate.artistName,
                    albumTitle = candidate.albumTitle,
                ),
            )
        }
        if (queued) RequestQueueVerification.Queued else RequestQueueVerification.NotVisible
    }.getOrElse { RequestQueueVerification.Unavailable }
}

/** One page of search results. [nextStart] is null on the last page. */
internal data class RequestSearchPage(
    val results: List<RequestSearchResult>,
    val totalResults: Int? = null,
    val nextStart: Int? = null,
)

internal interface SongRequestRemoteDataSource {
    suspend fun search(
        stationId: StationId,
        query: String,
        field: RequestSearchField,
        start: Int = 1,
    ): RequestSearchPage
    suspend fun loadArtistAlbums(stationId: StationId, artistName: String): List<RequestSearchResult>
    suspend fun suggest(stationId: StationId, mode: RequestSuggestionMode): RequestAlbum
    suspend fun loadAlbum(stationId: StationId, albumId: String): RequestAlbum
    suspend fun submit(stationId: StationId, track: RequestableTrack, message: String): RequestSubmissionResult
}

internal class StationSongRequestRemoteDataSource(
    private val parser: SongRequestPageParser = SongRequestPageParser(),
    private val sessionStore: AuthSessionStore = InMemoryAuthSessionStore(),
    private val sessions: StationAuthSessionCoordinator = StationAuthSessionCoordinator(sessionStore),
    private val requestQueueVerifier: RequestQueueVerifier = UnavailableRequestQueueVerifier,
    private val connectionFactory: (URI) -> HttpURLConnection = {
        it.toURL().openConnection() as HttpURLConnection
    },
) : SongRequestRemoteDataSource {
    override suspend fun search(
        stationId: StationId,
        query: String,
        field: RequestSearchField,
        start: Int,
    ): RequestSearchPage = withContext(Dispatchers.IO) {
        require(start >= 1) { "Invalid result offset" }
        val origin = origin(stationId)
        val path = "/modules.php?name=Requests&searchfor=1&searchpgstart=$start" +
            "&searchby=${encode(field.wireValue)}&searchtext=${encode(query)}&search=Search"
        val html = request(stationId, URI(origin).resolve(path), authenticated = false).html
        val paging = parser.parsePaging(html, origin, start)
        RequestSearchPage(parser.parseSearch(html, origin), paging.totalResults, paging.nextStart)
    }

    override suspend fun loadArtistAlbums(
        stationId: StationId,
        artistName: String,
    ): List<RequestSearchResult> = withContext(Dispatchers.IO) {
        require(artistName.isNotBlank() && artistName.length <= MAX_ARTIST_NAME_LENGTH) {
            "Invalid artist name"
        }
        val origin = origin(stationId)
        val path = "/modules.php?name=Requests&postartistsearch=true&artist=${encode(artistName)}"
        parser.parseSearch(request(stationId, URI(origin).resolve(path), authenticated = false).html, origin)
    }

    override suspend fun loadAlbum(stationId: StationId, albumId: String): RequestAlbum =
        withContext(Dispatchers.IO) {
            require(albumId.matches(SAFE_ALBUM_ID)) { "Invalid album identifier" }
            val origin = origin(stationId)
            val page = request(
                stationId,
                URI(origin).resolve("/modules.php?name=Album&asin=${encode(albumId)}"),
                authenticated = false,
            )
            parser.parseAlbum(page.html, origin, albumId)
        }

    override suspend fun suggest(
        stationId: StationId,
        mode: RequestSuggestionMode,
    ): RequestAlbum = withContext(Dispatchers.IO) {
        val origin = origin(stationId)
        val path = "/modules.php?name=Requests&${mode.wireValue}=1&searchpgstart=1"
        parser.parseSuggestion(
            request(stationId, URI(origin).resolve(path), authenticated = false).html,
            origin,
        )
    }

    override suspend fun submit(
        stationId: StationId,
        track: RequestableTrack,
        message: String,
    ): RequestSubmissionResult = withContext(Dispatchers.IO) {
        require(track.eligible && track.songId.matches(NUMERIC_ID) && track.albumId.matches(SAFE_ALBUM_ID)) {
            "Track is not eligible for requests"
        }
        require(message.length <= MAX_REQUEST_MESSAGE_CHARACTERS) { "Request message is too long" }
        val origin = origin(stationId)
        val manager = authenticatedCookieManager(stationId, origin)
        if (manager.cookieStore.cookies.isEmpty()) return@withContext RequestSubmissionResult.AuthenticationRequired
        val page = request(
            stationId,
            URI(origin).resolve(
                "/modules.php?name=Req&asin=${encode(track.albumId)}&songID=${encode(track.songId)}",
            ),
            authenticated = true,
            cookieManager = manager,
            referer = URI(origin).resolve("/modules.php?name=Album&asin=${encode(track.albumId)}"),
            stopReadingWhen = { html -> containsTerminalRequestResponse(html, track.albumId) },
        )
        val messageForm = requestMessageForm(stationId, track.albumId, page)
        val submission = classifySubmission(page.html, hasAuthenticatedMessageForm = messageForm != null)
        if (submission == RequestSubmissionResult.AuthenticationRequired) {
            sessions.expire(stationId)
        }
        if (submission !is RequestSubmissionResult.Submitted) {
            return@withContext submission
        }

        // The station exposes the message form on its acknowledgement page. Submit it
        // immediately, just as the website does; Queue visibility is a later, separate
        // confirmation and must not suppress a valid optional message.
        val messageStatus = if (message.isBlank()) {
            null
        } else {
            postOptionalMessage(stationId, message, manager, checkNotNull(messageForm))
                ?: "The optional message could not be confirmed."
        }
        finalizeSubmission(stationId, track, messageStatus)
    }

    private suspend fun finalizeSubmission(
        stationId: StationId,
        track: RequestableTrack,
        messageStatus: String?,
    ): RequestSubmissionResult {
        val messageDetail = messageStatus?.let { " $it" }.orEmpty()
        return when (requestQueueVerifier.verify(stationId, track)) {
        RequestQueueVerification.Queued -> {
            RequestSubmissionResult.Submitted("The request is confirmed in Queue.$messageDetail")
        }
        RequestQueueVerification.NotVisible -> RequestSubmissionResult.Unconfirmed(
            "The station acknowledged the request, but it is not yet visible in Queue. " +
                "It was not retried.$messageDetail",
        )
        RequestQueueVerification.Unavailable -> RequestSubmissionResult.Unconfirmed(
            "The station acknowledged the request, but Queue could not be checked. " +
                "It was not retried.$messageDetail",
        )
        }
    }

    private fun requestMessageForm(
        stationId: StationId,
        albumId: String,
        page: AuthenticatedPage,
    ): RequestMessageForm? {
        val stationOrigin = URI(origin(stationId))
        val referer = runCatching { URI(page.finalUrl) }.getOrNull() ?: return null
        if (!isSameHttpsOrigin(referer, stationOrigin)) {
            return null
        }
        val form = Jsoup.parse(page.html, page.finalUrl).selectFirst(
            "form:has(textarea[name=msg]):has([name=send]):has([name=remLen])",
        ) ?: return null
        if (form.selectFirst("[name=send][value=Send]") == null) return null
        val action = runCatching { stationOrigin.resolve(form.attr("action")) }.getOrNull() ?: return null
        val expected = stationOrigin
        if (!isSameHttpsOrigin(action, expected)) {
            return null
        }
        val parameters = runCatching { queryParameters(action) }.getOrNull() ?: return null
        if (
            action.path != "/modules.php" || parameters["name"] != "Album" ||
            parameters["action"] != "submitmessage" || parameters["asin"] != albumId ||
            parameters["id"]?.matches(NUMERIC_ID) != true
        ) {
            return null
        }
        val fields = linkedMapOf<String, String>()
        // The stations' November 2026 pages submit the message with a "send" button rather than a submit input. No
        // other button is sent.
        form.select("input[name], button[name=send]").forEach { input ->
            if (!input.hasAttr("disabled") && (input.attr("type") !in setOf("checkbox", "radio") || input.hasAttr("checked"))) {
                fields.putIfAbsent(input.attr("name"), input.`val`())
            }
        }
        // "msg" is the textarea and is filled in when the message is posted.
        if ("send" !in fields || "remLen" !in fields) return null
        return RequestMessageForm(
            action = action,
            referer = referer,
            fields = fields,
        )
    }

    private fun postOptionalMessage(
        stationId: StationId,
        message: String,
        manager: CookieManager,
        form: RequestMessageForm,
    ): String? {
        val messageResult = runCatching {
            request(
                stationId,
                form.action,
                authenticated = true,
                cookieManager = manager,
                method = "POST",
                formFields = form.fields.toMutableMap().apply {
                    this["msg"] = message
                    this["send"] = "Send"
                    this["remLen"] = (MAX_REQUEST_MESSAGE_CHARACTERS - message.length).toString()
                },
                referer = form.referer,
                stopReadingWhen = { it.contains("message has been saved", ignoreCase = true) },
            )
        }.getOrNull()
        if (messageResult == null) return null
        val messageText = Jsoup.parse(messageResult.html).text().replace(Regex("\\s+"), " ").trim()
        return if (messageText.contains("log in", true) || messageText.contains("login", true)) {
            "The optional message was not added because the station sign-in expired."
        } else if (messageText.contains("message has been saved", true)) {
            "The optional message was saved."
        } else {
            "The optional message response was not recognized."
        }
    }

    private fun queryParameters(uri: URI): Map<String, String> = uri.rawQuery.orEmpty()
        .split('&')
        .mapNotNull { field ->
            if (field.isBlank()) return@mapNotNull null
            val separator = field.indexOf('=')
            val name = if (separator >= 0) field.substring(0, separator) else field
            val value = if (separator >= 0) field.substring(separator + 1) else ""
            URLDecoder.decode(name, StandardCharsets.UTF_8.name()) to
                URLDecoder.decode(value, StandardCharsets.UTF_8.name())
        }
        .toMap()

    /**
     * The words of a reply without the page's standing text. Since the stations' November 2026 redesign every page's
     * header carries a "Request Wait 20m" figure, the station-wide wait, and the request page states the member waits
     * and, in its guidelines, "not already in the queue". None of that is part of the reply.
     */
    private fun replyText(html: String): String =
        Jsoup.parse(html).also { it.select(STANDING_PAGE_TEXT).remove() }.text().replace(Regex("\\s+"), " ").trim()

    private fun classifySubmission(
        html: String,
        hasAuthenticatedMessageForm: Boolean,
    ): RequestSubmissionResult {
        val text = replyText(html)
        // The acknowledgement with its member-only message form is the strongest signal, so unrelated sign-in
        // wording elsewhere on the page must not turn a delivered request into an expired session.
        if (hasAuthenticatedMessageForm && ACCEPTANCE_PATTERNS.any { it.containsMatchIn(text) }) {
            return RequestSubmissionResult.Submitted(
                "The station acknowledged the request. Confirm it in Queue before requesting again.",
            )
        }
        if (text.contains("log in", true) || text.contains("login", true) && text.contains("request", true)) {
            return RequestSubmissionResult.AuthenticationRequired
        }
        val rejection = REJECTION_PATTERNS.firstOrNull { it.containsMatchIn(text) }
        if (rejection != null) {
            return RequestSubmissionResult.Rejected(
                rejectionMessage(rejection),
            )
        }
        throw IOException("Unrecognized station request confirmation")
    }

    private fun request(
        stationId: StationId,
        initialUri: URI,
        authenticated: Boolean,
        cookieManager: CookieManager? = null,
        method: String = "GET",
        formFields: Map<String, String> = emptyMap(),
        referer: URI? = null,
        stopReadingWhen: ((String) -> Boolean)? = null,
    ): AuthenticatedPage {
        var uri = initialUri
        var requestMethod = method
        var requestBody = formFields.takeIf { it.isNotEmpty() }
            ?.entries
            ?.joinToString("&") { (name, value) -> "${encode(name)}=${encode(value)}" }
            ?.toByteArray(StandardCharsets.UTF_8)
        repeat(MAX_REDIRECTS + 1) { redirectCount ->
            requireSameOrigin(stationId, uri)
            val connection = connectionFactory(uri)
            try {
                connection.connectTimeout = CONNECT_TIMEOUT_MILLIS
                connection.readTimeout = READ_TIMEOUT_MILLIS
                connection.instanceFollowRedirects = false
                connection.requestMethod = requestMethod
                connection.setRequestProperty("Accept", "text/html")
                connection.setRequestProperty("User-Agent", USER_AGENT)
                referer?.let { connection.setRequestProperty("Referer", it.toASCIIString()) }
                if (requestMethod == "POST") {
                    connection.setRequestProperty("Origin", "${uri.scheme}://${uri.host}")
                }
                if (authenticated) {
                    cookieManager?.get(uri, emptyMap())?.forEach { (name, values) ->
                        connection.setRequestProperty(name, values.joinToString("; "))
                    }
                }
                requestBody?.let { body ->
                    connection.doOutput = true
                    connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
                    connection.setFixedLengthStreamingMode(body.size)
                    connection.outputStream.use { it.write(body) }
                }
                val status = connection.responseCode
                if (authenticated && cookieManager != null) {
                    sessions.captureResponse(stationId, origin(stationId), uri, connection.headerFields)
                }
                if (status in REDIRECT_STATUSES) {
                    if (redirectCount == MAX_REDIRECTS) throw IOException("Too many station redirects")
                    uri = trustedRedirect(
                        stationId,
                        uri.resolve(connection.getHeaderField("Location") ?: throw IOException("Invalid redirect")),
                    )
                    if (status == 303 || requestMethod == "POST" && status in setOf(301, 302)) {
                        requestMethod = "GET"
                        requestBody = null
                    }
                    return@repeat
                }
                if (status !in 200..299) throw IOException("Station returned HTTP $status")
                val charset = responseCharset(connection.contentType)
                val html = connection.inputStream.bufferedReader(charset).use {
                    it.readBoundedUntil(MAX_RESPONSE_CHARACTERS, stopReadingWhen)
                }
                return AuthenticatedPage(html, uri.toASCIIString())
            } finally {
                connection.disconnect()
            }
        }
        throw IOException("Station request did not complete")
    }

    private fun authenticatedCookieManager(stationId: StationId, origin: String): CookieManager {
        return sessions.cookieManager(stationId, origin)
    }

    private fun requireSameOrigin(stationId: StationId, uri: URI) {
        val expected = URI(origin(stationId))
        if (uri.scheme != "https") throw IOException("Untrusted request scheme")
        if (uri.userInfo != null) throw IOException("Untrusted request authority")
        if (!uri.host.equals(expected.host, true)) throw IOException("Untrusted request host")
        if (effectivePort(uri) != effectivePort(expected)) throw IOException("Untrusted request port")
    }

    private fun trustedRedirect(stationId: StationId, redirect: URI): URI {
        val expected = URI(origin(stationId))
        val trustedHosts = setOf(expected.host, "www.${expected.host}")
        if (trustedHosts.none { it.equals(redirect.host, ignoreCase = true) }) return redirect
        if (
            (redirect.scheme == "http" && effectivePort(redirect) == 80) ||
            (redirect.scheme == "https" && effectivePort(redirect) == effectivePort(expected))
        ) {
            return URI(
                "https",
                null,
                expected.host,
                expected.port,
                redirect.path,
                redirect.query,
                redirect.fragment,
            )
        }
        return redirect
    }

    private fun isSameHttpsOrigin(candidate: URI, expected: URI): Boolean =
        candidate.scheme == "https" && candidate.host.equals(expected.host, true) &&
            effectivePort(candidate) == effectivePort(expected)

    private fun effectivePort(uri: URI): Int = when {
        uri.port >= 0 -> uri.port
        uri.scheme.equals("https", true) -> 443
        uri.scheme.equals("http", true) -> 80
        else -> -1
    }

    private fun responseCharset(contentType: String?): Charset =
        declaredCharset(contentType, StandardCharsets.ISO_8859_1)

    private fun containsCompleteMessageForm(html: String, albumId: String): Boolean {
        val form = Jsoup.parse(html).selectFirst(
            "form:has(textarea[name=msg]):has([name=send]):has([name=remLen])",
        ) ?: return false
        val action = runCatching { URI(form.attr("action")) }.getOrNull() ?: return false
        val parameters = runCatching { queryParameters(action) }.getOrNull() ?: return false
        return action.path == "/modules.php" &&
            parameters["name"] == "Album" &&
            parameters["action"] == "submitmessage" &&
            parameters["asin"] == albumId &&
            parameters["id"]?.matches(NUMERIC_ID) == true &&
            form.selectFirst("[name=send][value=Send]") != null
    }

    private fun containsTerminalRequestResponse(html: String, albumId: String): Boolean {
        val text = replyText(html)
        if (ACCEPTANCE_PATTERNS.any { it.containsMatchIn(text) } && containsCompleteMessageForm(html, albumId)) return true
        return TERMINAL_REJECTION_PATTERNS.any { it.containsMatchIn(text) }
    }

    private fun rejectionMessage(rejection: Regex): String = when (rejection.pattern) {
        "played recently" -> "The station reports this track was played recently."
        "already (?:in|on) the queue" -> "The station reports this track is already in the queue."
        WAIT_REJECTION ->
            "The station reports that this account must wait before requesting again."
        else -> "The station rejected this request. Check Queue before trying again."
    }

    private fun origin(stationId: StationId): String =
        ORIGINS[stationId.canonicalized()] ?: throw IOException("Unsupported station")
    private fun encode(value: String) = URLEncoder.encode(value, StandardCharsets.UTF_8.name())

    private companion object {
        const val USER_AGENT = "24Seven.FM-Player/0.1 (Android; official non-commercial client)"
        const val CONNECT_TIMEOUT_MILLIS = 15_000
        const val READ_TIMEOUT_MILLIS = 60_000
        const val MAX_RESPONSE_CHARACTERS = 1_000_000
        const val MAX_REDIRECTS = 5
        const val MAX_ARTIST_NAME_LENGTH = 200
        const val MAX_NOTICE_CHARACTERS = 240
        val SAFE_ALBUM_ID = Regex("[A-Za-z0-9_-]{1,64}")
        val NUMERIC_ID = Regex("\\d{1,20}")
        val REDIRECT_STATUSES = setOf(301, 302, 303, 307, 308)
        const val WAIT_REJECTION = "(?:request\\s+wait|cooldown|too soon to request|request limit)"
        const val STANDING_PAGE_TEXT = "section.np-header .np-stat, section.requests-intro, " +
            "section.requests-guidelines, section.requests-library-stats"
        val REJECTION_PATTERNS = listOf(
            Regex("request failed", RegexOption.IGNORE_CASE),
            Regex("played recently", RegexOption.IGNORE_CASE),
            Regex("cannot request", RegexOption.IGNORE_CASE),
            Regex("can only request", RegexOption.IGNORE_CASE),
            Regex("(?:request|track) (?:is )?not available", RegexOption.IGNORE_CASE),
            Regex("already (?:in|on) the queue", RegexOption.IGNORE_CASE),
            Regex(WAIT_REJECTION, RegexOption.IGNORE_CASE),
            Regex("not eligible", RegexOption.IGNORE_CASE),
        )
        val TERMINAL_REJECTION_PATTERNS = REJECTION_PATTERNS.filterNot {
            it.pattern == WAIT_REJECTION
        }
        val ACCEPTANCE_PATTERNS = listOf(
            Regex("request successful", RegexOption.IGNORE_CASE),
            Regex("request has successfully been delivered", RegexOption.IGNORE_CASE),
            Regex("request was successfully delivered", RegexOption.IGNORE_CASE),
            // The acknowledgement the stations have shown since their November 2026 redesign.
            Regex("request has been sent to the DJ application", RegexOption.IGNORE_CASE),
        )
        val ORIGINS = mapOf(
            StationId("sst") to "https://streamingsoundtracks.com/",
            StationId("1980s") to "https://1980s.fm/",
            StationId("afm") to "https://adagio.fm/",
            StationId("dfm") to "https://death.fm/",
            StationId("efm") to "https://entranced.fm/",
        )
    }

    private data object UnavailableRequestQueueVerifier : RequestQueueVerifier {
        override suspend fun verify(
            stationId: StationId,
            track: RequestableTrack,
        ): RequestQueueVerification = RequestQueueVerification.Unavailable
    }

    private data class RequestMessageForm(
        val action: URI,
        val referer: URI,
        val fields: Map<String, String>,
    )
}

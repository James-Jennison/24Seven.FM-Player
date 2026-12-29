package com.codeframe78.twentyfourseven.player.data

import com.codeframe78.twentyfourseven.player.domain.ChatEmoticonCatalog
import com.codeframe78.twentyfourseven.player.domain.ChatMessage
import com.codeframe78.twentyfourseven.player.domain.StationId
import com.codeframe78.twentyfourseven.player.domain.canonicalized
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.CookieManager
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

internal interface ChatRemoteDataSource {
    suspend fun fetch(stationId: StationId): List<ChatMessage>
    suspend fun send(stationId: StationId, message: String): List<ChatMessage>
    suspend fun fetchEmoticons(stationId: StationId): ChatEmoticonCatalog
}

/** Why a chat message was not sent, so the composer can say what happened instead of always blaming the sign-in. */
internal sealed class ChatSendException(message: String, cause: Throwable? = null) : IOException(message, cause) {
    /** No saved session, or the station answered with its signed-out chat form. Nothing was posted. */
    class NotSignedIn : ChatSendException("Station sign-in is required")

    /** The station's page could not be loaded or read, before anything was posted. */
    class NotPosted(cause: Throwable) : ChatSendException("Station chat form was unavailable", cause)

    /** The post was made, or may have been, but the station's chat did not show it. Sending again could repeat it. */
    class NotConfirmed(
        cause: Throwable? = null,
        /** Whether a later read of the chat shows the message after all. */
        val isShownIn: (List<ChatMessage>) -> Boolean = { false },
    ) : ChatSendException("Station did not confirm the message", cause)
}

internal class StationChatRemoteDataSource(
    private val sessionStore: AuthSessionStore = InMemoryAuthSessionStore(),
    private val responseParser: ChatResponseParser = ChatResponseParser(),
    private val postFormParser: ChatPostFormParser = ChatPostFormParser(),
    private val catalogParser: ChatEmoticonCatalogParser = ChatEmoticonCatalogParser(),
    private val sessions: StationAuthSessionCoordinator = StationAuthSessionCoordinator(sessionStore),
    private val connectionFactory: (URI) -> HttpURLConnection = { it.toURL().openConnection() as HttpURLConnection },
) : ChatRemoteDataSource {
    override suspend fun fetch(stationId: StationId): List<ChatMessage> = withContext(Dispatchers.IO) {
        val origin = origin(stationId)
        readChat(stationId, URI(origin).resolve(VIEW_PATH))
    }

    override suspend fun send(stationId: StationId, message: String): List<ChatMessage> =
        withContext(Dispatchers.IO) {
            require(message.isNotBlank() && message.length <= MAX_MESSAGE_CHARACTERS)
            require(StandardCharsets.ISO_8859_1.newEncoder().canEncode(message))
            val origin = origin(stationId)
            val manager = authenticatedCookieManager(stationId, origin)
            val credentials = try {
                postFormParser.parse(
                    request(stationId, URI(origin), manager, maxCharacters = MAX_HOME_PAGE_CHARACTERS),
                    origin,
                )
            } catch (error: ChatSendException) {
                // The station's signed-out chat form is proof that the saved session is no longer accepted.
                if (error is ChatSendException.NotSignedIn) sessions.expire(stationId)
                throw error
            } catch (error: IOException) {
                throw ChatSendException.NotPosted(error)
            }
            val viewUri = URI(origin).resolve(VIEW_PATH)
            // Rows already in the chat cannot confirm this send: the same short line is often said twice.
            val before = try {
                readChat(stationId, viewUri).mapTo(HashSet()) { it.rowIdentity() }
            } catch (error: IOException) {
                throw ChatSendException.NotPosted(error)
            }
            val shown: (List<ChatMessage>) -> Boolean = { rows ->
                rows.any {
                    it.rowIdentity() !in before &&
                        it.authorDisplayName.equals(credentials.username, ignoreCase = true) &&
                        it.confirmsSubmission(message)
                }
            }
            val query = listOf(
                "comment" to message,
                "submit" to "Say",
                "username" to credentials.username,
                "userpw" to credentials.token,
            ).joinToString("&") { (name, value) -> "${encode(name)}=${encode(value)}" }
            // From here the station may already hold the message, so no failure is reported as "not sent".
            val messages = try {
                request(
                    stationId,
                    URI(origin).resolve("${ChatPostFormParser.POST_PATH}?$query"),
                    manager,
                )
                readChat(stationId, viewUri)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                throw ChatSendException.NotConfirmed(error, shown)
            }
            if (!shown(messages)) throw ChatSendException.NotConfirmed(isShownIn = shown)
            messages
        }

    private fun readChat(stationId: StationId, viewUri: URI): List<ChatMessage> = responseParser.parse(
        request(stationId, viewUri, cookieManager = null),
        viewUri.toString(),
    )

    private fun ChatMessage.rowIdentity() = Triple(authorDisplayName, postedAtLabel, messageText)

    override suspend fun fetchEmoticons(stationId: StationId): ChatEmoticonCatalog = withContext(Dispatchers.IO) {
        val uri = URI(origin(stationId)).resolve(EMOTICON_CATALOG_PATH)
        catalogParser.parse(
            request(stationId, uri, cookieManager = null, maxCharacters = MAX_CATALOG_CHARACTERS),
            uri.toString(),
        )
    }

    private fun authenticatedCookieManager(stationId: StationId, origin: String): CookieManager {
        return sessions.cookieManager(stationId, origin).also { manager ->
            if (manager.cookieStore.cookies.isEmpty()) throw ChatSendException.NotSignedIn()
        }
    }

    private fun request(
        stationId: StationId,
        uri: URI,
        cookieManager: CookieManager?,
        maxCharacters: Int = MAX_RESPONSE_CHARACTERS,
    ): String {
        requireSameOrigin(stationId, uri)
        val connection = connectionFactory(uri)
        return try {
            connection.connectTimeout = REQUEST_TIMEOUT_MILLIS
            connection.readTimeout = REQUEST_TIMEOUT_MILLIS
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("Accept", "text/html")
            connection.setRequestProperty("User-Agent", USER_AGENT)
            cookieManager?.get(uri, emptyMap())?.forEach { (name, values) ->
                connection.setRequestProperty(name, values.joinToString("; "))
            }
            val status = connection.responseCode
            if (cookieManager != null) {
                sessions.captureResponse(stationId, origin(stationId), uri, connection.headerFields)
            }
            if (status in 300..399) throw IOException("Unexpected station redirect")
            if (status !in 200..299) throw IOException("Station returned HTTP $status")
            val charset = declaredCharset(connection.contentType, StandardCharsets.ISO_8859_1)
            connection.inputStream.bufferedReader(charset).use { reader ->
                reader.readBounded(maxCharacters)
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun requireSameOrigin(stationId: StationId, uri: URI) {
        val expected = URI(origin(stationId))
        if (
            uri.scheme != "https" || uri.userInfo != null ||
            !uri.host.equals(expected.host, true) || uri.port != expected.port
        ) {
            throw IOException("Untrusted chat destination")
        }
    }

    private fun origin(stationId: StationId): String = ORIGINS[stationId.canonicalized()]
        ?: throw IOException("Unsupported station")

    private fun encode(value: String): String = URLEncoder.encode(value, StandardCharsets.ISO_8859_1.name())

    private companion object {
        const val VIEW_PATH = "/modules/ClearChat/block-files/view.php?username=&sort=desc"
        const val EMOTICON_CATALOG_PATH = "/modules/ClearChat/common/smilies.php"
        const val MAX_CATALOG_CHARACTERS = 512_000
        const val USER_AGENT = "24Seven.FM-Player/0.1 (Android; official non-commercial client)"
        const val REQUEST_TIMEOUT_MILLIS = 10_000
        const val MAX_RESPONSE_CHARACTERS = 512_000

        /** The chat form sits on the station's home page: 133,410 to 194,596 characters on December 29, 2026. */
        const val MAX_HOME_PAGE_CHARACTERS = 2_000_000
        const val MAX_MESSAGE_CHARACTERS = 255
        val ORIGINS = mapOf(
            StationId("sst") to "https://streamingsoundtracks.com/",
            StationId("1980s") to "https://1980s.fm/",
            StationId("afm") to "https://adagio.fm/",
            StationId("dfm") to "https://death.fm/",
            StationId("efm") to "https://entranced.fm/",
        )
    }
}

package com.codeframe78.twentyfourseven.player.data

import com.codeframe78.twentyfourseven.player.domain.MAX_PRIVATE_MESSAGE_BODY_CHARACTERS
import com.codeframe78.twentyfourseven.player.domain.MAX_PRIVATE_MESSAGE_SUBJECT_CHARACTERS
import com.codeframe78.twentyfourseven.player.domain.PrivateMessage
import com.codeframe78.twentyfourseven.player.domain.PrivateMessageFolder
import com.codeframe78.twentyfourseven.player.domain.StationId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

internal class PrivateMessagesSignInRequiredException : IOException("Station sign-in is required")

/** The station refused a send with 403 while still showing the member as signed in. Nothing was delivered. */
internal class PrivateMessagesRefusedException : IOException("Station refused the private message")

internal enum class PrivateMessageSendOutcome { Sent, Unconfirmed }

internal interface PrivateMessagesRemoteDataSource {
    suspend fun loadFolder(stationId: StationId, folder: PrivateMessageFolder, page: Int): PrivateMessagesPage
    suspend fun loadMessage(stationId: StationId, folder: PrivateMessageFolder, messageId: String): PrivateMessage
    suspend fun replyForm(stationId: StationId, messageId: String): PrivateMessageForm?
    suspend fun messageForm(stationId: StationId, recipient: String): PrivateMessageForm?
    suspend fun send(
        stationId: StationId,
        form: PrivateMessageForm,
        subject: String,
        body: String,
    ): PrivateMessageSendOutcome
}

internal class StationPrivateMessagesRemoteDataSource(
    private val pages: StationPages,
    private val parser: PrivateMessagesPageParser = PrivateMessagesPageParser(),
    private val sessionEvidence: AuthLoginResultParser = AuthLoginResultParser(),
    private val cardParser: StationExtrasParser = StationExtrasParser(),
) : PrivateMessagesRemoteDataSource {
    override suspend fun loadFolder(
        stationId: StationId,
        folder: PrivateMessageFolder,
        page: Int,
    ): PrivateMessagesPage = withContext(Dispatchers.IO) {
        require(page in 1..MAX_PAGE)
        val body = memberPage(stationId, "$MODULE_PATH&folder=${folder.key}&p=$page")
        parser.parseFolder(body, pages.origin(stationId))
    }

    override suspend fun loadMessage(
        stationId: StationId,
        folder: PrivateMessageFolder,
        messageId: String,
    ): PrivateMessage = withContext(Dispatchers.IO) {
        requireMessageId(messageId)
        val body = memberPage(stationId, "$MODULE_PATH&folder=${folder.key}&mode=read&id=$messageId")
        parser.parseMessage(body, pages.origin(stationId), folder, messageId)
    }

    override suspend fun replyForm(stationId: StationId, messageId: String): PrivateMessageForm? =
        withContext(Dispatchers.IO) {
            requireMessageId(messageId)
            formPage(stationId, "$MODULE_PATH&mode=post&reply=1&id=$messageId")
        }

    override suspend fun messageForm(stationId: StationId, recipient: String): PrivateMessageForm? =
        withContext(Dispatchers.IO) {
            val name = recipient.trim()
            if (name.isEmpty() || name.length > MAX_RECIPIENT_CHARACTERS) return@withContext null
            val origin = pages.origin(stationId)
            // The station addresses a message by member number. The profile page may offer it as a link; the
            // public profile card names it too, and is asked when the page does not.
            val fromProfile = try {
                parser.parseProfileMemberNumber(memberPage(stationId, PROFILE_PATH + encode(name)), origin)
            } catch (failure: StationHttpException) {
                if (failure.status != HTTP_NOT_FOUND) throw failure
                null
            }
            fromProfile?.let { formFor(stationId, it, name) }?.let { return@withContext it }
            val fromCard = cardMemberNumber(stationId, name)?.takeIf { it != fromProfile }
                ?: return@withContext null
            formFor(stationId, fromCard, name)
        }

    /** The message form for this member number, only when the station addresses it to [name]. */
    private fun formFor(stationId: StationId, memberNumber: String, name: String): PrivateMessageForm? =
        formPage(stationId, "$MODULE_PATH&file=index&mode=post&u=$memberNumber")
            ?.takeIf { it.recipient.equals(name, ignoreCase = true) }

    private fun formPage(stationId: StationId, path: String): PrivateMessageForm? {
        val response = memberResponse(stationId, path)
        return parser.parseForm(response.body, pages.origin(stationId), response.declaredCharset)
    }

    private fun cardMemberNumber(stationId: StationId, name: String): String? {
        val card = try {
            pages.get(stationId, CARD_PATH + encode(name), CARD_LIMIT).body
        } catch (failure: StationHttpException) {
            // The station answers an unknown member with 404.
            if (failure.status == HTTP_NOT_FOUND) return null
            throw failure
        }
        return runCatching { cardParser.parseProfile(card, pages.origin(stationId)) }.getOrNull()
            ?.takeIf { it.username.equals(name, ignoreCase = true) }
            ?.memberNumber
    }

    private fun encode(value: String): String = URLEncoder.encode(value, StandardCharsets.UTF_8.name())

    override suspend fun send(
        stationId: StationId,
        form: PrivateMessageForm,
        subject: String,
        body: String,
    ): PrivateMessageSendOutcome = withContext(Dispatchers.IO) {
        require(subject.isNotBlank() && subject.length <= MAX_PRIVATE_MESSAGE_SUBJECT_CHARACTERS)
        require(body.isNotBlank() && body.length <= MAX_PRIVATE_MESSAGE_BODY_CHARACTERS)
        if (!pages.hasSession(stationId)) throw PrivateMessagesSignInRequiredException()
        val origin = pages.origin(stationId)
        val response = try {
            pages.postForm(
                stationId,
                MODULE_PATH,
                // A saved copy is what lets the Sent folder confirm the message afterwards.
                listOf("subject" to subject, "message" to body, "savecopy" to form.saveCopyValue) + form.hiddenFields,
                PAGE_LIMIT,
                charset = form.charset,
            )
        } catch (failure: StationHttpException) {
            if (failure.status != STATION_HTTP_FORBIDDEN) throw failure
            if (pages.endSessionIfSignedOut(stationId, sessionEvidence)) throw PrivateMessagesSignInRequiredException()
            throw PrivateMessagesRefusedException()
        }
        if (sessionEvidence.showsSignedOutVisitor(response.body, origin)) {
            pages.expireSession(stationId)
            throw PrivateMessagesSignInRequiredException()
        }
        // The message is never sent twice. One read of the Sent folder asks the station whether it has it.
        val sent = runCatching {
            parser.parseFolder(memberPage(stationId, "$MODULE_PATH&folder=${PrivateMessageFolder.Sent.key}&p=1"), origin)
        }.getOrNull()
        // A character the form could not carry may be listed as the reference it was sent as.
        val writtenSubjects = setOf(subject.trim(), numericReferences(subject, form.charset).trim())
        val confirmed = sent?.messages?.take(CONFIRMATION_ROWS)?.any { message ->
            message.subject.trim() in writtenSubjects && message.correspondent.equals(form.recipient, ignoreCase = true)
        } == true
        if (confirmed) PrivateMessageSendOutcome.Sent else PrivateMessageSendOutcome.Unconfirmed
    }

    private fun memberPage(stationId: StationId, path: String): String = memberResponse(stationId, path).body

    private fun memberResponse(stationId: StationId, path: String): StationPageResponse {
        if (!pages.hasSession(stationId)) throw PrivateMessagesSignInRequiredException()
        val response = try {
            pages.get(stationId, path, PAGE_LIMIT)
        } catch (failure: StationHttpException) {
            // The station answers a visitor with 403 for this members-only module.
            if (
                failure.status == STATION_HTTP_FORBIDDEN &&
                pages.endSessionIfSignedOut(stationId, sessionEvidence)
            ) {
                throw PrivateMessagesSignInRequiredException()
            }
            throw failure
        }
        if (sessionEvidence.showsSignedOutVisitor(response.body, pages.origin(stationId))) {
            pages.expireSession(stationId)
            throw PrivateMessagesSignInRequiredException()
        }
        return response
    }

    private fun requireMessageId(messageId: String) {
        if (!messageId.matches(MESSAGE_ID)) throw IOException("Message identifier was not recognized")
    }

    private companion object {
        const val MODULE_PATH = "/modules.php?name=Private_Messages"
        const val PROFILE_PATH = "/modules.php?name=Your_Account&op=userinfo&username="
        const val CARD_PATH = "/modules/Your_Profile/hoverCardAJAX.php?username="
        const val CARD_LIMIT = 50_000
        const val HTTP_NOT_FOUND = 404
        const val PAGE_LIMIT = 1_000_000
        const val MAX_PAGE = 10_000
        const val MAX_RECIPIENT_CHARACTERS = 60
        const val CONFIRMATION_ROWS = 3
        val MESSAGE_ID = Regex("\\d{1,12}")
    }
}

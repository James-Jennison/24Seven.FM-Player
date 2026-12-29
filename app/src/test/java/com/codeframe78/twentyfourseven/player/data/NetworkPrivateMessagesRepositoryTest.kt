package com.codeframe78.twentyfourseven.player.data

import com.codeframe78.twentyfourseven.player.domain.PrivateMessagesState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import org.junit.Assert.assertTrue
import com.codeframe78.twentyfourseven.player.domain.PrivateMessage
import com.codeframe78.twentyfourseven.player.domain.PrivateMessageComposeStatus
import com.codeframe78.twentyfourseven.player.domain.PrivateMessageFolder
import com.codeframe78.twentyfourseven.player.domain.PrivateMessageOpenStatus
import com.codeframe78.twentyfourseven.player.domain.PrivateMessageSummary
import com.codeframe78.twentyfourseven.player.domain.PrivateMessagesStatus
import com.codeframe78.twentyfourseven.player.domain.StationId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.IOException

class NetworkPrivateMessagesRepositoryTest {
    private val station = StationId("sst")

    @Test
    fun `opening an unread message marks it read and lowers the unread count`() = runTest {
        val repository = NetworkPrivateMessagesRepository(FakeRemote())
        repository.refresh(station, PrivateMessageFolder.Inbox, 1)

        repository.openMessage(station, "901")

        val state = repository.observeMessages(station).first()
        assertEquals(PrivateMessagesStatus.Ready, state.status)
        assertEquals(PrivateMessageOpenStatus.Ready, state.openStatus)
        assertFalse(state.messages.single().isUnread)
        assertEquals(0, state.unreadCount)
    }

    @Test
    fun `the unread count is learned without opening the folder and is asked for sparingly`() = runTest {
        val remote = FakeRemote()
        var now = 0L
        val repository = NetworkPrivateMessagesRepository(remote, elapsedMillis = { now })

        repository.refreshUnreadCount(station)
        now = 60_000
        repository.refreshUnreadCount(station)

        val state = repository.observeMessages(station).first()
        assertEquals(1, state.unreadCount)
        assertEquals(PrivateMessagesStatus.Idle, state.status)
        assertEquals(emptyList<PrivateMessageSummary>(), state.messages)
        assertEquals(1, remote.folderLoads)

        now = 121_000
        repository.refreshUnreadCount(station)
        assertEquals(2, remote.folderLoads)
    }

    @Test
    fun `a failed unread check keeps the last known count`() = runTest {
        val repository = NetworkPrivateMessagesRepository(FakeRemote(folderFailure = java.io.IOException("offline")))

        repository.refreshUnreadCount(station)

        val state = repository.observeMessages(station).first()
        assertNull(state.unreadCount)
        assertEquals(PrivateMessagesStatus.Idle, state.status)
    }

    @Test
    fun `a station that asks for sign-in clears the messages`() = runTest {
        val repository = NetworkPrivateMessagesRepository(FakeRemote(folderFailure = PrivateMessagesSignInRequiredException()))

        repository.refresh(station, PrivateMessageFolder.Inbox, 1)

        val state = repository.observeMessages(station).first()
        assertEquals(PrivateMessagesStatus.SignInRequired, state.status)
        assertEquals(emptyList<PrivateMessageSummary>(), state.messages)
    }

    @Test
    fun `a reply is prepared from the station form and sent once`() = runTest {
        val remote = FakeRemote()
        val repository = NetworkPrivateMessagesRepository(remote)
        repository.refresh(station, PrivateMessageFolder.Inbox, 1)
        repository.openMessage(station, "901")

        repository.beginReply(station)
        assertEquals("Re: Hello", repository.observeMessages(station).first().compose?.subject)
        repository.send(station, "Re: Hello", "Thanks")
        repository.send(station, "Re: Hello", "Thanks")

        assertEquals(1, remote.sent)
        assertEquals(PrivateMessageComposeStatus.Sent, repository.observeMessages(station).first().compose?.status)
    }

    @Test
    fun `a send whose request failed is unconfirmed and cannot be repeated from the same draft`() = runTest {
        val remote = FakeRemote(sendFailure = IOException("timeout"))
        val repository = NetworkPrivateMessagesRepository(remote)
        repository.beginMessage(station, "Listener")

        repository.send(station, "Hello", "A short note")
        repository.send(station, "Hello", "A short note")

        assertEquals(1, remote.sent)
        assertEquals(PrivateMessageComposeStatus.Unconfirmed, repository.observeMessages(station).first().compose?.status)
    }

    @Test
    fun `an unknown recipient is reported and nothing can be sent`() = runTest {
        val remote = FakeRemote(form = null)
        val repository = NetworkPrivateMessagesRepository(remote)

        repository.beginMessage(station, "NoSuchMember")
        repository.send(station, "Hello", "A short note")

        assertEquals(
            PrivateMessageComposeStatus.RecipientNotFound,
            repository.observeMessages(station).first().compose?.status,
        )
        assertEquals(0, remote.sent)
    }

    @Test
    fun `discarding a draft removes it`() = runTest {
        val repository = NetworkPrivateMessagesRepository(FakeRemote())
        repository.beginMessage(station, "Listener")

        repository.cancelCompose(station)

        assertNull(repository.observeMessages(station).first().compose)
    }

    @Test
    fun `what has been typed is held so a rebuilt screen gets it back`() = runTest {
        val repository = NetworkPrivateMessagesRepository(FakeRemote())
        repository.beginMessage(station, "Listener")

        repository.updateDraft(station, "Hello", "A long note", reviewing = true)

        val compose = repository.observeMessages(station).first().compose
        assertEquals("Hello", compose?.subject)
        assertEquals("A long note", compose?.body)
        assertEquals(true, compose?.reviewing)
    }

    @Test
    fun `a compose screen closed or signed out while loading stays closed`() = runTest {
        for (leave in listOf<suspend (NetworkPrivateMessagesRepository) -> Unit>(
            { it.cancelCompose(station) },
            { it.clear(station) },
        )) {
            val gate = CompletableDeferred<Unit>()
            val remote = FakeRemote(gate = gate)
            val repository = NetworkPrivateMessagesRepository(remote)
            val loading = launch { repository.beginMessage(station, "Listener") }
            runCurrent()

            leave(repository)
            gate.complete(Unit)
            loading.join()

            assertNull(repository.observeMessages(station).first().compose)
            repository.send(station, "Hello", "A short note")
            assertEquals(0, remote.sent)
        }
    }

    @Test
    fun `a message closed while loading does not come back and is still marked read`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val repository = NetworkPrivateMessagesRepository(FakeRemote(gate = gate))
        repository.refresh(station, PrivateMessageFolder.Inbox, 1)
        val loading = launch { repository.openMessage(station, "901") }
        runCurrent()

        repository.closeMessage(station)
        gate.complete(Unit)
        loading.join()

        val state = repository.observeMessages(station).first()
        assertEquals(PrivateMessageOpenStatus.Closed, state.openStatus)
        assertNull(state.openMessage)
        assertFalse(state.messages.single().isUnread)
    }

    @Test
    fun `nothing that arrives after sign-out is shown`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val repository = NetworkPrivateMessagesRepository(FakeRemote(gate = gate))
        val message = launch { repository.openMessage(station, "901") }
        runCurrent()

        repository.clear(station)
        gate.complete(Unit)
        message.join()

        assertEquals(PrivateMessagesState(station), repository.observeMessages(station).first())
    }

    @Test
    fun `an undelivered message keeps its text and can be edited again`() = runTest {
        val remote = FakeRemote(sendFailure = PrivateMessagesRefusedException())
        val repository = NetworkPrivateMessagesRepository(remote)
        repository.beginMessage(station, "Listener")
        repository.send(station, "Hello", "A short note")
        assertEquals(PrivateMessageComposeStatus.Failed, repository.observeMessages(station).first().compose?.status)
        assertEquals("A short note", repository.observeMessages(station).first().compose?.body)

        repository.editAgain(station)

        val compose = repository.observeMessages(station).first().compose
        assertEquals(PrivateMessageComposeStatus.Ready, compose?.status)
        assertEquals("Hello", compose?.subject)
        assertEquals("A short note", compose?.body)
        repository.send(station, "Hello", "A short note")
        assertEquals(2, remote.sent)
    }

    @Test
    fun `an undelivered reply can be edited again after its message has been closed`() = runTest {
        val remote = FakeRemote(sendFailure = PrivateMessagesRefusedException())
        val repository = NetworkPrivateMessagesRepository(remote)
        repository.openMessage(station, "901")
        repository.beginReply(station)
        repository.send(station, "Re: Hello", "A short reply")
        // A mention tap closes the screens covering Chat and leaves the composer.
        repository.closeMessage(station)

        repository.editAgain(station)

        val compose = repository.observeMessages(station).first().compose
        assertEquals(PrivateMessageComposeStatus.Ready, compose?.status)
        assertTrue(compose?.isReply == true)
        assertEquals("A short reply", compose?.body)
        repository.send(station, "Re: Hello", "A short reply")
        assertEquals(2, remote.sent)
    }

    @Test
    fun `an unconfirmed message cannot be edited and sent again`() = runTest {
        val remote = FakeRemote(sendFailure = IOException("timeout"))
        val repository = NetworkPrivateMessagesRepository(remote)
        repository.beginMessage(station, "Listener")
        repository.send(station, "Hello", "A short note")

        repository.editAgain(station)

        val compose = repository.observeMessages(station).first().compose
        assertEquals(PrivateMessageComposeStatus.Unconfirmed, compose?.status)
        assertEquals("A short note", compose?.body)
    }

    @Test
    fun `a long quoted pre-fill leaves room to reply and keeps its tags balanced`() = runTest {
        val oldest = "o".repeat(3_000)
        val newer = "n".repeat(3_000)
        val prefill = "[quote=\"A\"][quote=\"B\"]$oldest[/quote]\n$newer[/quote]\n"
        val repository = NetworkPrivateMessagesRepository(
            FakeRemote(form = PrivateMessageForm("Listener", "Re: Hello", prefill, listOf("u" to "57"), "1")),
        )

        repository.beginMessage(station, "Listener")

        val body = repository.observeMessages(station).first().compose!!.body
        assertTrue(body.length <= 3_000)
        assertEquals(2, Regex("\\[quote=").findAll(body).count())
        assertEquals(2, Regex("\\[/quote]").findAll(body).count())
        // The newer words are kept in preference to the older ones.
        assertTrue(body.count { it == 'n' } > body.count { it == 'o' })
    }

    @Test
    fun `a pre-fill with very many quotes is still cut to balanced tags`() {
        val prefill = "[quote]".repeat(400) + "words" + "[/quote]".repeat(400)

        val body = trimQuotedPrefill(prefill)

        assertTrue(body.length <= 3_000)
        assertEquals(Regex("\\[quote]").findAll(body).count(), Regex("\\[/quote]").findAll(body).count())
        assertEquals("short", trimQuotedPrefill("short"))
    }

    @Test
    fun `a send that ends after sign-out leaves the next draft alone`() = runTest {
        val endings = listOf(null, IOException("offline"), PrivateMessagesRefusedException(), CancellationException())
        for (ending in endings) {
            val gate = CompletableDeferred<Unit>()
            val repository = NetworkPrivateMessagesRepository(FakeRemote(sendFailure = ending, sendGate = gate))
            repository.beginMessage(station, "Listener")
            val sending = launch { repository.send(station, "Subject", "Old words") }
            runCurrent()
            repository.clear(station)
            repository.beginMessage(station, "Listener")
            val draft = repository.observeMessages(station).first().compose

            gate.complete(Unit)
            sending.join()

            assertEquals(PrivateMessageComposeStatus.Ready, draft?.status)
            assertEquals("$ending", draft, repository.observeMessages(station).first().compose)
        }
    }

    private class FakeRemote(
        private val folderFailure: Exception? = null,
        private val form: PrivateMessageForm? = PrivateMessageForm("Listener", "Re: Hello", "", listOf("u" to "57", "op" to "sendmsg"), "1"),
        private val sendFailure: Exception? = null,
        private val gate: CompletableDeferred<Unit>? = null,
        private val sendGate: CompletableDeferred<Unit>? = null,
    ) : PrivateMessagesRemoteDataSource {
        var sent = 0
        var folderLoads = 0

        override suspend fun loadFolder(stationId: StationId, folder: PrivateMessageFolder, page: Int): PrivateMessagesPage {
            folderLoads++
            folderFailure?.let { throw it }
            return PrivateMessagesPage(
                messages = listOf(PrivateMessageSummary("901", "Hello", "Listener", "Oct 02, 2026", isUnread = true)),
                page = 1,
                pageCount = 1,
                unreadCount = 1,
            )
        }

        override suspend fun loadMessage(stationId: StationId, folder: PrivateMessageFolder, messageId: String) =
            PrivateMessage(messageId, folder, "Listener", "Member", "October 02, 2026", "Hello", "Body", canReply = true)
                .also { gate?.await() }

        override suspend fun replyForm(stationId: StationId, messageId: String) = form

        override suspend fun messageForm(stationId: StationId, recipient: String): PrivateMessageForm? {
            gate?.await()
            return form
        }

        override suspend fun send(
            stationId: StationId,
            form: PrivateMessageForm,
            subject: String,
            body: String,
        ): PrivateMessageSendOutcome {
            sent++
            sendGate?.await()
            sendFailure?.let { throw it }
            return PrivateMessageSendOutcome.Sent
        }
    }
}

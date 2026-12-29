package com.codeframe78.twentyfourseven.player.data

import com.codeframe78.twentyfourseven.player.domain.ChatEmoticonCatalog
import com.codeframe78.twentyfourseven.player.domain.ChatEmoticonChoice
import com.codeframe78.twentyfourseven.player.domain.ChatEmoticonGroup
import com.codeframe78.twentyfourseven.player.domain.ChatEmoticonTab
import com.codeframe78.twentyfourseven.player.domain.ChatLoadStatus
import com.codeframe78.twentyfourseven.player.domain.ChatMessage
import com.codeframe78.twentyfourseven.player.domain.StationId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PollingChatRepositoryTest {
    @Test
    fun `polls immediately and no more than once every thirty seconds`() = runTest {
        val remote = FakeRemote()
        val repository = repository(remote) { testScheduler.currentTime }
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            repository.observeChat(stationId).collect()
        }

        runCurrent()
        assertEquals(1, remote.fetchCalls)
        advanceTimeBy(29_999)
        runCurrent()
        assertEquals(1, remote.fetchCalls)
        advanceTimeBy(1)
        runCurrent()
        assertEquals(2, remote.fetchCalls)
    }

    @Test
    fun `manual refresh shares the thirty second read limit`() = runTest {
        val remote = FakeRemote()
        val repository = repository(remote) { testScheduler.currentTime }

        repository.refresh(stationId)
        repository.refresh(stationId)
        assertEquals(1, remote.fetchCalls)
        advanceTimeBy(30_000)
        repository.refresh(stationId)
        assertEquals(2, remote.fetchCalls)
    }

    @Test
    fun `send returns refreshed messages without persisting history`() = runTest {
        val remote = FakeRemote()
        val repository = repository(remote) { testScheduler.currentTime }

        repository.sendMessage(stationId, "Protocol test")
        val states = mutableListOf<com.codeframe78.twentyfourseven.player.domain.ChatState>()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            repository.observeChat(stationId).collect { states += it }
        }
        runCurrent()
        job.cancel()

        assertEquals(listOf("Protocol test"), remote.sentMessages)
        assertEquals(ChatLoadStatus.Ready, states.last().status)
        assertEquals("Protocol test", states.last().messages.single().messageText)
        assertFalse(states.last().isSending)
    }

    @Test
    fun `send shows at once behind a read in flight and a second tap does not post twice`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val remote = FakeRemote(fetchGate = gate)
        val repository = repository(remote) { testScheduler.currentTime }
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            repository.observeChat(stationId).collect()
        }
        runCurrent()

        val first = launch(UnconfinedTestDispatcher(testScheduler)) { repository.sendMessage(stationId, "Hello") }
        val second = launch(UnconfinedTestDispatcher(testScheduler)) { repository.sendMessage(stationId, "Hello") }
        runCurrent()
        assertTrue(repository.observeCachedChat(stationId).first().isSending)
        assertEquals(0, remote.sendCalls)

        gate.complete(Unit)
        runCurrent()
        first.join()
        second.join()

        assertEquals(listOf("Hello"), remote.sentMessages)
        assertFalse(repository.observeCachedChat(stationId).first().isSending)
    }

    @Test
    fun `send cancelled while waiting for a read does not stay marked as sending`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val remote = FakeRemote(fetchGate = gate)
        val repository = repository(remote) { testScheduler.currentTime }
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            repository.observeChat(stationId).collect()
        }
        runCurrent()
        val send = launch(UnconfinedTestDispatcher(testScheduler)) { repository.sendMessage(stationId, "Hello") }
        runCurrent()

        send.cancel()
        runCurrent()
        gate.complete(Unit)
        runCurrent()

        assertEquals(0, remote.sendCalls)
        assertFalse(repository.observeCachedChat(stationId).first().isSending)
    }

    @Test
    fun `sends characters outside Latin-1 as numeric references`() = runTest {
        val remote = FakeRemote()
        val repository = repository(remote) { testScheduler.currentTime }
        val states = mutableListOf<com.codeframe78.twentyfourseven.player.domain.ChatState>()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            repository.observeChat(stationId).collect { states += it }
        }
        runCurrent()

        repository.sendMessage(stationId, "Dash — and 💫 ok")
        runCurrent()
        job.cancel()

        assertEquals(listOf("Dash &#8212; and &#128171; ok"), remote.sentMessages)
        assertEquals(null, states.last().sendErrorMessage)
    }

    @Test
    fun `rejects a message whose encoded form passes the station limit`() = runTest {
        val remote = FakeRemote()
        val repository = repository(remote) { testScheduler.currentTime }
        val states = mutableListOf<com.codeframe78.twentyfourseven.player.domain.ChatState>()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            repository.observeChat(stationId).collect { states += it }
        }
        runCurrent()

        repository.sendMessage(stationId, "💫".repeat(30))
        runCurrent()
        job.cancel()

        assertEquals(0, remote.sendCalls)
        assertEquals(
            "This message is too long for the station: each emoji counts as several characters.",
            states.last().sendErrorMessage,
        )
    }

    @Test
    fun `loads the smiley catalog once and keeps it across a send`() = runTest {
        val remote = FakeRemote()
        val repository = repository(remote) { testScheduler.currentTime }
        val states = mutableListOf<com.codeframe78.twentyfourseven.player.domain.ChatState>()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            repository.observeChat(stationId).collect { states += it }
        }
        runCurrent()

        repository.loadEmoticons(stationId)
        repository.loadEmoticons(stationId)
        runCurrent()
        assertEquals(1, remote.catalogCalls)
        assertEquals(catalog, states.last().emoticons)
        assertTrue(states.any { it.isLoadingEmoticons })

        repository.sendMessage(stationId, "Hello")
        runCurrent()
        job.cancel()
        assertEquals(catalog, states.last().emoticons)
        assertFalse(states.last().isLoadingEmoticons)
    }

    @Test
    fun `reports a catalog failure and allows a retry`() = runTest {
        val remote = FakeRemote(catalogFails = true)
        val repository = repository(remote) { testScheduler.currentTime }

        repository.loadEmoticons(stationId)
        var state = repository.observeCachedChat(stationId).first()
        assertEquals("The station's smilies could not be loaded.", state.emoticonsErrorMessage)
        assertFalse(state.isLoadingEmoticons)

        remote.catalogFails = false
        repository.loadEmoticons(stationId)
        state = repository.observeCachedChat(stationId).first()
        assertEquals(catalog, state.emoticons)
        assertEquals(null, state.emoticonsErrorMessage)
    }

    @Test
    fun `read that outlives its observer still reaches the next observer without an error`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val remote = FakeRemote(fetchGate = gate)
        val repository = repository(remote) { testScheduler.currentTime }
        val first = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            repository.observeChat(stationId).collect()
        }
        runCurrent()
        first.cancel()
        val states = mutableListOf<ChatLoadStatus>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            repository.observeChat(stationId).collect { states += it.status }
        }
        runCurrent()

        gate.complete(Unit)
        runCurrent()

        assertEquals(1, remote.fetchCalls)
        assertFalse(ChatLoadStatus.Error in states)
        assertEquals(ChatLoadStatus.Ready, states.last())
    }

    @Test
    fun `each kind of failed send says what happened`() = runTest {
        val cases = listOf(
            ChatSendException.NotSignedIn() to
                "Not sent: the station says you are signed out. Sign in again from More, then send it again.",
            ChatSendException.NotPosted(java.io.IOException("offline")) to
                "Not sent: the station's chat page could not be loaded. Check your connection. " +
                "Your message is still here; try again.",
            ChatSendException.NotConfirmed() to
                "The station did not confirm this message. Check the chat before you send it again.",
        )
        cases.forEach { (failure, wording) ->
            val repository = repository(FakeRemote(sendFailure = failure)) { testScheduler.currentTime }

            repository.sendMessage(stationId, "Hello")

            val state = repository.observeCachedChat(stationId).first()
            assertEquals(wording, state.sendErrorMessage)
            assertFalse(state.isSending)
            assertEquals(null, state.lastSent)
        }
    }

    @Test
    fun `an account change forgets the outcome of an earlier send`() = runTest {
        val repository = repository(FakeRemote(sendFailure = ChatSendException.NotSignedIn())) { testScheduler.currentTime }
        repository.sendMessage(stationId, "Hello")

        repository.clearSendState(stationId)

        val state = repository.observeCachedChat(stationId).first()
        assertEquals(null, state.sendErrorMessage)
        assertFalse(state.isAwaitingSendCheck)
    }

    @Test
    fun `signing in again keeps an unconfirmed send locked and signing out forgets it`() = runTest {
        val repository = repository(FakeRemote(sendFailure = ChatSendException.NotConfirmed())) { testScheduler.currentTime }
        repository.sendMessage(stationId, "Hello")

        repository.clearSendState(stationId, keepUnconfirmed = true)
        assertTrue(repository.observeCachedChat(stationId).first().isAwaitingSendCheck)
        assertTrue(repository.observeCachedChat(stationId).first().sendErrorMessage != null)

        repository.clearSendState(stationId)
        assertFalse(repository.observeCachedChat(stationId).first().isAwaitingSendCheck)
        assertEquals(null, repository.observeCachedChat(stationId).first().sendErrorMessage)
    }

    @Test
    fun `a send forgotten while waiting does not report its failure afterwards`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val repository = repository(
            FakeRemote(fetchGate = gate, sendFailure = ChatSendException.NotSignedIn()),
        ) { testScheduler.currentTime }
        val read = launch { repository.refresh(stationId) }
        runCurrent()
        val send = launch { repository.sendMessage(stationId, "Hello") }
        runCurrent()

        repository.clearSendState(stationId)
        gate.complete(Unit)
        read.join()
        send.join()

        assertEquals(null, repository.observeCachedChat(stationId).first().sendErrorMessage)
        assertFalse(repository.observeCachedChat(stationId).first().isSending)
    }

    @Test
    fun `an unconfirmed send cannot be repeated until the chat is read again`() = runTest {
        val remote = FakeRemote(sendFailure = ChatSendException.NotConfirmed())
        val repository = repository(remote) { testScheduler.currentTime }
        repository.refresh(stationId)

        repository.sendMessage(stationId, "Hello")
        repository.sendMessage(stationId, "Hello")
        assertEquals(1, remote.sendCalls)
        assertTrue(repository.observeCachedChat(stationId).first().isAwaitingSendCheck)

        // The unconfirmed send lifts the read limit, so the user can look at once.
        repository.refreshFromUser(stationId)
        assertEquals(2, remote.fetchCalls)
        val state = repository.observeCachedChat(stationId).first()
        assertFalse(state.isAwaitingSendCheck)
        assertTrue(state.sendErrorMessage != null)
    }

    @Test
    fun `a later read that shows an unconfirmed message completes the send`() = runTest {
        val remote = FakeRemote(
            sendFailure = ChatSendException.NotConfirmed(isShownIn = { rows -> rows.any { it.messageText == "Hello" } }),
        )
        val repository = repository(remote) { testScheduler.currentTime }
        repository.sendMessage(stationId, " Hello ")

        remote.messages = listOf(ChatMessage("Listener", "Hello"))
        repository.refresh(stationId)

        val state = repository.observeCachedChat(stationId).first()
        assertEquals(null, state.sendErrorMessage)
        assertEquals("Hello", state.lastSent?.text)
        assertEquals(1, state.lastSent?.sequence)
    }

    @Test
    fun `each shown message has its own sequence number`() = runTest {
        val repository = repository(FakeRemote()) { testScheduler.currentTime }

        repository.sendMessage(stationId, "Hello")
        repository.sendMessage(stationId, "Hello")

        assertEquals(2, repository.observeCachedChat(stationId).first().lastSent?.sequence)
    }

    @Test
    fun `a failed refresh keeps the messages and says they are old`() = runTest {
        val remote = FakeRemote().apply { messages = listOf(ChatMessage("Listener", "Earlier")) }
        val repository = PollingChatRepository(
            remote = remote,
            elapsedRealtimeMillis = { testScheduler.currentTime },
            wallClockMillis = { 1_000 + testScheduler.currentTime },
        )
        repository.refresh(stationId)

        remote.fetchFails = true
        advanceTimeBy(30_000)
        repository.refresh(stationId)
        var state = repository.observeCachedChat(stationId).first()
        assertEquals(ChatLoadStatus.Ready, state.status)
        assertEquals("Earlier", state.messages.single().messageText)
        assertEquals("Chat could not be refreshed. Showing earlier messages.", state.errorMessage)
        assertEquals(1_000L, state.lastUpdatedAtEpochMillis)

        remote.fetchFails = false
        advanceTimeBy(5_000)
        repository.refresh(stationId)
        state = repository.observeCachedChat(stationId).first()
        assertEquals(null, state.errorMessage)
    }

    @Test
    fun `a failed read can be tried again after five seconds and says so before that`() = runTest {
        val remote = FakeRemote().apply { fetchFails = true }
        val repository = repository(remote) { testScheduler.currentTime }
        repository.refresh(stationId)

        advanceTimeBy(1_000)
        repository.refreshFromUser(stationId)
        assertEquals(1, remote.fetchCalls)
        assertEquals(
            "Chat was just tried. You can refresh again in 4 s.",
            repository.observeCachedChat(stationId).first().refreshNotice,
        )

        advanceTimeBy(4_000)
        remote.fetchFails = false
        repository.refreshFromUser(stationId)
        assertEquals(2, remote.fetchCalls)
        val state = repository.observeCachedChat(stationId).first()
        assertEquals(ChatLoadStatus.Ready, state.status)
        assertEquals(null, state.refreshNotice)
    }

    @Test
    fun `a refresh inside the read limit says so only when the user asked`() = runTest {
        val repository = repository(FakeRemote()) { testScheduler.currentTime }
        repository.refresh(stationId)

        repository.refresh(stationId)
        assertEquals(null, repository.observeCachedChat(stationId).first().refreshNotice)
        repository.refreshFromUser(stationId)
        assertEquals(
            "Chat was just updated. You can refresh again in 30 s.",
            repository.observeCachedChat(stationId).first().refreshNotice,
        )
    }

    @Test
    fun `a send that succeeds after the caller is cancelled is still recorded`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val remote = FakeRemote(sendGate = gate, sendDispatcher = StandardTestDispatcher(testScheduler))
        val repository = repository(remote) { testScheduler.currentTime }
        val send = launch { repository.sendMessage(stationId, "Hello") }
        runCurrent()

        send.cancel()
        runCurrent()
        gate.complete(Unit)
        send.join()

        val state = repository.observeCachedChat(stationId).first()
        assertEquals("Hello", state.lastSent?.text)
        assertEquals("Hello", state.messages.single().messageText)
        assertFalse(state.isSending)
    }

    @Test
    fun `an unconfirmed send stays locked when its caller is cancelled`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val remote = FakeRemote(
            sendFailure = ChatSendException.NotConfirmed(),
            sendGate = gate,
            sendDispatcher = StandardTestDispatcher(testScheduler),
        )
        val repository = repository(remote) { testScheduler.currentTime }
        val send = launch { repository.sendMessage(stationId, "Hello") }
        runCurrent()

        send.cancel()
        runCurrent()
        gate.complete(Unit)
        send.join()

        val state = repository.observeCachedChat(stationId).first()
        assertTrue(state.isAwaitingSendCheck)
        assertTrue(state.sendErrorMessage != null)
        assertFalse(state.isSending)
        repository.sendMessage(stationId, "Hello")
        assertEquals(1, remote.sendCalls)
    }

    @Test
    fun `a send forgotten while in flight does not report its success to the next account`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val repository = repository(FakeRemote(sendGate = gate)) { testScheduler.currentTime }
        val send = launch { repository.sendMessage(stationId, "Hello") }
        runCurrent()

        repository.clearSendState(stationId)
        gate.complete(Unit)
        send.join()

        val state = repository.observeCachedChat(stationId).first()
        assertEquals(null, state.lastSent)
        assertEquals("Hello", state.messages.single().messageText)
        assertFalse(state.isSending)
    }

    @Test
    fun `a send leaves a smiley catalog load in progress alone`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val remote = FakeRemote(catalogGate = gate)
        val repository = repository(remote) { testScheduler.currentTime }
        val load = launch { repository.loadEmoticons(stationId) }
        runCurrent()

        repository.sendMessage(stationId, "Hello")
        val stillLoading = repository.observeCachedChat(stationId).first().isLoadingEmoticons
        val again = launch { repository.loadEmoticons(stationId) }
        runCurrent()
        val catalogCalls = remote.catalogCalls

        // Released before the assertions: a catalog read cannot be cancelled, so a failure would otherwise hang.
        gate.complete(Unit)
        load.join()
        again.join()
        assertTrue(stillLoading)
        assertEquals(1, catalogCalls)
        assertEquals(catalog, repository.observeCachedChat(stationId).first().emoticons)
    }

    @Test
    fun `a send keeps the smiley catalog failure on screen`() = runTest {
        val repository = repository(FakeRemote(catalogFails = true)) { testScheduler.currentTime }
        repository.loadEmoticons(stationId)

        repository.sendMessage(stationId, "Hello")

        assertEquals(
            "The station's smilies could not be loaded.",
            repository.observeCachedChat(stationId).first().emoticonsErrorMessage,
        )
    }

    private fun repository(remote: ChatRemoteDataSource, now: () -> Long) = PollingChatRepository(
        remote = remote,
        elapsedRealtimeMillis = now,
    )

    private class FakeRemote(
        private val fetchGate: CompletableDeferred<Unit>? = null,
        var catalogFails: Boolean = false,
        private val sendFailure: Exception? = null,
        private val sendGate: CompletableDeferred<Unit>? = null,
        /** The real source reads on another dispatcher, so a cancelled caller loses what it returns. */
        private val sendDispatcher: CoroutineDispatcher? = null,
        private val catalogGate: CompletableDeferred<Unit>? = null,
    ) : ChatRemoteDataSource {
        var fetchFails = false
        var messages: List<ChatMessage> = emptyList()
        var fetchCalls = 0
        var sendCalls = 0
        var catalogCalls = 0
        val sentMessages = mutableListOf<String>()

        override suspend fun fetchEmoticons(stationId: StationId): ChatEmoticonCatalog {
            catalogCalls++
            catalogGate?.await()
            if (catalogFails) throw java.io.IOException("offline")
            return catalog
        }

        override suspend fun fetch(stationId: StationId): List<ChatMessage> {
            fetchCalls++
            fetchGate?.await()
            if (fetchFails) throw java.io.IOException("offline")
            return messages
        }

        override suspend fun send(stationId: StationId, message: String): List<ChatMessage> {
            sendCalls++
            sentMessages += message
            val dispatcher = sendDispatcher
            if (dispatcher == null) {
                sendGate?.await()
            } else {
                // A blocking request goes on to its end however the caller is cancelled.
                withContext(dispatcher) { withContext(NonCancellable) { sendGate?.await() } }
            }
            sendFailure?.let { throw it }
            return listOf(ChatMessage("Listener", message))
        }
    }

    private companion object {
        val stationId = StationId("sst")
        val catalog = ChatEmoticonCatalog(
            listOf(ChatEmoticonTab("faces", "Common", listOf(ChatEmoticonGroup("Everyday", listOf(ChatEmoticonChoice("-smile-", "Smile")))))),
        )
    }
}

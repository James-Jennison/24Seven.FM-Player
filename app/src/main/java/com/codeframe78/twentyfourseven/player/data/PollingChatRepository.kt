package com.codeframe78.twentyfourseven.player.data

import com.codeframe78.twentyfourseven.player.domain.ChatLoadStatus
import com.codeframe78.twentyfourseven.player.domain.ChatMessage
import com.codeframe78.twentyfourseven.player.domain.ChatRepository
import com.codeframe78.twentyfourseven.player.domain.ChatState
import com.codeframe78.twentyfourseven.player.domain.SentChatMessage
import com.codeframe78.twentyfourseven.player.domain.StationId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

class PollingChatRepository internal constructor(
    private val remote: ChatRemoteDataSource,
    private val pollIntervalMillis: Long = MINIMUM_POLL_INTERVAL_MILLIS,
    private val elapsedRealtimeMillis: () -> Long = { System.nanoTime() / 1_000_000 },
    private val wallClockMillis: () -> Long = { System.currentTimeMillis() },
) : ChatRepository {
    private val states = ConcurrentHashMap<StationId, MutableStateFlow<ChatState>>()
    private val locks = ConcurrentHashMap<StationId, Mutex>()
    private val lastAttempts = ConcurrentHashMap<StationId, Long>()
    private val failedReads = ConcurrentHashMap.newKeySet<StationId>()
    private val unconfirmedSends = ConcurrentHashMap<StationId, UnconfirmedSend>()

    /** Raised when sends are forgotten, so one still in flight does not report to the next account. */
    private val forgottenSends = ConcurrentHashMap<StationId, Int>()

    private class UnconfirmedSend(val text: String, val isShownIn: (List<ChatMessage>) -> Boolean)

    init {
        require(pollIntervalMillis >= MINIMUM_POLL_INTERVAL_MILLIS)
    }

    override fun observeChat(stationId: StationId): Flow<ChatState> = channelFlow {
        val state = state(stationId)
        if (state.value.status == ChatLoadStatus.Unavailable) {
            state.value = state.value.copy(status = ChatLoadStatus.Loading)
        }
        val forwarding = launch { state.collect { send(it) } }
        try {
            while (currentCoroutineContext().isActive) {
                refresh(stationId)
                delay(pollIntervalMillis)
            }
        } finally {
            forwarding.cancel()
        }
    }

    override fun observeCachedChat(stationId: StationId): Flow<ChatState> = state(stationId).asStateFlow()

    override suspend fun refresh(stationId: StationId) = read(stationId, userRequested = false)

    override suspend fun refreshFromUser(stationId: StationId) = read(stationId, userRequested = true)

    private suspend fun read(stationId: StationId, userRequested: Boolean) {
        lock(stationId).withLock {
            val now = elapsedRealtimeMillis()
            val state = state(stationId)
            val lastAttempt = lastAttempts[stationId]
            // A failed read may be tried again sooner: nothing was received from it.
            val floor = if (stationId in failedReads) FAILED_READ_RETRY_MILLIS else MINIMUM_POLL_INTERVAL_MILLIS
            if (lastAttempt != null && now - lastAttempt < floor) {
                if (userRequested) {
                    val seconds = (floor - (now - lastAttempt) + 999) / 1_000
                    val reason = if (stationId in failedReads) "Chat was just tried." else "Chat was just updated."
                    state.update { it.copy(refreshNotice = "$reason You can refresh again in $seconds s.") }
                }
                return
            }
            lastAttempts[stationId] = now
            if (state.value.status != ChatLoadStatus.Ready) {
                state.update { it.copy(status = ChatLoadStatus.Loading, errorMessage = null, refreshNotice = null) }
            }
            // A started read always finishes, even when its observer goes away: the result reaches the next
            // observer through the shared state, and the station still sees one read per interval.
            runCatching { withContext(NonCancellable) { remote.fetch(stationId) } }
                // A read leaves the send fields alone unless it answers for an unconfirmed send: a new message
                // may be waiting for this read to finish.
                .onSuccess { messages ->
                    failedReads -= stationId
                    val unconfirmed = unconfirmedSends[stationId]
                    val shown = unconfirmed?.takeIf { it.isShownIn(messages) }
                    if (shown != null) unconfirmedSends -= stationId
                    state.update {
                        val read = it.copy(
                            status = ChatLoadStatus.Ready,
                            messages = messages,
                            errorMessage = null,
                            refreshNotice = null,
                            lastUpdatedAtEpochMillis = wallClockMillis(),
                            isAwaitingSendCheck = false,
                        )
                        if (shown == null) read else read.copy(sendErrorMessage = null, lastSent = it.nextSent(shown.text))
                    }
                }
                .onFailure {
                    failedReads += stationId
                    state.update {
                        if (it.status == ChatLoadStatus.Ready) {
                            it.copy(errorMessage = "Chat could not be refreshed. Showing earlier messages.", refreshNotice = null)
                        } else {
                            it.copy(
                                status = ChatLoadStatus.Error,
                                messages = emptyList(),
                                errorMessage = "Chat could not be refreshed.",
                                refreshNotice = null,
                            )
                        }
                    }
                }
        }
    }

    override suspend fun sendMessage(stationId: StationId, message: String) {
        val value = message.trim()
        val wire = value.toStationChatWire()
        val state = state(stationId)
        if (state.value.isAwaitingSendCheck) return
        val validationError = when {
            value.isEmpty() -> "Enter a message."
            value.length > MAX_MESSAGE_CHARACTERS -> "Messages can be up to 255 characters."
            wire.length > MAX_MESSAGE_CHARACTERS ->
                "This message is too long for the station: each emoji counts as several characters."
            else -> null
        }
        if (validationError != null) {
            state.update { it.copy(sendErrorMessage = validationError) }
            return
        }
        // The send is marked before it waits for a read in flight, so the composer shows it at once and a second
        // tap cannot post the message twice.
        if (state.getAndUpdate { it.copy(isSending = true, sendErrorMessage = null) }.isSending) return
        val generation = forgottenSends[stationId]
        try {
            lock(stationId).withLock {
                unconfirmedSends -= stationId
                // Cancelling cannot stop a request under way, so what it did is recorded even when the caller has gone.
                runCatching { withContext(NonCancellable) { remote.send(stationId, wire) } }
                    .onSuccess { messages ->
                        lastAttempts[stationId] = elapsedRealtimeMillis()
                        failedReads -= stationId
                        val forgotten = forgottenSends[stationId] != generation
                        state.update {
                            it.copy(
                                status = ChatLoadStatus.Ready,
                                messages = messages,
                                errorMessage = null,
                                isSending = false,
                                sendErrorMessage = null,
                                refreshNotice = null,
                                isAwaitingSendCheck = false,
                                lastUpdatedAtEpochMillis = wallClockMillis(),
                                lastSent = if (forgotten) it.lastSent else it.nextSent(value),
                            )
                        }
                    }
                    .onFailure { error ->
                        if (error is CancellationException) throw error
                        if (forgottenSends[stationId] != generation) {
                            state.update { it.copy(isSending = false) }
                            return@onFailure
                        }
                        if (error is ChatSendException.NotConfirmed) {
                            unconfirmedSends[stationId] = UnconfirmedSend(value, error.isShownIn)
                            // The next read is what tells the user whether it arrived, so it need not wait.
                            lastAttempts -= stationId
                        }
                        state.update {
                            it.copy(
                                isSending = false,
                                sendErrorMessage = error.toChatSendMessage(),
                                isAwaitingSendCheck = error is ChatSendException.NotConfirmed,
                            )
                        }
                    }
            }
        } finally {
            // Reached with the flag still set only when the caller was cancelled while waiting.
            state.update { if (it.isSending) it.copy(isSending = false) else it }
        }
    }

    override fun clearSendState(stationId: StationId, keepUnconfirmed: Boolean) {
        val state = state(stationId)
        if (keepUnconfirmed && state.value.isAwaitingSendCheck) return
        if (!keepUnconfirmed) forgottenSends.merge(stationId, 1, Int::plus)
        unconfirmedSends -= stationId
        state.update { it.copy(sendErrorMessage = null, isAwaitingSendCheck = false) }
    }

    private fun ChatState.nextSent(text: String) = SentChatMessage((lastSent?.sequence ?: 0) + 1, text)

    override suspend fun loadEmoticons(stationId: StationId) {
        val state = state(stationId)
        val previous = state.getAndUpdate {
            if (it.emoticons != null || it.isLoadingEmoticons) it else it.copy(isLoadingEmoticons = true, emoticonsErrorMessage = null)
        }
        if (previous.emoticons != null || previous.isLoadingEmoticons) return
        runCatching { withContext(NonCancellable) { remote.fetchEmoticons(stationId) } }
            .onSuccess { catalog ->
                state.update { it.copy(emoticons = catalog, isLoadingEmoticons = false, emoticonsErrorMessage = null) }
            }
            .onFailure {
                state.update {
                    it.copy(isLoadingEmoticons = false, emoticonsErrorMessage = "The station's smilies could not be loaded.")
                }
            }
    }

    private fun Throwable.toChatSendMessage(): String = when (this) {
        is ChatSendException.NotSignedIn ->
            "Not sent: the station says you are signed out. Sign in again from More, then send it again."
        is ChatSendException.NotConfirmed ->
            "The station did not confirm this message. Check the chat before you send it again."
        else ->
            "Not sent: the station's chat page could not be loaded. Check your connection. " +
                "Your message is still here; try again."
    }

    private fun state(stationId: StationId): MutableStateFlow<ChatState> =
        states.getOrPut(stationId) { MutableStateFlow(ChatState(stationId)) }

    private fun lock(stationId: StationId) = locks.getOrPut(stationId, ::Mutex)

    internal companion object {
        const val MINIMUM_POLL_INTERVAL_MILLIS = 30_000L
        const val FAILED_READ_RETRY_MILLIS = 5_000L
        const val MAX_MESSAGE_CHARACTERS = 255
    }
}

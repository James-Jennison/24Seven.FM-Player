package com.codeframe78.twentyfourseven.player.data

import com.codeframe78.twentyfourseven.player.domain.ChatLoadStatus
import com.codeframe78.twentyfourseven.player.domain.ChatRepository
import com.codeframe78.twentyfourseven.player.domain.ChatState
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
) : ChatRepository {
    private val states = ConcurrentHashMap<StationId, MutableStateFlow<ChatState>>()
    private val locks = ConcurrentHashMap<StationId, Mutex>()
    private val lastAttempts = ConcurrentHashMap<StationId, Long>()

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

    override suspend fun refresh(stationId: StationId) {
        lock(stationId).withLock {
            val now = elapsedRealtimeMillis()
            val lastAttempt = lastAttempts[stationId]
            if (lastAttempt != null && now - lastAttempt < MINIMUM_POLL_INTERVAL_MILLIS) return
            lastAttempts[stationId] = now
            val state = state(stationId)
            if (state.value.status != ChatLoadStatus.Ready) {
                state.value = state.value.copy(status = ChatLoadStatus.Loading, errorMessage = null)
            }
            // A started read always finishes, even when its observer goes away: the result reaches the next
            // observer through the shared state, and the station still sees one read per interval.
            runCatching { withContext(NonCancellable) { remote.fetch(stationId) } }
                // A read never touches the send fields: a message may be waiting for this read to finish.
                .onSuccess { messages ->
                    state.update { it.copy(status = ChatLoadStatus.Ready, messages = messages, errorMessage = null) }
                }
                .onFailure {
                    if (state.value.status != ChatLoadStatus.Ready) {
                        state.update {
                            it.copy(
                                status = ChatLoadStatus.Error,
                                messages = emptyList(),
                                errorMessage = "Chat could not be refreshed.",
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
        try {
            lock(stationId).withLock {
                runCatching { remote.send(stationId, wire) }
                    .onSuccess { messages ->
                        lastAttempts[stationId] = elapsedRealtimeMillis()
                        state.update { ChatState(stationId, ChatLoadStatus.Ready, messages, emoticons = it.emoticons) }
                    }
                    .onFailure { error ->
                        if (error is CancellationException) throw error
                        state.update { it.copy(isSending = false, sendErrorMessage = error.toChatSendMessage()) }
                    }
            }
        } finally {
            // Reached with the flag still set only when the caller was cancelled while waiting.
            state.update { if (it.isSending) it.copy(isSending = false) else it }
        }
    }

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
        else -> "Not sent: the station's chat page could not be read. Your message is still here; try again."
    }

    private fun state(stationId: StationId): MutableStateFlow<ChatState> =
        states.getOrPut(stationId) { MutableStateFlow(ChatState(stationId)) }

    private fun lock(stationId: StationId) = locks.getOrPut(stationId, ::Mutex)

    internal companion object {
        const val MINIMUM_POLL_INTERVAL_MILLIS = 30_000L
        const val MAX_MESSAGE_CHARACTERS = 255
    }
}

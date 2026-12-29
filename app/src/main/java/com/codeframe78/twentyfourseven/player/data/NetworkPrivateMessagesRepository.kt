package com.codeframe78.twentyfourseven.player.data

import com.codeframe78.twentyfourseven.player.domain.MAX_PRIVATE_MESSAGE_BODY_CHARACTERS
import com.codeframe78.twentyfourseven.player.domain.MAX_PRIVATE_MESSAGE_SUBJECT_CHARACTERS
import com.codeframe78.twentyfourseven.player.domain.PrivateMessageCompose
import com.codeframe78.twentyfourseven.player.domain.PrivateMessageComposeStatus
import com.codeframe78.twentyfourseven.player.domain.PrivateMessageFolder
import com.codeframe78.twentyfourseven.player.domain.PrivateMessageOpenStatus
import com.codeframe78.twentyfourseven.player.domain.PrivateMessagesRepository
import com.codeframe78.twentyfourseven.player.domain.PrivateMessagesState
import com.codeframe78.twentyfourseven.player.domain.PrivateMessagesStatus
import com.codeframe78.twentyfourseven.player.domain.StationId
import com.codeframe78.twentyfourseven.player.domain.canonicalized
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap

internal class NetworkPrivateMessagesRepository(
    private val remote: PrivateMessagesRemoteDataSource,
    private val elapsedMillis: () -> Long = { System.nanoTime() / 1_000_000 },
) : PrivateMessagesRepository {
    private val states = ConcurrentHashMap<StationId, MutableStateFlow<PrivateMessagesState>>()
    private val unreadChecks = ConcurrentHashMap<StationId, Long>()
    private val locks = ConcurrentHashMap<StationId, Mutex>()

    /** The station's own form for the message being written. It is used for one send and then discarded. */
    private val forms = ConcurrentHashMap<StationId, PrivateMessageForm>()

    // A load is applied only when its counter still reads what it did at the start, so a screen the member closed,
    // or an account signed out, is not brought back by an answer that arrives afterwards.
    private val openGenerations = ConcurrentHashMap<StationId, Int>()
    private val composeGenerations = ConcurrentHashMap<StationId, Int>()
    private val sessionGenerations = ConcurrentHashMap<StationId, Int>()

    override fun observeMessages(stationId: StationId): Flow<PrivateMessagesState> =
        state(stationId.canonicalized()).asStateFlow()

    override suspend fun refresh(stationId: StationId, folder: PrivateMessageFolder, page: Int) {
        val canonical = stationId.canonicalized()
        val session = sessionGenerations.current(canonical)
        lock(canonical).withLock {
            if (session != sessionGenerations.current(canonical)) return
            state(canonical).update { current ->
                current.copy(
                    status = PrivateMessagesStatus.Loading,
                    folder = folder,
                    page = page,
                    messages = if (current.folder == folder) current.messages else emptyList(),
                )
            }
            try {
                val loaded = remote.loadFolder(canonical, folder, page.coerceAtLeast(1))
                if (session != sessionGenerations.current(canonical)) return
                state(canonical).update { current ->
                    current.copy(
                        status = PrivateMessagesStatus.Ready,
                        page = loaded.page,
                        pageCount = loaded.pageCount,
                        messages = loaded.messages,
                        unreadCount = loaded.unreadCount ?: current.unreadCount,
                    )
                }
            } catch (cancellation: CancellationException) {
                if (session == sessionGenerations.current(canonical)) {
                    state(canonical).update { it.copy(status = PrivateMessagesStatus.Idle) }
                }
                throw cancellation
            } catch (_: PrivateMessagesSignInRequiredException) {
                if (session != sessionGenerations.current(canonical)) return
                state(canonical).value = PrivateMessagesState(canonical, PrivateMessagesStatus.SignInRequired)
            } catch (_: Exception) {
                if (session != sessionGenerations.current(canonical)) return
                state(canonical).update { it.copy(status = PrivateMessagesStatus.Error) }
            }
        }
    }

    override suspend fun refreshUnreadCount(stationId: StationId) {
        val canonical = stationId.canonicalized()
        val now = elapsedMillis()
        // Navigation asks often; the station is asked at most once per interval.
        val last = unreadChecks[canonical]
        if (last != null && now - last < UNREAD_CHECK_INTERVAL_MILLIS) return
        unreadChecks[canonical] = now
        val session = sessionGenerations.current(canonical)
        val unread = try {
            remote.loadFolder(canonical, PrivateMessageFolder.Inbox, 1).unreadCount
        } catch (cancellation: CancellationException) {
            unreadChecks.remove(canonical)
            throw cancellation
        } catch (_: Exception) {
            // A failed check leaves the last known count; the Private messages section reports real errors.
            null
        }
        if (unread != null && session == sessionGenerations.current(canonical)) state(canonical).update { it.copy(unreadCount = unread) }
    }

    override suspend fun openMessage(stationId: StationId, messageId: String) {
        val canonical = stationId.canonicalized()
        val session = sessionGenerations.current(canonical)
        val generation = openGenerations.current(canonical)
        lock(canonical).withLock {
            fun wanted() = generation == openGenerations.current(canonical)
            if (!wanted()) return
            val folder = state(canonical).value.folder
            state(canonical).update { it.copy(openStatus = PrivateMessageOpenStatus.Loading, openMessage = null) }
            try {
                val message = remote.loadMessage(canonical, folder, messageId)
                if (session != sessionGenerations.current(canonical)) return
                state(canonical).update { current ->
                    val wasUnread = current.messages.any { it.id == messageId && it.isUnread }
                    // The station marked it read when it was fetched, whether or not it is still being looked at,
                    // so the list and the count follow.
                    val read = current.copy(
                        messages = current.messages.map { if (it.id == messageId) it.copy(isUnread = false) else it },
                        unreadCount = current.unreadCount?.let { if (wasUnread) (it - 1).coerceAtLeast(0) else it },
                    )
                    if (wanted()) {
                        read.copy(openStatus = PrivateMessageOpenStatus.Ready, openMessage = message)
                    } else {
                        read
                    }
                }
            } catch (cancellation: CancellationException) {
                if (wanted()) state(canonical).update { it.copy(openStatus = PrivateMessageOpenStatus.Closed) }
                throw cancellation
            } catch (_: PrivateMessagesSignInRequiredException) {
                if (!wanted()) return
                state(canonical).value = PrivateMessagesState(canonical, PrivateMessagesStatus.SignInRequired)
            } catch (_: Exception) {
                if (!wanted()) return
                state(canonical).update { it.copy(openStatus = PrivateMessageOpenStatus.Error) }
            }
        }
    }

    override suspend fun closeMessage(stationId: StationId) {
        val canonical = stationId.canonicalized()
        openGenerations.advance(canonical)
        state(canonical).update {
            it.copy(openStatus = PrivateMessageOpenStatus.Closed, openMessage = null)
        }
    }

    override suspend fun beginReply(stationId: StationId) {
        val canonical = stationId.canonicalized()
        val message = state(canonical).value.openMessage?.takeIf { it.canReply } ?: return
        prepareReply(canonical, recipient = message.sender, messageId = message.id)
    }

    override suspend fun beginMessage(stationId: StationId, recipient: String) {
        val canonical = stationId.canonicalized()
        val name = recipient.trim()
        if (name.isEmpty()) return
        prepare(canonical, recipient = name, isReply = false) { remote.messageForm(canonical, name) }
    }

    private suspend fun prepareReply(
        stationId: StationId,
        recipient: String,
        messageId: String,
        kept: PrivateMessageCompose? = null,
    ) = prepare(stationId, recipient, isReply = true, kept = kept, replyToMessageId = messageId) {
        remote.replyForm(stationId, messageId)
    }

    private suspend fun prepare(
        stationId: StationId,
        recipient: String,
        isReply: Boolean,
        /** The member's own text, kept in place of what the station's form pre-fills. */
        kept: PrivateMessageCompose? = null,
        replyToMessageId: String? = null,
        load: suspend () -> PrivateMessageForm?,
    ) {
        val generation = composeGenerations.current(stationId)
        lock(stationId).withLock {
            fun wanted() = generation == composeGenerations.current(stationId)
            if (!wanted()) return
            if (state(stationId).value.compose?.status == PrivateMessageComposeStatus.Sending) return
            forms.remove(stationId)
            val preparing = PrivateMessageCompose(
                status = PrivateMessageComposeStatus.Preparing,
                recipient = recipient,
                subject = kept?.subject.orEmpty(),
                body = kept?.body.orEmpty(),
                isReply = isReply,
                replyToMessageId = replyToMessageId,
            )
            state(stationId).update { it.copy(compose = preparing) }
            var loadedForm: PrivateMessageForm? = null
            val compose = try {
                val form = load()
                if (form == null) {
                    preparing.copy(
                        status = if (isReply) {
                            PrivateMessageComposeStatus.Failed
                        } else {
                            PrivateMessageComposeStatus.RecipientNotFound
                        },
                    )
                } else {
                    loadedForm = form
                    PrivateMessageCompose(
                        status = PrivateMessageComposeStatus.Ready,
                        recipient = form.recipient,
                        subject = kept?.subject
                            ?: form.subject.take(MAX_PRIVATE_MESSAGE_SUBJECT_CHARACTERS),
                        body = kept?.body ?: trimQuotedPrefill(form.body),
                        isReply = isReply,
                        replyToMessageId = replyToMessageId,
                    )
                }
            } catch (cancellation: CancellationException) {
                if (wanted()) state(stationId).update { it.copy(compose = null) }
                throw cancellation
            } catch (_: Exception) {
                preparing.copy(status = PrivateMessageComposeStatus.Failed)
            }
            if (!wanted()) return
            loadedForm?.let { forms[stationId] = it }
            state(stationId).update { it.copy(compose = compose) }
        }
    }

    override suspend fun updateDraft(stationId: StationId, subject: String, body: String, reviewing: Boolean) {
        state(stationId.canonicalized()).update { current ->
            val compose = current.compose
            if (compose?.status == PrivateMessageComposeStatus.Ready) {
                current.copy(compose = compose.copy(subject = subject, body = body, reviewing = reviewing))
            } else {
                current
            }
        }
    }

    override suspend fun editAgain(stationId: StationId) {
        val canonical = stationId.canonicalized()
        // Only a message the station certainly did not take may be written again from here.
        val failed = state(canonical).value.compose
            ?.takeIf { it.status == PrivateMessageComposeStatus.Failed && it.body.isNotBlank() } ?: return
        if (failed.isReply) {
            val messageId = failed.replyToMessageId ?: return
            prepareReply(canonical, failed.recipient, messageId, kept = failed)
        } else {
            prepare(canonical, failed.recipient, isReply = false, kept = failed) {
                remote.messageForm(canonical, failed.recipient)
            }
        }
    }

    override suspend fun send(stationId: StationId, subject: String, body: String) {
        val canonical = stationId.canonicalized()
        if (
            subject.isBlank() || subject.length > MAX_PRIVATE_MESSAGE_SUBJECT_CHARACTERS ||
            body.isBlank() || body.length > MAX_PRIVATE_MESSAGE_BODY_CHARACTERS
        ) {
            return
        }
        val session = sessionGenerations.current(canonical)
        // A result that arrives after sign-out says nothing about whatever is being written by then.
        fun report(status: PrivateMessageComposeStatus) {
            if (session == sessionGenerations.current(canonical)) setComposeStatus(canonical, status)
        }
        // Only the caller that moves the draft from Ready to Sending sends it, so a repeat tap sends nothing.
        val previous = state(canonical).getAndUpdate { current ->
            val compose = current.compose
            if (compose?.status == PrivateMessageComposeStatus.Ready) {
                current.copy(
                    compose = compose.copy(
                        status = PrivateMessageComposeStatus.Sending,
                        subject = subject,
                        body = body,
                    ),
                )
            } else {
                current
            }
        }
        if (previous.compose?.status != PrivateMessageComposeStatus.Ready) return
        // The form is spent whatever happens next: an uncertain send must not be repeated from the same draft.
        val form = forms.remove(canonical)
        val status = if (form == null) {
            PrivateMessageComposeStatus.Failed
        } else {
            try {
                when (remote.send(canonical, form, subject, body)) {
                    PrivateMessageSendOutcome.Sent -> PrivateMessageComposeStatus.Sent
                    PrivateMessageSendOutcome.Unconfirmed -> PrivateMessageComposeStatus.Unconfirmed
                }
            } catch (cancellation: CancellationException) {
                report(PrivateMessageComposeStatus.Unconfirmed)
                throw cancellation
            } catch (_: PrivateMessagesSignInRequiredException) {
                // The station turned the request away as a visitor, so nothing was delivered.
                PrivateMessageComposeStatus.Failed
            } catch (_: PrivateMessagesRefusedException) {
                PrivateMessageComposeStatus.Failed
            } catch (_: Exception) {
                // The request may have reached the station, so the outcome is unknown rather than failed.
                PrivateMessageComposeStatus.Unconfirmed
            }
        }
        report(status)
    }

    override suspend fun cancelCompose(stationId: StationId) {
        val canonical = stationId.canonicalized()
        composeGenerations.advance(canonical)
        val previous = state(canonical).getAndUpdate { current ->
            // A message that is on its way keeps its draft, so its result is still reported.
            if (current.compose?.status == PrivateMessageComposeStatus.Sending) current else current.copy(compose = null)
        }
        if (previous.compose?.status != PrivateMessageComposeStatus.Sending) forms.remove(canonical)
    }

    override suspend fun clear(stationId: StationId) {
        val canonical = stationId.canonicalized()
        sessionGenerations.advance(canonical)
        openGenerations.advance(canonical)
        composeGenerations.advance(canonical)
        forms.remove(canonical)
        unreadChecks.remove(canonical)
        state(canonical).value = PrivateMessagesState(canonical)
    }

    private fun setComposeStatus(stationId: StationId, status: PrivateMessageComposeStatus) {
        state(stationId).update { current -> current.copy(compose = current.compose?.copy(status = status)) }
    }

    private fun state(stationId: StationId) = states.getOrPut(stationId) {
        MutableStateFlow(PrivateMessagesState(stationId))
    }

    private fun lock(stationId: StationId) = locks.getOrPut(stationId, ::Mutex)

    private fun ConcurrentHashMap<StationId, Int>.current(stationId: StationId): Int = get(stationId) ?: 0

    private fun ConcurrentHashMap<StationId, Int>.advance(stationId: StationId) {
        merge(stationId, 1, Int::plus)
    }

    private companion object {
        const val UNREAD_CHECK_INTERVAL_MILLIS = 120_000L
    }
}

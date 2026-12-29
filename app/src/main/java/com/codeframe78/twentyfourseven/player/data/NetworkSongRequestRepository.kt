package com.codeframe78.twentyfourseven.player.data

import com.codeframe78.twentyfourseven.player.domain.RequestSearchField
import com.codeframe78.twentyfourseven.player.domain.RequestSearchTarget
import com.codeframe78.twentyfourseven.player.domain.RequestSuggestionMode
import com.codeframe78.twentyfourseven.player.domain.SongRequestLoadStatus
import com.codeframe78.twentyfourseven.player.domain.SongRequestRepository
import com.codeframe78.twentyfourseven.player.domain.SongRequestState
import com.codeframe78.twentyfourseven.player.domain.StationId
import com.codeframe78.twentyfourseven.player.domain.MAX_REQUEST_MESSAGE_CHARACTERS
import com.codeframe78.twentyfourseven.player.domain.TrackRequestAvailability
import com.codeframe78.twentyfourseven.player.domain.TrackRequestAvailabilityResolver
import com.codeframe78.twentyfourseven.player.domain.TrackRequestStatus
import com.codeframe78.twentyfourseven.player.domain.AuthStatus
import com.codeframe78.twentyfourseven.player.domain.PreparedSongRequest
import com.codeframe78.twentyfourseven.player.domain.RequestConfirmationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.ConcurrentHashMap

internal class NetworkSongRequestRepository(
    private val remote: SongRequestRemoteDataSource,
) : SongRequestRepository {
    private val states = ConcurrentHashMap<StationId, MutableStateFlow<SongRequestState>>()
    private val locks = ConcurrentHashMap<StationId, Mutex>()

    override fun observeRequests(stationId: StationId): Flow<SongRequestState> = state(stationId).asStateFlow()

    override suspend fun search(stationId: StationId, query: String, field: RequestSearchField) =
        lock(stationId).withLock {
            val normalized = query.trim()
            if (normalized.isBlank()) {
                update(stationId) {
                    it.copy(errorMessage = "Enter something to search for.", notice = null, browseMessage = true)
                }
                return@withLock
            }
            val before = state(stationId).value
            update(stationId) { it.copy(status = SongRequestLoadStatus.Loading, query = normalized, searchField = field, errorMessage = null, notice = null, pendingRequest = null, browseMessage = true, searchTotal = null, nextSearchStart = null) }
            read(stationId, before) { remote.search(stationId, normalized, field) }
                .onSuccess { page ->
                    update(stationId) {
                        it.copy(
                            status = SongRequestLoadStatus.Ready,
                            searchResults = page.results,
                            searchTotal = page.totalResults,
                            nextSearchStart = page.nextStart,
                            tracks = emptyList(),
                            albumTitle = null,
                            errorMessage = null,
                            notice = if (page.results.isEmpty()) "No matching library results were found." else null,
                        )
                    }
                }
                .onFailure { failure(stationId, "Could not search this station right now.") }
        }

    override suspend fun loadMoreResults(stationId: StationId): Unit = lock(stationId).withLock {
        val current = state(stationId).value
        val start = current.nextSearchStart ?: return@withLock
        update(stationId) {
            it.copy(
                status = SongRequestLoadStatus.Loading,
                errorMessage = null,
                notice = null,
                pendingRequest = null,
                browseMessage = true,
            )
        }
        read(stationId, current) { remote.search(stationId, current.query, current.searchField, start) }
            .onSuccess { page ->
                update(stationId) {
                    it.copy(
                        status = SongRequestLoadStatus.Ready,
                        searchResults = (it.searchResults + page.results).distinct(),
                        searchTotal = page.totalResults ?: it.searchTotal,
                        nextSearchStart = page.nextStart?.takeIf { next -> next > start },
                    )
                }
            }
            .onFailure {
                // The results already shown stay, and the same page can be asked for again.
                update(stationId) {
                    it.copy(status = SongRequestLoadStatus.Ready, errorMessage = "Could not load more results right now.")
                }
            }
    }

    override suspend fun openSearchResult(stationId: StationId, target: RequestSearchTarget): Unit =
        lock(stationId).withLock {
            val before = state(stationId).value
            when (target) {
                is RequestSearchTarget.Album -> {
                    val knownAlbumTitle = state(stationId).value.searchResults
                        .firstOrNull { it.target == target }
                        ?.let { it.subtitle ?: it.title }
                    update(stationId) {
                        it.copy(
                            status = SongRequestLoadStatus.Loading,
                            albumTitle = knownAlbumTitle,
                            errorMessage = null,
                            notice = null,
                            pendingRequest = null,
                            browseMessage = true,
                        )
                    }
                    read(stationId, before) { remote.loadAlbum(stationId, target.albumId) }
                        .onSuccess { album ->
                            update(stationId) {
                                it.copy(
                                    status = SongRequestLoadStatus.Ready,
                                    searchResults = emptyList(),
                                    searchTotal = null,
                                    nextSearchStart = null,
                                    albumTitle = knownAlbumTitle ?: album.title,
                                    tracks = album.tracks,
                                    errorMessage = null,
                                    notice = if (album.tracks.isEmpty()) {
                                        "No requestable track listing was found for this album."
                                    } else {
                                        null
                                    },
                                )
                            }
                        }
                        .onFailure { failure(stationId, "Could not load this album right now.") }
                }

                is RequestSearchTarget.Artist -> {
                    update(stationId) {
                        it.copy(
                            status = SongRequestLoadStatus.Loading,
                            searchResults = emptyList(),
                            tracks = emptyList(),
                            albumTitle = null,
                            errorMessage = null,
                            notice = null,
                            pendingRequest = null,
                            browseMessage = true,
                            searchTotal = null,
                            nextSearchStart = null,
                        )
                    }
                    read(stationId, before) { remote.loadArtistAlbums(stationId, target.artistName) }
                        .onSuccess { results ->
                            update(stationId) {
                                it.copy(
                                    status = SongRequestLoadStatus.Ready,
                                    searchResults = results,
                                    errorMessage = null,
                                    notice = if (results.isEmpty()) {
                                        "No albums were found for this artist."
                                    } else {
                                        null
                                    },
                                )
                            }
                        }
                        .onFailure { failure(stationId, "Could not load this artist's albums right now.") }
                }
            }
        }

    override suspend fun suggest(stationId: StationId, mode: RequestSuggestionMode): Unit =
        lock(stationId).withLock {
            val before = state(stationId).value
            update(stationId) {
                it.copy(
                    status = SongRequestLoadStatus.Loading,
                    searchResults = emptyList(),
                    tracks = emptyList(),
                    albumTitle = null,
                    errorMessage = null,
                    notice = null,
                    pendingRequest = null,
                    browseMessage = true,
                    searchTotal = null,
                    nextSearchStart = null,
                )
            }
            read(stationId, before) { remote.suggest(stationId, mode) }
                .onSuccess { suggestion ->
                    update(stationId) {
                        it.copy(
                            status = SongRequestLoadStatus.Ready,
                            albumTitle = suggestion.title,
                            tracks = suggestion.tracks,
                            notice = if (suggestion.tracks.isEmpty()) {
                                "The station did not return an available suggestion."
                            } else {
                                null
                            },
                        )
                    }
                }
                .onFailure { failure(stationId, "Could not load a station suggestion right now.") }
        }

    override suspend fun prepareRequest(stationId: StationId, songId: String, accountDisplayName: String) = lock(stationId).withLock {
        val track = state(stationId).value.tracks.firstOrNull { it.songId == songId && it.eligible } ?: return@withLock
        prepare(stationId, track, accountDisplayName)
    }

    override suspend fun prepareRequest(stationId: StationId, track: com.codeframe78.twentyfourseven.player.domain.RequestableTrack, accountDisplayName: String) =
        lock(stationId).withLock {
            prepare(stationId, track, accountDisplayName)
        }

    // Deliberately outside the station lock: that lock is held across network calls, and switching station or
    // closing a dialog must not wait for them.
    override suspend fun cancelRequest(stationId: StationId) = update(stationId) {
        if (it.status == SongRequestLoadStatus.Submitting) {
            it
        } else {
            it.copy(pendingRequest = null, errorMessage = null, notice = null)
        }
    }

    override suspend fun clear(stationId: StationId) = lock(stationId).withLock {
        update(stationId) { it.copy(pendingRequest = null, transactionBlocks = emptyList()) }
    }

    override suspend fun confirmRequest(stationId: StationId, context: RequestConfirmationContext, message: String) = lock(stationId).withLock {
        val pending = state(stationId).value.pendingRequest ?: return@withLock
        val normalizedMessage = message.trim()
        require(normalizedMessage.length <= MAX_REQUEST_MESSAGE_CHARACTERS) { "Request message is too long" }
        val contextRejection = contextRejection(stationId, pending, context)
        if (contextRejection != null) {
            unavailable(stationId, contextRejection.rejectionMessage())
            return@withLock
        }
        update(stationId) { it.copy(status = SongRequestLoadStatus.Submitting, errorMessage = null, notice = null, browseMessage = false) }
        // The track list that exposed the Request action is the last station-provided
        // availability. Re-loading it here adds latency and cannot supersede the request
        // handler, which is the only authority that can accept or reject the request.
        runCatching { remote.submit(stationId, pending.track, normalizedMessage) }
            .onSuccess { result ->
                when (result) {
                    is RequestSubmissionResult.Submitted -> {
                        update(stationId) { current ->
                            current.copy(
                                status = SongRequestLoadStatus.Ready,
                                pendingRequest = null,
                                notice = result.message,
                                transactionBlocks = current.withoutLocalBlock(pending.track.identity),
                            )
                        }
                    }
                    is RequestSubmissionResult.Unconfirmed -> {
                        update(stationId) { current ->
                            current.copy(
                                status = SongRequestLoadStatus.Ready,
                                pendingRequest = null,
                                transactionBlocks = current.withoutLocalBlock(pending.track.identity),
                                errorMessage = result.message,
                            )
                        }
                    }
                    is RequestSubmissionResult.Rejected -> {
                        update(stationId) { current ->
                            current.copy(
                                status = SongRequestLoadStatus.Ready,
                                pendingRequest = null,
                                transactionBlocks = current.withoutLocalBlock(pending.track.identity),
                                errorMessage = result.message,
                            )
                        }
                    }
                    RequestSubmissionResult.AuthenticationRequired -> update(stationId) { current ->
                        current.copy(
                            status = SongRequestLoadStatus.Ready,
                            pendingRequest = null,
                            errorMessage = "Sign in to this station before requesting a song.",
                        )
                    }
                }
            }
            .onFailure { failure ->
                update(stationId) { current ->
                    current.copy(
                        status = SongRequestLoadStatus.Ready,
                        pendingRequest = null,
                        transactionBlocks = current.withoutLocalBlock(pending.track.identity),
                        errorMessage = "The station may have received this request, but confirmation could not be read. " +
                            "${confirmationFailureDetail(failure)} Check Queue before trying again. Nothing was retried.",
                    )
                }
            }
    }

    /**
     * Like runCatching, but a cancelled read stays cancelled and leaves the screen as it was [before] the read,
     * with no error.
     */
    private inline fun <T> read(stationId: StationId, before: SongRequestState, block: () -> T): Result<T> =
        runCatching(block).onFailure { failure ->
            if (failure is CancellationException) {
                update(stationId) { before.copy(pendingRequest = null, errorMessage = null, notice = null) }
                throw failure
            }
        }

    private fun state(stationId: StationId) = states.getOrPut(stationId) { MutableStateFlow(SongRequestState(stationId)) }

    private fun SongRequestState.withoutLocalBlock(identity: com.codeframe78.twentyfourseven.player.domain.RequestTrackIdentity) =
        transactionBlocks.filterNot { block ->
            block.identity != null && TrackRequestAvailabilityResolver.matches(identity, block.identity)
        }

    private fun lock(stationId: StationId) = locks.getOrPut(stationId, ::Mutex)
    private fun update(stationId: StationId, transform: (SongRequestState) -> SongRequestState) {
        state(stationId).update(transform)
    }
    private fun failure(stationId: StationId, message: String) = update(stationId) {
        it.copy(status = SongRequestLoadStatus.Error, pendingRequest = null, errorMessage = message, browseMessage = true)
    }

    private fun prepare(stationId: StationId, track: com.codeframe78.twentyfourseven.player.domain.RequestableTrack, accountDisplayName: String) {
        val normalizedName = accountDisplayName.trim()
        if (!track.eligible || normalizedName.isBlank()) return
        update(stationId) {
            it.copy(
                pendingRequest = PreparedSongRequest(stationId, normalizedName, track),
                notice = null,
                errorMessage = null,
            )
        }
    }

    private fun contextRejection(
        stationId: StationId,
        pending: PreparedSongRequest,
        context: RequestConfirmationContext,
    ): TrackRequestAvailability? {
        if (pending.stationId != stationId || context.auth.stationId != stationId) {
            return TrackRequestAvailability(
                TrackRequestStatus.StationUnavailable,
                "Request identity no longer matches the selected station.",
            )
        }
        if (context.auth.status != AuthStatus.SignedIn) {
            return TrackRequestAvailability(
                TrackRequestStatus.AuthenticationRequired,
                "Sign in to the selected station again before requesting.",
            )
        }
        if (context.auth.displayName?.trim() != pending.accountDisplayName) {
            return TrackRequestAvailability(
                TrackRequestStatus.AuthenticationRequired,
                "The signed-in account changed after confirmation opened.",
            )
        }
        return null
    }

    private fun unavailable(stationId: StationId, message: String) = update(stationId) {
        it.copy(status = SongRequestLoadStatus.Ready, pendingRequest = null, errorMessage = message, browseMessage = false)
    }

    private fun confirmationFailureDetail(failure: Throwable): String = when {
        failure is SocketTimeoutException -> "The confirmation timed out."
        failure is IOException && failure.message == "Station response was too large" ->
            "The confirmation page exceeded the safe response limit."
        failure is IOException && failure.message == "Too many station redirects" ->
            "The station returned too many confirmation redirects."
        failure is IOException && failure.message == "Untrusted request scheme" ->
            "The station redirected confirmation to an unsupported protocol."
        failure is IOException && failure.message == "Untrusted request host" ->
            "The station redirected confirmation to an unverified host."
        failure is IOException && failure.message == "Untrusted request port" ->
            "The station redirected confirmation to an unverified port."
        failure is IOException && failure.message == "Unrecognized station request confirmation" ->
            "The station response did not explicitly confirm the request."
        failure is IOException -> "The confirmation connection failed."
        else -> "The confirmation could not be processed."
    }

    private fun TrackRequestAvailability.rejectionMessage(): String = when (status) {
        TrackRequestStatus.InCurrentQueue, TrackRequestStatus.RecentlyPlayed ->
            "Track Recently Played. ${detail.orEmpty()}".trim()
        TrackRequestStatus.AuthenticationRequired -> "Sign In to Request. ${detail.orEmpty()}".trim()
        TrackRequestStatus.UserCooldown -> "Request Cooldown Active. ${detail.orEmpty()}".trim()
        TrackRequestStatus.MembershipRequired -> "VIP Membership Required. ${detail.orEmpty()}".trim()
        TrackRequestStatus.RequestLimitReached -> "Request Limit Reached. ${detail.orEmpty()}".trim()
        TrackRequestStatus.StationUnavailable -> "Station Unavailable. ${detail.orEmpty()}".trim()
        else -> "Requests Temporarily Unavailable. ${detail.orEmpty()}".trim()
    }
}

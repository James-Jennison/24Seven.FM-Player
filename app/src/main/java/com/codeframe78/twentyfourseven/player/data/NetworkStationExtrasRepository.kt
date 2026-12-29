package com.codeframe78.twentyfourseven.player.data

import com.codeframe78.twentyfourseven.player.domain.AlbumReviewsState
import com.codeframe78.twentyfourseven.player.domain.AlbumReviewsStatus
import com.codeframe78.twentyfourseven.player.domain.CalendarStatus
import com.codeframe78.twentyfourseven.player.domain.EditableProfile
import com.codeframe78.twentyfourseven.player.domain.MemberFavoritesState
import com.codeframe78.twentyfourseven.player.domain.MemberListSort
import com.codeframe78.twentyfourseven.player.domain.MembersState
import com.codeframe78.twentyfourseven.player.domain.MembersStatus
import com.codeframe78.twentyfourseven.player.domain.MemberFavoritesStatus
import com.codeframe78.twentyfourseven.player.domain.MemberProfileState
import com.codeframe78.twentyfourseven.player.domain.MemberProfileStatus
import com.codeframe78.twentyfourseven.player.domain.PLAYED_HISTORY_BLOCK_HOURS
import com.codeframe78.twentyfourseven.player.domain.PlayedHistoryState
import com.codeframe78.twentyfourseven.player.domain.PlayedHistoryStatus
import com.codeframe78.twentyfourseven.player.domain.ProfileEditState
import com.codeframe78.twentyfourseven.player.domain.ProfileEditStatus
import com.codeframe78.twentyfourseven.player.domain.RecentlyAddedStatus
import com.codeframe78.twentyfourseven.player.domain.StationExtrasRepository
import com.codeframe78.twentyfourseven.player.domain.StationExtrasState
import com.codeframe78.twentyfourseven.player.domain.StationId
import com.codeframe78.twentyfourseven.player.domain.StationNewsStatus
import com.codeframe78.twentyfourseven.player.domain.canonicalized
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap

internal class NetworkStationExtrasRepository(
    private val remote: ExtrasRemoteDataSource,
) : StationExtrasRepository {
    private val states = ConcurrentHashMap<StationId, MutableStateFlow<StationExtrasState>>()
    private val memberLocks = ConcurrentHashMap<StationId, Mutex>()
    private val writeLocks = ConcurrentHashMap<StationId, Mutex>()

    override fun observeExtras(stationId: StationId): Flow<StationExtrasState> =
        state(stationId.canonicalized()).asStateFlow()

    override suspend fun openProfile(stationId: StationId, username: String) {
        val name = username.trim()
        if (name.isEmpty()) return
        val state = state(stationId.canonicalized())
        state.update { it.copy(profile = MemberProfileState(MemberProfileStatus.Loading, name)) }
        val loaded = try {
            val profile = remote.profile(state.value.stationId, name)
            if (profile == null) {
                MemberProfileState(MemberProfileStatus.NotFound, name)
            } else {
                MemberProfileState(MemberProfileStatus.Ready, name, profile)
            }
        } catch (cancellation: CancellationException) {
            state.update { if (it.profile.isLoading(name)) it.copy(profile = MemberProfileState()) else it }
            throw cancellation
        } catch (failure: Exception) {
            MemberProfileState(MemberProfileStatus.Error, name, stationSide = failure.isStationSideFailure())
        }
        // A card the listener already closed, or replaced with another member's, is left alone.
        state.update { if (it.profile.isLoading(name)) it.copy(profile = loaded) else it }
    }

    override suspend fun closeProfile(stationId: StationId) {
        state(stationId.canonicalized()).update { it.copy(profile = MemberProfileState()) }
    }

    override suspend fun openMemberFavorites(stationId: StationId, memberName: String, memberNumber: String) {
        val state = state(stationId.canonicalized())
        state.update { it.copy(memberFavorites = MemberFavoritesState(MemberFavoritesStatus.Loading, memberName)) }
        val loaded = try {
            val page = remote.memberFavorites(state.value.stationId, memberNumber)
            MemberFavoritesState(
                MemberFavoritesStatus.Ready,
                memberName,
                page.tracks,
                memberNumber = memberNumber,
                nextPage = page.nextPage.takeIf { page.tracks.isNotEmpty() },
                totalTracks = page.totalTracks,
            )
        } catch (cancellation: CancellationException) {
            state.update {
                if (it.memberFavorites.isLoading(memberName)) it.copy(memberFavorites = MemberFavoritesState()) else it
            }
            throw cancellation
        } catch (_: FavoritesAuthenticationRequiredException) {
            MemberFavoritesState(MemberFavoritesStatus.SignInRequired, memberName)
        } catch (failure: Exception) {
            MemberFavoritesState(MemberFavoritesStatus.Error, memberName, stationSide = failure.isStationSideFailure())
        }
        state.update { if (it.memberFavorites.isLoading(memberName)) it.copy(memberFavorites = loaded) else it }
    }

    override suspend fun loadMoreMemberFavorites(stationId: StationId) {
        val state = state(stationId.canonicalized())
        val before = state.getAndUpdate {
            val list = it.memberFavorites
            if (list.canLoadMore()) it.copy(memberFavorites = list.copy(loadingMore = true, moreFailed = false)) else it
        }.memberFavorites
        if (!before.canLoadMore()) return
        val next = before.nextPage ?: return
        // Applied only to the same member's list still waiting for this page.
        fun finish(transform: (MemberFavoritesState) -> MemberFavoritesState) = state.update {
            val list = it.memberFavorites
            val waiting = list.loadingMore && list.memberNumber == before.memberNumber && list.nextPage == next
            if (waiting) it.copy(memberFavorites = transform(list)) else it
        }
        try {
            val page = remote.memberFavorites(state.value.stationId, before.memberNumber, next)
            finish {
                it.copy(
                    tracks = mergeFavoritePage(it.tracks, page.tracks),
                    nextPage = page.nextPage.takeIf { number -> page.tracks.isNotEmpty() && number != null && number > next },
                    totalTracks = page.totalTracks ?: it.totalTracks,
                    loadingMore = false,
                )
            }
        } catch (cancellation: CancellationException) {
            finish { it.copy(loadingMore = false) }
            throw cancellation
        } catch (_: FavoritesAuthenticationRequiredException) {
            finish { MemberFavoritesState(MemberFavoritesStatus.SignInRequired, it.memberName) }
        } catch (_: Exception) {
            finish { it.copy(loadingMore = false, moreFailed = true) }
        }
    }

    override suspend fun closeMemberFavorites(stationId: StationId) {
        state(stationId.canonicalized()).update { it.copy(memberFavorites = MemberFavoritesState()) }
    }

    override suspend fun loadHistory(stationId: StationId, date: LocalDate, startHour: Int) {
        val block = startHour.coerceIn(0, 24 - PLAYED_HISTORY_BLOCK_HOURS)
            .let { it - it % PLAYED_HISTORY_BLOCK_HOURS }
        val state = state(stationId.canonicalized())
        state.update { it.copy(history = PlayedHistoryState(PlayedHistoryStatus.Loading, date, block)) }
        val loaded = try {
            PlayedHistoryState(
                PlayedHistoryStatus.Ready,
                date,
                block,
                remote.history(state.value.stationId, date, block),
            )
        } catch (cancellation: CancellationException) {
            state.update { if (it.history.isLoading(date, block)) it.copy(history = PlayedHistoryState()) else it }
            throw cancellation
        } catch (failure: Exception) {
            PlayedHistoryState(PlayedHistoryStatus.Error, date, block, stationSide = failure.isStationSideFailure())
        }
        state.update { if (it.history.isLoading(date, block)) it.copy(history = loaded) else it }
    }

    override suspend fun closeHistory(stationId: StationId) {
        state(stationId.canonicalized()).update { it.copy(history = PlayedHistoryState()) }
    }

    override suspend fun refreshNews(stationId: StationId) {
        val state = state(stationId.canonicalized())
        if (state.value.news.status == StationNewsStatus.Loading) return
        state.update { it.copy(news = it.news.copy(status = StationNewsStatus.Loading)) }
        try {
            val stories = remote.news(state.value.stationId)
            state.update { it.copy(news = it.news.copy(status = StationNewsStatus.Ready, stories = stories)) }
        } catch (cancellation: CancellationException) {
            state.update { it.copy(news = it.news.copy(status = StationNewsStatus.Idle)) }
            throw cancellation
        } catch (failure: Exception) {
            state.update { it.copy(news = it.news.copy(status = StationNewsStatus.Error, stationSide = failure.isStationSideFailure())) }
        }
    }

    override suspend fun refreshRecentlyAdded(stationId: StationId) {
        val state = state(stationId.canonicalized())
        if (state.value.recentlyAdded.status == RecentlyAddedStatus.Loading) return
        state.update { it.copy(recentlyAdded = it.recentlyAdded.copy(status = RecentlyAddedStatus.Loading)) }
        try {
            val batches = remote.recentlyAdded(state.value.stationId)
            state.update {
                it.copy(recentlyAdded = it.recentlyAdded.copy(status = RecentlyAddedStatus.Ready, batches = batches))
            }
        } catch (cancellation: CancellationException) {
            state.update { it.copy(recentlyAdded = it.recentlyAdded.copy(status = RecentlyAddedStatus.Idle)) }
            throw cancellation
        } catch (failure: Exception) {
            state.update { it.copy(recentlyAdded = it.recentlyAdded.copy(status = RecentlyAddedStatus.Error, stationSide = failure.isStationSideFailure())) }
        }
    }

    override suspend fun openAlbumReviews(stationId: StationId, albumId: String) {
        val state = state(stationId.canonicalized())
        state.update { it.copy(albumReviews = AlbumReviewsState(albumId, AlbumReviewsStatus.Loading)) }
        val loaded = try {
            val page = remote.albumReviews(state.value.stationId, albumId)
            AlbumReviewsState(albumId, AlbumReviewsStatus.Ready, page.reviews)
        } catch (cancellation: CancellationException) {
            state.update { if (it.albumReviews.isLoading(albumId)) it.copy(albumReviews = AlbumReviewsState()) else it }
            throw cancellation
        } catch (failure: Exception) {
            AlbumReviewsState(albumId, AlbumReviewsStatus.Error, stationSide = failure.isStationSideFailure())
        }
        state.update { if (it.albumReviews.isLoading(albumId)) it.copy(albumReviews = loaded) else it }
    }

    override suspend fun closeAlbumReviews(stationId: StationId) {
        state(stationId.canonicalized()).update { it.copy(albumReviews = AlbumReviewsState()) }
    }

    override suspend fun openMembers(stationId: StationId) {
        val canonical = stationId.canonicalized()
        val state = state(canonical)
        memberLock(canonical).withLock {
            val current = state.value.members
            state.update { it.copy(members = current.copy(status = MembersStatus.Loading, members = emptyList(), nextStart = null)) }
            val loaded = try {
                val online = remote.onlineNow(canonical)
                val page = remote.members(canonical, current.query, current.sort, 0)
                MembersState(
                    status = MembersStatus.Ready,
                    online = online.members,
                    visitors = online.visitors,
                    totalMembers = online.totalMembers,
                    query = current.query,
                    sort = current.sort,
                    members = page.members,
                    nextStart = page.nextStart,
                )
            } catch (cancellation: CancellationException) {
                state.update { it.copy(members = MembersState()) }
                throw cancellation
            } catch (failure: Exception) {
                current.copy(status = MembersStatus.Error, stationSide = failure.isStationSideFailure())
            }
            state.update { if (it.members.status == MembersStatus.Loading) it.copy(members = loaded) else it }
        }
    }

    override suspend fun searchMembers(stationId: StationId, query: String, sort: MemberListSort) {
        val canonical = stationId.canonicalized()
        val state = state(canonical)
        memberLock(canonical).withLock {
            val current = state.value.members
            if (current.status == MembersStatus.Closed) return
            val trimmed = query.trim().take(MAX_QUERY_CHARACTERS)
            state.update {
                it.copy(members = current.copy(status = MembersStatus.Loading, query = trimmed, sort = sort, members = emptyList(), nextStart = null))
            }
            val loaded = try {
                val page = remote.members(canonical, trimmed, sort, 0)
                current.copy(status = MembersStatus.Ready, query = trimmed, sort = sort, members = page.members, nextStart = page.nextStart)
            } catch (cancellation: CancellationException) {
                state.update { it.copy(members = current.copy(query = trimmed, sort = sort)) }
                throw cancellation
            } catch (failure: Exception) {
                current.copy(status = MembersStatus.Error, query = trimmed, sort = sort, members = emptyList(), nextStart = null, stationSide = failure.isStationSideFailure())
            }
            state.update { if (it.members.status == MembersStatus.Loading) it.copy(members = loaded) else it }
        }
    }

    override suspend fun loadMoreMembers(stationId: StationId) {
        val canonical = stationId.canonicalized()
        val state = state(canonical)
        memberLock(canonical).withLock {
            val current = state.value.members
            val start = current.nextStart ?: return
            if (current.status != MembersStatus.Ready) return
            state.update { it.copy(members = current.copy(status = MembersStatus.Loading)) }
            val loaded = try {
                val page = remote.members(canonical, current.query, current.sort, start)
                val known = current.members.map { it.username.lowercase() }.toHashSet()
                current.copy(
                    status = MembersStatus.Ready,
                    members = (current.members + page.members.filterNot { it.username.lowercase() in known }).take(MAX_MEMBERS),
                    nextStart = page.nextStart?.takeIf { it > start },
                )
            } catch (cancellation: CancellationException) {
                state.update { it.copy(members = current) }
                throw cancellation
            } catch (_: Exception) {
                // The rows already shown stay; only the next page failed.
                current.copy(status = MembersStatus.Ready)
            }
            state.update { if (it.members.status == MembersStatus.Loading) it.copy(members = loaded) else it }
        }
    }

    override suspend fun closeMembers(stationId: StationId) {
        state(stationId.canonicalized()).update { it.copy(members = MembersState()) }
    }

    override suspend fun refreshCalendar(stationId: StationId) {
        val state = state(stationId.canonicalized())
        if (state.value.calendar.status == CalendarStatus.Loading) return
        state.update { it.copy(calendar = it.calendar.copy(status = CalendarStatus.Loading)) }
        try {
            val days = remote.calendar(state.value.stationId)
            state.update { it.copy(calendar = it.calendar.copy(status = CalendarStatus.Ready, days = days)) }
        } catch (cancellation: CancellationException) {
            state.update { it.copy(calendar = it.calendar.copy(status = CalendarStatus.Idle)) }
            throw cancellation
        } catch (failure: Exception) {
            state.update { it.copy(calendar = it.calendar.copy(status = CalendarStatus.Error, stationSide = failure.isStationSideFailure())) }
        }
    }

    override suspend fun openProfileEditor(stationId: StationId) {
        val canonical = stationId.canonicalized()
        val state = state(canonical)
        writeLock(canonical).withLock {
            state.update { it.copy(profileEdit = ProfileEditState(ProfileEditStatus.Loading)) }
            val loaded = try {
                ProfileEditState(ProfileEditStatus.Ready, remote.profileEditForm(canonical))
            } catch (cancellation: CancellationException) {
                state.update { it.copy(profileEdit = ProfileEditState()) }
                throw cancellation
            } catch (_: FavoritesAuthenticationRequiredException) {
                ProfileEditState(ProfileEditStatus.SignInRequired)
            } catch (failure: Exception) {
                ProfileEditState(ProfileEditStatus.Error, message = failure.profileLoadMessage())
            }
            state.update { if (it.profileEdit.status == ProfileEditStatus.Loading) it.copy(profileEdit = loaded) else it }
        }
    }

    override suspend fun updateProfileDraft(stationId: StationId, profile: EditableProfile) {
        state(stationId.canonicalized()).update { current ->
            val edit = current.profileEdit
            if (edit.status == ProfileEditStatus.Ready || edit.status == ProfileEditStatus.Saved) {
                current.copy(profileEdit = edit.copy(draft = profile))
            } else {
                current
            }
        }
    }

    override suspend fun saveProfile(stationId: StationId, profile: EditableProfile) {
        val canonical = stationId.canonicalized()
        val state = state(canonical)
        writeLock(canonical).withLock {
            // What is being sent stays the draft, so a save that fails keeps it on screen.
            val current = state.value.profileEdit.copy(draft = profile)
            val form = current.form ?: return
            if (current.status != ProfileEditStatus.Ready && current.status != ProfileEditStatus.Saved) return
            state.update { it.copy(profileEdit = current.copy(status = ProfileEditStatus.Saving, message = null)) }
            val saved = try {
                val kept = remote.saveProfile(canonical, form, profile)
                val expected = profile.copy(flag = form.flags.firstOrNull { it.value == profile.flag }?.value ?: form.profile.flag)
                if (kept.profile.sameEditableValues(expected)) {
                    ProfileEditState(ProfileEditStatus.Saved, kept, "Your profile was saved.")
                } else {
                    ProfileEditState(ProfileEditStatus.Ready, kept, "The station kept the profile shown here; not every change was accepted.")
                }
            } catch (cancellation: CancellationException) {
                state.update {
                    if (it.profileEdit.status != ProfileEditStatus.Saving) {
                        it
                    } else {
                        it.copy(profileEdit = current.copy(status = ProfileEditStatus.Ready))
                    }
                }
                throw cancellation
            } catch (_: FavoritesAuthenticationRequiredException) {
                ProfileEditState(ProfileEditStatus.SignInRequired)
            } catch (failure: Exception) {
                // The post may have reached the station; the form is shown again so the member can check it.
                val refused = (failure as? StationHttpException)?.let { " The station answered HTTP ${it.status}." }.orEmpty()
                current.copy(
                    status = ProfileEditStatus.Ready,
                    message = "Saving did not complete.$refused Reopen Edit profile to see what the station kept.",
                )
            }
            // A session that ended meanwhile cleared the editor, which stays as that left it.
            state.update { if (it.profileEdit.status == ProfileEditStatus.Saving) it.copy(profileEdit = saved) else it }
        }
    }

    override suspend fun closeProfileEditor(stationId: StationId) {
        state(stationId.canonicalized()).update { current ->
            if (current.profileEdit.status == ProfileEditStatus.Saving) current else current.copy(profileEdit = ProfileEditState())
        }
    }

    override suspend fun clearSignedInState(stationId: StationId) {
        state(stationId.canonicalized()).update {
            it.copy(profileEdit = ProfileEditState(), memberFavorites = MemberFavoritesState())
        }
    }

    override suspend fun expireSignedInState(stationId: StationId) {
        state(stationId.canonicalized()).update {
            val edit = it.profileEdit
            val list = it.memberFavorites
            it.copy(
                profileEdit = if (edit.status == ProfileEditStatus.Closed) edit else ProfileEditState(ProfileEditStatus.SignInRequired),
                memberFavorites = if (list.status == MemberFavoritesStatus.Closed) {
                    list
                } else {
                    MemberFavoritesState(MemberFavoritesStatus.SignInRequired, list.memberName)
                },
            )
        }
    }

    private fun EditableProfile.sameEditableValues(other: EditableProfile): Boolean =
        realName.trim() == other.realName.trim() && location.trim() == other.location.trim() &&
            flag == other.flag && occupation.trim() == other.occupation.trim() &&
            interests.trim() == other.interests.trim() && website.trim() == other.website.trim() &&
            signature.trim() == other.signature.trim() && bio.trim() == other.bio.trim() &&
            newsletter == other.newsletter && hideOnlineStatus == other.hideOnlineStatus

    private fun Exception.profileLoadMessage(): String =
        if (isStationSideFailure()) {
            "The station's profile page is not responding. This is a problem on the station, not with your account. Try again later."
        } else {
            "Your profile could not be loaded right now."
        }

    private fun AlbumReviewsState.isLoading(id: String) = status == AlbumReviewsStatus.Loading && albumId == id

    private fun memberLock(stationId: StationId) = memberLocks.getOrPut(stationId, ::Mutex)

    private fun writeLock(stationId: StationId) = writeLocks.getOrPut(stationId, ::Mutex)

    private fun MemberProfileState.isLoading(name: String) =
        status == MemberProfileStatus.Loading && requestedName == name

    private fun MemberFavoritesState.canLoadMore() =
        status == MemberFavoritesStatus.Ready && nextPage != null && !loadingMore

    private fun MemberFavoritesState.isLoading(name: String) =
        status == MemberFavoritesStatus.Loading && memberName == name

    private fun PlayedHistoryState.isLoading(date: LocalDate, block: Int) =
        status == PlayedHistoryStatus.Loading && this.date == date && startHour == block

    private fun state(stationId: StationId): MutableStateFlow<StationExtrasState> =
        states.getOrPut(stationId) { MutableStateFlow(StationExtrasState(stationId)) }

    private companion object {
        const val MAX_QUERY_CHARACTERS = 60
        const val MAX_MEMBERS = 2_000
    }
}

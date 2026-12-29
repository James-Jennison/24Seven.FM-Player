package com.codeframe78.twentyfourseven.player.data

import com.codeframe78.twentyfourseven.player.domain.AlbumReview
import com.codeframe78.twentyfourseven.player.domain.AlbumReviewsStatus
import com.codeframe78.twentyfourseven.player.domain.CalendarDay
import com.codeframe78.twentyfourseven.player.domain.CalendarEntry
import com.codeframe78.twentyfourseven.player.domain.CalendarEntryKind
import com.codeframe78.twentyfourseven.player.domain.CalendarStatus
import com.codeframe78.twentyfourseven.player.domain.EditableProfile
import com.codeframe78.twentyfourseven.player.domain.loadFailureText
import com.codeframe78.twentyfourseven.player.domain.FavoriteTrack
import com.codeframe78.twentyfourseven.player.domain.FlagOption
import com.codeframe78.twentyfourseven.player.domain.MemberListSort
import com.codeframe78.twentyfourseven.player.domain.MemberSummary
import com.codeframe78.twentyfourseven.player.domain.MembersStatus
import com.codeframe78.twentyfourseven.player.domain.OnlineMember
import com.codeframe78.twentyfourseven.player.domain.ProfileEditForm
import com.codeframe78.twentyfourseven.player.domain.ProfileEditState
import com.codeframe78.twentyfourseven.player.domain.ProfileEditStatus
import com.codeframe78.twentyfourseven.player.domain.RecentlyAddedAlbum
import com.codeframe78.twentyfourseven.player.domain.RecentlyAddedBatch
import com.codeframe78.twentyfourseven.player.domain.RecentlyAddedStatus
import com.codeframe78.twentyfourseven.player.domain.MemberFavoritesState
import com.codeframe78.twentyfourseven.player.domain.MemberFavoritesStatus
import com.codeframe78.twentyfourseven.player.domain.MemberProfile
import com.codeframe78.twentyfourseven.player.domain.MemberProfileStatus
import com.codeframe78.twentyfourseven.player.domain.PlayedHistoryEntry
import com.codeframe78.twentyfourseven.player.domain.PlayedHistoryStatus
import com.codeframe78.twentyfourseven.player.domain.StationId
import com.codeframe78.twentyfourseven.player.domain.StationNewsStatus
import com.codeframe78.twentyfourseven.player.domain.StationNewsStory
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.time.LocalDate
import java.time.MonthDay

@OptIn(ExperimentalCoroutinesApi::class)
class NetworkStationExtrasRepositoryTest {
    private val station = StationId("sst")

    @Test
    fun `a profile opens, reports an unknown member, and closes`() = runTest {
        val repository = NetworkStationExtrasRepository(FakeRemote())

        repository.openProfile(station, " Listener ")
        with(repository.observeExtras(station).first().profile) {
            assertEquals(MemberProfileStatus.Ready, status)
            assertEquals("Listener", profile?.username)
        }

        repository.openProfile(station, "Nobody")
        assertEquals(MemberProfileStatus.NotFound, repository.observeExtras(station).first().profile.status)

        repository.closeProfile(station)
        with(repository.observeExtras(station).first().profile) {
            assertEquals(MemberProfileStatus.Closed, status)
            assertNull(profile)
        }
    }

    @Test
    fun `a member's favorites open, report a needed sign-in or a failure, and close`() = runTest {
        val repository = NetworkStationExtrasRepository(FakeRemote())

        repository.openMemberFavorites(station, "Listener", "4821")
        with(repository.observeExtras(station).first().memberFavorites) {
            assertEquals(MemberFavoritesStatus.Ready, status)
            assertEquals("Listener", memberName)
            assertEquals("Opening", tracks.single().title)
        }

        repository.closeMemberFavorites(station)
        with(repository.observeExtras(station).first().memberFavorites) {
            assertEquals(MemberFavoritesStatus.Closed, status)
            assertEquals(emptyList<FavoriteTrack>(), tracks)
        }

        val signedOut = NetworkStationExtrasRepository(FakeRemote(failure = FavoritesAuthenticationRequiredException()))
        signedOut.openMemberFavorites(station, "Listener", "4821")
        assertEquals(MemberFavoritesStatus.SignInRequired, signedOut.observeExtras(station).first().memberFavorites.status)

        val offline = NetworkStationExtrasRepository(FakeRemote(failure = IOException("offline")))
        offline.openMemberFavorites(station, "Listener", "4821")
        with(offline.observeExtras(station).first().memberFavorites) {
            assertEquals(MemberFavoritesStatus.Error, status)
            assertEquals("Listener", memberName)
        }
    }

    @Test
    fun `the next page of a member's list is added without repeats and a failed one keeps the rows`() = runTest {
        val remote = FakeRemote(memberPages = 2)
        val repository = NetworkStationExtrasRepository(remote)
        repository.openMemberFavorites(station, "Listener", "4821")

        remote.moreFailure = IOException("offline")
        repository.loadMoreMemberFavorites(station)
        with(repository.observeExtras(station).first().memberFavorites) {
            assertEquals(true, moreFailed)
            assertEquals(1, tracks.size)
            assertEquals(2, nextPage)
        }

        remote.moreFailure = null
        repository.loadMoreMemberFavorites(station)
        with(repository.observeExtras(station).first().memberFavorites) {
            assertEquals(listOf("Opening", "Finale"), tracks.map { it.title })
            assertEquals(null, nextPage)
            assertEquals(2, totalTracks)
            assertEquals(false, loadingMore)
            assertEquals(false, moreFailed)
        }
    }

    @Test
    fun `history loads the two-hour block that contains the requested hour`() = runTest {
        val remote = FakeRemote()
        val repository = NetworkStationExtrasRepository(remote)
        val date = LocalDate.of(2026, 10, 2)

        repository.loadHistory(station, date, 3)

        with(repository.observeExtras(station).first().history) {
            assertEquals(PlayedHistoryStatus.Ready, status)
            assertEquals(date, this.date)
            assertEquals(2, startHour)
            assertEquals("Opening", entries.single().title)
        }
        assertEquals(listOf(date to 2), remote.historyRequests)
    }

    @Test
    fun `failures are reported per feature without disturbing the others`() = runTest {
        val repository = NetworkStationExtrasRepository(FakeRemote(failure = IOException("offline")))

        repository.openProfile(station, "Listener")
        repository.loadHistory(station, LocalDate.of(2026, 10, 2), 0)
        repository.refreshNews(station)

        val state = repository.observeExtras(station).first()
        assertEquals(MemberProfileStatus.Error, state.profile.status)
        assertEquals(PlayedHistoryStatus.Error, state.history.status)
        assertEquals(StationNewsStatus.Error, state.news.status)
    }

    @Test
    fun `news loads the station's stories`() = runTest {
        val repository = NetworkStationExtrasRepository(FakeRemote())

        repository.refreshNews(station)

        with(repository.observeExtras(station).first().news) {
            assertEquals(StationNewsStatus.Ready, status)
            assertEquals("Playlist update", stories.single().title)
        }
    }

    @Test
    fun `recently added and the calendar load once and report errors`() = runTest {
        val repository = NetworkStationExtrasRepository(FakeRemote())
        repository.refreshRecentlyAdded(station)
        repository.refreshCalendar(station)
        with(repository.observeExtras(station).first()) {
            assertEquals(RecentlyAddedStatus.Ready, recentlyAdded.status)
            assertEquals("B000000001", recentlyAdded.batches.single().albums.single().albumId)
            assertEquals(CalendarStatus.Ready, calendar.status)
            assertEquals(MonthDay.of(1, 1), calendar.days.single().day)
        }

        val offline = NetworkStationExtrasRepository(FakeRemote(failure = IOException("offline")))
        offline.refreshRecentlyAdded(station)
        offline.refreshCalendar(station)
        with(offline.observeExtras(station).first()) {
            assertEquals(RecentlyAddedStatus.Error, recentlyAdded.status)
            assertEquals(CalendarStatus.Error, calendar.status)
        }
    }

    @Test
    fun `album reviews open for one album and close`() = runTest {
        val repository = NetworkStationExtrasRepository(FakeRemote())

        repository.openAlbumReviews(station, "B000000001")
        with(repository.observeExtras(station).first().albumReviews) {
            assertEquals(AlbumReviewsStatus.Ready, status)
            assertEquals("B000000001", albumId)
            assertEquals(listOf("Great Score"), reviews.map { it.title })
        }

        repository.closeAlbumReviews(station)
        assertEquals(AlbumReviewsStatus.Closed, repository.observeExtras(station).first().albumReviews.status)

        val offline = NetworkStationExtrasRepository(FakeRemote(failure = IOException("offline")))
        offline.openAlbumReviews(station, "B000000001")
        assertEquals(AlbumReviewsStatus.Error, offline.observeExtras(station).first().albumReviews.status)
    }

    @Test
    fun `members open with the online block, search again, page on, and close`() = runTest {
        val remote = FakeRemote()
        val repository = NetworkStationExtrasRepository(remote)

        repository.openMembers(station)
        with(repository.observeExtras(station).first().members) {
            assertEquals(MembersStatus.Ready, status)
            assertEquals(listOf("Listener"), online.map { it.username })
            assertEquals(760, visitors)
            assertEquals(listOf("Member One", "Member Two"), members.map { it.username })
            assertEquals(2, nextStart)
        }
        assertEquals(listOf(Triple("", MemberListSort.Newest, 0)), remote.memberRequests)

        repository.loadMoreMembers(station)
        with(repository.observeExtras(station).first().members) {
            // The second page repeats one row, which is not shown twice.
            assertEquals(listOf("Member One", "Member Two", "Member Three"), members.map { it.username })
            assertNull(nextStart)
        }

        repository.searchMembers(station, " two ", MemberListSort.Name)
        with(repository.observeExtras(station).first().members) {
            assertEquals("two", query)
            assertEquals(MemberListSort.Name, sort)
            assertEquals(listOf("Member One", "Member Two"), members.map { it.username })
        }
        assertEquals(Triple("two", MemberListSort.Name, 0), remote.memberRequests.last())

        repository.closeMembers(station)
        assertEquals(MembersStatus.Closed, repository.observeExtras(station).first().members.status)
    }

    @Test
    fun `the profile editor loads the form, saves it, and reports what the station kept`() = runTest {
        val remote = FakeRemote()
        val repository = NetworkStationExtrasRepository(remote)

        repository.openProfileEditor(station)
        with(repository.observeExtras(station).first().profileEdit) {
            assertEquals(ProfileEditStatus.Ready, status)
            assertEquals("Pat Listener", form?.profile?.realName)
        }

        val edited = EditableProfile(realName = "Pat L.", location = "Springfield", flag = "us.gif", newsletter = true)
        repository.saveProfile(station, edited)
        assertEquals(listOf(edited), remote.savedProfiles)
        with(repository.observeExtras(station).first().profileEdit) {
            assertEquals(ProfileEditStatus.Saved, status)
            assertEquals("Pat L.", form?.profile?.realName)
        }

        val stubborn = FakeRemote(keepsEdits = false)
        val ignored = NetworkStationExtrasRepository(stubborn)
        ignored.openProfileEditor(station)
        ignored.saveProfile(station, edited)
        with(ignored.observeExtras(station).first().profileEdit) {
            assertEquals(ProfileEditStatus.Ready, status)
            assertEquals("Pat Listener", form?.profile?.realName)
            assertEquals("The station kept the profile shown here; not every change was accepted.", message)
        }

        val signedOut = NetworkStationExtrasRepository(FakeRemote(failure = FavoritesAuthenticationRequiredException()))
        signedOut.openProfileEditor(station)
        assertEquals(ProfileEditStatus.SignInRequired, signedOut.observeExtras(station).first().profileEdit.status)
    }

    @Test
    fun `a station error page is reported as the station's problem, not the member's`() = runTest {
        val broken = NetworkStationExtrasRepository(FakeRemote(failure = StationHttpException(500)))
        broken.openProfileEditor(station)
        with(broken.observeExtras(station).first().profileEdit) {
            assertEquals(ProfileEditStatus.Error, status)
            assertTrue(message.orEmpty().contains("problem on the station"))
        }

        val offline = NetworkStationExtrasRepository(FakeRemote(failure = java.io.IOException("offline")))
        offline.openProfileEditor(station)
        assertEquals(
            "Your profile could not be loaded right now.",
            offline.observeExtras(station).first().profileEdit.message,
        )
    }

    @Test
    fun `a refused profile save names the station's answer`() = runTest {
        val repository = NetworkStationExtrasRepository(FakeRemote(saveFailure = StationHttpException(403)))
        repository.openProfileEditor(station)
        repository.saveProfile(station, EditableProfile(realName = "Pat L."))
        with(repository.observeExtras(station).first().profileEdit) {
            assertEquals(ProfileEditStatus.Ready, status)
            assertTrue(message.orEmpty().contains("HTTP 403"))
        }
    }

    @Test
    fun `unsaved profile changes are held through a failed save and dropped once saved`() = runTest {
        val edited = EditableProfile(realName = "Pat L.", bio = "New bio")
        val failing = NetworkStationExtrasRepository(FakeRemote(saveFailure = StationHttpException(503)))
        failing.openProfileEditor(station)
        failing.updateProfileDraft(station, edited)
        assertEquals(edited, failing.observeExtras(station).first().profileEdit.draft)
        failing.saveProfile(station, edited)
        assertEquals(edited, failing.observeExtras(station).first().profileEdit.draft)
        failing.closeProfileEditor(station)
        assertNull(failing.observeExtras(station).first().profileEdit.draft)

        val saving = NetworkStationExtrasRepository(FakeRemote())
        saving.openProfileEditor(station)
        saving.updateProfileDraft(station, edited)
        saving.saveProfile(station, edited)
        assertNull(saving.observeExtras(station).first().profileEdit.draft)
    }

    @Test
    fun `an ended session stays cleared when a save in flight answers afterwards`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val repository = NetworkStationExtrasRepository(FakeRemote(saveGate = gate))
        repository.openMemberFavorites(station, "Listener", "4821")
        repository.openProfileEditor(station)
        val saving = launch { repository.saveProfile(station, EditableProfile(realName = "Pat L.")) }
        runCurrent()
        assertEquals(ProfileEditStatus.Saving, repository.observeExtras(station).first().profileEdit.status)

        repository.clearSignedInState(station)
        gate.complete(Unit)
        saving.join()

        with(repository.observeExtras(station).first()) {
            assertEquals(ProfileEditStatus.Closed, profileEdit.status)
            assertNull(profileEdit.form)
            assertEquals(MemberFavoritesStatus.Closed, memberFavorites.status)
        }
    }

    @Test
    fun `a session the station ended asks for sign-in again even when a save in flight answers afterwards`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val repository = NetworkStationExtrasRepository(FakeRemote(saveGate = gate))
        repository.openMemberFavorites(station, "Listener", "4821")
        repository.openProfileEditor(station)
        val saving = launch { repository.saveProfile(station, EditableProfile(realName = "Pat L.")) }
        runCurrent()

        repository.expireSignedInState(station)
        gate.complete(Unit)
        saving.join()

        with(repository.observeExtras(station).first()) {
            assertEquals(ProfileEditState(ProfileEditStatus.SignInRequired), profileEdit)
            assertEquals(MemberFavoritesState(MemberFavoritesStatus.SignInRequired, "Listener"), memberFavorites)
        }
    }

    @Test
    fun `a session that ends with nothing open opens nothing`() = runTest {
        val repository = NetworkStationExtrasRepository(FakeRemote())

        repository.expireSignedInState(station)

        with(repository.observeExtras(station).first()) {
            assertEquals(ProfileEditStatus.Closed, profileEdit.status)
            assertEquals(MemberFavoritesStatus.Closed, memberFavorites.status)
        }
    }

    @Test
    fun `every station page names a server error as the station's problem and an offline failure as a plain failure`() = runTest {
        for ((failure, stationSide) in listOf<Pair<Exception, Boolean>>(
            StationHttpException(500) to true,
            StationHttpException(503) to true,
            StationFormUnavailableException() to true,
            StationHttpException(404) to false,
            java.io.IOException("offline") to false,
        )) {
            val repository = NetworkStationExtrasRepository(FakeRemote(failure = failure))
            repository.refreshCalendar(station)
            repository.refreshNews(station)
            repository.refreshRecentlyAdded(station)
            repository.openMembers(station)
            repository.openProfile(station, "Listener")
            repository.loadHistory(station, LocalDate.of(2026, 10, 29), 0)
            repository.openAlbumReviews(station, "B000000001")
            with(repository.observeExtras(station).first()) {
                assertEquals("calendar $failure", stationSide, calendar.stationSide)
                assertEquals("news $failure", stationSide, news.stationSide)
                assertEquals("recent $failure", stationSide, recentlyAdded.stationSide)
                assertEquals("members $failure", stationSide, members.stationSide)
                assertEquals("profile $failure", stationSide, profile.stationSide)
                assertEquals("history $failure", stationSide, history.stationSide)
                assertEquals("reviews $failure", stationSide, albumReviews.stationSide)
            }
        }
        assertEquals(
            "Reviews could not be loaded right now.",
            loadFailureText("Reviews could not be loaded right now.", "album page", stationSide = false),
        )
        assertTrue(loadFailureText("x", "calendar page", stationSide = true).contains("problem on the station"))
    }

    private class FakeRemote(
        private val failure: Exception? = null,
        private val keepsEdits: Boolean = true,
        private val memberPages: Int? = null,
        private val saveFailure: Exception? = null,
        private val saveGate: CompletableDeferred<Unit>? = null,
    ) : ExtrasRemoteDataSource {
        val historyRequests = mutableListOf<Pair<LocalDate, Int>>()
        val memberRequests = mutableListOf<Triple<String, MemberListSort, Int>>()
        val savedProfiles = mutableListOf<EditableProfile>()
        private var kept = EditableProfile(realName = "Pat Listener", location = "Springfield", flag = "us.gif")

        override suspend fun recentlyAdded(stationId: StationId): List<RecentlyAddedBatch> {
            failure?.let { throw it }
            return listOf(RecentlyAddedBatch("August 27, 2026", "Editor", listOf(RecentlyAddedAlbum("B000000001", "Opening", null))))
        }

        override suspend fun albumReviews(stationId: StationId, albumId: String): AlbumReviewsPage {
            failure?.let { throw it }
            return AlbumReviewsPage(listOf(AlbumReview("Great Score", "Reviewer", "23 Sep 2022", "4.5", "Warm themes.", null)))
        }

        override suspend fun onlineNow(stationId: StationId): OnlineBlock {
            failure?.let { throw it }
            return OnlineBlock(listOf(OnlineMember("Listener", "101", "Canada")), visitors = 760, totalMembers = 49_767)
        }

        override suspend fun members(stationId: StationId, query: String, sort: MemberListSort, start: Int): MembersPage {
            failure?.let { throw it }
            memberRequests += Triple(query, sort, start)
            fun member(name: String) = MemberSummary(name, null, null, null, null, null, null, 1, isOnline = false, isVip = false)
            return if (start == 0) {
                MembersPage(listOf(member("Member One"), member("Member Two")), nextStart = 2)
            } else {
                MembersPage(listOf(member("Member Two"), member("Member Three")), nextStart = null)
            }
        }

        override suspend fun calendar(stationId: StationId): List<CalendarDay> {
            failure?.let { throw it }
            return listOf(CalendarDay(MonthDay.of(1, 1), "January 1", listOf(CalendarEntry("New Year's Day", CalendarEntryKind.Event))))
        }

        override suspend fun profileEditForm(stationId: StationId): ProfileEditForm {
            failure?.let { throw it }
            return ProfileEditForm("/modules.php?name=Your_Account", listOf("op" to "saveuser"), kept, listOf(FlagOption("us.gif", "United States")))
        }

        override suspend fun saveProfile(stationId: StationId, form: ProfileEditForm, edited: EditableProfile): ProfileEditForm {
            failure?.let { throw it }
            saveFailure?.let { throw it }
            saveGate?.await()
            savedProfiles += edited
            if (keepsEdits) kept = edited
            return profileEditForm(stationId)
        }

        override suspend fun profile(stationId: StationId, username: String): MemberProfile? {
            failure?.let { throw it }
            return if (username == "Listener") {
                MemberProfile("Listener", "Apr 20, 2002", null, "Captain", null, isOnline = false, avatarUrl = null, badges = emptyList())
            } else {
                null
            }
        }

        var moreFailure: Exception? = null

        override suspend fun memberFavorites(stationId: StationId, memberNumber: String, page: Int): FavoriteTracksPage {
            failure?.let { throw it }
            val opening = FavoriteTrack(1, "Opening", "Album Two", "Composer Two", songId = "11")
            if (page == 1) return FavoriteTracksPage(listOf(opening), nextPage = memberPages, totalTracks = null)
            moreFailure?.let { throw it }
            val finale = FavoriteTrack(2, "Finale", "Album Two", "Composer Two", songId = "12")
            return FavoriteTracksPage(listOf(opening, finale), nextPage = null, totalTracks = 2)
        }

        override suspend fun history(stationId: StationId, date: LocalDate, startHour: Int): List<PlayedHistoryEntry> {
            failure?.let { throw it }
            historyRequests += date to startHour
            return listOf(PlayedHistoryEntry("03:48:56", "04:53", "Opening", "Composer Two", "Album Two", null, null, null, null))
        }

        override suspend fun news(stationId: StationId): List<StationNewsStory> {
            failure?.let { throw it }
            return listOf(StationNewsStory("1", "Playlist update", "August 27th, 2026", "Editor", "Body", emptyList()))
        }
    }
}

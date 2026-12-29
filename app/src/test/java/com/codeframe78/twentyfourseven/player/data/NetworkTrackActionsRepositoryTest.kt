package com.codeframe78.twentyfourseven.player.data

import com.codeframe78.twentyfourseven.player.domain.AlbumRatingOption
import com.codeframe78.twentyfourseven.player.domain.AlbumRatingState
import com.codeframe78.twentyfourseven.player.domain.AlbumRatingStatus
import com.codeframe78.twentyfourseven.player.domain.FavoriteActionState
import com.codeframe78.twentyfourseven.player.domain.FavoriteActionStatus
import com.codeframe78.twentyfourseven.player.domain.NowPlayingState
import com.codeframe78.twentyfourseven.player.domain.StationId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class NetworkTrackActionsRepositoryTest {
    private val station = StationId("sst")

    @Test
    fun `a repeated favorite tap sends one request and reports its result against the track`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val remote = FakeRemote(favorite = { gate.await(); AddFavoriteOutcome.Added })
        val repository = NetworkTrackActionsRepository(remote)

        launch { repository.addCurrentTrackToFavorites(station, "The Story") }
        runCurrent()
        repository.addCurrentTrackToFavorites(station, "The Story")
        assertEquals(FavoriteActionStatus.Working, repository.observeTrackActions(station).first().favorite.status)
        gate.complete(Unit)
        runCurrent()

        val favorite = repository.observeTrackActions(station).first().favorite
        assertEquals(1, remote.favoriteRequests)
        assertEquals(FavoriteActionStatus.Added, favorite.status)
        assertEquals("The Story", favorite.trackTitle)
    }

    @Test
    fun `a favorite that ends after sign-out is not shown`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val repository = NetworkTrackActionsRepository(FakeRemote(favorite = { gate.await(); AddFavoriteOutcome.Added }))
        val adding = launch { repository.addCurrentTrackToFavorites(station, "The Story") }
        runCurrent()

        repository.clear(station)
        gate.complete(Unit)
        adding.join()

        assertEquals(FavoriteActionState(), repository.observeTrackActions(station).first().favorite)
    }

    @Test
    fun `a favorite from before a sign-out does not answer for the same track added again`() = runTest {
        val gates = ArrayDeque(listOf(CompletableDeferred<Unit>(), CompletableDeferred()))
        val (first, second) = gates.toList()
        val repository = NetworkTrackActionsRepository(
            FakeRemote(favorite = { gates.removeFirst().await(); AddFavoriteOutcome.Added }),
        )
        val before = launch { repository.addCurrentTrackToFavorites(station, "The Story") }
        runCurrent()
        repository.clear(station)
        val after = launch { repository.addCurrentTrackToFavorites(station, "The Story") }
        runCurrent()

        first.complete(Unit)
        before.join()

        assertEquals(FavoriteActionStatus.Working, repository.observeTrackActions(station).first().favorite.status)
        second.complete(Unit)
        after.join()
        assertEquals(FavoriteActionStatus.Added, repository.observeTrackActions(station).first().favorite.status)
    }

    @Test
    fun `a failed favorite is reported as failed`() = runTest {
        val repository = NetworkTrackActionsRepository(FakeRemote(favorite = { throw IOException("offline") }))

        repository.addCurrentTrackToFavorites(station, "The Story")

        assertEquals(FavoriteActionStatus.Failed, repository.observeTrackActions(station).first().favorite.status)
    }

    @Test
    fun `a rating is sent only for an option the station offered`() = runTest {
        val remote = FakeRemote()
        val repository = NetworkTrackActionsRepository(remote)
        repository.openAlbumRating(station, "B0028ERCMU")

        repository.submitAlbumRating(station, "9")
        assertEquals(0, remote.ratingRequests)

        repository.submitAlbumRating(station, "4.5")
        val rating = repository.observeTrackActions(station).first().rating
        assertEquals(1, remote.ratingRequests)
        assertEquals(AlbumRatingStatus.Rated, rating.status)
    }

    @Test
    fun `a rating whose request failed is unconfirmed and cannot be sent again from the same form`() = runTest {
        val remote = FakeRemote(submit = { throw IOException("timeout") })
        val repository = NetworkTrackActionsRepository(remote)
        repository.openAlbumRating(station, "B0028ERCMU")

        repository.submitAlbumRating(station, "4.5")
        repository.submitAlbumRating(station, "4.5")

        assertEquals(AlbumRatingStatus.Unconfirmed, repository.observeTrackActions(station).first().rating.status)
        assertEquals(1, remote.ratingRequests)
    }

    @Test
    fun `a rating that ends after sign-out is not shown however it ends`() = runTest {
        val endings = listOf<() -> AlbumRatingSubmission>(
            { AlbumRatingSubmission.Rated(page(AlbumRatingAccess.AlreadyRated)) },
            { AlbumRatingSubmission.NotAccepted(page(AlbumRatingAccess.CanRate)) },
            { AlbumRatingSubmission.Unconfirmed },
            { throw IOException("timeout") },
        )
        for (ending in endings) {
            val gate = CompletableDeferred<Unit>()
            val repository = NetworkTrackActionsRepository(FakeRemote(submit = { gate.await(); ending() }))
            repository.openAlbumRating(station, "B0028ERCMU")
            val rating = launch { repository.submitAlbumRating(station, "4.5") }
            runCurrent()

            repository.clear(station)
            gate.complete(Unit)
            rating.join()

            assertEquals(AlbumRatingState(), repository.observeTrackActions(station).first().rating)
        }
    }

    @Test
    fun `a rating cancelled after sign-out is not shown`() = runTest {
        val repository = NetworkTrackActionsRepository(FakeRemote(submit = { awaitCancellation() }))
        repository.openAlbumRating(station, "B0028ERCMU")
        val rating = launch { repository.submitAlbumRating(station, "4.5") }
        runCurrent()

        repository.clear(station)
        rating.cancelAndJoin()

        assertEquals(AlbumRatingState(), repository.observeTrackActions(station).first().rating)
    }

    @Test
    fun `closing the rating returns it to idle`() = runTest {
        val repository = NetworkTrackActionsRepository(FakeRemote())
        repository.openAlbumRating(station, "B0028ERCMU")

        repository.closeAlbumRating(station)

        assertEquals(AlbumRatingStatus.Idle, repository.observeTrackActions(station).first().rating.status)
    }

    @Test
    fun `closing the rating while it loads keeps it closed`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val repository = NetworkTrackActionsRepository(FakeRemote(load = { gate.await() }))

        launch { repository.openAlbumRating(station, "B0028ERCMU") }
        runCurrent()
        repository.closeAlbumRating(station)
        gate.complete(Unit)
        runCurrent()

        assertEquals(AlbumRatingStatus.Idle, repository.observeTrackActions(station).first().rating.status)
    }

    @Test
    fun `a favorite result does not describe a same-titled track from another album`() = runTest {
        val repository = NetworkTrackActionsRepository(FakeRemote())

        repository.addCurrentTrackToFavorites(station, "Main Title", "Composer", "B000000001")
        val favorite = repository.observeTrackActions(station).first().favorite
        val added = NowPlayingState(station, "Composer - Main Title", artist = "Composer", track = "Main Title", albumId = "B000000001")

        assertTrue(favorite.describes(added))
        // Details that arrive later than the title must not lose the result.
        assertTrue(favorite.describes(added.copy(albumId = null, artist = null)))
        assertFalse(favorite.describes(added.copy(albumId = "B000000002")))
        assertFalse(favorite.describes(added.copy(artist = "Somebody Else")))

        repository.resetFavorite(station)
        assertEquals(FavoriteActionStatus.Idle, repository.observeTrackActions(station).first().favorite.status)
    }

    private class FakeRemote(
        private val load: suspend () -> Unit = {},
        private val favorite: suspend () -> AddFavoriteOutcome = { AddFavoriteOutcome.Added },
        private val submit: suspend () -> AlbumRatingSubmission = { AlbumRatingSubmission.Rated(page(AlbumRatingAccess.AlreadyRated)) },
    ) : TrackActionsRemoteDataSource {
        var favoriteRequests = 0
        var ratingRequests = 0

        override suspend fun addCurrentTrackToFavorites(stationId: StationId, trackTitle: String): AddFavoriteOutcome {
            favoriteRequests++
            return favorite()
        }

        override suspend fun loadAlbumRating(stationId: StationId, albumId: String): AlbumRatingPage {
            load()
            return page(AlbumRatingAccess.CanRate)
        }

        override suspend fun submitAlbumRating(stationId: StationId, albumId: String, value: String): AlbumRatingSubmission {
            ratingRequests++
            return submit()
        }
    }

    private companion object {
        fun page(access: AlbumRatingAccess) = AlbumRatingPage(
            access = access,
            albumTitle = "Battlestar Galactica: Season 4",
            artist = "Bear McCreary",
            currentRating = "4.5 out of 5",
            voteCount = "114",
            options = if (access == AlbumRatingAccess.CanRate) {
                listOf(AlbumRatingOption("5", "5.0 - Perfect"), AlbumRatingOption("4.5", "4.5 - Excellent"))
            } else {
                emptyList()
            },
            formFields = emptyList(),
        )
    }
}

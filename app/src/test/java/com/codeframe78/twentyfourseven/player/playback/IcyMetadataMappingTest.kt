package com.codeframe78.twentyfourseven.player.playback

import androidx.media3.common.Metadata
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.metadata.icy.IcyInfo
import com.codeframe78.twentyfourseven.player.domain.StationId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@androidx.annotation.OptIn(UnstableApi::class)
class IcyMetadataMappingTest {
    @Test
    fun `raw ICY title is mapped without guessing field boundaries`() {
        val metadata = Metadata(IcyInfo(byteArrayOf(), "  Artist - Album - Track (3:45)  ", null))

        assertEquals(
            "Artist - Album - Track (3:45)",
            metadata.toNowPlayingState(StationId("sst"))?.displayTitle,
        )
    }

    @Test
    fun `blank ICY title is ignored`() {
        val metadata = Metadata(IcyInfo(byteArrayOf(), "   ", null))

        assertNull(metadata.toNowPlayingState(StationId("sst")))
    }

    @Test
    fun `windows 1252 punctuation in legacy ICY metadata is normalized without transcoding unicode`() {
        val metadata = Metadata(
            IcyInfo(
                byteArrayOf(),
                "Tycho - 東京 - Coastal Brake (Hatchback\u0092s Cosmic Caviar Dub)",
                null,
            ),
        )

        assertEquals(
            "Tycho - 東京 - Coastal Brake (Hatchback’s Cosmic Caviar Dub)",
            metadata.toNowPlayingState(StationId("efm"))?.displayTitle,
        )
    }

    @Test
    fun `trailing the artist sort article is restored in ICY metadata`() {
        val metadata = Metadata(IcyInfo(byteArrayOf(), "Passions, The - I'm In Love With A German Film Star", null))

        assertEquals(
            "The Passions - I'm In Love With A German Film Star",
            metadata.toNowPlayingState(StationId("1980s"))?.displayTitle,
        )
    }

    @Test
    fun `trailing sort article is restored in the ICY track title too`() {
        val metadata = Metadata(IcyInfo(byteArrayOf(), "Europe - Final Countdown, The", null))

        assertEquals("Europe - The Final Countdown", metadata.toNowPlayingState(StationId("1980s"))?.displayTitle)
    }

    @Test
    fun `live title preserves station identity in session metadata`() {
        val stationMetadata = MediaMetadata.Builder()
            .setTitle("StreamingSoundtracks.com")
            .setArtist("24seven.FM")
            .setAlbumTitle("StreamingSoundtracks.com")
            .setSubtitle("Primary relay")
            .build()

        val liveMetadata = stationMetadata.withNowPlayingTitle("Raw ICY title")

        assertEquals("Raw ICY title", liveMetadata.title)
        assertEquals("StreamingSoundtracks.com", liveMetadata.artist)
        assertEquals("StreamingSoundtracks.com", liveMetadata.albumTitle)
        assertEquals("StreamingSoundtracks.com", liveMetadata.station)
        assertEquals("StreamingSoundtracks.com", liveMetadata.subtitle)
    }

    @Test
    fun `a live title is shown as its track over its artist, and keeps the station through later tracks`() {
        val stationMetadata = MediaMetadata.Builder()
            .setTitle("StreamingSoundtracks.com")
            .setArtist("Movie, game, TV and anime scores")
            .setAlbumTitle("StreamingSoundtracks.com")
            .setStation("StreamingSoundtracks.com")
            .build()

        val fromStream = stationMetadata.withNowPlayingTitle("Composer One - Final Confrontation")
        assertEquals("Final Confrontation", fromStream.title)
        assertEquals("Composer One · StreamingSoundtracks.com", fromStream.artist)
        assertEquals("StreamingSoundtracks.com", fromStream.albumTitle)

        val withDetails = fromStream.withNowPlayingTitle(
            "Composer One - Final Confrontation",
            track = "Final Confrontation",
            artist = "Composer One",
            album = "Album One",
        )
        assertEquals("Album One", withDetails.albumTitle)

        // The album line no longer names the station, so the next track must not mistake it for one.
        val next = withDetails.withNowPlayingTitle("Composer Two - Opening")
        assertEquals("Opening", next.title)
        assertEquals("Composer Two · StreamingSoundtracks.com", next.artist)
        assertEquals("StreamingSoundtracks.com", next.albumTitle)
        assertEquals("StreamingSoundtracks.com", next.station)
    }

    @Test
    fun `live title preserves station artwork until live artwork is available`() {
        assertEquals(
            "https://example.test/station.png",
            preferredArtworkUrl(liveArtworkUrl = null, stationArtworkUrl = "https://example.test/station.png"),
        )
        assertEquals(
            "https://example.test/live.png",
            preferredArtworkUrl(
                liveArtworkUrl = "https://example.test/live.png",
                stationArtworkUrl = "https://example.test/station.png",
            ),
        )
    }

    @Test
    fun `metadata-only media replacement preserves pending artwork`() {
        assertFalse(shouldClearNowPlaying("death:0", "death:0"))
        assertTrue(shouldClearNowPlaying("death:0", "death:1"))
        assertTrue(shouldClearNowPlaying("death:0", "sst:0"))
        assertTrue(shouldClearNowPlaying(null, "death:0"))
    }

    @Test
    fun `a fallback stream of the same station is not a station change`() {
        assertFalse(isStationChange("death:0", "death:1"))
        assertFalse(isStationChange("death:1", "death:0"))
        assertTrue(isStationChange("death:0", "sst:0"))
        assertTrue(isStationChange("death:0", null))
        assertFalse(isStationChange(null, "death:0"))
    }

    @Test
    fun `only a reloaded playlist puts the track on air back on the item`() {
        assertTrue(shouldReapplyNowPlaying(androidx.media3.common.Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED))
        assertFalse(shouldReapplyNowPlaying(androidx.media3.common.Player.MEDIA_ITEM_TRANSITION_REASON_SEEK))
    }
}

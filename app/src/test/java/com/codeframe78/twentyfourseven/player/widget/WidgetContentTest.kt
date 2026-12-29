package com.codeframe78.twentyfourseven.player.widget

import com.codeframe78.twentyfourseven.player.data.BootstrapStationRepository
import com.codeframe78.twentyfourseven.player.domain.NowPlayingState
import com.codeframe78.twentyfourseven.player.domain.PlaybackStatus
import com.codeframe78.twentyfourseven.player.domain.StationId
import org.junit.Assert.assertEquals
import org.junit.Test

class WidgetContentTest {
    private val station = BootstrapStationRepository().availableStations().first { it.id == StationId("sst") }
    private val track = NowPlayingState(
        station.id,
        displayTitle = "Composer - Opening",
        artist = "Composer",
        track = "Opening",
        artworkUrl = "https://example.test/opening.jpg",
    )

    @Test
    fun `the track is shown while listening`() {
        assertEquals(
            WidgetContent("Opening", "Composer · ${station.shortName}", track.artworkUrl),
            widgetContent(station, track, PlaybackStatus.Playing),
        )
    }

    @Test
    fun `a retained track is not shown once listening has ended`() {
        listOf(PlaybackStatus.Idle, PlaybackStatus.Paused, PlaybackStatus.Error)
            .forEach { status ->
                assertEquals(
                    WidgetContent(station.name, "Tap to listen", null),
                    widgetContent(station, track, status),
                )
            }
    }
}

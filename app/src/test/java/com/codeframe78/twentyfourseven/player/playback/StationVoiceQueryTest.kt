package com.codeframe78.twentyfourseven.player.playback

import com.codeframe78.twentyfourseven.player.data.BootstrapStationRepository
import com.codeframe78.twentyfourseven.player.domain.StationId
import org.junit.Assert.assertEquals
import org.junit.Test

class StationVoiceQueryTest {
    private val stations = BootstrapStationRepository().availableStations()

    private fun station(query: String, selected: String? = "dfm") =
        stationForVoiceQuery(stations, query, selected?.let(::StationId))?.id?.value

    @Test
    fun `a spoken station name picks that station`() {
        assertEquals("afm", station("adagio"))
        assertEquals("afm", station("play Adagio on 24Seven"))
        assertEquals("sst", station("Streaming Soundtracks"))
        assertEquals("sst", station("StreamingSoundtracks.com"))
        assertEquals("1980s", station("1980s FM"))
        assertEquals("efm", station("entranced"))
    }

    @Test
    fun `words about what a station plays pick it`() {
        assertEquals("afm", station("some classical music"))
        assertEquals("efm", station("trance", selected = "sst"))
    }

    @Test
    fun `an empty or unmatched request plays the selected station`() {
        assertEquals("dfm", station(""))
        assertEquals("dfm", station("play music on 24Seven"))
        assertEquals(stations.first().id.value, station("jazz", selected = null))
    }
}

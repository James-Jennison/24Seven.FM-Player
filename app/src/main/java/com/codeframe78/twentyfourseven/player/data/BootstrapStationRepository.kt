package com.codeframe78.twentyfourseven.player.data

import com.codeframe78.twentyfourseven.player.domain.Station
import com.codeframe78.twentyfourseven.player.domain.StationCapabilities
import com.codeframe78.twentyfourseven.player.domain.StationId
import com.codeframe78.twentyfourseven.player.domain.StationPage
import com.codeframe78.twentyfourseven.player.domain.StationPageKind
import com.codeframe78.twentyfourseven.player.domain.StationRepository
import com.codeframe78.twentyfourseven.player.domain.LocalStationPreferences
import com.codeframe78.twentyfourseven.player.domain.PLAYER_CONTACT_EMAIL
import com.codeframe78.twentyfourseven.player.domain.StationPreferencesRepository
import com.codeframe78.twentyfourseven.player.domain.StartupStationMode
import com.codeframe78.twentyfourseven.player.domain.StreamFormat
import com.codeframe78.twentyfourseven.player.domain.StreamVariant
import com.codeframe78.twentyfourseven.player.domain.canonicalized
import com.codeframe78.twentyfourseven.player.domain.stationCatalogName
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf

class BootstrapStationRepository(
    private val preferences: StationPreferencesRepository = InMemoryStationPreferencesRepository(),
) : StationRepository {
    private val stations = listOf(
        station(
            id = "sst",
            name = checkNotNull(stationCatalogName(StationId("sst"))),
            shortName = "SST",
            description = "Movie, game, TV and anime scores",
            domain = "streamingsoundtracks.com",
            logoUrl = "https://streamingsoundtracks.com/images/logos/logo-sst-v200x200.png",
            websiteDomain = "www.streamingsoundtracks.com",
            capabilities = queueCapabilities,
        ),
        station(
            id = "1980s",
            name = checkNotNull(stationCatalogName(StationId("1980s"))),
            shortName = "1980s",
            description = "Music from the 1980s",
            domain = "1980s.fm",
            logoUrl = "https://1980s.fm/images/logos/1980s_logo-200x200.png",
            capabilities = queueCapabilities,
        ),
        station(
            id = "afm",
            name = checkNotNull(stationCatalogName(StationId("afm"))),
            shortName = "Adagio",
            description = "Classical and light music",
            domain = "adagio.fm",
            logoUrl = "https://adagio.fm/images/logos/logo-afm-200x200.png",
            capabilities = queueCapabilities,
        ),
        station(
            id = "dfm",
            name = checkNotNull(stationCatalogName(StationId("dfm"))),
            shortName = "Death",
            description = "Extreme metal",
            domain = "death.fm",
            logoUrl = "https://death.fm/images/logos/logo-dfm-200x200.png",
            capabilities = queueCapabilities,
        ),
        station(
            id = "efm",
            name = checkNotNull(stationCatalogName(StationId("efm"))),
            shortName = "Entranced",
            description = "Trance and electronic music",
            domain = "entranced.fm",
            logoUrl = "https://entranced.fm/images/logos/logo-efm-g200x200.png",
            capabilities = queueCapabilities,
        ),
    )
    private val alphabeticallyOrderedStations = stations.sortedBy { it.name }
    private val selected = MutableStateFlow(resolveStartupStation(preferences.current))

    override fun availableStations(): List<Station> = alphabeticallyOrderedStations
    override fun observeStations(): Flow<List<Station>> = flowOf(alphabeticallyOrderedStations)
    override fun observeSelectedStation(): Flow<Station> = selected.asStateFlow()
    override fun observeStationPreferences(): Flow<LocalStationPreferences> = preferences.observePreferences()

    override suspend fun selectStation(stationId: StationId) {
        val station = stations.firstOrNull { it.id == stationId.canonicalized() } ?: return
        selected.value = station
        preferences.recordLastStation(station.id)
    }

    override suspend fun useLastStationAtStartup() {
        preferences.setStartupPreference(StartupStationMode.LastSelected)
    }

    override suspend fun setStartupStation(stationId: StationId) {
        val canonical = stationId.canonicalized()
        if (stations.none { it.id == canonical }) return
        preferences.setStartupPreference(StartupStationMode.Fixed, canonical)
    }

    private fun resolveStartupStation(saved: LocalStationPreferences): Station {
        val candidates = when (saved.startupMode) {
            StartupStationMode.Fixed -> listOfNotNull(saved.defaultStationId, saved.lastStationId)
            StartupStationMode.LastSelected -> listOfNotNull(saved.lastStationId, saved.defaultStationId)
        }
        return candidates.firstNotNullOfOrNull { candidate ->
            stations.firstOrNull { it.id == candidate.canonicalized() }
        }
            ?: stations.first()
    }

    private companion object {
        val queueCapabilities = StationCapabilities(
            supportsAuthentication = true,
            supportsChat = true,
            supportsFavorites = true,
            supportsQueue = true,
            supportsHistory = true,
            supportsRequests = true,
            // The network administrator confirmed on October 2, 2026 that private messages work on all five stations.
            supportsPrivateMessages = true,
            supportsPrivateMessageSending = true,
            // Public profile cards, the history archive, and the news page use one format on all five stations,
            // checked against each on October 2, 2026.
            supportsMemberProfiles = true,
            // A member's public favorites list uses the page the Player already reads for the listener's own list.
            supportsMemberFavorites = true,
            supportsPlayedHistoryArchive = true,
            supportsStationNews = true,
            supportsSecondaryContent = true,
            // Request messages, request activity, add-to-favorites, and album rating were verified on
            // StreamingSoundtracks.com; the owner extended them to the other four stations on October 2, 2026, since
            // the five sites are one platform.
            supportsRequestMessages = true,
            supportsListenerActivity = true,
            supportsNowPlayingFavorite = true,
            supportsAlbumRating = true,
            // The favorites controls, album reviews, Recently Added, the members list, the calendar, and Edit Profile
            // use one module on all five stations; their public pages were checked on each on October 8, 2026.
            supportsFavoriteManagement = true,
            supportsAlbumReviews = true,
            supportsRecentlyAdded = true,
            supportsMembersList = true,
            supportsCalendar = true,
            supportsProfileEditing = true,
        )

        fun streams(domain: String) = listOf(
            StreamVariant("https://$domain/live", "Live stream", priority = 0, format = StreamFormat.Aac, bitrateKbps = 192),
        )

        fun station(
            id: String,
            name: String,
            shortName: String,
            description: String,
            domain: String,
            logoUrl: String,
            websiteDomain: String = domain,
            capabilities: StationCapabilities,
        ) = Station(
            id = StationId(id),
            name = name,
            shortName = shortName,
            description = description,
            logoUrl = logoUrl,
            websiteUrl = "https://$websiteDomain/",
            streams = streams(domain),
            capabilities = capabilities,
            secondaryPages = if (capabilities.supportsSecondaryContent) {
                secondaryPages()
            } else {
                emptyList()
            },
        )

        fun secondaryPages() = listOf(
            StationPage(
                StationPageKind.Contact,
                "Contact Us",
                "Email the monitored 24Seven.FM Player contact",
                "mailto:$PLAYER_CONTACT_EMAIL",
            ),
        )
    }
}

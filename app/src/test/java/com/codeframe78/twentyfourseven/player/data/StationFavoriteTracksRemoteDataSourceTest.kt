package com.codeframe78.twentyfourseven.player.data

import com.codeframe78.twentyfourseven.player.domain.StationId
import java.net.HttpCookie
import java.net.URI
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StationFavoriteTracksRemoteDataSourceTest {
    @Test
    fun `favorites with a sign-in form open make no request and keep its cookie`() = runTest {
        val station = StationId("sst")
        val origin = "https://streamingsoundtracks.com/"
        val sessions = StationAuthSessionCoordinator(InMemoryAuthSessionStore())
        val manager = sessions.cookieManager(station, origin)
        manager.cookieStore.add(
            URI(origin),
            HttpCookie("PHPSESSID", "anti-spam").apply { path = "/"; domain = URI(origin).host; secure = true },
        )
        val requested = mutableListOf<URI>()
        val remote = StationFavoriteTracksRemoteDataSource(sessions = sessions) { uri ->
            requested += uri
            error("No request was expected")
        }

        val failure = runCatching { remote.load(station, 1, false) }.exceptionOrNull()

        assertTrue(failure is FavoritesAuthenticationRequiredException)
        assertTrue(requested.isEmpty())
        assertEquals("anti-spam", manager.cookieStore.cookies.single().value)
        assertEquals(ProtectedSessionValidity.Unknown, sessions.observeValidity(station).first())
    }
}

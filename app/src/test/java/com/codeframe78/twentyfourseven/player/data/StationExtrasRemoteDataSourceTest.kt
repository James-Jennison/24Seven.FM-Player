package com.codeframe78.twentyfourseven.player.data

import com.codeframe78.twentyfourseven.player.domain.StationId
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException
import java.time.LocalDate

class StationExtrasRemoteDataSourceTest {
    private val station = StationId("sst")

    @Test
    fun `a 403 on Edit profile ends the session only when the home page shows a visitor`() = runTest {
        fun refusingPages(home: String) = FakeStationPages { _, path, _ ->
            if (path == "/") home else throw StationHttpException(403)
        }
        val visitor = refusingPages("<a href='/modules.php?name=Your_Account&op=new_user'>Register</a>")
        val member = refusingPages("<a href='/modules.php?name=Your_Account&op=logout'>Logout</a>")

        val signedOut = runCatching { StationExtrasRemoteDataSource(visitor).profileEditForm(station) }.exceptionOrNull()
        val refused = runCatching { StationExtrasRemoteDataSource(member).profileEditForm(station) }.exceptionOrNull()

        assertTrue(signedOut is FavoritesAuthenticationRequiredException)
        assertTrue(visitor.expired)
        assertTrue(refused is StationHttpException)
        assertFalse(member.expired)
    }

    @Test
    fun `a shortened online name is read in full from the member's profile card`() = runTest {
        val home = "<b><u>Online Now:</u></b><br>" +
            "<a href='/modules.php?name=Forums&file=profile&mode=viewprofile&u=35407'><font class='nick'>ChuckSchlongDi...</font></a><br>" +
            "<a href='/modules.php?name=Forums&file=profile&mode=viewprofile&u=9'><font class='nick'>AnotherLongNam...</font></a><br>"
        val pages = FakeStationPages { _, path, _ ->
            when {
                path == "/" -> home
                path.endsWith("?u=35407") -> "{\"profile\":{\"id\":35407,\"username\":\"ChuckSchlongDinner\"}}"
                else -> throw StationHttpException(404)
            }
        }

        val members = StationExtrasRemoteDataSource(pages).onlineNow(station).members

        assertEquals("ChuckSchlongDinner", members[0].username)
        assertFalse(members[0].isNameTruncated)
        // A name that cannot be read in full stays marked, so nothing is opened or addressed with it.
        assertEquals("AnotherLongNam...", members[1].username)
        assertTrue(members[1].isNameTruncated)
    }

    @Test
    fun `a cancelled online list reads no further profile cards`() = runTest {
        lateinit var reading: Job
        val pages = FakeStationPages { _, path, _ ->
            if (path == "/") return@FakeStationPages shortenedOnlineNames(5)
            reading.cancel()
            throw StationHttpException(404)
        }
        reading = launch(start = CoroutineStart.LAZY) { StationExtrasRemoteDataSource(pages).onlineNow(station) }

        reading.join()

        assertEquals(2, pages.requests.size)
    }

    @Test
    fun `profile cards that stop answering are not asked for one after another`() = runTest {
        val pages = FakeStationPages { _, path, _ ->
            if (path == "/") shortenedOnlineNames(20) else throw SocketTimeoutException()
        }

        val members = StationExtrasRemoteDataSource(pages).onlineNow(station).members

        assertEquals(3, pages.requests.size)
        assertEquals(20, members.size)
        assertTrue(members.all { it.isNameTruncated })
    }

    private fun shortenedOnlineNames(count: Int) = "<b><u>Online Now:</u></b><br>" + (1..count).joinToString("") {
        "<a href='/modules.php?name=Forums&file=profile&mode=viewprofile&u=$it'><font class='nick'>LongMemberName$it...</font></a><br>"
    }

    @Test
    fun `history asks for the middle of the two-hour block`() = runTest {
        val pages = FakeStationPages { _, _, _ -> StationExtrasFixtures.history() }

        val entries = StationExtrasRemoteDataSource(pages).history(station, LocalDate.of(2026, 10, 2), 2)

        assertEquals(2, entries.size)
        assertEquals(
            "GET /modules/Played_History/HistTableAJAX.php?histdate=2026-10-02&histtime=03:00:00",
            pages.requests.single(),
        )
    }

    @Test
    fun `a member the station does not know has no profile`() = runTest {
        val pages = FakeStationPages { _, _, _ -> throw StationHttpException(404) }

        assertNull(StationExtrasRemoteDataSource(pages).profile(station, "Nobody"))
    }

    @Test
    fun `a profile card for a different member than the one asked for is refused`() = runTest {
        val pages = FakeStationPages { _, _, _ -> StationExtrasFixtures.profileCard() }
        val remote = StationExtrasRemoteDataSource(pages)

        assertEquals("Listener", remote.profile(station, "listener")?.username)
        assertNull(remote.profile(station, "Someone Else"))
        assertEquals("GET /modules/Your_Profile/hoverCardAJAX.php?username=Someone+Else", pages.requests.last())
    }

    @Test
    fun `a member's favorites are read from the list the station names for that member`() = runTest {
        val pages = FakeStationPages { _, path, _ ->
            if (path.startsWith("/modules.php")) favoritesPage(member = "4821") else FAVORITES_LIST
        }

        val tracks = StationExtrasRemoteDataSource(pages).memberFavorites(station, "4821").tracks

        assertEquals("Opening", tracks.single().title)
        assertEquals(
            listOf(
                "GET /modules.php?name=Favorites&user2view=4821",
                "GET /modules/Favorites/thelist.php?user2view=4821",
            ),
            pages.requests,
        )
    }

    @Test
    fun `a favorites page that points at another member's list is refused`() = runTest {
        val pages = FakeStationPages { _, _, _ -> favoritesPage(member = "57") }

        val failure = runCatching { StationExtrasRemoteDataSource(pages).memberFavorites(station, "4821") }.exceptionOrNull()

        assertTrue(failure is IOException && failure !is FavoritesAuthenticationRequiredException)
        assertEquals(1, pages.requests.size)
        assertFalse(pages.expired)
    }

    @Test
    fun `a member's favorites need the listener's session and are not asked for without one`() = runTest {
        val signedOut = FakeStationPages(signedIn = false) { _, _, _ -> error("not expected") }

        assertTrue(
            runCatching { StationExtrasRemoteDataSource(signedOut).memberFavorites(station, "4821") }
                .exceptionOrNull() is FavoritesAuthenticationRequiredException,
        )
        assertTrue(signedOut.requests.isEmpty())
    }

    @Test
    fun `a session the station no longer honours is ended when it answers with the sign-in form`() = runTest {
        val pages = FakeStationPages { _, _, _ -> "<form><input name=user_password></form>" }

        assertTrue(
            runCatching { StationExtrasRemoteDataSource(pages).memberFavorites(station, "4821") }
                .exceptionOrNull() is FavoritesAuthenticationRequiredException,
        )
        assertTrue(pages.expired)
    }

    @Test
    fun `a member number that is not a number is never sent to the station`() = runTest {
        val pages = FakeStationPages { _, _, _ -> error("not expected") }

        assertTrue(
            runCatching { StationExtrasRemoteDataSource(pages).memberFavorites(station, "57&op=add") }
                .exceptionOrNull() is IllegalArgumentException,
        )
        assertTrue(pages.requests.isEmpty())
    }

    @Test
    fun `a member's list is read a page at a time and keeps the count and the next page`() = runTest {
        val pages = FakeStationPages { _, path, _ ->
            if (path.startsWith("/modules.php")) {
                favoritesPage(member = "4821")
            } else {
                """<div class="favorite-result-count">1–50 of 1500 tracks</div>$FAVORITES_LIST""" +
                    """<a rel="next" href="/modules/Favorites/thelist.php?user2view=4821&amp;page=2">Next</a>"""
            }
        }
        val remote = StationExtrasRemoteDataSource(pages)

        val first = remote.memberFavorites(station, "4821")
        assertEquals(2, first.nextPage)
        assertEquals(1500, first.totalTracks)

        remote.memberFavorites(station, "4821", 2)
        assertEquals("GET /modules/Favorites/thelist.php?user2view=4821&page=2", pages.requests.last())
    }

    private fun favoritesPage(member: String) =
        """<iframe id="thelist" src="/modules/Favorites/thelist.php?user2view=$member"></iframe>"""

    private companion object {
        val FAVORITES_LIST = """
            <table><tr>
              <td>1</td><td><img src="/images/requestbutton_unavailable.gif" title="Played recently."></td>
              <td><a href="#"><img src="/images/heart-gray.png"></a></td>
              <td><span><b>Opening</b></span><br><span>Album Two</span></td>
              <td><span><b>Composer Two</b></span><br><span>Soundtrack</span></td>
              <td>2001</td><td>4:53</td><td></td><td></td>
            </tr></table>
        """.trimIndent()
    }

    @Test
    fun `the members list is asked for with the sort, order, query, and offset the station expects`() = runTest {
        val pages = FakeStationPages { _, _, _ -> StationCommunityFixtures.membersPage() }
        val remote = StationExtrasRemoteDataSource(pages)

        remote.members(station, "pat l", com.codeframe78.twentyfourseven.player.domain.MemberListSort.Posts, 100)
        remote.members(station, "", com.codeframe78.twentyfourseven.player.domain.MemberListSort.Name, 0)

        assertEquals(
            listOf(
                "GET /modules.php?name=Members_List&file=index&mode=posts&order=DESC&namepart=pat+l&start=100",
                "GET /modules.php?name=Members_List&file=index&mode=username&order=ASC&namepart=&start=0",
            ),
            pages.requests,
        )
    }

    @Test
    fun `the profile form is read with the session and posted back whole with the edits and blank passwords`() = runTest {
        val pages = FakeStationPages { _, _, _ -> StationCatalogFixtures.profileEditPage() }
        val remote = StationExtrasRemoteDataSource(pages)

        val form = remote.profileEditForm(station)
        remote.saveProfile(station, form, form.profile.copy(realName = "Pat L.", hideOnlineStatus = true))

        assertEquals("GET /modules.php?name=Your_Account&op=edituser", pages.requests.first())
        assertEquals("POST /modules.php?name=Your_Account", pages.requests[1])
        assertEquals(listOf<String?>("/modules.php?name=Your_Account&op=edituser"), pages.referers)
        val posted = pages.posted.single().toMap()
        assertEquals("Pat L.", posted["realname"])
        assertEquals("0", posted["user_allow_viewonline"])
        assertEquals("saveuser", posted["op"])
        assertEquals("", posted["user_password"])
        assertEquals("", posted["vpass"])

        val signedOut = FakeStationPages(signedIn = false) { _, _, _ -> StationCatalogFixtures.profileEditPage() }
        assertTrue(runCatching { StationExtrasRemoteDataSource(signedOut).profileEditForm(station) }.exceptionOrNull() is FavoritesAuthenticationRequiredException)
        assertTrue(signedOut.requests.isEmpty())
    }

    @Test
    fun `a profile form the station no longer shows ends the session only when it answers with the sign-in page`() = runTest {
        val loginPage = FakeStationPages { _, _, _ -> "<form><input name=user_password></form>" }
        val remote = StationExtrasRemoteDataSource(loginPage)
        assertTrue(runCatching { remote.profileEditForm(station) }.exceptionOrNull() is FavoritesAuthenticationRequiredException)
        assertTrue(loginPage.expired)

        val oddPage = FakeStationPages { _, _, _ -> "<html><body><p>Maintenance</p></body></html>" }
        assertTrue(runCatching { StationExtrasRemoteDataSource(oddPage).profileEditForm(station) }.exceptionOrNull() is StationFormUnavailableException)
        assertFalse(oddPage.expired)
    }
}

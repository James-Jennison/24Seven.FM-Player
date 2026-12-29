package com.codeframe78.twentyfourseven.player.data

import com.codeframe78.twentyfourseven.player.domain.EditableProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StationCatalogParserTest {
    private val parser = StationCatalogParser()
    private val origin = "https://streamingsoundtracks.com/"

    @Test
    fun `reads recently added batches with author, date, and station covers`() {
        val batches = parser.parseRecentlyAdded(StationCatalogFixtures.recentlyAdded(), origin)

        assertEquals(2, batches.size)
        with(batches[0]) {
            assertEquals("August 27, 2026", dateLabel)
            assertEquals("Editor", author)
            assertEquals(listOf("B000000001", "B000000002"), albums.map { it.albumId })
            assertEquals("Composer One - First Album", albums[0].title)
            assertEquals("https://streamingsoundtracks.com/images/cover/040/B000000001.jpg", albums[0].coverUrl)
        }
        with(batches[1]) {
            assertEquals("June 26, 2026", dateLabel)
            assertEquals("Curator", author)
            assertEquals(listOf("Third Album"), albums.map { it.title })
        }
    }

    @Test
    fun `recently added ignores off-site album links and unsafe album ids`() {
        val html = StationCatalogFixtures.recentlyAdded()
            .replace("asin=B000000002", "asin=B0%3Cscript%3E")

        val albums = parser.parseRecentlyAdded(html, origin).first().albums

        assertEquals(listOf("B000000001"), albums.map { it.albumId })
    }

    @Test
    fun `recently added caps the batches and handles a page without any`() {
        val story = StationCatalogFixtures.recentlyAdded().substringAfter("<main class=\"news-listing news-view-recent\">")
            .substringBefore("</main>")
        val many = "<main>" + story.repeat(20) + "</main>"

        assertEquals(30, parser.parseRecentlyAdded(many, origin).size)
        assertEquals(emptyList<Any>(), parser.parseRecentlyAdded("<html><body><p>Down for maintenance</p>", origin))
        assertEquals(emptyList<Any>(), parser.parseRecentlyAdded("<<article class=\"news-story\"><time>", origin))
    }

    @Test
    fun `reads an album review without the helpful line or the log-in prompt`() {
        val page = parser.parseAlbumReviews(StationCatalogFixtures.albumPage(canWrite = false), origin)

        assertEquals(1, page.reviews.size)
        with(page.reviews.single()) {
            assertEquals("Great Score", title)
            assertEquals("Reviewer", author)
            assertEquals("23 Sep 2022", dateLabel)
            assertEquals("4.5", rating)
            assertEquals("Warm themes & strong orchestration.\n\nWorth a listen.", body)
            assertEquals("1 of 2 found this review helpful", helpfulLabel)
            assertFalse(body.contains("log in"))
        }
    }

    @Test
    fun `a reviewer name that is a link still reads as the author`() {
        val html = StationCatalogFixtures.albumPage(canWrite = false, author = """<a href="/modules.php?name=Your_Account&amp;op=userinfo&amp;username=Reviewer">Reviewer</a>""")

        assertEquals("Reviewer", parser.parseAlbumReviews(html, origin).reviews.single().author)
    }

    @Test
    fun `a long review body is cut to the limit`() {
        val html = StationCatalogFixtures.albumPage(canWrite = false).replace("Worth a listen.", "x".repeat(5_000))

        assertEquals(4_000, parser.parseAlbumReviews(html, origin).reviews.single().body.length)
    }

    @Test
    fun `picks the saving form from the profile page and reads its values`() {
        val form = parser.parseProfileEditForm(StationCatalogFixtures.profileEditPage(), origin)!!

        assertEquals("/modules.php?name=Your_Account", form.actionPath)
        with(form.profile) {
            assertEquals("Pat Listener", realName)
            assertEquals("Springfield", location)
            assertEquals("us.gif", flag)
            assertEquals("Engineer", occupation)
            assertEquals("Scores & themes", interests)
            assertEquals("http://www.example.org/listener", website)
            assertEquals("Line one\nLine two", signature)
            assertEquals("About me", bio)
            assertTrue(newsletter)
            assertTrue(hideOnlineStatus)
        }
        assertEquals(listOf("blank.gif", "af.gif", "us.gif"), form.flags.map { it.value })
        assertEquals("United States", form.flags.last().label)
    }

    @Test
    fun `profile fields keep document order, one value per radio group, and blank passwords`() {
        val form = parser.parseProfileEditForm(StationCatalogFixtures.profileEditPage(), origin)!!

        assertEquals(
            listOf(
                "realname", "user_password", "vpass", "user_email", "femail", "user_website", "user_from", "user_flag",
                "user_occ", "user_interests", "newsletter", "user_allow_viewonline", "user_notify", "user_timezone",
                "user_sig", "bio", "username", "user_id", "op",
            ),
            form.fields.map { it.first },
        )
        val values = form.fields.toMap()
        assertEquals("", values["user_password"])
        assertEquals("", values["vpass"])
        assertEquals("listener@example.org", values["user_email"])
        assertEquals("1", values["newsletter"])
        assertEquals("0", values["user_allow_viewonline"])
        assertEquals("0", values["user_notify"])
        assertEquals("0", values["user_timezone"])
        assertEquals("saveuser", values["op"])
        assertFalse(form.fields.any { it.first in setOf("query", "birthday", "avatar") })
    }

    @Test
    fun `a profile page without the saving form or with an off-site action yields no form`() {
        assertNull(parser.parseProfileEditForm("<html><body><form action=\"modules.php\"><input name=\"op\" value=\"search\"></form></body></html>", origin))
        val offSite = StationCatalogFixtures.profileEditPage().replace("<form action=\"modules.php?name=Your_Account\" method=\"post\">", "<form action=\"https://example.com/a\" method=\"post\">")
        assertNotNull(parser.parseProfileEditForm(StationCatalogFixtures.profileEditPage(), origin))
        assertNull(parser.parseProfileEditForm(offSite, origin))
    }

    @Test
    fun `edited profile values replace only their own fields`() {
        val form = parser.parseProfileEditForm(StationCatalogFixtures.profileEditPage(), origin)!!
        val edited = EditableProfile(
            realName = "Sam Listener",
            location = "Shelbyville",
            flag = "af.gif",
            occupation = "Pilot",
            interests = "Jazz",
            website = "https://www.example.org/sam",
            signature = "New signature",
            bio = "New bio",
            newsletter = false,
            hideOnlineStatus = false,
        )

        val fields = parser.profileFormFields(form, edited)
        val values = fields.toMap()

        assertEquals(form.fields.map { it.first }, fields.map { it.first })
        assertEquals("Sam Listener", values["realname"])
        assertEquals("Shelbyville", values["user_from"])
        assertEquals("af.gif", values["user_flag"])
        assertEquals("Pilot", values["user_occ"])
        assertEquals("Jazz", values["user_interests"])
        assertEquals("https://www.example.org/sam", values["user_website"])
        assertEquals("New signature", values["user_sig"])
        assertEquals("New bio", values["bio"])
        assertEquals("0", values["newsletter"])
        assertEquals("1", values["user_allow_viewonline"])
        val untouched = setOf("user_email", "femail", "user_notify", "user_timezone", "username", "user_id", "op")
        assertEquals(form.fields.filter { it.first in untouched }, fields.filter { it.first in untouched })
        assertEquals("", values["user_password"])
        assertEquals("", values["vpass"])
    }

    @Test
    fun `hiding the online status is sent as zero and long text is cut to the form's limits`() {
        val form = parser.parseProfileEditForm(StationCatalogFixtures.profileEditPage(), origin)!!
        val edited = form.profile.copy(
            realName = "n".repeat(100),
            signature = "s".repeat(900),
            bio = "b".repeat(2_000),
            flag = "zz.gif",
            hideOnlineStatus = true,
            newsletter = true,
        )

        val values = parser.profileFormFields(form, edited).toMap()

        assertEquals("0", values["user_allow_viewonline"])
        assertEquals("1", values["newsletter"])
        assertEquals(60, values["realname"]!!.length)
        assertEquals(500, values["user_sig"]!!.length)
        assertEquals(1_024, values["bio"]!!.length)
        // A country the station did not offer is not sent.
        assertEquals("us.gif", values["user_flag"])
    }

    @Test
    fun `parses the redesigned recently added table with a header row per day`() {
        val html = """
            <main class="news-listing news-view-recent"><div class="news-recent-scroll"><table class="news-recent-table table01">
            <tr><th class="th01" scope="rowgroup"><a href="/modules.php?name=News&amp;file=article&amp;sid=9">November 16, 2026</a> &middot; Published by: <a href="/modules.php?name=Your_Account&amp;op=userinfo&amp;username=JERIC">JERIC</a></th></tr>
            <tr class="news-recent-album"><td class="td01"><a href="/modules.php?name=Album&amp;asin=B000000001">Abominable - Rupert Gregson-Williams</a><span class="news-recent-contributor"> &middot; Contributed by <a href="/modules.php?name=Your_Account&amp;op=userinfo&amp;username=MojoPin">MojoPin</a></span></td></tr>
            <tr class="news-recent-album"><td class="td01"><a href="/modules.php?name=Album&amp;asin=B000000002">Captain Blood - Erich Wolfgang Korngold</a></td></tr>
            <tr><th class="th01" scope="rowgroup"><a href="/modules.php?name=News&amp;file=article&amp;sid=8">November 9, 2026</a> &middot; Published by: <a href="/modules.php?name=Your_Account&amp;op=userinfo&amp;username=JERIC">JERIC</a></th></tr>
            <tr class="news-recent-album"><td class="td01"><a href="/modules.php?name=Album&amp;asin=B000000003">Third - Composer</a></td></tr>
            </table></div></main>
        """.trimIndent()

        val batches = parser.parseRecentlyAdded(html, origin)

        assertEquals(listOf("November 16, 2026", "November 9, 2026"), batches.map { it.dateLabel })
        assertEquals("JERIC", batches[0].author)
        assertEquals(listOf("B000000001", "B000000002"), batches[0].albums.map { it.albumId })
        assertEquals("Abominable - Rupert Gregson-Williams", batches[0].albums[0].title)
        assertEquals(listOf("B000000003"), batches[1].albums.map { it.albumId })
    }

    @Test
    fun `a day with more than a hundred albums keeps them all and lists the ones without a link`() {
        val linked = (1..112).joinToString("") { number ->
            "<tr class=\"news-recent-album\"><td><a href=\"/modules.php?name=Album&amp;asin=A$number\">Album $number</a></td></tr>"
        }
        val html = "<table class=\"news-recent-table\"><tr><th><a href=\"#\">November 16, 2026</a></th></tr>$linked" +
            "<tr class=\"news-recent-album\"><td>Mr.Kitty - 2014 - Time<span class=\"news-recent-contributor\"> Contributed by X</span></td></tr>" +
            "<tr><th><a href=\"#\">November 9, 2026</a></th></tr><tr><td>No albums recorded for this update.</td></tr></table>"

        val batch = parser.parseRecentlyAdded(html, origin).single()

        assertEquals(113, batch.albums.size)
        assertEquals("A112", batch.albums[111].albumId)
        assertEquals("Mr.Kitty - 2014 - Time", batch.albums.last().title)
        assertEquals(null, batch.albums.last().albumId)
    }

    @Test
    fun `the profile form is submitted in the character set its page declares`() {
        val page = StationCatalogFixtures.profileEditPage()

        assertEquals("UTF-8", parser.parseProfileEditForm(page, origin)!!.charset.name())
        assertEquals(
            "windows-1252",
            parser.parseProfileEditForm(page, origin, Charsets.ISO_8859_1)!!.charset.name(),
        )
    }
}

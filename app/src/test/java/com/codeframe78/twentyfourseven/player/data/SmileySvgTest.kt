package com.codeframe78.twentyfourseven.player.data

import org.jsoup.Jsoup
import org.jsoup.parser.Parser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The fixtures are the station's own files, read on 2026-12-29. */
class SmileySvgTest {
    private fun file(name: String) =
        requireNotNull(javaClass.getResource("/smilies/$name")) { name }.readText()

    private fun parse(svg: String) = Jsoup.parse(svg, "", Parser.xmlParser())

    @Test
    fun `a sprite keeps only the face its address names and what that face uses`() {
        for ((name, fragment) in listOf("vector-v4.svg" to "dead", "vector-v4.svg" to "laugh", "rounded-v2.svg" to "still-wine")) {
            val source = file(name)
            val still = requireNotNull(SmileySvg.still(source, fragment)) { "$name#$fragment" }
            val document = parse(still)

            assertEquals(listOf(fragment), document.getElementsByClass("tile").map { it.attr("id") })
            assertTrue("$name#$fragment keeps its viewBox", still.contains("viewBox=\"0 0 32 32\""))
            assertFalse(still.contains(":target"))
            assertFalse(still.contains("@"))
            assertTrue(document.getElementsByClass("poster").isEmpty())
            assertTrue("$name#$fragment is pruned: ${still.length}", still.length < source.length / 4)
            // Everything still referred to is still defined.
            val ids = document.getAllElements().map { it.attr("id") }.toSet()
            Regex("""(?:href="#|url\(#)([A-Za-z0-9_-]+)""").findAll(still).forEach {
                assertTrue("$name#$fragment lost ${it.groupValues[1]}", it.groupValues[1] in ids)
            }
        }
    }

    @Test
    fun `a style sheet in a CDATA section is read once`() {
        val source = """<svg viewBox="0 0 16 16"><style><![CDATA[.a{fill:red}]]></style><rect class="a"/></svg>"""

        val prepared = requireNotNull(SmileySvg.prepare(source, null))

        assertEquals(".a{fill:red}", prepared.css)
        assertEquals(".a{fill:red}", prepared.document.getElementsByTag("style").single().wholeText())
    }

    @Test
    fun `different faces give different pictures`() {
        assertNotEquals(SmileySvg.still(file("vector-v4.svg"), "dead"), SmileySvg.still(file("vector-v4.svg"), "cool"))
    }

    @Test
    fun `a face the sprite does not have, or a malformed name, gives no picture`() {
        assertNull(SmileySvg.still(file("vector-v4.svg"), "nosuchface"))
        assertNull(SmileySvg.still(file("vector-v4.svg"), "a{display:inline}"))
        assertNull(SmileySvg.still("<html><body>Not found</body></html>", null))
    }

    @Test
    fun `whole-file smileys keep their paint rules and lose the rules that need a browser`() {
        val biohazard = requireNotNull(SmileySvg.still(file("station-biohazard.svg"), null))
        assertTrue(biohazard.contains(".a{fill:url(#bio);"))
        assertNotNull(parse(biohazard).getElementById("bio"))

        for (name in listOf(
            "extras-teeth.svg", "extras-woohoo.svg", "extras-stonersanta.svg", "extras-w025.svg", "extras-duel.svg",
            "hand-ok.svg", "hand-skeleton-ok.svg", "station-star.svg",
        )) {
            val still = requireNotNull(SmileySvg.still(file(name), null)) { name }
            assertFalse(name, still.contains("@keyframes") || still.contains("@media") || still.contains(":target"))
            assertTrue(name, still.contains("<path"))
        }
    }

    @Test
    fun `a document type is not handed to the renderer`() {
        val still = requireNotNull(
            SmileySvg.still("<!DOCTYPE svg [<!ENTITY a \"b\">]><svg xmlns=\"http://www.w3.org/2000/svg\"/>", null),
        )
        assertFalse(still.contains("DOCTYPE"))
        assertFalse(still.contains("ENTITY"))
    }
}

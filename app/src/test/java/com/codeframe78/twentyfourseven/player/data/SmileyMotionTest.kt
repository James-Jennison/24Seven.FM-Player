package com.codeframe78.twentyfourseven.player.data

import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.test.runTest
import org.jsoup.Jsoup
import org.jsoup.parser.Parser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The fixtures are the station's own files, read on 2026-12-29. */
class SmileyMotionTest {
    private fun file(name: String) =
        requireNotNull(javaClass.getResource("/smilies/$name")) { name }.readText()

    private fun parse(svg: String) = Jsoup.parse(svg, "", Parser.xmlParser())

    private fun wrap(body: String) = "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 32 32\">$body</svg>"

    @Test
    fun `a face sprite reel steps with its own times`() {
        val frames = requireNotNull(
            SmileyMotion.frames(
                wrap(
                    "<g class=\"tile\" id=\"f\"><g class=\"reel\"><animateTransform attributeName=\"transform\" " +
                        "type=\"translate\" calcMode=\"discrete\" values=\"0 0;0 -32;0 0;0 -64;0 -64\" " +
                        "keyTimes=\"0;0.1;0.5;0.6;1\" dur=\"1000ms\" repeatCount=\"indefinite\"/>" +
                        "<path d=\"M0 0\"/></g><g class=\"poster\"><path d=\"M1 1\"/></g></g>",
                ),
                "f",
            ),
        )

        assertEquals(3, frames.pictures.size)
        assertEquals(listOf(100, 400, 100, 400), frames.steps.map { it.millis })
        assertEquals(listOf(0, 1, 0, 2), frames.steps.map { it.picture })
        assertEquals(
            listOf("translate(0 0)", "translate(0 -32)", "translate(0 -64)"),
            frames.pictures.map { parse(it).getElementsByClass("reel").single().attr("transform") },
        )
        assertTrue(frames.pictures.none { "animateTransform" in it || "poster" in it })
    }

    @Test
    fun `keyframes move, fade and take each part's delay`() {
        val frames = requireNotNull(
            SmileyMotion.frames(
                wrap(
                    "<style>@keyframes up{0%,100%{transform:translate(0px,0px)}50%{transform:translate(0px,-4px)}}" +
                        "@keyframes fade{0%,100%{opacity:0}50%{opacity:1}}</style>" +
                        "<g id=\"a\" style=\"animation:up 1s linear 0s infinite\"/>" +
                        "<g id=\"b\" style=\"animation:fade 1s linear -0.5s infinite\"/>",
                ),
                null,
            ),
        )

        assertEquals(1000, frames.steps.sumOf { it.millis })
        val first = parse(frames.pictures[frames.steps.first().picture])
        assertEquals("translate(0 0) translate(0 0) translate(0 0)", first.getElementById("a")!!.attr("transform"))
        // Half a loop ahead of the first part, so fully shown where an undelayed one would be invisible.
        assertEquals("opacity:1", first.getElementById("b")!!.attr("style"))
    }

    @Test
    fun `the station's animated families move`() {
        for ((name, fragment) in listOf(
            "vector-v4.svg" to "laugh",
            "vector-v4.svg" to "no",
            "rounded-v2.svg" to "yes",
            "rounded-v2.svg" to "heart",
            "extras-teeth.svg" to null,
            "extras-woohoo.svg" to null,
            "extras-stonersanta.svg" to null,
            "extras-w025.svg" to null,
            "extras-duel.svg" to null,
            "extras-tableflip.svg" to null,
        )) {
            val frames = SmileyMotion.frames(file(name), fragment)
            assertNotNull("$name#$fragment", frames)
            assertTrue("$name#$fragment", frames!!.pictures.size in 2..48)
            assertTrue("$name#$fragment", frames.steps.sumOf { it.millis } in 100..12_100)
        }
    }

    @Test
    fun `still pictures, still addresses and movement it cannot follow give no frames`() {
        assertNull(SmileyMotion.frames(file("vector-v4.svg"), "cool"))
        assertNull(SmileyMotion.frames(file("vector-v4.svg"), "still-laugh"))
        assertNull(SmileyMotion.frames(file("rounded-v2.svg"), "still-yes"))
        assertNull(SmileyMotion.frames(file("extras-teeth.svg"), "still"))
        assertNull(SmileyMotion.frames(file("hand-ok.svg"), null))
        assertNull(SmileyMotion.frames(file("station-biohazard.svg"), null))
        assertNull(SmileyMotion.frames(wrap("<rect><animate attributeName=\"x\" dur=\"1s\"/></rect>"), null))
        assertNull(
            SmileyMotion.frames(
                wrap(
                    "<style>@keyframes a{0%{transform:skew(1deg)}100%{transform:skew(2deg)}}</style>" +
                        "<g style=\"animation:a 1s infinite\"/>",
                ),
                null,
            ),
        )
    }

    @Test
    fun `a moving smiley is drawn once and its clock loops`() = runTest {
        var renders = 0
        val store = SmileyStore(
            read = { file("vector-v4.svg") },
            render = { svg, _, _ -> renders++; svg },
            sizeOf = { 1 },
            readContext = EmptyCoroutineContext,
            renderContext = EmptyCoroutineContext,
        )

        val animation = requireNotNull(store.animation("https://station.test/s.svg#laugh", 20, 20))
        val drawn = renders
        store.animation("https://station.test/s.svg#laugh", 20, 20)
        assertEquals(drawn, renders)
        assertNull(store.animation("https://station.test/s.svg#cool", 20, 20))

        val loop = animation.steps.sumOf { it.millis.toLong() }
        assertEquals(animation.at(0), animation.at(loop))
        assertEquals(animation.pictures[animation.steps[0].picture], animation.at(0).first)
        assertEquals(1L, animation.at(animation.steps[0].millis - 1L).second)
    }
}

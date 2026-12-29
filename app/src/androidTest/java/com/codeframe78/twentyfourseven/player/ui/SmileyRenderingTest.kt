package com.codeframe78.twentyfourseven.player.ui

import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Renders copies of the station's live smiley files (read 2026-12-29) and checks that something is visible. */
@RunWith(AndroidJUnit4::class)
class SmileyRenderingTest {
    private val assets = InstrumentationRegistry.getInstrumentation().context.assets
    private val store = smileyStore { url ->
        assets.open("smilies/" + url.substringAfterLast('/').substringBefore('?')).bufferedReader().use { it.readText() }
    }

    private fun render(address: String): ImageBitmap = runBlocking {
        requireNotNull(store.still("https://station.test/$address", 64, 64)) { address }
    }

    private fun visiblePixels(picture: ImageBitmap): Int {
        val bitmap = picture.asAndroidBitmap()
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        return pixels.count { it ushr 24 > 0 }
    }

    @Test
    fun everySmileyFamilyDrawsVisiblePixels() {
        listOf(
            "vector-v4.svg?v=2#dead",
            "vector-v4.svg?v=2#sleep",
            "vector-v4.svg?v=2#eek",
            "vector-v4.svg?v=2#laugh",
            "rounded-v2.svg#still-wine",
            "rounded-v2.svg#wine",
            "extras-teeth.svg",
            "extras-woohoo.svg",
            "extras-stonersanta.svg",
            "extras-w025.svg",
            "extras-duel.svg",
            "hand-ok.svg",
            "hand-skeleton-ok.svg",
            "station-biohazard.svg",
            "station-star.svg",
        ).forEach { address ->
            val visible = visiblePixels(render(address))
            assertTrue("$address drew $visible pixels", visible > 200)
        }
    }

    @Test
    fun twoFacesOfOneSpriteDrawDifferently() {
        assertFalse(
            render("vector-v4.svg#dead").asAndroidBitmap().sameAs(render("vector-v4.svg#cool").asAndroidBitmap()),
        )
    }

    @Test
    fun movingSmileysDrawDifferentPictures() {
        listOf("vector-v4.svg#laugh", "rounded-v2.svg#yes", "extras-teeth.svg", "extras-woohoo.svg").forEach { address ->
            val animation = runBlocking { store.animation("https://station.test/$address", 64, 64) }
            requireNotNull(animation) { address }
            val first = animation.pictures[0].asAndroidBitmap()
            assertTrue(address, animation.pictures.drop(1).any { !it.asAndroidBitmap().sameAs(first) })
            animation.pictures.forEach { assertTrue(address, visiblePixels(it) > 200) }
        }
    }

    @Test
    fun stationIconSmileysDecode() {
        val icon = assets.open("smilies/station-icon.ico").use(BitmapFactory::decodeStream)
        assertNotNull(icon)
    }
}

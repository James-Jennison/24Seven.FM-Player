package com.codeframe78.twentyfourseven.player.data

import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.async
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SmileyStoreTest {
    private val sprite =
        "<svg xmlns=\"http://www.w3.org/2000/svg\"><style>.tile{display:none}.tile:target{display:inline}</style>" +
            "<g class=\"tile\" id=\"a\"><path d=\"M0 0\"/></g><g class=\"tile\" id=\"b\"><path d=\"M1 1\"/></g></svg>"

    private fun store(reads: MutableList<String>, limit: Int = 100_000, fail: () -> Boolean = { false }) =
        SmileyStore(
            read = { url ->
                reads += url
                if (fail()) throw IOException("offline")
                sprite
            },
            render = { svg, _, _ -> svg },
            sizeOf = { it.length },
            maxPictureBytes = limit,
            readContext = EmptyCoroutineContext,
            renderContext = EmptyCoroutineContext,
        )

    @Test
    fun `one sprite is read once for all of its faces`() = runTest {
        val reads = mutableListOf<String>()
        val store = store(reads)
        val pictures = listOf("a", "b", "a").map { face ->
            async { store.still("https://station.test/s.svg?v=2#$face", 20, 20) }
        }.awaitAll()

        assertEquals(listOf("https://station.test/s.svg?v=2"), reads)
        assertTrue(pictures[0]!!.contains("id=\"a\""))
        assertTrue(pictures[1]!!.contains("id=\"b\""))
        assertEquals(pictures[0], store.cached("https://station.test/s.svg?v=2#a", 20, 20))
    }

    @Test
    fun `a failed read gives no picture and is tried again`() = runTest {
        val reads = mutableListOf<String>()
        var offline = true
        val store = store(reads) { offline }

        assertNull(store.still("https://station.test/s.svg#a", 20, 20))
        offline = false
        assertTrue(store.still("https://station.test/s.svg#a", 20, 20) != null)
        assertEquals(2, reads.size)
    }

    @Test
    fun `a download is kept when the smiley that asked for it leaves the screen`() = runBlocking {
        val reading = CountDownLatch(1)
        val release = CountDownLatch(1)
        val reads = AtomicInteger()
        val store = SmileyStore(
            read = {
                reads.incrementAndGet()
                reading.countDown()
                release.await(5, TimeUnit.SECONDS)
                sprite
            },
            render = { svg, _, _ -> svg },
            sizeOf = { it.length },
            readContext = Dispatchers.IO,
            renderContext = EmptyCoroutineContext,
        )
        val first = launch(Dispatchers.Default) { store.still("https://station.test/s.svg#a", 20, 20) }
        assertTrue(reading.await(5, TimeUnit.SECONDS))
        first.cancel()
        release.countDown()
        first.join()

        assertTrue(store.still("https://station.test/s.svg#a", 20, 20) != null)
        assertEquals(1, reads.get())
    }

    @Test
    fun `a drawing that overflows or runs out of memory gives no picture instead of crashing`() = runTest {
        for (error in listOf(StackOverflowError(), OutOfMemoryError())) {
            val store = SmileyStore<String>(
                read = { sprite },
                render = { _, _, _ -> throw error },
                sizeOf = { it.length },
                readContext = EmptyCoroutineContext,
                renderContext = EmptyCoroutineContext,
            )
            assertNull(store.still("https://station.test/s.svg#a", 20, 20))
        }
    }

    @Test
    fun `the cache drops the picture used longest ago when full`() {
        val cache = BoundedCache<String, String>(10) { it.length }
        cache["a"] = "1234"
        cache["b"] = "1234"
        cache["a"]
        cache["c"] = "1234"

        assertEquals("1234", cache["a"])
        assertNull(cache["b"])
        assertEquals("1234", cache["c"])
    }

    @Test
    fun `smiley files are read only over HTTPS, without redirects and up to a bound`() {
        var status = 200
        var body = "<svg/>".toByteArray()
        var opened: HttpURLConnection? = null
        val source = SmileySvgSource { uri -> FakeConnection(uri, status, body).also { opened = it } }

        assertEquals("<svg/>", source.read("https://station.test/s.svg"))
        assertEquals(false, opened!!.instanceFollowRedirects)
        assertThrows(IOException::class.java) { source.read("http://station.test/s.svg") }
        status = 302
        assertThrows(IOException::class.java) { source.read("https://station.test/s.svg") }
        status = 200
        body = ByteArray(600 * 1024)
        assertThrows(IOException::class.java) { source.read("https://station.test/s.svg") }
    }

    private class FakeConnection(uri: URI, private val status: Int, private val body: ByteArray) :
        HttpURLConnection(URL(uri.toString())) {
        override fun getResponseCode(): Int = status
        override fun getInputStream(): InputStream = ByteArrayInputStream(body)
        override fun connect() = Unit
        override fun disconnect() = Unit
        override fun usingProxy(): Boolean = false
    }
}

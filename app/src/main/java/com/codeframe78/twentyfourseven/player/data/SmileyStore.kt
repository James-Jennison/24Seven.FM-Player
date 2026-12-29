package com.codeframe78.twentyfourseven.player.data

import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Draws the stations' SVG smileys and remembers them. One sprite file holds every face, so its text is read once per
 * address whatever face is asked for; drawn pictures are kept up to [maxPictureBytes], oldest first out.
 */
internal class SmileyStore<T : Any>(
    private val read: (String) -> String,
    private val render: (svg: String, width: Int, height: Int) -> T,
    private val sizeOf: (T) -> Int,
    maxPictureBytes: Int = 8 * 1024 * 1024,
    maxSourceCharacters: Int = 2 * 1024 * 1024,
    private val readContext: CoroutineContext = Dispatchers.IO,
    @OptIn(ExperimentalCoroutinesApi::class)
    private val renderContext: CoroutineContext = Dispatchers.Default.limitedParallelism(2),
) {
    private data class Key(val url: String, val width: Int, val height: Int)

    private val sources = BoundedCache<String, String>(maxSourceCharacters) { it.length }
    private val pictures = BoundedCache<Key, T>(maxPictureBytes, sizeOf)
    private val sourceLocks = mutableMapOf<String, Mutex>()

    /** An already drawn picture, so a line scrolling back into view does not blink. */
    fun cached(url: String, width: Int, height: Int): T? = pictures[Key(url, width, height)]

    /** The picture at [url] (its #fragment names a face), or null when it cannot be read or drawn. */
    suspend fun still(url: String, width: Int, height: Int): T? {
        val key = Key(url, width, height)
        pictures[key]?.let { return it }
        return orNull {
            val source = source(url.substringBefore('#'))
            withContext(renderContext) {
                SmileySvg.still(source, url.substringAfter('#', ""))?.let { render(it, width, height) }
            }
        }?.also { pictures[key] = it }
    }

    private suspend fun source(address: String): String {
        sources[address]?.let { return it }
        val lock = synchronized(sourceLocks) { sourceLocks.getOrPut(address) { Mutex() } }
        return lock.withLock {
            sources[address] ?: withContext(readContext) { read(address) }.also { sources[address] = it }
        }
    }

    private inline fun <R> orNull(block: () -> R): R? = try {
        block()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }
}

/** A small thread-safe least-recently-used cache with a cost limit; `android.util.LruCache` is absent in unit tests. */
internal class BoundedCache<K : Any, V : Any>(private val limit: Int, private val cost: (V) -> Int) {
    private val entries = LinkedHashMap<K, V>(16, 0.75f, true)
    private var total = 0

    @Synchronized
    operator fun get(key: K): V? = entries[key]

    @Synchronized
    operator fun set(key: K, value: V) {
        entries.put(key, value)?.let { total -= cost(it) }
        total += cost(value)
        val oldest = entries.entries.iterator()
        while (total > limit && oldest.hasNext()) {
            val entry = oldest.next()
            total -= cost(entry.value)
            oldest.remove()
        }
    }
}

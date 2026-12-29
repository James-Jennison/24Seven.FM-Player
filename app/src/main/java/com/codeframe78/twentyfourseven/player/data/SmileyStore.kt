package com.codeframe78.twentyfourseven.player.data

import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** A moving smiley already drawn: its pictures and the order and length they are shown in. Empty when it is still. */
internal class SmileyAnimation<T>(val pictures: List<T>, val steps: List<SmileyStep>) {
    private val loop = steps.sumOf { it.millis.toLong() }

    val moves: Boolean get() = loop > 0 && pictures.size > 1

    /** The picture showing [time] milliseconds into an endless loop, and how long it still has. */
    fun at(time: Long): Pair<T, Long> {
        var rest = time.mod(loop)
        for (step in steps) {
            if (rest < step.millis) return pictures[step.picture] to step.millis - rest
            rest -= step.millis
        }
        error("Loop length covers every step")
    }
}

/**
 * Draws the stations' SVG smileys and remembers them. One sprite file holds every face, so its text is read once per
 * address whatever face is asked for; drawn pictures are kept up to [maxPictureBytes], oldest first out.
 */
internal class SmileyStore<T : Any>(
    private val read: (String) -> String,
    private val render: (svg: String, width: Int, height: Int) -> T,
    private val sizeOf: (T) -> Int,
    maxPictureBytes: Int = 8 * 1024 * 1024,
    maxAnimationBytes: Int = 16 * 1024 * 1024,
    maxSourceCharacters: Int = 2 * 1024 * 1024,
    private val readContext: CoroutineContext = Dispatchers.IO,
    @OptIn(ExperimentalCoroutinesApi::class)
    private val renderContext: CoroutineContext = Dispatchers.Default.limitedParallelism(2),
) {
    private data class Key(val url: String, val width: Int, val height: Int)

    private val sources = BoundedCache<String, String>(maxSourceCharacters) { it.length }
    private val pictures = BoundedCache<Key, T>(maxPictureBytes, sizeOf)
    // A still smiley costs 1, so that it is not worked out again each time it comes into view.
    private val animations = BoundedCache<Key, SmileyAnimation<T>>(maxAnimationBytes) { animation ->
        maxOf(1, animation.pictures.sumOf(sizeOf))
    }
    // One reader or drawer at a time for the same thing, so ten copies of one smiley are worked out once.
    private val locks = mutableMapOf<Any, Mutex>()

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

    /** The movement of the smiley at [url], or null when it has none or it cannot be worked out. */
    suspend fun animation(url: String, width: Int, height: Int): SmileyAnimation<T>? {
        val key = Key(url, width, height)
        animations[key]?.let { return it.takeIf { animation -> animation.moves } }
        return orNull {
            val source = source(url.substringBefore('#'))
            lock(key).withLock {
                animations[key] ?: withContext(renderContext) {
                    val frames = SmileyMotion.frames(source, url.substringAfter('#', ""))
                    SmileyAnimation(
                        pictures = frames?.pictures.orEmpty().map {
                            ensureActive()
                            render(it, width, height)
                        },
                        steps = frames?.steps.orEmpty(),
                    )
                }.also { animations[key] = it }
            }
        }?.takeIf { it.moves }
    }

    private suspend fun source(address: String): String {
        sources[address]?.let { return it }
        return lock(address).withLock {
            // Stored inside the read's context: a caller cancelled meanwhile must not throw the download away.
            sources[address] ?: withContext(readContext) { read(address).also { sources[address] = it } }
        }
    }

    private fun lock(key: Any): Mutex = synchronized(locks) { locks.getOrPut(key) { Mutex() } }

    private inline fun <R> orNull(block: () -> R): R? = try {
        block()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    } catch (_: StackOverflowError) {
        // A broken or hostile drawing, such as one that refers to itself, shows as its text code.
        null
    } catch (_: OutOfMemoryError) {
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

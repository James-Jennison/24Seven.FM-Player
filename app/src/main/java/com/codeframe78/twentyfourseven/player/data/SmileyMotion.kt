package com.codeframe78.twentyfourseven.player.data

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import org.jsoup.nodes.Element

/** One moving smiley: the distinct pictures it shows, and in which order and for how long. */
internal data class SmileyFrames(val pictures: List<String>, val steps: List<SmileyStep>)

internal data class SmileyStep(val picture: Int, val millis: Int)

/**
 * The stations' moving smileys are animated by a browser in two ways, neither of which AndroidSVG runs: the face
 * sprite steps a reel with SMIL `<animateTransform type="translate" calcMode="discrete">`, and the other files move
 * parts with CSS `@keyframes`. Here each moment is written out as its own plain SVG, the way the desktop app's
 * `smiley_motion.py` does it. Anything not understood gives null, and the smiley stays the still picture.
 */
internal object SmileyMotion {
    fun frames(source: String, fragment: String?): SmileyFrames? = runCatching {
        val prepared = SmileySvg.prepare(source, fragment)?.takeUnless { it.isStill } ?: return@runCatching null
        val elements = prepared.document.getAllElements()
        when {
            elements.any { it.tagName() in OTHER_SMIL } -> null
            elements.any { it.tagName() == "animateTransform" } -> smil(prepared)
            else -> css(prepared)
        }
    }.getOrNull()

    // SMIL

    private class Reel(val target: Element, val values: List<String>, val times: List<Double>)

    private fun smil(prepared: SmileySvg.Prepared): SmileyFrames? {
        val animations = prepared.document.getAllElements().filter { it.tagName() == "animateTransform" }
        val durations = mutableSetOf<Double>()
        val reels = animations.map { animation ->
            if (
                animation.attr("attributeName") != "transform" ||
                animation.attr("type").ifEmpty { "translate" } != "translate" ||
                animation.attr("calcMode") != "discrete" ||
                animation.attr("repeatCount") != "indefinite" ||
                animation.attr("additive").ifEmpty { "replace" } != "replace" ||
                animation.attr("begin").ifEmpty { "0s" } !in setOf("0", "0s", "0ms") ||
                animation.hasAttr("href") || animation.hasAttr("xlink:href")
            ) return null
            durations += time(animation.attr("dur")) ?: return null
            val values = animation.attr("values").split(';').map(String::trim).filter(String::isNotEmpty)
            if (values.isEmpty() || values.any { !TRANSLATION.matches(it) }) return null
            val times = if (animation.hasAttr("keyTimes")) {
                animation.attr("keyTimes").split(';').map { it.trim().toDoubleOrNull() ?: return null }
            } else {
                List(values.size) { it.toDouble() / values.size }
            }
            if (times.size != values.size || times.first() != 0.0 || times.last() > 1.0 ||
                times.zipWithNext().any { (a, b) -> b < a }
            ) return null
            Reel(animation.parent() ?: return null, values, times)
        }
        val duration = durations.singleOrNull()?.takeIf { it in MIN_LOOP_MILLIS..MAX_LOOP_MILLIS } ?: return null
        animations.forEach { it.remove() }
        val cuts = (reels.flatMap { it.times }.filter { it < 1.0 } + 0.0).distinct().sorted()
        val moments = cuts.mapIndexed { index, cut ->
            reels.forEach { reel ->
                val value = reel.values[reel.times.indexOfLast { it <= cut }]
                reel.target.attr("transform", "translate(" + value.split(SEPARATOR).joinToString(" ") + ")")
            }
            prepared.document.outerHtml() to ((cuts.getOrElse(index + 1) { 1.0 } - cut) * duration)
        }
        return collect(moments)
    }

    // CSS

    private class Transform(val name: String, val x: Double, val y: Double)

    private class Keyframe(val offset: Double, val transform: List<Transform>?, val opacity: Double?)

    private class Mover(
        val element: Element,
        val keyframes: List<Keyframe>,
        val duration: Double,
        val delay: Double,
        val easing: (Double) -> Double,
        val originX: Double,
        val originY: Double,
        val style: Map<String, String>,
    )

    private class Animation(
        var name: String? = null,
        var duration: Double = 0.0,
        var delay: Double = 0.0,
        var easing: String = "ease",
        var endless: Boolean = false,
    )

    private fun css(prepared: SmileySvg.Prepared): SmileyFrames? {
        val rules = SmileySvg.rules(prepared.css)
        val keyframes = rules.mapNotNull { (selector, body) ->
            KEYFRAMES.matchEntire(selector)?.let { it.groupValues[1] to body }
        }.toMap()
        if (keyframes.isEmpty()) return null
        val styleRules = rules.filter { !it.first.startsWith("@") }.flatMap { (selector, body) ->
            selector.split(',').map(String::trim).filter { SIMPLE.matches(it) }.map { it to SmileySvg.declarations(body) }
        }
        val viewBox = prepared.document.getElementsByTag("svg").firstOrNull()
            ?.attr("viewBox")?.trim()?.split(SEPARATOR)?.mapNotNull(String::toDoubleOrNull)
            ?.takeIf { it.size == 4 } ?: return null

        val movers = mutableListOf<Mover>()
        for (element in prepared.document.getAllElements()) {
            if (element.tagName() == "style") continue
            val inline = SmileySvg.declarations(element.attr("style"))
            // Class rules in the order written, then id rules, then the element's own style: the cascade's order.
            val declared = styleRules.filter { it.first.startsWith('.') && element.hasClass(it.first.drop(1)) } +
                styleRules.filter { it.first == "#" + element.id() }
            val animation = Animation()
            var origin: String? = null
            (declared.map { it.second } + inline).forEach { declarations ->
                declarations.forEach { (property, raw) ->
                    val value = raw.removeSuffix("!important").trim()
                    when (property) {
                        "animation" -> if (!shorthand(value, animation)) return null
                        "animation-name" -> animation.name = value
                        "animation-duration" -> animation.duration = time(value) ?: return null
                        "animation-delay" -> animation.delay = time(value) ?: return null
                        "animation-timing-function" -> animation.easing = value
                        "animation-iteration-count" -> animation.endless = value == "infinite"
                        "transform-origin" -> origin = value
                    }
                }
            }
            val name = animation.name?.takeIf { it != "none" } ?: continue
            if (!animation.endless || animation.duration !in MIN_LOOP_MILLIS..MAX_LOOP_MILLIS) return null
            val frames = keyframes(keyframes[name] ?: return null) ?: return null
            val (originX, originY) = origin(origin, viewBox) ?: return null
            movers += Mover(
                element = element,
                keyframes = frames,
                duration = animation.duration,
                delay = animation.delay,
                easing = EASINGS[animation.easing] ?: return null,
                originX = originX,
                originY = originY,
                style = inline.filterKeys { !it.startsWith("animation") && !it.startsWith("transform") },
            )
        }
        if (movers.isEmpty()) return null

        val loop = loopMillis(movers.map { it.duration.roundToInt() })
        val count = (loop * FRAMES_PER_SECOND / 1000.0).roundToInt().coerceIn(2, MAX_PICTURES)
        val moments = (0 until count).map { index ->
            val now = loop.toDouble() * index / count
            movers.forEach { mover ->
                // A part whose own length does not divide the loop is nudged so that it does, and never jumps.
                val period = loop / (loop / mover.duration).roundToInt().coerceAtLeast(1).toDouble()
                val delay = mover.delay * period / mover.duration
                val progress = (((now - delay) % period + period) % period) / period
                if (!apply(mover, progress)) return null
            }
            prepared.document.outerHtml() to loop.toDouble() / count
        }
        return collect(moments)
    }

    private fun apply(mover: Mover, progress: Double): Boolean {
        val style = mover.style.toMutableMap()
        if (mover.keyframes.any { it.transform != null }) {
            val (from, to, k) = segment(mover, progress) { it.transform != null } ?: return false
            // As CSS does, a shorter list counts as doing nothing for the functions it leaves out.
            val start = from.transform.orEmpty().paddedTo(to.transform.orEmpty())
            val end = to.transform.orEmpty().paddedTo(start)
            if (start.map { it.name } != end.map { it.name }) return false
            val functions = start.zip(end).map { (a, b) ->
                Transform(a.name, a.x + (b.x - a.x) * k, a.y + (b.y - a.y) * k)
            }
            mover.element.attr("transform", svgTransform(functions, mover.originX, mover.originY))
        }
        if (mover.keyframes.any { it.opacity != null }) {
            val (from, to, k) = segment(mover, progress) { it.opacity != null } ?: return false
            val start = from.opacity ?: return false
            val end = to.opacity ?: return false
            style["opacity"] = number(start + (end - start) * k)
        }
        mover.element.attr("style", style.entries.joinToString(";") { "${it.key}:${it.value}" })
        return true
    }

    private fun List<Transform>.paddedTo(other: List<Transform>): List<Transform> = this + other.drop(size).map {
        val none = if (it.name == "scale") 1.0 else 0.0
        Transform(it.name, none, none)
    }

    /** The two keyframes around [progress] that set the property, and how far between them the easing has come. */
    private fun segment(
        mover: Mover,
        progress: Double,
        sets: (Keyframe) -> Boolean,
    ): Triple<Keyframe, Keyframe, Double>? {
        val frames = mover.keyframes.filter(sets)
        // A browser fills missing ends from the element itself; the station files always give both.
        if (frames.first().offset != 0.0 || frames.last().offset != 1.0) return null
        val (from, to) = frames.zipWithNext().firstOrNull { progress <= it.second.offset } ?: return null
        val span = to.offset - from.offset
        return Triple(from, to, if (span == 0.0) 0.0 else mover.easing((progress - from.offset) / span))
    }

    private fun keyframes(body: String): List<Keyframe>? {
        val frames = mutableListOf<Keyframe>()
        for ((selectors, declarations) in SmileySvg.rules(body)) {
            var transform: List<Transform>? = null
            var opacity: Double? = null
            for ((property, value) in SmileySvg.declarations(declarations)) {
                when (property) {
                    "transform" -> transform = transforms(value) ?: return null
                    "opacity" -> opacity = value.toDoubleOrNull() ?: return null
                    else -> return null
                }
            }
            for (selector in selectors.split(',').map { it.trim().lowercase() }) {
                val offset = when (selector) {
                    "from" -> 0.0
                    "to" -> 1.0
                    else -> selector.removeSuffix("%").toDoubleOrNull()?.div(100) ?: return null
                }
                frames += Keyframe(offset, transform, opacity)
            }
        }
        return frames.sortedBy { it.offset }.takeIf { it.isNotEmpty() }
    }

    private fun transforms(value: String): List<Transform>? {
        if (value.trim() == "none") return emptyList()
        if (FUNCTION.replace(value, "").isNotBlank()) return null
        return FUNCTION.findAll(value).toList().map { match ->
            val name = match.groupValues[1]
            val numbers = match.groupValues[2].trim().split(SEPARATOR).map { argument ->
                argument.removeSuffix("px").removeSuffix("deg").toDoubleOrNull() ?: return null
            }
            val first = numbers[0]
            when {
                name == "translate" && numbers.size <= 2 -> Transform("translate", first, numbers.getOrElse(1) { 0.0 })
                name == "translateX" && numbers.size == 1 -> Transform("translate", first, 0.0)
                name == "translateY" && numbers.size == 1 -> Transform("translate", 0.0, first)
                name == "scale" && numbers.size <= 2 -> Transform("scale", first, numbers.getOrElse(1) { first })
                name == "scaleX" && numbers.size == 1 -> Transform("scale", first, 1.0)
                name == "scaleY" && numbers.size == 1 -> Transform("scale", 1.0, first)
                name == "rotate" && numbers.size == 1 -> Transform("rotate", first, 0.0)
                else -> return null
            }
        }
    }

    private fun svgTransform(functions: List<Transform>, originX: Double, originY: Double): String {
        val parts = functions.map {
            if (it.name == "rotate") "rotate(${number(it.x)})" else "${it.name}(${number(it.x)} ${number(it.y)})"
        }
        return (listOf("translate(${number(originX)} ${number(originY)})") + parts +
            "translate(${number(-originX)} ${number(-originY)})").joinToString(" ")
    }

    private fun shorthand(value: String, animation: Animation): Boolean {
        var times = 0
        animation.name = null
        animation.delay = 0.0
        animation.easing = "ease"
        animation.endless = false
        for (token in value.split(SPACE).filter(String::isNotEmpty)) {
            val time = time(token)
            when {
                time != null -> if (times++ == 0) animation.duration = time else animation.delay = time
                token in EASINGS -> animation.easing = token
                token == "infinite" -> animation.endless = true
                token == "normal" || token == "running" -> Unit
                token == "none" && animation.name == null -> animation.name = "none"
                animation.name == null && IDENTIFIER.matches(token) -> animation.name = token
                // Alternating, reversed, filled or stepped animations are not used by the stations.
                else -> return false
            }
        }
        return true
    }

    /**
     * Where the parts move around: the given point, or the middle (or left middle) of the picture for the keywords
     * the face sprite uses. A browser takes the moving part's own box there; its parts sit close to the middle.
     */
    private fun origin(value: String?, viewBox: List<Double>): Pair<Double, Double>? {
        if (value == null) return 0.0 to 0.0
        val (left, top, width, height) = viewBox
        return when (value) {
            "center" -> (left + width / 2) to (top + height / 2)
            "left center" -> left to (top + height / 2)
            else -> {
                val point = value.split(SPACE).map { it.removeSuffix("px").toDoubleOrNull() ?: return null }
                point.takeIf { it.size == 2 }?.let { it[0] to it[1] }
            }
        }
    }

    /** The common length of all parts, or the longest one when that would be too long to draw. */
    private fun loopMillis(durations: List<Int>): Int {
        var loop = 1L
        for (duration in durations) {
            var a = loop
            var b = duration.toLong()
            while (b != 0L) a = b.also { b = a % b }
            loop = loop / a * duration
            if (loop > MAX_LOOP_MILLIS) return durations.max()
        }
        return loop.toInt()
    }

    private fun collect(moments: List<Pair<String, Double>>): SmileyFrames? {
        val pictures = mutableListOf<String>()
        val indexes = mutableMapOf<String, Int>()
        val merged = mutableListOf<Pair<Int, Double>>()
        for ((svg, millis) in moments) {
            if (millis <= 0) continue
            val index = indexes.getOrPut(svg) { pictures.size.also { pictures += svg } }
            val previous = merged.lastOrNull()
            if (previous?.first == index) merged[merged.lastIndex] = index to previous.second + millis
            else merged += index to millis
        }
        if (pictures.size < 2 || pictures.size > MAX_PICTURES || merged.size > MAX_STEPS) return null
        // Whole milliseconds that still add up to the loop's own length.
        var at = 0.0
        var edge = 0
        val steps = merged.map { (picture, millis) ->
            at += millis
            val end = at.roundToInt()
            SmileyStep(picture, maxOf(MIN_STEP_MILLIS, end - edge)).also { edge = end }
        }
        return SmileyFrames(pictures, steps)
    }

    private fun time(value: String): Double? = TIME.matchEntire(value.trim())?.let {
        it.groupValues[1].toDoubleOrNull()?.times(if (it.groupValues[2] == "ms") 1.0 else 1000.0)
    }

    private fun number(value: Double): String =
        if (abs(value) < 0.00005) "0" else String.format(Locale.ROOT, "%.4f", value).trimEnd('0').trimEnd('.')

    /** CSS `cubic-bezier`: the curve's x rises with its parameter, so halving finds it. */
    private fun bezier(x1: Double, y1: Double, x2: Double, y2: Double): (Double) -> Double = { x ->
        fun curve(t: Double, a: Double, b: Double) = 3 * a * t * (1 - t) * (1 - t) + 3 * b * t * t * (1 - t) + t * t * t
        if (x <= 0.0 || x >= 1.0) {
            x
        } else {
            var low = 0.0
            var high = 1.0
            repeat(40) {
                val middle = (low + high) / 2
                if (curve(middle, x1, x2) < x) low = middle else high = middle
            }
            curve((low + high) / 2, y1, y2)
        }
    }

    private val EASINGS: Map<String, (Double) -> Double> = mapOf(
        "linear" to { x: Double -> x },
        "ease" to bezier(0.25, 0.1, 0.25, 1.0),
        "ease-in" to bezier(0.42, 0.0, 1.0, 1.0),
        "ease-out" to bezier(0.0, 0.0, 0.58, 1.0),
        "ease-in-out" to bezier(0.42, 0.0, 0.58, 1.0),
    )

    private const val FRAMES_PER_SECOND = 15
    private const val MAX_PICTURES = 48
    private const val MAX_STEPS = 240
    private const val MIN_STEP_MILLIS = 10
    private const val MIN_LOOP_MILLIS = 50.0
    private const val MAX_LOOP_MILLIS = 12_000.0

    private val OTHER_SMIL = setOf("animate", "set", "animateMotion", "animateColor")
    private val TRANSLATION = Regex("""-?[0-9.]+(?:[ ,]+-?[0-9.]+)?""")
    private val TIME = Regex("""(-?[0-9]*\.?[0-9]+)(ms|s)""")
    private val SEPARATOR = Regex("[\\s,]+")
    private val SPACE = Regex("\\s+")
    private val KEYFRAMES = Regex("""@keyframes\s+([A-Za-z0-9_-]+)""")
    private val SIMPLE = Regex("[.#][A-Za-z_][A-Za-z0-9_-]*")
    private val IDENTIFIER = Regex("[A-Za-z_][A-Za-z0-9_-]*")
    private val FUNCTION = Regex("""(translateX|translateY|translate|scaleX|scaleY|scale|rotate)\(([^)]*)\)""")
}

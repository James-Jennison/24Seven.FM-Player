package com.codeframe78.twentyfourseven.player.data

import com.codeframe78.twentyfourseven.player.domain.MAX_PRIVATE_MESSAGE_BODY_CHARACTERS

/** A reply's quoted text is shortened to this, which leaves the member at least 1,000 characters to answer in. */
internal const val MAX_PRIVATE_MESSAGE_PREFILL_CHARACTERS = MAX_PRIVATE_MESSAGE_BODY_CHARACTERS - 1_000

private val PREFILL_QUOTE_TAG = Regex("""\[quote(?:=[^\]\n]*)?]|\[/quote]""", RegexOption.IGNORE_CASE)
private const val SHORTENED_MARK = "…"

private class PrefillPart(var text: String, val isTag: Boolean, val depth: Int)

/**
 * Shortens the station's `[quote]` pre-fill to [limit] characters. The oldest text, which is quoted most deeply,
 * goes first, and every quote that stays keeps both its tags.
 */
internal fun trimQuotedPrefill(body: String, limit: Int = MAX_PRIVATE_MESSAGE_PREFILL_CHARACTERS): String {
    if (body.length <= limit) return body
    val parts = mutableListOf<PrefillPart>()
    var position = 0
    var depth = 0
    PREFILL_QUOTE_TAG.findAll(body).forEach { tag ->
        parts += PrefillPart(body.substring(position, tag.range.first), isTag = false, depth)
        if (tag.value.startsWith("[/")) depth = maxOf(0, depth - 1) else depth++
        parts += PrefillPart(tag.value, isTag = true, depth)
        position = tag.range.last + 1
    }
    parts += PrefillPart(body.substring(position), isTag = false, depth)
    var excess = body.length - limit
    // Deepest first; among equals the later text, which the station printed below the newer words.
    parts.asReversed().filter { !it.isTag }.sortedByDescending { it.depth }.forEach { part ->
        if (excess <= 0 || part.text.length <= SHORTENED_MARK.length) return@forEach
        val keep = (part.text.length - excess - SHORTENED_MARK.length).coerceAtLeast(0)
        val shortened = part.text.take(keep).dropLastWhile(Char::isHighSurrogate) + SHORTENED_MARK
        excess -= part.text.length - shortened.length
        part.text = shortened
    }
    // A thread with very many tags can still be too long: whole quotes then go, innermost first.
    while (excess > 0) {
        val close = parts.indexOfFirst { it.isTag && it.text.startsWith("[/") }
        if (close < 0) break
        var open = close - 1
        while (open >= 0 && !(parts[open].isTag && !parts[open].text.startsWith("[/"))) open--
        if (open < 0) break
        val removed = parts.subList(open, close + 1)
        excess -= removed.sumOf { it.text.length }
        removed.clear()
    }
    return parts.joinToString("") { it.text }.take(limit)
}

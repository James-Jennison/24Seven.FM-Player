package com.codeframe78.twentyfourseven.player.data

import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets

private val WINDOWS_1252: Charset = Charset.forName("windows-1252")

/** Browsers read and write a page labelled ISO-8859-1 as windows-1252, which adds curly quotes and the euro sign. */
internal fun asBrowsersDo(charset: Charset): Charset =
    if (charset == StandardCharsets.ISO_8859_1 || charset == StandardCharsets.US_ASCII) WINDOWS_1252 else charset

/**
 * The character set a browser would submit [form] in: the form's own `accept-charset`, else the one its page
 * declares in the response or in a meta tag, else UTF-8.
 */
internal fun formCharset(form: Element?, document: Document, responseCharset: Charset?): Charset {
    fun named(name: String?): Charset? =
        name?.trim()?.takeIf(String::isNotEmpty)?.let { runCatching { Charset.forName(it) }.getOrNull() }
    val accepted = named(form?.attr("accept-charset")?.split(' ', ',')?.firstOrNull())
    val meta = document.selectFirst("meta[charset]")?.attr("charset")?.let(::named)
        ?: document.selectFirst("meta[http-equiv=content-type]")?.attr("content")
            ?.let { named(it.substringAfter("charset=", "").substringBefore(';')) }
    return asBrowsersDo(accepted ?: responseCharset ?: meta ?: StandardCharsets.UTF_8)
}

/** A character the form's set cannot carry is sent as a numeric reference, as a browser sends it. */
internal fun numericReferences(value: String, charset: Charset): String {
    val encoder = charset.newEncoder()
    if (encoder.canEncode(value)) return value
    val text = StringBuilder()
    var index = 0
    while (index < value.length) {
        val codePoint = value.codePointAt(index)
        val character = String(Character.toChars(codePoint))
        if (encoder.canEncode(character)) text.append(character) else text.append("&#").append(codePoint).append(';')
        index += Character.charCount(codePoint)
    }
    return text.toString()
}

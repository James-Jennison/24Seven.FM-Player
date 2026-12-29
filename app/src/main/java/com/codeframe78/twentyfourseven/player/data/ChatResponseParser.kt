package com.codeframe78.twentyfourseven.player.data

import com.codeframe78.twentyfourseven.player.domain.ChatMessage
import com.codeframe78.twentyfourseven.player.domain.ChatMessagePart
import com.codeframe78.twentyfourseven.player.domain.ChatRole
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import java.io.IOException
import java.net.URI

internal class ChatResponseParser {
    fun parse(html: String, baseUrl: String): List<ChatMessage> {
        val document = Jsoup.parse(html, baseUrl)
        val rows = document.select(".msg-row")
        // A page without rows is an empty chat only if it is the chat page. A maintenance or challenge page
        // served as 200 must fail, so that the messages already shown are kept.
        if (rows.isEmpty() && !document.body().hasClass("view") && document.title() != CHAT_PAGE_TITLE) {
            throw IOException("Station chat page was not recognized")
        }
        return parseRows(rows, baseUrl)
    }

    private fun parseRows(rows: List<Element>, baseUrl: String): List<ChatMessage> = rows
        .take(MAX_MESSAGES)
        .mapNotNull { row ->
            val authorElement = row.children().firstOrNull { element ->
                element.tagName() == "span" && element.classNames().any { it.endsWith("nick") }
            } ?: return@mapNotNull null
            val messageElement = row.selectFirst("span.say") ?: return@mapNotNull null
            val author = authorElement.text().trim().removeSuffix(":").trim()
            if (author.isEmpty() || author.length > MAX_AUTHOR_CHARACTERS) return@mapNotNull null

            val parts = messageElement.childNodes()
                .flatMap { node -> node.toChatParts(baseUrl) }
                .mergeTextParts()
                .trimTextEdges()
            val message = parts.joinToString("") { part ->
                when (part) {
                    is ChatMessagePart.Emoticon -> part.altText
                    is ChatMessagePart.Text -> part.value
                }
            }.trim()
            if (message.isEmpty() || message.length > MAX_MESSAGE_CHARACTERS) return@mapNotNull null

            ChatMessage(
                authorDisplayName = author,
                messageText = message,
                postedAtLabel = sequenceOf(messageElement, authorElement)
                    .mapNotNull { it.attr("title").takeIf { title -> title.startsWith("Posted ") } }
                    .firstOrNull()
                    ?.removePrefix("Posted ")
                    ?.take(MAX_TIMESTAMP_CHARACTERS),
                parts = parts,
                authorRole = authorElement.classNames().firstNotNullOfOrNull(NICK_ROLE_CLASSES::get) ?: ChatRole.Member,
            )
        }

    private fun Node.toChatParts(baseUrl: String): List<ChatMessagePart> = when (this) {
        is TextNode -> listOf(
            ChatMessagePart.Text(wholeText.replace(WHITESPACE, " ").decodeChatNumericEntities()),
        )
        is Element -> if (tagName() == "img") {
            // A picture the app may not load still has words: keep its alt text rather than losing it.
            listOfNotNull(
                chatEmoticonImage(baseUrl)
                    ?: attr("alt").trim()
                        .takeIf { it.isNotEmpty() && it.length <= MAX_EMOTICON_ALT_CHARACTERS }
                        ?.let(ChatMessagePart::Text),
            )
        } else {
            childNodes().flatMap { it.toChatParts(baseUrl) }
        }
        else -> emptyList()
    }

    private fun List<ChatMessagePart>.mergeTextParts(): List<ChatMessagePart> = buildList {
        this@mergeTextParts.forEach { part ->
            val previous = lastOrNull()
            if (part is ChatMessagePart.Text && previous is ChatMessagePart.Text) {
                removeAt(lastIndex)
                add(ChatMessagePart.Text(previous.value + part.value))
            } else {
                add(part)
            }
        }
    }

    private fun List<ChatMessagePart>.trimTextEdges(): List<ChatMessagePart> = mapIndexedNotNull { index, part ->
        if (part !is ChatMessagePart.Text) return@mapIndexedNotNull part
        val value = when (index) {
            0 -> part.value.trimStart()
            lastIndex -> part.value.trimEnd()
            else -> part.value
        }
        value.takeIf(String::isNotEmpty)?.let(ChatMessagePart::Text)
    }

    private companion object {
        const val CHAT_PAGE_TITLE = "ClearChat View"
        const val MAX_MESSAGES = 50
        const val MAX_AUTHOR_CHARACTERS = 64
        const val MAX_MESSAGE_CHARACTERS = 255
        const val MAX_TIMESTAMP_CHARACTERS = 64
        val WHITESPACE = Regex("\\s+")
    }
}

/**
 * An `<img>` the station chat may show inline: same origin over HTTPS under one of its ClearChat smiley
 * directories, or one of its station icons under [STATION_ICON_PATH_PREFIX], with bounded alt text (or [fallbackAlt] when the station leaves alt empty, as its picker does).
 */
internal fun Element.chatEmoticonImage(baseUrl: String, fallbackAlt: String? = null): ChatMessagePart.Emoticon? {
    val alt = attr("alt").trim().ifEmpty { fallbackAlt.orEmpty().trim() }
        .takeIf { it.isNotEmpty() && it.length <= MAX_EMOTICON_ALT_CHARACTERS }
        ?: return null
    val resolved = runCatching { URI(absUrl("src")) }.getOrNull() ?: return null
    val base = runCatching { URI(baseUrl) }.getOrNull() ?: return null
    if (
        resolved.scheme != "https" ||
        !resolved.host.equals(base.host, ignoreCase = true) ||
        resolved.port != base.port ||
        !isEmoticonPath(resolved.path)
    ) return null
    val width = declaredEmoticonSize("width")
    val height = declaredEmoticonSize("height")
    return if (width != null && height != null) {
        ChatMessagePart.Emoticon(alt, resolved.toString(), width, height)
    } else {
        ChatMessagePart.Emoticon(alt, resolved.toString())
    }
}

private fun Element.declaredEmoticonSize(attribute: String): Int? =
    attr(attribute).trim().toIntOrNull()?.takeIf { it in 1..MAX_EMOTICON_SIZE_PX }

private fun isEmoticonPath(path: String): Boolean =
    EMOTICON_PATH_PREFIXES.any { path.startsWith(it) } || STATION_ICON_PATH.matches(path)

/** The station icons the picker offers as smileys, e.g. `-stationsst-` is `/images/favicons/sst.ico`. */
private const val STATION_ICON_PATH_PREFIX = "/images/favicons/"
private val STATION_ICON_PATH = Regex(Regex.escape(STATION_ICON_PATH_PREFIX) + "[A-Za-z0-9_-]+\\.ico")

private const val MAX_EMOTICON_ALT_CHARACTERS = 32
private const val MAX_EMOTICON_SIZE_PX = 256

/** The station's classic smiley set and the station-smilies module it added in October 2026. */
internal val EMOTICON_PATH_PREFIXES = listOf(
    "/modules/ClearChat/common/smilies/",
    "/modules/ClearChat/common/station-smilies/",
)

/**
 * Whether this feed row is the station's rendering of [submitted]. The exact comparison covers plain text and
 * the classic smileys, whose alt text equals what was typed. When the station replaced `-codes-` with pictures
 * (whose alt text the module sets to the code itself) or decoded `&#...;` emoji, the words around them must match.
 */
internal fun ChatMessage.confirmsSubmission(submitted: String): Boolean {
    val expected = submitted.toSubmittedChatVisibleText().withPlainHorns()
    if (messageText.withPlainHorns() == expected) return true
    if (messageText.toSubmittedChatVisibleText().withPlainHorns() == expected) return true
    val feedWords = parts.filterIsInstance<ChatMessagePart.Text>().joinToString(" ") { it.value }
        .withPlainHorns()
        .chatWords()
    val decoded = submitted.decodeChatNumericEntities().withPlainHorns()
    val submittedWords = decoded.replace(PHPBB_EMOTICON_CODE, " ").chatWords()
    if (submittedWords.isNotEmpty()) return feedWords == submittedWords
    // A message of pictures alone has no words to compare, so the same pictures must appear in the same order.
    val codes = PHPBB_EMOTICON_CODE.findAll(decoded).map { it.groupValues[1] }.toList()
    val pictures = parts.filterIsInstance<ChatMessagePart.Emoticon>().map { it.altText.trim('-', ' ') }
    return codes.isNotEmpty() && feedWords.isEmpty() && pictures.size == codes.size &&
        pictures.zip(codes).all { (picture, code) ->
            picture.equals(code, ignoreCase = true) ||
                picture.withPlainHorns() == PLAIN_HORNS && code.equals(HORNS_CODE, ignoreCase = true)
        }
}

/** The stations list `\m/` as another way to type -handr-, and show that picture's text as `m/`. */
private fun String.withPlainHorns(): String = replace("\\m/", PLAIN_HORNS)

private const val PLAIN_HORNS = "m/"
private const val HORNS_CODE = "handr"

private fun String.chatWords(): List<String> = split(Regex("\\s+")).filter(String::isNotEmpty)

/**
 * The text the station receives for [this] draft: characters outside its Latin-1 form are sent as numeric
 * character references, which the station stores and renders as the characters themselves (its feed carries
 * both `&#128171;` and raw emoji today).
 */
internal fun String.toStationChatWire(): String = buildString {
    var index = 0
    while (index < this@toStationChatWire.length) {
        val codePoint = this@toStationChatWire.codePointAt(index)
        if (codePoint <= LATIN_1_MAX) append(codePoint.toChar()) else append("&#").append(codePoint).append(';')
        index += Character.charCount(codePoint)
    }
}

private const val LATIN_1_MAX = 0xFF

/** The text a submitted message reads back as: the parser collapses whitespace, so the comparison must too. */
internal fun String.toSubmittedChatVisibleText(): String = replace(SUBMITTED_WHITESPACE, " ")
    .decodeChatNumericEntities()
    .replace(PHPBB_EMOTICON_CODE) { match -> match.groupValues[1] }
    .trim()

private fun String.decodeChatNumericEntities(): String = replace(NUMERIC_ENTITY) { match ->
    val digits = match.groups[2]?.value ?: match.groups[3]?.value.orEmpty()
    val radix = if (match.groups[2] != null) 16 else 10
    val codePoint = digits.toIntOrNull(radix)
    if (codePoint != null && Character.isValidCodePoint(codePoint) &&
        codePoint !in Character.MIN_SURROGATE.code..Character.MAX_SURROGATE.code
    ) {
        String(Character.toChars(codePoint))
    } else {
        match.value
    }
}

private val SUBMITTED_WHITESPACE = Regex("\\s+")
private val NUMERIC_ENTITY = Regex("&#(x([0-9A-Fa-f]{1,6})|([0-9]{1,7}));", RegexOption.IGNORE_CASE)
private val PHPBB_EMOTICON_CODE = Regex("(?<![A-Za-z0-9])-([A-Za-z][A-Za-z0-9_]*)-(?![A-Za-z0-9])")

/** The stations' shared stylesheet classes for the roles in their legend. */
internal val NICK_ROLE_CLASSES = mapOf(
    "fleetadmiralnick" to ChatRole.Proprietor,
    "admiralnick" to ChatRole.Administrator,
    "viceadmiralnick" to ChatRole.Moderator,
    "rearadmiralnick" to ChatRole.Ambassador,
    "visitormodnick" to ChatRole.VisitorMod,
    "composernick" to ChatRole.Composer,
)

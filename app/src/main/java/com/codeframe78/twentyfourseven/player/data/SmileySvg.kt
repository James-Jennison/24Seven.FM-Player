package com.codeframe78.twentyfourseven.player.data

import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.Entities
import org.jsoup.parser.Parser

/**
 * Turns one of the stations' smiley SVG files into a plain SVG that AndroidSVG can draw.
 *
 * The files (read from the station on 2026-12-29) are written for a browser: the face sprites hold every face as a
 * hidden `.tile` and show the one the address names with CSS `:target`, keep a `.poster` copy for reduced motion,
 * and put `@keyframes` and `@media` rules in their style sheet. Here the named tile is the only one kept, only the
 * definitions it uses stay, and only simple style rules remain.
 */
internal object SmileySvg {
    /** The still picture, or null when [source] is not an SVG or has no element named [fragment]. */
    fun still(source: String, fragment: String?): String? =
        runCatching { prepare(source, fragment)?.document?.outerHtml() }.getOrNull()

    internal class Prepared(
        val document: Document,
        /** The style sheet as the station wrote it, before the rules AndroidSVG cannot read were removed. */
        val css: String,
        /** The station's address asks for the picture that does not move. */
        val isStill: Boolean,
    )

    internal fun prepare(source: String, fragment: String?): Prepared? {
        if (source.length > MAX_SOURCE_CHARACTERS) return null
        val document = Jsoup.parse(source, "", Parser.xmlParser())
        document.outputSettings()
            .syntax(Document.OutputSettings.Syntax.xml)
            .escapeMode(Entities.EscapeMode.xhtml)
            .prettyPrint(false)
        val root = document.children().firstOrNull { it.tagName() == "svg" } ?: return null
        // A document type could declare entities; nothing the stations serve has one.
        document.childNodes().filter { it !== root }.forEach { it.remove() }

        var isStill = false
        if (!fragment.isNullOrEmpty()) {
            if (!FRAGMENT.matches(fragment)) return null
            val target = root.getAllElements().firstOrNull { it.attr("id") == fragment } ?: return null
            isStill = fragment == "still" || target.hasClass("still")
            if (target.hasClass("tile")) {
                val keep = (target.parents() + target.getAllElements()).toSet()
                root.getElementsByClass("tile").filter { it !in keep }.forEach { it.remove() }
            }
        }
        root.getElementsByClass("poster").forEach { it.remove() }

        val styles = root.getElementsByTag("style")
        val css = styles.joinToString("\n") { it.styleText() }.replace(COMMENT, "")
        styles.forEach { style ->
            val plain = plainRules(style.styleText().replace(COMMENT, ""))
            if (plain.isEmpty()) style.remove() else style.text(plain)
        }
        pruneDefinitions(root)
        return Prepared(document, css, isStill)
    }

    /** A CDATA section counts as both text and data, so only one of the two is read. */
    private fun Element.styleText(): String = wholeText().ifEmpty { data() }

    /** `selector { body }` pairs at the top level, with braces counted so that at-rules stay whole. */
    fun rules(css: String): List<Pair<String, String>> {
        val rules = mutableListOf<Pair<String, String>>()
        var index = 0
        while (index < css.length) {
            val open = css.indexOf('{', index)
            if (open < 0) break
            var depth = 1
            var end = open + 1
            while (end < css.length && depth > 0) {
                if (css[end] == '{') depth++ else if (css[end] == '}') depth--
                end++
            }
            if (depth != 0) break
            rules += css.substring(index, open).substringAfterLast(';').trim() to css.substring(open + 1, end - 1)
            index = end
        }
        return rules
    }

    fun declarations(text: String): Map<String, String> = text.split(';').mapNotNull { declaration ->
        val colon = declaration.indexOf(':')
        if (colon < 0) null else declaration.substring(0, colon).trim().lowercase() to declaration.substring(colon + 1).trim()
    }.toMap()

    /** Only the rules that paint: tiles, posters, animation and at-rules are either handled above or not drawable. */
    private fun plainRules(css: String): String = rules(css).mapNotNull { (selector, body) ->
        val selectors = selector.split(',').map(String::trim)
        if (selectors.any { !SIMPLE_SELECTOR.matches(it) || it == ".tile" || it == ".poster" }) return@mapNotNull null
        val painted = declarations(body).filterKeys {
            !it.startsWith("animation") && !it.startsWith("transform") && !it.startsWith("--")
        }
        if (painted.isEmpty()) {
            null
        } else {
            selectors.joinToString(",") + painted.entries.joinToString(";", "{", "}") { "${it.key}:${it.value}" }
        }
    }.joinToString("")

    /** A sprite defines every face; only the ones the kept picture points at are worth reading again per frame. */
    private fun pruneDefinitions(root: Element) {
        val definitions = root.getElementsByTag("defs")
        if (definitions.isEmpty()) return
        val byId = mutableMapOf<String, Element>()
        definitions.forEach { defs ->
            defs.getAllElements().forEach { if (it.hasAttr("id")) byId.putIfAbsent(it.attr("id"), it) }
        }
        val wanted = mutableSetOf<String>()
        val pending = ArrayDeque<Element>()
        fun follow(text: String) {
            REFERENCE.findAll(text).forEach { match ->
                val id = match.groupValues[1].ifEmpty { match.groupValues[2] }
                if (wanted.add(id)) byId[id]?.let(pending::addLast)
            }
        }
        fun scan(element: Element) {
            element.attributes().forEach { follow(it.value) }
            if (element.tagName() == "style") follow(element.styleText())
            element.children().forEach { if (it.tagName() != "defs") scan(it) }
        }
        scan(root)
        while (pending.isNotEmpty()) scan(pending.removeFirst())
        definitions.forEach { defs ->
            defs.children()
                .filter { child -> child.getAllElements().none { it.attr("id") in wanted } }
                .forEach { it.remove() }
        }
    }

    private const val MAX_SOURCE_CHARACTERS = 512 * 1024
    private val FRAGMENT = Regex("[A-Za-z0-9_-]{1,64}")
    private val COMMENT = Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL)
    private val SIMPLE_SELECTOR = Regex("[.#]?[A-Za-z_][A-Za-z0-9_-]*")
    private val REFERENCE = Regex("""^#([A-Za-z0-9_.-]+)$|url\(\s*['"]?#([A-Za-z0-9_.-]+)['"]?\s*\)""")
}

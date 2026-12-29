package com.codeframe78.twentyfourseven.player.data

import java.nio.charset.Charset
import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Test

class FormCharsetTest {
    private val latin = Charset.forName("windows-1252")

    private fun charsetOf(html: String): Charset {
        val document = Jsoup.parse(html)
        return formCharset(document.selectFirst("form"), document, responseCharset = null)
    }

    @Test
    fun `a content type meta tag is read however it is written`() {
        for (content in listOf("text/html; CHARSET=ISO-8859-1", "text/html; charset=&quot;ISO-8859-1&quot;")) {
            val html = """<meta http-equiv="Content-Type" content="$content"><form></form>"""

            assertEquals(content, latin, charsetOf(html))
        }
    }

    @Test
    fun `the first accept-charset entry this device knows is used`() {
        for (accepted in listOf(" ISO-8859-1", "unknown, ISO-8859-1")) {
            assertEquals(accepted, latin, charsetOf("""<form accept-charset="$accepted"></form>"""))
        }
    }
}

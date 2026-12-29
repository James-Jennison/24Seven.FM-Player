package com.codeframe78.twentyfourseven.player.data

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI

/** Reads one smiley SVG from a station: HTTPS only, no redirects, no cookies, and a bounded size. */
internal class SmileySvgSource(
    private val connectionFactory: (URI) -> HttpURLConnection = { it.toURL().openConnection() as HttpURLConnection },
) {
    /** [url] carries no fragment. Blocking; call it off the main thread. */
    fun read(url: String): String {
        val uri = URI(url)
        if (uri.scheme != "https" || uri.host.isNullOrEmpty()) throw IOException("Smiley address is not HTTPS")
        val connection = connectionFactory(uri)
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = TIMEOUT_MILLIS
            connection.readTimeout = TIMEOUT_MILLIS
            connection.setRequestProperty("User-Agent", USER_AGENT)
            if (connection.responseCode != HttpURLConnection.HTTP_OK) throw IOException("Smiley picture was unavailable")
            val bytes = ByteArrayOutputStream()
            connection.inputStream.use { input ->
                val buffer = ByteArray(8 * 1024)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    if (bytes.size() + count > MAX_BYTES) throw IOException("Smiley picture was too large")
                    bytes.write(buffer, 0, count)
                }
            }
            return bytes.toString("UTF-8")
        } finally {
            connection.disconnect()
        }
    }

    private companion object {
        const val TIMEOUT_MILLIS = 10_000
        const val MAX_BYTES = 512 * 1024
        const val USER_AGENT = "24Seven.FM-Player/0.1 (Android; official non-commercial client)"
    }
}

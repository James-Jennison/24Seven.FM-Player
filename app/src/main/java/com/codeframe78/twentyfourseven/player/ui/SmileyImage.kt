package com.codeframe78.twentyfourseven.player.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import coil3.compose.AsyncImage
import com.caverock.androidsvg.SVG
import com.codeframe78.twentyfourseven.player.data.SmileyStore
import com.codeframe78.twentyfourseven.player.data.SmileySvgSource

/** Draws one prepared SVG with AndroidSVG, which the platform's image decoders cannot do. */
internal fun renderSmileySvg(svg: String, width: Int, height: Int): ImageBitmap {
    SVG.setInternalEntitiesEnabled(false)
    val document = SVG.getFromString(svg)
    document.setDocumentWidth(width.toFloat())
    document.setDocumentHeight(height.toFloat())
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    document.renderToCanvas(Canvas(bitmap))
    return bitmap.asImageBitmap()
}

internal fun smileyStore(read: (String) -> String): SmileyStore<ImageBitmap> =
    SmileyStore(read = read, render = ::renderSmileySvg, sizeOf = { it.width * it.height * 4 })

private val stationSmileys by lazy { smileyStore(SmileySvgSource()::read) }

/** Null means the app's own shared store; tests provide one that reads bundled files or fails. */
internal val LocalSmileyStore = staticCompositionLocalOf<SmileyStore<ImageBitmap>?> { null }

private const val MAX_SMILEY_PIXELS = 192

internal fun isSvgAddress(url: String): Boolean =
    url.substringBefore('#').substringBefore('?').endsWith(".svg", ignoreCase = true)

/**
 * One station smiley picture. The stations' SVG files go through [SmileyStore]; their GIF, WebP and icon files
 * through Coil. [onError] reports a picture that cannot be shown, so the caller can show the text code instead.
 */
@Composable
internal fun SmileyImage(
    url: String,
    contentDescription: String?,
    onError: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!isSvgAddress(url)) {
        AsyncImage(
            model = url,
            contentDescription = contentDescription,
            contentScale = ContentScale.Fit,
            onError = { onError() },
            modifier = modifier,
        )
        return
    }
    val store = LocalSmileyStore.current ?: stationSmileys
    var size by remember(url) { mutableStateOf(IntSize.Zero) }
    var picture by remember(url) { mutableStateOf<ImageBitmap?>(null) }
    val reportError by rememberUpdatedState(onError)
    LaunchedEffect(url, size, store) {
        if (size == IntSize.Zero) return@LaunchedEffect
        picture = store.cached(url, size.width, size.height) ?: store.still(url, size.width, size.height)
        if (picture == null) reportError()
    }
    val sized = modifier.onSizeChanged {
        val scale = minOf(1f, MAX_SMILEY_PIXELS.toFloat() / maxOf(it.width, it.height, 1))
        size = if (it.width > 0 && it.height > 0) {
            IntSize((it.width * scale).toInt().coerceAtLeast(1), (it.height * scale).toInt().coerceAtLeast(1))
        } else {
            IntSize.Zero
        }
    }
    val shown = picture
    if (shown != null) {
        Image(shown, contentDescription, sized, contentScale = ContentScale.Fit)
    } else {
        val description = contentDescription
        Box(if (description == null) sized else sized.semantics { this.contentDescription = description })
    }
}

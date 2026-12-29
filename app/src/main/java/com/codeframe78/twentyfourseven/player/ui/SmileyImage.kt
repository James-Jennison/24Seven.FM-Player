package com.codeframe78.twentyfourseven.player.ui

import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import coil3.compose.AsyncImage
import com.caverock.androidsvg.SVG
import com.codeframe78.twentyfourseven.player.data.SmileyStore
import com.codeframe78.twentyfourseven.player.data.SmileySvgSource
import kotlin.math.sqrt
import kotlinx.coroutines.delay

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

/**
 * Moving smileys keep many pictures, so each picture's area is limited (40 KB as a bitmap). Wide ones stay at the size
 * they are shown.
 */
internal const val MAX_MOVING_AREA = 10_000

internal fun isSvgAddress(url: String): Boolean =
    url.substringBefore('#').substringBefore('?').endsWith(".svg", ignoreCase = true)

private fun IntSize.within(limit: Int): IntSize {
    val scale = minOf(1f, limit.toFloat() / maxOf(width, height, 1))
    return IntSize((width * scale).toInt().coerceAtLeast(1), (height * scale).toInt().coerceAtLeast(1))
}

internal fun movingSmileySize(size: IntSize): IntSize {
    val scale = minOf(1f, sqrt(MAX_MOVING_AREA.toFloat() / maxOf(1f, size.width.toFloat() * size.height)))
    return IntSize((size.width * scale).toInt().coerceAtLeast(1), (size.height * scale).toInt().coerceAtLeast(1))
}

/**
 * One station smiley picture. The stations' SVG files go through [SmileyStore]; their GIF, WebP and icon files
 * through Coil. [onError] reports a picture that cannot be shown, so the caller can show the text code instead.
 *
 * A moving SVG smiley shows its still picture first and then moves, only while the app is on screen and the system's
 * animations are on.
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
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(url, size, store, lifecycle) {
        if (size == IntSize.Zero) return@LaunchedEffect
        val still = store.cached(url, size.width, size.height) ?: store.still(url, size.width, size.height)
        picture = still
        if (still == null) {
            reportError()
            return@LaunchedEffect
        }
        // Restarted each time the app comes back, which also picks up a changed animation setting.
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val moving = movingSmileySize(size)
            val animation = if (ValueAnimator.areAnimatorsEnabled()) {
                store.animation(url, moving.width, moving.height)
            } else {
                null
            }
            if (animation == null) {
                picture = still
                return@repeatOnLifecycle
            }
            while (true) {
                // One clock for all, so the same smiley moves in step wherever it appears.
                val (frame, remaining) = animation.at(SystemClock.uptimeMillis())
                picture = frame
                delay(remaining)
            }
        }
    }
    val sized = modifier.onSizeChanged {
        size = if (it.width > 0 && it.height > 0) it.within(MAX_SMILEY_PIXELS) else IntSize.Zero
    }
    val shown = picture
    if (shown != null) {
        Image(shown, contentDescription, sized, contentScale = ContentScale.Fit)
    } else {
        val description = contentDescription
        Box(if (description == null) sized else sized.semantics { this.contentDescription = description })
    }
}

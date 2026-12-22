package app.versoreader.shared.covers

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.versoreader.shared.LocalReducedMotion
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.compose.AsyncImagePainter
import coil3.compose.rememberAsyncImagePainter
import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.key.Keyer
import coil3.memory.MemoryCache
import coil3.request.CachePolicy
import coil3.request.Options
import app.versoreader.shared.i18n.tr
import okio.Buffer

/** The shared book cover corners, like a bound jacket. */
internal val CoverShape = RoundedCornerShape(topStart = 4.dp, topEnd = 9.dp, bottomEnd = 9.dp, bottomStart = 4.dp)

/** A cover identified by its core cover key and size. */
private data class CoverKey(val key: String, val small: Boolean)

private class CoverKeyer : Keyer<CoverKey> {
    override fun key(data: CoverKey, options: Options): String = "verso-cover:${data.small}:${data.key}"
}

private class CoverFetcherFactory(private val loader: CoverLoader) : Fetcher.Factory<CoverKey> {
    override fun create(data: CoverKey, options: Options, imageLoader: ImageLoader): Fetcher =
        CoverFetcher(data.key, data.small, loader, options)
}

private class CoverFetcher(
    private val key: String,
    private val small: Boolean,
    private val loader: CoverLoader,
    private val options: Options,
) : Fetcher {
    override suspend fun fetch(): FetchResult? {
        val png = loader.load(key, small) ?: return null
        return SourceFetchResult(
            source = ImageSource(Buffer().apply { write(png) }, options.fileSystem),
            mimeType = "image/png",
            // Coming from the core's cache, not Coil's memory cache, so cold loads fade in.
            dataSource = DataSource.DISK,
        )
    }
}

/**
 * One ImageLoader with the core cover fetcher and a bounded memory cache.
 * Covers already live in the core's cache, so there is no second disk cache.
 * Create once in app scope and shut the old one down when the core reopens.
 */
fun versoImageLoader(context: PlatformContext, loader: CoverLoader): ImageLoader =
    ImageLoader.Builder(context)
        .components {
            add(CoverKeyer())
            add(CoverFetcherFactory(loader))
        }
        .memoryCache {
            MemoryCache.Builder().maxSizePercent(context, COVER_MEMORY_FRACTION).build()
        }
        .diskCachePolicy(CachePolicy.DISABLED)
        .build()

/** Share of the heap covers may hold in memory. */
internal const val COVER_MEMORY_FRACTION = 0.10

/** Duration for a cold cover fading in over its placeholder. */
internal const val COVER_FADE_MS = 150

/** Whether a loaded cover should fade in over its placeholder. */
internal fun shouldFadeCover(dataSource: DataSource, reducedMotion: Boolean): Boolean =
    !reducedMotion && dataSource != DataSource.MEMORY_CACHE

/** The letter drawn when a book has no cover art or its cover can't be read. */
internal fun coverPlaceholderInitial(title: String): String = title.trim().take(1).uppercase().ifEmpty { "?" }

/**
 * A drawn title cover's card and its ink, which draws the letter and the
 * outline around the card. The card is the theme's inverse surface, so it
 * stands out from the group tile a stack or mosaic draws behind it; the
 * outline keeps the cover apart from a reading page the card blends into,
 * when the app's mode and the reading theme differ.
 */
internal fun titleCoverColors(colors: ColorScheme): Pair<Color, Color> =
    colors.inverseSurface to colors.inverseOnSurface

/** A book cover, or the shared placeholder when the art is absent or broken. */
@Composable
fun BookCover(
    coverKey: String?,
    title: String,
    imageLoader: ImageLoader,
    modifier: Modifier = Modifier,
    small: Boolean = false,
    elevation: Dp = 2.dp,
) {
    Box(
        modifier = modifier
            .shadow(elevation, CoverShape)
            .clip(CoverShape)
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        if (coverKey.isNullOrBlank()) {
            CoverPlaceholder(title)
        } else {
            CoverArtwork(coverKey, title, imageLoader, small)
        }
    }
}

@Composable
private fun CoverArtwork(coverKey: String, title: String, imageLoader: ImageLoader, small: Boolean) {
    val reducedMotion = LocalReducedMotion.current
    val painter = rememberAsyncImagePainter(
        model = CoverKey(coverKey, small),
        imageLoader = imageLoader,
        contentScale = ContentScale.Crop,
    )
    val state by painter.state.collectAsState()
    val success = state as? AsyncImagePainter.State.Success
    val fade = remember(coverKey, small) { Animatable(0f) }
    var settled by remember(coverKey, small) { mutableStateOf(false) }
    LaunchedEffect(coverKey, small, success, reducedMotion) {
        if (success == null) {
            settled = false
            fade.snapTo(0f)
        } else if (!shouldFadeCover(success.result.dataSource, reducedMotion) || settled) {
            fade.snapTo(1f)
            settled = true
        } else {
            fade.snapTo(0f)
            fade.animateTo(1f, tween(COVER_FADE_MS))
            settled = true
        }
    }
    if (success == null) {
        CoverPlaceholder(title)
    } else {
        val animate = shouldFadeCover(success.result.dataSource, reducedMotion) && !settled
        if (animate) {
            CoverPlaceholder(title, accessible = false)
        }
        Image(
            painter = painter,
            contentDescription = tr("book-cover", mapOf("title" to title)),
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().graphicsLayer {
                alpha = if (animate) fade.value else 1f
            },
        )
    }
}

@Composable
private fun CoverPlaceholder(title: String, accessible: Boolean = true) {
    val description = tr("book-cover", mapOf("title" to title))
    val (card, ink) = titleCoverColors(MaterialTheme.colorScheme)
    Box(
        Modifier.fillMaxSize().background(card)
            .border(1.dp, ink, CoverShape)
            .then(
                if (accessible) {
                    Modifier.semantics { contentDescription = description }
                } else {
                    Modifier.clearAndSetSemantics {}
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = coverPlaceholderInitial(title),
            style = MaterialTheme.typography.headlineMedium,
            color = ink,
        )
    }
}

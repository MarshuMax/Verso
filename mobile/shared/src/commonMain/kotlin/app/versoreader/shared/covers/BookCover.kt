package app.versoreader.shared.covers

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.key.Keyer
import coil3.request.Options
import app.versoreader.shared.i18n.tr
import okio.Buffer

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
            dataSource = DataSource.MEMORY,
        )
    }
}

/** An ImageLoader with the cover fetcher registered; one per app UI. */
@Composable
fun rememberVersoImageLoader(loader: CoverLoader): ImageLoader {
    val context = LocalPlatformContext.current
    return remember(context, loader) {
        ImageLoader.Builder(context)
            .components {
                add(CoverKeyer())
                add(CoverFetcherFactory(loader))
            }
            .build()
    }
}

/** A book cover, or a placeholder with the title's initial when absent. */
@Composable
fun BookCover(
    coverKey: String?,
    title: String,
    imageLoader: ImageLoader,
    modifier: Modifier = Modifier,
    small: Boolean = false,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        if (coverKey != null) {
            AsyncImage(
                model = CoverKey(coverKey, small),
                contentDescription = tr("book-cover", mapOf("title" to title)),
                imageLoader = imageLoader,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text(
                text = title.ifBlank { "?" }.take(1).uppercase(),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

package app.versoreader.shared.reader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import app.versoreader.shared.core.LookupBlock
import app.versoreader.shared.core.LookupBlockKind
import app.versoreader.shared.core.LookupDictionary
import app.versoreader.shared.core.LookupError
import app.versoreader.shared.core.LookupResult
import app.versoreader.shared.core.LookupState
import app.versoreader.shared.i18n.isolateBidi
import app.versoreader.shared.i18n.tr
import app.versoreader.shared.ui.VersoIcons

/**
 * The lookup card over the page: the text asked, the latest result for it (null
 * while the request is going out), and the page pixel row the selection was on
 * so the card sits on the other half of the page.
 */
data class ReaderLookupUi(
    val query: String,
    val result: LookupResult?,
    val anchorY: Int,
    /** Opened for the selected text, so Highlight and Note act on that selection. */
    val fromSelection: Boolean = false,
)

/** A dictionary lookup card over its page, scrollable when the definition is long. */
@Composable
internal fun ReaderLookupCard(
    lookup: ReaderLookupUi,
    viewport: ReaderViewport,
    canSave: Boolean,
    onShowDictionary: (String) -> Unit,
    onLookup: (String) -> Unit,
    onHighlight: () -> Unit,
    onNote: () -> Unit,
    onOpenDictionaries: () -> Unit,
    onClose: () -> Unit,
) {
    val density = LocalDensity.current
    val pageHeight = viewport.screen.height.toFloat().coerceAtLeast(1f)
    val cardAtBottom = lookup.anchorY.toFloat() < pageHeight / 2f
    val maxHeight = with(density) { (pageHeight * 0.6f).toDp() }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(
                start = with(density) { viewport.startInset(LocalLayoutDirection.current).toDp() } + 10.dp,
                top = with(density) { viewport.top.toDp() } + 8.dp,
                end = with(density) { viewport.endInset(LocalLayoutDirection.current).toDp() } + 10.dp,
                bottom = with(density) { viewport.bottom.toDp() } + 8.dp,
            ),
    ) {
        Surface(
            modifier = Modifier
                .align(if (cardAtBottom) Alignment.BottomCenter else Alignment.TopCenter)
                .fillMaxWidth()
                .heightIn(max = maxHeight)
                .blockPointerInput(),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 3.dp,
            shadowElevation = 8.dp,
        ) {
            Column(modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = lookup.result?.query?.ifEmpty { null } ?: lookup.query,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = onClose) {
                        Icon(VersoIcons.Close, contentDescription = tr("common-close"))
                    }
                }
                val result = lookup.result
                val matches = result?.matches.orEmpty()
                if (matches.size > 1) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(end = 8.dp, bottom = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        val shownId = result?.dictionary?.id
                        matches.forEach { match ->
                            FilterChip(
                                selected = match.dictionaryId == shownId,
                                onClick = { onShowDictionary(match.dictionaryId) },
                                label = { Text(match.dictionaryName, maxLines = 1) },
                            )
                        }
                    }
                }
                // Lazy, so a definition of thousands of blocks only composes what is on screen.
                LazyColumn(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .padding(end = 8.dp),
                ) {
                    lookupItems(lookup, onLookup, onOpenDictionaries)
                }
                if (lookup.fromSelection) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = onHighlight, enabled = canSave) {
                            Text(tr("reader-selection-highlight"))
                        }
                        TextButton(onClick = onNote, enabled = canSave) { Text(tr("reader-selection-note")) }
                    }
                }
            }
        }
    }
}

private fun LazyListScope.lookupItems(
    lookup: ReaderLookupUi,
    onLookup: (String) -> Unit,
    onOpenDictionaries: () -> Unit,
) {
    val result = lookup.result
    if (result == null) {
        item { LookupProgress(tr("lookup-searching")) }
        return
    }
    when (result.state) {
        LookupState.Found -> result.dictionary?.let { lookupDefinitionItems(it, onLookup) }
        LookupState.Searching -> item { LookupProgress(tr("lookup-searching")) }
        LookupState.Indexing -> item {
            LookupProgress(
                result.preparing?.let { tr("lookup-preparing", mapOf("name" to isolateBidi(it.dictionaryName))) }
                    ?: tr("lookup-searching"),
            )
        }
        LookupState.NotFound -> item {
            LookupMessage(tr("lookup-not-found", mapOf("query" to isolateBidi(result.query))))
        }
        LookupState.NoDictionaries -> item {
            LookupMessageWithDictionaries(tr("lookup-missing"), tr("lookup-download-dictionary"), onOpenDictionaries)
        }
        LookupState.Disabled -> item {
            LookupMessageWithDictionaries(tr("lookup-disabled"), tr("lookup-manage-dictionaries"), onOpenDictionaries)
        }
        LookupState.Error -> item {
            LookupMessage(
                when (result.error) {
                    is LookupError.QueryTooLong -> tr("lookup-error-too-long")
                    else -> tr("lookup-error-read")
                },
            )
        }
    }
}

@Composable
private fun LookupProgress(text: String) {
    Row(
        modifier = Modifier.padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A message that points at the Dictionaries screen, with a button that opens it. */
@Composable
private fun LookupMessageWithDictionaries(text: String, buttonLabel: String, onOpenDictionaries: () -> Unit) {
    Column {
        LookupMessage(text)
        TextButton(onClick = onOpenDictionaries) { Text(buttonLabel) }
    }
}

@Composable
private fun LookupMessage(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = 8.dp),
    )
}

/** One lazy item per block, so only the blocks on screen are composed. */
private fun LazyListScope.lookupDefinitionItems(dictionary: LookupDictionary, onLookup: (String) -> Unit) {
    val forms = dictionary.baseForms
    if (forms != null) {
        item {
            val id = if (forms.parts) "lookup-parts-of" else "lookup-base-form-of"
            Text(
                text = tr(id, mapOf("query" to isolateBidi(forms.query))),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 4.dp),
            )
        }
    }
    dictionary.entries.forEachIndexed { index, entry ->
        if (index > 0) item { HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp)) }
        if (entry.headword.isNotBlank()) {
            item {
                Text(
                    text = entry.headword,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }
        }
        items(entry.blocks) { block -> LookupBlockView(block, onLookup) }
    }
    item {
        Text(
            text = dictionary.name,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 10.dp),
        )
    }
}

@Composable
private fun LookupBlockView(block: LookupBlock, onLookup: (String) -> Unit) {
    val indent = (block.depth.coerceIn(0, 6) * 12).dp
    when (block.kind) {
        LookupBlockKind.Gap -> Spacer(Modifier.height(8.dp))
        LookupBlockKind.Rule -> HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
        LookupBlockKind.NoticeNoText -> LookupMessage(tr("lookup-entry-no-text"))
        LookupBlockKind.NoticeOmitted -> LookupMessage(tr("lookup-entries-omitted"))
        LookupBlockKind.Heading, LookupBlockKind.Text -> {
            val muted = MaterialTheme.colorScheme.onSurfaceVariant
            val link = MaterialTheme.colorScheme.primary
            val heading = block.kind == LookupBlockKind.Heading
            val text = remember(block, muted, link) { styledBlock(block, muted, link, onLookup) }
            Text(
                text = text,
                style = if (heading) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(start = indent, bottom = 4.dp),
            )
        }
    }
}

/** The block's text with its spans; a link span looks its own text up. */
private fun styledBlock(
    block: LookupBlock,
    muted: androidx.compose.ui.graphics.Color,
    link: androidx.compose.ui.graphics.Color,
    onLookup: (String) -> Unit,
): AnnotatedString = buildAnnotatedString {
    val text = block.text
    val spans = block.spans
        .filter { it.start in 0 until it.end && it.end <= text.length }
        .sortedBy { it.start }
    var at = 0
    for (span in spans) {
        if (span.start < at) continue
        append(text.substring(at, span.start))
        val style = SpanStyle(
            fontWeight = if (span.bold) FontWeight.Bold else null,
            fontStyle = if (span.italic) FontStyle.Italic else null,
            color = if (span.muted) muted else androidx.compose.ui.graphics.Color.Unspecified,
            fontFamily = if (span.phonetic) FontFamily.SansSerif else null,
        )
        val piece = text.substring(span.start, span.end)
        if (span.link) {
            val action = LinkAnnotation.Clickable(
                tag = piece,
                styles = TextLinkStyles(style = style.merge(SpanStyle(color = link, textDecoration = TextDecoration.Underline))),
            ) { onLookup(piece) }
            withLink(action) { append(piece) }
        } else {
            pushStyle(style)
            append(piece)
            pop()
        }
        at = span.end
    }
    append(text.substring(at))
}

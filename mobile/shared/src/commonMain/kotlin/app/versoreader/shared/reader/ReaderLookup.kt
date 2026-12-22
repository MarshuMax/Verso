package app.versoreader.shared.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.versoreader.shared.core.DefinitionPosition
import app.versoreader.shared.core.HighlightColor
import app.versoreader.shared.core.LookupBlock
import app.versoreader.shared.core.LookupBlockKind
import app.versoreader.shared.core.LookupDictionary
import app.versoreader.shared.core.LookupError
import app.versoreader.shared.core.LookupResult
import app.versoreader.shared.core.LookupState
import app.versoreader.shared.design.highlightSwatch
import app.versoreader.shared.design.readingFont
import app.versoreader.shared.i18n.isolateBidi
import app.versoreader.shared.i18n.tr
import app.versoreader.shared.design.VersoIcons as DesignIcons
import app.versoreader.shared.ui.VersoIcons

/** One entry of the card's history: the text looked up, the dictionary picked for it and its answer. */
data class LookupVisit(
    val query: String,
    /** The dictionary the user picked; null shows the first that has the word. */
    val dictionaryId: String? = null,
    /** The latest answer; null while the first one is on its way. */
    val result: LookupResult? = null,
) {
    /**
     * Whether [next] replaces the answer. A definition shown before stays until
     * the new answer is complete, and a picked dictionary that has the word is
     * waited for instead of showing the first dictionary's entry again.
     */
    fun accepts(next: LookupResult): Boolean {
        if (result?.state == LookupState.Found && !next.complete) return false
        val picked = dictionaryId ?: return true
        return next.state != LookupState.Found || next.dictionary?.id == picked ||
            next.matches.none { it.dictionaryId == picked }
    }
}

/**
 * The definition card over the page. [visits] starts with the held word;
 * following an entry or typing another word adds to it and never changes the
 * selection, which Highlight and Note act on.
 */
data class ReaderLookupUi(
    val visits: List<LookupVisit>,
    /** The word is being typed over on the card. */
    val editing: Boolean = false,
    /** The full entry is open over the card. */
    val details: Boolean = false,
    /** The group chosen for this book; null while its language decides. */
    val groupId: String? = null,
    /** The language to translate this selection from, when chosen by hand. */
    val translationSource: String? = null,
    /** The text selected when the card opened, kept because a new layout drops the selection. */
    val selectedText: String = visits.first().query,
) {
    val current: LookupVisit get() = visits.last()

    /**
     * What the card opened on: the held word, or once the answer is in, the text
     * that matched around it (*gave up* for a held *gave*).
     */
    val opening: String get() = visits.first().let { matchedQuery(it.query, it.result) }

    /**
     * The text shown now, which every tool on the card starts from: [opening]
     * on the first visit, later what was typed or followed. A lookup is still
     * asked with the visit's own query.
     */
    val query: String get() = if (visits.size == 1) opening else current.query
    val result: LookupResult? get() = current.result

    /** Whether the card moved on from what it opened on. */
    val changed: Boolean get() = visits.size > 1 && current.query != opening

    /** With [text] looked up next; blank text and the word already shown only close the field. */
    fun visit(text: String): ReaderLookupUi {
        val next = lookupQuery(text)
        if (next.isEmpty() || next.equals(query, ignoreCase = true)) return copy(editing = false)
        val kept = if (visits.size < MAX_LOOKUP_VISITS) visits else visits.take(1) + visits.drop(2)
        return copy(visits = kept + LookupVisit(next), editing = false)
    }

    fun restored(): ReaderLookupUi = copy(visits = visits.take(1), editing = false)

    /** One Back: out of the field, to the entry before, out of the details; null closes the card. */
    fun back(): ReaderLookupUi? = when {
        editing -> copy(editing = false)
        visits.size > 1 -> copy(visits = visits.dropLast(1))
        details -> copy(details = false)
        else -> null
    }

    fun updateCurrent(change: (LookupVisit) -> LookupVisit): ReaderLookupUi =
        copy(visits = visits.dropLast(1) + change(current))
}

/** Each visit keeps its definition, so the history is bounded; the selected text always stays. */
internal const val MAX_LOOKUP_VISITS = 30

internal fun lookupQuery(text: String): String =
    text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")

/** The text the shown dictionary matched, which can be a phrase around [query]; [query] until then. */
private fun matchedQuery(query: String, result: LookupResult?): String {
    val shown = result?.dictionary?.id ?: return query
    return result.matches.firstOrNull { it.dictionaryId == shown }?.query?.ifBlank { null } ?: query
}

/** The entry's headword, and the text looked up when it is another form: "go" for "went". */
internal fun lookupTitle(query: String, result: LookupResult?): Pair<String, String?> {
    val dictionary = result?.dictionary ?: return query to null
    val asked = matchedQuery(query, result)
    val word = dictionary.entries.firstOrNull()?.headword.orEmpty()
    if (word.isBlank() || dictionary.baseForms?.parts == true) return asked to null
    return word to asked.takeUnless { it.equals(word, ignoreCase = true) }
}

/** The page edge the card sits at, and the most height it takes there. */
internal data class LookupPlace(val above: Boolean, val maxHeight: Int)

/**
 * Places the card in a page [height] tall whose selection covers [top] to
 * [bottom]. A chosen side with less room than [minHeight], which a card needs
 * to be of use, gives way to the roomier one, so the card covers the selection
 * only when neither side has that much.
 */
internal fun lookupPlace(
    position: DefinitionPosition,
    top: Int,
    bottom: Int,
    height: Int,
    minHeight: Int,
): LookupPlace {
    val below = height - bottom
    val above = when (position) {
        DefinitionPosition.Above if top >= minHeight -> true
        DefinitionPosition.Below if below >= minHeight -> false
        else -> top > below
    }
    val room = if (above) top else below
    return LookupPlace(above, room.coerceAtMost(height * 3 / 5).coerceAtLeast(minHeight).coerceAtMost(height))
}

/** The tools the card offers for its word. */
internal enum class LookupTool(val label: String) {
    Dictionary("lookup-title"),
    Wikipedia("wikipedia-title"),
    Translate("translate-title"),
}

/** What the card, its details and its online tools ask of the reader. */
class LookupActions(
    val onDictionary: (String) -> Unit,
    val onLookup: (String) -> Unit,
    val onEdit: () -> Unit,
    val onRestore: () -> Unit,
    val onBack: () -> Unit,
    val onDetails: (Boolean) -> Unit,
    val onGroup: (String?) -> Unit,
    val onOpenDictionaries: () -> Unit,
    val onClose: () -> Unit,
    val onWikipedia: () -> Unit,
    val wikipedia: WikipediaActions,
    val onTranslate: () -> Unit,
    val translation: TranslationActions,
)

/** The definition beside the selection, with the actions on the selected text under it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReaderLookupCard(
    lookup: ReaderLookupUi,
    annotations: ReaderAnnotationUi,
    viewport: ReaderViewport,
    position: DefinitionPosition,
    large: Boolean,
    highlightColor: HighlightColor,
    lookupActions: LookupActions,
    actions: ReaderActions,
    /** The tool in use; the card under another one shows the definition. */
    tool: LookupTool = LookupTool.Dictionary,
) {
    val density = LocalDensity.current
    val height = viewport.top + viewport.screen.height + viewport.bottom
    val canSave = annotations.selection?.canSave == true
    // A new layout drops the selection; the card stays where it was.
    var span by remember { mutableStateOf(viewport.top to viewport.top) }
    annotations.selection?.rects?.takeIf { it.isNotEmpty() }?.let { rects ->
        span = viewport.top + rects.minOf { it.y } to viewport.top + rects.maxOf { it.y + it.height }
    }
    val place = with(density) {
        // The handles' lines and dots reach past the text.
        val handles = (HANDLE_GAP + HANDLE_DOT_RADIUS * 2).roundToPx()
        val least = (300 * density.fontScale.coerceIn(1f, 1.5f)).dp.roundToPx()
        lookupPlace(position, span.first - handles, span.second + handles, height, least)
    }
    val pane = tr("lookup-title")
    Box(Modifier.fillMaxSize().imePadding()) {
        Surface(
            modifier = Modifier
                .align(if (place.above) Alignment.TopCenter else Alignment.BottomCenter)
                .widthIn(max = 640.dp)
                .fillMaxWidth()
                .heightIn(max = with(density) { place.maxHeight.toDp() })
                .semantics { paneTitle = pane }
                .blockPointerInput(),
            shape = if (place.above) {
                RoundedCornerShape(bottomStart = 22.dp, bottomEnd = 22.dp)
            } else {
                RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)
            },
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 12.dp,
        ) {
            val direction = LocalLayoutDirection.current
            Column(
                Modifier.padding(
                    start = with(density) { viewport.startInset(direction).toDp() } + 16.dp,
                    end = with(density) { viewport.endInset(direction).toDp() } + 16.dp,
                    top = (if (place.above) with(density) { viewport.top.toDp() } else 0.dp) + 8.dp,
                    bottom = (if (place.above) 0.dp else with(density) { viewport.bottom.toDp() }) + 6.dp,
                ),
            ) {
                LookupTools(tool, lookupActions)
                if (lookup.editing) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        LookupField(lookup.query, lookupActions.onLookup, Modifier.weight(1f), focused = true)
                        IconButton(onClick = lookupActions.onBack) {
                            Icon(VersoIcons.Close, contentDescription = tr("common-cancel"))
                        }
                    }
                } else {
                    LookupHeader(lookup, lookupActions)
                }
                val bodyStyle = definitionStyle(MaterialTheme.typography.bodyMedium, large)
                LazyColumn(
                    state = lookupListState(lookup),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .padding(vertical = 4.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                ) {
                    lookupItems(lookup, bodyStyle, lookupActions.onLookup, lookupActions.onOpenDictionaries)
                }
                HorizontalDivider(Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    // Sharing the width would cut large text off, so there each takes its own.
                    val share = if (density.fontScale > 1.3f) Modifier else Modifier.weight(1f)
                    LookupAction(
                        label = tr("reader-selection-highlight"),
                        enabled = canSave,
                        onClick = actions.onLookupHighlight,
                        onLongClick = actions.onSelectionHighlightHold,
                        onLongClickLabel = tr("reader-selection-highlight-hold"),
                        modifier = share,
                        filled = true,
                    ) {
                        Box(Modifier.size(16.dp).background(highlightSwatch(highlightColor), CircleShape))
                    }
                    LookupAction(
                        label = tr("reader-selection-note"),
                        enabled = canSave,
                        onClick = actions.onLookupNote,
                        modifier = share,
                        filled = true,
                    ) {
                        Icon(DesignIcons.Pencil, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = actions.onSelectionAdjustMenu, enabled = annotations.selection != null) {
                        Icon(DesignIcons.More, contentDescription = tr("reader-selection-adjust"))
                    }
                }
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround) {
                    LookupAction(tr("reader-action-copy"), actions.onSelectionCopy)
                    LookupAction(tr("reader-selection-search"), actions.onSelectionSearch)
                    LookupAction(tr("reader-action-share"), actions.onSelectionShare)
                }
            }
        }
    }
}

/** The word, which opens for typing, the way back to the selected text, and the full entry. */
@Composable
private fun LookupHeader(lookup: ReaderLookupUi, actions: LookupActions) {
    val (word, asked) = lookupTitle(lookup.query, lookup.result)
    val label = tr("lookup-edit", mapOf("query" to isolateBidi(lookup.query)))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Row(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClickLabel = label, role = Role.Button, onClick = actions.onEdit),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = if (asked == null) word else isolateBidi(word) + " · " + isolateBidi(asked),
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontFamily = readingFont(),
                        fontWeight = FontWeight.SemiBold,
                        // Tracking breaks up joined scripts such as Arabic.
                        letterSpacing = 0.sp,
                        textDirection = TextDirection.Content,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Icon(
                    DesignIcons.Pencil,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp),
                )
            }
            if (lookup.changed) {
                IconButton(onClick = actions.onRestore) {
                    Icon(
                        DesignIcons.Undo,
                        contentDescription = tr("lookup-restore"),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
        val matches = lookup.result?.matches?.size ?: 0
        TextButton(onClick = { actions.onDetails(true) }) {
            Text(if (matches > 1) tr("lookup-details-count", matches.toLong()) else tr("lookup-details"))
        }
    }
}

/** The tool chips and the card's close button. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LookupTools(selected: LookupTool, actions: LookupActions) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        // Large text wraps onto a second line instead of being cut off.
        FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            val share = if (LocalDensity.current.fontScale > 1.3f) Modifier else Modifier.weight(1f)
            LookupTool.entries.forEach { tool ->
                val chosen = tool == selected
                LookupAction(
                    label = tr(tool.label),
                    onClick = {
                        when (tool) {
                            LookupTool.Dictionary -> Unit
                            LookupTool.Wikipedia -> actions.onWikipedia()
                            LookupTool.Translate -> actions.onTranslate()
                        }
                    },
                    modifier = share.semantics { this.selected = chosen },
                    filled = chosen,
                    color = MaterialTheme.colorScheme.run { if (chosen) primary else onSurface },
                )
            }
        }
        IconButton(onClick = actions.onClose) {
            Icon(VersoIcons.Close, contentDescription = tr("common-close"))
        }
    }
}

/** Typing another word to look up; the text selected on the page doesn't change. */
@Composable
internal fun LookupField(
    query: String,
    onLookup: (String) -> Unit,
    modifier: Modifier = Modifier,
    focused: Boolean = false,
    label: String = tr("lookup-search"),
) {
    var text by rememberSaveable(query, stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(query, TextRange(if (focused) 0 else query.length, query.length)))
    }
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    // The keyboard would cover the answer.
    val submit = {
        focusManager.clearFocus()
        onLookup(text.text)
    }
    OutlinedTextField(
        value = text,
        onValueChange = { text = it },
        modifier = modifier.focusRequester(focus).semantics { contentDescription = label },
        singleLine = true,
        shape = MaterialTheme.shapes.medium,
        textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { submit() }),
        trailingIcon = {
            IconButton(onClick = submit, enabled = text.text.isNotBlank()) {
                Icon(VersoIcons.Search, contentDescription = label)
            }
        },
    )
    if (focused) LaunchedEffect(focus) { focus.requestFocus() }
}

/** One action on the selected text; holding it does [onLongClick] when there is one. */
@Composable
private fun LookupAction(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    filled: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    onLongClickLabel: String? = null,
    color: Color = MaterialTheme.colorScheme.primary,
    icon: (@Composable () -> Unit)? = null,
) {
    val accent = color
    Row(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(if (filled) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
            .combinedClickable(
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
                onLongClick = onLongClick,
                onLongClickLabel = onLongClickLabel,
            )
            .alpha(if (enabled) 1f else 0.38f)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally),
    ) {
        if (icon != null) CompositionLocalProvider(LocalContentColor provides accent, content = icon)
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = accent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** A fresh scroll position for each entry shown. */
@Composable
internal fun lookupListState(lookup: ReaderLookupUi): LazyListState =
    remember(lookup.visits.size, lookup.current.query, lookup.result?.dictionary?.id) { LazyListState() }

/** Definitions follow their own text's direction, whatever the interface's is. */
internal fun definitionStyle(base: TextStyle, large: Boolean): TextStyle = base.copy(
    fontSize = if (large) base.fontSize * LARGE_DEFINITION else base.fontSize,
    lineHeight = if (large) base.lineHeight * LARGE_DEFINITION else base.lineHeight,
    letterSpacing = 0.sp,
    textDirection = TextDirection.Content,
)

private const val LARGE_DEFINITION = 1.33f

/** The answer for the entry shown, or what stands in the way of one. */
internal fun LazyListScope.lookupItems(
    lookup: ReaderLookupUi,
    style: TextStyle,
    onLookup: (String) -> Unit,
    onOpenDictionaries: (() -> Unit)?,
) {
    val result = lookup.result
    if (result == null) {
        item { LookupProgress(tr("lookup-searching")) }
        return
    }
    when (result.state) {
        LookupState.Found -> result.dictionary?.let {
            lookupDefinitionItems(it, lookupTitle(lookup.query, result).first, style, onLookup)
        }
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
private fun LookupMessageWithDictionaries(text: String, buttonLabel: String, onOpenDictionaries: (() -> Unit)?) {
    Column {
        LookupMessage(text)
        if (onOpenDictionaries != null) TextButton(onClick = onOpenDictionaries) { Text(buttonLabel) }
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
private fun LazyListScope.lookupDefinitionItems(
    dictionary: LookupDictionary,
    title: String,
    style: TextStyle,
    onLookup: (String) -> Unit,
) {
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
        // The title already names the first entry.
        if (entry.headword.isNotBlank() && (index > 0 || entry.headword != title)) {
            item {
                Text(
                    text = entry.headword,
                    style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Content),
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }
        }
        items(entry.blocks) { block -> LookupBlockView(block, style, onLookup) }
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
private fun LookupBlockView(block: LookupBlock, style: TextStyle, onLookup: (String) -> Unit) {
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
                style = if (heading) style.copy(fontWeight = FontWeight.Bold) else style,
                modifier = Modifier.fillMaxWidth().padding(start = indent, bottom = 4.dp),
            )
        }
    }
}

/** The block's text with its spans; a link span looks its own text up. */
private fun styledBlock(
    block: LookupBlock,
    muted: Color,
    link: Color,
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
            color = if (span.muted) muted else Color.Unspecified,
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

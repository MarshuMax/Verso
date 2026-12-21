package app.versoreader.shared.reader

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.versoreader.shared.design.VersoFilterChip
import app.versoreader.shared.design.VersoIcons
import app.versoreader.shared.design.VersoRow
import app.versoreader.shared.design.VersoSheet
import app.versoreader.shared.design.readingFont
import app.versoreader.shared.dictionaries.BookGroupDialog
import app.versoreader.shared.dictionaries.BookGroupOption
import app.versoreader.shared.i18n.isolateBidi
import app.versoreader.shared.i18n.tr

/**
 * The full entry over the card: another word to look up, the book's group,
 * every dictionary that has the word, and the way to manage them.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun ReaderLookupSheet(lookup: ReaderLookupUi, large: Boolean, actions: LookupActions) {
    var choosingGroup by rememberSaveable { mutableStateOf(false) }
    val result = lookup.result
    val sets = result?.sets.orEmpty()
    VersoSheet(
        title = tr("lookup-title"),
        closeLabel = tr("common-close"),
        onDismiss = { actions.onDetails(false) },
        scrolls = false,
    ) {
        // The sheet has its own window, so its Back goes through the entries first.
        BackHandler(enabled = lookup.visits.size > 1, onBack = actions.onBack)
        val (word, asked) = lookupTitle(lookup.query, result)
        val style = definitionStyle(
            MaterialTheme.typography.bodyLarge.copy(
                fontFamily = readingFont(),
                fontWeight = FontWeight.Normal,
                fontSize = 17.sp,
                lineHeight = 27.sp,
            ),
            large,
        )
        LazyColumn(state = lookupListState(lookup), modifier = Modifier.fillMaxWidth().imePadding()) {
            item(key = "field") { LookupField(lookup.query, actions.onLookup, Modifier.fillMaxWidth()) }
            // With only the main list there is nothing to choose.
            if (sets.size > 1) {
                item(key = "group") {
                    VersoRow(
                        title = tr("dictionaries-book-group"),
                        hint = sets.firstOrNull { it.id == lookup.groupId }?.name
                            ?: tr("dictionaries-book-group-auto"),
                    ) { choosingGroup = true }
                }
            }
            if (lookup.visits.size > 1) {
                item(key = "previous") {
                    TextButton(onClick = actions.onBack) {
                        Icon(VersoIcons.Back, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(tr("lookup-previous"), Modifier.padding(start = 8.dp))
                    }
                }
            }
            item(key = "word") {
                Text(
                    text = if (asked == null) word else isolateBidi(word) + " · " + isolateBidi(asked),
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontFamily = readingFont(),
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.sp,
                        textDirection = TextDirection.Content,
                    ),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp).semantics { heading() },
                )
            }
            val matches = result?.matches.orEmpty()
            if (matches.size > 1) {
                item(key = "matches") {
                    val shown = result?.dictionary?.id ?: lookup.current.dictionaryId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(bottom = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        matches.forEach { match ->
                            val selected = match.dictionaryId == shown
                            val reveal = remember { BringIntoViewRequester() }
                            LaunchedEffect(selected) { if (selected) reveal.bringIntoView() }
                            VersoFilterChip(
                                label = match.dictionaryName,
                                selected = selected,
                                modifier = Modifier.bringIntoViewRequester(reveal),
                            ) { actions.onDictionary(match.dictionaryId) }
                        }
                    }
                }
            }
            // The row below already opens the dictionaries.
            lookupItems(lookup, style, actions.onLookup, onOpenDictionaries = null)
            item(key = "manage") {
                VersoRow(
                    title = tr("lookup-manage-dictionaries"),
                    icon = VersoIcons.Settings,
                    onClick = actions.onOpenDictionaries,
                )
            }
        }
    }
    if (choosingGroup) {
        BookGroupDialog(
            groups = sets.map { BookGroupOption(it.id, it.name) },
            chosen = lookup.groupId,
            onChoose = {
                choosingGroup = false
                actions.onGroup(it)
            },
            onDismiss = { choosingGroup = false },
        )
    }
}

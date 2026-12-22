package app.versoreader.shared.dictionaries

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.versoreader.shared.design.Layout
import app.versoreader.shared.design.VersoConfirmation
import app.versoreader.shared.design.VersoIcons
import app.versoreader.shared.design.VersoRow
import app.versoreader.shared.design.VersoScreenHeader
import app.versoreader.shared.design.VersoSection
import app.versoreader.shared.i18n.LocalStrings
import app.versoreader.shared.i18n.isolateBidi
import app.versoreader.shared.i18n.tr

/** The snackbar shared by both Dictionaries screens; the management page adds Undo. */
@Composable
internal fun rememberDictionariesSnackbar(
    state: DictionariesUiState,
    actions: DictionariesActions,
): SnackbarHostState {
    val strings = LocalStrings.current
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(state.notice) {
        val notice = state.notice ?: return@LaunchedEffect
        val spec = manageErrorSpec(notice)
        snackbar.showSnackbar(strings.fmt(spec.id, spec.args))
        actions.onNoticeShown()
    }
    return snackbar
}

/**
 * One group's editor, pushed over the management list: its dictionaries in
 * order, whether it follows the main list, and renaming or deleting it.
 */
@Composable
fun DictionaryGroupScreen(state: DictionariesUiState, actions: DictionariesActions) {
    val group = state.groups.firstOrNull { it.id == state.editingGroupId } ?: return
    val snackbar = rememberDictionariesSnackbar(state, actions)
    var renaming by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding).statusBarsPadding()) {
            val gutter = Layout.gutter(maxWidth)
            Column(Modifier.fillMaxSize()) {
                VersoScreenHeader(
                    title = group.name,
                    backLabel = tr("library-back"),
                    onBack = actions.onCloseGroup,
                    titleStyle = MaterialTheme.typography.headlineSmall,
                )
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentPadding = PaddingValues(start = gutter, end = gutter, bottom = 24.dp),
                ) {
                    item(key = "note") { Note(tr("dictionaries-group-note")) }
                    item(key = "rename") {
                        VersoRow(
                            title = tr("dictionaries-group-rename"),
                            icon = VersoIcons.Pencil,
                            showArrow = false,
                        ) { renaming = true }
                    }
                    item(key = "dictionaries-header") { VersoSection(tr("dictionaries-title")) }
                    item(key = "dictionaries") {
                        GroupDictionaryList(group, state.installed, actions)
                    }
                    item(key = "order-note") {
                        Note(
                            tr(
                                if (group.customOrder) "dictionaries-group-own-order"
                                else "dictionaries-group-main-order",
                            ),
                        )
                    }
                    if (group.customOrder) {
                        item(key = "reset") {
                            VersoRow(
                                title = tr("dictionaries-group-reset"),
                                icon = VersoIcons.Undo,
                                showArrow = false,
                            ) { actions.onResetGroupOrder(group.id) }
                        }
                    }
                    if (group.id != MAIN_DICTIONARY_SET) {
                        item(key = "delete") {
                            VersoRow(
                                title = tr("dictionaries-group-delete"),
                                icon = VersoIcons.Trash,
                                showArrow = false,
                            ) { deleting = true }
                        }
                    }
                }
            }
        }
    }
    if (renaming) {
        GroupNameSheet(
            title = tr("dictionaries-group-rename"),
            placeholder = tr("dictionaries-group-name"),
            confirmLabel = tr("dictionaries-group-rename-save"),
            initial = group.name,
            taken = { name -> state.groups.any { it.id != group.id && it.name.equals(name, ignoreCase = true) } },
            onConfirm = {
                renaming = false
                actions.onRenameGroup(group.id, it)
            },
            onDismiss = { renaming = false },
        )
    }
    if (deleting) {
        VersoConfirmation(
            title = tr("dictionaries-group-delete-title"),
            message = tr("dictionaries-group-delete-body", mapOf("name" to isolateBidi(group.name))),
            confirmLabel = tr("library-action-delete"),
            cancelLabel = tr("common-cancel"),
            onDismiss = { deleting = false },
            onConfirm = {
                deleting = false
                actions.onDeleteGroup(group.id)
            },
        )
    }
}

/** The group's dictionaries: the included ones first, movable while included. */
@Composable
private fun GroupDictionaryList(
    group: GroupEntry,
    installed: List<InstalledEntry>,
    actions: DictionariesActions,
) {
    val drag = remember { DragReorder() }
    val included = group.dictionaries.takeWhile { it.enabled }.size
    val bounds = 0 until included
    val enabledById = installed.associateBy { it.dictionaryId }
    Column(Modifier.fillMaxWidth()) {
        group.dictionaries.forEachIndexed { index, dictionary ->
            GroupDictionaryRow(
                group = group,
                dictionary = dictionary,
                mainEntry = enabledById[dictionary.dictionaryId],
                drag = drag,
                index = index,
                bounds = bounds,
                onMove = { from, to ->
                    actions.onMoveGroup(group.id, group.dictionaries[from].dictionaryId, to)
                },
                actions = actions,
            )
        }
    }
}

@Composable
private fun GroupDictionaryRow(
    group: GroupEntry,
    dictionary: GroupDictionary,
    mainEntry: InstalledEntry?,
    drag: DragReorder,
    index: Int,
    bounds: IntRange,
    onMove: (Int, Int) -> Unit,
    actions: DictionariesActions,
) {
    Row(
        modifier = Modifier.fillMaxWidth().reorderRow(drag, index).heightIn(min = Layout.rowHeight(true)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (index in bounds) {
            ReorderHandle(
                drag = drag,
                index = index,
                bounds = bounds,
                label = tr("dictionaries-reorder", mapOf("name" to isolateBidi(dictionary.name))),
                moveUpLabel = tr("dictionaries-move-up"),
                moveDownLabel = tr("dictionaries-move-down"),
                onMove = onMove,
                modifier = Modifier.size(Layout.touchTarget),
            )
        } else {
            Spacer(Modifier.size(Layout.touchTarget))
        }
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            Text(
                dictionary.name,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val hint = when {
                dictionary.installed == null -> tr("dictionaries-group-not-downloaded")
                !dictionary.installed || dictionary.unreadable -> tr("dictionaries-unreadable")
                mainEntry?.enabled == false -> tr("dictionaries-group-turned-off")
                mainEntry?.wordCount != null -> tr("dictionaries-words", mainEntry.wordCount.toLong())
                else -> null
            }
            if (hint != null) {
                Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Switch(
            checked = dictionary.enabled,
            onCheckedChange = { actions.onSetGroupEnabled(group.id, dictionary.dictionaryId, it) },
        )
    }
}
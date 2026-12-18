package app.versoreader.shared.dictionaries

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.unit.dp
import app.versoreader.shared.core.PackError
import app.versoreader.shared.core.PackInfo
import app.versoreader.shared.core.PackKind
import app.versoreader.shared.core.PackStep
import app.versoreader.shared.i18n.LocalStrings
import app.versoreader.shared.i18n.isolateBidi
import app.versoreader.shared.i18n.tr
import app.versoreader.shared.imports.MessageSpec
import app.versoreader.shared.ui.VersoIcons

/** What the Dictionaries screen asks of its view model. */
class DictionariesActions(
    val onBack: () -> Unit,
    val onRefresh: () -> Unit,
    val onInstall: (String) -> Unit,
    val onCancel: (String) -> Unit,
    val onAskRemove: (String) -> Unit,
    val onConfirmRemove: () -> Unit,
    val onDismissRemove: () -> Unit,
    val onSetEnabled: (String, Boolean) -> Unit,
    val onNoticeShown: () -> Unit,
)

/** Installed dictionaries (switch on or off, remove) and the catalog's packs to download. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
fun DictionariesScreen(state: DictionariesUiState, actions: DictionariesActions) {
    BackHandler(enabled = true) { actions.onBack() }
    val snackbar = remember { SnackbarHostState() }
    val strings = LocalStrings.current
    LaunchedEffect(state.notice) {
        val notice = state.notice ?: return@LaunchedEffect
        val spec = manageErrorSpec(notice)
        snackbar.showSnackbar(strings.fmt(spec.id, spec.args))
        actions.onNoticeShown()
    }
    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(tr("dictionaries-title")) },
                navigationIcon = {
                    IconButton(onClick = actions.onBack) {
                        Icon(VersoIcons.ArrowBack, contentDescription = tr("library-back"))
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            item(key = "installed-header") { SectionHeader(tr("dictionaries-installed")) }
            if (state.installed.isEmpty()) {
                item(key = "installed-empty") { Note(tr("dictionaries-none-installed")) }
            }
            items(state.installed, key = { it.key }) { entry ->
                InstalledRow(entry, actions)
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
            }
            item(key = "available-header") { SectionHeader(tr("dictionaries-available")) }
            catalogStatus(state, actions)
            items(state.available, key = { "pack:" + it.pack.id }) { offered ->
                AvailableRow(offered.pack, offered.job, actions)
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
            }
        }
    }
    val removing = state.confirmRemove
    if (removing != null) {
        AlertDialog(
            onDismissRequest = actions.onDismissRemove,
            title = { Text(tr("dictionaries-remove-title")) },
            text = { Text(tr("dictionaries-remove-body", mapOf("name" to isolateBidi(removing.name)))) },
            confirmButton = { TextButton(onClick = actions.onConfirmRemove) { Text(tr("dictionaries-remove")) } },
            dismissButton = { TextButton(onClick = actions.onDismissRemove) { Text(tr("common-cancel")) } },
        )
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.catalogStatus(
    state: DictionariesUiState,
    actions: DictionariesActions,
) {
    if (!state.catalogLoaded && state.fetching) {
        item(key = "catalog-loading") {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                Text(tr("dictionaries-loading"), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    val error = state.catalogError
    if (error != null && !state.fetching) {
        item(key = "catalog-error") {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                ErrorText(packErrorSpec(error))
                TextButton(onClick = actions.onRefresh) { Text(tr("dictionaries-retry")) }
            }
        }
    } else if (state.catalogLoaded && state.available.isEmpty()) {
        item(key = "available-empty") { Note(tr("dictionaries-none-available")) }
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
    )
}

@Composable
private fun Note(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

@Composable
private fun ErrorText(spec: MessageSpec?) {
    if (spec == null) return
    Text(
        text = if (spec.args.isEmpty()) tr(spec.id) else tr(spec.id, spec.args),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
    )
}

@Composable
private fun InstalledRow(entry: InstalledEntry, actions: DictionariesActions) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(modifier = Modifier.weight(1f)) {
                Text(entry.name, style = MaterialTheme.typography.bodyLarge)
                val detail = when {
                    entry.unreadable -> tr("dictionaries-unreadable")
                    entry.wordCount != null -> tr("dictionaries-words", entry.wordCount.toLong())
                    else -> null
                }
                if (detail != null) {
                    Text(
                        detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            val dictionaryId = entry.dictionaryId
            if (dictionaryId != null && !entry.unreadable) {
                Switch(checked = entry.enabled, onCheckedChange = { actions.onSetEnabled(dictionaryId, it) })
            }
            val packId = entry.packId
            if (packId != null && entry.job == null) {
                IconButton(onClick = { actions.onAskRemove(packId) }) {
                    Icon(VersoIcons.Delete, contentDescription = tr("dictionaries-remove"))
                }
            }
        }
        val packId = entry.packId
        if (packId != null) {
            if (entry.updateAvailable && entry.job == null) {
                OutlinedButton(onClick = { actions.onInstall(packId) }) { Text(tr("dictionaries-update")) }
            }
            JobStatus(packId, entry.job, actions)
        }
    }
}

@Composable
private fun AvailableRow(pack: PackInfo, job: PackJob?, actions: DictionariesActions) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(pack.name, style = MaterialTheme.typography.bodyLarge)
        if (pack.description.isNotBlank()) {
            Text(
                pack.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val languages = tr(
            "dictionaries-languages",
            mapOf("from" to pack.languageFrom, "to" to pack.languageTo),
        )
        val kind = if (pack.kind == PackKind.Thesaurus) tr("dictionaries-thesaurus") + " · " else ""
        Text(
            text = kind + languages + " · " + formatSize(pack.downloadBytes),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (job == null || job is PackJob.Failed) {
            Button(onClick = { actions.onInstall(pack.id) }) {
                Text(tr(if (job is PackJob.Failed) "dictionaries-retry" else "dictionaries-download"))
            }
        }
        JobStatus(pack.id, job, actions)
    }
}

/** Progress with a Cancel button for a queued or running job, or why the last one failed. */
@Composable
private fun JobStatus(packId: String, job: PackJob?, actions: DictionariesActions) {
    when (job) {
        null -> {}
        is PackJob.Failed -> ErrorText(packErrorSpec(job.error))
        PackJob.Queued -> ProgressRow(tr("dictionaries-queued"), null, packId, actions)
        is PackJob.Working -> when (val step = job.step) {
            PackStep.Preparing -> ProgressRow(tr("dictionaries-preparing"), null, packId, actions)
            is PackStep.Downloading -> ProgressRow(
                tr(
                    "dictionaries-downloading",
                    mapOf("done" to formatSize(step.done), "total" to formatSize(step.total)),
                ),
                if (step.total > 0) (step.done.toFloat() / step.total).coerceIn(0f, 1f) else null,
                packId,
                actions,
            )
            PackStep.Unpacking -> ProgressRow(tr("dictionaries-unpacking"), null, packId, null)
            PackStep.Installing -> ProgressRow(tr("dictionaries-installing"), null, packId, null)
            PackStep.Removing -> ProgressRow(tr("dictionaries-removing"), null, packId, null)
        }
    }
}

@Composable
private fun ProgressRow(label: String, fraction: Float?, packId: String, actions: DictionariesActions?) {
    Column(modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
        if (fraction == null) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        } else {
            LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            if (actions != null) {
                TextButton(onClick = { actions.onCancel(packId) }) { Text(tr("common-cancel")) }
            }
        }
    }
}

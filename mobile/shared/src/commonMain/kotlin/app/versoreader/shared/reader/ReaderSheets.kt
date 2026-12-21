package app.versoreader.shared.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.versoreader.shared.core.AnnotationItem
import app.versoreader.shared.core.ContentsEntry
import app.versoreader.shared.core.PhoneSettings
import app.versoreader.shared.core.ReaderContents
import app.versoreader.shared.core.ReaderLayout
import app.versoreader.shared.core.ReaderPage
import app.versoreader.shared.core.ReadingDirection
import app.versoreader.shared.core.Theme
import app.versoreader.shared.design.VersoIcons as DesignIcons
import app.versoreader.shared.design.PaperPreviewChoices
import app.versoreader.shared.design.VersoControlLabel
import app.versoreader.shared.settings.readingTheme
import app.versoreader.shared.design.VersoRange
import app.versoreader.shared.design.VersoRow
import app.versoreader.shared.design.VersoStepper
import app.versoreader.shared.i18n.tr
import app.versoreader.shared.ui.VersoIcons
import kotlin.math.roundToInt

/** The contents, go-to and reading settings sheets over the reader page. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReaderSheetsHost(
    sheet: ReaderSheet,
    state: ReaderUiState,
    annotations: ReaderAnnotationUi,
    onDismiss: () -> Unit,
    onGoTo: () -> Unit,
    onContentsEntry: (ContentsEntry) -> Unit,
    onGoToPage: (String) -> Boolean,
    onGoToPercent: (String) -> Boolean,
    onThemeChange: (Theme) -> Unit,
    onTypeface: () -> Unit,
    onFontSizeStep: (Int) -> Unit,
    onMarginsChange: (Int) -> Unit,
    onLineSpacingChange: (Int) -> Unit,
    onAllSettings: () -> Unit,
    onOpenDirection: () -> Unit,
    onReadingDirection: (ReadingDirection) -> Unit,
    onAnnotationsExport: () -> Unit,
    onAnnotationSelect: (AnnotationItem) -> Unit,
    onAnnotationEditNote: (AnnotationItem) -> Unit,
    onAnnotationShare: (AnnotationItem) -> Unit,
    onAnnotationDelete: (AnnotationItem) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        when (sheet) {
            ReaderSheet.Contents -> ContentsSheet(
                contents = state.contents,
                page = state.page?.page,
                annotations = annotations,
                initialTab = ContentsTab.Contents,
                onGoTo = onGoTo,
                onEntry = onContentsEntry,
                onAnnotationsExport = onAnnotationsExport,
                onAnnotationSelect = onAnnotationSelect,
                onAnnotationEditNote = onAnnotationEditNote,
                onAnnotationShare = onAnnotationShare,
                onAnnotationDelete = onAnnotationDelete,
                onDismiss = onDismiss,
            )
            ReaderSheet.Annotations -> ContentsSheet(
                contents = state.contents,
                page = state.page?.page,
                annotations = annotations,
                initialTab = ContentsTab.Annotations,
                onGoTo = onGoTo,
                onEntry = onContentsEntry,
                onAnnotationsExport = onAnnotationsExport,
                onAnnotationSelect = onAnnotationSelect,
                onAnnotationEditNote = onAnnotationEditNote,
                onAnnotationShare = onAnnotationShare,
                onAnnotationDelete = onAnnotationDelete,
                onDismiss = onDismiss,
            )
            ReaderSheet.GoTo -> GoToSheet(
                layout = state.layout,
                onGoToPage = onGoToPage,
                onGoToPercent = onGoToPercent,
                onDismiss = onDismiss,
            )
            ReaderSheet.Settings -> SettingsSheet(
                settings = state.settings,
                appDark = state.appDark,
                fixed = state.layout?.fixed == true,
                onThemeChange = onThemeChange,
                onTypeface = onTypeface,
                onFontSizeStep = onFontSizeStep,
                onMarginsChange = onMarginsChange,
                onLineSpacingChange = onLineSpacingChange,
                onAllSettings = onAllSettings,
                onDismiss = onDismiss,
            )
            ReaderSheet.More -> MoreSheet(
                layout = state.layout,
                onDirection = onOpenDirection,
                onReadingSettings = onAllSettings,
                onDismiss = onDismiss,
            )
            ReaderSheet.Direction -> DirectionSheet(
                layout = state.layout,
                onChoose = onReadingDirection,
                onDismiss = onDismiss,
            )
        }
    }
}

@Composable
private fun SheetHeader(title: String, onDismiss: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onDismiss) {
            Icon(VersoIcons.Close, contentDescription = tr("common-close"))
        }
    }
}

private enum class ContentsTab { Contents, Annotations }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ContentsSheet(
    contents: ReaderContents?,
    page: ReaderPage?,
    annotations: ReaderAnnotationUi,
    initialTab: ContentsTab,
    onGoTo: () -> Unit,
    onEntry: (ContentsEntry) -> Unit,
    onAnnotationsExport: () -> Unit,
    onAnnotationSelect: (AnnotationItem) -> Unit,
    onAnnotationEditNote: (AnnotationItem) -> Unit,
    onAnnotationShare: (AnnotationItem) -> Unit,
    onAnnotationDelete: (AnnotationItem) -> Unit,
    onDismiss: () -> Unit,
) {
    var tab by remember(initialTab) { mutableStateOf(initialTab) }
    val canExport = annotations.annotations?.canExport == true && !annotations.exporting
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .padding(bottom = 24.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PrimaryTabRow(
                selectedTabIndex = tab.ordinal,
                modifier = Modifier.weight(1f),
                containerColor = Color.Transparent,
            ) {
                Tab(
                    selected = tab == ContentsTab.Contents,
                    onClick = { tab = ContentsTab.Contents },
                    text = { Text(tr("reader-contents")) },
                )
                Tab(
                    selected = tab == ContentsTab.Annotations,
                    onClick = { tab = ContentsTab.Annotations },
                    text = { Text(tr("reader-annotations")) },
                )
            }
            if (tab == ContentsTab.Contents) {
                IconButton(onClick = onGoTo) {
                    Icon(VersoIcons.GoTo, contentDescription = tr("reader-go-to"))
                }
            }
            if (tab == ContentsTab.Annotations) {
                TextButton(onClick = onAnnotationsExport, enabled = canExport) {
                    Text(tr("reader-annotations-export"))
                }
            }
            IconButton(onClick = onDismiss) {
                Icon(VersoIcons.Close, contentDescription = tr("common-close"))
            }
        }
        when (tab) {
            ContentsTab.Contents -> ContentsTabContent(
                contents = contents,
                page = page,
                onEntry = onEntry,
            )
            ContentsTab.Annotations -> AnnotationsTabContent(
                ui = annotations,
                onSelect = onAnnotationSelect,
                onEditNote = onAnnotationEditNote,
                onShare = onAnnotationShare,
                onDelete = onAnnotationDelete,
            )
        }
    }
}

@Composable
private fun ContentsTabContent(
    contents: ReaderContents?,
    page: ReaderPage?,
    onEntry: (ContentsEntry) -> Unit,
) {
    val entries = contents?.entries.orEmpty()
    val currentIndex = remember(contents, page) {
        if (contents == null || page == null || contents.generation != page.generation) {
            null
        } else {
            contents.entries.indexOfLast { it.page <= page.page }.takeIf { it >= 0 }
        }
    }
    val pending = contents == null || contents.pending
    if (pending) {
        Text(
            text = tr("reader-contents-loading"),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp))
    }
    if (entries.isEmpty()) {
        if (!pending) {
            Text(
                text = tr("reader-contents-empty"),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 24.dp),
            )
        }
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxWidth().heightIn(max = 480.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            itemsIndexed(entries) { index, entry ->
                val selected = index == currentIndex
                val indent = (entry.level.coerceAtLeast(1) - 1).coerceAtMost(8) * 16
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                        )
                        .clickable { onEntry(entry) }
                        .padding(start = (8 + indent).dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = entry.title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = entry.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun GoToSheet(
    layout: ReaderLayout?,
    onGoToPage: (String) -> Boolean,
    onGoToPercent: (String) -> Boolean,
    onDismiss: () -> Unit,
) {
    val pages = layout?.numberedPages ?: 0
    val hasLayout = layout != null && layout.pages > 0
    var pageInput by remember { mutableStateOf("") }
    var pageError by remember { mutableStateOf(false) }
    var percentInput by remember { mutableStateOf("") }
    var percentError by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SheetHeader(tr("reader-go-to"), onDismiss)
        OutlinedTextField(
            value = pageInput,
            onValueChange = {
                pageInput = it.filter(Char::isDigit)
                pageError = false
            },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text(tr("reader-go-to-page", mapOf("pages" to pages.coerceAtLeast(1).toString()))) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
        if (pageError) {
            Text(
                text = tr("reader-go-to-invalid-page", mapOf("pages" to pages.coerceAtLeast(1).toString())),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Button(
            onClick = { if (!onGoToPage(pageInput)) pageError = true },
            enabled = pages > 0,
        ) {
            Text(tr("reader-go-to-go"))
        }
        OutlinedTextField(
            value = percentInput,
            onValueChange = {
                percentInput = it.filter(Char::isDigit)
                percentError = false
            },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text(tr("reader-go-to-percent")) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
        if (percentError) {
            Text(
                text = tr("reader-go-to-invalid-percent"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Button(
            onClick = { if (!onGoToPercent(percentInput)) percentError = true },
            enabled = hasLayout,
        ) {
            Text(tr("reader-go-to-go"))
        }
    }
}

@Composable
private fun MoreSheet(
    layout: ReaderLayout?,
    onDirection: () -> Unit,
    onReadingSettings: () -> Unit,
    onDismiss: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        SheetHeader(tr("reader-more"), onDismiss)
        VersoRow(
            title = tr("settings-reading-direction"),
            hint = readingDirectionSummary(layout),
            icon = DesignIcons.ArrowDownUp,
            onClick = onDirection,
        )
        VersoRow(
            title = tr("reader-settings"),
            icon = DesignIcons.Settings,
            onClick = onReadingSettings,
        )
    }
}

@Composable
private fun DirectionSheet(
    layout: ReaderLayout?,
    onChoose: (ReadingDirection) -> Unit,
    onDismiss: () -> Unit,
) {
    val direction = layout?.direction ?: ReadingDirection.Automatic
    val autoRtl = layout?.autoRtl == true
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        SheetHeader(tr("settings-reading-direction"), onDismiss)
        DirectionChoice(
            name = tr("settings-direction-automatic"),
            hint = tr(if (autoRtl) "settings-direction-automatic-rtl" else "settings-direction-automatic-ltr"),
            selected = direction == ReadingDirection.Automatic,
            onClick = { onChoose(ReadingDirection.Automatic) },
        )
        DirectionChoice(
            name = tr("settings-direction-left-to-right"),
            selected = direction == ReadingDirection.LeftToRight,
            onClick = { onChoose(ReadingDirection.LeftToRight) },
        )
        DirectionChoice(
            name = tr("settings-direction-right-to-left"),
            selected = direction == ReadingDirection.RightToLeft,
            onClick = { onChoose(ReadingDirection.RightToLeft) },
        )
        Text(
            text = tr("settings-direction-note"),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 10.dp),
        )
    }
}

@Composable
private fun DirectionChoice(
    name: String,
    hint: String? = null,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = name,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            )
            if (hint != null) {
                Text(
                    text = hint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (selected) {
            Icon(DesignIcons.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
internal fun readingDirectionSummary(layout: ReaderLayout?): String {
    val direction = layout?.direction ?: ReadingDirection.Automatic
    return when (direction) {
        ReadingDirection.LeftToRight -> tr("settings-direction-left-to-right")
        ReadingDirection.RightToLeft -> tr("settings-direction-right-to-left")
        ReadingDirection.Automatic -> tr("settings-direction-automatic") + " · " + tr(
            if (layout?.autoRtl == true) "settings-direction-right-to-left" else "settings-direction-left-to-right",
        )
    }
}

@Composable
private fun SettingsSheet(
    settings: PhoneSettings?,
    appDark: Boolean,
    fixed: Boolean,
    onThemeChange: (Theme) -> Unit,
    onTypeface: () -> Unit,
    onFontSizeStep: (Int) -> Unit,
    onMarginsChange: (Int) -> Unit,
    onLineSpacingChange: (Int) -> Unit,
    onAllSettings: () -> Unit,
    onDismiss: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SheetHeader(tr("reader-settings"), onDismiss)
        when {
            fixed -> Text(
                text = tr("reader-settings-fixed"),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 8.dp),
            )
            settings == null -> {
                Text(
                    text = tr("reader-settings-loading"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            else -> SettingsControls(
                settings = settings,
                appDark = appDark,
                onThemeChange = onThemeChange,
                onTypeface = onTypeface,
                onFontSizeStep = onFontSizeStep,
                onMarginsChange = onMarginsChange,
                onLineSpacingChange = onLineSpacingChange,
            )
        }
        VersoRow(
            title = tr("settings-all-reading"),
            icon = VersoIcons.Settings,
            onClick = onAllSettings,
        )
    }
}

@Composable
private fun SettingsControls(
    settings: PhoneSettings,
    appDark: Boolean,
    onThemeChange: (Theme) -> Unit,
    onTypeface: () -> Unit,
    onFontSizeStep: (Int) -> Unit,
    onMarginsChange: (Int) -> Unit,
    onLineSpacingChange: (Int) -> Unit,
) {
    VersoRow(
        title = tr("reader-settings-font"),
        hint = settings.typography.font.ifBlank { "Lora" },
        icon = app.versoreader.shared.design.VersoIcons.Typeface,
        onClick = onTypeface,
    )
    VersoStepper(
        label = tr("reader-settings-size"),
        value = settings.typography.sizePt.roundToInt(),
        range = 6..48,
        valueText = { tr("reader-settings-size-value", mapOf("size" to it.toString())) },
        decreaseLabel = tr("reader-settings-smaller"),
        increaseLabel = tr("reader-settings-larger"),
        onStep = onFontSizeStep,
    )
    VersoRange(
        label = tr("reader-settings-margins"),
        value = settings.pageLayout.marginsSides.toFloat(),
        valueRange = 2f..20f,
        step = 1,
        valueText = { tr("reader-settings-margins-value", mapOf("mm" to it.roundToInt().toString())) },
        onChange = { onMarginsChange(it.roundToInt()) },
    )
    VersoRange(
        label = tr("reader-settings-line-spacing"),
        value = settings.typography.lineSpacing.toFloat(),
        valueRange = 90f..200f,
        step = 5,
        valueText = { tr("reader-settings-line-spacing-value", mapOf("percent" to it.roundToInt().toString())) },
        onChange = { onLineSpacingChange(it.roundToInt()) },
    )
    val activeTheme = settings.readingTheme(appDark)
    val themeLabels = mapOf(
        Theme.Light to tr("reader-theme-light"),
        Theme.Sepia to tr("reader-theme-sepia"),
        Theme.Dark to tr("reader-theme-dark"),
        Theme.Black to tr("reader-theme-black"),
        Theme.SolarizedLight to tr("reader-theme-solarized-light"),
        Theme.SolarizedDark to tr("reader-theme-solarized-dark"),
        Theme.GruvboxLight to tr("reader-theme-gruvbox-light"),
        Theme.GruvboxDark to tr("reader-theme-gruvbox-dark"),
        Theme.NordLight to tr("reader-theme-nord-light"),
        Theme.Nord to tr("reader-theme-nord"),
        Theme.DraculaAlucard to tr("reader-theme-dracula-alucard"),
        Theme.Dracula to tr("reader-theme-dracula"),
        Theme.CatppuccinLatte to tr("reader-theme-catppuccin-latte"),
        Theme.CatppuccinMocha to tr("reader-theme-catppuccin-mocha"),
    )
    VersoControlLabel(tr(if (appDark) "settings-paper-dark" else "settings-paper-light"))
    PaperPreviewChoices(
        selected = activeTheme,
        label = { themeLabels.getValue(it) },
        onSelect = { theme -> if (activeTheme != theme) onThemeChange(theme) },
    )
}

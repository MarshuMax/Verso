package app.versoreader.shared.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import app.versoreader.shared.core.Theme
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
    onFontChange: (String) -> Unit,
    onFontSizeChange: (Float) -> Unit,
    onMarginsChange: (Int) -> Unit,
    onLineSpacingChange: (Int) -> Unit,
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
                fonts = state.availableFonts,
                fixed = state.layout?.fixed == true,
                onThemeChange = onThemeChange,
                onFontChange = onFontChange,
                onFontSizeChange = onFontSizeChange,
                onMarginsChange = onMarginsChange,
                onLineSpacingChange = onLineSpacingChange,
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
    onGoTo: () -> Unit,
    onEntry: (ContentsEntry) -> Unit,
    onAnnotationsExport: () -> Unit,
    onAnnotationSelect: (AnnotationItem) -> Unit,
    onAnnotationEditNote: (AnnotationItem) -> Unit,
    onAnnotationShare: (AnnotationItem) -> Unit,
    onAnnotationDelete: (AnnotationItem) -> Unit,
    onDismiss: () -> Unit,
) {
    var tab by remember { mutableStateOf(ContentsTab.Contents) }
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
                        text = (entry.page + 1).toString(),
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
    val pages = layout?.pages ?: 0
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
            enabled = pages > 0,
        ) {
            Text(tr("reader-go-to-go"))
        }
    }
}

@Composable
private fun SettingsSheet(
    settings: PhoneSettings?,
    fonts: List<String>,
    fixed: Boolean,
    onThemeChange: (Theme) -> Unit,
    onFontChange: (String) -> Unit,
    onFontSizeChange: (Float) -> Unit,
    onMarginsChange: (Int) -> Unit,
    onLineSpacingChange: (Int) -> Unit,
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
                fonts = fonts,
                onThemeChange = onThemeChange,
                onFontChange = onFontChange,
                onFontSizeChange = onFontSizeChange,
                onMarginsChange = onMarginsChange,
                onLineSpacingChange = onLineSpacingChange,
            )
        }
    }
}

@Composable
private fun SettingsControls(
    settings: PhoneSettings,
    fonts: List<String>,
    onThemeChange: (Theme) -> Unit,
    onFontChange: (String) -> Unit,
    onFontSizeChange: (Float) -> Unit,
    onMarginsChange: (Int) -> Unit,
    onLineSpacingChange: (Int) -> Unit,
) {
    val currentFont = settings.typography.font
    val fontOptions = remember(fonts, currentFont) {
        (fonts + currentFont).filter { it.isNotBlank() }.distinct().sorted()
    }
    var fontMenuOpen by remember { mutableStateOf(false) }
    Text(
        text = tr("reader-settings-font"),
        style = MaterialTheme.typography.labelLarge,
    )
    Box {
        OutlinedButton(onClick = { fontMenuOpen = true }) {
            Text(
                text = currentFont.ifBlank { tr("reader-settings-font") },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        DropdownMenu(expanded = fontMenuOpen, onDismissRequest = { fontMenuOpen = false }) {
            fontOptions.forEach { font ->
                DropdownMenuItem(
                    text = { Text(font) },
                    onClick = {
                        fontMenuOpen = false
                        if (font != currentFont) onFontChange(font)
                    },
                    trailingIcon = {
                        if (font == currentFont) Icon(VersoIcons.Check, contentDescription = null)
                    },
                )
            }
        }
    }
    SettingsSlider(
        label = tr("reader-settings-size"),
        value = settings.typography.sizePt,
        valueRange = 6f..48f,
        steps = 41,
        valueText = { tr("reader-settings-size-value", mapOf("size" to it.roundToInt().toString())) },
        onChange = { onFontSizeChange(it.roundToInt().toFloat()) },
    )
    SettingsSlider(
        label = tr("reader-settings-margins"),
        value = settings.pageLayout.marginsSides.toFloat(),
        valueRange = 2f..20f,
        steps = 17,
        valueText = { tr("reader-settings-margins-value", mapOf("mm" to it.roundToInt().toString())) },
        onChange = { onMarginsChange(it.roundToInt()) },
    )
    SettingsSlider(
        label = tr("reader-settings-line-spacing"),
        value = settings.typography.lineSpacing.toFloat(),
        valueRange = 90f..200f,
        steps = 21,
        valueText = { tr("reader-settings-line-spacing-value", mapOf("percent" to it.roundToInt().toString())) },
        onChange = { onLineSpacingChange(it.roundToInt()) },
    )
    Text(
        text = tr("reader-settings-theme"),
        style = MaterialTheme.typography.labelLarge,
    )
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        listOf(
            Theme.Light to "reader-theme-light",
            Theme.Sepia to "reader-theme-sepia",
            Theme.Dark to "reader-theme-dark",
            Theme.Black to "reader-theme-black",
        ).forEach { (theme, labelId) ->
            FilterChip(
                selected = settings.theme == theme,
                onClick = { if (settings.theme != theme) onThemeChange(theme) },
                label = { Text(tr(labelId)) },
            )
        }
    }
}

@Composable
private fun SettingsSlider(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
    valueText: @Composable (Float) -> String,
    onChange: (Float) -> Unit,
) {
    var current by remember(value) {
        mutableFloatStateOf(value.coerceIn(valueRange.start, valueRange.endInclusive))
    }
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = label, style = MaterialTheme.typography.bodyMedium)
            Text(
                text = valueText(current),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Slider(
            value = current,
            onValueChange = { current = it },
            onValueChangeFinished = { onChange(current) },
            valueRange = valueRange,
            steps = steps,
        )
    }
}

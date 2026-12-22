package app.versoreader.shared.settings

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.versoreader.shared.core.PageLayoutSettings
import app.versoreader.shared.LocalReducedMotion
import app.versoreader.shared.core.AppLanguageState
import app.versoreader.shared.core.AppearancePalette
import app.versoreader.shared.core.BookFont
import app.versoreader.shared.core.HighlightColor
import app.versoreader.shared.core.LinkedFailure
import app.versoreader.shared.core.LinkedFolder
import app.versoreader.shared.core.PhoneSettings
import app.versoreader.shared.core.StatsGoal
import app.versoreader.shared.core.Strings
import app.versoreader.shared.core.TapZone
import app.versoreader.shared.core.TextSettingsLimits
import app.versoreader.shared.design.AccessibilityAnnouncement
import app.versoreader.shared.design.HighlightColorDots
import app.versoreader.shared.design.Layout
import app.versoreader.shared.core.Theme
import app.versoreader.shared.design.PaperPreviewChoices
import app.versoreader.shared.design.RowAction
import app.versoreader.shared.design.TapZonePreviewChoices
import app.versoreader.shared.design.VersoButton
import app.versoreader.shared.design.VersoChoices
import app.versoreader.shared.design.VersoControlLabel
import app.versoreader.shared.design.VersoHeader
import app.versoreader.shared.design.VersoIcons
import app.versoreader.shared.design.VersoRange
import app.versoreader.shared.design.VersoRow
import app.versoreader.shared.design.VersoScene
import app.versoreader.shared.design.VersoSection
import app.versoreader.shared.design.VersoStepper
import app.versoreader.shared.design.VersoSheet
import app.versoreader.shared.design.VersoToggle
import app.versoreader.shared.design.controlTarget
import app.versoreader.shared.i18n.LocalStrings
import app.versoreader.shared.i18n.isolateBidi
import app.versoreader.shared.i18n.safeDisplayName
import app.versoreader.shared.i18n.tr
import app.versoreader.shared.imports.importErrorSpec
import app.versoreader.shared.reader.ReaderDisplay
import kotlinx.coroutines.delay

/** What the Settings screen asks of its view model. */
class SettingsActions(
    val onBack: () -> Unit,
    val onOpenPage: (SettingsPage) -> Unit,
    val onOpenDictionaries: () -> Unit,
    val onChoice: (String, String) -> Unit,
    val onRange: (String, Int) -> Unit,
    /** A range being dragged: show it in the Text page's preview without saving. */
    val onRangePreview: (String, Int) -> Unit = { _, _ -> },
    /** A dragged range left the screen before the drag ended. */
    val onRangeDropped: () -> Unit = {},
    val onStep: (String, Int) -> Unit,
    val onOpenSearch: () -> Unit,
    val onSearchChange: (String) -> Unit,
    val onSearchClear: () -> Unit,
    val onOpenResult: (SettingsSearchEntry) -> Unit,
    val onToggle: (String, Boolean) -> Unit,
    val onOpenLink: (String) -> Unit,
    val onMarkFinished: (SettingsMark) -> Unit,
    val onAction: (String) -> Unit = {},
    val onReconnectFolder: (LinkedFolder) -> Unit = {},
    val onUnlinkFolder: (LinkedFolder) -> Unit = {},
)

/** Renders any settings page from its plain row data. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SettingsScreen(
    page: SettingsPage,
    settings: PhoneSettings?,
    fonts: List<BookFont>,
    actions: SettingsActions,
    origin: SettingsOrigin = SettingsOrigin(),
    language: AppLanguageState = AppLanguageState(),
    version: String = "",
    mark: SettingsMark? = null,
    discovery: DiscoverySettings = DiscoverySettings(),
    preview: PageLayoutPreviewData? = null,
    display: ReaderDisplay? = null,
    appDark: Boolean = false,
    limits: TextSettingsLimits? = null,
    textDraft: TextDraft? = null,
    textPreview: TextPreviewData? = null,
    marginDraft: PageLayoutSettings? = null,
    goal: StatsGoal? = null,
) {
    val strings = LocalStrings.current
    val data = remember(page, settings, fonts, origin, language, version, strings, discovery, limits, goal) {
        settingsPage(page, settings, fonts, origin, language, version, discovery, limits, goal)
    }
    val listState = rememberLazyListState()
    val reducedMotion = LocalReducedMotion.current
    val tintColor = MaterialTheme.colorScheme.primaryContainer
    val tintAlpha = remember { Animatable(0f) }
    var tintRowId by remember { mutableStateOf<String?>(null) }
    var announcement by remember { mutableStateOf<String?>(null) }
    var folderMenu by remember { mutableStateOf<SettingFolder?>(null) }

    LaunchedEffect(mark?.token) {
        val active = mark ?: return@LaunchedEffect
        val index = data.rows.indexOfFirst { it.id == active.rowId }
        if (index < 0) {
            actions.onMarkFinished(active)
            return@LaunchedEffect
        }
        val leading = if (page == SettingsPage.Root) 1 else 0
        listState.scrollToItem(index + leading)
        // A pinned preview covers the top of the list; bring the row out from under it.
        data.rows.take(index).lastOrNull { it is SettingPreview }?.let { pinned ->
            listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == pinned.id }
                ?.let { listState.scrollBy(-it.size.toFloat()) }
        }
        val row = data.rows[index]
        val value = row.searchValue(strings)
        announcement = listOf(row.name.resolve(strings), value).filter { it.isNotBlank() }.joinToString(", ")
        tintRowId = active.rowId
        withFrameNanos { }
        if (reducedMotion) {
            tintAlpha.snapTo(1f)
            delay(MARK_MS.toLong())
            tintAlpha.snapTo(0f)
        } else {
            tintAlpha.snapTo(1f)
            tintAlpha.animateTo(0f, tween(MARK_MS, easing = CubicBezierEasing(0f, 0f, 0.58f, 1f)))
        }
        tintRowId = null
        actions.onMarkFinished(active)
    }
    AccessibilityAnnouncement(announcement)

    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
        val gutter = Layout.gutter(maxWidth.coerceAtMost(640.dp))
        Column(Modifier.widthIn(max = 640.dp).fillMaxSize()) {
            VersoHeader(data.title.resolve(strings), tr("library-back"), actions.onBack) {
                if (page != SettingsPage.Root) {
                    IconButton(onClick = actions.onOpenSearch, modifier = controlTarget) {
                        Icon(VersoIcons.Search, contentDescription = tr("settings-search"))
                    }
                }
            }
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(start = gutter, end = gutter, bottom = 24.dp),
            ) {
                if (page == SettingsPage.SkippedFiles) {
                    val failures = discovery.scan.failures
                    val failed = discovery.scan.failed
                    if (failures.isEmpty()) {
                        item(key = "skipped-empty") {
                            Text(
                                text = tr("discovery-skipped-none"),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 16.dp),
                            )
                        }
                    } else {
                        if (failed > failures.size) {
                            item(key = "skipped-more") {
                                Text(
                                    text = tr(
                                        "discovery-skipped-more",
                                        mapOf(
                                            "shown" to failures.size.toString(),
                                            "total" to failed.toString(),
                                        ),
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                                )
                            }
                        }
                        items(failures, key = { "${it.authority}/${it.id}" }) { failure ->
                            SkippedFailureRow(failure)
                        }
                    }
                } else if ((settings == null || (page == SettingsPage.Text && limits == null)) && data.rows.isEmpty()) {
                    item(key = "loading") {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                text = tr("reader-settings-loading"),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                    }
                } else {
                    if (page == SettingsPage.Root) {
                        item(key = "search-opener") {
                            SettingsSearchOpener(
                                Modifier.padding(top = 2.dp, bottom = 6.dp),
                                onClick = actions.onOpenSearch,
                            )
                        }
                    }
                    data.rows.forEachIndexed { index, row ->
                        if (row is SettingPreview) {
                            if (settings != null) {
                                val fields = listOf(settings.headerField, settings.footerLeftField, settings.footerRightField)
                                stickyHeader(key = row.id) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(MaterialTheme.colorScheme.background),
                                    ) {
                                        if (row.id == SettingIds.TextPreview) {
                                            TextPreview(
                                                settings = settings,
                                                draft = textDraft,
                                                preview = textPreview,
                                                fonts = fonts,
                                                appDark = appDark,
                                            )
                                        } else if (row.id == SettingIds.HighlightPreview) {
                                            HighlightsPreview(settings = settings, fonts = fonts, appDark = appDark)
                                        } else {
                                            PageLayoutPreview(
                                                settings = settings,
                                                draft = marginDraft,
                                                preview = preview,
                                                fonts = fonts,
                                                appDark = appDark,
                                                viewport = display?.viewport(),
                                                clockText = if (ReaderBarField.Clock in fields) display?.clockText().orEmpty() else "",
                                                batteryPercent = if (ReaderBarField.Battery in fields) display?.batteryPercent() else null,
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            item(key = row.id) {
                                val tinted = row.id == tintRowId
                                val tint = if (tinted) Modifier.drawBehind {
                                    drawRoundRect(
                                        color = tintColor.copy(alpha = tintAlpha.value),
                                        topLeft = Offset(-10.dp.toPx(), 0f),
                                        size = Size(size.width + 20.dp.toPx(), size.height),
                                        cornerRadius = CornerRadius(14.dp.toPx()),
                                    )
                                } else Modifier
                                Column {
                                    Column(Modifier.fillMaxWidth().then(tint)) {
                                        SettingRowView(row, actions, onFolderMenu = { folderMenu = it })
                                    }
                                    if (row is SettingPageRow && index != data.rows.lastIndex) {
                                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    folderMenu?.let { row ->
        VersoSheet(
            title = row.name.resolve(strings),
            closeLabel = tr("common-close"),
            onDismiss = { folderMenu = null },
        ) {
            if (row.canReconnect) {
                VersoRow(
                    title = tr("discovery-folder-reconnect"),
                    icon = VersoIcons.Refresh,
                    showArrow = false,
                    onClick = {
                        folderMenu = null
                        actions.onReconnectFolder(row.folder)
                    },
                )
            }
            VersoRow(
                title = tr("discovery-folder-unlink"),
                icon = VersoIcons.Trash,
                showArrow = false,
                onClick = {
                    folderMenu = null
                    actions.onUnlinkFolder(row.folder)
                },
            )
        }
    }
}

@Composable
private fun SkippedFailureRow(failure: LinkedFailure) {
    val strings = LocalStrings.current
    val name = safeDisplayName(failure.name).ifBlank { strings.t("discovery-unnamed-file") }
    val spec = importErrorSpec(failure.error)
    val reason = if (spec.args.isEmpty()) strings.t(spec.id) else strings.fmt(spec.id, spec.args)
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = Layout.rowHeight(true)).padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(Layout.gap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(VersoIcons.File, null, tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = isolateBidi(name),
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = reason,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

private const val MARK_MS = 1500

@Composable
private fun SettingRowView(
    row: SettingRow,
    actions: SettingsActions,
    onFolderMenu: (SettingFolder) -> Unit,
) {
    val strings = LocalStrings.current
    when (row) {
        is SettingPageRow -> {
            VersoRow(
                title = row.name.resolve(strings),
                hint = (row.value ?: row.hint)?.resolve(strings),
                icon = row.icon?.vector(),
                onClick = {
                    when (val target = row.target) {
                        is SettingsTarget.Page -> actions.onOpenPage(target.page)
                        SettingsTarget.Dictionaries -> actions.onOpenDictionaries()
                    }
                },
            )
        }
        is SettingSwitch -> {
            VersoToggle(
                title = row.name.resolve(strings),
                checked = row.checked,
                hint = row.hint?.resolve(strings),
                icon = row.icon?.vector(),
                enabled = row.enabled,
                onChange = { actions.onToggle(row.id, it) },
            )
        }
        is SettingChoice -> ChoiceRow(row, strings, actions)
        is SettingSelect -> SelectRow(row, strings, actions)
        is SettingPreview -> Unit
        is SettingRange -> {
            VersoRange(
                label = row.name.resolve(strings),
                value = row.value.toFloat(),
                valueRange = row.min.toFloat()..row.max.toFloat(),
                step = row.step,
                valueText = { current ->
                    tr(row.valueKey, mapOf(row.valueArg to row.snap(current).toString()))
                },
                onChange = { current -> actions.onRange(row.id, row.snap(current)) },
                onDragging = { current -> actions.onRangePreview(row.id, row.snap(current)) },
                onDropped = actions.onRangeDropped,
                enabled = row.enabled,
                hint = row.hint?.resolve(strings),
                modifier = Modifier.padding(top = 8.dp, bottom = 4.dp),
            )
        }
        is SettingStepper -> {
            VersoStepper(
                label = row.name.resolve(strings),
                value = row.value,
                range = row.min..row.max,
                valueText = { current ->
                    tr(row.valueKey, mapOf(row.valueArg to current.toString()))
                },
                decreaseLabel = tr("reader-settings-smaller"),
                increaseLabel = tr("reader-settings-larger"),
                onStep = { delta -> actions.onStep(row.id, delta * row.step) },
                modifier = Modifier.padding(top = 8.dp, bottom = 4.dp),
            )
        }
        is SettingHeading -> VersoSection(row.name.resolve(strings))
        is SettingNote -> Text(
            text = row.name.resolve(strings),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 6.dp),
        )
        is SettingParagraph -> Text(
            text = row.name.resolve(strings),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 10.dp),
        )
        is SettingInfo -> {
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = Layout.rowHeight(true)).padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(Layout.gap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                row.icon?.let { Icon(it.vector(), null, tint = MaterialTheme.colorScheme.primary) }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(row.name.resolve(strings), style = MaterialTheme.typography.titleMedium)
                    Text(
                        row.value.resolve(strings),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    row.hint?.let {
                        Text(
                            it.resolve(strings),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        is SettingLink -> VersoRow(
            title = row.name.resolve(strings),
            hint = row.hint?.resolve(strings),
            icon = row.icon?.vector(),
            onClick = { actions.onOpenLink(row.url) },
        )
        is SettingAction -> if (row.primary) {
            VersoButton(
                label = row.name.resolve(strings),
                enabled = row.enabled,
                icon = row.icon?.vector(),
                onClick = { actions.onAction(row.id) },
            )
        } else {
            VersoRow(
                title = row.name.resolve(strings),
                hint = (row.value ?: row.hint)?.resolve(strings),
                icon = row.icon?.vector(),
                enabled = row.enabled,
                showArrow = false,
                onClick = { actions.onAction(row.id) },
            )
        }
        is SettingFolder -> VersoRow(
            title = row.name.resolve(strings),
            hint = row.hint?.resolve(strings),
            icon = VersoIcons.Folder,
            action = RowAction(tr("discovery-folder-actions")) { onFolderMenu(row) },
            onClick = { onFolderMenu(row) },
        )
    }
}

@Composable
private fun SelectRow(row: SettingSelect, strings: Strings, actions: SettingsActions) {
    var open by remember { mutableStateOf(false) }
    val selectedText = row.options.firstOrNull { it.value == row.selected }?.name?.resolve(strings) ?: row.selected
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = Layout.rowHeight(false)).padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = row.name.resolve(strings),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.weight(1f),
        )
        Box {
            Surface(
                onClick = { open = true },
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.heightIn(min = 48.dp).widthIn(max = 220.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = selectedText,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Icon(
                        imageVector = VersoIcons.ChevronRight,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp).graphicsLayer { rotationZ = 90f },
                    )
                }
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                row.options.forEach { option ->
                    val selected = option.value == row.selected
                    DropdownMenuItem(
                        text = { Text(option.name.resolve(strings)) },
                        leadingIcon = if (selected) {
                            { Icon(VersoIcons.Check, contentDescription = null) }
                        } else {
                            null
                        },
                        onClick = {
                            open = false
                            actions.onChoice(row.id, option.value)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ChoiceRow(row: SettingChoice, strings: Strings, actions: SettingsActions) {
    val labels = row.options.associateWith { it.name.resolve(strings) }
    val select = { option: SettingChoiceOption -> actions.onChoice(row.id, option.value) }
    when {
        row.look == ChoiceLook.List -> {
            if (!row.bare) VersoSection(row.name.resolve(strings))
            Column(Modifier.fillMaxWidth().selectableGroup()) {
                row.options.forEachIndexed { index, option ->
                    val selected = option.value == row.selected
                    Row(
                        modifier = Modifier.fillMaxWidth().heightIn(min = Layout.rowHeight(option.hint != null))
                            .selectable(selected, role = Role.RadioButton, onClick = { select(option) })
                            .padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(Layout.gap),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        option.icon?.let { Icon(it.vector(), null, tint = MaterialTheme.colorScheme.primary) }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(labels.getValue(option), style = MaterialTheme.typography.bodyLarge)
                            option.hint?.let {
                                Text(
                                    it.resolve(strings),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        if (selected) {
                            Icon(VersoIcons.Check, null, tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                    if (index != row.options.lastIndex) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }
        }
        row.look == ChoiceLook.ThemeCards -> {
            if (!row.bare) VersoSection(row.name.resolve(strings))
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val columns = if (maxWidth > 560.dp) 3 else 2
                val cellWidth = (maxWidth - 12.dp * (columns - 1)) / columns.toFloat()
                val sceneHeight = (cellWidth * 0.31f).coerceIn(90.dp, 156.dp)
                Column(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp).selectableGroup(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    row.options.chunked(columns).forEach { rowOptions ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            rowOptions.forEach { option ->
                                val selected = option.value == row.selected
                                val palette = option.themeSample ?: AppearancePalette.Modern
                                val shape = RoundedCornerShape(18.dp)
                                Column(
                                    modifier = Modifier.weight(1f).clip(shape)
                                        .background(
                                            if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                                            shape,
                                        )
                                        .border(
                                            if (selected) 2.dp else 1.dp,
                                            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                            shape,
                                        )
                                        .selectable(selected, role = Role.RadioButton, onClick = { select(option) })
                                        .padding(start = 6.dp, end = 6.dp, top = 6.dp, bottom = 12.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Box(
                                        modifier = Modifier.fillMaxWidth().heightIn(min = sceneHeight, max = sceneHeight)
                                            .clip(RoundedCornerShape(12.dp)),
                                    ) {
                                        VersoScene(palette, Modifier.fillMaxSize())
                                        Text(
                                            text = "Verso",
                                            color = Color.White,
                                            style = MaterialTheme.typography.headlineSmall.copy(
                                                fontSize = 23.sp,
                                                lineHeight = 26.sp,
                                                letterSpacing = (-0.05).em,
                                                fontWeight = FontWeight.ExtraBold,
                                            ),
                                            modifier = Modifier.align(Alignment.BottomStart).padding(start = 12.dp, bottom = 10.dp),
                                        )
                                    }
                                    Text(
                                        labels.getValue(option),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.fillMaxWidth().padding(top = 10.dp, start = 2.dp, end = 2.dp),
                                    )
                                }
                            }
                            repeat(columns - rowOptions.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
        row.look == ChoiceLook.TapZones -> {
            VersoSection(row.name.resolve(strings))
            val zoneLabels = row.options.associate { option ->
                val zone = tapZoneFromSettingValue(option.value) ?: TapZone.Standard
                zone to labels.getValue(option)
            }
            val selectedZone = tapZoneFromSettingValue(row.selected) ?: TapZone.Standard
            TapZonePreviewChoices(
                selected = selectedZone,
                label = { zone -> zoneLabels[zone].orEmpty() },
                onSelect = { zone -> actions.onChoice(row.id, zone.settingValue()) },
            )
        }
        row.look == ChoiceLook.PaperPreviews -> {
            val themeLabels = row.options.mapNotNull { option ->
                themeFromSettingValue(option.value)?.let { it to labels.getValue(option) }
            }.toMap()
            val selected = themeFromSettingValue(row.selected) ?: Theme.Light
            VersoControlLabel(row.name.resolve(strings), Modifier.padding(top = 8.dp, bottom = 6.dp))
            PaperPreviewChoices(
                selected = selected,
                label = { themeLabels[it].orEmpty() },
                onSelect = { actions.onChoice(row.id, it.settingValue()) },
            )
        }
        row.look == ChoiceLook.HighlightColors -> {
            val colors = row.options.mapNotNull { option ->
                option.swatch?.let { it to labels.getValue(option) }
            }
            VersoControlLabel(row.name.resolve(strings), Modifier.padding(top = 8.dp, bottom = 4.dp))
            HighlightColorDots(
                selected = highlightColorFromSettingValue(row.selected) ?: HighlightColor.Yellow,
                labels = { color -> colors.firstOrNull { it.first == color }?.second.orEmpty() },
                onPick = { color -> actions.onChoice(row.id, color.settingValue()) },
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
        else -> {
            val selected = row.options.firstOrNull { it.value == row.selected } ?: row.options.firstOrNull() ?: return
            if (!row.bare) {
                VersoControlLabel(row.name.resolve(strings), Modifier.padding(top = 8.dp, bottom = 4.dp))
            } else {
                Spacer(Modifier.padding(top = 4.dp))
            }
            VersoChoices(row.options, selected, labels::getValue, select)
        }
    }
}

internal fun SettingIcon.vector(): ImageVector = when (this) {
    SettingIcon.BookOpen -> VersoIcons.BookOpen
    SettingIcon.Typeface -> VersoIcons.Typeface
    SettingIcon.BookText -> VersoIcons.BookText
    SettingIcon.BookA -> VersoIcons.BookA
    SettingIcon.Palette -> VersoIcons.Palette
    SettingIcon.Languages -> VersoIcons.Languages
    SettingIcon.HelpCircle -> VersoIcons.HelpCircle
    SettingIcon.Info -> VersoIcons.Info
    SettingIcon.ScrollText -> VersoIcons.ScrollText
    SettingIcon.Heart -> VersoIcons.Heart
    SettingIcon.Sun -> VersoIcons.Sun
    SettingIcon.Moon -> VersoIcons.Moon
    SettingIcon.Smartphone -> VersoIcons.Smartphone
    SettingIcon.Monitor -> VersoIcons.Monitor
    SettingIcon.ExternalLink -> VersoIcons.ExternalLink
    SettingIcon.Library -> VersoIcons.Library
    SettingIcon.Folder -> VersoIcons.Folder
    SettingIcon.File -> VersoIcons.File
    SettingIcon.Refresh -> VersoIcons.Refresh
    SettingIcon.Trash -> VersoIcons.Trash
    SettingIcon.Close -> VersoIcons.Close
    SettingIcon.Chart -> VersoIcons.Chart
    SettingIcon.ArrowRight -> VersoIcons.ArrowRight
    SettingIcon.ArrowDownUp -> VersoIcons.ArrowDownUp
    SettingIcon.Highlighter -> VersoIcons.Highlighter
    SettingIcon.Goal -> VersoIcons.Goal
}

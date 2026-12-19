package app.versoreader.shared.settings

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import app.versoreader.shared.LocalReducedMotion
import app.versoreader.shared.core.PhoneSettings
import app.versoreader.shared.design.AccessibilityAnnouncement
import app.versoreader.shared.design.Layout
import app.versoreader.shared.design.VersoChoices
import app.versoreader.shared.design.VersoControlLabel
import app.versoreader.shared.design.VersoHeader
import app.versoreader.shared.design.VersoIcons
import app.versoreader.shared.design.VersoMenu
import app.versoreader.shared.design.VersoRange
import app.versoreader.shared.design.VersoRow
import app.versoreader.shared.design.VersoSection
import app.versoreader.shared.design.VersoStepper
import app.versoreader.shared.design.VersoToggle
import app.versoreader.shared.design.controlTarget
import app.versoreader.shared.i18n.LocalStrings
import app.versoreader.shared.i18n.tr
import kotlinx.coroutines.delay

/** What the Settings screen asks of its view model. */
class SettingsActions(
    val onBack: () -> Unit,
    val onOpenPage: (SettingsPage) -> Unit,
    val onOpenDictionaries: () -> Unit,
    val onChoice: (String, String) -> Unit,
    val onRange: (String, Int) -> Unit,
    val onStep: (String, Int) -> Unit,
    val onOpenSearch: () -> Unit,
    val onSearchChange: (String) -> Unit,
    val onSearchClear: () -> Unit,
    val onOpenResult: (SettingsSearchEntry) -> Unit,
    val onToggle: (String, Boolean) -> Unit,
    val onMarkFinished: (SettingsMark) -> Unit,
)

/** Renders any settings page from its plain row data. */
@Composable
fun SettingsScreen(
    page: SettingsPage,
    settings: PhoneSettings?,
    fonts: List<String>,
    actions: SettingsActions,
    origin: SettingsOrigin = SettingsOrigin(),
    mark: SettingsMark? = null,
) {
    val strings = LocalStrings.current
    val data = remember(page, settings, fonts, origin, strings) { settingsPage(page, settings, fonts, origin) }
    val listState = rememberLazyListState()
    val reducedMotion = LocalReducedMotion.current
    val tintColor = MaterialTheme.colorScheme.primaryContainer
    val tintAlpha = remember { Animatable(0f) }
    var tintRowId by remember { mutableStateOf<String?>(null) }
    var announcement by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(mark?.token) {
        val active = mark ?: return@LaunchedEffect
        val index = data.rows.indexOfFirst { it.id == active.rowId }
        if (index < 0) {
            actions.onMarkFinished(active)
            return@LaunchedEffect
        }
        val leading = if (page == SettingsPage.Root) 1 else 0
        listState.scrollToItem(index + leading)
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
                if (settings == null && page != SettingsPage.Root) {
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
                    itemsIndexed(data.rows, key = { _, row -> row.id }) { index, row ->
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
                                SettingRowView(row, actions)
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

private const val MARK_MS = 1500

@Composable
private fun SettingRowView(row: SettingRow, actions: SettingsActions) {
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
                onChange = { actions.onToggle(row.id, it) },
            )
        }
        is SettingChoice -> {
            val selected = row.options.firstOrNull { it.value == row.selected } ?: row.options.firstOrNull() ?: return
            val labels = row.options.associateWith { it.name.resolve(strings) }
            val select = { option: SettingChoiceOption -> actions.onChoice(row.id, option.value) }
            if (row.menu) {
                VersoMenu(
                    row.name.resolve(strings), row.options, selected, labels::getValue, select,
                    Modifier.padding(top = 8.dp),
                )
            } else {
                VersoControlLabel(row.name.resolve(strings), Modifier.padding(top = 12.dp, bottom = 4.dp))
                VersoChoices(row.options, selected, labels::getValue, select)
            }
        }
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
                modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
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
            modifier = Modifier.padding(top = 8.dp, bottom = 12.dp),
        )
    }
}

internal fun SettingIcon.vector(): ImageVector = when (this) {
    SettingIcon.BookOpen -> VersoIcons.BookOpen
    SettingIcon.Typeface -> VersoIcons.Typeface
    SettingIcon.BookText -> VersoIcons.BookText
    SettingIcon.BookA -> VersoIcons.BookA
}

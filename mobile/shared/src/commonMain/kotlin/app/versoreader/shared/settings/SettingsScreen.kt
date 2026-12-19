package app.versoreader.shared.settings

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.versoreader.shared.LocalReducedMotion
import app.versoreader.shared.core.AppLanguageState
import app.versoreader.shared.core.AppearancePalette
import app.versoreader.shared.core.PhoneSettings
import app.versoreader.shared.core.Strings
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
    val onOpenLink: (String) -> Unit,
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
    language: AppLanguageState = AppLanguageState(),
    version: String = "",
    mark: SettingsMark? = null,
) {
    val strings = LocalStrings.current
    val data = remember(page, settings, fonts, origin, language, version, strings) {
        settingsPage(page, settings, fonts, origin, language, version)
    }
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
                if (settings == null && data.rows.isEmpty()) {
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
        is SettingChoice -> ChoiceRow(row, strings, actions)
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
        is SettingParagraph -> Text(
            text = row.name.resolve(strings),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 10.dp),
        )
        is SettingInfo -> {
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 62.dp).padding(vertical = 6.dp),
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
                }
            }
        }
        is SettingLink -> VersoRow(
            title = row.name.resolve(strings),
            hint = row.hint?.resolve(strings),
            icon = row.icon?.vector(),
            onClick = { actions.onOpenLink(row.url) },
        )
    }
}

@Composable
private fun ChoiceRow(row: SettingChoice, strings: Strings, actions: SettingsActions) {
    val labels = row.options.associateWith { it.name.resolve(strings) }
    val select = { option: SettingChoiceOption -> actions.onChoice(row.id, option.value) }
    when {
        row.look == ChoiceLook.Menu -> {
            val selected = row.options.firstOrNull { it.value == row.selected } ?: row.options.firstOrNull() ?: return
            VersoMenu(
                row.name.resolve(strings), row.options, selected, labels::getValue, select,
                Modifier.padding(top = 8.dp),
            )
        }
        row.look == ChoiceLook.List -> {
            if (!row.bare) VersoSection(row.name.resolve(strings))
            Column(Modifier.fillMaxWidth().selectableGroup()) {
                row.options.forEachIndexed { index, option ->
                    val selected = option.value == row.selected
                    Row(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 62.dp)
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
                val sceneHeight = (maxWidth * 0.31f).coerceIn(90.dp, 156.dp)
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp).selectableGroup(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    row.options.forEach { option ->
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
                                ThemeScene(palette, Modifier.fillMaxSize())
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
                }
            }
        }
        else -> {
            val selected = row.options.firstOrNull { it.value == row.selected } ?: row.options.firstOrNull() ?: return
            VersoControlLabel(row.name.resolve(strings), Modifier.padding(top = 12.dp, bottom = 4.dp))
            VersoChoices(row.options, selected, labels::getValue, select)
        }
    }
}

@Composable
private fun ThemeScene(palette: AppearancePalette, modifier: Modifier) {
    val sky = if (palette == AppearancePalette.Warm) Color(0xFFFFDBA7) else Color(0xFF9CE4DE)
    val sun = if (palette == AppearancePalette.Warm) Color(0xFFFFF4CE) else Color(0xFFFFF2BA)
    val far = if (palette == AppearancePalette.Warm) Color(0xFFFFB982) else Color(0xFF6BCACC)
    val mid = if (palette == AppearancePalette.Warm) Color(0xFFE48C63) else Color(0xFF2C95AF)
    val sea = if (palette == AppearancePalette.Warm) Color(0xFFB7603C) else Color(0xFF2262A4)
    val deep = if (palette == AppearancePalette.Warm) Color(0xFF6F3226) else Color(0xFF152D67)
    Canvas(modifier) {
        scale(size.width / 360f, size.height / 270f, pivot = Offset.Zero) {
            drawRect(sky, size = Size(360f, 270f))
            drawCircle(sun, radius = 48f, center = Offset(268f, 89f))
            val farPath = Path().apply {
                moveTo(0f, 56f)
                quadraticBezierTo(54f, 62f, 124f, 130f)
                quadraticBezierTo(194f, 198f, 360f, 90f)
                lineTo(360f, 270f)
                lineTo(0f, 270f)
                close()
            }
            drawPath(farPath, far)
            val midPath = Path().apply {
                moveTo(0f, 78f)
                cubicTo(102f, 105f, 165f, 215f, 360f, 118f)
                lineTo(360f, 270f)
                lineTo(0f, 270f)
                close()
            }
            drawPath(midPath, mid)
            val seaPath = Path().apply {
                moveTo(0f, 186f)
                cubicTo(174f, 210f, 258f, 76f, 360f, 166f)
                lineTo(360f, 270f)
                lineTo(0f, 270f)
                close()
            }
            drawPath(seaPath, sea)
            val deepPath = Path().apply {
                moveTo(0f, 147f)
                cubicTo(139f, 108f, 158f, 225f, 360f, 178f)
                lineTo(360f, 270f)
                lineTo(0f, 270f)
                close()
            }
            drawPath(deepPath, deep)
            for (i in 0 until 8) {
                val offset = i * 6f
                val wave = Path().apply {
                    moveTo(-1f, 132f + offset)
                    cubicTo(122f, 87f + offset, 208f, 249f + offset, 361f, 135f + offset)
                }
                drawPath(wave, Color.White.copy(alpha = 0.26f), style = Stroke(width = 0.7f))
            }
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
}

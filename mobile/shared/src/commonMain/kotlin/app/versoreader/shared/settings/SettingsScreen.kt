package app.versoreader.shared.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import app.versoreader.shared.core.PhoneSettings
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
import app.versoreader.shared.i18n.tr

/** What the Settings screen asks of its view model. */
class SettingsActions(
    val onBack: () -> Unit,
    val onOpenPage: (SettingsPage) -> Unit,
    val onOpenDictionaries: () -> Unit,
    val onChoice: (String, String) -> Unit,
    val onRange: (String, Int) -> Unit,
    val onStep: (String, Int) -> Unit,
)

/** Renders any settings page from its plain row data. */
@Composable
fun SettingsScreen(
    page: SettingsPage,
    settings: PhoneSettings?,
    fonts: List<String>,
    actions: SettingsActions,
) {
    val data = settingsPage(page, settings, fonts)
    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
        val gutter = Layout.gutter(maxWidth.coerceAtMost(640.dp))
        Column(Modifier.widthIn(max = 640.dp).fillMaxSize()) {
            VersoHeader(data.title.resolve(), tr("library-back"), actions.onBack)
            Column(
                modifier = Modifier.fillMaxWidth().weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = gutter)
                    .padding(bottom = 24.dp),
            ) {
                if (settings == null && page != SettingsPage.Root) {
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
                } else {
                    data.rows.forEachIndexed { index, row ->
                        SettingRowView(row, last = index == data.rows.lastIndex, actions = actions)
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingRowView(row: SettingRow, last: Boolean, actions: SettingsActions) {
    when (row) {
        is SettingPageRow -> {
            VersoRow(
                title = row.name.resolve(),
                hint = (row.value ?: row.hint)?.resolve(),
                icon = row.icon?.vector(),
                onClick = {
                    when (val target = row.target) {
                        is SettingsTarget.Page -> actions.onOpenPage(target.page)
                        SettingsTarget.Dictionaries -> actions.onOpenDictionaries()
                    }
                },
            )
            if (!last) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
        is SettingChoice -> {
            val selected = row.options.firstOrNull { it.value == row.selected } ?: row.options.firstOrNull() ?: return
            val labels = row.options.associateWith { it.name.resolve() }
            val select = { option: SettingChoiceOption -> actions.onChoice(row.id, option.value) }
            if (row.menu) {
                VersoMenu(
                    row.name.resolve(), row.options, selected, labels::getValue, select, Modifier.padding(top = 8.dp),
                )
            } else {
                VersoControlLabel(row.name.resolve(), Modifier.padding(top = 12.dp, bottom = 4.dp))
                VersoChoices(row.options, selected, labels::getValue, select)
            }
        }
        is SettingRange -> {
            VersoRange(
                label = row.name.resolve(),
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
                label = row.name.resolve(),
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
        is SettingHeading -> VersoSection(row.name.resolve())
        is SettingNote -> Text(
            text = row.name.resolve(),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp, bottom = 12.dp),
        )
    }
}

@Composable
private fun SettingText.resolve(): String = when (this) {
    is SettingText.Key -> if (args.isEmpty()) tr(id) else tr(id, args)
    is SettingText.Raw -> value
}

private fun SettingIcon.vector(): ImageVector = when (this) {
    SettingIcon.BookOpen -> VersoIcons.BookOpen
    SettingIcon.Typeface -> VersoIcons.Typeface
    SettingIcon.BookText -> VersoIcons.BookText
    SettingIcon.BookA -> VersoIcons.BookA
}

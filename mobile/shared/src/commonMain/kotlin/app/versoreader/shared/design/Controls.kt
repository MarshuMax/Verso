package app.versoreader.shared.design

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.versoreader.shared.core.Theme
import kotlin.math.roundToInt

internal val controlTarget = Modifier.sizeIn(minWidth = Layout.touchTarget, minHeight = Layout.touchTarget)

@Composable
private fun DirectionIcon(icon: ImageVector, label: String?, tint: Color = LocalContentColor.current) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Icon(icon, label, Modifier.graphicsLayer { scaleX = if (rtl) -1f else 1f }, tint)
}

@Composable
fun VersoHeader(
    title: String, backLabel: String, onBack: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = (Layout.gutter(maxWidth) - 10.dp).coerceAtLeast(0.dp)),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Layout.unit),
        ) {
            IconButton(onClick = onBack, modifier = controlTarget) { DirectionIcon(VersoIcons.Back, backLabel) }
            Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
            actions()
        }
    }
}

@Composable
fun VersoSection(title: String) {
    Text(
        title, Modifier.padding(top = 20.dp, bottom = 8.dp).semantics { heading() },
        color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall,
    )
}

/** Both the visible action and a long press invoke the same callback. */
class RowAction(val label: String, val invoke: () -> Unit)

@Composable
fun VersoRow(
    title: String, hint: String? = null, icon: ImageVector? = null, enabled: Boolean = true,
    action: RowAction? = null, showArrow: Boolean = true, onClick: () -> Unit,
) = VersoRow(
    title = AnnotatedString(title), hint = hint, icon = icon, enabled = enabled,
    action = action, showArrow = showArrow, onClick = onClick,
)

@Composable
fun VersoRow(
    title: AnnotatedString, hint: String? = null, icon: ImageVector? = null, enabled: Boolean = true,
    action: RowAction? = null, modifier: Modifier = Modifier, minHeight: Dp = 76.dp,
    showArrow: Boolean = true, onClick: () -> Unit,
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        val click = if (action == null) Modifier.clickable(enabled, role = Role.Button, onClick = onClick)
        else Modifier.combinedClickable(
            enabled = enabled, role = Role.Button, onClick = onClick,
            onLongClickLabel = action.label, onLongClick = action.invoke,
        )
        RowContent(
            title, hint, icon, enabled, Modifier.weight(1f).heightIn(min = minHeight).then(click), minHeight,
        ) {
            if (action == null && showArrow) {
                DirectionIcon(VersoIcons.Next, null, MaterialTheme.colorScheme.primary)
            }
        }
        if (action != null) {
            IconButton(action.invoke, controlTarget, enabled = enabled) { Icon(VersoIcons.More, action.label) }
        }
    }
}

@Composable
fun VersoToggle(
    title: String, checked: Boolean, hint: String? = null, icon: ImageVector? = null,
    enabled: Boolean = true, onChange: (Boolean) -> Unit,
) = VersoToggle(
    title = AnnotatedString(title), checked = checked, hint = hint, icon = icon,
    enabled = enabled, onChange = onChange,
)

@Composable
fun VersoToggle(
    title: AnnotatedString, checked: Boolean, hint: String? = null, icon: ImageVector? = null,
    enabled: Boolean = true, modifier: Modifier = Modifier, onChange: (Boolean) -> Unit,
) {
    RowContent(
        title, hint, icon, enabled,
        modifier.fillMaxWidth().toggleable(checked, enabled, Role.Switch, onValueChange = onChange),
        62.dp,
    ) {
        Switch(checked, onCheckedChange = null, enabled = enabled)
    }
}

@Composable
private fun RowContent(
    title: AnnotatedString, hint: String?, icon: ImageVector?, enabled: Boolean, modifier: Modifier,
    minHeight: Dp, trailing: @Composable () -> Unit,
) {
    Row(
        modifier.heightIn(min = minHeight).padding(vertical = 6.dp).alpha(if (enabled) 1f else .5f),
        horizontalArrangement = Arrangement.spacedBy(Layout.gap), verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (hint != null) Text(hint, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
        trailing()
    }
}

@Composable
fun VersoButton(
    label: String, enabled: Boolean = true, secondary: Boolean = false,
    icon: ImageVector? = null, onClick: () -> Unit,
) {
    Button(
        onClick, controlTarget.fillMaxWidth(), enabled, shape = Layout.pill,
        colors = if (secondary) ButtonDefaults.filledTonalButtonColors() else ButtonDefaults.buttonColors(),
        contentPadding = PaddingValues(16.dp, 10.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) Icon(icon, null)
            Text(label)
        }
    }
}

@Composable
fun VersoChip(
    label: String, selected: Boolean, modifier: Modifier = Modifier,
    enabled: Boolean = true, onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier.then(controlTarget).selectable(selected, enabled, Role.RadioButton, onClick = onClick),
        shape = MaterialTheme.shapes.medium,
        color = if (selected) colors.surface else colors.primaryContainer,
        contentColor = if (selected) colors.primary else colors.onSurfaceVariant,
        shadowElevation = if (selected) 1.dp else 0.dp,
    ) {
        Box(Modifier.padding(8.dp).alpha(if (enabled) 1f else .5f), contentAlignment = Alignment.Center) {
            Text(label, style = MaterialTheme.typography.titleSmall)
        }
    }
}

@Composable
fun <T> VersoChoices(
    options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit,
) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.primaryContainer) {
        FlowRow(Modifier.fillMaxWidth().selectableGroup().padding(3.dp)) {
            options.forEach { option ->
                VersoChip(
                    label(option), option == selected,
                    Modifier.weight(1f).widthIn(min = 72.dp * LocalDensity.current.fontScale),
                ) { onSelect(option) }
            }
        }
    }
}

/** One choice out of a list too long or too open-ended for [VersoChoices], such as fonts. */
@Composable
fun <T> VersoMenu(
    label: String, options: List<T>, selected: T, name: (T) -> String, onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    var open by remember { mutableStateOf(false) }
    Row(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        VersoControlLabel(label, Modifier.weight(1f))
        Box {
            OutlinedButton(
                onClick = { open = true },
                modifier = Modifier.heightIn(min = Layout.touchTarget).semantics { contentDescription = "$label, ${name(selected)}" },
            ) { Text(name(selected), maxLines = 1, overflow = TextOverflow.Ellipsis) }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                options.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(name(option)) },
                        onClick = {
                            open = false
                            if (option != selected) onSelect(option)
                        },
                        modifier = Modifier.semantics { this.selected = option == selected },
                        trailingIcon = { if (option == selected) Icon(VersoIcons.Check, null) },
                    )
                }
            }
        }
    }
}

@Composable
fun VersoControlLabel(text: String, modifier: Modifier = Modifier) {
    Text(text = text, modifier = modifier, style = MaterialTheme.typography.bodyMedium)
}

@Composable
fun VersoStepper(
    label: String,
    value: Int,
    range: IntRange,
    valueText: @Composable (Int) -> String,
    decreaseLabel: String,
    increaseLabel: String,
    onStep: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    val spoken = valueText(value)
    Surface(
        modifier = modifier.fillMaxWidth().alpha(if (enabled) 1f else .5f),
        shape = Layout.pill,
        color = colors.primaryContainer,
        contentColor = colors.onPrimaryContainer,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = Layout.touchTarget),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = { onStep(-1) },
                modifier = Modifier.size(Layout.touchTarget),
                enabled = enabled && value > range.first,
            ) {
                Icon(VersoIcons.Minus, decreaseLabel)
            }
            Text(
                text = "$label · $value",
                modifier = Modifier.weight(1f).padding(horizontal = 4.dp).semantics {
                    stateDescription = spoken
                },
                style = MaterialTheme.typography.titleSmall,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            IconButton(
                onClick = { onStep(1) },
                modifier = Modifier.size(Layout.touchTarget),
                enabled = enabled && value < range.last,
            ) {
                Icon(VersoIcons.Plus, increaseLabel)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VersoRange(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    step: Int,
    valueText: @Composable (Float) -> String,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    fun snap(raw: Float): Float {
        val clamped = raw.coerceIn(valueRange.start, valueRange.endInclusive)
        if (step <= 0) return clamped
        return (valueRange.start + ((clamped - valueRange.start) / step).roundToInt() * step)
            .coerceIn(valueRange.start, valueRange.endInclusive)
    }
    var current by remember(value) { mutableFloatStateOf(snap(value)) }
    val currentText = valueText(current)
    Column(modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = label, style = MaterialTheme.typography.bodyMedium)
            Text(
                text = currentText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Slider(
            value = current,
            onValueChange = { current = snap(it) },
            onValueChangeFinished = { onChange(current) },
            valueRange = valueRange,
            steps = 0,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth().height(Layout.touchTarget).semantics {
                contentDescription = label
                stateDescription = currentText
            },
            track = { state ->
                SliderDefaults.Track(
                    sliderState = state,
                    drawStopIndicator = { _ -> },
                    drawTick = { _, _ -> },
                )
            },
        )
    }
}

@Composable
fun VersoField(
    label: String, value: String, modifier: Modifier = Modifier, enabled: Boolean = true,
    error: String? = null, onChange: (String) -> Unit,
) {
    OutlinedTextField(
        value, onChange, modifier.fillMaxWidth().then(controlTarget), enabled = enabled, singleLine = true,
        label = { Text(label) }, shape = MaterialTheme.shapes.medium, isError = error != null,
        supportingText = error?.let { { Text(it) } },
    )
}

/** The real page background and text colors matching `crates/verso-mobile/src/reader/types.rs`. */
data class PaperPreviewColors(val background: Color, val text: Color)

fun paperPreviewColors(theme: Theme): PaperPreviewColors = when (theme) {
    Theme.Light -> PaperPreviewColors(background = Color(0xFFFFFFFF), text = Color(0xFF000000))
    Theme.Sepia -> PaperPreviewColors(background = Color(0xFFF6ECD9), text = Color(0xFF4A3828))
    Theme.Dark -> PaperPreviewColors(background = Color(0xFF1C1B1A), text = Color(0xFFD6D3CE))
    Theme.Black -> PaperPreviewColors(background = Color(0xFF000000), text = Color(0xFFC4C4C4))
}

/** Four small page previews drawn in each reading theme's real paper and text colors. */
@Composable
fun PaperPreviewChoices(
    selected: Theme,
    label: (Theme) -> String,
    onSelect: (Theme) -> Unit,
    modifier: Modifier = Modifier,
) {
    val themes = listOf(Theme.Light, Theme.Sepia, Theme.Dark, Theme.Black)
    Row(
        modifier = modifier.fillMaxWidth().selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        themes.forEach { theme ->
            val isSelected = theme == selected
            val colors = paperPreviewColors(theme)
            val cardShape = RoundedCornerShape(14.dp)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .sizeIn(minHeight = Layout.touchTarget)
                    .clip(cardShape)
                    .background(
                        if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                        else Color.Transparent,
                        cardShape,
                    )
                    .border(
                        width = if (isSelected) 2.dp else 1.dp,
                        color = if (isSelected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.outlineVariant,
                        shape = cardShape,
                    )
                    .selectable(
                        selected = isSelected,
                        role = Role.RadioButton,
                        onClick = { onSelect(theme) },
                    )
                    .padding(horizontal = 6.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.background)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 7.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Aa",
                        modifier = Modifier.clearAndSetSemantics {},
                        color = colors.text,
                        fontSize = 14.sp,
                        lineHeight = 16.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Box(
                            Modifier.fillMaxWidth().height(2.dp)
                                .clip(RoundedCornerShape(1.dp))
                                .background(colors.text.copy(alpha = 0.45f)),
                        )
                        Box(
                            Modifier.fillMaxWidth(0.72f).height(2.dp)
                                .clip(RoundedCornerShape(1.dp))
                                .background(colors.text.copy(alpha = 0.35f)),
                        )
                    }
                }
                Text(
                    text = label(theme),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

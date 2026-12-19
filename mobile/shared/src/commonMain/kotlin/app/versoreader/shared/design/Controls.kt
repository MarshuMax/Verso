package app.versoreader.shared.design

import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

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
    action: RowAction? = null, onClick: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        val click = if (action == null) Modifier.clickable(enabled, role = Role.Button, onClick = onClick)
        else Modifier.combinedClickable(
            enabled = enabled, role = Role.Button, onClick = onClick,
            onLongClickLabel = action.label, onLongClick = action.invoke,
        )
        RowContent(title, hint, icon, enabled, Modifier.weight(1f).heightIn(min = 76.dp).then(click)) {
            if (action == null) DirectionIcon(VersoIcons.Next, null, MaterialTheme.colorScheme.primary)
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
) {
    RowContent(
        title, hint, icon, enabled,
        Modifier.fillMaxWidth().toggleable(checked, enabled, Role.Switch, onValueChange = onChange),
    ) {
        Switch(checked, onCheckedChange = null, enabled = enabled)
    }
}

@Composable
private fun RowContent(
    title: String, hint: String?, icon: ImageVector?, enabled: Boolean, modifier: Modifier,
    trailing: @Composable () -> Unit,
) {
    Row(
        modifier.heightIn(min = 62.dp).padding(vertical = 6.dp).alpha(if (enabled) 1f else .5f),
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
    label: String, enabled: Boolean = true, secondary: Boolean = false, onClick: () -> Unit,
) {
    Button(
        onClick, controlTarget.fillMaxWidth(), enabled, shape = Layout.pill,
        colors = if (secondary) ButtonDefaults.filledTonalButtonColors() else ButtonDefaults.buttonColors(),
        contentPadding = PaddingValues(16.dp, 10.dp),
    ) { Text(label) }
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

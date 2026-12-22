package app.versoreader.shared.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.versoreader.shared.i18n.tr
import app.versoreader.shared.ui.VersoIcons

/** The tools of the lookup card, as its tabs. */
enum class LookupTool(internal val label: String) {
    Dictionary("lookup-title"),
    Wikipedia("wikipedia-title"),
    Translate("translate-title"),
}

/** The card's tabs, with its height and close buttons. */
@Composable
internal fun LookupTabs(
    selected: LookupTool,
    full: Boolean,
    above: Boolean,
    onTab: (LookupTool) -> Unit,
    actions: LookupActions,
) {
    // Closer to the sides than the rest, so three tabs and two buttons fit a narrow phone.
    Row(Modifier.padding(start = 10.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        // Large text scrolls sideways: a second line would cost the body its height.
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()).selectableGroup()) {
            LookupTool.entries.forEach { tool ->
                LookupTab(tr(tool.label), tool == selected) { onTab(tool) }
            }
        }
        LookupHeightButton(full, above, actions.onFull)
        IconButton(onClick = actions.onClose) {
            Icon(VersoIcons.Close, contentDescription = tr("common-close"))
        }
    }
}

@Composable
private fun LookupTab(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val reveal = remember { BringIntoViewRequester() }
    LaunchedEffect(selected) { if (selected) reveal.bringIntoView() }
    Box(
        modifier = Modifier
            .bringIntoViewRequester(reveal)
            .heightIn(min = 48.dp)
            .clip(CircleShape)
            .background(if (selected) colors.primaryContainer else Color.Transparent)
            .selectable(selected, role = Role.Tab, onClick = onClick)
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) colors.primary else colors.onSurface,
            maxLines = 1,
        )
    }
}

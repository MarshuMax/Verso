package app.versoreader.shared

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.backhandler.PredictiveBackHandler
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.versoreader.shared.design.Layout
import app.versoreader.shared.design.VersoIcons
import app.versoreader.shared.i18n.tr
import app.versoreader.shared.settings.SettingsPage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

internal enum class Tab(val label: String) {
    Home("nav-home"), Library("nav-library"), Notes("nav-notes");

    fun returnTab(external: Boolean) = if (external) Home else this
}

// The existing screen models own their data and dismissal. Project their path
// into one destination so covered screens can't keep focus or intercept Back.
internal enum class Destination(val depth: Int) {
    Home(0), Library(0), Notes(0), Group(1), Search(2), HomeSearch(2),
    Stats(3), Details(3), Reader(4), Dictionaries(6), Settings(5);

    val tab: Tab? get() = when (this) {
        Home, HomeSearch -> Tab.Home
        Library, Group, Search -> Tab.Library
        Notes -> Tab.Notes
        else -> null
    }

    val isSettings: Boolean get() = this == Settings
}

/** The open settings page and its depth in the settings path (1-based). */
internal data class SettingsLocation(val page: SettingsPage, val depth: Int)

/** A destination plus the settings page and Library path depth it currently shows. */
internal data class NavTarget(
    val destination: Destination,
    val settings: SettingsLocation? = null,
    /** Steps down the current Library tab's path; each level slides like a pushed page. */
    val libraryDepth: Int = 0,
) {
    val tab: Tab? get() = destination.tab
    val page: SettingsPage? get() = settings?.page

    fun motionTo(next: NavTarget, reduced: Boolean): Motion = when {
        reduced || this == next -> Motion.None
        destination == Destination.Settings && next.destination == Destination.Settings ->
            if (requireNotNull(settings).depth > requireNotNull(next.settings).depth) Motion.Pop else Motion.Push
        destination == Destination.Dictionaries || next.destination == Destination.Dictionaries ->
            if (next.destination == Destination.Dictionaries) Motion.Push else Motion.Pop
        next.destination == Destination.Settings -> Motion.Push
        destination == Destination.Settings -> Motion.Pop
        destination == Destination.Reader || next.destination == Destination.Reader -> Motion.Book
        tab != null && next.tab != null && tab != next.tab -> Motion.Tab
        destination == Destination.Group && next.destination == Destination.Group && libraryDepth != next.libraryDepth ->
            if (libraryDepth > next.libraryDepth) Motion.Pop else Motion.Push
        destination.depth > next.destination.depth -> Motion.Pop
        else -> Motion.Push
    }
}

internal fun navTarget(
    destination: Destination,
    page: SettingsPage? = null,
    depth: Int = 0,
    libraryDepth: Int = 0,
): NavTarget = NavTarget(
    destination,
    if (destination == Destination.Settings && page != null) SettingsLocation(page, depth) else null,
    libraryDepth,
)

internal fun settingsScrollKey(page: SettingsPage, depth: Int): String = "settings:${page.id}:$depth"

internal fun destination(
    tab: Tab, group: Boolean, search: Boolean, stats: Boolean,
    details: Boolean, reader: Boolean, dictionaries: Boolean,
    settings: SettingsPage? = null,
    homeSearch: Boolean = false,
): Destination = when {
    dictionaries -> Destination.Dictionaries
    settings != null -> Destination.Settings
    reader -> Destination.Reader
    details -> Destination.Details
    stats -> Destination.Stats
    homeSearch -> Destination.HomeSearch
    tab == Tab.Home -> Destination.Home
    tab == Tab.Notes -> Destination.Notes
    search -> Destination.Search
    group -> Destination.Group
    else -> Destination.Library
}

internal const val SHORT_MS = 150
internal const val STANDARD_MS = 220
internal const val LONG_MS = 280

internal enum class Motion(val duration: Int, val offset: Float = 0f) {
    None(0), Tab(STANDARD_MS), Book(STANDARD_MS), Push(LONG_MS, .32f), Pop(STANDARD_MS, -.12f)
}

// Android cancels the flow when the finger retreats. Never pop from finally.
internal suspend fun commitBack(events: Flow<Float>, preview: (Float) -> Unit, back: () -> Unit) {
    try {
        events.collect { preview(it) }
        back()
    } finally {
        preview(0f)
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun NavigationSurface(
    target: NavTarget,
    modal: Boolean,
    onBack: () -> Unit,
    content: @Composable (Modifier) -> Unit,
) {
    val reduced = LocalReducedMotion.current
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
    var preview by remember(target, modal) { mutableFloatStateOf(0f) }
    key(target, modal) {
        PredictiveBackHandler(enabled = !modal && target.destination != Destination.Home) { events ->
            commitBack(events.map { it.progress }, { preview = it }, onBack)
        }
    }

    // Keep only the last tab's drawing for the crossfade. Never keep an
    // outgoing composition (including its dialogs, input and page callbacks).
    val first = rememberGraphicsLayer()
    val second = rememberGraphicsLayer()
    val previous = remember { PreviousSurface(target) }
    val motion = remember(target, reduced) { previous.target.motionTo(target, reduced) }
    val index = remember(target) { 1 - previous.layer }
    val current = if (index == 0) first else second
    val outgoing = if (index == 0) second else first
    SideEffect {
        previous.target = target
        previous.layer = index
    }
    // Between tab destinations only the page moves. The tab bar stays put.
    val pageOnly = remember(target) { previous.target.tab != null && target.tab != null }
    val progress = remember(target, reduced) { Animatable(if (motion == Motion.None) 1f else 0f) }
    LaunchedEffect(progress) {
        if (progress.value < 1f) progress.animateTo(1f, tween(motion.duration))
    }
    fun Modifier.travel(entering: Boolean, leaving: Boolean) = graphicsLayer {
        val remaining = if (entering) 1f - progress.value else 0f
        val gesture = if (leaving && !reduced) preview else 0f
        alpha = (if (motion == Motion.Tab) 1f else 1f - remaining) * (1f - gesture * .15f)
        translationX = direction * size.width * (motion.offset * remaining + .08f * gesture)
    }
    val page = Modifier.travel(entering = pageOnly, leaving = target.tab != null).drawWithContent {
        val fraction = progress.value
        if (motion == Motion.Tab && fraction < 1f) {
            outgoing.alpha = 1f - fraction
            drawLayer(outgoing)
        }
        if (target.tab != null && !reduced) {
            current.record { this@drawWithContent.drawContent() }
            current.alpha = if (motion == Motion.Tab) fraction else 1f
            drawLayer(current)
        } else {
            drawContent()
        }
    }
    Box(Modifier.fillMaxSize().travel(entering = !pageOnly, leaving = target.tab == null)) { content(page) }
}

private class PreviousSurface(var target: NavTarget, var layer: Int = 0)

@Composable
internal fun TabBar(tab: Tab, select: (Tab) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val reduced = LocalReducedMotion.current
    val position by animateFloatAsState(tab.ordinal.toFloat(), tween(if (reduced) 0 else STANDARD_MS))
    val fontScale = LocalDensity.current.fontScale
    Column(Modifier.navigationBarsPadding()) {
        HorizontalDivider(color = colors.outlineVariant)
        BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            val compact = maxWidth < 340.dp || fontScale > 1.15f
            val gap = 10.dp
            Row(
                Modifier.padding(horizontal = Layout.gutter(maxWidth))
                    .padding(top = 8.dp, bottom = 10.dp).widthIn(max = 680.dp)
                    .fillMaxWidth().selectableGroup().drawBehind {
                        val space = gap.toPx()
                        val width = (size.width - 2 * space) / 3
                        val step = if (layoutDirection == LayoutDirection.Rtl) 2 - position else position
                        drawRoundRect(
                            colors.primaryContainer, Offset(step * (width + space), 0f),
                            Size(width, size.height), CornerRadius(size.height / 2),
                        )
                    },
                horizontalArrangement = Arrangement.spacedBy(gap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Tab.entries.forEach { item ->
                    val selected = item == tab
                    val tint = if (selected) colors.primary else colors.onSurfaceVariant
                    val icon = when (item) {
                        Tab.Home -> VersoIcons.Home
                        Tab.Library -> VersoIcons.Library
                        Tab.Notes -> VersoIcons.Notes
                    }
                    Box(
                        Modifier.weight(1f).heightIn(min = Layout.touchTarget)
                            .selectable(selected, role = Role.Tab) { select(item) },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (compact) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(icon, null, tint = tint)
                                Text(tr(item.label), color = tint, style = MaterialTheme.typography.labelSmall)
                            }
                        } else {
                            Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(icon, null, tint = tint)
                                Text(tr(item.label), color = tint, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
        }
    }
}

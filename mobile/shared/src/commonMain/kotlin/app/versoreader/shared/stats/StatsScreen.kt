package app.versoreader.shared.stats

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.versoreader.shared.LocalReducedMotion
import app.versoreader.shared.core.StatsBar
import app.versoreader.shared.core.StatsBook
import app.versoreader.shared.core.StatsBookFilter
import app.versoreader.shared.core.StatsCalendar
import app.versoreader.shared.core.StatsCalendarDay
import app.versoreader.shared.core.StatsCalendarKind
import app.versoreader.shared.core.StatsGoalKind
import app.versoreader.shared.core.StatsOverview
import app.versoreader.shared.core.StatsSpan
import app.versoreader.shared.core.Strings
import app.versoreader.shared.design.VersoChoices
import app.versoreader.shared.design.VersoFilterChip
import app.versoreader.shared.design.VersoRow
import app.versoreader.shared.design.VersoScreenHeader
import app.versoreader.shared.design.VersoSwap
import app.versoreader.shared.design.motionMillis
import app.versoreader.shared.i18n.LocalStrings
import app.versoreader.shared.i18n.tr
import app.versoreader.shared.ui.VersoIcons as LegacyIcons
import app.versoreader.shared.design.VersoIcons as DesignIcons
import kotlin.math.abs

/** What the Stats screen asks of its view model. */
class StatsActions(
    val onBack: () -> Unit,
    val onRetry: () -> Unit,
    val onTab: (StatsTab) -> Unit,
    val onSpan: (StatsSpan) -> Unit,
    val onOlder: () -> Unit,
    val onNewer: () -> Unit,
    val onMetric: (StatsMetric) -> Unit,
    val onDrill: (StatsBar, Int, Int) -> Unit,
    val onCalendarKind: (StatsCalendarKind) -> Unit,
    val onCalendarUnit: (StatsCalendarUnit) -> Unit,
    val onCalendarStep: (Boolean) -> Unit,
    val onCalendarMonth: (String) -> Unit,
    val onCalendarTitle: () -> Unit,
    val onYear: (Int) -> Unit,
    val onDay: (String) -> Unit,
    val onDayDismiss: () -> Unit,
    val onDayGroup: (StatsDayGroup) -> Unit,
    val onDayBook: (String) -> Unit,
    val onBookFilter: (StatsBookFilter) -> Unit,
    val onBook: (StatsBook) -> Unit,
    val onBookDismiss: () -> Unit,
    val onMenu: () -> Unit,
    val onEditGoal: () -> Unit,
    val onInfo: () -> Unit,
    val onAskReset: () -> Unit,
    val onResetDismiss: () -> Unit,
    val onResetConfirm: () -> Unit,
    val onGoalChoice: (StatsGoalChoice) -> Unit,
    val onGoalStep: (Boolean) -> Unit,
    val onGoalDone: () -> Unit,
    val onGoalDismiss: () -> Unit,
    val onSheetDismiss: () -> Unit,
    val onNoticeShown: (Long) -> Unit,
)

/** Reading statistics: Overview's period figures and Books, over one options menu. */
@Composable
fun StatsScreen(state: StatsUiState, actions: StatsActions) {
    val overviewList = rememberLazyListState()
    val booksList = rememberLazyListState()
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        VersoScreenHeader(
            title = tr("stats-title"),
            backLabel = tr("library-back"),
            onBack = actions.onBack,
            actions = {
                IconButton(onClick = actions.onMenu) {
                    Icon(DesignIcons.More, contentDescription = tr("stats-menu"))
                }
            },
        )
        StatsTabs(state.tab, actions.onTab)
        when (state.tab) {
            StatsTab.Overview -> OverviewTab(state, actions, overviewList)
            StatsTab.Calendar -> CalendarTab(state, actions)
            StatsTab.Books -> BooksTab(state, actions, booksList)
        }
    }
    state.detail?.let { BookDialog(it, actions.onBookDismiss) }
}

/** The tabs, with one underline that slides to the chosen one; tap-only, as the prototype. */
@Composable
private fun StatsTabs(selected: StatsTab, onTab: (StatsTab) -> Unit) {
    val reduced = LocalReducedMotion.current
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().selectableGroup()) {
            StatsTab.entries.forEach { tab ->
                val active = tab == selected
                Column(
                    modifier = Modifier.weight(1f).selectable(active, role = Role.Tab) { onTab(tab) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.heightIn(min = 44.dp).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text(
                            tr(tab.labelId),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = if (active) colors.primary else colors.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                    val fraction by animateFloatAsState(if (active) 1f else 0f, tween(motionMillis(reduced)), label = "statsTab")
                    Box(Modifier.fillMaxWidth(fraction).height(3.dp).background(colors.primary))
                }
            }
        }
        HorizontalDivider(color = colors.outlineVariant)
    }
}

@Composable
private fun OverviewTab(state: StatsUiState, actions: StatsActions, listState: LazyListState) {
    val strings = LocalStrings.current
    val overview = state.overview
    LaunchedEffect(state.scrollToken) {
        if (state.scrollToken > 0) listState.scrollToItem(0)
    }
    LaunchedEffect(state.restoreScroll?.token) {
        state.restoreScroll?.let { listState.scrollToItem(it.index, it.offset) }
    }
    when {
        overview == null && state.loadFailed -> LoadFailed(actions.onRetry)
        overview == null -> Box(Modifier.fillMaxSize())
        else -> LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            if (overview.empty) {
                item(key = "empty") {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            tr("stats-empty-title"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            tr("stats-empty-note"),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
            } else {
                item(key = "spans") {
                    val labels = spanChoices.associateWith { tr(it.labelId) }
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        VersoChoices(spanChoices, state.span, { labels.getValue(it) }, actions.onSpan)
                    }
                }
                item(key = "period") { PeriodStepper(state, overview, actions) }
                item(key = "card") {
                    PeriodSwap(overview) { ChartCard(it, state.metric, actions, listState) }
                }
                item(key = "figures") {
                    PeriodSwap(overview) { Figures(it, strings) }
                }
            }
            item(key = "goal") { GoalArea(overview, actions.onEditGoal) }
            if (!overview.empty) {
                if (overview.habits.sessions > 0) {
                    item(key = "habits") { Habits(overview, strings) }
                    item(key = "records") { Records(overview, strings) }
                } else {
                    item(key = "no-reading") {
                        Text(
                            tr("stats-no-reading"),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
                        )
                    }
                }
            }
        }
    }
}

/** A step's chevron, mirrored where the reading direction runs the other way. */
@Composable
private fun StepIcon(icon: ImageVector, label: String) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Icon(icon, label, Modifier.graphicsLayer { scaleX = if (rtl) -1f else 1f })
}

/** The period's title between Older and Newer; All time has no steps. */
@Composable
private fun PeriodStepper(state: StatsUiState, overview: StatsOverview, actions: StatsActions) {
    val strings = LocalStrings.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (state.span != StatsSpan.AllTime) {
            IconButton(onClick = actions.onOlder, enabled = overview.hasOlder) {
                StepIcon(LegacyIcons.ChevronLeft, tr("stats-older"))
            }
        }
        Text(
            strings.periodTitle(overview),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f),
        )
        if (state.span != StatsSpan.AllTime) {
            IconButton(onClick = actions.onNewer, enabled = overview.hasNewer) {
                StepIcon(LegacyIcons.ChevronRight, tr("stats-newer"))
            }
        }
    }
}

/** The big figure, how it compares with the period before, the bars and the metric. */
@Composable
private fun ChartCard(overview: StatsOverview, metric: StatsMetric, actions: StatsActions, listState: LazyListState) {
    val strings = LocalStrings.current
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 16.dp)) {
            Text(
                strings.amountText(metric, overview.amount(metric)),
                style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                strings.comparison(overview, metric),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )
            Chart(overview, metric) { bar ->
                actions.onDrill(bar, listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
            }
            val labels = metrics.associateWith { tr(it.labelId) }
            Box(Modifier.padding(top = 8.dp)) {
                VersoChoices(metrics, metric, { labels.getValue(it) }, actions.onMetric)
            }
        }
    }
}

/** The bars of the period, with the goal line on a week counted in the goal's kind. */
@Composable
private fun Chart(overview: StatsOverview, metric: StatsMetric, onDrill: (StatsBar) -> Unit) {
    val strings = LocalStrings.current
    val colors = MaterialTheme.colorScheme
    val goal = overview.goal
    val goalLine = if (
        overview.span == StatsSpan.Week && goal.target > 0 &&
        ((goal.kind == StatsGoalKind.Time && metric == StatsMetric.Time) ||
            (goal.kind == StatsGoalKind.Pages && metric == StatsMetric.Pages))
    ) {
        goal.target.toLong()
    } else {
        null
    }
    val amounts = overview.bars.map { it.amount(metric) }
    val peak = maxOf(1L, goalLine ?: 0L, amounts.maxOrNull() ?: 0L)
    val chartTitle = when (overview.span) {
        StatsSpan.Week -> "stats-chart-daily"
        StatsSpan.Month -> "stats-chart-weekly"
        StatsSpan.Year -> "stats-chart-monthly"
        StatsSpan.AllTime -> "stats-chart-yearly"
    }
    // Room for the labels and the value grows with the font, so nothing clips at large text.
    val fontScale = LocalDensity.current.fontScale.coerceIn(1f, 2f)
    val labelArea = 18.dp * fontScale
    Box(
        Modifier.fillMaxWidth().padding(top = 12.dp).height(BarArea + labelArea + 16.dp * fontScale)
            .semantics { contentDescription = strings.t(chartTitle) },
    ) {
        if (goalLine != null) {
            Canvas(Modifier.fillMaxSize()) {
                val y = size.height - labelArea.toPx() - BarArea.toPx() * goalLine.toFloat() / peak
                drawLine(
                    color = colors.primary.copy(alpha = 0.6f),
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 4f)),
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            overview.bars.forEach { bar ->
                val amount = bar.amount(metric)
                val future = bar.firstDay > overview.todayDay
                val description = "${strings.date(bar.firstDay)} · ${strings.amountText(metric, amount)}"
                Column(
                    modifier = Modifier.weight(1f).fillMaxHeight()
                        .clickable(enabled = !future, role = Role.Button) { onDrill(bar) }
                        .semantics { contentDescription = description },
                    verticalArrangement = Arrangement.Bottom,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (overview.span == StatsSpan.Week && amount > 0) {
                        Text(
                            amount.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.primary,
                            maxLines = 1,
                            // The bar's description already says this; the drawing itself is silent.
                            modifier = Modifier.clearAndSetSemantics {},
                        )
                    }
                    val height = (BarArea * (amount.toFloat() / peak.toFloat())).coerceAtLeast(3.dp)
                    Box(
                        Modifier.fillMaxWidth(0.55f).height(height)
                            .background(colors.primary.copy(alpha = if (future) 0.38f else 1f), RoundedCornerShape(topStart = 9.dp, topEnd = 9.dp)),
                    )
                    Text(
                        strings.barLabel(overview.span, bar.firstDay, bar.lastDay),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        modifier = Modifier.height(labelArea).padding(top = 3.dp).clearAndSetSemantics {},
                    )
                }
            }
        }
    }
}

private val BarArea = 88.dp

/** The period's figures: days read, its average, pages, sessions, finishes and pace. */
@Composable
private fun Figures(overview: StatsOverview, strings: Strings) {
    val cells = buildList {
        add(tr("stats-days-read") to overview.daysRead.toString())
        add(
            tr("stats-avg-day") to if (overview.daysRead == 0) {
                "—"
            } else {
                strings.duration((overview.secsPerReadingDay + 30) / 60)
            },
        )
        add(tr("stats-pages-read") to overview.totals.pages.toString())
        add(tr("stats-sessions-label") to overview.habits.sessions.toString())
        add(tr("stats-books-finished") to overview.booksFinished.toString())
        add(
            tr("stats-pace") to (overview.totals.wordsPerMin?.let {
                strings.fmt("stats-pace-wpm", mapOf("wpm" to it.toString()))
            } ?: "—"),
        )
    }
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        cells.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { (label, value) -> Figure(label, value, Modifier.weight(1f)) }
                if (row.size == 1) Box(modifier = Modifier.weight(1f))
            }
        }
    }
}

/** The daily goal and its way in, today's progress, and the streaks. */
@Composable
private fun GoalArea(overview: StatsOverview, onEditGoal: () -> Unit) {
    val strings = LocalStrings.current
    val goal = overview.goal
    val hasGoal = goal.target > 0
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        VersoRow(title = tr("stats-daily-goal"), hint = goalHint(overview, strings), onClick = onEditGoal)
        if (hasGoal) {
            val done = if (goal.kind == StatsGoalKind.Time) overview.today.minutes else overview.today.pages
            LinearProgressIndicator(
                progress = { (done.toFloat() / goal.target).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                gapSize = 0.dp,
                drawStopIndicator = {},
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Figure(tr("stats-current-streak"), strings.count("stats-days", overview.currentStreak.toLong()), Modifier.weight(1f))
            Figure(tr("stats-longest-streak"), strings.count("stats-days", overview.longestStreak.toLong()), Modifier.weight(1f))
        }
    }
}

private fun goalHint(overview: StatsOverview, strings: Strings): String {
    val goal = overview.goal
    if (goal.target == 0) return strings.t("stats-goal-set-hint")
    val met = if (overview.goalMetToday) " · ${strings.t("stats-goal-met")}" else ""
    return if (goal.kind == StatsGoalKind.Time) {
        strings.fmt(
            "stats-goal-today-time",
            mapOf("done" to strings.duration(overview.today.minutes), "goal" to strings.duration(goal.minutes.toLong())),
        ) + met
    } else {
        strings.fmt(
            "stats-goal-today-pages",
            mapOf("done" to overview.today.pages.toString(), "goal" to goal.pages.toString()),
        ) + met
    }
}

/** Average and longest session, when sessions start, and the weekdays they land on. */
@Composable
private fun Habits(overview: StatsOverview, strings: Strings) {
    val habits = overview.habits
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        SectionTitle(tr("stats-habits"))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Figure(tr("finish-average-session"), strings.duration((habits.averageSessionSecs + 30) / 60), Modifier.weight(1f))
            Figure(tr("stats-longest-session"), strings.duration((habits.longestSessionSecs + 30) / 60), Modifier.weight(1f))
        }
        Text(
            tr("stats-by-start"),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.padding(top = 16.dp, bottom = 4.dp),
        )
        val starts = listOf(
            tr("stats-morning") to habits.morningSecs,
            tr("stats-afternoon") to habits.afternoonSecs,
            tr("stats-evening") to habits.eveningSecs,
            tr("stats-night") to habits.nightSecs,
        )
        RhythmRows(starts, strings)
        Text(
            tr("stats-by-weekday"),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.padding(top = 16.dp, bottom = 4.dp),
        )
        // Monday first, as the model's weekday series is.
        val weekdayIds = listOf(
            "stats-weekday-short-1", "stats-weekday-short-2", "stats-weekday-short-3", "stats-weekday-short-4",
            "stats-weekday-short-5", "stats-weekday-short-6", "stats-weekday-short-7",
        )
        val weekdays = weekdayIds.mapIndexed { index, id ->
            tr(id) to habits.weekdaySecs.getOrElse(index) { 0L }
        }
        RhythmRows(weekdays, strings)
    }
}

/** Rows of label, a bar against the group's tallest, and the time. */
@Composable
private fun RhythmRows(rows: List<Pair<String, Long>>, strings: Strings) {
    val peak = maxOf(1L, rows.maxOfOrNull { it.second } ?: 0L)
    rows.forEach { (label, secs) ->
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, Modifier.width(72.dp), style = MaterialTheme.typography.bodySmall, maxLines = 1)
            LinearProgressIndicator(
                progress = { secs.toFloat() / peak },
                modifier = Modifier.weight(1f),
                gapSize = 0.dp,
                drawStopIndicator = {},
            )
            Text(strings.duration((secs + 30) / 60), style = MaterialTheme.typography.bodySmall, maxLines = 1)
        }
    }
}

/** The whole history's most-read day, month and year. */
@Composable
private fun Records(overview: StatsOverview, strings: Strings) {
    val habits = overview.habits
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        SectionTitle(tr("stats-records"))
        Text(
            tr("stats-records-note"),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        habits.bestDay?.let { RecordsRow(strings.date(it), strings.duration((habits.bestDaySecs + 30) / 60)) }
        habits.bestMonth?.let { day ->
            val parsed = CivilDay.parse(day)
            val label = if (parsed != null) {
                strings.fmt(
                    "stats-period-month",
                    mapOf("month" to strings.t("stats-month-long-${parsed.month}"), "year" to parsed.year.toString()),
                )
            } else {
                day
            }
            RecordsRow(label, strings.duration((habits.bestMonthSecs + 30) / 60))
        }
        habits.bestYear?.let { RecordsRow(it.toString(), strings.duration((habits.bestYearSecs + 30) / 60)) }
    }
}

@Composable
private fun RecordsRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 16.dp, bottom = 4.dp),
    )
}

@Composable
private fun LoadFailed(onRetry: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(tr("stats-load-failed"), color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(onClick = onRetry) { Text(tr("stats-retry")) }
    }
}

/** Fades to a new period; a refresh of the same one settles in place. */
@Composable
private fun PeriodSwap(overview: StatsOverview, content: @Composable (StatsOverview) -> Unit) {
    VersoSwap(
        target = overview,
        modifier = Modifier.fillMaxWidth(),
        contentKey = { it.span to it.firstDay to it.lastDay },
        content = content,
    )
}

private val spanChoices = listOf(StatsSpan.Week, StatsSpan.Month, StatsSpan.Year, StatsSpan.AllTime)
private val metrics = listOf(StatsMetric.Time, StatsMetric.Pages, StatsMetric.Sessions)

internal val StatsSpan.labelId: String
    get() = when (this) {
        StatsSpan.Week -> "stats-span-week"
        StatsSpan.Month -> "stats-span-month"
        StatsSpan.Year -> "stats-span-year"
        StatsSpan.AllTime -> "stats-span-all-time"
    }

@Composable
private fun Figure(label: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier = modifier, shape = RoundedCornerShape(12.dp)) {
        Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun BooksTab(state: StatsUiState, actions: StatsActions, listState: LazyListState) {
    val strings = LocalStrings.current
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp),
    ) {
        item(key = "filters") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                VersoFilterChip(
                    label = tr("stats-filter-all"),
                    selected = state.bookFilter == StatsBookFilter.All,
                    onClick = { actions.onBookFilter(StatsBookFilter.All) },
                )
                VersoFilterChip(
                    label = tr("stats-filter-finished"),
                    selected = state.bookFilter == StatsBookFilter.Finished,
                    onClick = { actions.onBookFilter(StatsBookFilter.Finished) },
                )
            }
        }
        val books = state.books
        if (books != null && books.isEmpty()) {
            item(key = "books-empty") {
                Text(
                    tr(if (state.bookFilter == StatsBookFilter.All) "stats-books-empty-all" else "stats-books-empty-finished"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }
        items(books.orEmpty(), key = { "book:" + it.bookId }) { book ->
            BookRow(book, strings) { actions.onBook(book) }
            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
        }
    }
}

@Composable
private fun BookRow(book: StatsBook, strings: Strings, onClick: () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp)) {
        Text(
            book.title.ifBlank { tr("stats-untitled") },
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (book.authors.isNotBlank()) {
            Text(
                book.authors,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            strings.fmt(
                "stats-book-line",
                mapOf("duration" to strings.duration(book.totals.minutes), "pages" to strings.count("stats-pages", book.totals.pages)),
            ) + (book.finishedDays.lastOrNull()?.let { " · " + tr("stats-filter-finished") + " " + strings.date(it) } ?: ""),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** One book's reading: totals, sessions, days and the dates it was finished. */
@Composable
private fun BookDialog(book: StatsBook, onDismiss: () -> Unit) {
    val strings = LocalStrings.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(book.title.ifBlank { tr("stats-untitled") }) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (book.authors.isNotBlank()) {
                    Text(book.authors, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                DetailLine(tr("stats-time-read"), strings.duration(book.totals.minutes))
                DetailLine(tr("stats-pages-read"), book.totals.pages.toString())
                DetailLine(tr("stats-sessions-label"), book.sessions.toString())
                DetailLine(tr("stats-days-read"), book.daysRead.toString())
                book.firstReadDay?.let { DetailLine(tr("stats-first-read"), strings.date(it)) }
                book.lastReadDay?.let { DetailLine(tr("stats-last-read"), strings.date(it)) }
                if (book.finished) {
                    val finished = book.finishedDays.joinToString(", ") { strings.date(it) }
                    DetailLine(tr("stats-finished"), finished.ifEmpty { tr("stats-finished-unknown") })
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr("common-done")) } },
    )
}

@Composable
private fun DetailLine(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (value.isNotEmpty()) Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

private val calendarKinds = listOf(StatsCalendarKind.Month, StatsCalendarKind.Year)
private val calendarUnits = listOf(StatsCalendarUnit.Time, StatsCalendarUnit.Pages)

/** The Calendar tab: a month grid or a year heatmap, over the month's most-read books. */
@Composable
private fun CalendarTab(state: StatsUiState, actions: StatsActions) {
    val calendar = state.calendar
    when {
        calendar == null && state.loadFailed -> LoadFailed(actions.onRetry)
        calendar == null -> Box(Modifier.fillMaxSize())
        else -> LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            item(key = "calendar") { CalendarSection(state, calendar, actions) }
        }
    }
}

@Composable
private fun CalendarSection(state: StatsUiState, calendar: StatsCalendar, actions: StatsActions) {
    val strings = LocalStrings.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val goalTarget = (state.goal ?: state.overview?.goal)?.target ?: 0
    Column(
        modifier = Modifier.fillMaxWidth().pointerInput(state.calendarKind, rtl) {
            var travelled = 0f
            detectHorizontalDragGestures(
                onDragStart = { travelled = 0f },
                onHorizontalDrag = { _, drag -> travelled += drag },
                onDragEnd = {
                    // A side swipe steps a period; a vertical drag never starts this gesture.
                    if (abs(travelled) >= 55.dp.toPx()) {
                        actions.onCalendarStep(if (rtl) travelled > 0f else travelled < 0f)
                    }
                },
            )
        },
    ) {
        Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            val labels = calendarKinds.associateWith { tr(it.labelId) }
            VersoChoices(calendarKinds, state.calendarKind, { labels.getValue(it) }, actions.onCalendarKind)
        }
        VersoSwap(
            target = calendar,
            direction = state.calendarStep,
            contentKey = { it.kind to it.firstDay },
        ) { shown ->
            Column(Modifier.fillMaxWidth()) {
                CalendarStepper(shown, strings, actions)
                CalendarTotal(shown, state.calendarUnit, actions)
                when (shown.kind) {
                    StatsCalendarKind.Month ->
                        MonthGrid(shown, state.overview?.todayDay, state.calendarUnit, actions.onDay)
                    StatsCalendarKind.Year ->
                        YearHeatmap(shown, state.overview?.todayDay, actions.onCalendarMonth)
                }
                CalendarLegend(showGoal = shown.kind == StatsCalendarKind.Month && goalTarget > 0)
                if (shown.kind == StatsCalendarKind.Month && shown.books.isNotEmpty()) {
                    Box(Modifier.padding(horizontal = 16.dp)) { SectionTitle(tr("stats-calendar-books")) }
                    shown.books.take(3).forEach { book ->
                        StatsReadingRow(
                            title = book.title,
                            sub = strings.count("stats-sessions", book.sessions.toLong()),
                            minutes = book.totals.minutes,
                            pages = null,
                        ) { actions.onBook(book) }
                    }
                }
            }
        }
    }
}

/** The shown period between Older and Newer; its title opens the jump-to-year sheet. */
@Composable
private fun CalendarStepper(calendar: StatsCalendar, strings: Strings, actions: StatsActions) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = { actions.onCalendarStep(false) }, enabled = calendar.hasOlder) {
            StepIcon(LegacyIcons.ChevronLeft, tr("stats-older"))
        }
        TextButton(onClick = actions.onCalendarTitle, modifier = Modifier.weight(1f)) {
            Text(
                strings.calendarTitle(calendar),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Icon(
                LegacyIcons.ChevronRight,
                contentDescription = null,
                modifier = Modifier.padding(start = 4.dp).size(18.dp).rotate(90f),
            )
        }
        IconButton(onClick = { actions.onCalendarStep(true) }, enabled = calendar.hasNewer) {
            StepIcon(LegacyIcons.ChevronRight, tr("stats-newer"))
        }
    }
}

/** The period's reading and the measure its figures are counted in. */
@Composable
private fun CalendarTotal(calendar: StatsCalendar, unit: StatsCalendarUnit, actions: StatsActions) {
    val strings = LocalStrings.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            strings.calendarTotal(calendar.days),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
        )
        // The chips keep their own width, so the total beside them keeps its room.
        Box(Modifier.widthIn(max = 200.dp)) {
            val labels = calendarUnits.associateWith { tr(it.labelId) }
            VersoChoices(calendarUnits, unit, { labels.getValue(it) }, actions.onCalendarUnit)
        }
    }
}

/** A month as a Monday-first grid: a cell per day, shaded by what it read. */
@Composable
private fun MonthGrid(calendar: StatsCalendar, today: String?, unit: StatsCalendarUnit, onDay: (String) -> Unit) {
    val strings = LocalStrings.current
    val cells = buildList<StatsCalendarDay?> {
        repeat(calendar.lead) { add(null) }
        addAll(calendar.days)
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth()) {
            for (weekday in 1..7) {
                Text(
                    strings.t("stats-weekday-narrow-$weekday"),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                )
            }
        }
        Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            cells.chunked(7).forEach { week ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    week.forEach { day ->
                        if (day == null) {
                            Box(Modifier.weight(1f))
                        } else {
                            DayCell(day, today, unit, Modifier.weight(1f)) { onDay(day.day) }
                        }
                    }
                    repeat(7 - week.size) { Box(Modifier.weight(1f)) }
                }
            }
        }
    }
}

/** One day: its number over its figure, its shade, a met goal marked and today outlined. */
@Composable
private fun DayCell(
    day: StatsCalendarDay,
    today: String?,
    unit: StatsCalendarUnit,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val strings = LocalStrings.current
    val colors = MaterialTheme.colorScheme
    val future = today != null && day.day > today
    val amount = day.totals.calendarAmount(unit)
    val number = CivilDay.parse(day.day)?.day ?: return
    val foreground = if (day.shade >= 3) colors.onPrimary else colors.onSurface
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = modifier
            .heightIn(min = 52.dp)
            .clip(shape)
            .background(shadeColor(day.shade))
            .then(if (day.day == today) Modifier.border(2.dp, colors.onSurface, shape) else Modifier)
            .alpha(if (future) 0.32f else 1f)
            .clickable(enabled = !future, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = strings.calendarDayLabel(day, unit) },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                number.toString(),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = foreground,
                modifier = Modifier.clearAndSetSemantics {},
            )
            Text(
                if (amount > 0) amount.toString() else "",
                style = MaterialTheme.typography.labelSmall,
                color = foreground,
                maxLines = 1,
                modifier = Modifier.clearAndSetSemantics {},
            )
        }
        if (day.goalMet) {
            Text(
                "✓",
                color = foreground,
                fontSize = 10.sp,
                modifier = Modifier.align(Alignment.TopEnd).padding(end = 3.dp, top = 1.dp).clearAndSetSemantics {},
            )
        }
    }
}

/** A year as twelve month cells, each a mini grid of its days, shaded the same way. */
@Composable
private fun YearHeatmap(calendar: StatsCalendar, today: String?, onMonth: (String) -> Unit) {
    val months = calendar.days.groupBy { CivilDay.parse(it.day)?.month ?: 0 }.values.toList()
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        months.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                row.forEach { days -> MonthHeatCell(days, today, onMonth) }
                repeat(3 - row.size) { Box(Modifier.weight(1f)) }
            }
        }
    }
}

/** One month of the year heatmap: its name over a square per day; a tap opens the month. */
@Composable
private fun RowScope.MonthHeatCell(days: List<StatsCalendarDay>, today: String?, onMonth: (String) -> Unit) {
    val strings = LocalStrings.current
    val first = days.firstOrNull() ?: return
    val day = CivilDay.parse(first.day) ?: return
    val future = today != null && first.day > today
    val total = days.sumOf { it.totals.minutes }
    val label = strings.fmt(
        "stats-period-month",
        mapOf("month" to strings.t("stats-month-long-${day.month}"), "year" to day.year.toString()),
    )
    Column(
        modifier = Modifier.weight(1f)
            .clickable(enabled = !future, role = Role.Button) { onMonth(first.day) }
            .alpha(if (future) 0.32f else 1f)
            .semantics { contentDescription = "$label · ${strings.duration(total)}" },
    ) {
        Text(
            strings.t("stats-month-short-${day.month}"),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.clearAndSetSemantics {},
        )
        val cells = buildList<StatsCalendarDay?> {
            repeat(first.weekday) { add(null) }
            addAll(days)
        }
        Column(Modifier.padding(top = 5.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            cells.chunked(7).forEach { week ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    week.forEach { cell ->
                        Box(
                            Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(3.dp))
                                .background(if (cell == null) Color.Transparent else shadeColor(cell.shade)),
                        )
                    }
                    repeat(7 - week.size) { Box(Modifier.weight(1f).aspectRatio(1f)) }
                }
            }
        }
    }
}

/** Less to more, and what the check on a day means. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CalendarLegend(showGoal: Boolean) {
    val colors = MaterialTheme.colorScheme
    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(tr("stats-calendar-less"), style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
        Row(Modifier.align(Alignment.CenterVertically), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            for (shade in 0..3) {
                Box(Modifier.size(13.dp).clip(RoundedCornerShape(3.dp)).background(shadeColor(shade)))
            }
        }
        Text(tr("stats-calendar-more"), style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
        if (showGoal) {
            Text(
                "· ✓ " + tr("stats-goal-met"),
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
            )
        }
    }
}

/** A calendar cell's fill for the model's 0 (not read) to 3 (most) shade. */
@Composable
private fun shadeColor(shade: Int): Color {
    val colors = MaterialTheme.colorScheme
    return when (shade) {
        0 -> colors.onSurface.copy(alpha = 0.05f)
        1 -> colors.surfaceVariant
        2 -> colors.primary.copy(alpha = 0.32f)
        else -> colors.primary
    }
}

/**
 * A statistics row: a title over a sub line, with its time over its pages at
 * the end. The calendar's books, a day's sessions and its by-book sums use it.
 */
@Composable
internal fun StatsReadingRow(
    title: String,
    sub: String,
    minutes: Long,
    pages: Long?,
    inset: Dp = 16.dp,
    onClick: () -> Unit,
) {
    val strings = LocalStrings.current
    Row(
        modifier = Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = inset, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                title.ifBlank { tr("stats-untitled") },
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (sub.isNotEmpty()) {
                Text(
                    sub,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(strings.duration(minutes), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            if (pages != null) {
                Text(
                    strings.count("stats-pages", pages),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

package app.versoreader.shared.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.versoreader.shared.core.StatsBook
import app.versoreader.shared.core.StatsBookFilter
import app.versoreader.shared.core.StatsGoalKind
import app.versoreader.shared.core.StatsOverview
import app.versoreader.shared.core.StatsSpan
import app.versoreader.shared.core.StatsTotals
import app.versoreader.shared.core.Strings
import app.versoreader.shared.design.VersoSwap
import app.versoreader.shared.i18n.LocalStrings
import app.versoreader.shared.i18n.tr
import app.versoreader.shared.ui.VersoIcons

/** What the Stats screen asks of its view model. */
class StatsActions(
    val onBack: () -> Unit,
    val onRetry: () -> Unit,
    val onSpan: (StatsSpan) -> Unit,
    val onOlder: () -> Unit,
    val onNewer: () -> Unit,
    val onBookFilter: (StatsBookFilter) -> Unit,
    val onBook: (StatsBook) -> Unit,
    val onBookDismiss: () -> Unit,
    val onEditGoal: () -> Unit,
    val onGoalKind: (StatsGoalKind) -> Unit,
    val onGoalValue: (Int) -> Unit,
    val onGoalSave: () -> Unit,
    val onGoalDismiss: () -> Unit,
    val onGoalSaveFailedShown: () -> Unit,
)

/** One scrolling screen: the period's totals and chart, streaks, today against the goal, and the books. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsScreen(state: StatsUiState, actions: StatsActions) {
    val strings = LocalStrings.current
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(state.goalSaveFailed) {
        if (!state.goalSaveFailed) return@LaunchedEffect
        snackbar.showSnackbar(strings.t("stats-goal-save-error"))
        actions.onGoalSaveFailedShown()
    }
    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(tr("stats-title")) },
                navigationIcon = {
                    IconButton(onClick = actions.onBack) {
                        Icon(VersoIcons.ArrowBack, contentDescription = tr("library-back"))
                    }
                },
            )
        },
    ) { padding ->
        val overview = state.overview
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            when {
                overview == null && state.loadFailed -> LoadFailed(actions.onRetry)
                overview == null -> {}
                overview.empty -> EmptyStats()
                else -> StatsContent(state, overview, actions)
            }
        }
    }
    state.detail?.let { BookDialog(it, actions.onBookDismiss) }
    state.goalDraft?.let { GoalDialog(it, actions) }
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

@Composable
private fun EmptyStats() {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(tr("stats-empty-title"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(
            tr("stats-empty-note"),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StatsContent(state: StatsUiState, overview: StatsOverview, actions: StatsActions) {
    val strings = LocalStrings.current
    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 24.dp)) {
        item(key = "spans") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                spanChoices.forEach { (span, id) ->
                    FilterChip(selected = state.span == span, onClick = { actions.onSpan(span) }, label = { Text(tr(id)) })
                }
            }
        }
        item(key = "period") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = actions.onOlder, enabled = overview.hasOlder) {
                    Icon(VersoIcons.ChevronLeft, contentDescription = tr("stats-older"))
                }
                Text(
                    strings.periodTitle(overview),
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = actions.onNewer, enabled = overview.hasNewer) {
                    Icon(VersoIcons.ChevronRight, contentDescription = tr("stats-newer"))
                }
            }
        }
        // Only what belongs to the period swaps, so the list keeps its place and
        // Older and Newer stay under the finger.
        item(key = "totals") { PeriodSwap(overview) { Totals(it, strings) } }
        item(key = "chart") { PeriodSwap(overview) { Chart(it, strings) } }
        item(key = "streaks") { Streaks(overview) }
        item(key = "today") { Today(overview, actions.onEditGoal) }
        item(key = "books-header") {
            Column(modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp)) {
                Text(tr("stats-books"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                    FilterChip(
                        selected = state.bookFilter == StatsBookFilter.All,
                        onClick = { actions.onBookFilter(StatsBookFilter.All) },
                        label = { Text(tr("stats-filter-all")) },
                    )
                    FilterChip(
                        selected = state.bookFilter == StatsBookFilter.Finished,
                        onClick = { actions.onBookFilter(StatsBookFilter.Finished) },
                        label = { Text(tr("stats-filter-finished")) },
                    )
                }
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

private val spanChoices = listOf(
    StatsSpan.Week to "stats-span-week",
    StatsSpan.Month to "stats-span-month",
    StatsSpan.Year to "stats-span-year",
    StatsSpan.AllTime to "stats-span-all-time",
)

@Composable
private fun Totals(overview: StatsOverview, strings: Strings) {
    val pace = overview.totals.wordsPerMin
    val cells = buildList {
        add(tr("stats-time-read") to strings.duration(overview.totals.minutes))
        add(tr("stats-pages-read") to overview.totals.pages.toString())
        add(tr("stats-days-read") to overview.daysRead.toString())
        add(tr("stats-books-finished") to overview.booksFinished.toString())
        add(tr("stats-avg-day") to strings.duration((overview.secsPerReadingDay + 30) / 60))
        if (pace != null) add(tr("stats-pace") to strings.fmt("stats-pace-wpm", mapOf("wpm" to pace.toString())))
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

@Composable
private fun Figure(label: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier = modifier, shape = RoundedCornerShape(12.dp)) {
        Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Bars of reading time: a day, a week, a month or a year each. */
@Composable
private fun Chart(overview: StatsOverview, strings: Strings) {
    val title = when (overview.span) {
        StatsSpan.Week -> "stats-chart-daily"
        StatsSpan.Month -> "stats-chart-weekly"
        StatsSpan.Year -> "stats-chart-monthly"
        StatsSpan.AllTime -> "stats-chart-yearly"
    }
    val peak = overview.bars.maxOfOrNull { it.totals.secs } ?: 0L
    val chartHeight = 120.dp
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(tr(title), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            overview.bars.forEach { bar ->
                Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(modifier = Modifier.height(chartHeight).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                        if (bar.totals.secs > 0 && peak > 0) {
                            val fraction = (bar.totals.secs.toFloat() / peak).coerceIn(0.02f, 1f)
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(chartHeight * fraction)
                                    .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp)),
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(2.dp)
                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                            )
                        }
                    }
                    Text(
                        strings.barLabel(overview.span, bar.firstDay),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Clip,
                    )
                }
            }
        }
    }
}

@Composable
private fun Streaks(overview: StatsOverview) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Figure(tr("stats-streak"), tr("stats-days", overview.currentStreak.toLong()), Modifier.weight(1f))
        Figure(tr("stats-longest"), tr("stats-days", overview.longestStreak.toLong()), Modifier.weight(1f))
    }
}

/** Today's reading against the daily goal, with the way to set the goal. */
@Composable
private fun Today(overview: StatsOverview, onEditGoal: () -> Unit) {
    val strings = LocalStrings.current
    val goal = overview.goal
    val today = overview.today
    val hasGoal = goal.target > 0
    Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), shape = RoundedCornerShape(12.dp)) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(tr("stats-today"), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            if (hasGoal) {
                val done = if (goal.kind == StatsGoalKind.Time) today.minutes else today.pages
                val text = if (goal.kind == StatsGoalKind.Time) {
                    strings.fmt(
                        "stats-goal-progress-time",
                        mapOf("done" to strings.duration(today.minutes), "goal" to strings.duration(goal.minutes.toLong())),
                    )
                } else {
                    strings.fmt(
                        "stats-goal-progress-pages",
                        mapOf("done" to today.pages.toString(), "goal" to goal.pages.toString()),
                    )
                }
                Text(text, style = MaterialTheme.typography.titleMedium)
                LinearProgressIndicator(
                    progress = { (done.toFloat() / goal.target).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (overview.goalMetToday) {
                    Text(tr("stats-goal-met"), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
            } else {
                Text(todaySummary(today, strings), style = MaterialTheme.typography.titleMedium)
                Text(
                    tr("stats-goal-none"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            OutlinedButton(onClick = onEditGoal) { Text(tr(if (hasGoal) "stats-goal-change" else "stats-goal-set")) }
        }
    }
}

private fun todaySummary(today: StatsTotals, strings: Strings): String = strings.fmt(
    "stats-today-summary",
    mapOf("duration" to strings.duration(today.minutes), "pages" to strings.count("stats-pages", today.pages)),
)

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
                DetailLine(tr("stats-sessions", book.sessions.toLong()), "")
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

/** Kind and value of the daily goal; the value is capped as the core caps it, and 0 means no goal. */
@Composable
private fun GoalDialog(draft: GoalDraft, actions: StatsActions) {
    AlertDialog(
        onDismissRequest = actions.onGoalDismiss,
        title = { Text(tr("stats-goal-title")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = draft.kind == StatsGoalKind.Time,
                        onClick = { actions.onGoalKind(StatsGoalKind.Time) },
                        label = { Text(tr("stats-goal-kind-time")) },
                    )
                    FilterChip(
                        selected = draft.kind == StatsGoalKind.Pages,
                        onClick = { actions.onGoalKind(StatsGoalKind.Pages) },
                        label = { Text(tr("stats-goal-kind-pages")) },
                    )
                }
                OutlinedTextField(
                    value = draft.value.toString(),
                    onValueChange = { text -> actions.onGoalValue(text.filter { it.isDigit() }.take(5).toIntOrNull() ?: 0) },
                    label = { Text(tr(if (draft.kind == StatsGoalKind.Time) "stats-goal-value-time" else "stats-goal-value-pages")) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    supportingText = { Text(tr("stats-goal-hint", mapOf("max" to draft.max.toString()))) },
                )
            }
        },
        confirmButton = { TextButton(onClick = actions.onGoalSave) { Text(tr("stats-goal-save")) } },
        dismissButton = { TextButton(onClick = actions.onGoalDismiss) { Text(tr("common-cancel")) } },
    )
}

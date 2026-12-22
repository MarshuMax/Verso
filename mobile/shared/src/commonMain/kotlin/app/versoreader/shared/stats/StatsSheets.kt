package app.versoreader.shared.stats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.versoreader.shared.core.MAX_GOAL_MINUTES
import app.versoreader.shared.core.MAX_GOAL_PAGES
import app.versoreader.shared.core.StatsDay
import app.versoreader.shared.core.StatsGoalKind
import app.versoreader.shared.design.VersoButton
import app.versoreader.shared.design.VersoChoices
import app.versoreader.shared.design.VersoConfirmation
import app.versoreader.shared.design.VersoRow
import app.versoreader.shared.design.VersoSheet
import app.versoreader.shared.design.VersoStepper
import app.versoreader.shared.i18n.LocalStrings
import app.versoreader.shared.i18n.tr

/**
 * The statistics sheets, over whatever screen is up: the options menu, How
 * reading is counted, the jump-to-year list, a day's sessions, the one goal
 * editor both the stats screen and Settings open, and the reset confirmation.
 */
@Composable
fun StatsSheets(state: StatsUiState, actions: StatsActions) {
    when (state.sheet) {
        StatsSheet.Menu -> VersoSheet(
            title = tr("home-stats-title"),
            closeLabel = tr("common-close"),
            onDismiss = actions.onSheetDismiss,
        ) {
            VersoRow(
                title = tr("stats-daily-goal"),
                showArrow = false,
                onClick = actions.onEditGoal,
            )
            VersoRow(
                title = tr("stats-menu-info"),
                showArrow = false,
                onClick = actions.onInfo,
            )
            VersoRow(
                title = tr("stats-menu-reset"),
                showArrow = false,
                enabled = !state.resetting,
                onClick = actions.onAskReset,
            )
        }
        StatsSheet.Info -> VersoSheet(
            title = tr("stats-info-title"),
            closeLabel = tr("common-close"),
            onDismiss = actions.onSheetDismiss,
        ) {
            Text(tr("stats-info-measures"), style = MaterialTheme.typography.bodyMedium)
            Text(tr("stats-info-days"), style = MaterialTheme.typography.bodyMedium)
        }
        StatsSheet.Years -> VersoSheet(
            title = tr("stats-years-title"),
            closeLabel = tr("common-close"),
            onDismiss = actions.onSheetDismiss,
        ) {
            val years = state.years
            if (years == null) {
                if (state.loadFailed) {
                    Text(tr("stats-load-failed"), style = MaterialTheme.typography.bodyMedium)
                }
            } else {
                years.forEach { year ->
                    VersoRow(title = year.toString(), showArrow = false, onClick = { actions.onYear(year) })
                }
            }
        }
        null -> Unit
    }
    state.daySheet?.let { day -> DaySheet(day, state.day?.takeIf { it.day == day }, state.loadFailed, state.dayGroup, actions) }
    state.goalDraft?.let { GoalEditorSheet(it, actions) }
    if (state.confirmReset) {
        VersoConfirmation(
            title = tr("stats-reset-title"),
            message = tr("stats-reset-message"),
            confirmLabel = tr("stats-reset-confirm"),
            cancelLabel = tr("common-cancel"),
            onDismiss = actions.onResetDismiss,
            onConfirm = actions.onResetConfirm,
        )
    }
}

/**
 * A day's sheet: its totals, then its sessions or the same reading summed by
 * book. A row opens the book's details; Back leaves the sheet as it was.
 */
@Composable
private fun DaySheet(day: String, detail: StatsDay?, failed: Boolean, group: StatsDayGroup, actions: StatsActions) {
    val strings = LocalStrings.current
    VersoSheet(
        title = strings.date(day),
        closeLabel = tr("common-close"),
        onDismiss = actions.onDayDismiss,
    ) {
        if (detail == null) {
            if (failed) Text(tr("stats-load-failed"), style = MaterialTheme.typography.bodyMedium)
            return@VersoSheet
        }
        Text(
            strings.daySummary(detail),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val groups = listOf(StatsDayGroup.Sessions, StatsDayGroup.Books)
        val labels = mapOf(
            StatsDayGroup.Sessions to tr("stats-sessions-label"),
            StatsDayGroup.Books to tr("stats-day-by-book"),
        )
        VersoChoices(groups, group, { labels.getValue(it) }, actions.onDayGroup)
        if (detail.sessions.isEmpty()) {
            Text(
                tr("stats-day-empty"),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else if (group == StatsDayGroup.Sessions) {
            detail.sessions.forEach { session ->
                StatsReadingRow(
                    title = session.title,
                    sub = strings.sessionTimes(session.start, session.end),
                    minutes = session.totals.minutes,
                    pages = session.totals.pages,
                    inset = 0.dp,
                ) { actions.onDayBook(session.bookId) }
            }
        } else {
            detail.books.forEach { book ->
                val times = if (book.start != null && book.end != null) {
                    strings.sessionTimes(book.start, book.end)
                } else {
                    strings.count("stats-sessions", book.sessions.toLong())
                }
                StatsReadingRow(
                    title = book.title,
                    sub = times,
                    minutes = book.totals.minutes,
                    pages = book.totals.pages,
                    inset = 0.dp,
                ) { actions.onDayBook(book.bookId) }
            }
        }
    }
}

/** Off, Time or Pages over the kind's stepper; every change saves at once, as the prototype. */
@Composable
private fun GoalEditorSheet(draft: GoalDraft, actions: StatsActions) {
    val strings = LocalStrings.current
    val time = draft.kind == StatsGoalKind.Time
    VersoSheet(
        title = tr("stats-goal-title"),
        closeLabel = tr("common-close"),
        onDismiss = actions.onGoalDismiss,
    ) {
        val choices = StatsGoalChoice.entries.associateWith { tr(it.labelId) }
        VersoChoices(StatsGoalChoice.entries, draft.choice, { choices.getValue(it) }, actions.onGoalChoice)
        if (draft.choice != StatsGoalChoice.Off) {
            VersoStepper(
                label = tr(if (time) "stats-goal-value-time" else "stats-goal-value-pages"),
                value = draft.value,
                range = if (time) MIN_GOAL_MINUTES..MAX_GOAL_MINUTES else MIN_GOAL_PAGES..MAX_GOAL_PAGES,
                valueText = { value ->
                    if (time) strings.duration(value.toLong()) else strings.count("stats-pages", value.toLong())
                },
                decreaseLabel = tr("stats-goal-less"),
                increaseLabel = tr("stats-goal-more"),
                onStep = { delta -> actions.onGoalStep(delta > 0) },
            )
        }
        Text(
            tr("stats-goal-note"),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            VersoButton(tr("common-done"), onClick = actions.onGoalDone)
        }
    }
}

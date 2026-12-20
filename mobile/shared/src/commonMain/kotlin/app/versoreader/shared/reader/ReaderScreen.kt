package app.versoreader.shared.reader

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.versoreader.shared.LocalReducedMotion
import app.versoreader.shared.SHORT_MS
import app.versoreader.shared.core.AnnotationItem
import app.versoreader.shared.core.ContentsEntry
import app.versoreader.shared.core.HighlightColor
import app.versoreader.shared.core.HighlightStyle
import app.versoreader.shared.core.SelectionHandle
import app.versoreader.shared.core.Theme
import app.versoreader.shared.i18n.tr
import app.versoreader.shared.settings.readingTheme
import app.versoreader.shared.ui.VersoIcons
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private const val SLIDE_MS = 200
private const val LOADING_DELAY_MS = 300L

/** The reader's callbacks, grouped to keep the screen signature short. */
data class ReaderActions(
    val onTap: (Float, Float, Int, Int) -> Unit,
    val onTurn: (forward: Boolean, initialProgress: Float) -> Unit,
    val onSlideFrame: (Long) -> Unit,
    val onSlideFinished: (Long) -> Unit,
    val onBack: () -> Unit,
    val onGoBack: () -> Unit,
    val onProgress: (Int) -> Unit,
    val onNoticeShown: (Long) -> Unit,
    val onContents: () -> Unit,
    val onGoTo: () -> Unit,
    val onSettings: () -> Unit,
    val onAllReadingSettings: () -> Unit,
    val onSearch: () -> Unit,
    val onSearchClose: () -> Unit,
    val onSearchSubmit: (String) -> Unit,
    val onSearchResult: (Int) -> Unit,
    val onSearchPrevious: () -> Unit,
    val onSearchNext: () -> Unit,
    val onBookmark: () -> Unit,
    val onBookmarkConfirm: () -> Unit,
    val onBookmarkConfirmDismiss: () -> Unit,
    val onDismissSheet: () -> Unit,
    val onContentsEntry: (ContentsEntry) -> Unit,
    val onAnnotationsExport: () -> Unit,
    val onAnnotationSelect: (AnnotationItem) -> Unit,
    val onAnnotationEditNote: (AnnotationItem) -> Unit,
    val onAnnotationShare: (AnnotationItem) -> Unit,
    val onAnnotationDelete: (AnnotationItem) -> Unit,
    val onGoToPage: (String) -> Boolean,
    val onGoToPercent: (String) -> Boolean,
    val onThemeChange: (Theme) -> Unit,
    val onTypeface: () -> Unit,
    val onFontSizeStep: (Int) -> Unit,
    val onMarginsChange: (Int) -> Unit,
    val onLineSpacingChange: (Int) -> Unit,
    val onSelectionStart: (Int, Int) -> Unit,
    val onSelectionDrag: (Int, Int) -> Unit,
    val onSelectionEnd: () -> Unit,
    val onHandleDragStart: (SelectionHandle) -> Unit,
    val onSelectionDismiss: () -> Unit,
    val onSelectionHighlight: () -> Unit,
    val onSelectionNote: () -> Unit,
    val onSelectionCopy: () -> Unit,
    val onSelectionShare: () -> Unit,
    val onSelectionLookup: () -> Unit,
    val onHighlightMenuDismiss: () -> Unit,
    val onHighlightStyle: (HighlightStyle) -> Unit,
    val onHighlightColor: (HighlightColor) -> Unit,
    val onHighlightNote: () -> Unit,
    val onHighlightCopy: () -> Unit,
    val onHighlightShare: () -> Unit,
    val onHighlightDelete: () -> Unit,
    val onNoteChange: (String) -> Unit,
    val onNoteSave: () -> Unit,
    val onNoteCancel: () -> Unit,
    val onLookupDictionary: (String) -> Unit,
    val onLookupText: (String) -> Unit,
    val onLookupDismiss: () -> Unit,
    val onLookupHighlight: () -> Unit,
    val onLookupNote: () -> Unit,
    val onOpenDictionaries: () -> Unit,
    val onFootnoteDismiss: () -> Unit,
    val onFootnoteGoTo: () -> Unit,
    val onExternalLinkOpen: () -> Unit,
    val onExternalLinkDismiss: () -> Unit,
    val onViewerClose: () -> Unit,
    val onViewerImageDisposed: (ImageBitmap) -> Unit,
)

/** The paper the open book is drawn on; fixed pages keep their own white. */
internal val ReaderUiState.paper: Theme
    get() = if (layout?.fixed == true) {
        Theme.Light
    } else {
        settings?.readingTheme(appDark) ?: if (appDark) Theme.Dark else Theme.Light
    }

internal val Theme.isLight: Boolean get() = this == Theme.Light || this == Theme.Sepia

/** The reading screen: the current page, tap zones, swipes, selection and the bars. */
@Composable
fun ReaderScreen(
    state: ReaderUiState,
    annotations: ReaderAnnotationUi,
    viewport: ReaderViewport,
    actions: ReaderActions,
    display: ReaderDisplay? = null,
) {
    val theme = state.paper
    val density = LocalDensity.current
    val gapPx = with(density) { HANDLE_GAP.toPx() }
    val targetRadiusPx = with(density) { 24.dp.toPx() }
    val currentPage = state.page?.page
    val gestureRects = remember(annotations.selection, currentPage, viewport, gapPx, targetRadiusPx) {
        selectionGestureExclusions(annotations.selection, currentPage, viewport, gapPx, targetRadiusPx)
    }
    display?.excludeSystemGestures(gestureRects)
    ReadingPaper(theme) {
        ReaderScreenBody(state, annotations, viewport, actions)
    }
}

@Composable
private fun ReaderScreenBody(
    state: ReaderUiState,
    annotations: ReaderAnnotationUi,
    viewport: ReaderViewport,
    actions: ReaderActions,
) {
    val onSlideFrame = actions.onSlideFrame
    val onSlideFinished = actions.onSlideFinished
    val onNoticeShown = actions.onNoticeShown
    val latestActions = rememberUpdatedState(actions)
    val latestAnnotations = rememberUpdatedState(annotations)
    val rtl = state.layout?.rtl == true
    val background = state.layout?.let { Color(it.backgroundColor) } ?: MaterialTheme.colorScheme.background
    val bookmarkColor = MaterialTheme.colorScheme.primary
    val bookmarkHalo = MaterialTheme.colorScheme.surface
    val shownPageForMark = state.page?.page
    val markSnapshot = annotations.annotations
    val showBookmarkMark = !state.barsVisible &&
        shownPageForMark != null &&
        markSnapshot != null &&
        markSnapshot.generation == shownPageForMark.generation &&
        markSnapshot.bookmarkedPages.contains(shownPageForMark.page)
    val slide = state.slide
    val reducedMotion = LocalReducedMotion.current
    val slideProgress = remember { Animatable(1f) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    var dragAnimation by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()
    val pageWidth = viewport.screen.width.toFloat().coerceAtLeast(1f)
    val pageHeight = viewport.screen.height.toFloat().coerceAtLeast(1f)
    val latestState = rememberUpdatedState(state)
    val latestOnTap = rememberUpdatedState(actions.onTap)
    val latestOnTurn = rememberUpdatedState(actions.onTurn)
    val density = LocalDensity.current
    val handleRadiusPx = with(density) { HANDLE_DOT_RADIUS.toPx() }
    val handleGapPx = with(density) { HANDLE_GAP.toPx() }
    val handleTargetPx = with(density) { 24.dp.toPx() }
    val handleStrokePx = with(density) { 2.dp.toPx() }
    val selectionFill = MaterialTheme.colorScheme.primary.copy(alpha = 0.30f)
    val searchHitFill = MaterialTheme.colorScheme.primary.copy(alpha = 0.32f)
    val selectionAccent = MaterialTheme.colorScheme.primary
    val selectionRing = MaterialTheme.colorScheme.surface
    val loading = state.page == null
    var showLoading by remember { mutableStateOf(false) }
    LaunchedEffect(loading) {
        if (!loading) {
            showLoading = false
            return@LaunchedEffect
        }
        delay(LOADING_DELAY_MS)
        showLoading = true
    }
    val notice = state.notice
    val noticeText = notice?.let { active ->
        val spec = readerMessageSpec(active.message)
        if (spec.args.isEmpty()) tr(spec.id) else tr(spec.id, spec.args)
    }
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(notice?.id) {
        if (notice != null && noticeText != null) {
            snackbarHostState.showSnackbar(noticeText, duration = SnackbarDuration.Short)
            onNoticeShown(notice.id)
        }
    }

    LaunchedEffect(slide?.id, reducedMotion) {
        dragAnimation?.cancel()
        dragAnimation = null
        dragOffset = 0f
        if (slide == null) {
            slideProgress.snapTo(1f)
            return@LaunchedEffect
        }
        val start = if (reducedMotion) 1f else slide.initialProgress.coerceIn(0f, 1f)
        slideProgress.snapTo(start)
        withFrameNanos { }
        onSlideFrame(slide.id)
        if (reducedMotion) {
            onSlideFinished(slide.id)
            return@LaunchedEffect
        }
        val duration = ((1f - start) * SLIDE_MS).roundToInt().coerceAtLeast(1)
        slideProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = duration, easing = FastOutSlowInEasing),
        )
        onSlideFinished(slide.id)
    }

    val nextPageLabel = tr("reader-next-page")
    val previousPageLabel = tr("reader-previous-page")
    val loadingLabel = tr("reader-loading")
    val pageActions = remember(nextPageLabel, previousPageLabel) {
        listOf(
            CustomAccessibilityAction(nextPageLabel) { latestOnTurn.value(true, 0f); true },
            CustomAccessibilityAction(previousPageLabel) { latestOnTurn.value(false, 0f); true },
        )
    }

    Box(modifier = Modifier.fillMaxSize().background(background)) {
        val shownSlide = slide
        val progress = if (reducedMotion) 1f else slideProgress.value
        val drag = dragOffset
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .semantics { customActions = pageActions }
                .pointerInput(reducedMotion, rtl, viewport, handleGapPx, handleTargetPx) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        dragAnimation?.cancel()
                        dragAnimation = null
                        val downPage = pagePoint(down.position, viewport)
                        val activeSelection = latestAnnotations.value.selection
                        if (activeSelection != null) {
                            val handle = selectionHandleAt(
                                selection = activeSelection,
                                position = down.position,
                                viewport = viewport,
                                gap = handleGapPx,
                                targetRadius = handleTargetPx,
                            )
                            if (handle != null) {
                                down.consume()
                                val geometry = if (handle == SelectionHandle.Start) {
                                    activeSelection.startHandle
                                } else {
                                    activeSelection.endHandle
                                }
                                val offsetX = geometry.anchorX - downPage.first
                                val offsetY = geometry.anchorY - downPage.second
                                latestActions.value.onHandleDragStart(handle)
                                // Every exit (lift, a lost pointer, cancellation) ends the drag once.
                                try {
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                        if (!change.pressed) {
                                            change.consume()
                                            break
                                        }
                                        if (change.position != change.previousPosition) {
                                            change.consume()
                                            val p = pagePoint(change.position, viewport)
                                            latestActions.value.onSelectionDrag(
                                                (p.first + offsetX).roundToInt(),
                                                (p.second + offsetY).roundToInt(),
                                            )
                                        }
                                    }
                                } finally {
                                    latestActions.value.onSelectionEnd()
                                }
                            } else {
                                down.consume()
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    change.consume()
                                    if (!change.pressed) {
                                        latestActions.value.onSelectionDismiss()
                                        break
                                    }
                                }
                            }
                            return@awaitEachGesture
                        }
                        var totalDx = 0f
                        var totalDy = 0f
                        var dragging = false
                        var longPressed = false
                        var movedTooFar = false
                        var ended = false
                        val slop = viewConfiguration.touchSlop
                        val longPressTimeout = viewConfiguration.longPressTimeoutMillis
                        var lastUptime = down.uptimeMillis
                        try {
                            while (true) {
                                val event: PointerEvent? = if (!dragging && !longPressed && !movedTooFar) {
                                    val remaining = longPressTimeout - (lastUptime - down.uptimeMillis)
                                    if (remaining <= 0L) {
                                        null
                                    } else {
                                        withTimeoutOrNull(remaining) { awaitPointerEvent() }
                                    }
                                } else {
                                    awaitPointerEvent()
                                }
                                if (event == null) {
                                    longPressed = true
                                    latestActions.value.onSelectionStart(
                                        downPage.first.roundToInt(),
                                        downPage.second.roundToInt(),
                                    )
                                    continue
                                }
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                lastUptime = change.uptimeMillis
                                if (!change.pressed) {
                                    if (longPressed) {
                                        change.consume()
                                        latestActions.value.onSelectionEnd()
                                    } else if (!dragging) {
                                        if (abs(totalDx) < slop && abs(totalDy) < slop) {
                                            val fractionX = (downPage.first / pageWidth).coerceIn(0f, 1f)
                                            val fractionY = (downPage.second / pageHeight).coerceIn(0f, 1f)
                                            val p = pagePoint(change.position, viewport)
                                            latestOnTap.value(
                                                fractionX,
                                                fractionY,
                                                p.first.roundToInt(),
                                                p.second.roundToInt(),
                                            )
                                        }
                                    } else {
                                        val elapsed = (change.uptimeMillis - down.uptimeMillis).coerceAtLeast(1)
                                        val velocity = totalDx * 1000f / elapsed
                                        val forward = swipeTurnsForward(totalDx, rtl)
                                        val neighbour = if (forward) {
                                            latestState.value.next
                                        } else {
                                            latestState.value.previous
                                        }
                                        val fraction = (abs(totalDx) / pageWidth).coerceIn(0f, 1f)
                                        val commit = neighbour != null &&
                                            (fraction > 0.25f || abs(velocity) > pageWidth * 0.8f)
                                        if (commit) {
                                            latestOnTurn.value(forward, fraction.coerceAtLeast(0.01f))
                                            dragAnimation = scope.launch {
                                                delay(600)
                                                if (latestState.value.slide == null && dragOffset != 0f) {
                                                    val from = dragOffset
                                                    animate(
                                                        initialValue = from,
                                                        targetValue = 0f,
                                                        animationSpec = tween(SHORT_MS),
                                                    ) { value, _ -> dragOffset = value }
                                                }
                                            }
                                        } else {
                                            val from = dragOffset
                                            dragAnimation = scope.launch {
                                                animate(
                                                    initialValue = from,
                                                    targetValue = 0f,
                                                    animationSpec = tween(SHORT_MS, easing = FastOutSlowInEasing),
                                                ) { value, _ -> dragOffset = value }
                                            }
                                        }
                                    }
                                    ended = true
                                    break
                                }
                                if (longPressed) {
                                    change.consume()
                                    val p = pagePoint(change.position, viewport)
                                    latestActions.value.onSelectionDrag(p.first.roundToInt(), p.second.roundToInt())
                                    continue
                                }
                                val dx = change.position.x - change.previousPosition.x
                                val dy = change.position.y - change.previousPosition.y
                                totalDx += dx
                                totalDy += dy
                                if (!longPressed && !dragging &&
                                    totalDx * totalDx + totalDy * totalDy > slop * slop
                                ) {
                                    movedTooFar = true
                                }
                                if (!dragging && abs(totalDx) > slop && abs(totalDx) > abs(totalDy)) {
                                    dragging = true
                                }
                                if (dragging) {
                                    change.consume()
                                    val forward = swipeTurnsForward(totalDx, rtl)
                                    val neighbour = if (forward) {
                                        latestState.value.next
                                    } else {
                                        latestState.value.previous
                                    }
                                    val hasImage = neighbour?.bitmap != null
                                    dragOffset = if (reducedMotion) 0f else if (hasImage) {
                                        totalDx.coerceIn(-pageWidth, pageWidth)
                                    } else {
                                        totalDx * 0.2f
                                    }
                                }
                            }
                        } finally {
                            if (longPressed && !ended) latestActions.value.onSelectionEnd()
                        }
                    }
                },
        ) {
            if (shownSlide != null) {
                val enterSign = if (shownSlide.forward != rtl) 1f else -1f
                val fromX = -progress * pageWidth * enterSign
                val toX = (1f - progress) * pageWidth * enterSign
                drawPageFrame(shownSlide.from.bitmap, viewport, fromX)
                drawPageFrame(shownSlide.to.bitmap, viewport, toX)
            } else if (drag != 0f) {
                val forward = if (rtl) drag > 0 else drag < 0
                val neighbour = if (forward) state.next else state.previous
                if (neighbour?.bitmap != null) {
                    val enterSign = if (forward != rtl) 1f else -1f
                    val fraction = (abs(drag) / pageWidth).coerceIn(0f, 1f)
                    drawPageFrame(state.page?.bitmap, viewport, -fraction * pageWidth * enterSign)
                    drawPageFrame(neighbour.bitmap, viewport, (1f - fraction) * pageWidth * enterSign)
                } else {
                    drawPageFrame(state.page?.bitmap, viewport, drag)
                }
            } else {
                drawPageFrame(state.page?.bitmap, viewport, 0f)
            }
            val selection = annotations.selection
            val shownPage = state.page?.page
            if (shownSlide == null && drag == 0f && selection != null && shownPage != null &&
                selection.generation == shownPage.generation && selection.page == shownPage.page
            ) {
                drawReaderSelection(
                    selection = selection,
                    viewport = viewport,
                    fill = selectionFill,
                    accent = selectionAccent,
                    ring = selectionRing,
                    dotRadius = handleRadiusPx,
                    gap = handleGapPx,
                    strokeWidth = handleStrokePx,
                )
            }
            val searchMark = state.search?.mark
            if (shownSlide == null && drag == 0f && searchMark != null && shownPage != null &&
                searchMark.generation == shownPage.generation &&
                searchMark.page == shownPage.page &&
                searchMark.part == shownPage.part
            ) {
                for (rect in searchMark.rects) {
                    drawRect(
                        color = searchHitFill,
                        topLeft = Offset(viewport.left + rect.x.toFloat(), viewport.top + rect.y.toFloat()),
                        size = Size(rect.width.toFloat(), rect.height.toFloat()),
                    )
                }
            }
            if (showBookmarkMark && shownSlide == null && drag == 0f) {
                drawBookmarkMark(viewport, bookmarkColor, bookmarkHalo)
            }
        }
        if (showLoading && state.page == null) {
            CircularProgressIndicator(
                modifier = Modifier
                    .align(Alignment.Center)
                    .semantics { contentDescription = loadingLabel },
            )
        }
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = if (state.barsVisible) 140.dp else 16.dp),
        )
        ReaderAnnotationOverlays(
            ui = annotations,
            viewport = viewport,
            currentPage = state.page?.page,
            actions = actions,
        )
        if (state.barsVisible) {
            ReaderBars(
                state = state,
                annotations = annotations,
                viewport = viewport,
                actions = actions,
            )
        }
        val showBack = state.canGoBack && state.footnote == null && state.lookup == null && state.externalLink == null &&
            state.viewer == null && state.search == null && state.sheet == null
        if (showBack) {
            ReaderBackButton(
                viewport = viewport,
                barsVisible = state.barsVisible,
                onClick = actions.onGoBack,
            )
        }
        val footnote = state.footnote
        if (footnote != null) {
            ReaderFootnotePopup(
                footnote = footnote,
                viewport = viewport,
                onGoTo = actions.onFootnoteGoTo,
                onClose = actions.onFootnoteDismiss,
            )
        }
        val lookup = state.lookup
        if (lookup != null) {
            ReaderLookupCard(
                lookup = lookup,
                viewport = viewport,
                canSave = annotations.selection?.canSave == true,
                onShowDictionary = actions.onLookupDictionary,
                onLookup = actions.onLookupText,
                onHighlight = actions.onLookupHighlight,
                onNote = actions.onLookupNote,
                onOpenDictionaries = actions.onOpenDictionaries,
                onClose = actions.onLookupDismiss,
            )
        }
        val sheet = state.sheet
        if (sheet != null) {
            ReaderSheetsHost(
                sheet = sheet,
                state = state,
                annotations = annotations,
                onDismiss = actions.onDismissSheet,
                onGoTo = actions.onGoTo,
                onContentsEntry = actions.onContentsEntry,
                onGoToPage = actions.onGoToPage,
                onGoToPercent = actions.onGoToPercent,
                onThemeChange = actions.onThemeChange,
                onTypeface = actions.onTypeface,
                onFontSizeStep = actions.onFontSizeStep,
                onMarginsChange = actions.onMarginsChange,
                onLineSpacingChange = actions.onLineSpacingChange,
                onAllSettings = actions.onAllReadingSettings,
                onAnnotationsExport = actions.onAnnotationsExport,
                onAnnotationSelect = actions.onAnnotationSelect,
                onAnnotationEditNote = actions.onAnnotationEditNote,
                onAnnotationShare = actions.onAnnotationShare,
                onAnnotationDelete = actions.onAnnotationDelete,
            )
        }
        val search = state.search
        if (search != null) {
            when (search.view) {
                ReaderSearchView.Results -> ReaderSearchScreen(
                    search = search,
                    onBack = actions.onSearchClose,
                    onSubmit = actions.onSearchSubmit,
                    onOpenResult = actions.onSearchResult,
                )
                ReaderSearchView.Bar -> ReaderSearchBar(
                    search = search,
                    viewport = viewport,
                    onPrevious = actions.onSearchPrevious,
                    onNext = actions.onSearchNext,
                    onClose = actions.onSearchClose,
                )
            }
        }
        val noteEditor = annotations.noteEditor
        if (noteEditor != null) {
            ReaderNoteEditorDialog(
                editor = noteEditor,
                onTextChange = actions.onNoteChange,
                onSave = actions.onNoteSave,
                onCancel = actions.onNoteCancel,
            )
        }
        if (annotations.bookmarkConfirm) {
            AlertDialog(
                onDismissRequest = actions.onBookmarkConfirmDismiss,
                title = { Text(tr("reader-bookmark-confirm-title")) },
                text = { Text(tr("reader-bookmark-confirm-body")) },
                confirmButton = {
                    TextButton(onClick = actions.onBookmarkConfirm) {
                        Text(tr("reader-bookmark-confirm-remove"))
                    }
                },
                dismissButton = {
                    TextButton(onClick = actions.onBookmarkConfirmDismiss) {
                        Text(tr("common-cancel"))
                    }
                },
            )
        }
        val externalLink = state.externalLink
        if (externalLink != null) {
            AlertDialog(
                onDismissRequest = actions.onExternalLinkDismiss,
                title = { Text(tr("reader-external-link-title")) },
                text = { Text(externalLink, style = MaterialTheme.typography.bodyMedium) },
                confirmButton = {
                    TextButton(onClick = actions.onExternalLinkOpen) {
                        Text(tr("reader-external-link-open"))
                    }
                },
                dismissButton = {
                    TextButton(onClick = actions.onExternalLinkDismiss) {
                        Text(tr("common-cancel"))
                    }
                },
            )
        }
        val viewer = state.viewer
        if (viewer != null) {
            ReaderImageViewerOverlay(
                viewer = viewer,
                viewport = viewport,
                onClose = actions.onViewerClose,
                onImageDisposed = actions.onViewerImageDisposed,
            )
        }
    }
}

@Composable
private fun BoxScope.ReaderBackButton(
    viewport: ReaderViewport,
    barsVisible: Boolean,
    onClick: () -> Unit,
) {
    val density = LocalDensity.current
    val startInset = with(density) { viewport.left.toDp() }
    val bottomInset = with(density) { viewport.bottom.toDp() }
    val bottom = bottomInset + if (barsVisible) 140.dp else 16.dp
    val label = tr("reader-back")
    Surface(
        onClick = onClick,
        modifier = Modifier
            .align(Alignment.BottomStart)
            .padding(start = startInset + 12.dp, bottom = bottom)
            .blockPointerInput()
            .semantics { contentDescription = label },
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 3.dp,
        shadowElevation = 6.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(VersoIcons.ArrowBack, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(4.dp))
            Text(label, style = MaterialTheme.typography.labelLarge)
        }
    }
}

private fun pagePoint(position: Offset, viewport: ReaderViewport): Pair<Float, Float> {
    val width = viewport.screen.width.toFloat().coerceAtLeast(1f)
    val height = viewport.screen.height.toFloat().coerceAtLeast(1f)
    val x = (position.x - viewport.left).coerceIn(0f, width)
    val y = (position.y - viewport.top).coerceIn(0f, height)
    return x to y
}

private fun DrawScope.drawPageFrame(bitmap: ImageBitmap?, viewport: ReaderViewport, xOffset: Float) {
    if (bitmap == null) return
    drawImage(
        image = bitmap,
        srcOffset = IntOffset.Zero,
        srcSize = IntSize(bitmap.width, bitmap.height),
        dstOffset = IntOffset(viewport.left + xOffset.roundToInt(), viewport.top),
        dstSize = IntSize(bitmap.width, bitmap.height),
        filterQuality = FilterQuality.None,
    )
}

private fun DrawScope.drawBookmarkMark(viewport: ReaderViewport, color: Color, halo: Color) {
    val margin = 10.dp.toPx()
    val width = 22.dp.toPx()
    val height = 34.dp.toPx()
    val notch = 8.dp.toPx()
    val right = viewport.left + viewport.screen.width - margin
    val left = right - width
    val top = viewport.top + margin
    val bottom = top + height
    val path = Path().apply {
        moveTo(left, top)
        lineTo(right, top)
        lineTo(right, bottom)
        lineTo((left + right) / 2f, bottom - notch)
        lineTo(left, bottom)
        close()
    }
    drawPath(path, color = halo, style = Stroke(width = 2.dp.toPx() * 2f))
    drawPath(path, color = color)
}

@Composable
private fun ReaderBars(
    state: ReaderUiState,
    annotations: ReaderAnnotationUi,
    viewport: ReaderViewport,
    actions: ReaderActions,
) {
    val density = LocalDensity.current
    val startInset = with(density) { viewport.left.toDp() }
    val endInset = with(density) { viewport.right.toDp() }
    val topInset = with(density) { viewport.top.toDp() }
    val bottomInset = with(density) { viewport.bottom.toDp() }
    val progressLabel = tr("reader-progress")
    val page = state.page?.page
    val layout = state.layout
    val snapshot = annotations.annotations
    val bookmarked = snapshot != null && page != null &&
        snapshot.generation == page.generation &&
        snapshot.bookmarkedPages.contains(page.page)
    val canBookmark = snapshot != null && snapshot.ready && !snapshot.resolving && page != null &&
        snapshot.generation == page.generation
    val pageProgress = page?.progress ?: 0
    var sliderValue by remember { mutableFloatStateOf(0f) }
    var sliderDragging by remember { mutableStateOf(false) }
    LaunchedEffect(pageProgress, page?.generation) {
        if (!sliderDragging) sliderValue = pageProgress.toFloat()
    }
    Box(modifier = Modifier.fillMaxSize()) {
        Surface(
            modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth().blockPointerInput(),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 3.dp,
            shadowElevation = 6.dp,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = topInset, start = startInset, end = endInset)
                    .height(56.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = actions.onBack) {
                    Icon(VersoIcons.ArrowBack, contentDescription = tr("reader-back"))
                }
                Text(
                    text = layout?.title.orEmpty(),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(start = 4.dp),
                )
                IconButton(onClick = actions.onBookmark, enabled = canBookmark) {
                    Icon(
                        if (bookmarked) VersoIcons.Bookmark else VersoIcons.BookmarkBorder,
                        contentDescription = tr(
                            if (bookmarked) "reader-bookmark-remove" else "reader-bookmark-add",
                        ),
                    )
                }
                IconButton(onClick = actions.onContents) {
                    Icon(VersoIcons.Contents, contentDescription = tr("reader-contents"))
                }
                IconButton(onClick = actions.onSearch) {
                    Icon(VersoIcons.Search, contentDescription = tr("reader-search"))
                }
                IconButton(onClick = actions.onSettings) {
                    Icon(VersoIcons.Settings, contentDescription = tr("reader-settings"))
                }
            }
        }
        Surface(
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().blockPointerInput(),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 3.dp,
            shadowElevation = 6.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = bottomInset, start = startInset, end = endInset)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (page != null && layout != null) {
                        Text(
                            text = tr(
                                "reader-page-of",
                                mapOf("page" to (page.page + 1).toString(), "pages" to layout.pages.toString()),
                            ),
                            style = MaterialTheme.typography.labelLarge,
                        )
                        Text(
                            text = tr("reading-progress", mapOf("percent" to page.percent.toString())),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
                CompositionLocalProvider(
                    LocalLayoutDirection provides if (layout?.rtl == true) LayoutDirection.Rtl else LayoutDirection.Ltr,
                ) {
                    Slider(
                        value = sliderValue.coerceIn(0f, 10_000f),
                        onValueChange = {
                            sliderDragging = true
                            sliderValue = it
                        },
                        onValueChangeFinished = {
                            sliderDragging = false
                            actions.onProgress(sliderValue.roundToInt().coerceIn(0, 10_000))
                        },
                        enabled = layout != null && layout.pages > 1,
                        valueRange = 0f..10_000f,
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { contentDescription = progressLabel },
                    )
                }
            }
        }
    }
}

internal fun Modifier.blockPointerInput(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent()
            event.changes.forEach { it.consume() }
        }
    }
}

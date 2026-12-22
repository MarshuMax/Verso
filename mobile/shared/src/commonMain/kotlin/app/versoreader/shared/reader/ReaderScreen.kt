package app.versoreader.shared.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateZoom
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.versoreader.shared.LocalReducedMotion
import app.versoreader.shared.SHORT_MS
import app.versoreader.shared.STANDARD_MS
import app.versoreader.shared.core.AnnotationItem
import app.versoreader.shared.core.ContentsEntry
import app.versoreader.shared.core.DefinitionPosition
import app.versoreader.shared.core.FixedPageView
import app.versoreader.shared.core.HighlightColor
import app.versoreader.shared.core.HighlightStyle
import app.versoreader.shared.core.ReaderChrome
import app.versoreader.shared.core.ReaderContents
import app.versoreader.shared.core.ReaderLayout
import app.versoreader.shared.core.ReaderPage
import app.versoreader.shared.core.ReadingDirection
import app.versoreader.shared.core.ReturnHistory
import app.versoreader.shared.core.SelectionAdjust
import app.versoreader.shared.core.SelectionHandle
import app.versoreader.shared.core.TextSettingsLimits
import app.versoreader.shared.core.Theme
import app.versoreader.shared.design.VersoIcons
import app.versoreader.shared.design.dimAlpha
import app.versoreader.shared.design.showAction
import app.versoreader.shared.design.showUndo
import app.versoreader.shared.i18n.LocalStrings
import app.versoreader.shared.i18n.tr
import app.versoreader.shared.settings.ReaderBarField
import app.versoreader.shared.settings.readerBarText
import app.versoreader.shared.settings.readingTheme
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private const val SLIDE_MS = 220
private const val LOADING_DELAY_MS = 300L
private val StandardEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

/** The reader's callbacks, grouped to keep the screen signature short. */
data class ReaderActions(
    val onTap: (Float, Float, Int, Int) -> Unit,
    val onTurn: (forward: Boolean, initialProgress: Float) -> Unit,
    val onSlideFrame: (Long) -> Unit,
    val onSlideFinished: (Long) -> Unit,
    val onBack: () -> Unit,
    val onGoBack: () -> Unit,
    val onClearReturn: () -> Unit,
    val onUndoClearReturn: () -> Unit,
    val onProgress: (Int) -> Unit,
    val onNoticeShown: (Long) -> Unit,
    val onContents: () -> Unit,
    val onGoTo: () -> Unit,
    val onSettings: () -> Unit,
    val onView: () -> Unit = {},
    val onFixedViewChange: (FixedPageView) -> Unit = {},
    val onFixedViewReset: () -> Unit = {},
    val onFixedPan: (Float, Float) -> Unit = { _, _ -> },
    val onFixedDoubleTap: (Float, Float) -> Unit = { _, _ -> },
    val onFixedPinchCommit: (Float, Float, Float, Float, Float) -> Unit = { _, _, _, _, _ -> },
    val onFixedScroll: (Float, Float) -> Unit = { _, _ -> },
    val onFixedScrollSettle: () -> Unit = {},
    val onMore: () -> Unit,
    val onDirection: () -> Unit,
    val onPageText: () -> Unit = {},
    val onCopyPageText: () -> Unit = {},
    val onSharePageText: () -> Unit = {},
    val onSavedPassages: () -> Unit,
    val onPreviousChapter: () -> Unit,
    val onNextChapter: () -> Unit,
    val onReadingDirection: (ReadingDirection) -> Unit,
    val onAllReadingSettings: () -> Unit,
    val onSearch: () -> Unit,
    val onSearchClose: () -> Unit,
    val onSearchSubmit: (String) -> Unit,
    val onSearchResult: (Int) -> Unit,
    val onSearchShowResults: () -> Unit,
    val onSearchPrevious: () -> Unit,
    val onSearchNext: () -> Unit,
    val onBookmark: () -> Unit,
    val onBookmarkConfirm: () -> Unit,
    val onBookmarkConfirmDismiss: () -> Unit,
    val onBookmarkConfirmEdit: () -> Unit = {},
    val onBookmarkAddNote: (String) -> Unit = {},
    val onUndoBookmarkRemoval: () -> Unit = {},
    val onDismissSheet: () -> Unit,
    val onContentsEntry: (ContentsEntry) -> Unit,
    val onContentsGroup: (Int) -> Unit,
    val onContentsLeftOut: (ContentsEntry, Boolean) -> Unit,
    val onContentsHideNotes: (Boolean) -> Unit,
    val onAnnotationsExport: () -> Unit,
    val onAnnotationSelect: (AnnotationItem) -> Unit,
    val onAnnotationEditNote: (AnnotationItem) -> Unit,
    val onAnnotationShare: (AnnotationItem) -> Unit,
    val onAnnotationDelete: (AnnotationItem) -> Unit,
    val onGoToPage: (String) -> Boolean,
    val onGoToPercent: (String) -> Boolean,
    val onFooterCycle: (left: Boolean) -> Unit,
    val onFooterHold: (left: Boolean) -> Unit,
    val onShowControls: () -> Unit,
    val onThemeChange: (Theme) -> Unit,
    val onFontSizeStep: (Int) -> Unit,
    val onBrightnessChange: (Int) -> Unit,
    val onSelectionStart: (Int, Int) -> Unit,
    val onSelectionDrag: (Int, Int) -> Unit,
    val onSelectionEnd: () -> Unit,
    val onSelectionCancel: () -> Unit = {},
    val onSelectionContinuePage: (forward: Boolean) -> Unit = {},
    val onSelectionAdjustMenu: () -> Unit = {},
    val onSelectionAdjust: (SelectionAdjust) -> Unit = {},
    val onSelectText: () -> Unit = {},
    val onSelectPageWord: (Int) -> Unit = {},
    val onHandleDragStart: (SelectionHandle) -> Unit,
    val onSelectionDismiss: () -> Unit,
    val onSelectionHighlight: () -> Unit,
    val onSelectionHighlightHold: () -> Unit = {},
    val onSelectionNote: () -> Unit,
    val onSelectionCopy: () -> Unit,
    val onSelectionShare: () -> Unit,
    val onSelectionLookup: () -> Unit,
    val onSelectionSearch: () -> Unit,
    val onHighlightMenuDismiss: () -> Unit,
    val onHighlightStyle: (HighlightStyle) -> Unit,
    val onHighlightColor: (HighlightColor) -> Unit,
    val onHighlightNote: () -> Unit,
    val onHighlightCopy: () -> Unit,
    val onHighlightShare: () -> Unit,
    val onHighlightDelete: () -> Unit,
    val onHighlightAdjust: () -> Unit = {},
    val onHighlightAdjustSave: () -> Unit = {},
    val onHighlightAdjustCancel: () -> Unit = {},
    val onPaletteStyle: (HighlightStyle) -> Unit = {},
    val onPaletteColor: (HighlightColor) -> Unit = {},
    val onPaletteSave: () -> Unit = {},
    val onNoteChange: (String) -> Unit,
    val onNoteSave: () -> Unit,
    val onNoteCancel: () -> Unit,
    val onNoteDiscard: () -> Unit = {},
    val onNoteKeepEditing: () -> Unit = {},
    val lookup: LookupActions,
    val onLookupHighlight: () -> Unit,
    val onLookupNote: () -> Unit,
    val onFootnoteDismiss: () -> Unit,
    val onFootnoteGoTo: () -> Unit,
    val onExternalLinkOpen: () -> Unit,
    val onExternalLinkCopy: () -> Unit,
    val onExternalLinkDismiss: () -> Unit,
    val onViewerClose: () -> Unit,
    val onViewerImageDisposed: (ImageBitmap) -> Unit,
)

/** The paper the open book is drawn on; fixed pages follow invert polarity. */
internal val ReaderUiState.paper: Theme
    get() = if (layout?.fixed == true) {
        if (layout.fixedView?.invert == true) Theme.Black else Theme.Light
    } else {
        settings?.readingTheme(appDark) ?: if (appDark) Theme.Dark else Theme.Light
    }

internal val Theme.isLight: Boolean
    get() = when (this) {
        Theme.Light, Theme.Sepia, Theme.SolarizedLight, Theme.GruvboxLight, Theme.NordLight,
        Theme.DraculaAlucard, Theme.CatppuccinLatte -> true
        Theme.Dark, Theme.Black, Theme.SolarizedDark, Theme.GruvboxDark, Theme.Nord, Theme.Dracula,
        Theme.CatppuccinMocha -> false
    }

/** The reading screen: the current page, tap zones, swipes, selection and the bars. */
@Composable
fun ReaderScreen(
    state: ReaderUiState,
    annotations: ReaderAnnotationUi,
    viewport: ReaderViewport,
    actions: ReaderActions,
    display: ReaderDisplay? = null,
    limits: TextSettingsLimits? = null,
    wikipedia: WikipediaUi? = null,
    translation: TranslationUi? = null,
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
        ReaderScreenBody(state, annotations, viewport, actions, display, limits, wikipedia, translation)
    }
}

@Composable
private fun ReaderScreenBody(
    state: ReaderUiState,
    annotations: ReaderAnnotationUi,
    viewport: ReaderViewport,
    actions: ReaderActions,
    display: ReaderDisplay?,
    limits: TextSettingsLimits?,
    wikipedia: WikipediaUi?,
    translation: TranslationUi?,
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
    val bookmarked = shownPageForMark != null &&
        markSnapshot != null &&
        markSnapshot.generation == shownPageForMark.generation &&
        markSnapshot.bookmarkedPages.contains(shownPageForMark.page)
    val showBookmarkMark = !state.barsVisible && bookmarked
    val slide = state.slide
    val reducedMotion = LocalReducedMotion.current
    val animateTurns = !reducedMotion && state.settings?.pageAnimation != false
    val controlsVisible = state.barsVisible && state.sheet == null && state.search == null
    // The reading brightness, with a drag's value shown before it is saved.
    var dragBrightness by remember { mutableStateOf<Int?>(null) }
    val brightness = dragBrightness ?: state.settings?.brightness ?: 100
    LaunchedEffect(state.sheet) {
        if (state.sheet != ReaderSheet.Settings) dragBrightness = null
    }
    val slideProgress = remember { Animatable(1f) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    var dragAnimation by remember { mutableStateOf<Job?>(null) }
    var fixedPreviewScale by remember { mutableFloatStateOf(1f) }
    var fixedPreviewOffset by remember { mutableStateOf(Offset.Zero) }
    var fixedPreviewPivot by remember { mutableStateOf(Offset.Zero) }
    var fixedPreviewRevision by remember { mutableStateOf<Long?>(null) }
    var lastFixedTapTime by remember { mutableStateOf(0L) }
    var lastFixedTapPos by remember { mutableStateOf(Offset.Zero) }
    var pendingFixedTapJob by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()
    val shownRevision = state.page?.page?.revision
    LaunchedEffect(state.layout?.generation, state.page?.page?.page, shownRevision) {
        if (fixedPreviewRevision != null && shownRevision != fixedPreviewRevision) {
            fixedPreviewScale = 1f
            fixedPreviewOffset = Offset.Zero
            fixedPreviewPivot = Offset.Zero
            fixedPreviewRevision = null
        }
    }
    LaunchedEffect(fixedPreviewRevision) {
        if (fixedPreviewRevision != null) {
            delay(1500)
            fixedPreviewScale = 1f
            fixedPreviewOffset = Offset.Zero
            fixedPreviewPivot = Offset.Zero
            fixedPreviewRevision = null
        }
    }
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
    val spreadRule = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.14f)
    val twoPagesShown = (state.layout?.columns ?: 1) >= 2
    val spreadTopInsetPx = with(density) {
        val topRoom = state.settings?.let {
            if (it.pageLayout.top.on) furniturePlacement(it.pageLayout, state.layout?.fixed == true).headerCenter + FURNITURE_TEXT_HALF_DP else 0f
        } ?: 0f
        (topRoom + 12f).dp.toPx()
    }
    val spreadBottomInsetPx = with(density) {
        val bottomRoom = state.settings?.let {
            furniturePlacement(it.pageLayout, state.layout?.fixed == true).footerRoom
        } ?: 0f
        (bottomRoom + 12f).dp.toPx()
    }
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
        val mergedArgs = if (active.args.isEmpty()) spec.args else spec.args + active.args
        if (mergedArgs.isEmpty()) tr(spec.id) else tr(spec.id, mergedArgs)
    }
    val undoLabel = tr("common-undo")
    val addNoteLabel = tr("reader-bookmark-add-note")
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(notice?.id) {
        if (notice != null && noticeText != null) {
            when (val action = notice.action) {
                null -> snackbarHostState.showSnackbar(noticeText, duration = SnackbarDuration.Short)
                ReaderNoticeAction.UndoClearReturn ->
                    if (snackbarHostState.showUndo(noticeText, undoLabel)) {
                        latestActions.value.onUndoClearReturn()
                    }
                ReaderNoticeAction.UndoBookmarkRemoval ->
                    if (snackbarHostState.showUndo(noticeText, undoLabel)) {
                        latestActions.value.onUndoBookmarkRemoval()
                    }
                is ReaderNoticeAction.AddBookmarkNote ->
                    if (snackbarHostState.showAction(noticeText, addNoteLabel)) {
                        latestActions.value.onBookmarkAddNote(action.startPosition)
                    }
            }
            onNoticeShown(notice.id)
        }
    }

    LaunchedEffect(slide?.id, animateTurns) {
        dragAnimation?.cancel()
        dragAnimation = null
        dragOffset = 0f
        if (slide == null) {
            slideProgress.snapTo(1f)
            return@LaunchedEffect
        }
        val start = if (!animateTurns) 1f else slide.initialProgress.coerceIn(0f, 1f)
        slideProgress.snapTo(start)
        withFrameNanos { }
        onSlideFrame(slide.id)
        if (!animateTurns) {
            onSlideFinished(slide.id)
            return@LaunchedEffect
        }
        val duration = ((1f - start) * SLIDE_MS).roundToInt().coerceAtLeast(1)
        slideProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = duration, easing = StandardEasing),
        )
        onSlideFinished(slide.id)
    }

    val strings = LocalStrings.current
    val nextPageLabel = tr("reader-next-page")
    val previousPageLabel = tr("reader-previous-page")
    val bookmarkLabel = tr(if (bookmarked) "reader-bookmark-remove" else "reader-bookmark-add")
    val pageTextActionLabel = tr("reader-page-text-action")
    val loadingLabel = tr("reader-loading")
    val accessibleContent = remember(state.page?.page, state.pageText, rtl) {
        resolveAccessiblePageContent(state.page?.page, state.pageText, rtl)
    }
    val contentExcluded = pageContentExcluded(state, annotations)
    val pageDescription = accessiblePageDescription(
        pageLabel = state.page?.page?.label.orEmpty(),
        status = accessibleContent.status,
        strings = strings,
    )
    val pageActions = remember(nextPageLabel, previousPageLabel, bookmarkLabel, pageTextActionLabel) {
        listOf(
            CustomAccessibilityAction(nextPageLabel) { latestOnTurn.value(true, 0f); true },
            CustomAccessibilityAction(previousPageLabel) { latestOnTurn.value(false, 0f); true },
            CustomAccessibilityAction(bookmarkLabel) { latestActions.value.onBookmark(); true },
            CustomAccessibilityAction(pageTextActionLabel) { latestActions.value.onPageText(); true },
        )
    }

    Box(modifier = Modifier.fillMaxSize().background(background)) {
        val shownSlide = slide
        val progress = if (animateTurns) slideProgress.value else 1f
        val drag = dragOffset
        Box(modifier = Modifier.fillMaxSize().readerContentActive(!contentExcluded)) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .semantics {
                    contentDescription = pageDescription
                    customActions = pageActions
                }
                .pointerInput(animateTurns, rtl, viewport, handleGapPx, handleTargetPx) {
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
                                val edgeZonePx = with(density) { 32.dp.toPx() }
                                var edgeTurnJob: Job? = null
                                var edgeTurnDir = 0
                                var handleEnded = false
                                var handleCancelled = false
                                // Every exit (lift, lost pointer, cancellation) finishes cleanly once.
                                try {
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == down.id }
                                        if (change == null) {
                                            handleCancelled = true
                                            break
                                        }
                                        if (!change.pressed) {
                                            change.consume()
                                            handleEnded = true
                                            break
                                        }
                                        if (change.position != change.previousPosition) {
                                            change.consume()
                                            val p = pagePoint(change.position, viewport)
                                            latestActions.value.onSelectionDrag(
                                                (p.first + offsetX).roundToInt(),
                                                (p.second + offsetY).roundToInt(),
                                            )
                                            val st = latestState.value
                                            val pg = st.page?.page?.page ?: 0
                                            val pages = st.layout?.pages ?: 0
                                            val dir = edgeContinuationDirection(
                                                position = change.position,
                                                viewport = viewport,
                                                rtl = rtl,
                                                edgePx = edgeZonePx,
                                                activeHandle = handle,
                                                canTurnBackward = pg > 0,
                                                canTurnForward = pg + 1 < pages,
                                            )
                                            if (dir != edgeTurnDir) {
                                                edgeTurnJob?.cancel()
                                                edgeTurnJob = null
                                                edgeTurnDir = dir
                                                if (dir != 0) {
                                                    edgeTurnJob = scope.launch {
                                                        delay(EDGE_TURN_HOLD_MS)
                                                        latestActions.value.onSelectionContinuePage(dir > 0)
                                                        edgeTurnDir = 0
                                                    }
                                                }
                                            }
                                        }
                                    }
                                } catch (e: kotlinx.coroutines.CancellationException) {
                                    handleCancelled = true
                                    throw e
                                } finally {
                                    edgeTurnJob?.cancel()
                                    if (handleCancelled || !handleEnded) {
                                        latestActions.value.onSelectionCancel()
                                    } else {
                                        latestActions.value.onSelectionEnd()
                                    }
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
                        val isFixed = latestState.value.layout?.fixed == true
                        val fixedSwipeThresholdPx = with(density) { 52.dp.toPx() }
                        val doubleTapRadiusPx = with(density) { 48.dp.toPx() }
                        var totalDx = 0f
                        var totalDy = 0f
                        var dragging = false
                        var panningFixed = false
                        var scrollingContinuous = false
                        var pinched = false
                        var pinchStartCentroid = Offset.Zero
                        var pinchLastCentroid = Offset.Zero
                        var pinchFactor = 1f
                        var longPressed = false
                        var movedTooFar = false
                        var ended = false
                        var cancelled = false
                        var dragEdgeTurnJob: Job? = null
                        var dragEdgeTurnDir = 0
                        val dragEdgeZonePx = with(density) { 32.dp.toPx() }
                        val selectionSlopPx = with(density) { SELECTION_DRAG_SLOP_DP.dp.toPx() }
                        // A press held still near an edge selects its word; only a drag turns pages.
                        var selectionDragged = false
                        val slop = viewConfiguration.touchSlop
                        val longPressTimeout = viewConfiguration.longPressTimeoutMillis
                        val doubleTapTimeout = viewConfiguration.doubleTapTimeoutMillis
                        var lastUptime = down.uptimeMillis
                        try {
                            while (true) {
                                val event: PointerEvent? = if (!isFixed && !dragging && !longPressed && !movedTooFar) {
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
                                if (isFixed && event.changes.count { it.pressed } >= 2) {
                                    pendingFixedTapJob?.cancel()
                                    pendingFixedTapJob = null
                                    val zoom = event.calculateZoom()
                                    val centroid = event.calculateCentroid(useCurrent = true)
                                    if (!pinched) {
                                        pinched = true
                                        pinchStartCentroid = centroid
                                        pinchLastCentroid = centroid
                                        pinchFactor = 1f
                                        dragging = false
                                        panningFixed = false
                                        scrollingContinuous = false
                                        dragOffset = 0f
                                    }
                                    if (zoom.isFinite() && zoom > 0f) {
                                        val vp = latestState.value.fixedViewport
                                        val baseRatio = if (vp != null && vp.baseScale > 0f) {
                                            vp.scale / vp.baseScale
                                        } else {
                                            1f
                                        }
                                        val minFactor = (1f / baseRatio).coerceAtMost(1f)
                                        val maxFactor = (5f / baseRatio).coerceAtLeast(1f)
                                        pinchFactor = (pinchFactor * zoom).coerceIn(minFactor, maxFactor)
                                    }
                                    pinchLastCentroid = centroid
                                    fixedPreviewPivot = pinchStartCentroid
                                    fixedPreviewScale = pinchFactor
                                    fixedPreviewOffset = pinchLastCentroid - pinchStartCentroid
                                    event.changes.forEach { it.consume() }
                                    continue
                                }
                                if (pinched) {
                                    event.changes.forEach { it.consume() }
                                    if (event.changes.none { it.pressed }) {
                                        val from = pagePoint(pinchStartCentroid, viewport)
                                        val to = pagePoint(pinchLastCentroid, viewport)
                                        fixedPreviewRevision = latestState.value.page?.page?.revision ?: -1L
                                        latestActions.value.onFixedPinchCommit(
                                            from.first,
                                            from.second,
                                            to.first,
                                            to.second,
                                            pinchFactor,
                                        )
                                        ended = true
                                        break
                                    }
                                    continue
                                }
                                val change = event.changes.firstOrNull { it.id == down.id }
                                if (change == null) {
                                    if (longPressed) cancelled = true
                                    break
                                }
                                lastUptime = change.uptimeMillis
                                if (!change.pressed) {
                                    if (longPressed) {
                                        dragEdgeTurnJob?.cancel()
                                        dragEdgeTurnJob = null
                                        change.consume()
                                        latestActions.value.onSelectionEnd()
                                    } else if (scrollingContinuous) {
                                        change.consume()
                                        latestActions.value.onFixedScrollSettle()
                                    } else if (panningFixed) {
                                        val vp = latestState.value.fixedViewport
                                        if (vp != null) {
                                            val nextX = if (vp.travelX > 0.5f) {
                                                (vp.panX - totalDx / vp.travelX).coerceIn(0f, 1f)
                                            } else {
                                                vp.panX
                                            }
                                            val nextY = if (vp.travelY > 0.5f) {
                                                (vp.panY - totalDy / vp.travelY).coerceIn(0f, 1f)
                                            } else {
                                                vp.panY
                                            }
                                            fixedPreviewRevision = latestState.value.page?.page?.revision ?: -1L
                                            latestActions.value.onFixedPan(nextX, nextY)
                                        } else {
                                            fixedPreviewOffset = Offset.Zero
                                        }
                                    } else if (!dragging) {
                                        if (abs(totalDx) < slop && abs(totalDy) < slop) {
                                            val fractionX = (downPage.first / pageWidth).coerceIn(0f, 1f)
                                            val fractionY = (downPage.second / pageHeight).coerceIn(0f, 1f)
                                            val p = pagePoint(change.position, viewport)
                                            val st = latestState.value
                                            val bareFixed = isFixed &&
                                                !st.barsVisible &&
                                                st.sheet == null &&
                                                st.search == null &&
                                                !coversPage(st, latestAnnotations.value)
                                            val inCorner = st.settings?.bookmarkCorner != false &&
                                                (1f - fractionX) * pageWidth <= with(density) { 48.dp.toPx() } &&
                                                fractionY * pageHeight <= with(density) { 48.dp.toPx() }
                                            if (bareFixed && !inCorner) {
                                                val now = change.uptimeMillis
                                                val delta = change.position - lastFixedTapPos
                                                if (pendingFixedTapJob?.isActive == true &&
                                                    now - lastFixedTapTime <= doubleTapTimeout &&
                                                    delta.getDistance() <= doubleTapRadiusPx
                                                ) {
                                                    pendingFixedTapJob?.cancel()
                                                    pendingFixedTapJob = null
                                                    lastFixedTapTime = 0L
                                                    fixedPreviewRevision = st.page?.page?.revision ?: -1L
                                                    latestActions.value.onFixedDoubleTap(p.first, p.second)
                                                } else {
                                                    lastFixedTapTime = now
                                                    lastFixedTapPos = change.position
                                                    pendingFixedTapJob?.cancel()
                                                    val fx = fractionX
                                                    val fy = fractionY
                                                    val px = p.first.roundToInt()
                                                    val py = p.second.roundToInt()
                                                    pendingFixedTapJob = scope.launch {
                                                        delay(doubleTapTimeout)
                                                        latestOnTap.value(fx, fy, px, py)
                                                    }
                                                }
                                            } else {
                                                pendingFixedTapJob?.cancel()
                                                pendingFixedTapJob = null
                                                latestOnTap.value(
                                                    fractionX,
                                                    fractionY,
                                                    p.first.roundToInt(),
                                                    p.second.roundToInt(),
                                                )
                                            }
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
                                        val vp = latestState.value.fixedViewport
                                        val fixedWideSwipe = isFixed &&
                                            (vp?.travelX ?: 0f) <= 0.5f &&
                                            abs(totalDx) > fixedSwipeThresholdPx &&
                                            abs(totalDx) > abs(totalDy)
                                        // No page comes in past the end, but going on opens Finish.
                                        val pastEnd = !isFixed && forward &&
                                            latestState.value.page?.page?.atEnd == true
                                        val commit = if (isFixed) {
                                            fixedWideSwipe
                                        } else {
                                            (neighbour != null || pastEnd) &&
                                                (fraction > 0.25f || abs(velocity) > pageWidth * 0.8f)
                                        }
                                        if (commit) {
                                            latestOnTurn.value(forward, fraction.coerceAtLeast(0.01f))
                                            dragAnimation = scope.launch {
                                                if (!pastEnd) delay(600)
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
                                    val moved = change.position - down.position
                                    if (abs(moved.x) > selectionSlopPx || abs(moved.y) > selectionSlopPx) {
                                        selectionDragged = true
                                    }
                                    val st = latestState.value
                                    val pg = st.page?.page?.page ?: 0
                                    val pages = st.layout?.pages ?: 0
                                    val dir = if (!selectionDragged) 0 else edgeContinuationDirection(
                                        position = change.position,
                                        viewport = viewport,
                                        rtl = rtl,
                                        edgePx = dragEdgeZonePx,
                                        activeHandle = null,
                                        canTurnBackward = pg > 0,
                                        canTurnForward = pg + 1 < pages,
                                    )
                                    if (dir != dragEdgeTurnDir) {
                                        dragEdgeTurnJob?.cancel()
                                        dragEdgeTurnJob = null
                                        dragEdgeTurnDir = dir
                                        if (dir != 0) {
                                            dragEdgeTurnJob = scope.launch {
                                                delay(EDGE_TURN_HOLD_MS)
                                                latestActions.value.onSelectionContinuePage(dir > 0)
                                                dragEdgeTurnDir = 0
                                            }
                                        }
                                    }
                                    continue
                                }
                                val dx = change.position.x - change.previousPosition.x
                                val dy = change.position.y - change.previousPosition.y
                                totalDx += dx
                                totalDy += dy
                                if (!longPressed && !dragging && !panningFixed &&
                                    totalDx * totalDx + totalDy * totalDy > slop * slop
                                ) {
                                    movedTooFar = true
                                }
                                val vp = latestState.value.fixedViewport
                                val isContinuous = isFixed && vp?.continuous == true
                                val canPanX = isFixed && (vp?.travelX ?: 0f) > 0.5f
                                val canPanY = isFixed && (vp?.travelY ?: 0f) > 0.5f
                                if (isContinuous && !scrollingContinuous && !dragging) {
                                    if (!canPanX && abs(totalDx) > slop && abs(totalDx) > abs(totalDy)) {
                                        dragging = true
                                    } else if (abs(totalDy) > slop || (canPanX && abs(totalDx) > slop)) {
                                        scrollingContinuous = true
                                        change.consume()
                                        latestActions.value.onFixedScroll(if (canPanX) -totalDx else 0f, -totalDy)
                                        continue
                                    }
                                } else if (scrollingContinuous) {
                                    change.consume()
                                    latestActions.value.onFixedScroll(if (canPanX) -dx else 0f, -dy)
                                    continue
                                } else if (!panningFixed && !dragging && (canPanX || canPanY) &&
                                    ((canPanX && abs(totalDx) > slop) || (canPanY && abs(totalDy) > slop))
                                ) {
                                    // If only vertical pan is available and gesture is clearly horizontal, swipe steps instead.
                                    if (!canPanX && abs(totalDx) > abs(totalDy)) {
                                        dragging = true
                                    } else {
                                        panningFixed = true
                                    }
                                } else if (!dragging && !panningFixed && abs(totalDx) > slop && abs(totalDx) > abs(totalDy)) {
                                    dragging = true
                                }
                                if (panningFixed && vp != null) {
                                    change.consume()
                                    val shiftX = if (canPanX) {
                                        val clamped = (vp.panX - totalDx / vp.travelX).coerceIn(0f, 1f)
                                        -(clamped - vp.panX) * vp.travelX
                                    } else {
                                        0f
                                    }
                                    val shiftY = if (canPanY) {
                                        val clamped = (vp.panY - totalDy / vp.travelY).coerceIn(0f, 1f)
                                        -(clamped - vp.panY) * vp.travelY
                                    } else {
                                        0f
                                    }
                                    fixedPreviewScale = 1f
                                    fixedPreviewPivot = Offset.Zero
                                    fixedPreviewOffset = Offset(shiftX, shiftY)
                                } else if (dragging) {
                                    change.consume()
                                    val forward = swipeTurnsForward(totalDx, rtl)
                                    val neighbour = if (forward) {
                                        latestState.value.next
                                    } else {
                                        latestState.value.previous
                                    }
                                    val hasImage = neighbour?.bitmap != null
                                    dragOffset = if (!animateTurns) 0f else if (hasImage) {
                                        totalDx.coerceIn(-pageWidth, pageWidth)
                                    } else {
                                        totalDx * 0.2f
                                    }
                                }
                            }
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            if (longPressed) cancelled = true
                            throw e
                        } finally {
                            dragEdgeTurnJob?.cancel()
                            if (longPressed && !ended) {
                                if (cancelled) latestActions.value.onSelectionCancel()
                                else latestActions.value.onSelectionEnd()
                            }
                            if (scrollingContinuous && !ended) latestActions.value.onFixedScrollSettle()
                            if (!ended && (pinched || panningFixed)) {
                                // Nothing was committed, so no new page will clear the preview.
                                fixedPreviewScale = 1f
                                fixedPreviewOffset = Offset.Zero
                                fixedPreviewPivot = Offset.Zero
                                fixedPreviewRevision = null
                            }
                            if (!ended && dragging) dragOffset = 0f
                        }
                    }
                },
        ) {
            if (shownSlide != null) {
                val enterSign = if (shownSlide.forward != rtl) 1f else -1f
                val fromX = -progress * pageWidth * enterSign
                val toX = (1f - progress) * pageWidth * enterSign
                drawPageFrame(shownSlide.from.bitmap, viewport, fromX, twoPagesShown, spreadRule, spreadTopInsetPx, spreadBottomInsetPx)
                drawPageFrame(shownSlide.to.bitmap, viewport, toX, twoPagesShown, spreadRule, spreadTopInsetPx, spreadBottomInsetPx)
            } else if (drag != 0f) {
                val forward = if (rtl) drag > 0 else drag < 0
                val neighbour = if (forward) state.next else state.previous
                if (neighbour?.bitmap != null) {
                    val enterSign = if (forward != rtl) 1f else -1f
                    val fraction = (abs(drag) / pageWidth).coerceIn(0f, 1f)
                    drawPageFrame(state.page?.bitmap, viewport, -fraction * pageWidth * enterSign, twoPagesShown, spreadRule, spreadTopInsetPx, spreadBottomInsetPx)
                    drawPageFrame(neighbour.bitmap, viewport, (1f - fraction) * pageWidth * enterSign, twoPagesShown, spreadRule, spreadTopInsetPx, spreadBottomInsetPx)
                } else {
                    drawPageFrame(state.page?.bitmap, viewport, drag, twoPagesShown, spreadRule, spreadTopInsetPx, spreadBottomInsetPx)
                }
            } else if (state.layout?.fixed == true && (fixedPreviewScale != 1f || fixedPreviewOffset != Offset.Zero)) {
                withTransform({
                    translate(fixedPreviewOffset.x, fixedPreviewOffset.y)
                    scale(fixedPreviewScale, fixedPreviewScale, pivot = fixedPreviewPivot)
                }) {
                    drawPageFrame(state.page?.bitmap, viewport, 0f, twoPagesShown, spreadRule, spreadTopInsetPx, spreadBottomInsetPx)
                }
            } else {
                drawPageFrame(state.page?.bitmap, viewport, 0f, twoPagesShown, spreadRule, spreadTopInsetPx, spreadBottomInsetPx)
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
        PageTextSemanticsOverlay(
            content = accessibleContent,
            viewport = viewport,
            strings = strings,
        )
        }
        Box(modifier = Modifier.fillMaxSize().readerContentActive(!contentExcluded)) {
            ReaderFurnitureOverlay(
                state = state,
                annotations = annotations,
                viewport = viewport,
                actions = actions,
                display = display,
            )
        }
        // Reading brightness: a black layer over the page and its furniture,
        // never over sheets, menus or the controls. It takes no touches and
        // has no semantics.
        val dim = dimAlpha(brightness)
        if (dim > 0f) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = dim)))
        }
        if (showLoading && state.page == null) {
            CircularProgressIndicator(
                modifier = Modifier
                    .align(Alignment.Center)
                    .semantics { contentDescription = loadingLabel },
            )
        }
        val footerRoom = state.settings?.let {
            furniturePlacement(it.pageLayout, state.layout?.fixed == true).footerRoom
        } ?: 24f
        val bottomInset = with(density) { viewport.bottom.toDp() }
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = if (controlsVisible) 208.dp else bottomInset + footerRoom.dp + 8.dp),
        )
        ReaderAnnotationOverlays(
            ui = annotations,
            viewport = viewport,
            currentPage = state.page?.page,
            actions = actions,
        )
        Box(modifier = Modifier.fillMaxSize().readerContentActive(!contentExcluded)) {
            ReaderBars(
                visible = controlsVisible,
                state = state,
                annotations = annotations,
                viewport = viewport,
                actions = actions,
            )
        }
        val showReturnOnPage = !controlsVisible &&
            state.returnHistory.places > 0 &&
            state.returnHistory.turns <= RETURN_ON_PAGE_TURNS &&
            state.search == null &&
            !coversPage(state, annotations)
        if (showReturnOnPage) {
            ReaderReturnPill(
                history = state.returnHistory,
                labelVisible = state.returnLabelVisible,
                onReturn = actions.onGoBack,
                onClose = actions.onClearReturn,
                elevated = true,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = bottomInset + footerRoom.dp + 8.dp),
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
            val large = state.settings?.largeDefinitions == true
            ReaderLookupCard(
                lookup = lookup,
                annotations = annotations,
                viewport = viewport,
                position = state.settings?.definitionPosition ?: DefinitionPosition.Automatic,
                large = large,
                highlightColor = state.settings?.highlight?.color ?: HighlightColor.Yellow,
                lookupActions = actions.lookup,
                actions = actions,
                tool = when {
                    wikipedia != null -> LookupTool.Wikipedia
                    translation != null -> LookupTool.Translate
                    else -> LookupTool.Dictionary
                },
            )
            if (lookup.details) ReaderLookupSheet(lookup, large, actions.lookup)
            if (wikipedia != null) {
                ReaderWikipediaSheet(
                    wikipedia = wikipedia,
                    large = large,
                    actions = actions.lookup.wikipedia,
                    onAdjustSelection = actions.onSelectionAdjustMenu.takeIf { annotations.selection != null },
                )
            }
            if (translation != null) {
                ReaderTranslationSheet(
                    translation = translation,
                    large = large,
                    actions = actions.lookup.translation,
                    onAdjustSelection = actions.onSelectionAdjustMenu.takeIf { annotations.selection != null },
                )
            }
        }
        val sheet = state.sheet
        if (sheet != null) {
            ReaderSheetsHost(
                sheet = sheet,
                state = state,
                annotations = annotations,
                limits = limits,
                onDismiss = actions.onDismissSheet,
                onGoTo = actions.onGoTo,
                onContentsEntry = actions.onContentsEntry,
                onContentsGroup = actions.onContentsGroup,
                onContentsLeftOut = actions.onContentsLeftOut,
                onContentsHideNotes = actions.onContentsHideNotes,
                onGoToPage = actions.onGoToPage,
                onGoToPercent = actions.onGoToPercent,
                onThemeChange = actions.onThemeChange,
                onFontSizeStep = actions.onFontSizeStep,
                onBrightnessChange = actions.onBrightnessChange,
                onBrightnessPreview = { value -> dragBrightness = value },
                onAllSettings = actions.onAllReadingSettings,
                onFixedViewChange = actions.onFixedViewChange,
                onFixedViewReset = actions.onFixedViewReset,
                onOpenDirection = actions.onDirection,
                onReadingDirection = actions.onReadingDirection,
                onOpenPageText = actions.onPageText,
                onCopyPageText = actions.onCopyPageText,
                onSharePageText = actions.onSharePageText,
                onOpenSelectText = actions.onSelectText,
                onSelectPageWord = actions.onSelectPageWord,
                onAdjustSelection = actions.onSelectionAdjust,
                onPaletteStyle = actions.onPaletteStyle,
                onPaletteColor = actions.onPaletteColor,
                onPaletteSave = actions.onPaletteSave,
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
                    onShowResults = actions.onSearchShowResults,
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
        if (annotations.discardConfirm) {
            AlertDialog(
                onDismissRequest = actions.onNoteKeepEditing,
                title = { Text(tr("reader-note-keep-title")) },
                text = { Text(tr("reader-note-keep-body")) },
                confirmButton = {
                    TextButton(onClick = actions.onNoteKeepEditing) {
                        Text(tr("reader-note-keep-editing"))
                    }
                },
                dismissButton = {
                    TextButton(onClick = actions.onNoteDiscard) {
                        Text(tr("reader-note-discard"), color = MaterialTheme.colorScheme.error)
                    }
                },
            )
        }
        if (annotations.bookmarkConfirm) {
            AlertDialog(
                onDismissRequest = actions.onBookmarkConfirmDismiss,
                title = { Text(tr("reader-bookmark-confirm-title")) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(tr("reader-bookmark-confirm-body"))
                        annotations.bookmarkConfirmNotes.forEach { note ->
                            Text(
                                text = note,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 6,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = actions.onBookmarkConfirm) {
                        Text(tr("reader-bookmark-confirm-remove"))
                    }
                },
                dismissButton = {
                    TextButton(onClick = actions.onBookmarkConfirmEdit) {
                        Text(tr("reader-bookmark-confirm-edit"))
                    }
                },
            )
        }
        val externalLink = state.externalLink
        if (externalLink != null) {
            AlertDialog(
                onDismissRequest = actions.onExternalLinkDismiss,
                title = { Text(tr("reader-external-link-title")) },
                text = {
                    Column {
                        Text(externalLink, style = MaterialTheme.typography.bodyMedium)
                        TextButton(
                            onClick = actions.onExternalLinkCopy,
                            contentPadding = PaddingValues(horizontal = 0.dp, vertical = 8.dp),
                        ) {
                            Text(tr("reader-external-link-copy"))
                        }
                    }
                },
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
private fun ReaderReturnPill(
    history: ReturnHistory,
    labelVisible: Boolean,
    onReturn: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    elevated: Boolean = false,
) {
    val label = if (history.label != null) {
        tr("reader-return-page", mapOf("page" to history.label))
    } else {
        tr("reader-return")
    }
    val closeLabel = tr("reader-return-close")
    val reducedMotion = LocalReducedMotion.current
    val collapseMs = if (reducedMotion) 0 else SHORT_MS
    Surface(
        modifier = modifier
            .height(48.dp)
            .blockPointerInput()
            .animateContentSize(tween(collapseMs, easing = StandardEasing)),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.primary,
        shadowElevation = if (elevated) 2.dp else 0.dp,
    ) {
        Row(
            modifier = Modifier.height(48.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .height(48.dp)
                    .clickable(role = Role.Button, onClick = onReturn)
                    .semantics { contentDescription = label }
                    .padding(start = 14.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(VersoIcons.Undo, contentDescription = null, modifier = Modifier.size(18.dp))
                AnimatedVisibility(
                    visible = labelVisible,
                    enter = expandHorizontally(tween(collapseMs, easing = StandardEasing)) + fadeIn(tween(collapseMs)),
                    exit = shrinkHorizontally(tween(collapseMs, easing = StandardEasing)) + fadeOut(tween(collapseMs)),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Spacer(Modifier.width(7.dp))
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
            IconButton(
                onClick = onClose,
                modifier = Modifier.size(48.dp),
            ) {
                Icon(VersoIcons.Close, contentDescription = closeLabel, modifier = Modifier.size(18.dp))
            }
        }
    }
}

/** What the navigation panel shows while the page slider is dragged, without touching the engine. */
internal data class SliderPreview(
    val chapter: String,
    val pageLabel: String,
    val percent: Int,
)

/** Computes chapter, page label and percentage for a slider drag at [progress] (`0..10_000`). */
internal fun previewSliderPosition(
    progress: Int,
    layout: ReaderLayout?,
    contents: ReaderContents?,
    chrome: ReaderChrome?,
): SliderPreview {
    val clamped = progress.coerceIn(0, 10_000)
    val fraction = clamped / 10_000f
    val percent = (clamped / 100f).roundToInt().coerceIn(0, 100)
    val rawPages = layout?.pages ?: 1
    val rawPage = if (rawPages > 1) (fraction * (rawPages - 1)).roundToInt().coerceIn(0, rawPages - 1) else 0
    val chapter = contents?.entries
        ?.takeIf { layout == null || it.isNotEmpty() && contents.generation == layout.generation }
        ?.lastOrNull { it.page <= rawPage }
        ?.title
        ?.takeIf { it.isNotBlank() }
        ?: chrome?.takeIf { layout == null || it.generation == layout.generation }?.chapter?.takeIf { it.isNotBlank() }
        ?: layout?.title.orEmpty()
    val total = layout?.numberedPages?.takeIf { it > 0 }
        ?: layout?.mainPages?.takeIf { it > 0 }
        ?: rawPages.coerceAtLeast(1)
    val number = (fraction * (total - 1).coerceAtLeast(0)).roundToInt().coerceIn(0, (total - 1).coerceAtLeast(0)) + 1
    return SliderPreview(
        chapter = chapter,
        pageLabel = "$number / $total",
        percent = percent,
    )
}

private fun pagePoint(position: Offset, viewport: ReaderViewport): Pair<Float, Float> {
    val width = viewport.screen.width.toFloat().coerceAtLeast(1f)
    val height = viewport.screen.height.toFloat().coerceAtLeast(1f)
    val x = (position.x - viewport.left).coerceIn(0f, width)
    val y = (position.y - viewport.top).coerceIn(0f, height)
    return x to y
}

private fun DrawScope.drawPageFrame(
    bitmap: ImageBitmap?,
    viewport: ReaderViewport,
    xOffset: Float,
    twoPages: Boolean = false,
    spreadRule: Color = Color.Transparent,
    topInsetPx: Float = 0f,
    bottomInsetPx: Float = 0f,
) {
    if (bitmap == null) return
    drawImage(
        image = bitmap,
        srcOffset = IntOffset.Zero,
        srcSize = IntSize(bitmap.width, bitmap.height),
        dstOffset = IntOffset(viewport.left + xOffset.roundToInt(), viewport.top),
        dstSize = IntSize(bitmap.width, bitmap.height),
        filterQuality = FilterQuality.None,
    )
    if (twoPages && spreadRule.alpha > 0f) {
        val x = viewport.left + xOffset + bitmap.width / 2f
        val top = viewport.top + topInsetPx
        val bottom = (viewport.top + bitmap.height - bottomInsetPx).coerceAtLeast(top)
        drawLine(
            color = spreadRule,
            start = Offset(x, top),
            end = Offset(x, bottom),
            strokeWidth = 1.dp.toPx(),
        )
    }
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReaderBars(
    visible: Boolean,
    state: ReaderUiState,
    annotations: ReaderAnnotationUi,
    viewport: ReaderViewport,
    actions: ReaderActions,
) {
    val density = LocalDensity.current
    val startInset = with(density) { viewport.startInset(LocalLayoutDirection.current).toDp() }
    val endInset = with(density) { viewport.endInset(LocalLayoutDirection.current).toDp() }
    val topInset = with(density) { viewport.top.toDp() }
    val bottomInset = with(density) { viewport.bottom.toDp() }
    val gutter = with(density) { viewport.screen.width.toDp() } * 0.05f
    val headOffset = with(density) { 70.dp.roundToPx() }
    val toolsOffset = with(density) { 60.dp.roundToPx() }
    val reducedMotion = LocalReducedMotion.current
    val enterMs = if (reducedMotion) 0 else STANDARD_MS
    val exitMs = if (reducedMotion) 0 else SHORT_MS
    val progressLabel = tr("reader-progress")
    val page = state.page?.page
    val layout = state.layout
    val rtl = layout?.rtl == true
    val bookDirection = if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr
    val contents = state.contents?.takeIf { page != null && it.generation == page.generation }
    val entries = contents?.entries.orEmpty()
    val currentSection = if (page != null) entries.indexOfLast { it.page <= page.page } else -1
    val chapterTitle = entries.getOrNull(currentSection)?.title?.takeIf { it.isNotBlank() }
        ?: layout?.title?.takeIf { it.isNotBlank() }
        ?: tr("reader-contents")
    val hasPreviousChapter = page != null && chapterTarget(entries, page.page, forward = false) != null
    val hasNextChapter = page != null && chapterTarget(entries, page.page, forward = true) != null
    val snapshot = annotations.annotations
    val bookmarked = snapshot != null && page != null &&
        snapshot.generation == page.generation &&
        snapshot.bookmarkedPages.contains(page.page)
    val canBookmark = snapshot != null && snapshot.ready && !snapshot.resolving && page != null &&
        snapshot.generation == page.generation
    val pageProgress = page?.progress ?: 0
    var sliderValue by remember { mutableFloatStateOf(0f) }
    var sliderDragging by remember { mutableStateOf(false) }
    LaunchedEffect(visible) {
        if (!visible) {
            sliderDragging = false
            sliderValue = pageProgress.toFloat()
        }
    }
    LaunchedEffect(pageProgress, page?.generation) {
        if (!sliderDragging) sliderValue = pageProgress.toFloat()
    }
    val sliderPreview = if (sliderDragging) {
        previewSliderPosition(
            progress = sliderValue.roundToInt(),
            layout = layout,
            contents = contents,
            chrome = state.chrome,
        )
    } else {
        null
    }
    val shownChapterTitle = sliderPreview?.chapter ?: chapterTitle
    val strings = LocalStrings.current
    val shownTimeLeft = if (!sliderDragging) {
        state.chrome?.takeIf { layout != null && it.generation == layout.generation }
            ?.let { readerBarText(ReaderBarField.ChapterTime, it, strings, "", null) }
            .orEmpty()
    } else {
        ""
    }
    Box(modifier = Modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = visible,
            enter = slideInVertically(
                animationSpec = tween(enterMs, easing = StandardEasing),
                initialOffsetY = { -headOffset },
            ) + fadeIn(tween(enterMs)),
            exit = slideOutVertically(
                animationSpec = tween(exitMs, easing = StandardEasing),
                targetOffsetY = { -headOffset },
            ) + fadeOut(tween(exitMs)),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth().blockPointerInput(),
                color = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = topInset, start = startInset, end = endInset)
                        .height(60.dp)
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    IconButton(onClick = actions.onBack, modifier = Modifier.size(48.dp)) {
                        Icon(VersoIcons.Back, contentDescription = tr("reader-back"))
                    }
                    Text(
                        text = layout?.title.orEmpty(),
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = actions.onSearch, modifier = Modifier.size(48.dp)) {
                        Icon(VersoIcons.Search, contentDescription = tr("reader-search"))
                    }
                    IconButton(
                        onClick = actions.onBookmark,
                        enabled = canBookmark,
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(
                            if (bookmarked) VersoIcons.BookmarkFilled else VersoIcons.Bookmark,
                            contentDescription = tr(
                                if (bookmarked) "reader-bookmark-remove" else "reader-bookmark-add",
                            ),
                        )
                    }
                }
            }
        }
        AnimatedVisibility(
            visible = visible,
            enter = slideInVertically(
                animationSpec = tween(enterMs, easing = StandardEasing),
                initialOffsetY = { toolsOffset },
            ) + fadeIn(tween(enterMs)),
            exit = slideOutVertically(
                animationSpec = tween(exitMs, easing = StandardEasing),
                targetOffsetY = { toolsOffset },
            ) + fadeOut(tween(exitMs)),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth().blockPointerInput(),
                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                color = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface,
                tonalElevation = 0.dp,
                shadowElevation = 8.dp,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = startInset + gutter, end = endInset + gutter)
                        .padding(top = 8.dp, bottom = bottomInset + 16.dp),
                ) {
                    if (state.returnHistory.places > 0) {
                        ReaderReturnPill(
                            history = state.returnHistory,
                            labelVisible = state.returnLabelVisible,
                            onReturn = actions.onGoBack,
                            onClose = actions.onClearReturn,
                            modifier = Modifier
                                .align(Alignment.CenterHorizontally)
                                .padding(bottom = 4.dp),
                        )
                    }
                    CompositionLocalProvider(LocalLayoutDirection provides bookDirection) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconButton(
                                onClick = actions.onPreviousChapter,
                                enabled = hasPreviousChapter,
                                modifier = Modifier.size(48.dp),
                            ) {
                                Icon(
                                    VersoIcons.ChevronLeft,
                                    contentDescription = tr("reader-chapter-previous"),
                                    modifier = Modifier.graphicsLayer { scaleX = if (rtl) -1f else 1f },
                                )
                            }
                            TextButton(
                                onClick = actions.onContents,
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp),
                                colors = ButtonDefaults.textButtonColors(
                                    contentColor = MaterialTheme.colorScheme.onSurface,
                                ),
                            ) {
                                Text(
                                    text = shownChapterTitle,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            IconButton(
                                onClick = actions.onNextChapter,
                                enabled = hasNextChapter,
                                modifier = Modifier.size(48.dp),
                            ) {
                                Icon(
                                    VersoIcons.ChevronRight,
                                    contentDescription = tr("reader-chapter-next"),
                                    modifier = Modifier.graphicsLayer { scaleX = if (rtl) -1f else 1f },
                                )
                            }
                        }
                        val accent = MaterialTheme.colorScheme.primary
                        val inactiveTrack = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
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
                            thumb = {
                                Box(
                                    Modifier
                                        .size(16.dp)
                                        .background(accent, CircleShape),
                                )
                            },
                            track = { sliderState ->
                                val fraction = (sliderState.value / 10_000f).coerceIn(0f, 1f)
                                Canvas(Modifier.fillMaxWidth().height(6.dp)) {
                                    val radius = size.height / 2f
                                    val corners = CornerRadius(radius, radius)
                                    drawRoundRect(color = inactiveTrack, size = size, cornerRadius = corners)
                                    val activeWidth = size.width * fraction
                                    if (activeWidth > 0f) {
                                        val left = if (layoutDirection == LayoutDirection.Rtl) {
                                            size.width - activeWidth
                                        } else {
                                            0f
                                        }
                                        drawRoundRect(
                                            color = accent,
                                            topLeft = Offset(left, 0f),
                                            size = Size(activeWidth, size.height),
                                            cornerRadius = corners,
                                        )
                                    }
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .semantics { contentDescription = progressLabel },
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable(
                                onClickLabel = tr("reader-go-to"),
                                role = Role.Button,
                                onClick = actions.onGoTo,
                            ),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (page != null && layout != null) {
                            val pageLabel = sliderPreview?.pageLabel ?: page.label.ifBlank {
                                "${page.page + 1} / ${layout.pages}"
                            }
                            val percentValue = sliderPreview?.percent ?: page.percent
                            Text(
                                text = tr("reader-position-page", mapOf("label" to pageLabel)),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (shownTimeLeft.isNotEmpty()) {
                                Text(
                                    text = shownTimeLeft,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 8.dp),
                                )
                            }
                            Text(
                                text = tr("reading-progress", mapOf("percent" to percentValue.toString())),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = actions.onContents, modifier = Modifier.size(48.dp)) {
                            Icon(VersoIcons.List, contentDescription = tr("reader-contents"))
                        }
                        if (layout?.fixed == true) {
                            Surface(
                                onClick = actions.onView,
                                modifier = Modifier.heightIn(min = 48.dp),
                                shape = RoundedCornerShape(26.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.primary,
                            ) {
                                Row(
                                    modifier = Modifier
                                        .padding(horizontal = 15.dp)
                                        .heightIn(min = 48.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                                ) {
                                    Icon(
                                        VersoIcons.Maximize,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = tr("settings-fixed-view"),
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = FontWeight(650),
                                        ),
                                    )
                                }
                            }
                        } else {
                            Surface(
                                onClick = actions.onSettings,
                                modifier = Modifier.heightIn(min = 48.dp),
                                shape = RoundedCornerShape(26.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.primary,
                            ) {
                                Row(
                                    modifier = Modifier
                                        .padding(horizontal = 15.dp)
                                        .heightIn(min = 48.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                                ) {
                                    Text(
                                        text = "Aa",
                                        style = MaterialTheme.typography.headlineSmall.copy(
                                            fontFamily = FontFamily.Serif,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 20.sp,
                                            lineHeight = 24.sp,
                                        ),
                                    )
                                    Text(
                                        text = tr("settings-text"),
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = FontWeight(650),
                                        ),
                                    )
                                }
                            }
                        }
                        IconButton(onClick = actions.onSavedPassages, modifier = Modifier.size(48.dp)) {
                            Icon(VersoIcons.Notes, contentDescription = tr("reader-saved-passages"))
                        }
                        IconButton(onClick = actions.onMore, modifier = Modifier.size(48.dp)) {
                            Icon(VersoIcons.More, contentDescription = tr("reader-more"))
                        }
                    }
                }
            }
        }
    }
}

/**
 * Keeps touches on an overlay from reaching the page below. Only the press is
 * consumed: taking its moves too would cancel a hold on a button inside as
 * soon as the finger wavers.
 */
internal fun Modifier.blockPointerInput(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent()
            event.changes.forEach { if (it.changedToDown()) it.consume() }
        }
    }
}

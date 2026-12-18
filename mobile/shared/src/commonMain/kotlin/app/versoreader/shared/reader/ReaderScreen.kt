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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.versoreader.shared.core.ContentsEntry
import app.versoreader.shared.core.Theme
import app.versoreader.shared.i18n.tr
import app.versoreader.shared.ui.VersoIcons
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val SLIDE_MS = 200
private const val SPRING_BACK_MS = 150
private const val LOADING_DELAY_MS = 300L

/** The reader's callbacks, grouped to keep the screen signature short. */
data class ReaderActions(
    val onTap: (Float) -> Unit,
    val onTurn: (forward: Boolean, initialProgress: Float) -> Unit,
    val onSlideFrame: (Long) -> Unit,
    val onSlideFinished: (Long) -> Unit,
    val onBack: () -> Unit,
    val onProgress: (Int) -> Unit,
    val onNoticeShown: (Long) -> Unit,
    val onContents: () -> Unit,
    val onGoTo: () -> Unit,
    val onSettings: () -> Unit,
    val onDismissSheet: () -> Unit,
    val onContentsEntry: (ContentsEntry) -> Unit,
    val onGoToPage: (String) -> Boolean,
    val onGoToPercent: (String) -> Boolean,
    val onThemeChange: (Theme) -> Unit,
    val onFontChange: (String) -> Unit,
    val onFontSizeChange: (Float) -> Unit,
    val onMarginsChange: (Int) -> Unit,
    val onLineSpacingChange: (Int) -> Unit,
)

/** The reading screen: the current page, tap zones, swipes and the bars. */
@Composable
fun ReaderScreen(
    state: ReaderUiState,
    viewport: ReaderViewport,
    actions: ReaderActions,
    display: ReaderDisplay? = null,
) {
    val fixed = state.layout?.fixed == true
    val theme = if (fixed) Theme.Light else state.settings?.theme ?: Theme.Light
    val lightBackground = theme == Theme.Light || theme == Theme.Sepia
    display?.systemBarAppearance(lightBackground)
    val colorScheme = remember(theme) { readerColorScheme(theme) }
    MaterialTheme(colorScheme = colorScheme) {
        ReaderScreenBody(state, viewport, actions)
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun ReaderScreenBody(
    state: ReaderUiState,
    viewport: ReaderViewport,
    actions: ReaderActions,
) {
    val onTap = actions.onTap
    val onTurn = actions.onTurn
    val onSlideFrame = actions.onSlideFrame
    val onSlideFinished = actions.onSlideFinished
    val onBack = actions.onBack
    val onNoticeShown = actions.onNoticeShown
    BackHandler(enabled = true) {
        if (state.sheet != null) actions.onDismissSheet() else onBack()
    }
    val rtl = state.layout?.rtl == true
    val background = state.layout?.let { Color(it.backgroundColor) } ?: MaterialTheme.colorScheme.background
    val slide = state.slide
    val slideProgress = remember { Animatable(1f) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    var dragAnimation by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()
    val pageWidth = viewport.screen.width.toFloat().coerceAtLeast(1f)
    val latestState = rememberUpdatedState(state)
    val latestOnTap = rememberUpdatedState(onTap)
    val latestOnTurn = rememberUpdatedState(onTurn)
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

    LaunchedEffect(slide?.id) {
        dragAnimation?.cancel()
        dragAnimation = null
        dragOffset = 0f
        if (slide == null) {
            slideProgress.snapTo(1f)
            return@LaunchedEffect
        }
        val start = slide.initialProgress.coerceIn(0f, 1f)
        slideProgress.snapTo(start)
        withFrameNanos { }
        onSlideFrame(slide.id)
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
        val progress = slideProgress.value
        val drag = dragOffset
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .semantics { customActions = pageActions }
                .pointerInput(rtl, viewport) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        dragAnimation?.cancel()
                        dragAnimation = null
                        val startX = down.position.x
                        var totalDx = 0f
                        var totalDy = 0f
                        var dragging = false
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                if (!dragging) {
                                    val slop = viewConfiguration.touchSlop
                                    if (abs(totalDx) < slop && abs(totalDy) < slop) {
                                        val fraction = ((startX - viewport.left) / pageWidth).coerceIn(0f, 1f)
                                        latestOnTap.value(fraction)
                                    }
                                } else {
                                    val elapsed = (change.uptimeMillis - down.uptimeMillis).coerceAtLeast(1)
                                    val velocity = totalDx * 1000f / elapsed
                                    val forward = if (rtl) totalDx > 0 else totalDx < 0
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
                                                    animationSpec = tween(SPRING_BACK_MS),
                                                ) { value, _ -> dragOffset = value }
                                            }
                                        }
                                    } else {
                                        val from = dragOffset
                                        dragAnimation = scope.launch {
                                            animate(
                                                initialValue = from,
                                                targetValue = 0f,
                                                animationSpec = tween(SPRING_BACK_MS, easing = FastOutSlowInEasing),
                                            ) { value, _ -> dragOffset = value }
                                        }
                                    }
                                }
                                break
                            }
                            val dx = change.position.x - change.previousPosition.x
                            val dy = change.position.y - change.previousPosition.y
                            totalDx += dx
                            totalDy += dy
                            if (!dragging && abs(totalDx) > viewConfiguration.touchSlop && abs(totalDx) > abs(totalDy)) {
                                dragging = true
                            }
                            if (dragging) {
                                change.consume()
                                val forward = if (rtl) totalDx > 0 else totalDx < 0
                                val neighbour = if (forward) {
                                    latestState.value.next
                                } else {
                                    latestState.value.previous
                                }
                                val hasImage = neighbour?.bitmap != null
                                dragOffset = if (hasImage) {
                                    totalDx.coerceIn(-pageWidth, pageWidth)
                                } else {
                                    totalDx * 0.2f
                                }
                            }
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
        if (state.barsVisible) {
            ReaderBars(
                state = state,
                viewport = viewport,
                actions = actions,
            )
        }
        val sheet = state.sheet
        if (sheet != null) {
            ReaderSheetsHost(
                sheet = sheet,
                state = state,
                onDismiss = actions.onDismissSheet,
                onContentsEntry = actions.onContentsEntry,
                onGoToPage = actions.onGoToPage,
                onGoToPercent = actions.onGoToPercent,
                onThemeChange = actions.onThemeChange,
                onFontChange = actions.onFontChange,
                onFontSizeChange = actions.onFontSizeChange,
                onMarginsChange = actions.onMarginsChange,
                onLineSpacingChange = actions.onLineSpacingChange,
            )
        }
    }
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

@Composable
private fun ReaderBars(
    state: ReaderUiState,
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
                IconButton(onClick = actions.onContents) {
                    Icon(VersoIcons.Contents, contentDescription = tr("reader-contents"))
                }
                IconButton(onClick = actions.onGoTo) {
                    Icon(VersoIcons.GoTo, contentDescription = tr("reader-go-to"))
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

private fun Modifier.blockPointerInput(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent()
            event.changes.forEach { it.consume() }
        }
    }
}

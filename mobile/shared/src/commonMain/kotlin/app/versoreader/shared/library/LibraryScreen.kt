package app.versoreader.shared.library

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items as listItems
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.versoreader.shared.LibrarySwipeHandover
import app.versoreader.shared.LocalReducedMotion
import app.versoreader.shared.PagerCoordinator
import app.versoreader.shared.STANDARD_MS
import app.versoreader.shared.blockHorizontalScrollConnection
import app.versoreader.shared.isPagerIndexActive
import app.versoreader.shared.librarySwipeHandoverConnection
import app.versoreader.shared.pagerPageActive
import app.versoreader.shared.shouldSnapPagerJump
import app.versoreader.shared.core.BookItem
import app.versoreader.shared.core.BookStatus
import app.versoreader.shared.core.CollectionPreviews
import app.versoreader.shared.core.LibraryBrowse
import app.versoreader.shared.core.LibraryGroup
import app.versoreader.shared.core.LibraryGroupCover
import app.versoreader.shared.core.LibraryGroupSort
import app.versoreader.shared.core.LibrarySort
import app.versoreader.shared.covers.BookCover
import app.versoreader.shared.design.Layout
import app.versoreader.shared.design.VersoChip
import app.versoreader.shared.design.VersoIcons as DesignIcons
import app.versoreader.shared.i18n.tr
import app.versoreader.shared.imports.ImportStatus
import app.versoreader.shared.imports.ImportStatusLine
import app.versoreader.shared.ui.VersoIcons as UiIcons
import coil3.ImageLoader
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Duration of sort placement, layout crossfade and scroll-back motion; reduced motion snaps. */
internal fun libraryMotionMillis(reducedMotion: Boolean): Int = if (reducedMotion) 0 else STANDARD_MS

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    state: LibraryUiState,
    importStatus: ImportStatus?,
    imageLoader: ImageLoader,
    onToggleViewMode: () -> Unit,
    onSortChange: (LibrarySort) -> Unit,
    onBrowseChange: (LibraryBrowse) -> Unit,
    onOpenGroup: (LibraryGroup) -> Unit,
    onCloseGroup: () -> Unit,
    onOpenSearch: () -> Unit,
    onCloseSearch: () -> Unit,
    onQueryChange: (String) -> Unit,
    onSearchAllChange: (Boolean) -> Unit = {},
    onOpenBook: (BookItem) -> Unit,
    onBookActions: (BookItem) -> Unit,
    onGroupActions: (LibraryGroup) -> Unit = {},
    onOpenCurrentGroupActions: () -> Unit = {},
    onNewCollection: () -> Unit = {},
    onNewFolder: () -> Unit = {},
    onStartSelection: () -> Unit = {},
    onCancelSelection: () -> Unit = {},
    onToggleSelectBook: (String) -> Unit = {},
    onToggleSelectGroup: (String) -> Unit = {},
    onSelectAll: () -> Unit = {},
    onSelectionActions: () -> Unit = {},
    onImport: () -> Unit,
    collectionPreviews: CollectionPreviews = CollectionPreviews.Mosaics,
    showSeriesBadges: Boolean = true,
    showFormatBadges: Boolean = true,
    onGroupSortChange: (LibraryGroupSort) -> Unit = {},
    onGoToPath: (Int) -> Unit = {},
    savedPosition: (String) -> LibraryPosition = { LibraryPosition() },
    onPositionChange: (String, LibraryPosition) -> Unit = { _, _ -> },
    canSwipe: Boolean = true,
    onBrowseSwipe: (LibraryBrowse) -> Unit = onBrowseChange,
) {
    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        BoxWithConstraints(
            modifier = Modifier.fillMaxSize().padding(padding).statusBarsPadding(),
        ) {
            val gutter = Layout.gutter(maxWidth)
            val wide = maxWidth >= 600.dp
            Column(modifier = Modifier.fillMaxSize()) {
                LibraryHeader(
                    state = state,
                    onCloseSearch = onCloseSearch,
                    onCloseGroup = onCloseGroup,
                    onOpenSearch = onOpenSearch,
                    onToggleViewMode = onToggleViewMode,
                    onImport = onImport,
                    gutter = gutter,
                )
                if (state.searchActive) {
                    OutlinedTextField(
                        value = state.query,
                        onValueChange = onQueryChange,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = gutter, vertical = 8.dp),
                        singleLine = true,
                        placeholder = { Text(tr("library-search-placeholder")) },
                        leadingIcon = { Icon(UiIcons.Search, contentDescription = null) },
                        trailingIcon = {
                            if (state.query.isNotEmpty()) {
                                IconButton(onClick = { onQueryChange("") }) {
                                    Icon(UiIcons.Close, contentDescription = tr("library-search-clear"))
                                }
                            }
                        },
                    )
                    if (state.path.isNotEmpty() || state.browse != LibraryBrowse.AllBooks) {
                        SearchScopeRow(
                            browse = state.browse,
                            path = state.path,
                            all = state.searchAll,
                            gutter = gutter,
                            onAllChange = onSearchAllChange,
                        )
                    }
                } else if (state.path.isNotEmpty()) {
                    LibraryBreadcrumbs(
                        browse = state.browse,
                        path = state.path,
                        gutter = gutter,
                        onGoToPath = onGoToPath,
                    )
                } else {
                    LibraryTabs(
                        selected = state.browse,
                        gutter = gutter,
                        onBrowseChange = onBrowseChange,
                    )
                }
                ImportStatusLine(importStatus, Modifier.padding(horizontal = gutter))
                val pageContent: @Composable (LibraryUiState) -> Unit = { pageState ->
                    Column(modifier = Modifier.fillMaxSize()) {
                        LibraryTools(
                            state = pageState,
                            gutter = gutter,
                            onSortChange = onSortChange,
                            onGroupSortChange = onGroupSortChange,
                            onNewCollection = onNewCollection,
                            onNewFolder = onNewFolder,
                            onStartSelection = onStartSelection,
                            onCancelSelection = onCancelSelection,
                            onSelectAll = onSelectAll,
                            onSelectionActions = onSelectionActions,
                            onOpenCurrentGroupActions = onOpenCurrentGroupActions,
                        )
                        LibraryContent(
                            state = pageState,
                            imageLoader = imageLoader,
                            gutter = gutter,
                            wide = wide,
                            collectionPreviews = collectionPreviews,
                            showSeriesBadges = showSeriesBadges,
                            showFormatBadges = showFormatBadges,
                            savedPosition = savedPosition,
                            onPositionChange = onPositionChange,
                            onOpenGroup = onOpenGroup,
                            onOpenBook = onOpenBook,
                            onBookActions = onBookActions,
                            onGroupActions = onGroupActions,
                            onToggleSelectBook = onToggleSelectBook,
                            onToggleSelectGroup = onToggleSelectGroup,
                            onImport = onImport,
                        )
                    }
                }
                if (!state.searchActive && state.path.isEmpty()) {
                    LibraryTabPager(
                        browse = state.browse,
                        userScrollEnabled = canSwipe && !state.selectionActive,
                        onBrowseSettled = onBrowseSwipe,
                        modifier = Modifier.weight(1f),
                    ) { pageBrowse ->
                        pageContent(state.pageState(pageBrowse))
                    }
                } else {
                    Box(modifier = Modifier.weight(1f)) {
                        pageContent(state)
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryTabPager(
    browse: LibraryBrowse,
    userScrollEnabled: Boolean,
    onBrowseSettled: (LibraryBrowse) -> Unit,
    modifier: Modifier = Modifier,
    pageContent: @Composable (LibraryBrowse) -> Unit,
) {
    val reduced = LocalReducedMotion.current
    val focusManager = LocalFocusManager.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val state = rememberPagerState(initialPage = browse.ordinal) { LibraryBrowse.entries.size }
    val coordinator = remember(state) {
        PagerCoordinator(browse.ordinal, LibraryBrowse.entries.size).also {
            it.onModelIndex(browse.ordinal, state.settledPage)
        }
    }
    val handover = remember(state) {
        LibrarySwipeHandover(
            pageCount = LibraryBrowse.entries.size,
            currentPage = { state.currentPage },
            settledPage = { state.settledPage },
            isScrollInProgress = { state.isScrollInProgress },
        )
    }
    val handoverConnection = remember(handover, rtl) {
        librarySwipeHandoverConnection(handover, rtl)
    }
    var initialized by remember(state) { mutableStateOf(false) }
    var lastBrowse by remember(state) { mutableStateOf(browse) }
    val latestOnBrowseSettled by rememberUpdatedState(onBrowseSettled)
    val latestBrowse by rememberUpdatedState(browse)

    SideEffect {
        if (browse.ordinal != coordinator.selectedIndex) {
            coordinator.onModelIndex(browse.ordinal, state.settledPage)
        }
    }
    LaunchedEffect(state, browse, reduced) {
        val firstSync = !initialized
        initialized = true
        if (!firstSync && lastBrowse != browse) {
            focusManager.clearFocus()
        }
        lastBrowse = browse
        coordinator.onModelIndex(browse.ordinal, state.settledPage)
        if (state.currentPage != browse.ordinal || state.currentPageOffsetFraction != 0f) {
            val scrollJob = launch {
                if (shouldSnapPagerJump(firstSync, reduced, state.currentPage, browse.ordinal)) {
                    state.scrollToPage(browse.ordinal)
                } else {
                    state.animateScrollToPage(browse.ordinal, animationSpec = tween(STANDARD_MS))
                }
            }
            scrollJob.join()
            // A touch-stop or nested-scroll drag cancels the scroll without emitting
            // DragInteraction.Start on this pager; release pendingTarget and reconcile.
            if (scrollJob.isCancelled && isActive) {
                coordinator.onUserDragStart()
                if (!state.isScrollInProgress) {
                    val next = coordinator.onPagerState(state.settledPage, false)
                    if (next != null && next != latestBrowse.ordinal) {
                        latestOnBrowseSettled(LibraryBrowse.entries[next])
                    }
                }
            }
        }
    }
    LaunchedEffect(state) {
        launch {
            state.interactionSource.interactions.collect { interaction ->
                if (interaction is DragInteraction.Start) {
                    coordinator.onUserDragStart()
                    if (!handover.isHandedOver) handover.onGestureStart()
                } else if (interaction is DragInteraction.Cancel) {
                    handover.onGestureEnd()
                }
            }
        }
        snapshotFlow { state.settledPage to state.isScrollInProgress }
            .distinctUntilChanged()
            .collect { (settledPage, scrolling) ->
                val next = coordinator.onPagerState(settledPage, scrolling)
                if (next != null && next != latestBrowse.ordinal) {
                    latestOnBrowseSettled(LibraryBrowse.entries[next])
                }
            }
    }

    val flingBehavior = if (reduced) {
        PagerDefaults.flingBehavior(state = state, snapAnimationSpec = snap())
    } else {
        PagerDefaults.flingBehavior(state = state)
    }

    HorizontalPager(
        state = state,
        modifier = modifier.fillMaxSize().nestedScroll(handoverConnection),
        userScrollEnabled = userScrollEnabled,
        beyondViewportPageCount = 1,
        flingBehavior = flingBehavior,
        key = { LibraryBrowse.entries[it].name },
    ) { page ->
        val item = LibraryBrowse.entries[page]
        val active = isPagerIndexActive(page, browse.ordinal, state.settledPage)
        Box(Modifier.fillMaxSize().pagerPageActive(active)) {
            pageContent(item)
        }
    }
}

@Composable
private fun LibraryHeader(
    state: LibraryUiState,
    onCloseSearch: () -> Unit,
    onCloseGroup: () -> Unit,
    onOpenSearch: () -> Unit,
    onToggleViewMode: () -> Unit,
    onImport: () -> Unit,
    gutter: Dp,
) {
    val screenHeight = LocalWindowInfo.current.containerDpSize.height
    val height = (screenHeight * 0.09f).coerceIn(60.dp, 80.dp)
    val nested = state.path.isNotEmpty()
    val canGoBack = state.searchActive || nested || state.fromDetails
    val title = when {
        state.searchActive -> tr("library-search")
        nested -> segmentName(state.path.last(), state.browse)
        else -> tr("library-title")
    }
    Row(
        modifier = Modifier.fillMaxWidth().height(height).padding(start = (gutter - 10.dp).coerceAtLeast(0.dp), end = (gutter - 10.dp).coerceAtLeast(0.dp)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (canGoBack) {
            IconButton(onClick = { if (state.searchActive) onCloseSearch() else onCloseGroup() }) {
                val backLabel = if (state.searchActive || (state.fromDetails && !nested)) "library-back" else "library-go-up"
                Icon(UiIcons.ArrowBack, contentDescription = tr(backLabel))
            }
        }
        Text(
            text = title,
            modifier = Modifier.weight(1f).padding(start = if (canGoBack) 0.dp else 10.dp),
            style = if (!state.searchActive && !nested) {
                MaterialTheme.typography.displaySmall
            } else {
                MaterialTheme.typography.headlineSmall
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (!state.searchActive) {
            IconButton(onClick = onOpenSearch) {
                Icon(UiIcons.Search, contentDescription = tr("library-search"))
            }
        }
        val grid = state.viewMode == LibraryViewMode.Grid
        IconButton(onClick = onToggleViewMode) {
            Icon(
                imageVector = if (grid) UiIcons.List else UiIcons.Grid,
                contentDescription = tr(if (grid) "show-list" else "show-grid"),
            )
        }
        if (!state.searchActive) {
            IconButton(onClick = onImport) {
                Icon(UiIcons.Add, contentDescription = tr("import-books"))
            }
        }
    }
}

@Composable
private fun SearchScopeRow(
    browse: LibraryBrowse,
    path: List<LibrarySegment>,
    all: Boolean,
    gutter: Dp,
    onAllChange: (Boolean) -> Unit,
) {
    val scopeLabel = if (path.isEmpty()) {
        tr(browseLabelId(browse))
    } else {
        when {
            path.size >= 2 && (browse == LibraryBrowse.Authors || browse == LibraryBrowse.Genres) ->
                tr("library-scope-series")
            browse == LibraryBrowse.Folders -> tr("library-scope-folder")
            browse == LibraryBrowse.Authors -> tr("library-scope-author")
            browse == LibraryBrowse.Genres -> tr("library-scope-genre")
            else -> tr("library-scope-group")
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = gutter, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VersoChip(
            label = tr("library-search-all-books"),
            selected = all,
            onClick = { onAllChange(true) },
        )
        VersoChip(
            label = scopeLabel,
            selected = !all,
            onClick = { onAllChange(false) },
        )
    }
}

@Composable
private fun LibraryTabs(
    selected: LibraryBrowse,
    gutter: Dp,
    onBrowseChange: (LibraryBrowse) -> Unit,
) {
    val listState = rememberLazyListState()
    val reduced = LocalReducedMotion.current
    val scrollBlocker = remember { blockHorizontalScrollConnection() }
    LaunchedEffect(selected, reduced) {
        val index = LibraryBrowse.entries.indexOf(selected)
        if (index >= 0) {
            if (reduced) listState.scrollToItem(index) else listState.animateScrollToItem(index)
        }
    }
    LazyRow(
        state = listState,
        modifier = Modifier.fillMaxWidth().nestedScroll(scrollBlocker),
        contentPadding = PaddingValues(horizontal = gutter, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        listItems(LibraryBrowse.entries, key = { it.name }) { browse ->
            VersoTabChip(
                label = tr(browseLabelId(browse)),
                selected = selected == browse,
                onClick = { onBrowseChange(browse) },
            )
        }
    }
}

@Composable
private fun VersoTabChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = Modifier.heightIn(min = Layout.touchTarget).clip(Layout.pill)
            .background(if (selected) colors.primary else colors.surface)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (selected) colors.onPrimary else colors.onSurfaceVariant,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

@Composable
private fun LibraryBreadcrumbs(
    browse: LibraryBrowse,
    path: List<LibrarySegment>,
    gutter: Dp,
    onGoToPath: (Int) -> Unit,
) {
    val scrollState = rememberScrollState()
    LaunchedEffect(path) {
        withFrameNanos { }
        scrollState.scrollTo(scrollState.maxValue)
    }
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(scrollState)
            .padding(horizontal = gutter, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        CrumbButton(label = tr(browseLabelId(browse)), onClick = { onGoToPath(0) })
        Icon(
            UiIcons.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(14.dp),
        )
        for (index in 0 until path.size - 1) {
            CrumbButton(
                label = segmentName(path[index], browse),
                onClick = { onGoToPath(index + 1) },
            )
            Icon(
                UiIcons.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(14.dp),
            )
        }
        Text(
            text = segmentName(path.last(), browse),
            modifier = Modifier.padding(horizontal = 4.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

@Composable
private fun CrumbButton(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier.heightIn(min = Layout.touchTarget).clip(Layout.pill)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

@Composable
private fun LibraryTools(
    state: LibraryUiState,
    gutter: Dp,
    onSortChange: (LibrarySort) -> Unit,
    onGroupSortChange: (LibraryGroupSort) -> Unit,
    onNewCollection: () -> Unit,
    onNewFolder: () -> Unit,
    onStartSelection: () -> Unit,
    onCancelSelection: () -> Unit,
    onSelectAll: () -> Unit,
    onSelectionActions: () -> Unit,
    onOpenCurrentGroupActions: () -> Unit,
) {
    val groupSortView = !state.searchActive && libraryUsesGroupSort(state.browse, state.path)
    val statusRoot = !state.searchActive && state.browse == LibraryBrowse.Status && state.path.isEmpty()
    val hasItems = state.books?.isNotEmpty() == true || state.groups.isNotEmpty()
    val sortable = !state.seriesOrder && !statusRoot && hasItems
    var open by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = gutter),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (state.selectionActive) {
            IconButton(onClick = onCancelSelection) {
                Icon(DesignIcons.Close, contentDescription = tr("library-select-cancel"))
            }
            Text(
                text = tr("library-selected-count", mapOf("count" to state.selectedCount.toString())),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            TextButton(onClick = onSelectAll) {
                Text(tr("library-select-all"))
            }
            TextButton(
                onClick = onSelectionActions,
                enabled = state.selectedCount > 0,
            ) {
                Text(tr("library-actions"))
            }
            return
        }
        Box(modifier = Modifier.weight(1f)) {
            when {
                state.seriesOrder -> Text(
                    text = tr("library-series-order"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
                sortable -> Box {
                    val sortLabel = if (groupSortView) {
                        tr(groupSortLabelId(state.groupSort))
                    } else {
                        tr(sortLabelId(state.sort))
                    }
                    val sortDescription = tr("library-sort-current", mapOf("sort" to sortLabel))
                    Row(
                        modifier = Modifier.heightIn(min = Layout.touchTarget)
                            .clickable(role = Role.Button) { open = true }
                            .semantics { contentDescription = sortDescription }
                            .padding(end = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            UiIcons.Sort,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(17.dp),
                        )
                        Text(
                            text = sortLabel,
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                        )
                    }
                    DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                        if (groupSortView) {
                            LibraryGroupSort.entries.forEach { sort ->
                                DropdownMenuItem(
                                    text = { Text(tr(groupSortLabelId(sort))) },
                                    onClick = {
                                        open = false
                                        onGroupSortChange(sort)
                                    },
                                    trailingIcon = {
                                        if (state.groupSort == sort) Icon(UiIcons.Check, contentDescription = null)
                                    },
                                )
                            }
                        } else {
                            LibrarySort.entries.forEach { sort ->
                                DropdownMenuItem(
                                    text = { Text(tr(sortLabelId(sort))) },
                                    onClick = {
                                        open = false
                                        onSortChange(sort)
                                    },
                                    trailingIcon = {
                                        if (state.sort == sort) Icon(UiIcons.Check, contentDescription = null)
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
        if (!state.searchActive && state.browse == LibraryBrowse.Collections && state.path.isEmpty()) {
            TextButton(onClick = onNewCollection) {
                Text(tr("library-new-collection"))
            }
        }
        if (!state.searchActive && state.browse == LibraryBrowse.Folders &&
            isLinkedFolderPath(state.currentFolder)
        ) {
            TextButton(onClick = onNewFolder) {
                Text(tr("library-new-folder"))
            }
        }
        if (hasItems) {
            TextButton(onClick = onStartSelection) {
                Text(tr("library-select"))
            }
        }
        if (!state.searchActive && state.path.isNotEmpty() &&
            (state.browse == LibraryBrowse.Folders || state.browse == LibraryBrowse.Collections)
        ) {
            val openName = segmentName(state.path.last(), state.browse)
            IconButton(onClick = onOpenCurrentGroupActions) {
                Icon(
                    imageVector = DesignIcons.More,
                    contentDescription = tr("group-actions-for", mapOf("name" to openName)),
                )
            }
        }
    }
}

@Composable
private fun LibraryContent(
    state: LibraryUiState,
    imageLoader: ImageLoader,
    gutter: Dp,
    wide: Boolean,
    collectionPreviews: CollectionPreviews,
    showSeriesBadges: Boolean,
    showFormatBadges: Boolean,
    savedPosition: (String) -> LibraryPosition,
    onPositionChange: (String, LibraryPosition) -> Unit,
    onOpenGroup: (LibraryGroup) -> Unit,
    onOpenBook: (BookItem) -> Unit,
    onBookActions: (BookItem) -> Unit,
    onGroupActions: (LibraryGroup) -> Unit,
    onToggleSelectBook: (String) -> Unit,
    onToggleSelectGroup: (String) -> Unit,
    onImport: () -> Unit,
) {
    val books = state.books
    when {
        books == null -> Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator()
        }
        books.isEmpty() && (state.searchActive || state.groups.isEmpty()) -> EmptyLibrary(
            state = state,
            onImport = onImport,
        )
        else -> {
            val reducedMotion = LocalReducedMotion.current
            val motionMs = libraryMotionMillis(reducedMotion)
            val animateMotion = motionMs > 0
            Crossfade(
                targetState = state.viewMode,
                animationSpec = tween(motionMs),
            ) { mode ->
            val viewKey = state.viewKey(mode)
            key(viewKey) {
                val initial = savedPosition(viewKey)
                val groups = if (state.searchActive) emptyList() else state.groups
                val grid = mode == LibraryViewMode.Grid
                val columns = if (wide) 12 else 6
                if (grid) {
                    val maxIndex = (groups.size + books.size + if (groups.isNotEmpty() && books.isNotEmpty()) 1 else 0)
                        .coerceAtLeast(1) - 1
                    val gridState = rememberLazyGridState(
                        initialFirstVisibleItemIndex = initial.index.coerceAtMost(maxIndex),
                        initialFirstVisibleItemScrollOffset = initial.offset,
                    )
                    LaunchedEffect(gridState, viewKey) {
                        snapshotFlow {
                            LibraryPosition(gridState.firstVisibleItemIndex, gridState.firstVisibleItemScrollOffset)
                        }.distinctUntilChanged().collect { onPositionChange(viewKey, it) }
                    }
                    ResetScrollAfterSort(state) {
                        if (animateMotion) gridState.animateScrollToItem(0) else gridState.scrollToItem(0)
                    }
                LazyVerticalGrid(
                    columns = GridCells.Fixed(columns),
                    state = gridState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = gutter, end = gutter, top = 4.dp, bottom = 22.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    gridItems(groups, key = { "group:${it.key}" }, span = { GridItemSpan(columns / 2) }) { group ->
                        GroupGridItem(
                            group = group,
                            browse = state.browse,
                            imageLoader = imageLoader,
                            previews = collectionPreviews,
                            selectionActive = state.selectionActive,
                            selected = group.key in state.selectedGroupKeys,
                            onClick = {
                                if (state.selectionActive) {
                                    onToggleSelectGroup(group.key)
                                } else {
                                    onOpenGroup(group)
                                }
                            },
                            onLongClick = { onGroupActions(group) },
                            modifier = if (animateMotion) Modifier.animateItem(placementSpec = tween(motionMs)) else Modifier,
                        )
                    }
                    if (groups.isNotEmpty() && books.isNotEmpty()) {
                        item(key = "divider", span = { GridItemSpan(columns) }) {
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant,
                                modifier = Modifier.padding(vertical = 2.dp),
                            )
                        }
                    }
                    val bookSpan = if (wide) columns / 4 else columns / 3
                    gridItems(books, key = { "book:${it.id}" }, span = { GridItemSpan(bookSpan) }) { book ->
                        BookGridItem(
                            book = book,
                            imageLoader = imageLoader,
                            showSeriesBadges = showSeriesBadges,
                            showFormatBadges = showFormatBadges,
                            originLabel = if (state.browse == LibraryBrowse.Folders) {
                                tr(if (book.linked) "file-origin-original-short" else "file-origin-copy-short")
                            } else {
                                null
                            },
                            selectionActive = state.selectionActive,
                            selected = book.id in state.selectedBookIds,
                            onClick = {
                                if (state.selectionActive) {
                                    onToggleSelectBook(book.id)
                                } else {
                                    onOpenBook(book)
                                }
                            },
                            onLongClick = { onBookActions(book) },
                            modifier = if (animateMotion) Modifier.animateItem(placementSpec = tween(motionMs)) else Modifier,
                        )
                    }
                }
            } else {
                val maxIndex = (groups.size + books.size + if (groups.isNotEmpty() && books.isNotEmpty()) 1 else 0)
                    .coerceAtLeast(1) - 1
                val listState = rememberLazyListState(
                    initialFirstVisibleItemIndex = initial.index.coerceAtMost(maxIndex),
                    initialFirstVisibleItemScrollOffset = initial.offset,
                )
                LaunchedEffect(listState, viewKey) {
                    snapshotFlow {
                        LibraryPosition(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
                    }.distinctUntilChanged().collect { onPositionChange(viewKey, it) }
                }
                ResetScrollAfterSort(state) {
                    if (animateMotion) listState.animateScrollToItem(0) else listState.scrollToItem(0)
                }
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = gutter, end = gutter, top = 4.dp, bottom = 22.dp),
                ) {
                    listItems(groups, key = { "group:${it.key}" }) { group ->
                        GroupRow(
                            group = group,
                            browse = state.browse,
                            imageLoader = imageLoader,
                            previews = collectionPreviews,
                            selectionActive = state.selectionActive,
                            selected = group.key in state.selectedGroupKeys,
                            onClick = {
                                if (state.selectionActive) {
                                    onToggleSelectGroup(group.key)
                                } else {
                                    onOpenGroup(group)
                                }
                            },
                            onLongClick = { onGroupActions(group) },
                            modifier = if (animateMotion) Modifier.animateItem(placementSpec = tween(motionMs)) else Modifier,
                        )
                    }
                    if (groups.isNotEmpty() && books.isNotEmpty()) {
                        item(key = "divider") {
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant,
                                modifier = Modifier.padding(vertical = 6.dp),
                            )
                        }
                    }
                    listItems(books, key = { "book:${it.id}" }) { book ->
                        BookRow(
                            book = book,
                            imageLoader = imageLoader,
                            showFormatBadges = showFormatBadges,
                            originLabel = if (state.browse == LibraryBrowse.Folders) {
                                tr(if (book.linked) "file-origin-original-short" else "file-origin-copy-short")
                            } else {
                                null
                            },
                            selectionActive = state.selectionActive,
                            selected = book.id in state.selectedBookIds,
                            onClick = {
                                if (state.selectionActive) {
                                    onToggleSelectBook(book.id)
                                } else {
                                    onOpenBook(book)
                                }
                            },
                            onLongClick = { onBookActions(book) },
                            onMoreClick = { onBookActions(book) },
                            modifier = if (animateMotion) Modifier.animateItem(placementSpec = tween(motionMs)) else Modifier,
                        )
                    }
                }
                }
            }
            }
        }
    }
}

@Composable
private fun ResetScrollAfterSort(state: LibraryUiState, scrollToTop: suspend () -> Unit) {
    val latestScrollToTop by rememberUpdatedState(scrollToTop)
    val sortRevision = state.sortRevisionFor(state.browse)
    var seenSortRevision by remember { mutableStateOf(sortRevision) }
    var seenListing by remember { mutableStateOf(state.listingRevision) }
    var pending by remember { mutableStateOf(false) }
    LaunchedEffect(sortRevision, state.listingRevision) {
        if (sortRevision != seenSortRevision) {
            seenSortRevision = sortRevision
            pending = true
        }
        if (state.listingRevision != seenListing) {
            seenListing = state.listingRevision
            if (pending) {
                pending = false
                latestScrollToTop()
            }
        }
    }
}

@Composable
private fun EmptyLibrary(state: LibraryUiState, onImport: () -> Unit) {
    val title: String
    val body: String?
    val showImport: Boolean
    when {
        state.searchActive && state.query.isNotBlank() -> {
            title = tr("library-no-results")
            body = null
            showImport = false
        }
        state.browse == LibraryBrowse.Folders && state.path.isNotEmpty() -> {
            title = tr("library-empty-folder")
            body = null
            showImport = true
        }
        state.browse == LibraryBrowse.Genres && state.path.isEmpty() -> {
            title = tr("library-empty-genres-title")
            body = tr("library-empty-genres-body")
            showImport = true
        }
        state.browse == LibraryBrowse.Collections && state.path.isEmpty() -> {
            title = tr("library-empty-collections-title")
            body = tr("library-empty-collections-body")
            showImport = false
        }
        state.searchActive -> {
            title = tr("library-empty")
            body = null
            showImport = false
        }
        state.path.isNotEmpty() -> {
            title = tr("library-empty-group")
            body = null
            showImport = true
        }
        state.browse == LibraryBrowse.AllBooks -> {
            title = tr("library-empty")
            body = null
            showImport = true
        }
        state.browse == LibraryBrowse.Authors -> {
            title = tr("library-empty-authors")
            body = null
            showImport = false
        }
        state.browse == LibraryBrowse.Series -> {
            title = tr("library-empty-series")
            body = null
            showImport = false
        }
        else -> {
            title = tr("library-empty-group")
            body = null
            showImport = false
        }
    }
    Box(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = if (state.browse == LibraryBrowse.Folders) DesignIcons.Folder else UiIcons.Library,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(40.dp),
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (body != null) {
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (showImport) {
                Button(onClick = onImport) {
                    Icon(UiIcons.Add, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(tr("import-books"))
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GroupGridItem(
    group: LibraryGroup,
    browse: LibraryBrowse,
    imageLoader: ImageLoader,
    previews: CollectionPreviews,
    selectionActive: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val name = groupDisplayName(group, browse)
    Column(
        modifier = modifier.fillMaxWidth()
            .then(
                if (selectionActive) {
                    Modifier.semantics { this.selected = selected }
                        .clickable(role = Role.Checkbox, onClick = onClick)
                } else {
                    Modifier.combinedClickable(
                        role = Role.Button,
                        onClick = onClick,
                        onLongClick = onLongClick,
                        onLongClickLabel = tr("group-actions-for", mapOf("name" to name)),
                    )
                },
            ),
    ) {
        Box(modifier = Modifier.fillMaxWidth().aspectRatio(1.2f)) {
            GroupCoverArt(
                covers = group.covers,
                browse = browse,
                imageLoader = imageLoader,
                previews = previews,
            )
            if (selectionActive) {
                Box(modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)) {
                    SelectionTick(selected = selected)
                }
            }
        }
        Spacer(Modifier.height(9.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f).padding(start = 4.dp)) {
                Text(
                    text = name,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = groupCountText(group, browse),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (!selectionActive) {
                IconButton(onClick = onLongClick, modifier = Modifier.size(Layout.touchTarget)) {
                    Icon(
                        DesignIcons.More,
                        contentDescription = tr("group-actions-for", mapOf("name" to name)),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GroupRow(
    group: LibraryGroup,
    browse: LibraryBrowse,
    imageLoader: ImageLoader,
    previews: CollectionPreviews,
    selectionActive: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val name = groupDisplayName(group, browse)
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth()
                .then(
                    if (selectionActive) {
                        Modifier.semantics { this.selected = selected }
                            .clickable(role = Role.Checkbox, onClick = onClick)
                    } else {
                        Modifier.combinedClickable(
                            role = Role.Button,
                            onClick = onClick,
                            onLongClick = onLongClick,
                            onLongClickLabel = tr("group-actions-for", mapOf("name" to name)),
                        )
                    },
                )
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(modifier = Modifier.width(84.dp).aspectRatio(1.2f)) {
                GroupCoverArt(
                    covers = group.covers,
                    browse = browse,
                    imageLoader = imageLoader,
                    previews = previews,
                )
                if (selectionActive) {
                    Box(modifier = Modifier.align(Alignment.TopEnd).padding(4.dp)) {
                        SelectionTick(selected = selected)
                    }
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = name,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = groupCountText(group, browse),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (!selectionActive) {
                IconButton(onClick = onLongClick) {
                    Icon(
                        DesignIcons.More,
                        contentDescription = tr("group-actions-for", mapOf("name" to name)),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
    }
}

@Composable
private fun SelectionTick(selected: Boolean) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.size(24.dp),
        shape = CircleShape,
        color = if (selected) colors.primary else colors.surface.copy(alpha = 0.9f),
        border = if (selected) null else BorderStroke(1.5.dp, colors.outline),
    ) {
        if (selected) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = DesignIcons.Check,
                    contentDescription = null,
                    tint = colors.onPrimary,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}

@Composable
private fun GroupCoverArt(
    covers: List<LibraryGroupCover>,
    browse: LibraryBrowse,
    imageLoader: ImageLoader,
    previews: CollectionPreviews,
) {
    val shape = RoundedCornerShape(16.dp)
    val colors = MaterialTheme.colorScheme
    val brush = Brush.linearGradient(listOf(colors.primaryContainer, colors.surfaceVariant))
    Box(
        modifier = Modifier.fillMaxSize().clip(shape).background(brush),
        contentAlignment = Alignment.Center,
    ) {
        if (covers.isEmpty()) {
            Icon(
                imageVector = if (browse == LibraryBrowse.Folders) DesignIcons.Folder else UiIcons.Library,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(36.dp),
            )
        } else if (previews == CollectionPreviews.Stacks) {
            CoverStack(covers.take(3), imageLoader)
        } else {
            CoverMosaic(covers.take(4), imageLoader)
        }
    }
}

@Composable
private fun CoverMosaic(covers: List<LibraryGroupCover>, imageLoader: ImageLoader) {
    val gap = 4.dp
    val padding = 7.dp
    BoxWithConstraints(modifier = Modifier.fillMaxSize().padding(padding)) {
        when (covers.size) {
            1 -> Box(modifier = Modifier.align(Alignment.Center).fillMaxHeight().width(maxWidth * 0.54f)) {
                GroupCoverTile(covers[0], imageLoader)
            }
            2 -> Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(gap),
            ) {
                covers.forEach { cover -> Box(modifier = Modifier.weight(1f).fillMaxHeight()) { GroupCoverTile(cover, imageLoader) } }
            }
            3 -> Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(gap),
            ) {
                Box(modifier = Modifier.weight(0.56f).fillMaxHeight()) { GroupCoverTile(covers[0], imageLoader) }
                Column(
                    modifier = Modifier.weight(0.41f).fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(gap),
                ) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) { GroupCoverTile(covers[1], imageLoader) }
                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) { GroupCoverTile(covers[2], imageLoader) }
                }
            }
            else -> Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(gap),
            ) {
                for (row in 0 until 2) {
                    Row(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(gap),
                    ) {
                        for (column in 0 until 2) {
                            Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                                GroupCoverTile(covers[row * 2 + column], imageLoader)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GroupCoverTile(cover: LibraryGroupCover, imageLoader: ImageLoader) {
    BookCover(
        coverKey = cover.coverKey,
        title = cover.title,
        imageLoader = imageLoader,
        modifier = Modifier.fillMaxSize(),
        small = true,
        elevation = 1.dp,
    )
}

@Composable
private fun CoverStack(covers: List<LibraryGroupCover>, imageLoader: ImageLoader) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize().padding(10.dp)) {
        val containerWidth = constraints.maxWidth.toFloat()
        val jackets = covers.reversed()
        jackets.forEachIndexed { index, cover ->
            val front = index == jackets.lastIndex
            val fraction = if (front) 0.71f else 0.64f
            val center = when {
                front -> 0.5f
                jackets.size == 2 -> 0.39f
                index == 0 -> 0.30f
                else -> 0.70f
            }
            val rotation = when {
                front -> 0f
                jackets.size == 2 -> -5f
                index == 0 -> -11f
                else -> 11f
            }
            BookCover(
                coverKey = cover.coverKey,
                title = cover.title,
                imageLoader = imageLoader,
                modifier = Modifier.align(Alignment.Center)
                    .height(maxHeight * fraction)
                    .aspectRatio(2f / 3f)
                    .graphicsLayer {
                        rotationZ = rotation
                        translationX = (center - 0.5f) * containerWidth
                    },
                small = true,
                elevation = 2.dp,
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BookGridItem(
    book: BookItem,
    imageLoader: ImageLoader,
    showSeriesBadges: Boolean,
    showFormatBadges: Boolean,
    originLabel: String?,
    selectionActive: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val seriesBadge = bookSeriesBadge(book, showSeriesBadges)
    val formatBadge = bookFormatBadge(book, showFormatBadges)
    Column(
        modifier = modifier.then(
            if (selectionActive) {
                Modifier.semantics { this.selected = selected }
                    .clickable(role = Role.Checkbox, onClick = onClick)
            } else {
                Modifier.combinedClickable(
                    onClick = onClick,
                    onLongClick = onLongClick,
                    onLongClickLabel = tr("book-actions-for", mapOf("title" to book.title)),
                )
            },
        ),
    ) {
        Box(modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f)) {
            BookCover(
                coverKey = book.coverKey,
                title = book.title,
                imageLoader = imageLoader,
                modifier = Modifier.fillMaxSize(),
            )
            if (selectionActive) {
                Box(modifier = Modifier.align(Alignment.TopEnd).padding(6.dp)) {
                    SelectionTick(selected = selected)
                }
            } else if (seriesBadge != null) {
                Box(modifier = Modifier.align(Alignment.TopEnd).padding(3.dp)) {
                    CoverBadge(
                        text = seriesBadge,
                        description = tr(
                            "library-series-badge",
                            mapOf("number" to seriesBadge, "series" to book.series),
                        ),
                    )
                }
            }
            if (formatBadge != null) {
                Box(modifier = Modifier.align(Alignment.BottomStart).padding(start = 7.dp, bottom = 6.dp)) {
                    CoverBadge(text = formatBadge)
                }
            }
            if (!selectionActive) {
                val actionsLabel = tr("book-actions-for", mapOf("title" to book.title))
                Box(
                    modifier = Modifier.align(Alignment.BottomEnd)
                        .size(Layout.touchTarget)
                        .clickable(
                            role = Role.Button,
                            onClickLabel = actionsLabel,
                            onClick = onLongClick,
                        ),
                    contentAlignment = Alignment.BottomEnd,
                ) {
                    Surface(
                        modifier = Modifier.padding(4.dp).size(28.dp),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = DesignIcons.More,
                                contentDescription = actionsLabel,
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        }
        Text(
            text = book.title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 9.dp),
        )
        if (book.authors.isNotBlank()) {
            Text(
                text = book.authors,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        BookStatusLine(book, originLabel)
    }
}

@Composable
private fun CoverBadge(text: String, description: String? = null) {
    Box(
        modifier = Modifier
            .heightIn(min = 20.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(Color(0x121522).copy(alpha = 0.72f))
            .then(
                if (description != null) {
                    Modifier.semantics { contentDescription = description }
                } else {
                    Modifier
                },
            )
            .padding(horizontal = 6.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = Color.White,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 11.sp,
                lineHeight = 11.sp,
                fontWeight = FontWeight.Bold,
            ),
            maxLines = 1,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun BookRow(
    book: BookItem,
    imageLoader: ImageLoader,
    showFormatBadges: Boolean,
    originLabel: String? = null,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    selectionActive: Boolean = false,
    selected: Boolean = false,
    onMoreClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val formatBadge = bookFormatBadge(book, showFormatBadges)
    val authorLine = listOfNotNull(
        book.authors.takeIf { it.isNotBlank() },
        formatBadge,
    ).joinToString(" · ")
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth()
                .then(
                    if (selectionActive) {
                        Modifier.semantics { this.selected = selected }
                            .clickable(role = Role.Checkbox, onClick = onClick)
                    } else {
                        Modifier.combinedClickable(
                            onClick = onClick,
                            onLongClick = onLongClick,
                            onLongClickLabel = tr("book-actions-for", mapOf("title" to book.title)),
                        )
                    },
                )
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BookCover(
                coverKey = book.coverKey,
                title = book.title,
                imageLoader = imageLoader,
                modifier = Modifier.width(54.dp).aspectRatio(2f / 3f),
                small = true,
            )
            Spacer(Modifier.width(15.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (authorLine.isNotEmpty()) {
                    Text(
                        text = authorLine,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                if (book.series.isNotBlank()) {
                    val seriesLine = if (book.seriesNumber.isNotBlank()) {
                        tr("book-series-number", mapOf("series" to book.series, "number" to book.seriesNumber))
                    } else {
                        book.series
                    }
                    Text(
                        text = seriesLine,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                BookStatusLine(book, originLabel)
            }
            if (selectionActive) {
                Spacer(Modifier.width(8.dp))
                SelectionTick(selected = selected)
            } else if (onMoreClick != null) {
                IconButton(onClick = onMoreClick) {
                    Icon(
                        imageVector = DesignIcons.More,
                        contentDescription = tr("book-actions-for", mapOf("title" to book.title)),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
    }
}

@Composable
private fun BookStatusLine(book: BookItem, originLabel: String? = null) {
    val status = when (book.status) {
        BookStatus.Finished -> tr("book-status-finished")
        BookStatus.DidNotFinish -> tr("book-status-did-not-finish")
        BookStatus.Reading, BookStatus.Unread -> if (book.progress > 0) {
            val percent = ((book.progress + 50) / 100).coerceIn(0, 100)
            tr("library-progress-read", mapOf("percent" to percent.toString()))
        } else {
            null
        }
    }
    val text = listOfNotNull(status, originLabel).joinToString(" · ")
    if (text.isEmpty()) return
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(top = 2.dp),
    )
}

internal fun bookSeriesBadge(book: BookItem, enabled: Boolean): String? =
    if (!enabled) null else book.seriesNumber.takeIf { it.isNotBlank() && book.series.isNotBlank() }

internal fun bookFormatBadge(book: BookItem, enabled: Boolean): String? =
    if (!enabled) {
        null
    } else {
        book.format.takeIf { it.isNotBlank() && !it.equals("EPUB", ignoreCase = true) }
    }

@Composable
private fun groupDisplayName(group: LibraryGroup, browse: LibraryBrowse): String =
    displayGroupName(group.name, group.key, browse)

@Composable
private fun segmentName(segment: LibrarySegment, browse: LibraryBrowse): String =
    displayGroupName(segment.name, segment.key, browse)

@Composable
private fun displayGroupName(name: String, key: String, browse: LibraryBrowse): String {
    if (name.isNotEmpty()) return name
    return when (browse) {
        LibraryBrowse.Authors -> tr("library-unknown-author")
        LibraryBrowse.Series -> tr("library-standalones")
        LibraryBrowse.Status -> when (key) {
            "reading" -> tr("book-status-reading")
            "unread" -> tr("book-status-unread")
            "finished" -> tr("book-status-finished")
            "did-not-finish" -> tr("book-status-did-not-finish")
            else -> key
        }
        else -> key
    }
}

@Composable
private fun groupCountText(group: LibraryGroup, browse: LibraryBrowse): String {
    val count = if (group.bookCount <= 0) tr("library-group-empty") else tr("library-book-count", group.bookCount.toLong())
    if (browse != LibraryBrowse.Folders) return count
    val origin = tr(if (group.linked) "file-origin-original-short" else "file-origin-copy-short")
    return "$count · $origin"
}

private fun sortLabelId(sort: LibrarySort): String = when (sort) {
    LibrarySort.Title -> "sort-title"
    LibrarySort.Author -> "sort-author"
    LibrarySort.Series -> "sort-series"
    LibrarySort.RecentlyRead -> "sort-recently-read"
    LibrarySort.RecentlyAdded -> "sort-recently-added"
}

private fun groupSortLabelId(sort: LibraryGroupSort): String = when (sort) {
    LibraryGroupSort.Name -> "sort-name"
    LibraryGroupSort.RecentlyRead -> "sort-recently-read"
    LibraryGroupSort.RecentlyAdded -> "sort-recently-added"
    LibraryGroupSort.MostBooks -> "sort-most-books"
}

private fun browseLabelId(browse: LibraryBrowse): String = when (browse) {
    LibraryBrowse.AllBooks -> "browse-all-books"
    LibraryBrowse.Folders -> "browse-folders"
    LibraryBrowse.Authors -> "browse-authors"
    LibraryBrowse.Series -> "browse-series"
    LibraryBrowse.Genres -> "browse-genres"
    LibraryBrowse.Status -> "browse-status"
    LibraryBrowse.Collections -> "browse-collections"
}

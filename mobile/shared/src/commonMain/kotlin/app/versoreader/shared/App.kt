package app.versoreader.shared

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import app.versoreader.shared.core.BatteryMonitor
import app.versoreader.shared.core.BookItem
import app.versoreader.shared.core.LibraryBrowse
import app.versoreader.shared.core.LibraryGroup
import app.versoreader.shared.core.LibrarySort
import app.versoreader.shared.core.Sharing
import app.versoreader.shared.core.VersoCore
import app.versoreader.shared.dictionaries.DictionariesActions
import app.versoreader.shared.dictionaries.DictionariesScreen
import app.versoreader.shared.dictionaries.DictionariesViewModel
import app.versoreader.shared.home.HomeScreen
import app.versoreader.shared.home.HomeUiState
import app.versoreader.shared.home.HomeViewModel
import app.versoreader.shared.imports.ImportDialogs
import app.versoreader.shared.imports.ImportViewModel
import app.versoreader.shared.imports.Importer
import app.versoreader.shared.i18n.LocalStrings
import app.versoreader.shared.i18n.tr
import app.versoreader.shared.library.BookDetailsScreen
import app.versoreader.shared.library.LibraryScreen
import app.versoreader.shared.library.LibraryUiState
import app.versoreader.shared.library.LibraryViewModel
import app.versoreader.shared.reader.LinkOpener
import app.versoreader.shared.reader.PageDecoder
import app.versoreader.shared.reader.ReaderActions
import app.versoreader.shared.reader.ReaderDisplay
import app.versoreader.shared.reader.ReaderScreen
import app.versoreader.shared.reader.ReaderViewModel
import app.versoreader.shared.reader.readerFailureSpec
import app.versoreader.shared.stats.StatsActions
import app.versoreader.shared.stats.StatsScreen
import app.versoreader.shared.stats.StatsViewModel
import app.versoreader.shared.ui.VersoIcons
import coil3.ImageLoader

/** Whether system or debug reduced-motion mode is active. */
val LocalReducedMotion = staticCompositionLocalOf { false }

/** The app's root screen: strings, error state and the navigation shell. */
@Composable
fun App(
    core: VersoCore,
    importer: Importer,
    sharing: Sharing,
    imageLoader: ImageLoader,
    pageDecoder: PageDecoder,
    linkOpener: LinkOpener,
    readerDisplay: ReaderDisplay,
    battery: BatteryMonitor,
    darkTheme: Boolean = isSystemInDarkTheme(),
    reducedMotion: Boolean = false,
) {
    val strings = core.strings.collectAsState().value
    val openError = core.openError.collectAsState().value
    val viewport = readerDisplay.viewport()
    val colorScheme = if (darkTheme) darkColorScheme() else lightColorScheme()
    MaterialTheme(colorScheme = colorScheme) {
        Surface(modifier = Modifier.fillMaxSize()) {
            if (strings != null) {
                CompositionLocalProvider(
                    LocalStrings provides strings,
                    LocalReducedMotion provides reducedMotion,
                ) {
                    if (openError != null) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(text = tr("open-failed"))
                        }
                    } else {
                        val coreKey = core.hashCode()
                        val homeViewModel: HomeViewModel = viewModel(
                            key = "home:$coreKey",
                            factory = viewModelFactory { initializer { HomeViewModel(core) } },
                        )
                        val libraryViewModel: LibraryViewModel = viewModel(
                            key = "library:$coreKey",
                            factory = viewModelFactory { initializer { LibraryViewModel(core) } },
                        )
                        val importViewModel: ImportViewModel = viewModel(
                            key = "import:$coreKey",
                            factory = viewModelFactory { initializer { ImportViewModel(core, importer) } },
                        )
                        val readerViewModel: ReaderViewModel = viewModel(
                            key = "reader:$coreKey",
                            factory = viewModelFactory {
                                initializer { ReaderViewModel(core, pageDecoder, sharing, linkOpener) }
                            },
                        )
                        val dictionariesViewModel: DictionariesViewModel = viewModel(
                            key = "dictionaries:$coreKey",
                            factory = viewModelFactory { initializer { DictionariesViewModel(core, battery) } },
                        )
                        val statsViewModel: StatsViewModel = viewModel(
                            key = "stats:$coreKey",
                            factory = viewModelFactory { initializer { StatsViewModel(core) } },
                        )
                        val homeState by homeViewModel.state.collectAsState()
                        val statsState by statsViewModel.state.collectAsState()
                        val dictionariesState by dictionariesViewModel.state.collectAsState()
                        val libraryState by libraryViewModel.state.collectAsState()
                        val importState by importViewModel.state.collectAsState()
                        val readerState by readerViewModel.state.collectAsState()
                        val annotationState by readerViewModel.annotations.collectAsState()
                        val readerActions = remember(readerViewModel, dictionariesViewModel) {
                            ReaderActions(
                                onTap = readerViewModel::onTap,
                                onTurn = readerViewModel::turn,
                                onSlideFrame = readerViewModel::onSlideFrame,
                                onSlideFinished = readerViewModel::onSlideFinished,
                                onBack = readerViewModel::leave,
                                onSystemBack = readerViewModel::onSystemBack,
                                onGoBack = readerViewModel::goBack,
                                onProgress = readerViewModel::goToProgress,
                                onNoticeShown = readerViewModel::noticeShown,
                                onContents = readerViewModel::openContents,
                                onGoTo = readerViewModel::openGoTo,
                                onSettings = readerViewModel::openSettingsSheet,
                                onSearch = readerViewModel::openSearch,
                                onSearchClose = readerViewModel::closeSearch,
                                onSearchSubmit = readerViewModel::submitSearch,
                                onSearchResult = readerViewModel::openSearchResult,
                                onSearchPrevious = readerViewModel::previousSearchHit,
                                onSearchNext = readerViewModel::nextSearchHit,
                                onBookmark = readerViewModel::toggleBookmark,
                                onBookmarkConfirm = readerViewModel::confirmBookmarkRemoval,
                                onBookmarkConfirmDismiss = readerViewModel::dismissBookmarkConfirm,
                                onDismissSheet = readerViewModel::dismissSheet,
                                onContentsEntry = readerViewModel::selectContentsEntry,
                                onAnnotationsExport = readerViewModel::exportAnnotations,
                                onAnnotationSelect = readerViewModel::selectAnnotation,
                                onAnnotationEditNote = readerViewModel::editAnnotationNote,
                                onAnnotationShare = readerViewModel::shareAnnotation,
                                onAnnotationDelete = readerViewModel::deleteAnnotation,
                                onGoToPage = { readerViewModel.goToPage(it) },
                                onGoToPercent = { readerViewModel.goToPercent(it) },
                                onThemeChange = readerViewModel::setTheme,
                                onFontChange = readerViewModel::setFont,
                                onFontSizeChange = readerViewModel::setFontSize,
                                onMarginsChange = readerViewModel::setMargins,
                                onLineSpacingChange = readerViewModel::setLineSpacing,
                                onSelectionStart = readerViewModel::startSelection,
                                onSelectionDrag = readerViewModel::dragSelection,
                                onSelectionEnd = readerViewModel::endSelectionTouch,
                                onHandleDragStart = readerViewModel::beginHandleDrag,
                                onSelectionDismiss = readerViewModel::dismissSelection,
                                onSelectionHighlight = readerViewModel::highlightSelection,
                                onSelectionNote = readerViewModel::openSelectionNote,
                                onSelectionCopy = readerViewModel::copySelection,
                                onSelectionShare = readerViewModel::shareSelection,
                                onSelectionLookup = readerViewModel::lookupSelection,
                                onHighlightMenuDismiss = readerViewModel::dismissHighlightMenu,
                                onHighlightStyle = readerViewModel::changeHighlightStyle,
                                onHighlightColor = readerViewModel::changeHighlightColor,
                                onHighlightNote = readerViewModel::openHighlightNote,
                                onHighlightCopy = readerViewModel::copyHighlight,
                                onHighlightShare = readerViewModel::shareHighlight,
                                onHighlightDelete = readerViewModel::deleteHighlight,
                                onNoteChange = readerViewModel::updateNoteDraft,
                                onNoteSave = readerViewModel::saveNote,
                                onNoteCancel = readerViewModel::cancelNote,
                                onLookupDictionary = readerViewModel::showLookupDictionary,
                                onLookupText = readerViewModel::lookupText,
                                onLookupDismiss = readerViewModel::dismissLookup,
                                onLookupHighlight = readerViewModel::highlightLookup,
                                onLookupNote = readerViewModel::noteLookup,
                                onOpenDictionaries = {
                                    readerViewModel.setAppScreenCovered(true)
                                    readerViewModel.dismissLookup()
                                    dictionariesViewModel.open()
                                },
                                onFootnoteDismiss = readerViewModel::dismissFootnote,
                                onFootnoteGoTo = readerViewModel::goToFootnote,
                                onExternalLinkOpen = readerViewModel::openExternalLink,
                                onExternalLinkDismiss = readerViewModel::dismissExternalLink,
                                onViewerClose = readerViewModel::closeViewer,
                                onViewerImageDisposed = readerViewModel::onViewerImageDisposed,
                            )
                        }
                        val openBook: (BookItem) -> Unit = { book ->
                            readerViewModel.open(book.id, viewport.screen)
                        }
                        LaunchedEffect(dictionariesState.visible) {
                            readerViewModel.setAppScreenCovered(dictionariesState.visible)
                        }
                        readerDisplay.immersive(
                            readerState.visible && !readerState.barsVisible && !dictionariesState.visible,
                        )
                        LaunchedEffect(readerState.visible, viewport.screen) {
                            if (readerState.visible) readerViewModel.resize(viewport.screen)
                        }
                        LaunchedEffect(importState.openBook?.id) {
                            val book = importState.openBook ?: return@LaunchedEffect
                            readerViewModel.open(book.id, viewport.screen)
                            importViewModel.openBookHandled()
                        }
                        Box(modifier = Modifier.fillMaxSize()) {
                            VersoNavHost(
                                homeState = homeState,
                                libraryState = libraryState,
                                imageLoader = imageLoader,
                                onToggleViewMode = libraryViewModel::toggleViewMode,
                                onSortChange = libraryViewModel::setSort,
                                onBrowseChange = libraryViewModel::setBrowse,
                                onOpenGroup = libraryViewModel::openGroup,
                                onCloseGroup = libraryViewModel::closeGroup,
                                onOpenSearch = libraryViewModel::openSearch,
                                onCloseSearch = libraryViewModel::closeSearch,
                                onQueryChange = libraryViewModel::setQuery,
                                onOpenBook = openBook,
                                onShowDetails = libraryViewModel::openBook,
                                onImport = importViewModel::importFromPicker,
                                onDeleteFailureShown = libraryViewModel::deleteFailureShown,
                                onOpenStats = statsViewModel::open,
                                onOpenDictionaries = dictionariesViewModel::open,
                            )
                            if (statsState.visible) {
                                val statsActions = remember(statsViewModel) {
                                    StatsActions(
                                        onBack = statsViewModel::close,
                                        onRetry = statsViewModel::refresh,
                                        onSpan = statsViewModel::setSpan,
                                        onOlder = statsViewModel::older,
                                        onNewer = statsViewModel::newer,
                                        onBookFilter = statsViewModel::setBookFilter,
                                        onBook = statsViewModel::showBook,
                                        onBookDismiss = statsViewModel::dismissBook,
                                        onEditGoal = statsViewModel::editGoal,
                                        onGoalKind = statsViewModel::setGoalKind,
                                        onGoalValue = statsViewModel::setGoalValue,
                                        onGoalSave = statsViewModel::saveGoal,
                                        onGoalDismiss = statsViewModel::dismissGoal,
                                        onGoalSaveFailedShown = statsViewModel::goalSaveFailedShown,
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(MaterialTheme.colorScheme.background),
                                ) {
                                    StatsScreen(state = statsState, actions = statsActions)
                                }
                            }
                            val detailsBook = libraryState.detailsBook
                            if (detailsBook != null) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(MaterialTheme.colorScheme.background)
                                        .pointerInput(detailsBook.id) {
                                            awaitPointerEventScope {
                                                while (true) {
                                                    awaitPointerEvent().changes.forEach { it.consume() }
                                                }
                                            }
                                        },
                                ) {
                                    BookDetailsScreen(
                                        book = detailsBook,
                                        details = libraryState.details,
                                        loading = libraryState.detailsLoading,
                                        imageLoader = imageLoader,
                                        onBack = libraryViewModel::closeDetails,
                                        onRead = {
                                            libraryViewModel.closeDetails()
                                            readerViewModel.open(detailsBook.id, viewport.screen)
                                        },
                                        onDelete = { libraryViewModel.deleteBook(detailsBook.id) },
                                        onMarkFinished = libraryViewModel::markFinished,
                                    )
                                }
                            }
                            if (readerState.visible) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(MaterialTheme.colorScheme.background),
                                ) {
                                    ReaderScreen(
                                        state = readerState,
                                        annotations = annotationState,
                                        viewport = viewport,
                                        actions = readerActions,
                                        display = readerDisplay,
                                    )
                                }
                            }
                            if (dictionariesState.visible) {
                                val dictionariesActions = remember(dictionariesViewModel) {
                                    DictionariesActions(
                                        onBack = dictionariesViewModel::close,
                                        onRefresh = dictionariesViewModel::refresh,
                                        onInstall = dictionariesViewModel::install,
                                        onCancel = dictionariesViewModel::cancel,
                                        onAskRemove = dictionariesViewModel::askRemove,
                                        onConfirmRemove = dictionariesViewModel::confirmRemove,
                                        onDismissRemove = dictionariesViewModel::dismissRemove,
                                        onSetEnabled = dictionariesViewModel::setEnabled,
                                        onNoticeShown = dictionariesViewModel::noticeShown,
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(MaterialTheme.colorScheme.background),
                                ) {
                                    DictionariesScreen(state = dictionariesState, actions = dictionariesActions)
                                }
                            }
                            ImportDialogs(
                                state = importState,
                                onDismissSummary = importViewModel::dismissSummary,
                                onCancelProgress = importViewModel::cancelBatch,
                                onNoticeShown = importViewModel::noticeShown,
                            )
                        }
                        val failure = readerState.failure
                        if (failure != null) {
                            val spec = readerFailureSpec(failure)
                            val message = if (spec.args.isEmpty()) tr(spec.id) else tr(spec.id, spec.args)
                            AlertDialog(
                                onDismissRequest = readerViewModel::dismissFailure,
                                text = { Text(message) },
                                confirmButton = {
                                    TextButton(onClick = readerViewModel::dismissFailure) {
                                        Text(tr("common-done"))
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

private enum class VersoTab(val route: String, val labelId: String, val icon: ImageVector) {
    Home("home", "nav-home", VersoIcons.Home),
    Library("library", "nav-library", VersoIcons.Library),
}

@Composable
private fun VersoNavHost(
    homeState: HomeUiState,
    libraryState: LibraryUiState,
    imageLoader: ImageLoader,
    onToggleViewMode: () -> Unit,
    onSortChange: (LibrarySort) -> Unit,
    onBrowseChange: (LibraryBrowse) -> Unit,
    onOpenGroup: (LibraryGroup) -> Unit,
    onCloseGroup: () -> Unit,
    onOpenSearch: () -> Unit,
    onCloseSearch: () -> Unit,
    onQueryChange: (String) -> Unit,
    onOpenBook: (BookItem) -> Unit,
    onShowDetails: (BookItem) -> Unit,
    onImport: () -> Unit,
    onDeleteFailureShown: () -> Unit,
    onOpenStats: () -> Unit,
    onOpenDictionaries: () -> Unit,
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: VersoTab.Home.route
    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            NavigationBar {
                VersoTab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = currentRoute == tab.route,
                        onClick = {
                            if (currentRoute != tab.route) {
                                navController.navigate(tab.route) {
                                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            }
                        },
                        icon = { Icon(tab.icon, contentDescription = null) },
                        label = { Text(tr(tab.labelId)) },
                    )
                }
            }
        },
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = VersoTab.Home.route,
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            composable(VersoTab.Home.route) {
                HomeScreen(
                    state = homeState,
                    imageLoader = imageLoader,
                    onOpenBook = onOpenBook,
                    onShowDetails = onShowDetails,
                    onOpenStats = onOpenStats,
                    onOpenDictionaries = onOpenDictionaries,
                )
            }
            composable(VersoTab.Library.route) {
                LibraryScreen(
                    state = libraryState,
                    imageLoader = imageLoader,
                    onToggleViewMode = onToggleViewMode,
                    onSortChange = onSortChange,
                    onBrowseChange = onBrowseChange,
                    onOpenGroup = onOpenGroup,
                    onCloseGroup = onCloseGroup,
                    onOpenSearch = onOpenSearch,
                    onCloseSearch = onCloseSearch,
                    onQueryChange = onQueryChange,
                    onOpenBook = onOpenBook,
                    onShowDetails = onShowDetails,
                    onImport = onImport,
                    onDeleteFailureShown = onDeleteFailureShown,
                )
            }
        }
    }
}

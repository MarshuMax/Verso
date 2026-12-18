package app.versoreader.shared.reader

import app.versoreader.shared.core.AnnotationItem
import app.versoreader.shared.core.AnnotationKind
import app.versoreader.shared.core.AnnotationsSnapshot
import app.versoreader.shared.core.HighlightColor
import app.versoreader.shared.core.HighlightStyle
import app.versoreader.shared.core.ReaderEvent
import app.versoreader.shared.core.ReaderSelection
import app.versoreader.shared.core.ReaderSession
import app.versoreader.shared.core.SelectionHandle
import app.versoreader.shared.core.Sharing
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What a note editor saves: a new highlight from a selection, or an existing highlight's note. */
sealed interface ReaderNoteTarget {
    /** The selection is copied so a relayout can clear it while the note stays. */
    data class NewHighlight(
        val startPosition: String,
        val endPosition: String,
        val quotation: String,
        val startPage: Int,
    ) : ReaderNoteTarget

    data class Existing(val id: String, val quotation: String) : ReaderNoteTarget
}

data class ReaderNoteEditor(val target: ReaderNoteTarget, val text: String)

/** A highlight's menu, anchored at the page pixel where it was tapped. */
data class ReaderHighlightMenu(
    val id: String,
    val startPosition: String,
    val endPosition: String,
    val anchorX: Int,
    val anchorY: Int,
)

/** Selection, annotations and the menus over the reader page. */
data class ReaderAnnotationUi(
    val selection: ReaderSelection? = null,
    val annotations: AnnotationsSnapshot? = null,
    val selectionMenu: Boolean = false,
    val highlightMenu: ReaderHighlightMenu? = null,
    val noteEditor: ReaderNoteEditor? = null,
)

/**
 * Selection touches, menus and note editing over one [ReaderSession]. The
 * view model forwards session events here; nothing touches engine or disk
 * directly. The selection's rectangles and handle geometry come from Rust,
 * and the session clears it on turns and relayouts.
 */
internal class ReaderAnnotationsController(
    private val sharing: Sharing,
    private val scope: CoroutineScope,
    private val onNoteEditorCovered: (Boolean) -> Unit,
) {
    private val _ui = MutableStateFlow(ReaderAnnotationUi())
    val ui: StateFlow<ReaderAnnotationUi> = _ui.asStateFlow()

    private var session: ReaderSession? = null
    private var touchActive = false
    private var showMenuOnRelease = false

    fun bind(session: ReaderSession) {
        this.session = session
        touchActive = false
        showMenuOnRelease = false
        _ui.value = ReaderAnnotationUi()
    }

    fun unbind() {
        val editorOpen = _ui.value.noteEditor != null
        session = null
        touchActive = false
        showMenuOnRelease = false
        _ui.value = ReaderAnnotationUi()
        if (editorOpen) onNoteEditorCovered(false)
    }

    fun onEvent(event: ReaderEvent) {
        when (event) {
            is ReaderEvent.Selection -> onSelection(event.selection)
            is ReaderEvent.Annotations -> onAnnotations(event.annotations)
            else -> {}
        }
    }

    fun onLayoutChanged(generation: Long) {
        val current = _ui.value
        val staleSelection = current.selection != null && current.selection.generation != generation
        if (staleSelection || current.highlightMenu != null) {
            _ui.value = current.copy(
                selection = if (staleSelection) null else current.selection,
                selectionMenu = if (staleSelection) false else current.selectionMenu,
                highlightMenu = null,
            )
        }
    }

    private fun onSelection(selection: ReaderSelection?) {
        val current = _ui.value
        var next = current.copy(selection = selection)
        if (selection == null) {
            next = next.copy(selectionMenu = false)
        } else if (!touchActive && showMenuOnRelease) {
            showMenuOnRelease = false
            next = next.copy(selectionMenu = true)
        }
        _ui.value = next
    }

    private fun onAnnotations(annotations: AnnotationsSnapshot) {
        val current = _ui.value
        val menu = current.highlightMenu
        var nextMenu = menu
        if (menu != null) {
            val item = annotations.items.firstOrNull { it.id == menu.id }
                ?: annotations.items.firstOrNull {
                    it.kind == AnnotationKind.Highlight &&
                        it.startPosition == menu.startPosition &&
                        it.endPosition == menu.endPosition
                }
            nextMenu = item?.let { menu.copy(id = it.id) }
        }
        _ui.value = current.copy(annotations = annotations, highlightMenu = nextMenu)
    }

    /** Starts a long-press selection touch at page pixel (x, y). */
    fun startSelectionTouch(x: Int, y: Int) {
        val active = session ?: return
        touchActive = true
        showMenuOnRelease = false
        _ui.update { it.copy(selectionMenu = false, highlightMenu = null) }
        active.startSelection(x, y)
    }

    /** Starts dragging a handle of the active selection. */
    fun beginHandleDrag(handle: SelectionHandle) {
        val active = session ?: return
        touchActive = true
        showMenuOnRelease = false
        _ui.update { it.copy(selectionMenu = false, highlightMenu = null) }
        active.beginHandleDrag(handle)
    }

    /** Moves the dragged end while a selection touch is active. */
    fun dragSelection(x: Int, y: Int) {
        if (!touchActive) return
        session?.dragSelection(x, y)
    }

    /** Ends the touch holding the selection and shows its menu once released. */
    fun endSelectionTouch() {
        if (!touchActive) return
        touchActive = false
        session?.endHandleDrag()
        val selection = _ui.value.selection
        if (selection != null) {
            showMenuOnRelease = false
            _ui.update { it.copy(selectionMenu = true) }
        } else {
            showMenuOnRelease = true
        }
    }

    /** Hides menus when a sheet opens or the page turns; Rust clears the selection. */
    fun closeMenus() {
        _ui.update { it.copy(selectionMenu = false, highlightMenu = null) }
    }

    fun onTurnStarted() = closeMenus()

    /** Clears the active selection (a tap outside it, Back, or after Copy and Share). */
    fun dismissSelection() {
        val current = _ui.value
        val hadSelection = current.selection != null || current.selectionMenu
        _ui.value = current.copy(selection = null, selectionMenu = false, highlightMenu = null)
        if (hadSelection) session?.clearSelection()
    }

    fun highlightSelection() {
        val active = session ?: return
        val selection = _ui.value.selection ?: return
        if (!selection.canSave) return
        _ui.update { it.copy(selectionMenu = false) }
        active.highlightSelection(HighlightStyle.Highlight, HighlightColor.Yellow, null)
    }

    fun copySelection() {
        val selection = _ui.value.selection ?: return
        sharing.copyText(selection.text)
        dismissSelection()
    }

    fun shareSelection() {
        val selection = _ui.value.selection ?: return
        sharing.shareText(selection.text)
        dismissSelection()
    }

    fun openSelectionNote() {
        val selection = _ui.value.selection ?: return
        val editor = ReaderNoteEditor(
            target = ReaderNoteTarget.NewHighlight(
                startPosition = selection.startPosition,
                endPosition = selection.endPosition,
                quotation = selection.text,
                startPage = selection.startPage,
            ),
            text = "",
        )
        _ui.update { it.copy(noteEditor = editor) }
        onNoteEditorCovered(true)
    }

    fun openHighlightMenu(id: String, anchorX: Int, anchorY: Int) {
        val item = _ui.value.annotations?.items?.firstOrNull {
            it.id == id && it.kind == AnnotationKind.Highlight
        } ?: return
        _ui.value = _ui.value.copy(
            selectionMenu = false,
            highlightMenu = ReaderHighlightMenu(
                id = item.id,
                startPosition = item.startPosition,
                endPosition = item.endPosition,
                anchorX = anchorX,
                anchorY = anchorY,
            ),
        )
    }

    fun closeHighlightMenu() {
        _ui.update { if (it.highlightMenu != null) it.copy(highlightMenu = null) else it }
    }

    fun highlightMenuItem(): AnnotationItem? {
        val menu = _ui.value.highlightMenu ?: return null
        val items = _ui.value.annotations?.items.orEmpty()
        return items.firstOrNull { it.id == menu.id }
            ?: items.firstOrNull {
                it.kind == AnnotationKind.Highlight &&
                    it.startPosition == menu.startPosition &&
                    it.endPosition == menu.endPosition
            }
    }

    fun changeHighlightStyle(style: HighlightStyle) {
        val active = session ?: return
        val item = highlightMenuItem() ?: return
        if (item.style == style) return
        val color = item.color
        scope.launch {
            val newId = active.setHighlightStyle(item.id, style, color)
            if (newId != null) updateMenuId(item.id, newId)
        }
    }

    fun changeHighlightColor(color: HighlightColor) {
        val active = session ?: return
        val item = highlightMenuItem() ?: return
        if (item.color == color) return
        val style = item.style
        scope.launch {
            val newId = active.setHighlightStyle(item.id, style, color)
            if (newId != null) updateMenuId(item.id, newId)
        }
    }

    private fun updateMenuId(oldId: String, newId: String) {
        _ui.update { current ->
            val menu = current.highlightMenu
            if (menu?.id == oldId) current.copy(highlightMenu = menu.copy(id = newId)) else current
        }
    }

    fun copyHighlight() {
        val item = highlightMenuItem() ?: return
        sharing.copyText(item.quotation)
        closeHighlightMenu()
    }

    fun shareHighlight() {
        val item = highlightMenuItem() ?: return
        sharing.shareText(item.quotation)
        closeHighlightMenu()
    }

    fun deleteHighlight() {
        val item = highlightMenuItem() ?: return
        session?.deleteAnnotation(item.id)
        closeHighlightMenu()
    }

    fun openHighlightNote() {
        val item = highlightMenuItem() ?: return
        val editor = ReaderNoteEditor(
            target = ReaderNoteTarget.Existing(id = item.id, quotation = item.quotation),
            text = item.note.orEmpty(),
        )
        _ui.update { it.copy(noteEditor = editor) }
        onNoteEditorCovered(true)
    }

    fun updateNoteDraft(text: String) {
        _ui.update { current ->
            val editor = current.noteEditor ?: return@update current
            current.copy(noteEditor = editor.copy(text = text))
        }
    }

    fun saveNote() {
        val editor = _ui.value.noteEditor ?: return
        closeNoteEditor()
        val note = editor.text.ifEmpty { null }
        val active = session ?: return
        when (val target = editor.target) {
            is ReaderNoteTarget.NewHighlight -> {
                val selection = _ui.value.selection
                if (selection != null &&
                    selection.startPosition == target.startPosition &&
                    selection.endPosition == target.endPosition &&
                    selection.canSave
                ) {
                    _ui.update { it.copy(selectionMenu = false) }
                    active.highlightSelection(HighlightStyle.Highlight, HighlightColor.Yellow, note)
                } else {
                    active.addHighlight(
                        startPosition = target.startPosition,
                        endPosition = target.endPosition,
                        quotation = target.quotation,
                        startPage = target.startPage,
                        style = HighlightStyle.Highlight,
                        color = HighlightColor.Yellow,
                        note = note,
                    )
                }
            }
            is ReaderNoteTarget.Existing -> {
                scope.launch { active.setAnnotationNote(target.id, note) }
            }
        }
    }

    fun cancelNote() {
        if (_ui.value.noteEditor == null) return
        closeNoteEditor()
    }

    private fun closeNoteEditor() {
        _ui.update { it.copy(noteEditor = null) }
        onNoteEditorCovered(false)
    }
}

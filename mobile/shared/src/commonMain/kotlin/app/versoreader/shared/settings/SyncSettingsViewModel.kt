package app.versoreader.shared.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.versoreader.shared.core.ReadestSignIn
import app.versoreader.shared.core.SyncChange
import app.versoreader.shared.core.SyncMatching
import app.versoreader.shared.core.SyncProblem
import app.versoreader.shared.core.SyncServer
import app.versoreader.shared.core.SyncSetup
import app.versoreader.shared.core.VersoCore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** A one-shot message over Settings, shown as a notice and never kept. */
data class SyncNotice(val id: Long, val message: SettingText)

/** The field a problem names, for the focus hint. */
internal fun SyncProblem.field(): SyncField? = when (this) {
    SyncProblem.LoginRejected, SyncProblem.Refused -> SyncField.Password
    SyncProblem.NoLogin -> SyncField.Username
    else -> null
}

/**
 * Owns the Sync and Server pages' live state: the saved setup and status from
 * the core, the fields being typed, the last test and the Readest sign-in.
 *
 * Every change and request runs on [lock] in order, so a login save waits for
 * a server change still on its way. The password itself is never kept here:
 * the Server page's field holds it and passes it to [testConnection].
 */
class SyncSettingsViewModel(private val core: VersoCore) : ViewModel() {
    /** The Server page's typed address; null keeps the saved one. */
    private val _address = MutableStateFlow<String?>(null)

    /** The Server page's typed username; null keeps the saved one. */
    private val _username = MutableStateFlow<String?>(null)

    private val _tested = MutableStateFlow<SyncTestResult?>(null)
    private val _busy = MutableStateFlow(false)
    private val _readestSheet = MutableStateFlow(false)
    private val _notice = MutableStateFlow<SyncNotice?>(null)

    /** The field to focus after a failed test, with a token that changes per request. */
    private val _focus = MutableStateFlow<Pair<SyncField, Long>?>(null)
    val focus: StateFlow<Pair<SyncField, Long>?> = _focus.asStateFlow()

    /** A one-shot message over Settings, shown once and cleared. */
    val notice: StateFlow<SyncNotice?> = _notice.asStateFlow()

    private var noticeCounter = 0L
    private var focusCounter = 0L

    /** The one lane every change and request runs on. */
    private val lock = Mutex()

    /** What the Sync and Server pages draw. */
    val state: StateFlow<SyncPageData> = combine(
        core.sync.setup,
        core.sync.status,
        core.sync.offers,
        _address,
        _username,
    ) { setup, status, offers, address, username ->
        SyncPageData(setup = setup, status = status, offers = offers, address = address, username = username)
    }.combine(_tested) { data, tested -> data.copy(tested = tested) }
        .combine(_busy) { data, busy -> data.copy(busy = busy) }
        .combine(_readestSheet) { data, open -> data.copy(readestSheet = open) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, SyncPageData())

    init {
        // A sign-in that was approved closes the sheet and checks the saved
        // login, which turns sync on the first time.
        viewModelScope.launch {
            core.sync.status.collect { status ->
                if (_readestSheet.value && status.readest is ReadestSignIn.SignedIn) {
                    _readestSheet.value = false
                    lock.withLock { test("") }
                }
            }
        }
    }

    /** A field was typed in: the last result was about the old text. */
    fun fieldEdited(rowId: String, value: String) {
        when (rowId) {
            SettingIds.SyncAddress -> _address.value = value
            SettingIds.SyncUsername -> _username.value = value
        }
        _tested.value = null
    }

    fun setOn(on: Boolean) = change { core.sync.setOn(on) }

    /** Another server: the typed login belongs to the one before it. */
    fun setServer(server: SyncServer) {
        _address.value = null
        _username.value = null
        _tested.value = null
        _readestSheet.value = false
        change { core.sync.setServer(server) }
    }

    fun setMatching(matching: SyncMatching) = change { core.sync.setMatching(matching) }

    fun setSendDetails(on: Boolean) = change { core.sync.setSendDetails(on) }

    fun setSendHighlights(on: Boolean) = change { core.sync.setSendHighlights(on) }

    /** Removes the typed login; the server and options stay. */
    fun signOut() = change { core.sync.signOut() }

    /**
     * Checks the server and login, saving a typed one first. [password] comes
     * from the field and is not kept. A successful test turns sync on.
     */
    fun testConnection(password: String) {
        viewModelScope.launch {
            lock.withLock { test(password) }
        }
    }

    /** Sends what is waiting and checks the books being read. */
    fun syncNow() {
        viewModelScope.launch {
            lock.withLock {
                _busy.value = true
                val answer = core.sync.syncNow()
                _busy.value = false
                notice(answer.problem?.let(::syncProblemText) ?: key("sync-now-synced"))
            }
        }
    }

    /** Opens the Readest sheet and asks Readest for a code. */
    fun signInReadest() {
        _readestSheet.value = true
        viewModelScope.launch {
            lock.withLock { core.sync.signInReadest() }
        }
    }

    /** The sheet was dismissed: stop waiting for approval. */
    fun closeReadestSheet() {
        if (!_readestSheet.value) return
        _readestSheet.value = false
        viewModelScope.launch {
            lock.withLock { core.sync.cancelReadestSignIn() }
        }
    }

    /** Revokes the Readest login, then forgets it. The worker answers through status. */
    fun signOutReadest() {
        viewModelScope.launch {
            lock.withLock {
                _busy.value = true
                core.sync.signOutReadest()
                // SigningOut is the worker taking the job; its answer replaces
                // it. Waiting for the answer keeps the row disabled until it is
                // in, and tells a second failure from the first.
                val outcome = core.sync.status.first { it.readest !is ReadestSignIn.SigningOut }.readest
                _busy.value = false
                val failed = outcome as? ReadestSignIn.SignOutFailed
                notice(failed?.let { syncProblemText(it.problem) } ?: key("sync-readest-signed-out"))
            }
        }
    }

    /** Clears a shown notice. */
    fun noticeShown(id: Long) {
        if (_notice.value?.id == id) _notice.value = null
    }

    /** A focus request was taken; the next one gets a fresh token. */
    fun focusShown(token: Long) {
        if (_focus.value?.second == token) _focus.value = null
    }

    private fun change(edit: suspend () -> SyncChange) {
        viewModelScope.launch {
            lock.withLock {
                if (edit() != SyncChange.Saved) notice(key("sync-not-saved"))
            }
        }
    }

    private suspend fun test(password: String) {
        val setup = core.sync.setup.value ?: return
        val server = setup.server
        // Readest's saved sign-in is its login; the other servers take a
        // typed address, username and password.
        if (server != SyncServer.Readest) {
            val address = (_address.value ?: setup.address.orEmpty()).trim()
            val username = (_username.value ?: setup.username.orEmpty()).trim()
            val saved = setup.username != null
            val changed = (_address.value?.trim() != null && _address.value?.trim() != setup.address) ||
                (_username.value?.trim() != null && _username.value?.trim() != setup.username)
            if (password.isNotEmpty()) {
                if (server.hasAddress && address.isEmpty()) return failed(SyncField.Address, "sync-address-required")
                if (username.isEmpty()) return failed(SyncField.Username, "sync-username-required")
                when (val result = core.sync.saveLogin(address, username, password)) {
                    SyncChange.Saved -> {
                        _address.value = null
                        _username.value = null
                    }
                    SyncChange.NoAddress -> return failed(SyncField.Address, "sync-address-required")
                    SyncChange.AddressSpaces -> return failed(SyncField.Address, "sync-address-spaces")
                    SyncChange.AddressScheme -> return failed(SyncField.Address, "sync-address-scheme")
                    SyncChange.AddressHasLogin -> return failed(SyncField.Address, "sync-address-login")
                    SyncChange.NoLogin, SyncChange.BadLogin -> return failed(SyncField.Username, "sync-username-required")
                    // The phone couldn't save it; no field is at fault.
                    SyncChange.NotSaved -> return failed(null, "sync-not-saved")
                }
            } else {
                if (!saved && server.hasAddress && address.isEmpty()) return failed(SyncField.Address, "sync-address-required")
                if (!saved && username.isEmpty()) return failed(SyncField.Username, "sync-username-required")
                // Without a typed password the saved login can only be checked as
                // it is; a changed address or username needs it typed again.
                if (!saved || changed) return failed(SyncField.Password, "sync-password-required")
            }
        }
        _busy.value = true
        val answer = core.sync.testConnection()
        val problem = answer.problem
        val turnedOn = problem == null && !setup.on && core.sync.setOn(true) == SyncChange.Saved
        _busy.value = false
        _tested.value = SyncTestResult(problem = problem, withAddress = server.hasAddress, field = problem?.field())
        notice(
            when {
                problem != null -> syncProblemText(problem)
                turnedOn -> key("sync-test-notice-on")
                else -> key("sync-test-notice")
            },
        )
        problem?.field()?.let { field ->
            focusCounter += 1
            _focus.value = field to focusCounter
        }
    }

    /** Records a local problem, as Test connection's answer, and asks for focus. */
    private fun failed(field: SyncField?, messageId: String) {
        _tested.value = SyncTestResult(problem = null, withAddress = false, field = field, message = key(messageId))
        if (field != null) {
            focusCounter += 1
            _focus.value = field to focusCounter
        }
    }

    private fun notice(message: SettingText) {
        noticeCounter += 1
        _notice.value = SyncNotice(noticeCounter, message)
    }
}

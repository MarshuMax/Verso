package app.versoreader.shared.test

import app.versoreader.shared.core.ProgressSync
import app.versoreader.shared.core.SyncAnswer
import app.versoreader.shared.core.SyncChange
import app.versoreader.shared.core.SyncMatching
import app.versoreader.shared.core.SyncOffer
import app.versoreader.shared.core.SyncServer
import app.versoreader.shared.core.SyncSetup
import app.versoreader.shared.core.SyncStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/** Applies changes to [setup] while [result] is Saved, and records every call by name. */
class FakeProgressSync : ProgressSync {
    override val setup = MutableStateFlow<SyncSetup?>(SyncSetup())
    override val status = MutableStateFlow(SyncStatus())
    override val offers = MutableStateFlow<List<SyncOffer>>(emptyList())

    val calls = mutableListOf<String>()
    var result = SyncChange.Saved
    var answer = SyncAnswer(null)

    private fun change(call: String, edit: (SyncSetup) -> SyncSetup): SyncChange {
        calls += call
        if (result == SyncChange.Saved) setup.update { it?.let(edit) }
        return result
    }

    override suspend fun setOn(on: Boolean) = change("setOn $on") { it.copy(on = on) }

    override suspend fun setServer(server: SyncServer) =
        change("setServer $server") { it.copy(server = server, username = null) }

    override suspend fun setMatching(matching: SyncMatching) =
        change("setMatching $matching") { it.copy(matching = matching) }

    override suspend fun setSendDetails(on: Boolean) = change("setSendDetails $on") { it.copy(sendDetails = on) }

    override suspend fun setSendHighlights(on: Boolean) =
        change("setSendHighlights $on") { it.copy(sendHighlights = on) }

    override suspend fun saveLogin(address: String, username: String, password: String) =
        change("saveLogin $address $username") {
            it.copy(address = it.address?.let { address }, username = username)
        }

    override suspend fun signOut() = change("signOut") { it.copy(username = null) }

    override suspend fun testConnection() = answer.also { calls += "testConnection" }

    override suspend fun syncNow() = answer.also { calls += "syncNow" }

    override suspend fun signInReadest() {
        calls += "signInReadest"
    }

    override suspend fun cancelReadestSignIn() {
        calls += "cancelReadestSignIn"
    }

    override suspend fun signOutReadest() {
        calls += "signOutReadest"
    }

    override suspend fun forgetReadest() {
        calls += "forgetReadest"
    }

    override suspend fun checkBooks(reconnected: Boolean) {
        calls += "checkBooks $reconnected"
    }

    override suspend fun sendWaiting() {
        calls += "sendWaiting"
    }
}

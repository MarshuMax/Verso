package app.versoreader.shared.test

import app.versoreader.shared.core.HomeSnapshot
import app.versoreader.shared.core.LibraryEvent
import app.versoreader.shared.core.LibrarySnapshot
import app.versoreader.shared.core.LibraryStatus
import app.versoreader.shared.core.Strings
import app.versoreader.shared.core.VersoCore
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow

/** In-memory [VersoCore] for common view-model tests. */
class FakeVersoCore : VersoCore {
    override val strings = MutableStateFlow<Strings?>(null)
    override val openError = MutableStateFlow<String?>(null)
    override val librarySnapshot = MutableStateFlow<LibrarySnapshot?>(null)
    override val libraryStatus = MutableStateFlow<LibraryStatus?>(null)
    override val homeSnapshot = MutableStateFlow<HomeSnapshot?>(null)
    override val libraryEvents = MutableSharedFlow<LibraryEvent>(extraBufferCapacity = 64)

    val rescans = MutableStateFlow(0)
    var nextCoverRequest = 0L

    override fun rescan() {
        rescans.value += 1
    }

    override suspend fun requestCover(key: String, small: Boolean): Long? {
        nextCoverRequest += 1
        return nextCoverRequest
    }
}

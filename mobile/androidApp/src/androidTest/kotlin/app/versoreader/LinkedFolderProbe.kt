package app.versoreader

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.provider.DocumentsContract
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import app.versoreader.shared.core.EngineFiles
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertNotNull
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import uniffi.verso_mobile.App
import uniffi.verso_mobile.AppConfig
import uniffi.verso_mobile.BookItem
import uniffi.verso_mobile.BookSource
import uniffi.verso_mobile.LibraryEvent
import uniffi.verso_mobile.LibraryHandle
import uniffi.verso_mobile.ReaderEvent
import uniffi.verso_mobile.ReaderFailure
import uniffi.verso_mobile.ReaderPage
import uniffi.verso_mobile.ReaderScreen
import uniffi.verso_mobile.ReaderSession
import app.versoreader.shared.core.AndroidBookSource
import uniffi.verso_mobile.LinkedDocument
import uniffi.verso_mobile.LinkedListing
import uniffi.verso_mobile.LinkedFolder
import uniffi.verso_mobile.Waker

private const val ROOT = "/verso-linked/0"

/**
 * Measures a folder picked through the system picker (Download/VersoProbe) on
 * a real device. Runs only with `-e linkedProbe true`.
 */
@RunWith(AndroidJUnit4::class)
class LinkedFolderProbe {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext
    private val resolver = context.contentResolver

    private fun say(line: String) = Log.i("LinkedProbe", line)

    private fun allNodes(): List<AccessibilityNodeInfo> {
        val out = ArrayList<AccessibilityNodeInfo>()
        fun add(node: AccessibilityNodeInfo?) {
            if (node == null) return
            out.add(node)
            for (i in 0 until node.childCount) add(node.getChild(i))
        }
        add(instrumentation.uiAutomation.rootInActiveWindow)
        return out
    }

    private fun click(node: AccessibilityNodeInfo) {
        var at: AccessibilityNodeInfo? = node
        while (at != null && !at.isClickable) at = at.parent
        at?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }

    /** The persisted grant, or one picked by pressing the picker's own buttons. */
    private fun tree(): Uri {
        resolver.persistedUriPermissions.firstOrNull { it.uri.toString().contains("VersoProbe") }?.let { return it.uri }
        // Started by the shell: some phones refuse an activity started from the background.
        instrumentation.uiAutomation.executeShellCommand("am start -n app.versoreader/.MainActivity").close()
        val activity = resumedActivity()
        var picked: Uri? = null
        val done = CountDownLatch(1)
        instrumentation.runOnMainSync {
            activity.activityResultRegistry.register("probe", ActivityResultContracts.OpenDocumentTree()) {
                picked = it
                done.countDown()
            }.launch(
                DocumentsContract.buildDocumentUri(
                    "com.android.externalstorage.documents",
                    "primary:Download/VersoProbe",
                ),
            )
        }
        val until = SystemClock.uptimeMillis() + 60_000
        var last = ""
        while (done.count > 0 && SystemClock.uptimeMillis() < until) {
            val buttons = allNodes().filter { it.isEnabled && it.viewIdResourceName == "android:id/button1" }
            val seen = allNodes().mapNotNull { n -> n.text?.let { "${n.viewIdResourceName}=$it" } }.toString()
            if (seen != last) say("picker $seen")
            last = seen
            buttons.firstOrNull()?.let(::click)
            done.await(700, TimeUnit.MILLISECONDS)
        }
        assertNotNull("no folder was picked", picked)
        AndroidBookSource(resolver).persist(picked!!, "VersoProbe")
        return picked!!
    }

    private fun resumedActivity(): ComponentActivity {
        val until = SystemClock.uptimeMillis() + 20_000
        while (SystemClock.uptimeMillis() < until) {
            var found: ComponentActivity? = null
            instrumentation.runOnMainSync {
                found = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                    .filterIsInstance<ComponentActivity>().firstOrNull()
            }
            found?.let { return it }
            SystemClock.sleep(200)
        }
        error("the app didn't come to the front")
    }

    private class Doc(val id: String, val name: String, val mime: String, val size: Long, val modified: Long, val flags: Int)

    private fun children(tree: Uri, parent: String): List<Doc> {
        val uri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parent)
        val columns = arrayOf("document_id", "_display_name", "mime_type", "_size", "last_modified", "flags")
        return resolver.query(uri, columns, null, null, null)!!.use { c ->
            buildList {
                while (c.moveToNext()) add(Doc(c.getString(0), c.getString(1), c.getString(2), c.getLong(3), c.getLong(4), c.getInt(5)))
            }
        }
    }

    private class Entry(val uri: Uri, val size: Long, val modified: Long, val mime: String)

    /** Every file below the tree by display path, and how many folders were listed. */
    private fun walk(tree: Uri, under: String?, found: MutableMap<String, Entry>): Int {
        var folders = 0
        fun visit(id: String, path: String) {
            folders++
            for (doc in children(tree, id)) {
                val at = "$path/${doc.name}"
                if (doc.mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                    if (under == null || at.startsWith("$ROOT/$under")) visit(doc.id, at)
                } else {
                    found[at] = Entry(DocumentsContract.buildDocumentUriUsingTree(tree, doc.id), doc.size, doc.modified, doc.mime)
                }
            }
        }
        visit(DocumentsContract.getTreeDocumentId(tree), ROOT)
        return folders
    }

    private inner class Provider(tree: Uri, val entries: Map<String, Entry>) : BookSource {
        val opens = AtomicInteger()
        private val source = AndroidBookSource(resolver)
        private val folder = LinkedFolder(tree.toString(), requireNotNull(tree.authority), "VersoProbe")

        override fun openBook(treeUri: String, documentId: String): Int {
            opens.incrementAndGet()
            return source.openBook(treeUri, documentId)
        }

        override fun modifiedMs(treeUri: String, documentId: String) = source.modifiedMs(treeUri, documentId)

        fun link(library: LibraryHandle, path: String): ULong {
            val entry = entries.getValue(path)
            val parts = path.removePrefix("$ROOT/").split('/')
            val document = LinkedDocument(
                DocumentsContract.getDocumentId(entry.uri), parts.dropLast(1), parts.last(),
                entry.size.toULong(), entry.modified.toULong(), entry.mime,
            )
            return library.reconcileLinks(listOf(LinkedListing(folder, false, listOf(document))), false)
        }
    }

    private object Quiet : Waker {
        override fun wake() = Unit
    }

    private fun <T> ms(what: () -> T): Pair<Double, T> {
        val from = SystemClock.elapsedRealtimeNanos()
        val value = what()
        return (SystemClock.elapsedRealtimeNanos() - from) / 1e6 to value
    }

    private fun <T : Any> until(what: String, seconds: Int = 120, poll: () -> T?): T {
        val end = SystemClock.uptimeMillis() + seconds * 1000
        while (SystemClock.uptimeMillis() < end) {
            poll()?.let { return it }
            SystemClock.sleep(1)
        }
        error("timed out: $what")
    }

    private fun added(library: LibraryHandle, request: ULong): BookItem = until("adding") {
        library.drain().firstNotNullOfOrNull { event ->
            when {
                event is LibraryEvent.Linked && event.requestId == request -> event.books.single()
                event is LibraryEvent.Imported && event.requestId == request -> event.book
                event is LibraryEvent.ImportFailed && event.requestId == request -> error("${event.error}")
                else -> null
            }
        }
    }

    private fun firstPage(session: ReaderSession): ReaderPage = until("first page") {
        session.drain().firstNotNullOfOrNull {
            if (it is ReaderEvent.OpenFailed) error("$it")
            (it as? ReaderEvent.Page)?.page
        }
    }

    private fun close(session: ReaderSession) {
        session.closeBook()
        until("closing") { session.drain().firstOrNull { it is ReaderEvent.Closed } }
        session.close()
    }

    /** Milliseconds from a turn to its drawn page, sorted. */
    private fun turns(session: ReaderSession, from: ReaderPage, count: Int, pauseMs: Long): Pair<List<Double>, ReaderPage> {
        var page = from
        session.presented(page.generation, page.page, page.part)
        val times = ArrayList<Double>()
        repeat(count) {
            SystemClock.sleep(pauseMs)
            val (took, next) = ms {
                if (!session.turn(true)) null else until("a turn") {
                    session.drain().firstNotNullOfOrNull { (it as? ReaderEvent.Page)?.page }
                }
            }
            if (next != null) {
                times.add(took)
                page = next
                session.presented(page.generation, page.page, page.part)
            }
        }
        return times.sorted() to page
    }

    private fun List<Double>.summary() =
        if (isEmpty()) "none" else "n=$size p50=%.1f p95=%.1f max=%.1f".format(this[size / 2], this[size * 95 / 100], last())

    private fun bytesIn(dir: File): Long = dir.walkBottomUp().filter { it.isFile }.sumOf { it.length() }

    private fun openApp(root: File): App {
        val data = File(root, "files/verso")
        EngineFiles(context.assets, data, "probe").extractIfNeeded()
        return App(AppConfig(File(root, "files").path, File(root, "cache").path), Quiet)
    }

    /**
     * The same books linked or copied (`-e mode linked|managed`): adding,
     * first open, reopen, turns, a bookmark, and what it takes on disk.
     */
    @Test
    fun linkedVersusManaged() {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(args.getString("linkedProbe") == "true")
        val linked = args.getString("mode") != "managed"
        val entries = LinkedHashMap<String, Entry>()
        val tree = tree()
        walk(tree, "none", entries)
        val provider = Provider(tree, entries)
        val root = File(context.noBackupFilesDir, if (linked) "probe-linked" else "probe-managed")
        root.deleteRecursively()
        val app = openApp(root)
        app.setBookSource(provider)
        val library = app.library()
        until("library") { library.drain().firstOrNull { it is LibraryEvent.Snapshot } }
        val before = bytesIn(root)
        val screen = ReaderScreen(1080u, 2200u, 440u)
        val names = entries.keys.filter { !it.endsWith(".png") }
        val read = StringBuilder()
        for (path in names) {
            val entry = entries.getValue(path)
            val name = path.substringAfterLast('/')
            val (addMs, book) = ms {
                if (linked) {
                    added(library, provider.link(library, path))
                } else {
                    added(library, library.import(resolver.openFileDescriptor(entry.uri, "r")!!.detachFd(), name, entry.mime))
                }
            }
            provider.opens.set(0)
            val bound = ms { app.openReader(book.id, screen).let { it to firstPage(it) } }
            val (session, first) = bound.second
            val (times, last) = turns(session, first, 12, 60)
            until("annotations") { session.drain(); session.annotations().takeIf { it.ready && !it.resolving } }
            val marks = session.annotations().items.size
            session.toggleBookmark(null, false)
            until("bookmark") { session.drain(); session.annotations().takeIf { it.items.isNotEmpty() } }
            close(session)
            val reopened = ms { app.openReader(book.id, screen).let { it to firstPage(it) } }
            val kept = reopened.second.second.page
            close(reopened.second.first)
            read.append("$name\t${book.id}\t$kept\n")
            say(
                "${if (linked) "linked" else "managed"} $name size=${entry.size} add=%.0f open=%.0f reopen=%.0f turns[${times.summary()}] "
                    .format(addMs, bound.first, reopened.first) +
                    "startPage=${first.page} marksAtOpen=$marks lastPage=${last.page} reopenedAt=$kept providerOpens=${provider.opens.get()}",
            )
        }
        File(root, "read.tsv").writeText(read.toString())
        val cover = until("covers", 60) {
            library.drain()
            library.snapshot()?.books?.takeIf { books -> books.isEmpty() || books.size >= names.size }
        }
        say("covers ${cover.map { "${it.title}=${it.coverKey != null}" }}")
        say(
            "disk before=$before after=${bytesIn(root)} books=${bytesIn(File(root, "files/books"))} cache=${bytesIn(File(root, "cache"))} " +
                "staging=${File(root, "cache/staging").exists()}",
        )
        app.setBookSource(null)
    }

    /**
     * What linkedVersusManaged saved, opened by a later process that lists
     * nothing. With `-e changed NAME`, that file was written over since.
     */
    @Test
    fun linkedAfterRestart() {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(args.getString("linkedProbe") == "true")
        val root = File(context.noBackupFilesDir, "probe-linked")
        val app = openApp(root)
        app.setBookSource(AndroidBookSource(resolver))
        val library = app.library()
        until("library") { library.drain().firstOrNull { it is LibraryEvent.Snapshot && !it.snapshot.partial } }
        for (line in File(root, "read.tsv").readLines()) {
            val (name, id, page) = line.split('\t')
            val session = app.openReader(id, ReaderScreen(1080u, 2200u, 440u))
            if (name == args.getString("changed")) {
                val failed = until("refusal") { session.drain().firstNotNullOfOrNull { it as? ReaderEvent.OpenFailed } }
                check(failed.reason == ReaderFailure.LINKED_CHANGED) { "$name: $failed" }
                say("restarted $name refused")
                session.close()
                continue
            }
            val first = firstPage(session)
            check(first.page.toString() == page) { "$name: at ${first.page}, not $page" }
            until("annotations") { session.drain(); session.annotations().takeIf { it.ready && !it.resolving } }
            check(session.annotations().items.size == 1) { "$name: ${session.annotations().items.size} bookmarks" }
            close(session)
            say("restarted $name page=$page")
        }
        check(bytesIn(File(root, "files/books")) == 0L && !File(root, "cache/staging").exists())
        app.setBookSource(null)
    }

    /** Listing 2,000 books, adding some, and turning pages meanwhile. */
    @Test
    fun scanWhileReading() {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(args.getString("linkedProbe") == "true")
        val tree = tree()
        val entries = LinkedHashMap<String, Entry>()
        repeat(2) {
            entries.clear()
            val (took, folders) = ms { walk(tree, null, entries) }
            say("walk files=${entries.size} folders=$folders ms=%.0f".format(took))
        }
        val many = entries.keys.filter { "/Many/" in it }
        val copy = File(context.noBackupFilesDir, "probe-scan/copy")
        copy.parentFile!!.deleteRecursively()
        val (copyMs, _) = ms {
            for (path in many) {
                val to = File(copy, path.substringAfter("/Many/"))
                to.parentFile!!.mkdirs()
                resolver.openInputStream(entries.getValue(path).uri)!!.use { from -> to.outputStream().use { from.copyTo(it) } }
            }
        }
        val (listMs, listed) = ms { copy.walkTopDown().filter { it.isFile }.sumOf { it.length(); it.lastModified(); 1L } }
        say("managed copy files=$listed copyMs=%.0f listMs=%.0f bytes=${bytesIn(copy)}".format(copyMs, listMs))

        val provider = Provider(tree, entries)
        val app = openApp(copy.parentFile!!)
        app.setBookSource(provider)
        val library = app.library()
        until("library") { library.drain().firstOrNull { it is LibraryEvent.Snapshot } }
        val book = added(library, provider.link(library, "$ROOT/hobbit-illustrated.epub"))
        val session = app.openReader(book.id, ReaderScreen(1080u, 2200u, 440u))
        var page = firstPage(session)
        SystemClock.sleep(1500)
        val (quiet, after) = turns(session, page, 150, 150)
        page = after
        val requests = many.take(400).map { provider.link(library, it) }
        val from = SystemClock.elapsedRealtime()
        val relisting = Thread { walk(tree, null, LinkedHashMap()) }.apply { start() }
        val (busy, _) = turns(session, page, 150, 150)
        // Books join by name first; done counts when the last of them is read.
        var joined = 0
        var unread = true
        fun count() = library.drain().forEach {
            if (it is LibraryEvent.Linked) {
                joined++
                unread = true
            }
            if (it is LibraryEvent.LinkedRead) unread = it.remaining > 0uL
        }
        count()
        val during = joined
        until("linking", 300) {
            count()
            joined.takeIf { it >= requests.size && !unread }
        }
        relisting.join()
        say("turns idle [${quiet.summary()}] scanning [${busy.summary()}] linkedDuringTurns=$during")
        say("linked ${requests.size} books in ${SystemClock.elapsedRealtime() - from} ms, opens=${provider.opens.get()}")
        close(session)
        app.setBookSource(null)
        copy.parentFile!!.deleteRecursively()
    }

    private fun attempt(what: () -> Any?): String = try {
        what().toString()
    } catch (e: ErrnoException) {
        "FAILED ${OsConstants.errnoName(e.errno)}"
    } catch (e: Exception) {
        "FAILED $e"
    }

    @Test
    fun descriptorFacts() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("linkedProbe") == "true")
        val tree = tree()
        say("tree $tree")
        val docs = children(tree, DocumentsContract.getTreeDocumentId(tree)).filter { it.mime != DocumentsContract.Document.MIME_TYPE_DIR }
        for (doc in docs) {
            val uri = DocumentsContract.buildDocumentUriUsingTree(tree, doc.id)
            val started = SystemClock.elapsedRealtimeNanos()
            resolver.openFileDescriptor(uri, "r")!!.use { pfd ->
                val openUs = (SystemClock.elapsedRealtimeNanos() - started) / 1000
                val fd = pfd.fileDescriptor
                val st = Os.fstat(fd)
                val proc = "/proc/self/fd/${pfd.fd}"
                val target = attempt { Os.readlink(proc) }
                val buf = ByteArray(16)
                say(
                    "${doc.name} mime=${doc.mime} size=${doc.size} flags=${doc.flags} openUs=$openUs " +
                        "regular=${OsConstants.S_ISREG(st.st_mode)} fstat=${st.st_size} mtimeMatches=${st.st_mtime == doc.modified / 1000} " +
                        "seek=${attempt { Os.lseek(fd, 100, OsConstants.SEEK_SET) }} " +
                        "pread=${attempt { Os.pread(fd, buf, 0, 16, st.st_size / 2) }} " +
                        "offsetKept=${attempt { Os.lseek(fd, 0, OsConstants.SEEK_CUR) }} " +
                        "mmap=${attempt { Os.mmap(0, 4096, OsConstants.PROT_READ, OsConstants.MAP_SHARED, fd, 0).let { Os.munmap(it, 4096); "ok" } }} " +
                        "reopenProc=${attempt { Os.open(proc, OsConstants.O_RDONLY, 0).let { Os.close(it); "ok" } }} " +
                        "openTarget=${attempt { Os.open(target, OsConstants.O_RDONLY, 0).let { Os.close(it); "ok" } }} " +
                        "statTarget=${attempt { Os.stat(target).st_size }}",
                )
            }
        }
    }
}

package app.versoreader.shared.core

import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The single bridge dispatcher: Rust threads only call [wake], and this one
 * thread runs queued actions and the wake-and-drain callback. Separate wake
 * calls coalesce; a wake arriving while draining queues another drain.
 */
internal class BridgeDispatcher(
    private val onWake: () -> Unit,
) {
    private sealed interface Task {
        data object Wake : Task
        data class Run(val block: () -> Unit) : Task
        data object Stop : Task
    }

    private val queue = LinkedBlockingQueue<Task>()
    private val wakeQueued = AtomicBoolean(false)
    @Volatile
    private var stopped = false

    private val thread = Thread({
        try {
            while (true) {
                val task = queue.take() ?: continue
                when (task) {
                    Task.Wake -> {
                        wakeQueued.set(false)
                        runTask(onWake)
                    }
                    is Task.Run -> runTask(task.block)
                    Task.Stop -> break
                }
            }
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }, "verso-bridge").apply {
        isDaemon = true
        start()
    }

    val isOnDispatcherThread: Boolean
        get() = Thread.currentThread() === thread

    /** Runs [block] after everything already queued on the dispatcher. */
    fun post(block: () -> Unit): Boolean {
        if (stopped) return false
        return queue.offer(Task.Run(block))
    }

    /** Called by Rust threads; never blocks and only coalesces a pending drain. */
    fun wake() {
        if (stopped) return
        if (wakeQueued.compareAndSet(false, true) && !queue.offer(Task.Wake)) {
            wakeQueued.set(false)
        }
    }

    fun shutdown() {
        if (!stopped) {
            stopped = true
            queue.offer(Task.Stop)
        }
        if (!isOnDispatcherThread) {
            try {
                thread.join(2000)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
        }
    }

    private fun runTask(block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            // Keep the dispatcher alive; the failure goes to the log.
            VersoLog.e("BridgeDispatcher", "task failed: $t")
        }
    }
}

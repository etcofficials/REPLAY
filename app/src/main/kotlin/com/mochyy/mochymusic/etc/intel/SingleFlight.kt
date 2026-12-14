// SingleFlight.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.intel

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * One computation per key at a time: callers asking for the same key while it's being worked out share that one
 * result. The lock is held only to look up or record the running computation, never while it runs, so a computation
 * may itself ask for another key (Super Mix asks for Mix 2) without waiting on itself. That was the cause of mix
 * pages loading for ever: the old code held one lock across the whole making of a mix.
 */
class SingleFlight<K, V>(private val scope: CoroutineScope) {
    private val mutex = Mutex()
    private val running = HashMap<K, Deferred<V>>()

    suspend fun run(key: K, block: suspend () -> V): V {
        val job = mutex.withLock {
            running[key]?.takeIf { it.isActive } ?: scope.async { block() }.also { running[key] = it }
        }
        try {
            return job.await()
        } finally {
            mutex.withLock { if (running[key] === job) running.remove(key) }
        }
    }
}

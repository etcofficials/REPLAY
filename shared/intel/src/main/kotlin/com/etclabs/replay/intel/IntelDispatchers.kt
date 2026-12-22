// IntelDispatchers.kt
// REPLAY (ETC LABS), shared by REPLAY for Android and REPLAY for Windows. REPLAY is built on Mochy Music by
// realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.etclabs.replay.intel

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

/**
 * Where REPLAY's recommendation work runs (network answers, parsing, scoring). Android points it at a small pool of
 * low-priority threads, so building mixes and rows never competes with scrolling, animations or playback; Windows
 * keeps the usual background pool.
 */
object IntelDispatchers {
    @Volatile var io: CoroutineDispatcher = Dispatchers.IO
}

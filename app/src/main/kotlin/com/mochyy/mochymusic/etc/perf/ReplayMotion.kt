// ReplayMotion.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.perf

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.PowerManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** how much decorative motion REPLAY's screens should run right now */
enum class MotionLevel {
    /** everything as designed */
    Full,
    /** the same effects, stepped about half as often: Battery Saver, or the phone getting warm */
    Reduced,
    /** decorative loops rest and show their still frame: the phone hot, or animations switched off in Android */
    Minimal,
}

/**
 * Decides how much decorative animation REPLAY runs, from what Android says: the thermal status (Android 10+), Battery
 * Saver, and whether animations are switched off. It never touches playback; only effects that move for their own sake
 * (the player's backdrop drift, glows and the spectrum) follow it. Listens for changes and stops listening never — it's
 * one receiver and one listener for the app's life, nothing polls.
 */
object ReplayMotion {
    private val level = MutableStateFlow(MotionLevel.Full)
    val current: StateFlow<MotionLevel> = level.asStateFlow()

    @Volatile private var started = false
    private var thermal = 0
    private var saver = false

    fun start(context: Context) {
        if (started) return
        synchronized(this) {
            if (started) return
            started = true
            val app = context.applicationContext
            val power = app.getSystemService(PowerManager::class.java) ?: return
            saver = power.isPowerSaveMode
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                thermal = power.currentThermalStatus
                power.addThermalStatusListener(ContextCompat.getMainExecutor(app)) { status ->
                    thermal = status
                    update()
                }
            }
            ContextCompat.registerReceiver(
                app,
                object : BroadcastReceiver() {
                    override fun onReceive(c: Context, intent: Intent) {
                        saver = power.isPowerSaveMode
                        update()
                    }
                },
                IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            update()
        }
    }

    private fun update() {
        level.value = when {
            thermal >= ThermalSevere -> MotionLevel.Minimal
            saver || thermal >= ThermalModerate -> MotionLevel.Reduced
            else -> MotionLevel.Full
        }
    }

    // PowerManager.THERMAL_STATUS_MODERATE / _SEVERE, written out so the levels read the same on every API level
    private const val ThermalModerate = 2
    private const val ThermalSevere = 3
}

/** the motion level for a composable, starting the watcher the first time it's asked */
@Composable
fun rememberMotionLevel(): MotionLevel {
    val context = LocalContext.current
    // started once, outside composition
    androidx.compose.runtime.LaunchedEffect(context) { ReplayMotion.start(context) }
    val level by ReplayMotion.current.collectAsState()
    // Android's "remove animations" (read here, where it's a Compose state that updates by itself)
    return if (!com.mochyy.mochymusic.ui.utils.AppMotion.enabled) MotionLevel.Minimal else level
}

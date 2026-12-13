// EtcAccountViewModel.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.account

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mochyy.mochymusic.etc.sync.CloudSummary
import com.mochyy.mochymusic.etc.sync.EtcCloudSync
import com.mochyy.mochymusic.etc.sync.EtcCloudSyncWorker
import com.mochyy.mochymusic.etc.sync.SyncKind
import com.mochyy.mochymusic.etc.sync.SyncStatus
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** a question the account page is asking before it does anything that changes the cloud */
sealed interface EtcAccountPrompt {
    data object FirstBackup : EtcAccountPrompt
    data class Merge(val summary: CloudSummary) : EtcAccountPrompt
    data object ConfirmDeleteCloud : EtcAccountPrompt
    data object ConfirmDeleteAccount : EtcAccountPrompt
    data object WhatIsKept : EtcAccountPrompt
}

@HiltViewModel
class EtcAccountViewModel @Inject constructor(
    private val account: EtcAccount,
    private val sync: EtcCloudSync,
    private val legacyProfiles: EtcLegacy,
    database: com.mochyy.mochymusic.db.MusicDatabase,
) : ViewModel() {
    /** a reserved legacy profile this account has claimed, if any */
    val legacy: StateFlow<LegacyProfile?> = legacyProfiles.profile

    /** everything listened to in REPLAY on this phone, synced plays from other phones included */
    val replayListeningMs: StateFlow<Long> = database.totalListeningTimeMs()
        .stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.WhileSubscribed(5_000), 0L)

    val isConfigured: Boolean get() = account.isConfigured
    val session: StateFlow<EtcSession?> = account.session
    val signIn: StateFlow<EtcSignIn> = account.signIn
    val status: StateFlow<SyncStatus> = sync.status
    val pending: StateFlow<Int> = sync.pending

    private val _syncOn = MutableStateFlow(sync.isEnabled)
    val syncOn: StateFlow<Boolean> = _syncOn.asStateFlow()

    private val _prompt = MutableStateFlow<EtcAccountPrompt?>(null)
    val prompt: StateFlow<EtcAccountPrompt?> = _prompt.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    val lastSyncMs: Long get() = sync.lastSyncMs

    fun signInUri(): Uri = account.signInUri()
    fun cancelWaiting() = account.cancelWaiting()
    fun dismissProblem() = account.dismissProblem()
    fun dismissPrompt() { _prompt.value = null }
    fun consumeMessage() { _message.value = null }
    fun ask(prompt: EtcAccountPrompt) { _prompt.value = prompt }

    /** after signing in, or when the switch goes on: looks at the cloud first and asks how to start */
    fun offerSync() = work {
        if (sync.isEnabled) return@work
        val summary = sync.cloudSummary()
        _prompt.value = if (summary.isEmpty) EtcAccountPrompt.FirstBackup else EtcAccountPrompt.Merge(summary)
    }

    fun turnSyncOn() = work {
        _prompt.value = null
        sync.enable()
        _syncOn.value = true
        sync.sync()
    }

    fun turnSyncOff() = work {
        sync.disable()
        _syncOn.value = false
    }

    fun syncNow() = work { sync.sync() }

    fun restoreGuarded(kind: SyncKind) = work { sync.restoreGuarded(kind) }
    fun confirmGuardedDeletes() = work { sync.confirmGuardedDeletes() }

    fun restoreSettings(restored: String, none: String) = work {
        _message.value = if (sync.restoreSettings()) restored else none
    }

    fun signOut() = work {
        account.signOut(everywhere = false)
        // the link stays, so signing back in with the same account carries on where it left off
        _syncOn.value = false
    }

    fun disconnect() = work {
        account.signOut(everywhere = true)
        sync.unlink()
        _syncOn.value = false
    }

    fun deleteCloudData(done: String) = work {
        _prompt.value = null
        sync.deleteCloudData()
        _syncOn.value = false
        _message.value = done
    }

    fun deleteAccount(done: String) = work {
        _prompt.value = null
        account.deleteAccount().getOrThrow()
        sync.unlink()
        _syncOn.value = false
        _message.value = done
    }

    fun refreshProfile() = viewModelScope.launch { runCatching { account.refreshProfile() } }

    private fun work(block: suspend () -> Unit) = viewModelScope.launch {
        _busy.value = true
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _message.value = e.message ?: e.javaClass.simpleName
        } finally {
            _busy.value = false
            _syncOn.value = sync.isEnabled
        }
    }
}

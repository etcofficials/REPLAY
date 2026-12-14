// EtcAccountViewModel.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.account

import androidx.datastore.preferences.core.edit
import com.mochyy.mochymusic.utils.dataStore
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
    @dagger.hilt.android.qualifiers.ApplicationContext private val context: android.content.Context,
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

    fun dismissProblem() = account.dismissProblem()

    /** a new account's recovery codes, shown once and then forgotten */
    private val _newCodes = MutableStateFlow<List<String>?>(null)
    val newCodes: StateFlow<List<String>?> = _newCodes.asStateFlow()
    fun codesSaved() { _newCodes.value = null }

    /** the username this phone's profile already has, to start the forms with */
    val localUsername: String
        get() = com.mochyy.mochymusic.utils.PreferencesCache.current(context.dataStore)[com.mochyy.mochymusic.constants.UsernameKey].orEmpty()

    suspend fun usernameAvailability(name: String) = account.usernameAvailability(name)

    /** [onDone] runs once the account exists and is this phone's identity (setup moves on from there) */
    fun register(username: String, password: String, email: String?, onDone: () -> Unit = {}) = work {
        val prefs = com.mochyy.mochymusic.utils.PreferencesCache.current(context.dataStore)
        val replayId = prefs[com.mochyy.mochymusic.constants.ProfileCardNumberKey]
        val joined = prefs[com.mochyy.mochymusic.constants.ProfileJoinedEpochDayKey]?.takeIf { it >= 0 }
            ?.let { java.time.LocalDate.ofEpochDay(it).toString() }
        val created = account.register(username, password, email, replayId, joined).getOrThrow()
        adoptIdentity(created.session)
        _newCodes.value = created.recoveryCodes
        onDone()
    }

    /** signs in to an existing account; it never creates one, and a failure leaves this phone as it was */
    fun signIn(username: String, password: String, onDone: () -> Unit = {}) = work {
        adoptIdentity(account.signIn(username, password).getOrThrow())
        onDone()
    }

    fun recover(username: String, code: String, newPassword: String, done: String, onDone: () -> Unit = {}) = work {
        adoptIdentity(account.recover(username, code, newPassword).getOrThrow())
        // the recover reply has no profile row; the join date comes from REPLAY Cloud's copy
        runCatching { account.refreshProfile() }
        account.session.value?.let { adoptIdentity(it) }
        _message.value = done
        onDone()
    }

    fun changePassword(newPassword: String, done: String) = work {
        account.changePassword(newPassword).getOrThrow()
        _message.value = done
    }

    /**
     * The account's identity becomes this phone's profile: its REPLAY ID and username. Signing up keeps the phone's own
     * ID when REPLAY Cloud could (it comes back the same); signing in on another phone brings the account's back. The
     * library on the phone is never touched here; joining it with the cloud is REPLAY Cloud's careful merge.
     */
    private suspend fun adoptIdentity(session: EtcSession) {
        val joined = session.joinedOn?.let { runCatching { java.time.LocalDate.parse(it).toEpochDay() }.getOrNull() }
        context.dataStore.edit { prefs ->
            session.replayId?.let { prefs[com.mochyy.mochymusic.constants.ProfileCardNumberKey] = it }
            session.name?.let { prefs[com.mochyy.mochymusic.constants.UsernameKey] = it }
            // the account's own join date, never today's
            joined?.let { prefs[com.mochyy.mochymusic.constants.ProfileJoinedEpochDayKey] = it }
        }
    }

    /**
     * After signing in during setup: when REPLAY Cloud already holds this account's library or settings (sync was on
     * for it before), sync goes on and brings them here, with the careful merge that never deletes. An account with
     * nothing in the cloud is left as it is; sync stays the user's choice in Settings. The phone's own profile (name,
     * picture, REPLAY ID, join date) and whether setup is finished are kept through the settings restore, so another
     * phone's saved values can't replace them.
     */
    fun restoreFromCloud() = work {
        try {
            restoreFromCloudNow()
        } finally {
            // REPLAY account spaces: a waiting switch to this account's own library happens now; its sync, just turned
            // on, runs after the restart into that library
            AccountSpaces.recoveryCodesDone(context)
        }
    }

    private suspend fun restoreFromCloudNow() {
        if (account.session.value == null || sync.isEnabled) return
        val summary = sync.cloudSummary()
        if (summary.isEmpty) return
        sync.enable()
        _syncOn.value = true
        sync.sync()
        if (summary.hasPreferences) {
            val keep = listOf(
                com.mochyy.mochymusic.constants.UsernameKey, com.mochyy.mochymusic.constants.ProfilePicUriKey,
                com.mochyy.mochymusic.constants.ProfileCardNumberKey,
            )
            val before = com.mochyy.mochymusic.utils.PreferencesCache.current(context.dataStore)
            val kept = keep.associateWith { before[it] }
            val joined = before[com.mochyy.mochymusic.constants.ProfileJoinedEpochDayKey]
            val setupDone = before[com.mochyy.mochymusic.constants.SetupCompletedKey]
            sync.restoreSettings()
            context.dataStore.edit { prefs ->
                kept.forEach { (key, value) -> if (value != null) prefs[key] = value else prefs.remove(key) }
                if (joined != null) prefs[com.mochyy.mochymusic.constants.ProfileJoinedEpochDayKey] = joined
                if (setupDone != null) prefs[com.mochyy.mochymusic.constants.SetupCompletedKey] = setupDone
            }
            account.session.value?.let { adoptIdentity(it) }
        }
    }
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

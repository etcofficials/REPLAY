// ListenTogether.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.listen

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

/** where this phone is in Listen Together */
sealed interface ListenMode {
    data object Off : ListenMode
    /** [shareable]: the song playing can be played by others; [hasSong]: something is loaded in the player at all */
    data class Hosting(val session: ListenSession, val invite: ListenInvite?, val shareable: Boolean, val hasSong: Boolean = false) : ListenMode
    data class Waiting(val sessionId: String, val hostName: String?) : ListenMode
    data class Following(val session: ListenSession, val inSync: Boolean) : ListenMode
    /** the session ended for this phone; [reason] is one of ended, removed, rejected, left */
    data class Ended(val reason: String) : ListenMode
}

/** the player, as Listen Together needs it; MusicService provides it. Called on the main thread. */
interface ListenPlayer {
    fun current(): LocalPlayback
    fun apply(step: SyncStep)
}

/**
 * REPLAY Listen Together ("Listen with me"): one person hosts, others follow, each phone playing the song from its own
 * music source (no audio is ever passed between people).
 *
 * Host: starting needs the host's own choice and the "Allow Listen with me" privacy setting. Each change to the host's
 * playback (a new song, play/pause, a seek) is saved once, a moment after it happens; the invitation is renewed
 * before its hour runs out; the Discord status carries a "Listen with me" link only while invitations are open, music
 * is playing and the song can be shared (a song from the phone's own files can't).
 *
 * Guest: an invitation only ever shows a preview; joining happens on the guest's Join. Changes arrive through Realtime
 * the moment they're saved; after every (re)connection and every 30 s the whole state is read once (catching up and
 * keeping the server clock offset fresh). A guest who skips or pauses on their own steps out of sync (unless the host
 * lets guests control, when their change is shared) and can sync again at any time.
 */
@Singleton
class ListenTogether @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repo: ListenRepository,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val lock = Mutex()
    private val prefs by lazy { context.getSharedPreferences("etc_listen", Context.MODE_PRIVATE) }

    private val _mode = MutableStateFlow<ListenMode>(ListenMode.Off)
    val mode: StateFlow<ListenMode> = _mode.asStateFlow()

    private val _inviteUrl = MutableStateFlow<String?>(null)
    /** the link for Discord's "Listen with me" button, or null whenever it must not be shown */
    val discordInviteUrl: StateFlow<String?> = _inviteUrl.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    @Volatile private var player: ListenPlayer? = null
    private var realtime: ListenRealtime? = null
    private var loops: Job? = null
    private var applied: ListenState? = null
    private var clockOffsetMs = 0L
    /** what the host last saved, to tell a real seek from the song simply moving on */
    private var lastSent: ListenState? = null
    private var hostPlaying = false
    private var hostShareable = false
    private var hostHasSong = false
    private var pendingHostUpdate: Job? = null
    /** player changes during this window are our own sync, not the guest acting */
    @Volatile private var applyingUntil = 0L
    /** a session starts by itself while "Allow Listen with me" is on and a song plays; once the person ends one, not again this run */
    @Volatile private var userEnded = false
    @Volatile private var autoStarting = false

    // ---- privacy settings (all off until the person turns them on)

    var allowInvitations: Boolean
        get() = prefs.getBoolean(KeyAllow, false)
        set(value) {
            prefs.edit().putBoolean(KeyAllow, value).apply()
            if (!value) (mode.value as? ListenMode.Hosting)?.let { scope.launch { setInvitationsOpen(false) } }
            // turning it on while a song is already playing opens the session now; waiting for the next playback
            // change meant the Discord status carried no "Listen with me" until the following song
            else { userEnded = false; startIfPlaying() }
        }
    var requireApproval: Boolean
        get() = prefs.getBoolean(KeyApproval, false)
        set(value) = prefs.edit().putBoolean(KeyApproval, value).apply()
    var guestsCanControl: Boolean
        get() = prefs.getBoolean(KeyGuestControl, false)
        set(value) = prefs.edit().putBoolean(KeyGuestControl, value).apply()

    val available: Boolean get() = repo.available
    val signedIn: Boolean get() = repo.signedIn

    fun attachPlayer(p: ListenPlayer?) {
        player = p
    }

    fun clearError() {
        _error.value = null
    }

    // ---- host

    suspend fun startHosting(): Boolean = lock.withLock {
        if (!allowInvitations) {
            _error.value = "not_allowed_in_settings"
            return false
        }
        stopLocal()
        val (session, invite) = try {
            repo.start(requireApproval, guestsCanControl)
        } catch (e: ListenException) {
            _error.value = e.code
            return false
        }
        clockOffsetMs = session.clockOffsetMs
        lastSent = null
        _mode.value = ListenMode.Hosting(session, invite, hostShareable)
        publishInviteUrl()
        startLoops(session.id, host = true)
        // what's playing now, straight away
        withContext(Dispatchers.Main) { player?.current() }?.let { sendHostNow(force = true) }
        true
    }

    suspend fun endHosting() = lock.withLock {
        val hosting = mode.value as? ListenMode.Hosting ?: return
        userEnded = true
        runCatching { repo.end(hosting.session.id) }.onFailure { Timber.tag(Tag).w(it, "end failed") }
        stopLocal()
        _mode.value = ListenMode.Off
    }

    suspend fun setInvitationsOpen(open: Boolean) = hostSettings(invitationsOpen = open)
    suspend fun setRequireApproval(on: Boolean) {
        requireApproval = on
        hostSettings(requireApproval = on)
    }
    suspend fun setGuestsCanControl(on: Boolean) {
        guestsCanControl = on
        hostSettings(guestsCanControl = on)
    }

    private suspend fun hostSettings(invitationsOpen: Boolean? = null, requireApproval: Boolean? = null, guestsCanControl: Boolean? = null) {
        val hosting = mode.value as? ListenMode.Hosting ?: return
        try {
            val session = repo.settings(hosting.session.id, invitationsOpen, requireApproval, guestsCanControl)
            val invite = when {
                !session.invitationsOpen -> null
                invitationsOpen == true && hosting.invite == null -> repo.newInvite(session.id)
                else -> hosting.invite
            }
            _mode.value = ListenMode.Hosting(session, invite, hostShareable)
            publishInviteUrl()
        } catch (e: ListenException) {
            _error.value = e.code
        }
    }

    suspend fun newInvite() {
        val hosting = mode.value as? ListenMode.Hosting ?: return
        try {
            _mode.value = hosting.copy(invite = repo.newInvite(hosting.session.id))
            publishInviteUrl()
        } catch (e: ListenException) {
            _error.value = e.code
        }
    }

    suspend fun respond(userId: String, accept: Boolean) {
        val hosting = mode.value as? ListenMode.Hosting ?: return
        runCatching { repo.respond(hosting.session.id, userId, accept) }
            .onSuccess { _mode.value = hosting.copy(session = it) }
            .onFailure { _error.value = (it as? ListenException)?.code ?: "network" }
    }

    suspend fun remove(userId: String) {
        val hosting = mode.value as? ListenMode.Hosting ?: return
        runCatching { repo.remove(hosting.session.id, userId) }
            .onSuccess { _mode.value = hosting.copy(session = it) }
            .onFailure { _error.value = (it as? ListenException)?.code ?: "network" }
    }

    /**
     * Called by MusicService on every playback change (song, play/pause, seek, state). The host saves it a moment
     * later (several quick changes become one); a guest who changed something themselves either shares it (when the
     * host allows) or steps out of sync.
     */
    fun onPlaybackChanged() {
        when (val m = mode.value) {
            is ListenMode.Hosting -> {
                pendingHostUpdate?.cancel()
                pendingHostUpdate = scope.launch {
                    delay(HostSettleMs)
                    sendHostNow(force = false)
                }
            }
            is ListenMode.Following -> if (System.currentTimeMillis() > applyingUntil && m.inSync) {
                scope.launch { guestActed(m) }
            }
            // the Allow switch is the host's explicit choice: with it on, a song playing opens the session, so the
            // Discord status carries "Listen with me" (before, a second manual step was needed, and without it the
            // only link on the status was YouTube Music)
            ListenMode.Off -> startIfPlaying()
            else -> Unit
        }
    }

    /** starts a session when invitations are allowed and a shareable song is playing; otherwise does nothing */
    private fun startIfPlaying() {
        if (!allowInvitations || userEnded || autoStarting || !signedIn || !available || mode.value != ListenMode.Off) return
        autoStarting = true
        scope.launch {
            try {
                val playing = withContext(Dispatchers.Main) { player?.current()?.playing == true && (player as? ListenTrackSource)?.currentTrack() != null }
                if (playing && mode.value == ListenMode.Off) startHosting()
            } finally {
                autoStarting = false
            }
        }
    }

    private suspend fun sendHostNow(force: Boolean) {
        val hosting = mode.value as? ListenMode.Hosting ?: return
        val local = withContext(Dispatchers.Main) { player?.current() to (player as? ListenTrackSource)?.currentTrack() }
        val (now, track) = local
        now ?: return
        hostPlaying = now.playing
        hostShareable = track != null
        hostHasSong = now.trackId != null
        val previous = lastSent
        val predicted = previous?.let { ListenSync.expectedPosition(it, System.currentTimeMillis(), clockOffsetMs) }
        val changed = force || previous == null || previous.track?.id != track?.id || previous.playing != now.playing ||
            predicted == null || abs(predicted - now.positionMs) > ListenSync.DriftToleranceMs
        if (changed) {
            try {
                val session = repo.update(hosting.session.id, track, now.positionMs, now.playing)
                clockOffsetMs = session.clockOffsetMs
                lastSent = session.state
                _mode.value = (mode.value as? ListenMode.Hosting)?.copy(session = session, shareable = hostShareable, hasSong = hostHasSong) ?: return
            } catch (e: ListenException) {
                if (e.code == "session_ended") {
                    stopLocal()
                    _mode.value = ListenMode.Ended("ended")
                }
                Timber.tag(Tag).w(e, "host update failed")
            } catch (e: Exception) {
                Timber.tag(Tag).w(e, "host update failed (network)")
            }
        } else {
            _mode.value = hosting.copy(shareable = hostShareable, hasSong = hostHasSong)
        }
        publishInviteUrl()
    }

    /** the Discord link exists only while it can really be used: hosting, invitations open, playing a shareable song */
    private fun publishInviteUrl() {
        val hosting = mode.value as? ListenMode.Hosting
        _inviteUrl.value = inviteUrlFor(hosting, allowInvitations, hostPlaying)
    }

    // ---- guest

    suspend fun preview(code: String): ListenPreview = repo.preview(code)

    /** joins after the person chose Join; returns false (with [error] set) when it didn't work */
    suspend fun join(code: String): Boolean = lock.withLock {
        val (sessionId, status) = try {
            repo.join(code)
        } catch (e: ListenException) {
            _error.value = e.code
            return false
        }
        stopLocal()
        if (status == "pending") {
            _mode.value = ListenMode.Waiting(sessionId, null)
            startLoops(sessionId, host = false)
        } else {
            follow(sessionId)
        }
        true
    }

    suspend fun leave() = lock.withLock {
        val id = when (val m = mode.value) {
            is ListenMode.Following -> m.session.id
            is ListenMode.Waiting -> m.sessionId
            else -> return
        }
        runCatching { repo.leave(id) }
        stopLocal()
        _mode.value = ListenMode.Off
    }

    /** back in step with the host after listening on one's own */
    suspend fun syncAgain() {
        val following = mode.value as? ListenMode.Following ?: return
        _mode.value = following.copy(inSync = true)
        refresh(following.session.id)
    }

    fun dismissEnded() {
        if (mode.value is ListenMode.Ended) _mode.value = ListenMode.Off
    }

    private suspend fun follow(sessionId: String) {
        val session = repo.state(sessionId) ?: run {
            _mode.value = ListenMode.Ended("ended")
            return
        }
        clockOffsetMs = session.clockOffsetMs
        applied = null
        _mode.value = ListenMode.Following(session, inSync = true)
        apply(session.state)
        startLoops(sessionId, host = false)
    }

    private suspend fun guestActed(following: ListenMode.Following) {
        if (following.session.guestsCanControl) {
            val (now, track) = withContext(Dispatchers.Main) { player?.current() to (player as? ListenTrackSource)?.currentTrack() }
            now ?: return
            runCatching { repo.update(following.session.id, track, now.positionMs, now.playing) }
                .onSuccess { applied = it.state; clockOffsetMs = it.clockOffsetMs }
        } else {
            _mode.value = following.copy(inSync = false)
        }
    }

    private suspend fun apply(state: ListenState) {
        if (!ListenSync.isNewer(state, applied)) return
        applied = state
        val following = mode.value as? ListenMode.Following ?: return
        if (!following.inSync) return
        val p = player ?: return
        withContext(Dispatchers.Main) {
            val steps = ListenSync.plan(state, p.current(), System.currentTimeMillis(), clockOffsetMs)
            if (steps.isNotEmpty()) {
                applyingUntil = System.currentTimeMillis() + ApplyQuietMs
                steps.forEach { p.apply(it) }
            }
        }
    }

    // ---- shared loops: realtime, a slow check, and the host's invitation renewal

    private fun startLoops(sessionId: String, host: Boolean) {
        realtime?.stop()
        realtime = ListenRealtime(
            scope = scope,
            sessionId = sessionId,
            token = { repo.token() },
            onChange = { state, ended -> scope.launch { if (ended) refresh(sessionId) else onRemoteChange(sessionId, state) } },
            onConnected = { scope.launch { refresh(sessionId) } },
        ).also { it.start() }
        loops?.cancel()
        loops = scope.launch {
            var sinceInvite = 0L
            while (isActive) {
                delay(SlowCheckMs)
                refresh(sessionId)
                runCatching { repo.token() }.onSuccess { realtime?.refreshToken(it) }
                if (host) {
                    sinceInvite += SlowCheckMs
                    val hosting = mode.value as? ListenMode.Hosting
                    val expiresIn = hosting?.invite?.let { it.expiresAtMs - System.currentTimeMillis() }
                    if (hosting != null && hosting.session.invitationsOpen && expiresIn != null && expiresIn < RenewBeforeMs) newInvite()
                }
            }
        }
    }

    private suspend fun onRemoteChange(sessionId: String, state: ListenState) {
        when (val m = mode.value) {
            is ListenMode.Following -> if (m.session.id == sessionId) {
                _mode.value = m.copy(session = m.session.copy(state = state))
                apply(state)
            }
            else -> Unit
        }
    }

    private suspend fun refresh(sessionId: String) {
        val session = try {
            repo.state(sessionId)
        } catch (e: Exception) {
            Timber.tag(Tag).d(e, "state check failed")
            return
        }
        when (val m = mode.value) {
            is ListenMode.Hosting -> when {
                session == null || session.status == "ended" -> {
                    stopLocal()
                    _mode.value = ListenMode.Ended("ended")
                }
                else -> {
                    clockOffsetMs = session.clockOffsetMs
                    _mode.value = m.copy(session = session)
                }
            }
            is ListenMode.Waiting -> when {
                session == null -> {
                    stopLocal()
                    _mode.value = ListenMode.Ended("rejected")
                }
                session.myStatus == "joined" -> follow(sessionId)
                session.status == "ended" -> {
                    stopLocal()
                    _mode.value = ListenMode.Ended("ended")
                }
            }
            is ListenMode.Following -> when {
                session == null -> {
                    stopLocal()
                    _mode.value = ListenMode.Ended("removed")
                }
                session.status == "ended" -> {
                    stopLocal()
                    withContext(Dispatchers.Main) { player?.apply(SyncStep.Pause) }
                    _mode.value = ListenMode.Ended("ended")
                }
                else -> {
                    clockOffsetMs = session.clockOffsetMs
                    _mode.value = m.copy(session = session)
                    // a full read is always applied, so drift is corrected even when nothing changed on the server
                    applied = null
                    apply(session.state)
                }
            }
            else -> Unit
        }
    }

    private fun stopLocal() {
        realtime?.stop()
        realtime = null
        loops?.cancel()
        loops = null
        pendingHostUpdate?.cancel()
        applied = null
        lastSent = null
        _inviteUrl.value = null
    }

    companion object {
        private const val Tag = "ListenTogether"
        private const val KeyAllow = "allow_invitations"
        private const val KeyApproval = "require_approval"
        private const val KeyGuestControl = "guests_can_control"
        /** several quick changes (skip, then seek) are saved as one */
        private const val HostSettleMs = 400L
        /** how long our own sync takes to settle in the player before a change counts as the guest's own */
        private const val ApplyQuietMs = 2_500L
        /** the one slow check: catches up, keeps "still here" fresh, keeps the clock offset current */
        private const val SlowCheckMs = 30_000L
        /** a new invitation this long before the old one expires */
        private const val RenewBeforeMs = 10 * 60_000L

        /** the Discord button's link, or null when it must not be shown (pure, tested) */
        fun inviteUrlFor(hosting: ListenMode.Hosting?, allowed: Boolean, playing: Boolean): String? {
            hosting ?: return null
            if (!allowed || !hosting.session.invitationsOpen || !playing || !hosting.shareable) return null
            val invite = hosting.invite ?: return null
            if (invite.expiresAtMs <= System.currentTimeMillis()) return null
            return ListenSync.inviteUrl(invite.code)
        }
    }
}

/** the player's current song as a shareable track, or null when it can't be shared (a song from the phone's files) */
interface ListenTrackSource {
    fun currentTrack(): ListenTrack?
}

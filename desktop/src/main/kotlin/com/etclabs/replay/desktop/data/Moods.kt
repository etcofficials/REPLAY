// Moods.kt
// REPLAY for Windows (ETC LABS). REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.etclabs.replay.desktop.data

import com.etclabs.replay.intel.MixLibrary
import com.etclabs.replay.intel.Mood
import com.etclabs.replay.intel.Profile
import com.etclabs.replay.intel.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

/** Browse by Mood on Windows: REPLAY's shared engine makes each mood (about 50 songs, the listener's languages first) */
object Moods {
    suspend fun songs(mood: Mood, lib: MixLibrary, profile: Profile): List<Track> = lib.mood(mood)
}

/**
 * The song collections a page opens (a mood, a genre, "See all" of a row): made in REPLAY's own scope, so leaving the
 * page never cancels one half-made, and kept for the day, so opening it again is instant.
 *
 * Before this, a mood was made in the scope of the page that was tapped (Home or Search). Opening the mood page closed
 * that page, which cancelled the work; the cancellation was then read as "no songs", and the page said to listen to more
 * songs (or kept loading). Each collection now has a real state: being made, its songs, or what actually went wrong.
 */
object Collections {
    sealed interface State {
        data class Making(val since: Long) : State
        data class Ready(val songs: List<Song>, val at: Long) : State
        data class Failed(val reason: String) : State
    }

    class Spec(val key: String, val title: String, val subtitle: String? = null, val timeoutMs: Long = 150_000, val load: suspend () -> List<Song>)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val states = HashMap<String, MutableStateFlow<State>>()
    private val jobs = HashMap<String, Job>()
    private val madeOn = HashMap<String, java.time.LocalDate>()

    /** what the collection page shows */
    val open = MutableStateFlow<Spec?>(null)

    fun state(key: String): StateFlow<State> = flowOf(key).asStateFlow()

    private fun flowOf(key: String) = synchronized(this) { states.getOrPut(key) { MutableStateFlow(State.Making(System.currentTimeMillis())) } }

    /** opens [spec]: made now unless it's already made today (or being made) */
    fun show(spec: Spec) {
        open.value = spec
        ensure(spec, refresh = false)
    }

    /** makes [spec] again (the page's Refresh) */
    fun refresh(spec: Spec) = ensure(spec, refresh = true)

    /** starts making [spec] without opening it, so it's ready when it's opened (a quiet head start) */
    fun warm(spec: Spec) = ensure(spec, refresh = false)

    /** a collection with songs already in hand (a row's "See all") */
    fun showReady(key: String, title: String, songs: List<Song>, subtitle: String? = null) {
        val spec = Spec(key, title, subtitle) { songs }
        flowOf(key).value = State.Ready(songs, System.currentTimeMillis())
        synchronized(this) { madeOn[key] = java.time.LocalDate.now() }
        open.value = spec
    }

    private fun ensure(spec: Spec, refresh: Boolean) {
        val flow = flowOf(spec.key)
        synchronized(this) {
            val fresh = madeOn[spec.key] == java.time.LocalDate.now()
            if (!refresh && jobs[spec.key]?.isActive == true) return
            if (!refresh && fresh && flow.value is State.Ready) return
            jobs[spec.key]?.cancel()
            flow.value = State.Making(System.currentTimeMillis())
            jobs[spec.key] = scope.launch {
                flow.value = try {
                    val songs = withTimeout(spec.timeoutMs) { spec.load() }.distinctBy { it.id }
                    if (songs.isEmpty()) State.Failed("The music catalogue didn't return any songs for this just now. Press Refresh to try again.")
                    else { synchronized(this@Collections) { madeOn[spec.key] = java.time.LocalDate.now() }; State.Ready(songs, System.currentTimeMillis()) }
                } catch (e: TimeoutCancellationException) {
                    State.Failed("The music catalogue took too long to answer (over ${spec.timeoutMs / 1000} s). Press Refresh to try again.")
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: java.io.IOException) {
                    State.Failed("Couldn't reach the music catalogue (${e.message ?: e::class.simpleName}). Check your connection and press Refresh.")
                } catch (e: Exception) {
                    State.Failed("Something went wrong while making this (${e::class.simpleName}: ${e.message ?: "no details"}). Press Refresh to try again.")
                }
            }
        }
    }

    /** a mood made personal by REPLAY's engine (about 50 songs); the same engine for new and existing listeners */
    fun mood(mood: Mood, label: String = mood.label) = Spec("mood:${mood.name}", "$label · for you", "About 50 songs for this mood, in your languages and near your taste") {
        MixBook.mood(mood).map(MixBook::songOf)
    }

    /** a genre or language from the catalogue's own playlists, your languages first */
    fun search(key: String, title: String, query: String) = Spec("q:$key", title, "From the catalogue's playlists, your languages first") {
        MixBook.collection(query).map(MixBook::songOf)
    }
}

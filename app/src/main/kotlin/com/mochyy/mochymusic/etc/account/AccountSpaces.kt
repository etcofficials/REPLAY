// AccountSpaces.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.account

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.mochyy.mochymusic.db.InternalDatabase
import com.mochyy.mochymusic.utils.dataStore
import kotlinx.coroutines.runBlocking
import timber.log.Timber
import java.security.MessageDigest

/**
 * Each REPLAY account's own data on this phone ("account spaces").
 *
 * Signing out used to remove only the sign-in: the music library (playlists, likes, listening history and so the
 * listening hours and stats), the profile name and picture, connected accounts (Discord, YouTube Music, Last.fm …)
 * and REPLAY Cloud's sync state all stayed, so the next account to sign in saw the previous one's. Now:
 * - every account has its own library database file, and signed out there's a separate guest library. The library
 *   that was on the phone before this version stays with whoever is signed in when it first runs (or the guest);
 * - the account-specific settings listed below are set aside per account and brought back when it signs in again;
 * - switching restarts the app, because the library database is opened once per process.
 * Nothing is deleted: not on the server, and not on the phone (an account's set-aside data waits for it to return).
 */
object AccountSpaces {
    const val Guest = "guest"
    private const val Prefs = "etc_account_spaces"
    private const val ActiveKey = "active"
    private const val DefaultOwnerKey = "default_owner"

    /** settings that belong to the person, not the phone (DataStore key names) */
    val UserKeyNames: Set<String> = setOf(
        // the profile
        "username", "profilePicUri", "profileCardNumber", "profileJoinedEpochDay",
        // Discord
        "discordAccessToken", "discordRefreshToken", "discordTokenExpiresAt", "discordProfile",
        "discordLoginState", "discordLoginVerifier", "discordLoginDone",
        // scrobbling services
        "lastfmSession", "lastfmUsername", "lastfmScrobblingEnable",
        "librefmSession", "librefmUsername", "librefmScrobblingEnable",
        "listenbrainzToken", "listenbrainzUsername", "listenbrainzScrobblingEnable",
        // YouTube Music sign-in and its library sync
        "innerTubeCookie", "accountName", "accountEmail", "accountChannelHandle", "dataSyncId", "ytAccountIsPremium",
        "ytmSync", "selectedYtmPlaylists", "last_like_song_sync", "last_library_song_sync", "last_album_sync",
        "last_artist_sync", "last_playlist_sync", "last_full_sync",
        // other connected sources
        "lastAppleMusicSync", "lastNavidromeSync", "monochromePlaybackApiToken",
    )

    /** SharedPreferences files that belong to the person: REPLAY Cloud sync, Blend, Listen Together, taste signals */
    val UserPrefsFiles: List<String> = listOf("etc_cloud", "etc_blend", "etc_listen", "listening_signals")

    @Volatile private var openedSpace: String? = null

    /** another person's library is waiting to be opened: REPLAY restarts into it as soon as it safely can (Home) */
    @Volatile var restartPending: Boolean = false
        private set

    /** whether the library open in this process belongs to [userId] (null: the guest); cloud sync runs only then */
    fun libraryIsFor(userId: String?): Boolean = !restartPending && (openedSpace == null || openedSpace == (userId ?: Guest))

    private fun prefs(context: Context): SharedPreferences = context.getSharedPreferences(Prefs, Context.MODE_PRIVATE)

    /** the library database for the space that's active, decided once per process before the database opens */
    fun databaseName(context: Context): String {
        val p = prefs(context)
        val active = p.getString(ActiveKey, null)
        val owner = p.getString(DefaultOwnerKey, null)
        // first run with account spaces: the library already here stays where it is, and the account (or guest)
        // found signed in claims it once EtcAccount has read the session (noteSignedIn)
        if (active == null || owner == null) {
            openedSpace = null
            return InternalDatabase.DB_NAME
        }
        openedSpace = active
        // an account that adopted the guest's library on signing in first has that file (see noteSignedIn)
        return p.getString(dbKey(active), null) ?: databaseFor(active, owner)
    }

    private const val KnownKey = "known_spaces"
    private fun dbKey(space: String) = "db_" + shortHash(space)

    /** the database file of [space], given who owns the library that was on the phone first */
    fun databaseFor(space: String, defaultOwner: String): String =
        if (space == defaultOwner) InternalDatabase.DB_NAME else "replay_" + shortHash(space) + ".db"

    /**
     * Called whenever EtcAccount knows who's signed in ([userId], null when signed out). The first time, it settles who
     * owns the library already on the phone. Returns true when this person's space isn't the one open, so the app has
     * to restart into it; the person's settings have already been swapped by then.
     */
    fun noteSignedIn(context: Context, userId: String?): Boolean {
        val wanted = userId ?: Guest
        val p = prefs(context)
        val owner = p.getString(DefaultOwnerKey, null)
        if (owner == null || p.getString(ActiveKey, null) == null) {
            // first run: whoever is here now owns what's here
            p.edit().putString(DefaultOwnerKey, owner ?: wanted).putString(ActiveKey, wanted)
                .putStringSet(KnownKey, setOf(wanted)).commit()
            openedSpace = wanted
            return false
        }
        val active = p.getString(ActiveKey, null) ?: wanted
        if (active == wanted) {
            restartPending = openedSpace != null && openedSpace != wanted
            return restartPending
        }
        // a different person: set the leaving one's settings aside, bring back (or clear) the arriving one's.
        // The one exception: an account that has never been on this phone, signing in from the guest space,
        // adopts what the guest had here (its connected accounts such as Discord, and its library), like data made
        // before signing up. An account that has been here before gets only its own back, and the guest's stays the guest's.
        val known = p.getStringSet(KnownKey, emptySet()).orEmpty().toMutableSet().apply { add(active) }
        val adopt = active == Guest && wanted != Guest && wanted !in known
        runCatching { swapSettings(context, from = active, to = wanted, adopt = adopt) }.onFailure { Timber.tag(Tag).e(it, "couldn't swap account settings") }
        val edit = p.edit()
        if (adopt) {
            // the account takes the guest's library file; the guest gets a fresh empty one
            val guestFile = p.getString(dbKey(Guest), null) ?: databaseFor(Guest, owner)
            edit.putString(dbKey(wanted), guestFile).putString(dbKey(Guest), "replay_g" + System.currentTimeMillis() + ".db")
        }
        known.add(wanted)
        edit.putStringSet(KnownKey, known).putString(ActiveKey, wanted).commit()
        restartPending = openedSpace != wanted
        return restartPending
    }

    /** a new account's recovery codes are on screen: the restart waits until they've been saved */
    @Volatile var holdForRecoveryCodes: Boolean = false

    /** restarts into the active account's library if one is waiting and nothing on screen must be kept */
    fun restartWhenSafe(context: Context) {
        if (!restartPending || holdForRecoveryCodes) return
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ if (restartPending) restart(context) }, 400)
    }

    /** the recovery codes were saved (or the screen closed): now the switch can happen */
    fun recoveryCodesDone(context: Context) {
        holdForRecoveryCodes = false
        restartWhenSafe(context)
    }

    /** restarts REPLAY so it opens the active account's library (after signing in as someone else, or signing out) */
    fun restart(context: Context) {
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        context.startActivity(launch)
        android.os.Process.killProcess(android.os.Process.myPid())
    }

    // ---- settings

    private fun swapSettings(context: Context, from: String, to: String, adopt: Boolean) {
        // SharedPreferences files: the leaving space's copy is kept as "<file>__<space>", the arriving one's restored
        // (when adopting, the settings simply stay as they are, now this account's)
        for (file in UserPrefsFiles) {
            val live = context.getSharedPreferences(file, Context.MODE_PRIVATE)
            copyAll(live, context.getSharedPreferences(stash(file, from), Context.MODE_PRIVATE))
            if (!adopt) copyAll(context.getSharedPreferences(stash(file, to), Context.MODE_PRIVATE), live)
        }
        // DataStore: the person's keys are kept under "space:<space>:<name>"
        runBlocking {
            context.dataStore.edit { prefs ->
                val now = prefs.asMap()
                // set the leaving one's aside (replacing an older copy)
                now.keys.filter { it.name.startsWith(spacePrefix(from)) }.forEach { prefs.remove(it) }
                now.forEach { (key, value) -> if (key.name in UserKeyNames) prefs[keyFor(spacePrefix(from) + key.name, value)] = value }
                // clear them, then bring back the arriving one's (adopting keeps them: they carry over to this account)
                if (adopt) return@edit
                now.keys.filter { it.name in UserKeyNames }.forEach { prefs.remove(it) }
                now.forEach { (key, value) ->
                    if (key.name.startsWith(spacePrefix(to))) prefs[keyFor(key.name.removePrefix(spacePrefix(to)), value)] = value
                }
            }
        }
    }

    private fun stash(file: String, space: String) = file + "__" + shortHash(space)

    private fun spacePrefix(space: String) = "space:" + shortHash(space) + ":"

    /** replaces everything in [to] with what's in [from] */
    private fun copyAll(from: SharedPreferences, to: SharedPreferences) {
        val e = to.edit().clear()
        for ((k, v) in from.all) {
            when (v) {
                is String -> e.putString(k, v)
                is Boolean -> e.putBoolean(k, v)
                is Int -> e.putInt(k, v)
                is Long -> e.putLong(k, v)
                is Float -> e.putFloat(k, v)
                is Set<*> -> e.putStringSet(k, v.filterIsInstance<String>().toSet())
            }
        }
        e.commit()
    }

    @Suppress("UNCHECKED_CAST")
    private fun keyFor(name: String, value: Any): Preferences.Key<Any> = when (value) {
        is String -> stringPreferencesKey(name)
        is Boolean -> booleanPreferencesKey(name)
        is Int -> intPreferencesKey(name)
        is Long -> longPreferencesKey(name)
        is Float -> floatPreferencesKey(name)
        is Set<*> -> stringSetPreferencesKey(name)
        else -> stringPreferencesKey(name)
    } as Preferences.Key<Any>

    /** a short, stable name for a space that doesn't put the account id itself in file names */
    fun shortHash(space: String): String =
        MessageDigest.getInstance("SHA-256").digest(space.toByteArray()).take(8).joinToString("") { "%02x".format(it) }

    private const val Tag = "AccountSpaces"
}

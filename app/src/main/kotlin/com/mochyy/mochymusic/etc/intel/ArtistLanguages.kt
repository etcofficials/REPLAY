// ArtistLanguages.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.intel

import android.content.Context
import com.etclabs.replay.intel.LanguageStore
import com.etclabs.replay.intel.Languages

/**
 * The language each artist sings in, on Android: REPLAY's shared [Languages] (the same rules REPLAY for Windows uses),
 * with its answers kept in this phone's preferences. See [Languages] for where they come from.
 */
object ArtistLanguages {
    private const val Prefs = "etc_artist_languages"
    @Volatile private var instance: Languages? = null

    fun of(context: Context): Languages = instance ?: synchronized(this) {
        instance ?: Languages(PrefsStore(context.applicationContext)).also { instance = it }
    }

    fun keyOf(artist: String): String = Languages.keyOf(artist)
    fun normalize(raw: String?): String? = Languages.normalize(raw)
    fun sessionLanguage(languages: List<String?>): String? = Languages.sessionLanguage(languages)
    fun fits(candidate: String?, session: String?): Boolean = Languages.fits(candidate, session)
    fun known(context: Context, artist: String): String? = of(context).known(artist)

    suspend fun resolve(context: Context, songs: List<Pair<String, String>>, budgetMs: Long = 2_500): Map<String, String?> =
        of(context).resolve(songs, budgetMs)

    private class PrefsStore(context: Context) : LanguageStore {
        private val prefs = context.getSharedPreferences(Prefs, Context.MODE_PRIVATE)
        override fun all(): Map<String, String> = prefs.all.mapNotNull { (k, v) -> (v as? String)?.let { k to it } }.toMap()
        override fun put(artistKey: String, language: String) { prefs.edit().putString(artistKey, language).apply() }
    }
}

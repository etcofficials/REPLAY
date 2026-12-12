// EtcPreferenceKeys.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc

import androidx.datastore.preferences.core.booleanPreferencesKey

// what the Discord status may show; everyone can see a status, so each part can be kept private on its own
val EtcDiscordShowSongKey = booleanPreferencesKey("etc_discord_show_song")
val EtcDiscordShowArtistKey = booleanPreferencesKey("etc_discord_show_artist")
val EtcDiscordShowArtworkKey = booleanPreferencesKey("etc_discord_show_artwork")
val EtcDiscordShowProgressKey = booleanPreferencesKey("etc_discord_show_progress")
val EtcDiscordShowButtonsKey = booleanPreferencesKey("etc_discord_show_buttons")

// Performance & Battery: whether the player's waveform line moves with the music (it never moves while paused or hidden)
val EtcWaveformMotionKey = booleanPreferencesKey("etc_waveform_motion")

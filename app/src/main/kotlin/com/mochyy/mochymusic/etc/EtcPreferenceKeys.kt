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
/** REPLAY 2.0: the Discord buttons were moved to REPLAY once (see PresenceSettings.migrateButtons) */
val EtcDiscordButtonsMigratedKey = androidx.datastore.preferences.core.booleanPreferencesKey("etcDiscordButtonsMigrated20")

// Performance & Battery: whether the player's waveform line moves with the music (it never moves while paused or hidden)
val EtcWaveformMotionKey = booleanPreferencesKey("etc_waveform_motion")

// REPLAY's Terms of Use and Privacy Policy: the versions this person accepted, and when (epoch ms)
val EtcPrivacyAcceptedKey = androidx.datastore.preferences.core.intPreferencesKey("etc_privacy_accepted")
val EtcLegalAcceptedAtKey = androidx.datastore.preferences.core.longPreferencesKey("etc_legal_accepted_at")

// REPLAY's local profile details beyond the username and picture Mochy already keeps (all optional, on this phone only)
val EtcProfileBirthDateKey = androidx.datastore.preferences.core.stringPreferencesKey("etc_profile_birth_date")
val EtcProfileLocationKey = androidx.datastore.preferences.core.stringPreferencesKey("etc_profile_location")
val EtcProfileAboutKey = androidx.datastore.preferences.core.stringPreferencesKey("etc_profile_about")
// whether the birth date, age and location show on the profile page at all (off until the person turns it on)
val EtcProfileShowDetailsKey = androidx.datastore.preferences.core.booleanPreferencesKey("etc_profile_show_details")

// REPLAY Intelligence: personalised recommendations on/off, time of day as a signal, and autoplay continuity
val EtcIntelEnabledKey = androidx.datastore.preferences.core.booleanPreferencesKey("etc_intel_enabled")
val EtcIntelTimeOfDayKey = androidx.datastore.preferences.core.booleanPreferencesKey("etc_intel_time_of_day")
val EtcAutoplayContinuityKey = androidx.datastore.preferences.core.stringPreferencesKey("etc_autoplay_continuity")
val EtcAutoplayDiversityKey = androidx.datastore.preferences.core.floatPreferencesKey("etc_autoplay_diversity")

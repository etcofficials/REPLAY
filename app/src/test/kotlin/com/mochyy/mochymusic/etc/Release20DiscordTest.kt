package com.mochyy.mochymusic.etc

import androidx.datastore.preferences.core.mutablePreferencesOf
import com.mochyy.mochymusic.constants.DiscordButton1TargetKey
import com.mochyy.mochymusic.constants.DiscordButton1TextKey
import com.mochyy.mochymusic.constants.DiscordButton2TargetKey
import com.mochyy.mochymusic.constants.DiscordButton2TextKey
import com.mochyy.mochymusic.constants.DiscordDetailsKey
import com.mochyy.mochymusic.discord.PresenceButtonTarget
import com.mochyy.mochymusic.discord.PresenceSettings
import org.junit.Assert.assertEquals
import org.junit.Test

// REPLAY 2.0: both Discord buttons open REPLAY by default, and people updating are moved over once, safely
class Release20DiscordTest {
    @Test
    fun aNewListenerGetsBothButtonsOpeningReplay() {
        val s = PresenceSettings.from(mutablePreferencesOf())
        assertEquals("Replay", s.button1.text)
        assertEquals(PresenceButtonTarget.MOCHY, s.button1.target)
        assertEquals("Open REPLAY", s.button2.text)
        assertEquals(PresenceButtonTarget.MOCHY, s.button2.target)
    }

    @Test
    fun anOldDefaultSetUpMovesToReplayOnce() {
        val prefs = mutablePreferencesOf(
            DiscordButton1TextKey to "See on YouTube Music", DiscordButton1TargetKey to PresenceButtonTarget.YOUTUBE_MUSIC.name,
            DiscordButton2TextKey to "See on YouTube Music", DiscordButton2TargetKey to PresenceButtonTarget.YOUTUBE_MUSIC.name,
            DiscordDetailsKey to "{name} — custom",
        )
        PresenceSettings.migrateButtons(prefs)
        val s = PresenceSettings.from(prefs)
        assertEquals("Replay", s.button1.text)
        assertEquals(PresenceButtonTarget.MOCHY, s.button1.target)
        assertEquals("Open REPLAY", s.button2.text)
        assertEquals(PresenceButtonTarget.MOCHY, s.button2.target)
        // nothing unrelated is touched
        assertEquals("{name} — custom", s.details)
    }

    @Test
    fun aFirstButtonOnYouTubeMusicWithTheListenersOwnWordsKeepsThemButOpensReplay() {
        val prefs = mutablePreferencesOf(
            DiscordButton1TextKey to "My song", DiscordButton1TargetKey to PresenceButtonTarget.YOUTUBE_MUSIC.name,
            DiscordButton2TextKey to "Open REPLAY", DiscordButton2TargetKey to PresenceButtonTarget.MOCHY.name,
        )
        PresenceSettings.migrateButtons(prefs)
        val s = PresenceSettings.from(prefs)
        assertEquals("My song", s.button1.text)
        assertEquals(PresenceButtonTarget.MOCHY, s.button1.target)
        assertEquals("Open REPLAY", s.button2.text)
        assertEquals(PresenceButtonTarget.MOCHY, s.button2.target)
    }

    @Test
    fun aCustomSecondButtonIsLeftAloneAndTheMigrationRunsOnlyOnce() {
        val prefs = mutablePreferencesOf(
            DiscordButton2TextKey to "My Spotify", DiscordButton2TargetKey to PresenceButtonTarget.SPOTIFY.name,
        )
        PresenceSettings.migrateButtons(prefs)
        assertEquals("My Spotify", PresenceSettings.from(prefs).button2.text)
        assertEquals(PresenceButtonTarget.SPOTIFY, PresenceSettings.from(prefs).button2.target)
        // later the listener chooses YouTube Music on purpose: the migration never undoes that
        prefs[DiscordButton1TargetKey] = PresenceButtonTarget.YOUTUBE_MUSIC.name
        PresenceSettings.migrateButtons(prefs)
        assertEquals(PresenceButtonTarget.YOUTUBE_MUSIC, PresenceSettings.from(prefs).button1.target)
    }
}

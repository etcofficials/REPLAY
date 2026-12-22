package com.etclabs.replay.desktop

import com.etclabs.replay.desktop.data.Song
import com.etclabs.replay.desktop.media.DiscordPresence
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

// REPLAY 2.0 for Windows: the same Discord buttons as Android, "Replay" and "Open REPLAY", both opening REPLAY. The
// options are given to the status builder directly, so nothing here reads or writes this PC's settings
class DiscordButtonsTest {
    private val song = Song("abc123", "Same Beef", listOf(null to "Bohemia"), 290, "https://i.ytimg.com/vi/abc123/hq.jpg")

    @Test
    fun theDefaultButtonsBothOpenReplay() {
        val a = DiscordPresence.activityFor(song, 30_000, 1_000_000, DiscordPresence.Options())
        val buttons = a.getJSONArray("buttons")
        assertEquals(2, buttons.length())
        assertEquals("Replay", buttons.getJSONObject(0).getString("label"))
        assertEquals("Open REPLAY", buttons.getJSONObject(1).getString("label"))
        for (i in 0 until 2) assertEquals(DiscordPresence.ReplayPageUrl, buttons.getJSONObject(i).getString("url"))
        assertFalse(a.toString().contains("music.youtube.com"), "no button leads to YouTube Music")
        assertEquals(2, a.getInt("type"))
        assertEquals("Same Beef", a.getString("details"))
        assertEquals("Bohemia", a.getString("state"))
        assertEquals(1_000_000 - 30_000L, a.getJSONObject("timestamps").getLong("start"))
    }

    @Test
    fun optionsSwitchedOffNeverReachDiscord() {
        val a = DiscordPresence.activityFor(
            song, 0, 1_000_000,
            DiscordPresence.Options(showSong = false, showArtist = false, showArtwork = false, showTime = false, showButtons = false, kind = "playing"),
        )
        assertEquals(0, a.getInt("type"))
        assertFalse(a.has("details")); assertFalse(a.has("state")); assertFalse(a.has("timestamps")); assertFalse(a.has("buttons"))
        assertFalse(a.toString().contains("Same Beef")); assertFalse(a.toString().contains("hq.jpg"))
    }

    @Test
    fun customLabelsAreKeptAndAnEmptyOneLeavesThatButtonOff() {
        val a = DiscordPresence.activityFor(song, 0, 1_000_000, DiscordPresence.Options(button1 = "Listen on REPLAY with me now please!!", button2 = " "))
        val buttons = a.getJSONArray("buttons")
        assertEquals(1, buttons.length())
        assertTrue(buttons.getJSONObject(0).getString("label").length <= 32, "Discord's 32-character limit")
        assertEquals(DiscordPresence.ReplayPageUrl, buttons.getJSONObject(0).getString("url"))
    }
}

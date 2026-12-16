// RecapPage.kt
// REPLAY for Windows (ETC Labs). REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.etclabs.replay.desktop.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.etclabs.replay.desktop.data.Library
import com.etclabs.replay.desktop.data.Recap
import com.etclabs.replay.desktop.theme.LocalTokens

/** the December recap on Windows: the same real numbers and rules as on the phone, laid out for a wide window; counts rise in once */
@Composable
fun RecapPage(state: AppState) {
    val t = LocalTokens.current
    val history by Library.history.collectAsState()
    val r = remember(history) { Recap.compute(history) }
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val reveal by animateFloatAsState(if (shown) 1f else 0f, tween(1_000), label = "recap")
    PageColumn {
        if (r == null) {
            PageTitle("December Recap")
            EmptyNote("No recap yet. A recap needs enough listening to be real: at least 25 listens of 30 seconds or more, 10 different songs, 5 artists, over 3 days, and 30 minutes in all.")
            return@PageColumn
        }
        PageTitle(if (r.isFinal) "Your December 2026" else "Your December so far", if (r.isFinal) null else "The month isn't over: this updates as you listen, here and on your phone.")
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            val mins = (r.totalMinutes * reveal).toInt()
            Stat("${mins / 60}h ${mins % 60}m", "listened")
            Stat("${(r.plays * reveal).toInt()}", "plays")
            Stat("${r.songs}", "different songs")
            Stat("${r.artists}", "artists")
        }
        SectionTitle("Your music personality")
        Text(r.personality.first, color = t.accent, fontSize = 30.sp, fontWeight = FontWeight.Bold)
        Text(r.personality.second, color = t.ink, fontSize = 15.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(40.dp), modifier = Modifier.padding(top = 8.dp)) {
            Column(Modifier.width(420.dp)) {
                SectionTitle("Top songs")
                r.topSongs.forEachIndexed { i, s ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 6.dp)) {
                        Text("${i + 1}", color = t.accent, fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(36.dp))
                        NetImage(s.song.thumbnail, Modifier.size(48.dp), RoundedCornerShape(8.dp))
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(s.song.title, color = t.ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            Text("${s.song.artist} · ${s.plays}×", color = t.inkSoft, fontSize = 12.sp, maxLines = 1)
                        }
                    }
                }
            }
            Column(Modifier.width(320.dp)) {
                SectionTitle("Top artists")
                r.topArtists.forEachIndexed { i, a ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 9.dp)) {
                        Text("${i + 1}", color = t.accent, fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(36.dp))
                        Column {
                            Text(a.name, color = t.ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            Text("${a.plays} plays · ${a.minutes} min", color = t.inkSoft, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
        SectionTitle("Your month, day by day")
        r.busiestDay?.let { Text("Busiest day: December ${it.dayOfMonth} (${r.busiestMinutes} min)", color = t.ink, fontSize = 15.sp, modifier = Modifier.padding(bottom = 10.dp)) }
        val max = (r.daily.maxOrNull() ?: 1).coerceAtLeast(1)
        Row(Modifier.width(760.dp).height(140.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.Bottom) {
            r.daily.forEach { m ->
                Box(Modifier.weight(1f).fillMaxHeight(((m.toFloat() / max) * reveal).coerceAtLeast(0.02f)).clip(RoundedCornerShape(3.dp)).background(Brush.verticalGradient(listOf(t.accent, t.accentAlt))))
            }
        }
        Spacer(Modifier.height(40.dp))
    }
}

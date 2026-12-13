// BlendPages.kt
// REPLAY for Windows (ETC Labs). REPLAY Blend: introduction, invitations, your Blends, create, join with a code,
// and one Blend's playlist, match, people, activity and settings. Same backend and look as the Android app.

package com.etclabs.replay.desktop.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.etclabs.replay.desktop.data.Account
import com.etclabs.replay.desktop.data.BlendInfo
import com.etclabs.replay.desktop.data.BlendInvite
import com.etclabs.replay.desktop.data.BlendMember
import com.etclabs.replay.desktop.data.BlendTrack
import com.etclabs.replay.desktop.data.Blends
import com.etclabs.replay.desktop.data.Cloud
import com.etclabs.replay.desktop.data.Library
import com.etclabs.replay.desktop.media.Player
import com.etclabs.replay.desktop.theme.BlendCoral
import com.etclabs.replay.desktop.theme.BlendTeal
import com.etclabs.replay.desktop.theme.LocalTokens
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private fun day(iso: String?) = runCatching { OffsetDateTime.parse(iso).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)) }.getOrDefault("—")

@Composable
fun BlendHomePage(state: AppState) {
    val t = LocalTokens.current
    val session by Account.session.collectAsState()
    val scope = rememberCoroutineScope()
    var blends by remember { mutableStateOf<List<BlendInfo>?>(null) }
    var invites by remember { mutableStateOf<List<BlendInvite>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var name by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var preview by remember { mutableStateOf<JSONObject?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    LaunchedEffect(session, reload) {
        if (session != null && Cloud.configured) runCatching { blends = Blends.list(); invites = Blends.invitations() }.onFailure { error = Account.friendly(it) }
    }
    PageColumn {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BlendMark(54.dp)
            Spacer(Modifier.width(18.dp))
            Column {
                Text("Your taste, together", color = t.ink, fontSize = 32.sp, fontWeight = FontWeight.Bold)
                Text("A Blend mixes the music two or more of you really listen to into one shared playlist.", color = t.inkSoft, fontSize = 14.sp)
            }
        }
        Spacer(Modifier.height(18.dp))
        when {
            !Cloud.configured -> EmptyNote("Blend needs REPLAY Cloud, which isn't set up in this build.")
            session == null -> { EmptyNote("Sign in to your ETC Account (Settings) to make or join a Blend."); Spacer(Modifier.height(10.dp)); Pill("Open Settings") { state.go(Page.Settings) } }
            else -> {
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    Column(Modifier.width(380.dp).clip(RoundedCornerShape(18.dp)).background(t.card).padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Create a Blend", color = t.ink, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                        OutlinedTextField(name, { name = it.take(60) }, label = { Text("Blend name") }, singleLine = true, modifier = Modifier.fillMaxWidth().onFocusChanged { state.typing = it.isFocused })
                        Pill("Create") {
                            scope.launch { runCatching { Blends.create(name.ifBlank { "Blend" }) }.onSuccess { state.openBlendId = it; state.go(Page.BlendDetail) }.onFailure { error = Account.friendly(it) } }
                        }
                    }
                    Column(Modifier.width(380.dp).clip(RoundedCornerShape(18.dp)).background(t.card).padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Have an invite code?", color = t.ink, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                        OutlinedTextField(code, { code = it.filter(Char::isLetterOrDigit).uppercase().take(12); preview = null }, label = { Text("Code") }, singleLine = true, modifier = Modifier.fillMaxWidth().onFocusChanged { state.typing = it.isFocused })
                        val p = preview
                        if (p == null) Pill("Look it up", enabled = code.length >= 6) { scope.launch { runCatching { preview = Blends.preview(code) }.onFailure { error = Account.friendly(it) } } }
                        else if (!p.optBoolean("valid")) Text("That code isn't valid any more. Ask for a new one.", color = BlendCoral, fontSize = 13.sp)
                        else {
                            val members = p.optJSONArray("members")?.let { a -> (0 until a.length()).joinToString(", ") { a.getJSONObject(it).optString("username") } }.orEmpty()
                            Text("${p.optString("name")} · with $members", color = t.ink, fontSize = 14.sp)
                            Text("Joining shares a short summary of your taste (top songs and artists) with this Blend, never your history. Leave any time.", color = t.inkSoft, fontSize = 12.sp)
                            Pill(if (p.optBoolean("already_member")) "Open" else "Join this Blend") {
                                scope.launch { runCatching { if (p.optBoolean("already_member")) p.getString("blend_id") else Blends.join(code) }.onSuccess { state.openBlendId = it; state.go(Page.BlendDetail) }.onFailure { error = Account.friendly(it) } }
                            }
                        }
                    }
                }
                error?.let { Text(it, color = BlendCoral, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp)) }
                if (invites.isNotEmpty()) {
                    SectionTitle("Invitations")
                    invites.forEach { inv ->
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(14.dp)).background(t.card).padding(14.dp)) {
                            Column(Modifier.weight(1f)) {
                                Text(inv.blendName, color = t.ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                Text("Invited by ${inv.inviter ?: "—"}", color = t.inkSoft, fontSize = 12.sp)
                            }
                            Pill("Join") { scope.launch { runCatching { Blends.respond(inv.id, true) }.onSuccess { id -> if (id != null) { state.openBlendId = id; state.go(Page.BlendDetail) } }.onFailure { error = Account.friendly(it) } } }
                            Spacer(Modifier.width(8.dp))
                            Pill("No thanks", primary = false) { scope.launch { runCatching { Blends.respond(inv.id, false) }; reload++ } }
                        }
                    }
                }
                SectionTitle("Your Blends")
                val list = blends
                when {
                    list == null -> CircularProgressIndicator(color = BlendTeal)
                    list.isEmpty() -> EmptyNote("No Blends yet. Create one and send the code to a friend, or join with theirs.")
                    else -> list.forEach { b ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(16.dp)).background(t.card)
                                .border(1.dp, Brush.horizontalGradient(listOf(BlendCoral.copy(alpha = 0.4f), BlendTeal.copy(alpha = 0.4f))), RoundedCornerShape(16.dp))
                                .pointerHoverIcon(PointerIcon.Hand).clickable { state.openBlendId = b.id; state.go(Page.BlendDetail) }.padding(16.dp),
                        ) {
                            BlendMark(26.dp)
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(b.name, color = t.ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                                Text(b.compat?.let { "${it.optInt("score")} match · ${it.optInt("tracks")} songs" } ?: "Waiting for everyone's taste", color = t.inkSoft, fontSize = 12.sp)
                            }
                            Text("›", color = t.inkSoft, fontSize = 22.sp)
                        }
                    }
                }
                Text("Blend shares only a summary of your taste with the people in that Blend, never your history, and only once you've joined.", color = t.inkSoft, fontSize = 12.sp, modifier = Modifier.padding(top = 14.dp))
            }
        }
    }
}

@Composable
fun BlendDetailPage(state: AppState) {
    val t = LocalTokens.current
    val id = state.openBlendId ?: return
    val scope = rememberCoroutineScope()
    var info by remember(id) { mutableStateOf<BlendInfo?>(null) }
    var members by remember(id) { mutableStateOf<List<BlendMember>>(emptyList()) }
    var tracks by remember(id) { mutableStateOf<List<BlendTrack>>(emptyList()) }
    var activity by remember(id) { mutableStateOf<List<JSONObject>>(emptyList()) }
    var tab by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var code by remember { mutableStateOf<String?>(null) }
    var inviteName by remember { mutableStateOf("") }
    var note by remember { mutableStateOf<String?>(null) }
    var newName by remember { mutableStateOf("") }
    var confirmLeave by remember { mutableStateOf(false) }
    val me = Account.session.collectAsState().value?.userId
    val owner = members.any { it.userId == me && it.role == "owner" }

    suspend fun load() {
        runCatching {
            info = Blends.list().firstOrNull { it.id == id }
            if (info == null) { state.go(Page.Blend); return }
            members = Blends.members(id); tracks = Blends.tracks(id); activity = Blends.activity(id)
            newName = info!!.name
        }.onFailure { error = Account.friendly(it) }
    }
    LaunchedEffect(id) {
        load()
        // opening keeps it current: this PC's taste goes up if it changed, and the playlist rebuilds only if needed
        runCatching { if (Blends.refresh(id, false) == "generated") load() }
    }

    PageColumn {
        val b = info
        if (b == null) { CircularProgressIndicator(color = BlendTeal); return@PageColumn }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatars(members, 64.dp)
            Spacer(Modifier.width(22.dp))
            Column(Modifier.weight(1f)) {
                Text("BLEND", color = t.inkSoft, fontSize = 12.sp, letterSpacing = 2.sp)
                Text(b.name, color = t.ink, fontSize = 34.sp, fontWeight = FontWeight.Bold)
                Text(members.joinToString(" + ") { it.username } + "  ·  created ${day(b.createdAt)}  ·  updated ${day(b.generatedAt)}", color = t.inkSoft, fontSize = 13.sp)
            }
            b.compat?.let { ScoreRing(it.optInt("score"), 110.dp) }
        }
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Pill("Play", enabled = tracks.isNotEmpty()) { Player.play(tracks.map { it.song }) }
            Pill("Shuffle", primary = false, enabled = tracks.isNotEmpty()) { Player.setShuffle(true); Player.play(tracks.map { it.song }.shuffled()) }
            Pill(if (busy) "Refreshing…" else "Refresh", primary = false, enabled = !busy) {
                busy = true
                scope.launch { runCatching { Blends.refresh(id, true) }.onFailure { error = Account.friendly(it) }; load(); busy = false }
            }
        }
        error?.let { Text(it, color = BlendCoral, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp)) }
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Playlist", "Match", "People", "Invite", "Activity", "Settings").forEachIndexed { i, label ->
                Text(
                    label, color = if (tab == i) Color(0xFF14101A) else t.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(if (tab == i) BlendTeal else t.control).pointerHoverIcon(PointerIcon.Hand).clickable { tab = i }.padding(horizontal = 14.dp, vertical = 7.dp),
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        when (tab) {
            0 -> if (tracks.isEmpty()) EmptyNote(if (members.size < 2) "Invite a friend: the playlist appears once two of you are in." else "Waiting for everyone to share their taste. It appears once each member opens the Blend.")
            else {
                val liked by Library.liked.collectAsState()
                val index by Player.index.collectAsState()
                val queue by Player.queue.collectAsState()
                tracks.forEachIndexed { i, tr ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) { SongRow(tr.song, i, queue.getOrNull(index)?.id == tr.song.id, liked.any { it.id == tr.song.id }, { Player.play(tracks.map { it.song }, i) }, songMenu(tr.song)) }
                        val (label, color) = when (tr.reason) { "shared" -> "You all like" to BlendTeal; "shared_artist" -> "From ${tr.via.firstOrNull().orEmpty()}" to BlendCoral; else -> "${tr.via.firstOrNull().orEmpty()}'s pick" to t.inkSoft }
                        Text(label, color = color, fontSize = 11.sp, modifier = Modifier.width(150.dp).padding(start = 8.dp))
                    }
                }
            }
            1 -> b.compat?.let { c ->
                Column(Modifier.width(620.dp).clip(RoundedCornerShape(18.dp)).background(t.card).padding(22.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ScoreRing(c.optInt("score"), 140.dp)
                        Spacer(Modifier.width(26.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("${c.optInt("artist_overlap")}% artists in common", color = t.ink, fontSize = 15.sp)
                            Text("${c.optInt("song_overlap")}% songs in common", color = t.ink, fontSize = 15.sp)
                            Text("${c.optInt("shared_songs")} shared favourites", color = t.ink, fontSize = 15.sp)
                        }
                    }
                    val common = c.optJSONArray("common_artists")
                    if (common != null && common.length() > 0) {
                        Spacer(Modifier.height(14.dp))
                        Text("You all listen to", color = t.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Text((0 until common.length()).joinToString("  ·  ") { common.getString(it) }, color = t.inkSoft, fontSize = 13.sp)
                    }
                    Spacer(Modifier.height(14.dp))
                    Text("The match is how much your top artists (70%) and top songs (30%) overlap, from what each of you plays and likes in REPLAY. It's a rough guide to shared taste, not a measurement.", color = t.inkSoft, fontSize = 12.sp)
                }
            } ?: EmptyNote("The match appears once the playlist has been made.")
            2 -> members.forEach { m ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.width(620.dp).padding(vertical = 4.dp).clip(RoundedCornerShape(14.dp)).background(t.card).padding(12.dp)) {
                    Avatars(listOf(m), 40.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(m.username, color = t.ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text((if (m.role == "owner") "Created it · " else "") + "joined ${day(m.joinedAt)}", color = t.inkSoft, fontSize = 12.sp)
                    }
                    if (owner && m.userId != me) Pill("Remove", primary = false) { scope.launch { runCatching { Blends.remove(id, m.userId) }.onFailure { error = Account.friendly(it) }; load() } }
                }
            }
            3 -> Column(Modifier.width(520.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Share an invite code. It works for 7 days, up to 10 people.", color = t.ink, fontSize = 14.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.foundation.text.selection.SelectionContainer { Text(code ?: "——————", color = BlendTeal, fontSize = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = 4.sp) }
                    Spacer(Modifier.width(14.dp))
                    Pill(if (code == null) "Make a code" else "Copy") {
                        val c = code
                        if (c == null) scope.launch { runCatching { code = Blends.newCode(id) }.onFailure { error = Account.friendly(it) } }
                        else java.awt.Toolkit.getDefaultToolkit().systemClipboard.setContents(java.awt.datatransfer.StringSelection("Join my REPLAY Blend: open REPLAY → Blend → \"Have an invite code?\" and enter $c"), null).also { note = "Copied" }
                    }
                }
                Text("Anyone with the code can see the Blend's name and members and ask to join, so share it only with people you mean to invite.", color = t.inkSoft, fontSize = 12.sp)
                OutlinedTextField(inviteName, { inviteName = it.take(20) }, label = { Text("Or invite a REPLAY username") }, singleLine = true, modifier = Modifier.fillMaxWidth().onFocusChanged { state.typing = it.isFocused })
                Pill("Send invitation", enabled = inviteName.length >= 3) { scope.launch { note = runCatching { if (Blends.invite(id, inviteName)) "Invitation sent" else "No REPLAY account has that username" }.getOrElse { Account.friendly(it) } } }
                note?.let { Text(it, color = t.accent, fontSize = 13.sp) }
            }
            4 -> if (activity.isEmpty()) EmptyNote("Nothing yet") else activity.forEach { a ->
                val who = a.optString("actor").takeIf { it.isNotBlank() && it != "null" } ?: "—"
                val detail = a.optString("detail").takeIf { it.isNotBlank() && it != "null" }
                val text = when (a.optString("kind")) {
                    "created" -> "$who created the Blend"; "joined" -> "$who joined"; "left" -> "$who left"; "removed" -> "${detail ?: "—"} was removed"
                    "refreshed" -> "Playlist refreshed, ${detail ?: "0"} songs"; "renamed" -> "Renamed to ${detail.orEmpty()}"; else -> "$who sent an invitation"
                }
                Text("$text  ·  ${day(a.optString("at"))}", color = t.inkSoft, fontSize = 13.sp, modifier = Modifier.padding(vertical = 3.dp))
            }
            5 -> Column(Modifier.width(460.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (owner) {
                    OutlinedTextField(newName, { newName = it.take(60) }, label = { Text("Blend name") }, singleLine = true, modifier = Modifier.fillMaxWidth().onFocusChanged { state.typing = it.isFocused })
                    Pill("Rename", enabled = newName.isNotBlank() && newName != b.name) { scope.launch { runCatching { Blends.rename(id, newName.trim()) }.onFailure { error = Account.friendly(it) }; load() } }
                }
                Text("Leaving removes you from the Blend and deletes your taste summary from it straight away.", color = t.inkSoft, fontSize = 12.sp)
                Pill(if (confirmLeave) "Click again to leave" else "Leave this Blend", primary = false) {
                    if (!confirmLeave) confirmLeave = true
                    else scope.launch { runCatching { Blends.leave(id) }.onSuccess { state.go(Page.Blend) }.onFailure { error = Account.friendly(it) } }
                }
            }
        }
    }
}

@Composable
private fun Avatars(members: List<BlendMember>, size: Dp) {
    val t = LocalTokens.current
    Box(Modifier.height(size).width(size + size * 0.62f * (members.size.coerceAtMost(5) - 1).coerceAtLeast(0))) {
        members.take(5).forEachIndexed { i, m ->
            val ring = if (i % 2 == 0) BlendCoral else BlendTeal
            Box(Modifier.offset(x = size * 0.62f * i).size(size).clip(CircleShape).background(t.elevated).border(2.dp, ring, CircleShape), contentAlignment = Alignment.Center) {
                if (m.avatarUrl != null) NetImage(m.avatarUrl, Modifier.fillMaxSize(), CircleShape)
                else Text(m.username.take(1).uppercase(), color = ring, fontSize = (size.value * 0.4f).sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun ScoreRing(score: Int, size: Dp) {
    val t = LocalTokens.current
    val shown by animateFloatAsState(score / 100f, tween(700), label = "score")
    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(size)) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.toPx() * 0.07f
            drawArc(t.control, 0f, 360f, false, style = Stroke(w))
            drawArc(Brush.sweepGradient(listOf(BlendCoral, BlendTeal, BlendCoral)), -90f, 360f * shown, false, style = Stroke(w, cap = StrokeCap.Round))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("$score", color = t.ink, fontSize = (size.value * 0.28f).sp, fontWeight = FontWeight.Bold)
            Text("match", color = t.inkSoft, fontSize = 11.sp)
        }
    }
}

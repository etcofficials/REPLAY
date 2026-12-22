// BlendScreens.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.blend

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.extensions.toMediaItem
import com.mochyy.mochymusic.models.MediaMetadata
import com.mochyy.mochymusic.playback.queues.ListQueue
import com.mochyy.mochymusic.ui.utils.resize
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import javax.inject.Inject

const val BlendHomeRoute = "etc_blend"
const val BlendCreateRoute = "etc_blend_create"
const val BlendRoute = "etc_blend/{id}"
const val BlendJoinRoute = "etc_blend_join/{code}"
fun blendRoute(id: String) = "etc_blend/$id"
fun blendJoinRoute(code: String) = "etc_blend_join/$code"

// Blend's own look: two listeners as two discs, coral and teal, meeting in a shared lens
internal val BlendCoral = Color(0xFFFF7A59)
internal val BlendTeal = Color(0xFF35D0BA)
private val BlendPage: Color @androidx.compose.runtime.Composable get() = com.mochyy.mochymusic.etc.theme.LocalReplayTheme.current.background
private val BlendCard: Color @androidx.compose.runtime.Composable get() = com.mochyy.mochymusic.etc.theme.LocalReplayTheme.current.card
private val BlendInk: Color @androidx.compose.runtime.Composable get() = com.mochyy.mochymusic.etc.theme.LocalReplayTheme.current.ink
private val BlendInkSoft: Color @androidx.compose.runtime.Composable get() = com.mochyy.mochymusic.etc.theme.LocalReplayTheme.current.inkSoft

// ---------------------------------------------------------------------------------------------------------
// view models

@Immutable
data class BlendHomeState(
    val loading: Boolean = true,
    val blends: List<Blend> = emptyList(),
    val invitations: List<BlendInvitation> = emptyList(),
    val error: String? = null,
)

@HiltViewModel
class BlendHomeViewModel @Inject constructor(val repo: BlendRepository) : ViewModel() {
    private val _state = MutableStateFlow(BlendHomeState())
    val state: StateFlow<BlendHomeState> = _state.asStateFlow()

    fun load() {
        if (!repo.available || !repo.signedIn) {
            _state.value = BlendHomeState(loading = false)
            return
        }
        viewModelScope.launch {
            _state.value = _state.value.copy(loading = true, error = null)
            runCatching { repo.blends() to repo.invitations() }
                .onSuccess { (b, i) -> _state.value = BlendHomeState(false, b, i) }
                .onFailure { _state.value = _state.value.copy(loading = false, error = it.message) }
        }
    }

    fun respond(invitation: BlendInvitation, accept: Boolean, onJoined: (String) -> Unit) {
        viewModelScope.launch {
            runCatching { repo.respond(invitation.id, accept) }
                .onSuccess { id -> if (id != null) onJoined(id) else load() }
                .onFailure { _state.value = _state.value.copy(error = it.message) }
        }
    }
}

@Immutable
data class BlendDetailState(
    val loading: Boolean = true,
    val blend: Blend? = null,
    val members: List<BlendMember> = emptyList(),
    val tracks: List<BlendTrack> = emptyList(),
    val activity: List<BlendActivity> = emptyList(),
    val refreshing: Boolean = false,
    val status: String? = null,
    val error: String? = null,
    val gone: Boolean = false,
)

@HiltViewModel
class BlendDetailViewModel @Inject constructor(val repo: BlendRepository, saved: SavedStateHandle) : ViewModel() {
    val id: String = checkNotNull(saved["id"])
    private val _state = MutableStateFlow(BlendDetailState())
    val state: StateFlow<BlendDetailState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            load()
            // opening a Blend keeps it current: a changed taste summary goes up and the playlist rebuilds only if needed
            runCatching { repo.refresh(id, force = false) }.onSuccess { s -> if (s == "generated") load() else _state.value = _state.value.copy(status = s) }
        }
    }

    suspend fun load() {
        runCatching {
            val blend = repo.blend(id)
            if (blend == null) {
                _state.value = BlendDetailState(loading = false, gone = true)
                return
            }
            _state.value = _state.value.copy(loading = false, blend = blend, members = repo.members(id), tracks = repo.tracks(id), activity = repo.activity(id), error = null)
        }.onFailure { _state.value = _state.value.copy(loading = false, error = it.message) }
    }

    fun refresh() {
        viewModelScope.launch {
            _state.value = _state.value.copy(refreshing = true)
            runCatching { repo.refresh(id, force = true) }
                .onSuccess { s -> _state.value = _state.value.copy(status = s); load() }
                .onFailure { _state.value = _state.value.copy(error = it.message) }
            _state.value = _state.value.copy(refreshing = false)
        }
    }

    fun rename(name: String) = viewModelScope.launch { runCatching { repo.rename(id, name) }.onFailure { _state.value = _state.value.copy(error = it.message) }; load() }
    fun remove(member: BlendMember) = viewModelScope.launch { runCatching { repo.remove(id, member.userId) }.onFailure { _state.value = _state.value.copy(error = it.message) }; load() }
    fun leave(onDone: () -> Unit) = viewModelScope.launch { runCatching { repo.leave(id) }.onSuccess { onDone() }.onFailure { _state.value = _state.value.copy(error = it.message) } }

    suspend fun newCode(): String? = runCatching { repo.newCode(id) }.onFailure { _state.value = _state.value.copy(error = it.message) }.getOrNull()
    suspend fun invite(username: String): Boolean? = runCatching { repo.invite(id, username) }.onFailure { _state.value = _state.value.copy(error = it.message) }.getOrNull()
}

@HiltViewModel
class BlendJoinViewModel @Inject constructor(val repo: BlendRepository, saved: SavedStateHandle) : ViewModel() {
    val code: String = checkNotNull(saved["code"])
    private val _preview = MutableStateFlow<BlendPreview?>(null)
    val preview: StateFlow<BlendPreview?> = _preview.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()
    var busy by mutableStateOf(false)

    init {
        if (repo.available && repo.signedIn) viewModelScope.launch {
            runCatching { repo.preview(code) }.onSuccess { _preview.value = it }.onFailure { _error.value = it.message }
        }
    }

    fun join(onJoined: (String) -> Unit) = viewModelScope.launch {
        busy = true
        runCatching { repo.join(code) }.onSuccess(onJoined).onFailure { _error.value = it.message }
        busy = false
    }
}

// ---------------------------------------------------------------------------------------------------------
// shared pieces

/** two listeners as two discs meeting in a lens: the Blend mark */
@Composable
internal fun BlendMark(size: Dp, modifier: Modifier = Modifier, left: Color = BlendCoral, right: Color = BlendTeal) {
    Canvas(modifier.size(size * 1.5f, size).graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
        val r = this.size.height / 2
        drawCircle(left, r, Offset(r, r))
        drawCircle(right, r, Offset(this.size.width - r, r), blendMode = BlendMode.Screen)
    }
}

/** the way into Blend from Home and the Profile page */
@Composable
fun BlendEntryCard(compact: Boolean = false, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .then(if (compact) Modifier else Modifier.padding(horizontal = 20.dp, vertical = 14.dp))
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(BlendCard)
            .border(1.dp, androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(BlendCoral.copy(alpha = 0.5f), BlendTeal.copy(alpha = 0.5f))), RoundedCornerShape(22.dp))
            .clickable(onClick = onClick)
            .padding(18.dp),
    ) {
        BlendMark(30.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.etc_blend), color = BlendInk, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Text(stringResource(R.string.etc_blend_entry), color = BlendInkSoft, fontSize = 14.sp)
        }
        Image(painterResource(R.drawable.chevron_right_px), null, colorFilter = ColorFilter.tint(BlendInkSoft), modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun AvatarStack(members: List<BlendMember>, size: Dp) {
    Box(Modifier.height(size).width(size + (size * 0.62f) * (members.size.coerceAtMost(5) - 1).coerceAtLeast(0))) {
        members.take(5).forEachIndexed { i, m ->
            val ring = if (i % 2 == 0) BlendCoral else BlendTeal
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .offset(x = size * 0.62f * i)
                    .size(size)
                    .clip(CircleShape)
                    .background(BlendCard)
                    .border(2.dp, ring, CircleShape),
            ) {
                if (m.avatarUrl != null) {
                    AsyncImage(model = m.avatarUrl, contentDescription = m.username, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().clip(CircleShape))
                } else {
                    Text(m.username.take(1).uppercase(), color = ring, fontSize = (size.value * 0.4f).sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun ScoreRing(score: Int, size: Dp) {
    val shown by animateFloatAsState(score / 100f, tween(700), label = "blendScore")
    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(size)) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 9.dp.toPx()
            drawArc(Color.White.copy(alpha = 0.08f), 0f, 360f, false, style = Stroke(stroke))
            drawArc(
                androidx.compose.ui.graphics.Brush.sweepGradient(listOf(BlendCoral, BlendTeal, BlendCoral)),
                -90f, 360f * shown, false, style = Stroke(stroke, cap = StrokeCap.Round),
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("$score", color = BlendInk, fontSize = (size.value * 0.3f).sp, fontWeight = FontWeight.Bold)
            Text(stringResource(R.string.etc_blend_match), color = BlendInkSoft, fontSize = 12.sp)
        }
    }
}

@Composable
private fun BlendTopBar(title: String, onBack: () -> Unit, trailing: @Composable () -> Unit = {}) {
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = top + 6.dp, start = 12.dp, end = 12.dp, bottom = 6.dp)) {
        RoundButton(R.drawable.arrow_back, stringResource(R.string.etc_profile_back), onBack)
        Text(title, color = BlendInk, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = 12.dp))
        trailing()
    }
}

@Composable
private fun RoundButton(icon: Int, description: String, onClick: () -> Unit) {
    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(44.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.07f)).clickable(onClick = onClick)) {
        Image(painterResource(icon), description, colorFilter = ColorFilter.tint(BlendInk), modifier = Modifier.size(21.dp))
    }
}

@Composable
private fun PillButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, primary: Boolean = true, enabled: Boolean = true) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(50.dp)
            .clip(RoundedCornerShape(50))
            .background(
                if (primary) androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(BlendCoral, BlendTeal))
                else androidx.compose.ui.graphics.SolidColor(Color.White.copy(alpha = 0.08f)),
                alpha = if (enabled) 1f else 0.4f,
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 22.dp),
    ) { Text(text, color = if (primary) Color(0xFF14101A) else BlendInk, fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
}

private fun dateOf(iso: String?): String =
    runCatching { OffsetDateTime.parse(iso).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)) }.getOrDefault("")

private fun BlendTrack.toMediaItem() = MediaMetadata(
    id = songId,
    title = title,
    artists = song.optJSONArray("artists")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map { MediaMetadata.Artist(it.optString("id").takeIf { s -> s.isNotBlank() && s != "null" }, it.optString("name")) } }.orEmpty(),
    duration = song.optInt("duration", -1),
    thumbnailUrl = thumbnail,
    album = song.optString("album_id").takeIf { it.isNotBlank() && it != "null" }?.let { MediaMetadata.Album(it, song.optString("album_name")) },
).toMediaItem()

// ---------------------------------------------------------------------------------------------------------
// Blend home: introduction, invitations, your Blends, join with a code

@Composable
fun BlendHomeScreen(navController: NavController, viewModel: BlendHomeViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsState()
    var code by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { viewModel.load() }
    Column(Modifier.fillMaxSize().background(BlendPage)) {
        BlendTopBar(stringResource(R.string.etc_blend), onBack = { navController.navigateUp() })
        LazyColumn(contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 160.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item("intro") {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
                    BlendMark(64.dp)
                    Spacer(Modifier.height(16.dp))
                    Text(stringResource(R.string.etc_blend_intro_title), color = BlendInk, fontSize = 28.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(6.dp))
                    Text(stringResource(R.string.etc_blend_intro_body), color = BlendInkSoft, fontSize = 15.sp, lineHeight = 21.sp, textAlign = TextAlign.Center)
                }
            }
            when {
                !viewModel.repo.available -> item("na") { Note(stringResource(R.string.etc_blend_not_available)) }
                !viewModel.repo.signedIn -> item("signin") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Note(stringResource(R.string.etc_blend_sign_in))
                        PillButton(stringResource(R.string.etc_blend_open_account), { navController.navigate(com.mochyy.mochymusic.etc.account.EtcAccountRoute) }, Modifier.fillMaxWidth())
                    }
                }
                else -> {
                    item("create") { PillButton(stringResource(R.string.etc_blend_create), { navController.navigate(BlendCreateRoute) }, Modifier.fillMaxWidth()) }
                    item("code") {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = code, onValueChange = { code = it.filter(Char::isLetterOrDigit).take(12).uppercase() },
                                label = { Text(stringResource(R.string.etc_blend_have_code)) }, singleLine = true,
                                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(Modifier.width(10.dp))
                            PillButton(stringResource(R.string.etc_blend_open), { navController.navigate(blendJoinRoute(code)) }, primary = false, enabled = code.length >= 6)
                        }
                    }
                    if (state.invitations.isNotEmpty()) {
                        item("inv_h") { Section(stringResource(R.string.etc_blend_invitations)) }
                        items(state.invitations, key = { "inv" + it.id }) { inv ->
                            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(BlendCard).padding(16.dp)) {
                                Text(inv.blendName, color = BlendInk, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                                Text(stringResource(R.string.etc_blend_invited_by, inv.inviter ?: "—"), color = BlendInkSoft, fontSize = 14.sp)
                                Spacer(Modifier.height(10.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    PillButton(stringResource(R.string.etc_blend_accept), { viewModel.respond(inv, true) { navController.navigate(blendRoute(it)) } }, Modifier.weight(1f))
                                    PillButton(stringResource(R.string.etc_blend_decline), { viewModel.respond(inv, false) {} }, Modifier.weight(1f), primary = false)
                                }
                            }
                        }
                    }
                    item("yours_h") { Section(stringResource(R.string.etc_blend_yours)) }
                    if (state.loading) item("loading") { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = BlendTeal) } }
                    else if (state.blends.isEmpty()) item("empty") { Note(stringResource(R.string.etc_blend_none_yet)) }
                    items(state.blends, key = { it.id }) { b ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(BlendCard).clickable { navController.navigate(blendRoute(b.id)) }.padding(16.dp),
                        ) {
                            BlendMark(30.dp)
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(b.name, color = BlendInk, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    b.compatibility?.let { stringResource(R.string.etc_blend_card_line, it.score, it.tracks) } ?: stringResource(R.string.etc_blend_waiting_short),
                                    color = BlendInkSoft, fontSize = 13.sp,
                                )
                            }
                            Image(painterResource(R.drawable.chevron_right_px), null, colorFilter = ColorFilter.tint(BlendInkSoft), modifier = Modifier.size(20.dp))
                        }
                    }
                    state.error?.let { e -> item("err") { Note(stringResource(R.string.etc_blend_error, e)) } }
                    item("privacy") { Text(stringResource(R.string.etc_blend_privacy), color = BlendInkSoft, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 8.dp)) }
                }
            }
        }
    }
}

@Composable
private fun Section(text: String) {
    Text(text, color = BlendInk, fontSize = 19.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
}

@Composable
private fun Note(text: String) {
    Text(text, color = BlendInkSoft, fontSize = 15.sp, lineHeight = 21.sp, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(BlendCard).padding(16.dp))
}

// ---------------------------------------------------------------------------------------------------------
// create

@Composable
fun BlendCreateScreen(navController: NavController, viewModel: BlendHomeViewModel = hiltViewModel()) {
    var name by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    Column(Modifier.fillMaxSize().background(BlendPage)) {
        BlendTopBar(stringResource(R.string.etc_blend_create), onBack = { navController.navigateUp() })
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            BlendMark(52.dp)
            Text(stringResource(R.string.etc_blend_create_title), color = BlendInk, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            OutlinedTextField(value = name, onValueChange = { name = it.take(60) }, label = { Text(stringResource(R.string.etc_blend_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Text(stringResource(R.string.etc_blend_consent), color = BlendInkSoft, fontSize = 14.sp, lineHeight = 20.sp)
            error?.let { Text(stringResource(R.string.etc_blend_error, it), color = BlendCoral, fontSize = 14.sp) }
            PillButton(
                if (busy) stringResource(R.string.etc_blend_working) else stringResource(R.string.etc_blend_create_go),
                {
                    busy = true
                    scope.launch {
                        runCatching { viewModel.repo.create(name.ifBlank { "Blend" }) }
                            .onSuccess { id -> navController.popBackStack(); navController.navigate(blendRoute(id)) }
                            .onFailure { error = it.message }
                        busy = false
                    }
                },
                Modifier.fillMaxWidth(), enabled = !busy,
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------------------
// invitation acceptance

@Composable
fun BlendJoinScreen(navController: NavController, viewModel: BlendJoinViewModel = hiltViewModel()) {
    val preview by viewModel.preview.collectAsState()
    val error by viewModel.error.collectAsState()
    Column(Modifier.fillMaxSize().background(BlendPage)) {
        BlendTopBar(stringResource(R.string.etc_blend_invite_title), onBack = { navController.navigateUp() })
        Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            BlendMark(70.dp)
            when {
                !viewModel.repo.signedIn -> {
                    Note(stringResource(R.string.etc_blend_sign_in))
                    PillButton(stringResource(R.string.etc_blend_open_account), { navController.navigate(com.mochyy.mochymusic.etc.account.EtcAccountRoute) }, Modifier.fillMaxWidth())
                }
                error != null -> Note(stringResource(R.string.etc_blend_error, error!!))
                preview == null -> CircularProgressIndicator(color = BlendTeal)
                !preview!!.valid -> Note(stringResource(R.string.etc_blend_code_invalid))
                else -> {
                    val p = preview!!
                    Text(p.name.orEmpty(), color = BlendInk, fontSize = 28.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                    Text(stringResource(R.string.etc_blend_with, p.members.joinToString(", ")), color = BlendInkSoft, fontSize = 15.sp, textAlign = TextAlign.Center)
                    Text(stringResource(R.string.etc_blend_consent), color = BlendInkSoft, fontSize = 14.sp, lineHeight = 20.sp, textAlign = TextAlign.Center)
                    if (p.alreadyMember) {
                        PillButton(stringResource(R.string.etc_blend_open), { p.blendId?.let { navController.popBackStack(); navController.navigate(blendRoute(it)) } }, Modifier.fillMaxWidth())
                    } else {
                        PillButton(
                            if (viewModel.busy) stringResource(R.string.etc_blend_working) else stringResource(R.string.etc_blend_accept),
                            { viewModel.join { id -> navController.popBackStack(); navController.navigate(blendRoute(id)) } },
                            Modifier.fillMaxWidth(), enabled = !viewModel.busy,
                        )
                        PillButton(stringResource(R.string.etc_blend_decline), { navController.navigateUp() }, Modifier.fillMaxWidth(), primary = false)
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------------------
// one Blend: overview, playlist, match, people, activity, settings

private enum class BlendTab(val label: Int) { Playlist(R.string.etc_blend_tab_playlist), Match(R.string.etc_blend_tab_match), People(R.string.etc_blend_tab_people), Activity(R.string.etc_blend_tab_activity) }

@Composable
fun BlendScreen(navController: NavController, viewModel: BlendDetailViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsState()
    val connection = LocalPlayerConnection.current
    var tab by remember { mutableStateOf(BlendTab.Playlist) }
    var inviting by remember { mutableStateOf(false) }
    var settings by remember { mutableStateOf(false) }
    val blend = state.blend
    val isOwner = state.members.any { it.userId == viewModel.repo.myUserId && it.role == "owner" }

    LaunchedEffect(state.gone) { if (state.gone) navController.navigateUp() }

    Column(Modifier.fillMaxSize().background(BlendPage)) {
        BlendTopBar(blend?.name.orEmpty(), onBack = { navController.navigateUp() }) {
            RoundButton(R.drawable.settings, stringResource(R.string.etc_blend_settings)) { settings = true }
        }
        if (state.loading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = BlendTeal) }
            return@Column
        }
        LazyColumn(contentPadding = PaddingValues(bottom = 170.dp)) {
            item("head") {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
                    AvatarStack(state.members, 58.dp)
                    Spacer(Modifier.height(12.dp))
                    Text(state.members.joinToString(" + ") { it.username }, color = BlendInk, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                    Text(
                        stringResource(R.string.etc_blend_dates, dateOf(blend?.createdAt), blend?.generatedAt?.let(::dateOf) ?: "—"),
                        color = BlendInkSoft, fontSize = 13.sp, textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        PillButton(
                            stringResource(R.string.etc_blend_play),
                            {
                                val items = state.tracks.map { it.toMediaItem() }
                                if (items.isNotEmpty()) connection?.playQueue(ListQueue(title = blend?.name, items = items))
                            },
                            Modifier.weight(1f), enabled = state.tracks.isNotEmpty(),
                        )
                        PillButton(stringResource(R.string.etc_blend_invite), { inviting = true }, Modifier.weight(1f), primary = false)
                        PillButton(if (state.refreshing) "…" else stringResource(R.string.etc_blend_refresh), viewModel::refresh, primary = false, enabled = !state.refreshing)
                    }
                    state.error?.let { Text(stringResource(R.string.etc_blend_error, it), color = BlendCoral, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp)) }
                }
            }
            item("tabs") {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BlendTab.entries.forEach { t ->
                        val on = t == tab
                        Text(
                            stringResource(t.label),
                            color = if (on) Color(0xFF14101A) else BlendInk,
                            fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) BlendTeal else Color.White.copy(alpha = 0.07f)).clickable { tab = t }.padding(horizontal = 14.dp, vertical = 8.dp),
                        )
                    }
                }
            }
            item("body") {
                AnimatedContent(tab, transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(160)) }, label = "blendTab") { t ->
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        when (t) {
                            BlendTab.Playlist -> if (state.tracks.isEmpty()) {
                                Note(stringResource(if (state.members.size < 2) R.string.etc_blend_need_friend else R.string.etc_blend_waiting))
                            } else state.tracks.forEachIndexed { i, track ->
                                TrackRow(track) {
                                    // REPLAY 2.0: one song picked on its own plays first, then its own radio
                                    connection?.playSongRadio(track.toMediaItem())
                                }
                            }
                            BlendTab.Match -> MatchView(blend?.compatibility)
                            BlendTab.People -> state.members.forEach { m ->
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(BlendCard).padding(14.dp)) {
                                    AvatarStack(listOf(m), 42.dp)
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(m.username, color = BlendInk, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            (if (m.role == "owner") stringResource(R.string.etc_blend_owner) + " · " else "") + stringResource(R.string.etc_blend_joined, dateOf(m.joinedAt)),
                                            color = BlendInkSoft, fontSize = 13.sp,
                                        )
                                    }
                                    if (isOwner && m.userId != viewModel.repo.myUserId) {
                                        TextButton(onClick = { viewModel.remove(m) }) { Text(stringResource(R.string.etc_blend_remove), color = BlendCoral) }
                                    }
                                }
                            }
                            BlendTab.Activity -> if (state.activity.isEmpty()) Note(stringResource(R.string.etc_blend_no_activity)) else state.activity.forEach { a ->
                                Text(activityText(a), color = BlendInkSoft, fontSize = 14.sp, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    if (inviting) InviteDialog(viewModel, onDismiss = { inviting = false })
    if (settings && blend != null) SettingsDialog(
        name = blend.name, isOwner = isOwner,
        onRename = { viewModel.rename(it); settings = false },
        onLeave = { viewModel.leave { navController.navigateUp() }; settings = false },
        onDismiss = { settings = false },
    )
}

@Composable
private fun TrackRow(track: BlendTrack, onClick: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(vertical = 6.dp)) {
        AsyncImage(model = track.thumbnail?.resize(160, 160), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(52.dp).clip(RoundedCornerShape(10.dp)).background(BlendCard))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(track.title, color = BlendInk, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(track.artist, color = BlendInkSoft, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        val (label, color) = when (track.reason) {
            "shared" -> stringResource(R.string.etc_blend_reason_shared) to BlendTeal
            "shared_artist" -> stringResource(R.string.etc_blend_reason_artist, track.via.firstOrNull().orEmpty()) to BlendCoral
            else -> stringResource(R.string.etc_blend_reason_pick, track.via.firstOrNull().orEmpty()) to BlendInkSoft
        }
        Text(label, color = color, fontSize = 11.sp, maxLines = 1, modifier = Modifier.clip(RoundedCornerShape(50)).border(1.dp, color.copy(alpha = 0.5f), RoundedCornerShape(50)).padding(horizontal = 8.dp, vertical = 3.dp))
    }
}

@Composable
private fun MatchView(c: BlendCompatibility?) {
    if (c == null) {
        Note(stringResource(R.string.etc_blend_waiting))
        return
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(BlendCard).padding(20.dp)) {
        ScoreRing(c.score, 150.dp)
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            Stat("${c.artistOverlap}%", stringResource(R.string.etc_blend_artist_overlap))
            Stat("${c.songOverlap}%", stringResource(R.string.etc_blend_song_overlap))
            Stat("${c.sharedSongs}", stringResource(R.string.etc_blend_shared_songs))
        }
        if (c.commonArtists.isNotEmpty()) {
            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.etc_blend_common_artists), color = BlendInk, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(c.commonArtists.joinToString(" · "), color = BlendInkSoft, fontSize = 14.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
        }
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.etc_blend_basis), color = BlendInkSoft, fontSize = 13.sp, lineHeight = 18.sp, textAlign = TextAlign.Center)
    }
}

@Composable
private fun Stat(value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, color = BlendInk, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text(label, color = BlendInkSoft, fontSize = 12.sp, textAlign = TextAlign.Center)
    }
}

@Composable
private fun activityText(a: BlendActivity): String {
    val who = a.actor ?: "—"
    val day = dateOf(a.at)
    return when (a.kind) {
        "created" -> stringResource(R.string.etc_blend_act_created, who, day)
        "joined" -> stringResource(R.string.etc_blend_act_joined, who, day)
        "left" -> stringResource(R.string.etc_blend_act_left, who, day)
        "removed" -> stringResource(R.string.etc_blend_act_removed, a.detail ?: "—", day)
        "refreshed" -> stringResource(R.string.etc_blend_act_refreshed, a.detail ?: "0", day)
        "renamed" -> stringResource(R.string.etc_blend_act_renamed, a.detail ?: "", day)
        else -> stringResource(R.string.etc_blend_act_invited, who, day)
    }
}

@Composable
private fun InviteDialog(viewModel: BlendDetailViewModel, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var code by remember { mutableStateOf<String?>(null) }
    var username by remember { mutableStateOf("") }
    var note by remember { mutableStateOf<String?>(null) }
    val copied = stringResource(R.string.etc_blend_code_copied)
    val sent = stringResource(R.string.etc_blend_invite_sent)
    val unknown = stringResource(R.string.etc_blend_invite_unknown)
    LaunchedEffect(Unit) { code = viewModel.newCode() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.etc_blend_invite)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.etc_blend_code_label))
                AnimatedContent(code, label = "blendCode") { c ->
                    Text(c ?: "…", fontSize = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = 4.sp, color = BlendTeal)
                }
                Text(stringResource(R.string.etc_blend_code_note), fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(enabled = code != null, onClick = {
                        context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("REPLAY Blend", code))
                        Toast.makeText(context, copied, Toast.LENGTH_SHORT).show()
                    }) { Text(stringResource(R.string.etc_blend_copy)) }
                    TextButton(enabled = code != null, onClick = {
                        val text = context.getString(R.string.etc_blend_share_text, code, "replay://blend/$code")
                        context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))
                    }) { Text(stringResource(R.string.etc_blend_share)) }
                }
                OutlinedTextField(value = username, onValueChange = { username = it.take(24) }, label = { Text(stringResource(R.string.etc_blend_invite_username)) }, singleLine = true)
                note?.let { Text(it, fontSize = 13.sp) }
            }
        },
        confirmButton = {
            TextButton(enabled = username.length >= 3, onClick = {
                scope.launch { note = when (viewModel.invite(username)) { true -> sent; false -> unknown; null -> null } }
            }) { Text(stringResource(R.string.etc_blend_send_invite)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.etc_cancel)) } },
    )
}

@Composable
private fun SettingsDialog(name: String, isOwner: Boolean, onRename: (String) -> Unit, onLeave: () -> Unit, onDismiss: () -> Unit) {
    var newName by remember { mutableStateOf(name) }
    var confirmLeave by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.etc_blend_settings)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (isOwner) OutlinedTextField(value = newName, onValueChange = { newName = it.take(60) }, label = { Text(stringResource(R.string.etc_blend_name)) }, singleLine = true)
                Text(stringResource(R.string.etc_blend_settings_privacy), fontSize = 13.sp)
                TextButton(onClick = { if (confirmLeave) onLeave() else confirmLeave = true }) {
                    Text(stringResource(if (confirmLeave) R.string.etc_blend_leave_confirm else R.string.etc_blend_leave), color = BlendCoral)
                }
            }
        },
        confirmButton = { if (isOwner) TextButton(enabled = newName.isNotBlank() && newName != name, onClick = { onRename(newName.trim()) }) { Text(stringResource(R.string.etc_confirm)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.etc_cancel)) } },
    )
}

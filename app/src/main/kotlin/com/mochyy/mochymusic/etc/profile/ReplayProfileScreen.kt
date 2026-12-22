// ReplayProfileScreen.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.profile

import com.mochyy.mochymusic.ui.component.navigateToTab
import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalPlayerAwareWindowInsets
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.ProfileCardNumberKey
import com.mochyy.mochymusic.constants.ProfileJoinedEpochDayKey
import com.mochyy.mochymusic.constants.ProfilePicUriKey
import com.mochyy.mochymusic.constants.UsernameKey
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.db.entities.Artist
import com.mochyy.mochymusic.etc.EtcProfileAboutKey
import com.mochyy.mochymusic.etc.EtcProfileBirthDateKey
import com.mochyy.mochymusic.etc.EtcProfileLocationKey
import com.mochyy.mochymusic.etc.EtcProfileShowDetailsKey
import com.mochyy.mochymusic.etc.account.UsernameRules
import com.mochyy.mochymusic.etc.art.Leaf
import com.mochyy.mochymusic.etc.art.LeafCluster
import com.mochyy.mochymusic.etc.art.LeafKind
import com.mochyy.mochymusic.etc.art.edgeSweep
import com.mochyy.mochymusic.etc.art.rememberSwayClock
import com.mochyy.mochymusic.etc.perf.MotionLevel
import com.mochyy.mochymusic.etc.perf.rememberMotionLevel
import com.mochyy.mochymusic.etc.player.ReplayWordmark
import com.mochyy.mochymusic.ui.screens.Screens
import com.mochyy.mochymusic.utils.rememberPreference
import com.mochyy.mochymusic.viewmodels.UserProfileViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.Period
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import javax.inject.Inject

/** the person's own profile page */
const val ReplayProfileRoute = "etc_profile"

// the profile's own cinematic palette: midnight, warm copper light, autumn leaves
private val Midnight = Color(0xFF0D0E13)
private val Card = Color(0xFF17181F)
private val Copper = Color(0xFFF2B27A)
private val Ink = Color(0xFFF4EFEA)
private val InkSoft = Color(0xFFB4ADA6)
private val Hair = Color.White.copy(alpha = 0.08f)

/** the time range the listening stats cover */
enum class StatsRange(val days: Long?, val label: Int) {
    Week(7, R.string.etc_profile_range_week),
    Month(30, R.string.etc_profile_range_month),
    All(null, R.string.etc_profile_range_all),
}

/** listening in a range, counted from this phone's play history: plays, different songs, time, plays per day */
@Immutable
data class RangeStats(val plays: Int, val songs: Int, val playMs: Long, val daily: List<Int>)

/**
 * The profile's listening stats, from the play history (the event table) for the chosen range. Plays are stored in
 * local wall-clock time, so ranges and days are worked out the same way. Top artists use the existing query. Nothing
 * is estimated: an empty history shows an empty state.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ProfileStatsViewModel @Inject constructor(private val database: MusicDatabase) : ViewModel() {
    val range = MutableStateFlow(StatsRange.All)

    val stats: StateFlow<RangeStats?> = range
        .mapLatest { load(it) }
        .flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val topArtists: StateFlow<List<Artist>> = range
        .flatMapLatest { database.mostPlayedArtists(fromTimeStamp = since(it), limit = 15) }
        // the catalogue can give one artist more than one id (a channel and an artist page): each artist once, at its top place
        .map { list -> list.distinctBy { com.etclabs.replay.intel.Languages.keyOf(it.artist.name) }.take(5) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private fun since(r: StatsRange): Long = r.days?.let { LocalDateTime.now().minusDays(it).toInstant(ZoneOffset.UTC).toEpochMilli() } ?: 0L

    private fun load(r: StatsRange): RangeStats {
        val db = database.openHelper.readableDatabase
        val from = since(r)
        val (plays, songs, ms) = db.query(
            "SELECT COUNT(*), COUNT(DISTINCT songId), COALESCE(SUM(playTime), 0) FROM event WHERE timestamp >= ?",
            arrayOf<Any>(from),
        ).use { c -> if (c.moveToFirst()) Triple(c.getInt(0), c.getInt(1), c.getLong(2)) else Triple(0, 0, 0L) }
        // plays per day over the last week (or month, for Month and All Time)
        val days = if (r == StatsRange.Week) 7 else 30
        val today = LocalDateTime.now().toInstant(ZoneOffset.UTC).toEpochMilli() / DayMs
        val counts = db.query(
            "SELECT timestamp / $DayMs AS d, COUNT(*) FROM event WHERE timestamp >= ? GROUP BY d",
            arrayOf<Any>((today - days + 1) * DayMs),
        ).use { c -> buildMap { while (c.moveToNext()) put(c.getLong(0), c.getInt(1)) } }
        return RangeStats(plays, songs, ms, (0 until days).map { counts[today - days + 1 + it] ?: 0 })
    }

    private companion object {
        const val DayMs = 86_400_000L
    }
}

/** maple leaves at the top right, and a few low on the left */
private val ProfileLeaves = listOf(
    Leaf(0.88f, 0.22f, 46.dp, -40f, LeafKind.Maple, Color(0xFFFF8A4C), Color(0xFF9C2E1C), 0.00f, 6f),
    Leaf(0.95f, 0.34f, 38.dp, 20f, LeafKind.Maple, Color(0xFFF7A35C), Color(0xFFA2421F), 0.27f, 7f),
    Leaf(0.80f, 0.36f, 34.dp, -75f, LeafKind.Maple, Color(0xFFE5643A), Color(0xFF7E2416), 0.55f, 5f),
    Leaf(0.98f, 0.12f, 42.dp, -10f, LeafKind.Maple, Color(0xFFFFB067), Color(0xFFB0501F), 0.80f, 6f),
    Leaf(0.70f, 0.20f, 28.dp, -55f, LeafKind.Maple, Color(0xFFF08C4A), Color(0xFF8F361B), 0.15f, 8f),
)

/**
 * REPLAY's profile page (ETC Labs' design), its own place, opened from the avatar anywhere in the app: back, the
 * wordmark and a menu; the picture large in a slowly turning copper ring, with maple leaves drifting at the top right;
 * the username, the REPLAY ID with a copy button and Edit Profile; the optional details only when the person turns them
 * on; the listening stats for this week, this month or all time (plays, hours, liked songs, playlists, top artists and
 * a plays-per-day trend), all from the real history; Blend; About Me.
 *
 * It opens in sequence: the picture first, then the name and ID, then the stats. Edits are kept on this phone; with an
 * ETC Account the username is the account's, so only the account can change it.
 */
@Composable
fun ReplayProfileScreen(
    navController: NavController,
    viewModel: UserProfileViewModel = hiltViewModel(),
    stats: ProfileStatsViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val (username, setUsername) = rememberPreference(UsernameKey, "")
    val (picture, setPicture) = rememberPreference(ProfilePicUriKey, "")
    val (replayId) = rememberPreference(ProfileCardNumberKey, "")
    val (joined) = rememberPreference(ProfileJoinedEpochDayKey, -1L)
    val (birth, setBirth) = rememberPreference(EtcProfileBirthDateKey, "")
    val (location, setLocation) = rememberPreference(EtcProfileLocationKey, "")
    val (about, setAbout) = rememberPreference(EtcProfileAboutKey, "")
    val (showDetails, setShowDetails) = rememberPreference(EtcProfileShowDetailsKey, false)
    val liked by viewModel.likedCount.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val range by stats.range.collectAsStateWithLifecycle()
    val rangeStats by stats.stats.collectAsStateWithLifecycle()
    val topArtists by stats.topArtists.collectAsStateWithLifecycle()
    val account = remember(context) {
        dagger.hilt.android.EntryPointAccessors.fromApplication(context.applicationContext, com.mochyy.mochymusic.etc.account.EtcEntryPoint::class.java).etcAccount()
    }
    val session by account.session.collectAsStateWithLifecycle()
    val motion = rememberMotionLevel()
    var editing by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var uncropped by remember { mutableStateOf<android.net.Uri?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { if (it != null) uncropped = it }
    val copied = stringResource(R.string.etc_profile_id_copied)
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottom = LocalPlayerAwareWindowInsets.current.asPaddingValues().calculateBottomPadding()
    val birthDate = runCatching { LocalDate.parse(birth) }.getOrNull()
    var entered by rememberSaveable { mutableStateOf(false) }
    val opening = remember { Animatable(if (entered || motion == MotionLevel.Minimal) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (opening.value < 1f) opening.animateTo(1f, tween(if (motion == MotionLevel.Full) 1_100 else 600, easing = FastOutSlowInEasing))
        entered = true
    }
    val copyId = {
        context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("REPLAY ID", "USR#$replayId"))
        Toast.makeText(context, copied, Toast.LENGTH_SHORT).show()
    }

    com.mochyy.mochymusic.ui.screens.setup.PhotoCropperContainer(
        uri = uncropped,
        onDone = {
            setPicture(it.toString())
            uncropped = null
        },
        onCancel = { uncropped = null },
        onSelectNewImage = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
    ) {
        Box(Modifier.fillMaxSize().background(Midnight)) {
            // the cinematic backdrop: dark folds of colour with thin copper lines along their edges, drawn once
            Canvas(Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                drawRect(Brush.radialGradient(listOf(Copper.copy(alpha = 0.10f), Color.Transparent), center = Offset(w * 0.5f, h * 0.12f), radius = w * 0.8f))
                val fold = Path().apply { moveTo(0f, h * 0.05f); cubicTo(w * 0.25f, h * 0.02f, w * 0.30f, h * 0.20f, 0f, h * 0.30f); close() }
                drawPath(fold, Brush.linearGradient(listOf(Color(0xFF1F2029), Color.Transparent)))
                edgeSweep(Copper.copy(alpha = 0.35f), 0.30f, 0.06f)
                edgeSweep(Copper.copy(alpha = 0.22f), 0.97f, 0.90f)
            }
            LeafCluster(
                ProfileLeaves,
                Modifier.fillMaxWidth().height(top + 260.dp).graphicsLayer { alpha = stage(opening.value, 0, 0.5f) },
            )
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(top = top + 8.dp, bottom = bottom + 28.dp, start = 20.dp, end = 20.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    RoundIcon(R.drawable.arrow_back, stringResource(R.string.etc_profile_back)) { navController.navigateUp() }
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { ReplayWordmark(Modifier.height(20.dp), lit = Copper) }
                    Box {
                        RoundIcon(R.drawable.more_horiz, stringResource(R.string.etc_profile_more)) { menuOpen = true }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(text = { Text(stringResource(R.string.etc_profile_settings)) }, onClick = { menuOpen = false; navController.popBackStack(); navController.navigateToTab(Screens.Settings.route) })
                            DropdownMenuItem(text = { Text(stringResource(R.string.etc_profile_full_stats)) }, onClick = { menuOpen = false; navController.navigate("stats") })
                            if (replayId.isNotBlank()) DropdownMenuItem(text = { Text(stringResource(R.string.etc_profile_copy_id)) }, onClick = { menuOpen = false; copyId() })
                        }
                    }
                }
                Spacer(Modifier.height(18.dp))
                // the picture, the first thing to arrive
                Box(contentAlignment = Alignment.BottomEnd, modifier = Modifier.staged(opening, 0, scaleFrom = 0.85f)) {
                    AvatarRing(picture) { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                }
                Spacer(Modifier.height(16.dp))
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.staged(opening, 2)) {
                    Text(
                        (session?.name ?: username).ifBlank { stringResource(R.string.etc_home_listener) },
                        color = Ink, fontSize = 40.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    if (replayId.isNotBlank()) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                            Text(stringResource(R.string.etc_profile_label), color = InkSoft, fontSize = 14.sp, letterSpacing = 1.5.sp)
                            Spacer(Modifier.width(10.dp))
                            Text("USR#$replayId", color = Ink.copy(alpha = 0.85f), fontSize = 15.sp)
                            Spacer(Modifier.width(8.dp))
                            Image(
                                painterResource(R.drawable.content_copy), stringResource(R.string.etc_profile_copy_id), colorFilter = ColorFilter.tint(InkSoft),
                                modifier = Modifier.size(32.dp).clip(CircleShape).clickable { copyId() }.padding(6.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Brush.horizontalGradient(listOf(Color(0xFFF7C79B), Copper)))
                            .clickable { editing = true }
                            .padding(horizontal = 26.dp, vertical = 12.dp),
                    ) {
                        Image(painterResource(R.drawable.edit), null, colorFilter = ColorFilter.tint(Color(0xFF1A1210)), modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(stringResource(R.string.etc_profile_edit), color = Color(0xFF1A1210), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                // the optional details, only when the person chose to show them (and has given any)
                if (showDetails && (birthDate != null || location.isNotBlank())) {
                    Spacer(Modifier.height(20.dp))
                    Row(Modifier.fillMaxWidth().staged(opening, 3).clip(RoundedCornerShape(22.dp)).background(Card).border(1.dp, Hair, RoundedCornerShape(22.dp)).padding(vertical = 16.dp)) {
                        if (birthDate != null) {
                            Detail(R.drawable.etc_calendar, birthDate.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)), stringResource(R.string.etc_profile_birth), Modifier.weight(1f))
                            Detail(R.drawable.person, Period.between(birthDate, LocalDate.now()).years.toString(), stringResource(R.string.etc_profile_age), Modifier.weight(1f))
                        }
                        if (location.isNotBlank()) Detail(R.drawable.location_on, location, stringResource(R.string.etc_profile_location), Modifier.weight(1f))
                    }
                }

                // listening stats
                Spacer(Modifier.height(24.dp))
                Column(Modifier.staged(opening, 4)) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Image(painterResource(R.drawable.stats), null, colorFilter = ColorFilter.tint(Copper), modifier = Modifier.size(24.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(stringResource(R.string.etc_profile_stats), color = Ink, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(10.dp))
                    RangeTabs(range) { stats.range.value = it }
                    Spacer(Modifier.height(12.dp))
                    val s = rangeStats
                    AnimatedContent(targetState = s, transitionSpec = { fadeIn(tween(240)) togetherWith fadeOut(tween(160)) }, label = "stats") { now ->
                        Column {
                            if (now != null && now.plays == 0) {
                                EmptyStats(range)
                            } else {
                                TotalCard(now?.plays ?: 0, (now?.playMs ?: 0L) / 3_600_000L)
                                Spacer(Modifier.height(12.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Stat(R.drawable.music_note, (now?.songs ?: 0).toString(), stringResource(R.string.etc_profile_different_songs), Color(0xFFD9A066), Modifier.weight(1f))
                                    Stat(R.drawable.history, hoursMinutesText(now?.playMs ?: 0L), stringResource(R.string.etc_profile_time), Color(0xFFA9A0C8), Modifier.weight(1f))
                                }
                                if (now != null && now.daily.count { it > 0 } >= 3) {
                                    Spacer(Modifier.height(12.dp))
                                    TrendCard(now.daily)
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Stat(R.drawable.favorite_border, liked.toString(), stringResource(R.string.etc_profile_liked), Color(0xFFE56B6B), Modifier.weight(1f).clickable { navController.navigate("auto_playlist/liked") })
                        Stat(R.drawable.queue_music, (playlists?.size ?: 0).toString(), stringResource(R.string.etc_home_playlists), Color(0xFF8FC59B), Modifier.weight(1f).clickable { navController.navigate("library/playlists") })
                    }
                    if (topArtists.isNotEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        TopArtistsCard(topArtists) { navController.navigate("artist/${it.id}") }
                    }
                }
                Spacer(Modifier.height(12.dp))
                com.mochyy.mochymusic.etc.blend.BlendEntryCard(compact = true) { navController.navigate(com.mochyy.mochymusic.etc.blend.BlendHomeRoute) }
                Spacer(Modifier.height(12.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Card).border(1.dp, Hair, RoundedCornerShape(22.dp)).clickable { editing = true }.padding(18.dp),
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(44.dp).clip(CircleShape).background(Copper.copy(alpha = 0.15f))) {
                        Image(painterResource(R.drawable.info), null, colorFilter = ColorFilter.tint(Copper), modifier = Modifier.size(22.dp))
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.etc_profile_about), color = Ink, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                        Text(about.ifBlank { stringResource(R.string.etc_profile_about_empty) }, color = InkSoft, fontSize = 14.sp)
                    }
                    Image(painterResource(R.drawable.edit), null, colorFilter = ColorFilter.tint(InkSoft), modifier = Modifier.size(20.dp))
                }
            }
        }
    }

    if (editing) {
        EditProfileDialog(
            username = session?.name ?: username, usernameLocked = session != null,
            birth = birth, location = location, about = about, showDetails = showDetails,
            onDismiss = { editing = false },
            onSave = { u, b, l, a, show ->
                if (session == null && UsernameRules.check(u) == null) setUsername(u.trim())
                setBirth(b); setLocation(l.trim()); setAbout(a.trim()); setShowDetails(show)
                editing = false
            },
        )
    }
}

// ---- motion ------------------------------------------------------------------------------------------

private fun stage(p: Float, index: Int, length: Float = 0.4f): Float = ((p - index * 0.1f) / length).coerceIn(0f, 1f)

private fun Modifier.staged(opening: Animatable<Float, androidx.compose.animation.core.AnimationVector1D>, index: Int, scaleFrom: Float = 1f): Modifier = graphicsLayer {
    val p = stage(opening.value, index)
    val eased = 1f - (1f - p) * (1f - p)
    alpha = eased
    translationY = (1f - eased) * 22.dp.toPx()
    if (scaleFrom != 1f) {
        val s = scaleFrom + (1f - scaleFrom) * eased
        scaleX = s
        scaleY = s
    }
}

// ---- pieces ------------------------------------------------------------------------------------------

/** the picture in a copper ring whose bright arc turns slowly (only while the page is in front), with the pencil */
@Composable
private fun AvatarRing(picture: String, onEditPhoto: () -> Unit) {
    val clock = rememberSwayClock(periodMs = 12_000)
    Box(contentAlignment = Alignment.BottomEnd) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(188.dp)
                // its own layer: the turning arc redraws only the ring, not the page under the glass bars
                .graphicsLayer { }
                .drawBehind {
                    val turn = (clock?.value ?: 0f) * 360f
                    drawCircle(Copper.copy(alpha = 0.18f), radius = size.minDimension / 2f, style = Stroke(2.dp.toPx()))
                    drawArc(
                        Brush.sweepGradient(listOf(Color.Transparent, Copper, Color(0xFFFFE0C2), Color.Transparent)),
                        startAngle = 200f + turn, sweepAngle = 140f, useCenter = false,
                        style = Stroke(3.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round),
                    )
                    drawCircle(Brush.radialGradient(listOf(Copper.copy(alpha = 0.16f), Color.Transparent)), radius = size.minDimension * 0.62f)
                },
        ) {
            AsyncImage(
                model = picture.takeIf { it.isNotBlank() }?.let { if (it.contains("://")) it else "file://$it" },
                contentDescription = null,
                contentScale = ContentScale.Crop,
                placeholder = painterResource(R.drawable.person),
                error = painterResource(R.drawable.person),
                modifier = Modifier.size(168.dp).clip(CircleShape).background(Card),
            )
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .padding(end = 10.dp, bottom = 10.dp)
                .size(46.dp)
                .clip(CircleShape)
                .background(Color(0xFF221D1B))
                .border(1.5.dp, Copper, CircleShape)
                .clickable(onClick = onEditPhoto),
        ) { Image(painterResource(R.drawable.edit), stringResource(R.string.etc_profile_change_photo), colorFilter = ColorFilter.tint(Ink), modifier = Modifier.size(20.dp)) }
    }
}

@Composable
private fun RangeTabs(selected: StatsRange, onSelect: (StatsRange) -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(Card).border(1.dp, Hair, RoundedCornerShape(50)).padding(4.dp)) {
        StatsRange.entries.forEach { r ->
            val on = r == selected
            val fill by androidx.compose.animation.animateColorAsState(if (on) Copper.copy(alpha = 0.9f) else Color.Transparent, tween(220), label = "rangeFill")
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.weight(1f).height(36.dp).clip(RoundedCornerShape(50)).background(fill).clickable { onSelect(r) },
            ) { Text(stringResource(r.label), color = if (on) Color(0xFF1A1210) else InkSoft, fontSize = 14.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal) }
        }
    }
}

/** plays and hours, on a dusk scene drawn at the right */
@Composable
private fun TotalCard(plays: Int, hours: Long) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(150.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(Card)
            .border(1.dp, Hair, RoundedCornerShape(24.dp))
            .drawBehind {
                val w = size.width
                val h = size.height
                val sky = Path().apply { moveTo(w * 0.5f, h); lineTo(w * 0.66f, 0f); lineTo(w, 0f); lineTo(w, h); close() }
                drawPath(sky, Brush.verticalGradient(listOf(Color(0xFF2A2235), Color(0xFFB8735A), Color(0xFF3A2A35))))
                drawCircle(Color(0xFFFFC9A0), radius = h * 0.16f, center = Offset(w * 0.82f, h * 0.52f))
                val hills = Path().apply { moveTo(w * 0.56f, h); lineTo(w * 0.7f, h * 0.6f); lineTo(w * 0.8f, h * 0.74f); lineTo(w * 0.9f, h * 0.55f); lineTo(w, h * 0.7f); lineTo(w, h); close() }
                drawPath(hills, Color(0xFF231C27))
                // a row of pines along the bottom
                for (i in 0..7) {
                    val x = w * (0.6f + i * 0.055f)
                    val t = Path().apply { moveTo(x, h * 0.72f); lineTo(x - h * 0.06f, h); lineTo(x + h * 0.06f, h); close() }
                    drawPath(t, Color(0xFF130F16))
                }
            }
            .padding(20.dp),
    ) {
        Column(Modifier.align(Alignment.CenterStart)) {
            Text(stringResource(R.string.etc_profile_total), color = Ink, fontSize = 15.sp)
            Row(verticalAlignment = Alignment.Bottom) {
                Text(plays.toString(), color = Ink, fontSize = 44.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.etc_profile_plays), color = InkSoft, fontSize = 16.sp, modifier = Modifier.padding(bottom = 9.dp))
            }
            Row(verticalAlignment = Alignment.Bottom) {
                Text(hours.toString(), color = Ink, fontSize = 44.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.etc_profile_hours), color = InkSoft, fontSize = 16.sp, modifier = Modifier.padding(bottom = 9.dp))
            }
        }
    }
}

/** plays per day, as bars, for the chosen range (shown only once at least three days have plays) */
@Composable
private fun TrendCard(daily: List<Int>) {
    val max = (daily.maxOrNull() ?: 1).coerceAtLeast(1)
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Card).border(1.dp, Hair, RoundedCornerShape(22.dp)).padding(16.dp)) {
        Text(stringResource(R.string.etc_profile_trend, daily.size), color = InkSoft, fontSize = 13.sp)
        Spacer(Modifier.height(10.dp))
        Canvas(Modifier.fillMaxWidth().height(56.dp)) {
            val gap = 3.dp.toPx()
            val bw = (size.width - gap * (daily.size - 1)) / daily.size
            daily.forEachIndexed { i, v ->
                val bh = (v / max.toFloat()) * size.height
                drawRoundRect(
                    if (v == 0) Color.White.copy(alpha = 0.06f) else Copper.copy(alpha = 0.45f + 0.55f * v / max),
                    topLeft = Offset(i * (bw + gap), size.height - bh.coerceAtLeast(2.dp.toPx())),
                    size = Size(bw, bh.coerceAtLeast(2.dp.toPx())),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(bw / 2),
                )
            }
        }
    }
}

@Composable
private fun TopArtistsCard(artists: List<Artist>, onOpen: (Artist) -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Card).border(1.dp, Hair, RoundedCornerShape(22.dp)).padding(16.dp)) {
        Text(stringResource(R.string.etc_profile_top_artists), color = Ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(10.dp))
        artists.forEachIndexed { i, a ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onOpen(a) }.padding(vertical = 6.dp)) {
                Text("${i + 1}", color = Copper, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(22.dp))
                AsyncImage(model = a.artist.thumbnailUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(38.dp).clip(CircleShape).background(Midnight))
                Spacer(Modifier.width(12.dp))
                Text(a.artist.name, color = Ink, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text(stringResource(R.string.etc_home_songs, a.songCount), color = InkSoft, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun EmptyStats(range: StatsRange) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Card).border(1.dp, Hair, RoundedCornerShape(22.dp)).padding(20.dp)) {
        Text(stringResource(R.string.etc_profile_stats_empty_title), color = Ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Text(
            stringResource(if (range == StatsRange.All) R.string.etc_profile_stats_empty else R.string.etc_profile_stats_empty_range),
            color = InkSoft, fontSize = 14.sp, lineHeight = 19.sp, modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
private fun hoursMinutesText(ms: Long): String {
    val minutes = ms / 60_000L
    return stringResource(R.string.etc_profile_hm, (minutes / 60).toInt(), (minutes % 60).toInt())
}

@Composable
private fun RoundIcon(icon: Int, description: String, onClick: () -> Unit) {
    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(48.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.06f)).clickable(onClick = onClick)) {
        Image(painterResource(icon), description, colorFilter = ColorFilter.tint(Ink), modifier = Modifier.size(22.dp))
    }
}

@Composable
private fun Detail(icon: Int, value: String, label: String, modifier: Modifier) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = modifier.padding(horizontal = 6.dp)) {
        Image(painterResource(icon), null, colorFilter = ColorFilter.tint(Ink), modifier = Modifier.size(24.dp))
        Spacer(Modifier.height(8.dp))
        Text(value, color = Ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(label, color = InkSoft, fontSize = 13.sp, maxLines = 1)
    }
}

@Composable
private fun Stat(icon: Int, value: String, label: String, tint: Color, modifier: Modifier) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier.clip(RoundedCornerShape(22.dp)).background(Card).border(1.dp, Hair, RoundedCornerShape(22.dp)).padding(16.dp)) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(tint.copy(alpha = 0.18f))) {
            Image(painterResource(icon), null, colorFilter = ColorFilter.tint(tint), modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column {
            Text(value, color = Ink, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            Text(label, color = InkSoft, fontSize = 13.sp, maxLines = 1)
        }
    }
}

@Composable
private fun EditProfileDialog(
    username: String, usernameLocked: Boolean, birth: String, location: String, about: String, showDetails: Boolean,
    onDismiss: () -> Unit, onSave: (String, String, String, String, Boolean) -> Unit,
) {
    var u by remember { mutableStateOf(username) }
    var b by remember { mutableStateOf(birth) }
    var l by remember { mutableStateOf(location) }
    var a by remember { mutableStateOf(about) }
    var show by remember { mutableStateOf(showDetails) }
    val birthOk = b.isBlank() || runCatching { LocalDate.parse(b).isBefore(LocalDate.now()) }.getOrDefault(false)
    val nameOk = usernameLocked || UsernameRules.check(u) == null
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.etc_profile_edit)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = u, onValueChange = { if (!usernameLocked) u = it.take(24) }, readOnly = usernameLocked,
                    label = { Text(stringResource(R.string.etc_acc_username)) }, singleLine = true, isError = !nameOk,
                    supportingText = { Text(stringResource(if (usernameLocked) R.string.etc_profile_name_account else R.string.etc_username_rules)) },
                )
                OutlinedTextField(value = a, onValueChange = { a = it.take(200) }, label = { Text(stringResource(R.string.etc_profile_about)) })
                OutlinedTextField(value = b, onValueChange = { b = it.take(10) }, label = { Text(stringResource(R.string.etc_profile_birth_hint)) }, singleLine = true, isError = !birthOk,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                OutlinedTextField(value = l, onValueChange = { l = it.take(60) }, label = { Text(stringResource(R.string.etc_profile_location)) }, singleLine = true)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.etc_profile_show_details), modifier = Modifier.weight(1f))
                    Switch(checked = show, onCheckedChange = { show = it })
                }
                Text(stringResource(R.string.etc_profile_private_note), style = androidx.compose.material3.MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(enabled = nameOk && birthOk, onClick = { onSave(u, b, l, a, show) }) { Text(stringResource(R.string.etc_confirm)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.etc_cancel)) } },
    )
}

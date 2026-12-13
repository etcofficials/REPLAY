// ReplayProfileScreen.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.profile

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.Stroke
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
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalArtworkColor
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.ProfileCardNumberKey
import com.mochyy.mochymusic.constants.ProfileJoinedEpochDayKey
import com.mochyy.mochymusic.constants.ProfilePicUriKey
import com.mochyy.mochymusic.constants.UsernameKey
import com.mochyy.mochymusic.etc.EtcProfileAboutKey
import com.mochyy.mochymusic.etc.EtcProfileBirthDateKey
import com.mochyy.mochymusic.etc.EtcProfileLocationKey
import com.mochyy.mochymusic.etc.account.UsernameRules
import com.mochyy.mochymusic.etc.player.ReplayWordmark
import com.mochyy.mochymusic.ui.screens.Screens
import com.mochyy.mochymusic.ui.theme.ArtworkPalette
import com.mochyy.mochymusic.utils.rememberPreference
import com.mochyy.mochymusic.viewmodels.UserProfileViewModel
import java.time.LocalDate
import java.time.Period
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** the person's own profile page */
const val ReplayProfileRoute = "etc_profile"

private val Page: Color @androidx.compose.runtime.Composable get() = com.mochyy.mochymusic.etc.theme.LocalReplayTheme.current.background
private val CardBg: Color @androidx.compose.runtime.Composable get() = com.mochyy.mochymusic.etc.theme.LocalReplayTheme.current.card
private val Ink: Color @androidx.compose.runtime.Composable get() = com.mochyy.mochymusic.etc.theme.LocalReplayTheme.current.ink
private val InkSoft: Color @androidx.compose.runtime.Composable get() = com.mochyy.mochymusic.etc.theme.LocalReplayTheme.current.inkSoft

/**
 * REPLAY's profile page, after ETC Labs' design: the picture (tap the pencil to change it), the username, the REPLAY ID
 * with a copy button, Edit Profile, the optional details (date of birth, age worked out from it, location), the
 * listening stats from the real history (songs and hours, liked songs, playlists) and About Me. Nothing here
 * recommends music. Everything is on this phone; the optional details stay here even with REPLAY Cloud on.
 */
@Composable
fun ReplayProfileScreen(navController: NavController, viewModel: UserProfileViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val (username, setUsername) = rememberPreference(UsernameKey, "")
    val (picture, setPicture) = rememberPreference(ProfilePicUriKey, "")
    val (replayId) = rememberPreference(ProfileCardNumberKey, "")
    val (joined) = rememberPreference(ProfileJoinedEpochDayKey, -1L)
    val (birth, setBirth) = rememberPreference(EtcProfileBirthDateKey, "")
    val (location, setLocation) = rememberPreference(EtcProfileLocationKey, "")
    val (about, setAbout) = rememberPreference(EtcProfileAboutKey, "")
    val listens by viewModel.listens.collectAsState()
    val liked by viewModel.likedCount.collectAsState()
    val playlists by viewModel.playlists.collectAsState()
    val accent by androidx.compose.animation.animateColorAsState(
        androidx.compose.ui.graphics.lerp(com.mochyy.mochymusic.etc.theme.LocalReplayTheme.current.accent, ArtworkPalette.from(LocalArtworkColor.current).accent, 0.3f),
        androidx.compose.animation.core.tween(400),
        label = "profileAccent",
    )
    var editing by remember { mutableStateOf(false) }
    var uncropped by remember { mutableStateOf<android.net.Uri?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { if (it != null) uncropped = it }
    val copied = stringResource(R.string.etc_profile_id_copied)
    val allTime = listens?.firstOrNull()
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val birthDate = runCatching { LocalDate.parse(birth) }.getOrNull()

    com.mochyy.mochymusic.ui.screens.setup.PhotoCropperContainer(
        uri = uncropped,
        onDone = {
            setPicture(it.toString())
            uncropped = null
        },
        onCancel = { uncropped = null },
        onSelectNewImage = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxSize()
                .background(Page)
                .verticalScroll(rememberScrollState())
                .padding(top = top + 8.dp, bottom = 160.dp, start = 20.dp, end = 20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                RoundIcon(R.drawable.arrow_back, stringResource(R.string.etc_profile_back)) { navController.navigateUp() }
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { ReplayWordmark(Modifier.height(20.dp), lit = accent) }
                RoundIcon(R.drawable.settings, stringResource(R.string.etc_profile_settings)) { navController.navigate(Screens.Settings.route) }
            }
            Spacer(Modifier.height(22.dp))
            Box(contentAlignment = Alignment.BottomEnd) {
                AsyncImage(
                    model = picture.takeIf { it.isNotBlank() }?.let { if (it.contains("://")) it else "file://$it" },
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    placeholder = painterResource(R.drawable.person),
                    error = painterResource(R.drawable.person),
                    modifier = Modifier
                        .size(168.dp)
                        .drawBehind {
                            drawArc(accent, startAngle = 200f, sweepAngle = 120f, useCenter = false, style = Stroke(width = 3.dp.toPx()), topLeft = Offset(-6.dp.toPx(), -6.dp.toPx()), size = androidx.compose.ui.geometry.Size(size.width + 12.dp.toPx(), size.height + 12.dp.toPx()))
                        }
                        .clip(CircleShape)
                        .background(CardBg),
                )
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF221F27))
                        .border(1.5.dp, accent, CircleShape)
                        .clickable { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                ) { Image(painterResource(R.drawable.edit), stringResource(R.string.etc_profile_change_photo), colorFilter = ColorFilter.tint(Ink), modifier = Modifier.size(20.dp)) }
            }
            Spacer(Modifier.height(16.dp))
            Text(username.ifBlank { stringResource(R.string.etc_home_listener) }, color = Ink, fontSize = 40.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (replayId.isNotBlank()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.etc_profile_label), color = InkSoft, fontSize = 14.sp, letterSpacing = 1.5.sp)
                    Spacer(Modifier.width(10.dp))
                    Text("USR#$replayId", color = Ink.copy(alpha = 0.85f), fontSize = 15.sp)
                    Spacer(Modifier.width(8.dp))
                    Image(
                        painterResource(R.drawable.content_copy),
                        stringResource(R.string.etc_profile_copy_id),
                        colorFilter = ColorFilter.tint(InkSoft),
                        modifier = Modifier.size(20.dp).clickable {
                            context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("REPLAY ID", "USR#$replayId"))
                            Toast.makeText(context, copied, Toast.LENGTH_SHORT).show()
                        },
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(accent.copy(alpha = 0.9f))
                    .clickable { editing = true }
                    .padding(horizontal = 26.dp, vertical = 12.dp),
            ) {
                Image(painterResource(R.drawable.edit), null, colorFilter = ColorFilter.tint(Color(0xFF1A1210)), modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Text(stringResource(R.string.etc_profile_edit), color = Color(0xFF1A1210), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(20.dp))
            Row(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(CardBg).padding(vertical = 16.dp),
            ) {
                Detail(R.drawable.etc_calendar, birthDate?.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)) ?: "—", stringResource(R.string.etc_profile_birth), Modifier.weight(1f))
                Detail(R.drawable.person, birthDate?.let { Period.between(it, LocalDate.now()).years.toString() } ?: "—", stringResource(R.string.etc_profile_age), Modifier.weight(1f))
                Detail(R.drawable.location_on, location.ifBlank { "—" }, stringResource(R.string.etc_profile_location), Modifier.weight(1f))
            }
            Spacer(Modifier.height(24.dp))
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Image(painterResource(R.drawable.stats), null, colorFilter = ColorFilter.tint(accent), modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(10.dp))
                Text(stringResource(R.string.etc_profile_stats), color = Ink, fontSize = 21.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(12.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(Brush.horizontalGradient(listOf(CardBg, accent.copy(alpha = 0.18f))))
                    .padding(22.dp),
            ) {
                Text(stringResource(R.string.etc_profile_total), color = Ink, fontSize = 16.sp)
                Row(verticalAlignment = Alignment.Bottom) {
                    Text((allTime?.songs ?: 0).toString(), color = Ink, fontSize = 48.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(R.string.etc_profile_songs), color = InkSoft, fontSize = 18.sp, modifier = Modifier.padding(bottom = 10.dp))
                }
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(((allTime?.playTimeMs ?: 0L) / 3_600_000L).toString(), color = Ink, fontSize = 48.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(R.string.etc_profile_hours), color = InkSoft, fontSize = 18.sp, modifier = Modifier.padding(bottom = 10.dp))
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Stat(R.drawable.music_note, (allTime?.songs ?: 0).toString(), stringResource(R.string.etc_profile_songs_played), accent, Modifier.weight(1f))
                Stat(R.drawable.history, hoursMinutesText(allTime?.playTimeMs ?: 0L), stringResource(R.string.etc_profile_time), accent, Modifier.weight(1f))
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Stat(R.drawable.favorite_border, liked.toString(), stringResource(R.string.etc_profile_liked), accent, Modifier.weight(1f))
                Stat(R.drawable.queue_music, (playlists?.size ?: 0).toString(), stringResource(R.string.etc_home_playlists), accent, Modifier.weight(1f))
            }
            Spacer(Modifier.height(12.dp))
            // Blend activity: the Blends this listener belongs to
            com.mochyy.mochymusic.etc.blend.BlendEntryCard(compact = true) { navController.navigate(com.mochyy.mochymusic.etc.blend.BlendHomeRoute) }
            Spacer(Modifier.height(12.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(CardBg).clickable { editing = true }.padding(18.dp),
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.size(44.dp).clip(CircleShape).background(accent.copy(alpha = 0.15f))) {
                    Image(painterResource(R.drawable.info), null, colorFilter = ColorFilter.tint(accent), modifier = Modifier.size(22.dp))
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

    if (editing) {
        EditProfileDialog(
            username = username, birth = birth, location = location, about = about,
            onDismiss = { editing = false },
            onSave = { u, b, l, a ->
                if (UsernameRules.check(u) == null) setUsername(u.trim())
                setBirth(b); setLocation(l.trim()); setAbout(a.trim())
                editing = false
            },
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
private fun Stat(icon: Int, value: String, label: String, accent: Color, modifier: Modifier) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier.clip(RoundedCornerShape(22.dp)).background(CardBg).padding(16.dp)) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(accent.copy(alpha = 0.15f))) {
            Image(painterResource(icon), null, colorFilter = ColorFilter.tint(accent), modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column {
            Text(value, color = Ink, fontSize = 21.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            Text(label, color = InkSoft, fontSize = 13.sp, maxLines = 1)
        }
    }
}

@Composable
private fun EditProfileDialog(
    username: String, birth: String, location: String, about: String,
    onDismiss: () -> Unit, onSave: (String, String, String, String) -> Unit,
) {
    var u by remember { mutableStateOf(username) }
    var b by remember { mutableStateOf(birth) }
    var l by remember { mutableStateOf(location) }
    var a by remember { mutableStateOf(about) }
    val birthOk = b.isBlank() || runCatching { LocalDate.parse(b).isBefore(LocalDate.now()) }.getOrDefault(false)
    val nameOk = UsernameRules.check(u) == null
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.etc_profile_edit)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(value = u, onValueChange = { u = it.take(24) }, label = { Text(stringResource(R.string.etc_acc_username)) }, singleLine = true, isError = !nameOk,
                    supportingText = { Text(stringResource(R.string.etc_username_rules)) })
                OutlinedTextField(value = b, onValueChange = { b = it.take(10) }, label = { Text(stringResource(R.string.etc_profile_birth_hint)) }, singleLine = true, isError = !birthOk,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                OutlinedTextField(value = l, onValueChange = { l = it.take(60) }, label = { Text(stringResource(R.string.etc_profile_location)) }, singleLine = true)
                OutlinedTextField(value = a, onValueChange = { a = it.take(200) }, label = { Text(stringResource(R.string.etc_profile_about)) })
                Text(stringResource(R.string.etc_profile_private_note), style = androidx.compose.material3.MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(enabled = nameOk && birthOk, onClick = { onSave(u, b, l, a) }) { Text(stringResource(R.string.etc_confirm)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.etc_cancel)) } },
    )
}

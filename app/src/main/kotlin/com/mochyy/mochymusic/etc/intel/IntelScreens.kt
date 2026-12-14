// IntelScreens.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.intel

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.InfiniteQueueKey
import com.mochyy.mochymusic.etc.EtcAutoplayContinuityKey
import com.mochyy.mochymusic.etc.EtcAutoplayDiversityKey
import com.mochyy.mochymusic.etc.EtcIntelEnabledKey
import com.mochyy.mochymusic.etc.EtcIntelTimeOfDayKey
import com.mochyy.mochymusic.playback.queues.ListQueue
import com.mochyy.mochymusic.ui.component.SettingsGroup
import com.mochyy.mochymusic.ui.component.SettingsItem
import com.mochyy.mochymusic.ui.component.SubSettingsScaffold
import com.mochyy.mochymusic.ui.screens.settings.integrations.IntegrationPageSubtitle
import com.mochyy.mochymusic.utils.rememberPreference
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

const val IntelRoute = "etc_intel"
const val MoodsRoute = "etc_moods"
const val MixRoute = "etc_mix/{kind}?mood={mood}"
fun mixRoute(kind: MixKind, mood: String? = null) = "etc_mix/${kind.name}" + (mood?.let { "?mood=" + android.net.Uri.encode(it) } ?: "")

@dagger.hilt.EntryPoint
@dagger.hilt.InstallIn(dagger.hilt.components.SingletonComponent::class)
interface IntelEntryPoint {
    fun intelligence(): ReplayIntelligence
    fun mixes(): ReplayMixes
}

@Composable
fun rememberIntel(): Pair<ReplayIntelligence, ReplayMixes> {
    val context = LocalContext.current
    return remember(context) {
        val ep = EntryPointAccessors.fromApplication(context.applicationContext, IntelEntryPoint::class.java)
        ep.intelligence() to ep.mixes()
    }
}

// ---- Settings, REPLAY Intelligence ------------------------------------------------------------------

/**
 * Settings, REPLAY Intelligence: personalisation on or off, the time of day as a signal, autoplay and how closely it
 * keeps to the session, variety, the artists not to recommend (with a way to let each back), what's been learned, and
 * a reset. Every switch here changes what the engine does (see ReplayIntelligence and IntelCore).
 */
@Composable
fun IntelSettingsScreen(navController: NavController) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val (intel, _) = rememberIntel()
    val (enabled, setEnabled) = rememberPreference(EtcIntelEnabledKey, true)
    val (timeOfDay, setTimeOfDay) = rememberPreference(EtcIntelTimeOfDayKey, true)
    val (autoplay, setAutoplay) = rememberPreference(InfiniteQueueKey, true)
    val (continuity, setContinuity) = rememberPreference(EtcAutoplayContinuityKey, Continuity.Balanced.name)
    val (diversity, setDiversity) = rememberPreference(EtcAutoplayDiversityKey, 0.5f)
    val excluded by intel.dislikedArtists.collectAsState()
    var topArtists by remember { mutableStateOf<List<String>?>(null) }
    var confirmReset by remember { mutableStateOf(false) }
    val connection = LocalPlayerConnection.current
    LaunchedEffect(Unit) {
        topArtists = intel.taste().artistAffinity.entries.sortedByDescending { it.value }.take(5).map { it.key.replaceFirstChar(Char::uppercase) }
    }

    SubSettingsScaffold(title = stringResource(R.string.etc_intel_title), onBack = { navController.navigateUp() }) {
        IntegrationPageSubtitle(stringResource(R.string.etc_intel_subtitle))
        SettingsGroup(
            items = listOf(
                SettingsItem(
                    title = { Text(stringResource(R.string.etc_intel_enabled)) },
                    descriptionText = stringResource(R.string.etc_intel_enabled_desc),
                    trailingContent = { Switch(checked = enabled, onCheckedChange = setEnabled) },
                    onClick = { setEnabled(!enabled) },
                ),
                SettingsItem(
                    title = { Text(stringResource(R.string.etc_intel_time)) },
                    descriptionText = stringResource(R.string.etc_intel_time_desc),
                    enabled = enabled,
                    trailingContent = { Switch(checked = timeOfDay, enabled = enabled, onCheckedChange = setTimeOfDay) },
                    onClick = { setTimeOfDay(!timeOfDay) },
                ),
            ),
        )
        Spacer(Modifier.height(12.dp))
        SettingsGroup(
            title = stringResource(R.string.etc_intel_autoplay),
            items = listOf(
                SettingsItem(
                    title = { Text(stringResource(R.string.etc_intel_autoplay)) },
                    descriptionText = stringResource(R.string.etc_intel_autoplay_desc),
                    trailingContent = {
                        Switch(checked = autoplay, onCheckedChange = { on ->
                            setAutoplay(on)
                            connection?.service?.setInfiniteQueueEnabled(on)
                        })
                    },
                    onClick = {
                        setAutoplay(!autoplay)
                        connection?.service?.setInfiniteQueueEnabled(!autoplay)
                    },
                ),
            ) + Continuity.entries.map { mode ->
                SettingsItem(
                    title = {
                        Text(stringResource(when (mode) {
                            Continuity.Strict -> R.string.etc_intel_strict
                            Continuity.Balanced -> R.string.etc_intel_balanced
                            Continuity.Discover -> R.string.etc_intel_discover
                        }))
                    },
                    enabled = enabled,
                    trailingContent = { RadioButton(selected = continuity == mode.name, enabled = enabled, onClick = { setContinuity(mode.name) }) },
                    onClick = { setContinuity(mode.name) },
                )
            },
        )
        Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 12.dp)) {
            Text(stringResource(R.string.etc_intel_diversity), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.etc_intel_diversity_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Slider(value = diversity, onValueChange = setDiversity, enabled = enabled, steps = 3)
        }
        SettingsGroup(
            title = stringResource(R.string.etc_intel_excluded),
            items = if (excluded.isEmpty()) {
                listOf(SettingsItem(title = { Text(stringResource(R.string.etc_intel_excluded_none)) }))
            } else {
                excluded.sorted().map { artist ->
                    SettingsItem(
                        title = { Text(artist.replaceFirstChar(Char::uppercase)) },
                        trailingContent = { TextButton(onClick = { intel.allowArtist(artist) }) { Text(stringResource(R.string.etc_cancel)) } },
                    )
                }
            },
        )
        Spacer(Modifier.height(12.dp))
        SettingsGroup(
            items = listOf(
                SettingsItem(
                    icon = painterResource(R.drawable.stats),
                    title = { Text(stringResource(R.string.etc_intel_top)) },
                    descriptionText = topArtists?.takeIf { it.isNotEmpty() }?.let { stringResource(R.string.etc_intel_top_desc, it.joinToString(", ")) }
                        ?: stringResource(R.string.etc_intel_top_none),
                ),
                SettingsItem(
                    icon = painterResource(R.drawable.delete),
                    title = { Text(stringResource(R.string.etc_intel_reset), color = MaterialTheme.colorScheme.error) },
                    descriptionText = stringResource(R.string.etc_intel_reset_desc),
                    onClick = { confirmReset = true },
                ),
            ),
        )
        Spacer(Modifier.height(32.dp))
    }
    if (confirmReset) {
        val done = stringResource(R.string.etc_intel_reset_done)
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text(stringResource(R.string.etc_intel_reset)) },
            text = { Text(stringResource(R.string.etc_intel_reset_desc)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmReset = false
                    intel.reset()
                    Toast.makeText(context, done, Toast.LENGTH_SHORT).show()
                }) { Text(stringResource(R.string.etc_confirm), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text(stringResource(R.string.etc_cancel)) } },
        )
    }
}

// ---- feedback on a song ------------------------------------------------------------------------------

/** "More like this", "Not interested", "Don't recommend this artist", "Keep this mood", "Change mood", acting on [item] */
@Composable
fun FeedbackChips(item: MediaItem?, onChangeMood: () -> Unit, modifier: Modifier = Modifier, ink: Color = Color.White) {
    val context = LocalContext.current
    val resources = androidx.compose.ui.platform.LocalResources.current
    val (intel, _) = rememberIntel()
    val locked by intel.moodLocked.collectAsState()
    val connection = LocalPlayerConnection.current
    val more = stringResource(R.string.etc_fb_done_more)
    val not = stringResource(R.string.etc_fb_done_not)
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.horizontalScroll(rememberScrollState()),
    ) {
        Chip(stringResource(R.string.etc_fb_more), ink) {
            item ?: return@Chip
            intel.moreLikeThis(item)
            Toast.makeText(context, more, Toast.LENGTH_SHORT).show()
        }
        Chip(stringResource(R.string.etc_fb_not_interested), ink) {
            item ?: return@Chip
            intel.dislikeSong(item.mediaId)
            Toast.makeText(context, not, Toast.LENGTH_SHORT).show()
            // the song playing is the one not wanted: on to the next
            if (connection?.player?.currentMediaItem?.mediaId == item.mediaId) connection.seekToNext()
        }
        Chip(stringResource(R.string.etc_fb_no_artist), ink) {
            item ?: return@Chip
            val artist = intel.signalOf(item).artists.firstOrNull() ?: return@Chip
            intel.dislikeArtist(artist)
            intel.forgetTaste()
            Toast.makeText(context, resources.getString(R.string.etc_fb_done_artist, artist), Toast.LENGTH_SHORT).show()
        }
        Chip(stringResource(R.string.etc_fb_keep_mood), ink, selected = locked) { intel.keepMood(!locked) }
        Chip(stringResource(R.string.etc_fb_change_mood), ink, onClick = onChangeMood)
    }
}

@Composable
private fun Chip(text: String, ink: Color, selected: Boolean = false, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) ink.copy(alpha = 0.28f) else ink.copy(alpha = 0.08f))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) { Text(text, color = ink, style = MaterialTheme.typography.labelLarge) }
}

// ---- moods ----------------------------------------------------------------------------------------

@HiltViewModel
class MoodsViewModel @Inject constructor(private val mixes: ReplayMixes) : ViewModel() {
    private val _moods = MutableStateFlow<List<Pair<String, List<String>>>?>(null)
    val moods: StateFlow<List<Pair<String, List<String>>>?> = _moods.asStateFlow()
    init { viewModelScope.launch { _moods.value = mixes.moods() } }
}

/** every mood and genre the catalogue offers; picking one opens a mix of it tuned to you */
@Composable
fun MoodsScreen(navController: NavController, viewModel: MoodsViewModel = hiltViewModel()) {
    val moods by viewModel.moods.collectAsState()
    SubSettingsScaffold(title = stringResource(R.string.etc_moods_title), onBack = { navController.navigateUp() }) {
        IntegrationPageSubtitle(stringResource(R.string.etc_moods_subtitle))
        val list = moods
        if (list == null) {
            CircularProgressIndicator(Modifier.padding(24.dp))
        } else {
            list.forEach { (group, items) ->
                Text(group, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 4.dp, top = 16.dp, bottom = 8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items.forEach { mood ->
                        FilterChip(selected = false, onClick = { navController.navigate(mixRoute(MixKind.Mood, mood)) }, label = { Text(mood) })
                    }
                }
            }
        }
        Spacer(Modifier.height(32.dp))
    }
}

// ---- one mix ----------------------------------------------------------------------------------------

@HiltViewModel
class MixViewModel @Inject constructor(val mixes: ReplayMixes) : ViewModel() {
    private val _mix = MutableStateFlow<ReplayMix?>(null)
    val mix: StateFlow<ReplayMix?> = _mix.asStateFlow()
    private val _loading = MutableStateFlow(true)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()
    /** the mix couldn't be made (network, timeout): the page says so and offers Try again, instead of loading forever */
    private val _failed = MutableStateFlow(false)
    val failed: StateFlow<Boolean> = _failed.asStateFlow()

    fun load(kind: MixKind, mood: String?, refresh: Boolean = false) {
        _loading.value = true
        _failed.value = false
        viewModelScope.launch {
            val outcome = mixes.result(kind, mood, refresh)
            _mix.value = (outcome as? MixResult.Ready)?.mix
            _failed.value = outcome is MixResult.Failed
            _loading.value = false
        }
    }
}

/** a mix: its name and why, Play, Save as playlist, Refresh, and its songs (tap one to start there) */
@Composable
fun MixScreen(navController: NavController, kindName: String?, mood: String?, viewModel: MixViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val kind = MixKind.entries.firstOrNull { it.name == kindName } ?: MixKind.SuperMix
    val mix by viewModel.mix.collectAsState()
    val loading by viewModel.loading.collectAsState()
    val failed by viewModel.failed.collectAsState()
    val connection = LocalPlayerConnection.current
    val saved = stringResource(R.string.etc_mix_saved)
    LaunchedEffect(kind, mood) { viewModel.load(kind, mood) }

    SubSettingsScaffold(title = mix?.title ?: mood ?: stringResource(R.string.etc_mix_super), onBack = { navController.navigateUp() }) {
        val current = mix
        when {
            loading -> CircularProgressIndicator(Modifier.padding(24.dp))
            failed -> Column(Modifier.padding(8.dp)) {
                Text(stringResource(R.string.etc_mix_failed))
                Spacer(Modifier.height(12.dp))
                Button(onClick = { viewModel.load(kind, mood, refresh = true) }) { Text(stringResource(R.string.etc_home_retry)) }
            }
            current == null -> Text(stringResource(R.string.etc_mix_none), modifier = Modifier.padding(8.dp))
            else -> {
                Text(current.subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp))
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { connection?.playQueue(ListQueue(title = current.title, items = current.songs)) }) { Text(stringResource(R.string.etc_mix_play)) }
                    OutlinedButton(onClick = {
                        scope.launch {
                            viewModel.mixes.save(current, current.title)
                            Toast.makeText(context, saved, Toast.LENGTH_SHORT).show()
                        }
                    }) { Text(stringResource(R.string.etc_mix_save)) }
                    OutlinedButton(onClick = { viewModel.load(kind, mood, refresh = true) }) { Text(stringResource(R.string.etc_mix_refresh)) }
                }
                Spacer(Modifier.height(12.dp))
                current.songs.forEachIndexed { index, item ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { connection?.playQueue(ListQueue(title = current.title, items = current.songs, startIndex = index)) }
                            .padding(vertical = 6.dp, horizontal = 4.dp),
                    ) {
                        AsyncImage(
                            model = item.mediaMetadata.artworkUri,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)),
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(item.mediaMetadata.title?.toString().orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                            Text(item.mediaMetadata.artist?.toString().orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(32.dp))
    }
}

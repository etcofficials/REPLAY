// ReplaySettingsScreen.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalPlayerAwareWindowInsets
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.DataSaverKey
import com.mochyy.mochymusic.constants.ProfilePicUriKey
import com.mochyy.mochymusic.etc.art.Leaf
import com.mochyy.mochymusic.etc.art.LeafCluster
import com.mochyy.mochymusic.etc.art.LeafKind
import com.mochyy.mochymusic.etc.art.rememberSwayClock
import com.mochyy.mochymusic.etc.perf.MotionLevel
import com.mochyy.mochymusic.etc.perf.rememberMotionLevel
import com.mochyy.mochymusic.etc.player.ReplayWordmark
import com.mochyy.mochymusic.ui.component.SettingsHighlight
import com.mochyy.mochymusic.ui.screens.devices.DeviceIntegrationRoute
import com.mochyy.mochymusic.ui.screens.devices.rememberDevicesLink
import com.mochyy.mochymusic.ui.screens.devices.showDeviceIntegration
import com.mochyy.mochymusic.ui.screens.settings.NowPlayingSettingsRoute
import com.mochyy.mochymusic.ui.screens.settings.PlaybackSettingsRoute
import com.mochyy.mochymusic.ui.screens.settings.SecuritySettingsRoute
import com.mochyy.mochymusic.ui.screens.settings.SettingsListRoute
import com.mochyy.mochymusic.ui.screens.settings.integrations.IntegrationsRoute
import com.mochyy.mochymusic.utils.rememberPreference
import kotlin.math.sin

// the night workspace: deep blue-black, warm lamp light, amber accents, the houseplant's greens
private val Night = Color(0xFF0B0D13)
private val NightCard = Color(0xFF15161D)
private val Lamp = Color(0xFFFFB067)
private val Amber = Color(0xFFF2A65A)
private val Ink = Color(0xFFF3EEE8)
private val InkSoft = Color(0xFFB5AEA6)
private val Hair = Color.White.copy(alpha = 0.08f)

/** one row in a settings card: what it opens, or the preference it switches */
private data class SettingRow(val icon: Int, val title: Int, val subtitle: Int, val route: String? = null, val toggle: Boolean = false)

private data class SettingSection(val icon: Int, val title: Int, val rows: List<SettingRow>)

private val Sections = listOf(
    SettingSection(R.drawable.radio, R.string.etc_set_streaming, listOf(
        SettingRow(R.drawable.speed, R.string.etc_set_data_saver, R.string.etc_set_data_saver_sub, toggle = true),
        SettingRow(R.drawable.cast_connected, R.string.etc_set_devices, R.string.etc_set_devices_sub, DeviceIntegrationRoute),
        SettingRow(R.drawable.group_add, R.string.etc_listen_title, R.string.etc_listen_settings_sub, com.mochyy.mochymusic.etc.listen.ListenRoute),
    )),
    SettingSection(R.drawable.equalizer, R.string.etc_set_audio, listOf(
        SettingRow(R.drawable.equalizer, R.string.etc_set_audio_lab, R.string.etc_set_audio_lab_sub, "audio_lab"),
        SettingRow(R.drawable.play, R.string.etc_set_playback, R.string.etc_set_playback_sub, PlaybackSettingsRoute),
        SettingRow(R.drawable.lyrics, R.string.etc_set_now_playing, R.string.etc_set_now_playing_sub, NowPlayingSettingsRoute),
    )),
    SettingSection(R.drawable.palette, R.string.etc_set_appearance, listOf(
        SettingRow(R.drawable.palette, R.string.etc_set_themes, R.string.etc_set_themes_sub, com.mochyy.mochymusic.etc.theme.ThemeRoute),
        SettingRow(R.drawable.tune, R.string.etc_set_look, R.string.etc_set_look_sub, "customisation_settings"),
        SettingRow(R.drawable.speed, R.string.etc_set_motion, R.string.etc_set_motion_sub, PerformanceRoute),
    )),
    SettingSection(R.drawable.settings, R.string.etc_set_behaviour, listOf(
        SettingRow(R.drawable.settings, R.string.etc_set_behaviour_row, R.string.etc_set_behaviour_sub, "general_settings"),
        SettingRow(R.drawable.all_inclusive, R.string.etc_set_intel, R.string.etc_set_intel_sub, com.mochyy.mochymusic.etc.intel.IntelRoute),
    )),
    SettingSection(R.drawable.storage, R.string.etc_set_advanced, listOf(
        SettingRow(R.drawable.storage, R.string.etc_set_storage, R.string.etc_set_storage_sub, "storage_settings"),
        SettingRow(R.drawable.radio, R.string.etc_set_diagnostics, R.string.etc_set_diagnostics_sub, "playback_diagnostics"),
        SettingRow(R.drawable.library_add, R.string.etc_set_modules, R.string.etc_set_modules_sub, "modules"),
        SettingRow(R.drawable.tune, R.string.etc_set_all, R.string.etc_set_all_sub, SettingsListRoute),
    )),
    SettingSection(R.drawable.info, R.string.etc_set_about, listOf(
        SettingRow(R.drawable.update, R.string.etc_update_check, R.string.etc_set_about_sub, com.mochyy.mochymusic.etc.update.UpdateRoute),
        SettingRow(R.drawable.group, R.string.etc_community_title, R.string.etc_community_row_sub, com.mochyy.mochymusic.etc.settings.CommunityRoute),
    )),
    SettingSection(R.drawable.person, R.string.etc_set_account, listOf(
        SettingRow(R.drawable.person, R.string.etc_set_etc_account, R.string.etc_set_etc_account_sub, com.mochyy.mochymusic.etc.account.EtcAccountRoute),
        SettingRow(R.drawable.security, R.string.etc_set_privacy, R.string.etc_set_privacy_sub, SecuritySettingsRoute),
        SettingRow(R.drawable.integration, R.string.etc_set_services, R.string.etc_set_services_sub, IntegrationsRoute),
        SettingRow(R.drawable.download, R.string.etc_set_import, R.string.etc_set_import_sub, com.mochyy.mochymusic.etc.migration.MigrationRoute),
    )),
)

/** the four quick controls: name, icon, colour, and where each opens */
private data class Quick(val title: Int, val icon: Int, val color: Color, val route: String)

private val QuickControls = listOf(
    Quick(R.string.etc_set_q_audio, R.drawable.equalizer, Color(0xFFC08BFF), "audio_lab"),
    Quick(R.string.etc_set_q_playback, R.drawable.play, Color(0xFFF2A65A), PlaybackSettingsRoute),
    Quick(R.string.etc_set_q_downloads, R.drawable.download, Color(0xFF8FD694), "storage_settings"),
    Quick(R.string.etc_set_q_look, R.drawable.palette, Color(0xFF7FB8FF), com.mochyy.mochymusic.etc.theme.ThemeRoute),
)

/** houseplant leaves around the window, and a few more at the lower left */
private val WindowLeaves = listOf(
    Leaf(0.42f, 0.55f, 64.dp, -32f, LeafKind.Broad, Color(0xFF5E8F55), Color(0xFF1F3A22), 0.05f, 4f),
    Leaf(0.47f, 0.62f, 52.dp, -62f, LeafKind.Broad, Color(0xFF6F9E5F), Color(0xFF243F26), 0.40f, 5f),
    Leaf(0.50f, 0.40f, 46.dp, -8f, LeafKind.Broad, Color(0xFFD28A3C), Color(0xFF5A3216), 0.72f, 3f),
    Leaf(0.38f, 0.30f, 40.dp, 18f, LeafKind.Broad, Color(0xFF557F4C), Color(0xFF1C341F), 0.22f, 4f),
)

/**
 * REPLAY's Settings, its own page (ETC Labs' design), apart from the profile: the wordmark and the avatar (which opens
 * the profile), a large "Settings" over a night workspace drawn in vectors (a window with the moon, a houseplant
 * swaying, warm lamp light), a field that searches every setting, a feature card, the four Quick Controls, then the
 * sections. Every row opens the real settings page it names, or switches the real preference; nothing is decorative.
 * REPLAY has no paid tier, so the feature card shows REPLAY Blend instead of advertising one.
 *
 * It opens in one staggered sequence (background, art, header, search, feature card, quick controls, sections), and
 * each section rises in once as it first scrolls into view.
 */
@Composable
fun ReplaySettingsScreen(navController: NavController) {
    val context = LocalContext.current
    val sheets = com.mochyy.mochymusic.ui.component.LocalZoomOutOverlayState.current
    val devices = rememberDevicesLink()
    val (picture) = rememberPreference(ProfilePicUriKey, "")
    val (dataSaver, setDataSaver) = rememberPreference(DataSaverKey, false)
    val motion = rememberMotionLevel()
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottom = LocalPlayerAwareWindowInsets.current.asPaddingValues().calculateBottomPadding()
    var query by rememberSaveable { mutableStateOf("") }
    val results = remember(query) { if (query.isBlank()) emptyList() else com.mochyy.mochymusic.ui.screens.settings.searchSettingsPublic(context, query) }
    var entered by rememberSaveable { mutableStateOf(false) }
    val revealed = rememberSaveable { mutableStateOf(setOf<Int>()) }
    val opening = remember { Animatable(if (entered || motion == MotionLevel.Minimal) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (opening.value < 1f) opening.animateTo(1f, tween(if (motion == MotionLevel.Full) 1_200 else 600, easing = FastOutSlowInEasing))
        entered = true
    }
    val listState = rememberLazyListState()
    val density = LocalDensity.current
    val artAlpha by remember {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) 0f
            else 1f - (listState.firstVisibleItemScrollOffset / with(density) { 260.dp.toPx() }).coerceIn(0f, 1f)
        }
    }
    val open: (String) -> Unit = { route ->
        if (route == DeviceIntegrationRoute) sheets.showDeviceIntegration(devices) else navController.navigate(route)
    }

    Box(Modifier.fillMaxSize().background(Night)) {
        // the night workspace at the top right, fading as the page scrolls; it never takes touches
        NightWorkspace(
            Modifier
                .fillMaxWidth()
                .height(top + 300.dp)
                .graphicsLayer { alpha = artAlpha * stage(opening.value, 1, 0.5f) },
        )
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(top = top + 14.dp, bottom = bottom + 28.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item("header") {
                Column(Modifier.padding(horizontal = 22.dp).staged(opening, 2)) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        ReplayWordmark(Modifier.height(22.dp), lit = Amber)
                        Spacer(Modifier.weight(1f))
                        AsyncImage(
                            model = picture.takeIf { it.isNotBlank() }?.let { if (it.contains("://")) it else "file://$it" },
                            contentDescription = stringResource(R.string.etc_home_profile),
                            contentScale = ContentScale.Crop,
                            placeholder = painterResource(R.drawable.person),
                            error = painterResource(R.drawable.person),
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .border(1.5.dp, Amber.copy(alpha = 0.7f), CircleShape)
                                .clickable { navController.navigate(com.mochyy.mochymusic.etc.profile.ReplayProfileRoute) },
                        )
                    }
                    Spacer(Modifier.height(18.dp))
                    Text(stringResource(R.string.etc_set_title), color = Ink, fontSize = 48.sp, lineHeight = 52.sp, fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.etc_set_subtitle), color = InkSoft, fontSize = 16.sp, modifier = Modifier.padding(top = 4.dp))
                }
            }
            item("search") {
                SettingsSearchField(query, { query = it }, Modifier.padding(horizontal = 18.dp, vertical = 18.dp).staged(opening, 3))
            }
            if (query.isNotBlank()) {
                if (results.isEmpty()) {
                    item("no_results") { Text(stringResource(R.string.etc_set_no_results), color = InkSoft, fontSize = 15.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) }
                } else {
                    items(results, key = { "r" + it.first + it.third }) { (title, page, route) ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .padding(horizontal = 18.dp, vertical = 4.dp)
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .background(NightCard)
                                .border(1.dp, Hair, RoundedCornerShape(18.dp))
                                .clickable {
                                    SettingsHighlight.pending = title
                                    open(route)
                                }
                                .padding(16.dp),
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(title, color = Ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(page, color = InkSoft, fontSize = 12.sp, maxLines = 1)
                            }
                            Icon(painterResource(R.drawable.navigate_next), null, tint = InkSoft, modifier = Modifier.size(20.dp))
                        }
                    }
                }
                return@LazyColumn
            }
            item("feature") {
                FeatureCard(Modifier.padding(horizontal = 18.dp).staged(opening, 4)) { navController.navigate(com.mochyy.mochymusic.etc.blend.BlendHomeRoute) }
            }
            item("quick_h") { SectionTitle(R.drawable.speed, stringResource(R.string.etc_set_quick), Modifier.staged(opening, 5)) }
            item("quick") {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(horizontal = 18.dp).staged(opening, 5)) {
                    QuickControls.forEachIndexed { i, q ->
                        QuickCard(q, Modifier.weight(1f).staged(opening, 5 + i)) { open(q.route) }
                    }
                }
            }
            Sections.forEachIndexed { index, section ->
                item("s$index") {
                    Reveal(index, revealed, motion) {
                        Column(Modifier.padding(top = 10.dp)) {
                            SectionTitle(section.icon, stringResource(section.title), Modifier)
                            SettingsCard(section.rows, dataSaver, setDataSaver, open)
                        }
                    }
                }
            }
        }
    }
}

// ---- the night workspace ----------------------------------------------------------------------------------

/**
 * Drawn, not a picture: a window with a night sky and a crescent moon, a city line under it, a desk lamp's warm pool of
 * light, and a houseplant whose leaves sway (LeafCluster). The moon glows a little brighter and dimmer with the same
 * slow clock as the leaves, so the scene breathes without anything running when the page isn't in front.
 */
@Composable
private fun NightWorkspace(modifier: Modifier) {
    val clock = rememberSwayClock(periodMs = 9_000, fps = 12)
    Box(modifier) {
        // its own layer: the moon's slow breathing redraws only the scene, not the settings page around it
        Canvas(Modifier.fillMaxSize().graphicsLayer { }) {
            val w = size.width
            val h = size.height
            // the warm lamp light, low on the right
            drawRect(Brush.radialGradient(listOf(Lamp.copy(alpha = 0.30f), Color.Transparent), center = Offset(w * 0.92f, h * 0.70f), radius = w * 0.55f))
            // the window
            val left = w * 0.50f
            val topY = h * 0.06f
            val ww = w * 0.46f
            val wh = h * 0.62f
            drawRoundRect(Brush.verticalGradient(listOf(Color(0xFF14213D), Color(0xFF2A2440), Color(0xFF3B2A3A)), startY = topY, endY = topY + wh), Offset(left, topY), Size(ww, wh), CornerRadius(18f))
            // stars that don't move
            listOf(0.15f to 0.12f, 0.32f to 0.25f, 0.62f to 0.10f, 0.80f to 0.30f, 0.45f to 0.45f, 0.70f to 0.52f).forEach { (x, y) ->
                drawCircle(Color.White.copy(alpha = 0.55f), radius = 1.6f, center = Offset(left + ww * x, topY + wh * y))
            }
            // the crescent moon, its glow breathing with the clock
            val pulse = 0.5f + 0.5f * sin(((clock?.value ?: 0.25f) * 2 * Math.PI).toFloat())
            val moon = Offset(left + ww * 0.68f, topY + wh * 0.22f)
            val r = ww * 0.075f
            drawCircle(Brush.radialGradient(listOf(Color(0xFFFFE2B0).copy(alpha = 0.18f + 0.10f * pulse), Color.Transparent), center = moon, radius = r * 4), radius = r * 4, center = moon)
            drawCircle(Color(0xFFFFE2B0), radius = r, center = moon)
            drawCircle(Color(0xFF1E2443), radius = r * 0.86f, center = Offset(moon.x - r * 0.42f, moon.y - r * 0.18f))
            // a city line along the bottom of the window
            val city = Path().apply {
                moveTo(left, topY + wh)
                var x = left
                var i = 0
                while (x < left + ww) {
                    val bw = ww * (0.06f + 0.03f * (i % 3))
                    val bh = wh * (0.10f + 0.07f * ((i * 7) % 4))
                    lineTo(x, topY + wh - bh)
                    lineTo(x + bw, topY + wh - bh)
                    x += bw
                    i++
                }
                lineTo(left + ww, topY + wh)
                close()
            }
            drawPath(city, Color(0xFF0E1222))
            // the window frame and its cross bars
            drawRoundRect(Color(0xFF2B2228), Offset(left, topY), Size(ww, wh), CornerRadius(18f), style = androidx.compose.ui.graphics.drawscope.Stroke(6f))
            drawLine(Color(0xFF2B2228), Offset(left + ww / 2, topY), Offset(left + ww / 2, topY + wh), strokeWidth = 5f)
            drawLine(Color(0xFF2B2228), Offset(left, topY + wh * 0.5f), Offset(left + ww, topY + wh * 0.5f), strokeWidth = 5f)
            // the desk and the lamp's shade
            drawRect(Brush.verticalGradient(listOf(Color(0xFF2A1C16), Night)), Offset(w * 0.45f, topY + wh), Size(w * 0.55f, h * 0.12f))
            val shade = Path().apply {
                moveTo(w * 0.86f, h * 0.56f); lineTo(w * 0.98f, h * 0.56f); lineTo(w * 1.0f, h * 0.64f); lineTo(w * 0.84f, h * 0.64f); close()
            }
            drawPath(shade, Brush.verticalGradient(listOf(Color(0xFFFFC27A), Color(0xFFB8682E))))
            // the page darkens toward the bottom so the content reads over it
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, Night), startY = h * 0.55f, endY = h))
        }
        LeafCluster(WindowLeaves, Modifier.fillMaxSize())
    }
}

// ---- pieces ----------------------------------------------------------------------------------------------------

private fun stage(p: Float, index: Int, length: Float = 0.4f): Float = ((p - index * 0.08f) / length).coerceIn(0f, 1f)

private fun Modifier.staged(opening: Animatable<Float, androidx.compose.animation.core.AnimationVector1D>, index: Int): Modifier = graphicsLayer {
    val p = stage(opening.value, index)
    val eased = 1f - (1f - p) * (1f - p)
    alpha = eased
    translationY = (1f - eased) * 22.dp.toPx()
}

/** a section rises in once, the first time it scrolls into view; never again on scrolling back */
@Composable
private fun Reveal(key: Int, revealed: androidx.compose.runtime.MutableState<Set<Int>>, motion: MotionLevel, content: @Composable () -> Unit) {
    if (motion == MotionLevel.Minimal || key in revealed.value) {
        content()
        return
    }
    val p = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        p.animateTo(1f, tween(420, easing = FastOutSlowInEasing))
        revealed.value = revealed.value + key
    }
    Box(Modifier.graphicsLayer { alpha = p.value; translationY = (1f - p.value) * 20.dp.toPx() }) { content() }
}

@Composable
private fun pressScale(): Pair<MutableInteractionSource, () -> Float> {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale = animateFloatAsState(if (pressed) 0.96f else 1f, spring(dampingRatio = 0.62f, stiffness = 650f), label = "setPress")
    return source to { scale.value }
}

@Composable
private fun SettingsSearchField(value: String, onChange: (String) -> Unit, modifier: Modifier) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(RoundedCornerShape(50))
            .background(Color(0xFF1B1B22).copy(alpha = 0.92f))
            .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(50))
            .padding(horizontal = 18.dp),
    ) {
        Icon(painterResource(R.drawable.search_outline), null, tint = Ink, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(12.dp))
        BasicTextField(
            value = value,
            onValueChange = { onChange(it.take(60)) },
            singleLine = true,
            textStyle = TextStyle(color = Ink, fontSize = 16.sp),
            cursorBrush = SolidColor(Amber),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            modifier = Modifier.weight(1f),
            decorationBox = { inner ->
                Box {
                    if (value.isEmpty()) Text(stringResource(R.string.etc_set_search), color = InkSoft, fontSize = 16.sp)
                    inner()
                }
            },
        )
        if (value.isNotEmpty()) {
            Icon(painterResource(R.drawable.close), stringResource(R.string.etc_cancel), tint = InkSoft, modifier = Modifier.size(20.dp).clip(CircleShape).clickable { onChange("") })
        }
    }
}

/** the feature card: REPLAY Blend, on a warm mountain dusk drawn at its right */
@Composable
private fun FeatureCard(modifier: Modifier, onClick: () -> Unit) {
    val (source, scale) = pressScale()
    Box(
        modifier
            .fillMaxWidth()
            .height(140.dp)
            .graphicsLayer { scaleX = scale(); scaleY = scale() }
            .clip(RoundedCornerShape(24.dp))
            .background(Brush.horizontalGradient(listOf(Color(0xFF241A18), NightCard)))
            .border(1.dp, Amber.copy(alpha = 0.35f), RoundedCornerShape(24.dp))
            .drawBehind {
                val w = size.width
                val h = size.height
                val sky = Path().apply { moveTo(w * 0.52f, h); lineTo(w * 0.70f, 0f); lineTo(w, 0f); lineTo(w, h); close() }
                drawPath(sky, Brush.verticalGradient(listOf(Color(0xFF3A2433), Color(0xFFB8643A), Color(0xFF2A1B22))))
                drawCircle(Color(0xFFFFC27A).copy(alpha = 0.85f), radius = h * 0.13f, center = Offset(w * 0.83f, h * 0.55f))
                val far = Path().apply { moveTo(w * 0.6f, h); lineTo(w * 0.72f, h * 0.55f); lineTo(w * 0.82f, h * 0.72f); lineTo(w * 0.9f, h * 0.5f); lineTo(w, h * 0.66f); lineTo(w, h); close() }
                drawPath(far, Color(0xFF2B1F2A))
                val near = Path().apply { moveTo(w * 0.55f, h); lineTo(w * 0.7f, h * 0.75f); lineTo(w * 0.8f, h * 0.85f); lineTo(w * 0.94f, h * 0.7f); lineTo(w, h * 0.8f); lineTo(w, h); close() }
                drawPath(near, Color(0xFF17121A))
            }
            .clickable(interactionSource = source, indication = null, onClick = onClick)
            .padding(20.dp),
    ) {
        Column(Modifier.align(Alignment.CenterStart).fillMaxWidth(0.62f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.group), null, tint = Amber, modifier = Modifier.size(26.dp))
                Spacer(Modifier.width(10.dp))
                Text(stringResource(R.string.etc_blend), color = Ink, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            }
            Text(stringResource(R.string.etc_set_feature_sub), color = InkSoft, fontSize = 14.sp, lineHeight = 19.sp, modifier = Modifier.padding(top = 6.dp))
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.align(Alignment.CenterEnd).size(40.dp).clip(RoundedCornerShape(12.dp)).background(Color.Black.copy(alpha = 0.35f)).border(1.dp, Amber.copy(alpha = 0.6f), RoundedCornerShape(12.dp)),
        ) { Icon(painterResource(R.drawable.navigate_next), null, tint = Ink, modifier = Modifier.size(22.dp)) }
    }
}

@Composable
private fun SectionTitle(icon: Int, text: String, modifier: Modifier) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier.padding(start = 22.dp, end = 22.dp, top = 18.dp, bottom = 10.dp)) {
        Icon(painterResource(icon), null, tint = Amber, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(12.dp))
        Text(text, color = Ink, fontSize = 21.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun QuickCard(q: Quick, modifier: Modifier, onClick: () -> Unit) {
    val (source, scale) = pressScale()
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .height(104.dp)
            .graphicsLayer { scaleX = scale(); scaleY = scale() }
            .clip(RoundedCornerShape(20.dp))
            .background(Brush.verticalGradient(listOf(q.color.copy(alpha = 0.20f), q.color.copy(alpha = 0.06f))))
            .border(1.dp, q.color.copy(alpha = 0.45f), RoundedCornerShape(20.dp))
            .clickable(interactionSource = source, indication = null, onClick = onClick)
            .padding(8.dp),
    ) {
        Icon(painterResource(q.icon), null, tint = q.color, modifier = Modifier.size(28.dp))
        Spacer(Modifier.height(10.dp))
        Text(stringResource(q.title), color = Ink, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** a card of rows, each opening its page or switching its preference; hairlines between them */
@Composable
private fun SettingsCard(rows: List<SettingRow>, dataSaver: Boolean, setDataSaver: (Boolean) -> Unit, open: (String) -> Unit) {
    Column(
        Modifier
            .padding(horizontal = 18.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(NightCard.copy(alpha = 0.94f))
            .border(1.dp, Hair, RoundedCornerShape(24.dp)),
    ) {
        rows.forEachIndexed { i, row ->
            if (i > 0) Spacer(Modifier.padding(start = 64.dp, end = 18.dp).fillMaxWidth().height(1.dp).background(Hair))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { if (row.toggle) setDataSaver(!dataSaver) else row.route?.let(open) }
                    .padding(horizontal = 18.dp, vertical = 14.dp),
            ) {
                Icon(painterResource(row.icon), null, tint = Ink.copy(alpha = 0.9f), modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(18.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(row.title), color = Ink, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(stringResource(row.subtitle), color = InkSoft, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (row.toggle) {
                    Switch(
                        checked = dataSaver,
                        onCheckedChange = setDataSaver,
                        colors = SwitchDefaults.colors(checkedTrackColor = Color(0xFF8A5A33), checkedThumbColor = Color(0xFFFFF4E8), uncheckedTrackColor = Color(0xFF2A2A30)),
                    )
                } else {
                    Icon(painterResource(R.drawable.navigate_next), null, tint = InkSoft, modifier = Modifier.size(22.dp))
                }
            }
        }
    }
}

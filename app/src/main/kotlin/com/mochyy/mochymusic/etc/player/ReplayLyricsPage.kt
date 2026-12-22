// ReplayLyricsPage.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.player

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.crossfade
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.animation.core.spring
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.FlagshipTransportLayout
import com.mochyy.mochymusic.modules.skin.SheetKind
import com.mochyy.mochymusic.ui.player.flagship.FlagshipTransportRow
import com.mochyy.mochymusic.ui.player.flagship.ReplayTransportLook
import com.mochyy.mochymusic.ui.player.styles.LivePosition
import com.mochyy.mochymusic.ui.player.styles.StyleActions
import com.mochyy.mochymusic.ui.player.styles.rememberStyleLyrics
import com.mochyy.mochymusic.ui.player.styles.rememberStyleTrack
import com.mochyy.mochymusic.ui.player.styles.withLyricsOffset
import com.mochyy.mochymusic.ui.utils.resize
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

private val Ink = Color(0xFFF4F1F8)
private val InkSoft = Color(0xFFF4F1F8).copy(alpha = 0.55f)

/**
 * REPLAY's lyrics page, after ETC Labs' design, over the player's own moving colours: the song card with its heart, the
 * synced lines with the one being sung large and lit in the song's colour (the lines before and after it dimmer the
 * further away they are), following the music and easing to each new line; scroll by hand and it stops following for a
 * few seconds, or use the side control to step or come back to the line being sung. Under it the live spectrum, the
 * seek line, the controls, and Lyrics / Queue / Equalizer / Details. Mochy's full lyrics page (translations, word timing,
 * sources) is one tap away in the ••• menu.
 *
 * ETC Labs' cinematic pass: the page sits on its own backdrop made from the playing song (CinematicBackdrop), so a blue
 * cover gives a midnight page, an orange one a warm amber one, a dark one a darker one, crossfading as songs change.
 * Lines with word timing from the lyrics source are sung word by word (LyricLine): words already sung settle into the
 * song's colour, the word being sung lifts a little and glows, the words to come stay quiet. Lines with only line
 * timing light as a whole, and a small chip says which kind of timing the lyrics have, so nothing pretends.
 */
@Composable
internal fun BoxScope.ReplayLyricsPage(
    actions: StyleActions,
    palette: () -> ReplayPalette,
    position: LivePosition,
    pulse: ReplayPulse,
    transportLook: ReplayTransportLook,
    topInset: androidx.compose.ui.unit.Dp,
    bottomInset: androidx.compose.ui.unit.Dp,
    onClose: () -> Unit,
) {
    val connection = LocalPlayerConnection.current
    val track = rememberStyleTrack()
    val liked = connection?.uiState?.trackInfo?.collectAsState()?.value?.liked == true
    val lyrics = rememberStyleLyrics(readings = true)
    // only this song's lyrics: right after a song change the previous song's lyrics are still loaded for a moment, and
    // following them against the new song's clock looked unsynced or lost; their lines in time order, so one line out
    // of order in a lyrics source can't stop the following part-way
    val playingId = connection?.mediaMetadata?.collectAsState()?.value?.id
    val lines = remember(lyrics, playingId) {
        if (lyrics.mediaId != null && playingId != null && lyrics.mediaId != playingId) emptyList()
        else lyrics.lines.sortedBy { it.time }
    }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    // the line being sung, worked out once a frame from the live position (read in a derived state, so the page
    // recomposes only when the line changes, not every frame)
    // the song's own lyrics offset applies here as on Mochy's lyrics page
    val lyricsPosition = position.withLyricsOffset()
    val lineTimes = remember(lines) { lines.map { it.time } }
    val current by remember(lineTimes, lyricsPosition) {
        derivedStateOf { currentLineIndex(lineTimes, lyricsPosition.positionMs()) }
    }
    val manualUntil = remember { mutableLongStateOf(0L) }
    // a finger on the words stops the following for a while (the list's own drags, so its scrolling is untouched)
    LaunchedEffect(listState) {
        listState.interactionSource.interactions.collect {
            // a drag whose end never arrives can't stop the following for ever: it comes back after 8 s at most
            if (it is androidx.compose.foundation.interaction.DragInteraction.Start) manualUntil.longValue = System.currentTimeMillis() + 8_000L
            if (it is androidx.compose.foundation.interaction.DragInteraction.Stop || it is androidx.compose.foundation.interaction.DragInteraction.Cancel) {
                manualUntil.longValue = System.currentTimeMillis() + 4_000L
            }
        }
    }
    LaunchedEffect(lines) {
        snapshotFlow { current }.collectLatest { index ->
            if (index < 0 || System.currentTimeMillis() < manualUntil.longValue) return@collectLatest
            listState.animateScrollToItem((index - 1).coerceAtLeast(0))
        }
    }
    // back to the line being sung once a finger lets go (after the pause), even if the line hasn't changed since,
    // and after a seek; checked four times a second, scrolling only when the page is somewhere else
    LaunchedEffect(lines) {
        while (true) {
            kotlinx.coroutines.delay(250)
            val index = current
            if (index < 0 || System.currentTimeMillis() < manualUntil.longValue || listState.isScrollInProgress) continue
            val target = (index - 1).coerceAtLeast(0)
            if (listState.firstVisibleItemIndex != target) listState.animateScrollToItem(target)
        }
    }
    val accent by animateColorAsState(palette().primary, tween(3_500), label = "lyricsAccent")
    val glow by animateColorAsState(palette().accent, tween(3_500), label = "lyricsGlow")
    val wordSynced = remember(lines) { lines.count { (it.words?.size ?: 0) > 1 } >= lines.size / 3 && lines.isNotEmpty() }
    val motion = com.mochyy.mochymusic.etc.perf.rememberMotionLevel()

    // the song's own cinematic backdrop under everything on this page
    CinematicBackdrop(track.artwork, palette, Modifier.matchParentSize())

    Column(Modifier.fillMaxSize().padding(top = topInset + 6.dp, bottom = bottomInset + 8.dp)) {
        // top: back to Playing, the wordmark, output, more
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            CircleButton(R.drawable.expand_more, stringResource(R.string.etc_tab_playing), onClose)
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { ReplayWordmark(Modifier.height(17.dp)) }
            CircleButton(R.drawable.cast, stringResource(R.string.etc_output)) { actions.onOpenSheet?.invoke(SheetKind.Output) }
            Spacer(Modifier.width(8.dp))
            CircleButton(R.drawable.more_horiz, stringResource(R.string.etc_player_more)) { actions.onOpenSheet?.invoke(SheetKind.PlayerMenu) }
        }
        Spacer(Modifier.height(14.dp))
        // the song card
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .padding(horizontal = 20.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.10f), Color.White.copy(alpha = 0.04f))))
                .border(1.dp, Brush.horizontalGradient(listOf(Color.Transparent, accent.copy(alpha = 0.8f), Color.Transparent)), RoundedCornerShape(24.dp))
                .padding(12.dp),
        ) {
            AsyncImage(
                model = track.artwork?.resize(240, 240),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(64.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFF16141C)),
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(track.title, color = Ink, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(track.artist, color = InkSoft, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            CircleButton(if (liked) R.drawable.favorite else R.drawable.favorite_border, stringResource(if (liked) R.string.etc_unlike else R.string.etc_like)) { connection?.toggleLike() }
        }
        // what kind of timing these lyrics really have
        if (lines.isNotEmpty()) {
            Text(
                stringResource(if (wordSynced) R.string.etc_lyrics_word_synced else R.string.etc_lyrics_line_synced),
                color = InkSoft,
                fontSize = 11.sp,
                letterSpacing = 1.sp,
                modifier = Modifier
                    .padding(start = 28.dp, top = 10.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.06f))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }

        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (lines.isEmpty()) {
                Column(Modifier.align(Alignment.Center).padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(R.string.etc_lyrics_none), color = InkSoft, fontSize = 16.sp)
                    Spacer(Modifier.height(12.dp))
                    Text(
                        stringResource(R.string.etc_lyrics_full),
                        color = Ink,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.1f)).clickable { actions.onLyrics?.invoke() }.padding(horizontal = 18.dp, vertical = 10.dp),
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(start = 28.dp, end = 64.dp, top = 40.dp, bottom = 220.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    itemsIndexed(lines, key = { i, line -> "$i-${line.time}" }) { index, line ->
                        val distance = kotlin.math.abs(index - current)
                        val on = index == current
                        val alpha by animateFloatAsState(if (on) 1f else (0.55f - 0.1f * distance).coerceIn(0.18f, 0.55f), tween(380), label = "lineAlpha")
                        val size by animateFloatAsState(if (on) 1f else 0.86f, tween(380), label = "lineSize")
                        // lines further from the one being sung go softly out of focus (Android 12+, full motion only)
                        val soft = if (!on && distance >= 2 && motion == com.mochyy.mochymusic.etc.perf.MotionLevel.Full && android.os.Build.VERSION.SDK_INT >= 31) 1.6.dp else 0.dp
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { connection?.seekTo(line.time) },
                        ) {
                            Spacer(
                                Modifier
                                    .size(width = 5.dp, height = 46.dp)
                                    .graphicsLayer { this.alpha = if (on) 1f else 0f }
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(accent),
                            )
                            Spacer(Modifier.width(14.dp))
                            LyricLine(
                                line = line,
                                active = on,
                                past = index < current,
                                position = lyricsPosition,
                                accent = accent,
                                glow = glow,
                                modifier = Modifier
                                    .graphicsLayer {
                                        this.alpha = alpha
                                        scaleX = size
                                        scaleY = size
                                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
                                    }
                                    .then(if (soft > 0.dp) Modifier.blur(soft) else Modifier),
                            )
                        }
                    }
                }
                // the side control: a line up, back to the line being sung, a line down
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 14.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = 0.08f))
                        .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(50))
                        .padding(vertical = 6.dp),
                ) {
                    StepButton(R.drawable.expand_less) {
                        manualUntil.longValue = System.currentTimeMillis() + 4_000L
                        scope.launch { listState.animateScrollToItem((listState.firstVisibleItemIndex - 1).coerceAtLeast(0)) }
                    }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.size(38.dp).clip(CircleShape).background(accent.copy(alpha = 0.85f)).clickable {
                            manualUntil.longValue = 0L
                            scope.launch { listState.animateScrollToItem((current - 1).coerceAtLeast(0)) }
                        },
                    ) { Image(painterResource(R.drawable.lyrics), stringResource(R.string.etc_lyrics_follow), colorFilter = ColorFilter.tint(Color.White), modifier = Modifier.size(18.dp)) }
                    StepButton(R.drawable.expand_more) {
                        manualUntil.longValue = System.currentTimeMillis() + 4_000L
                        scope.launch { listState.animateScrollToItem((listState.firstVisibleItemIndex + 1).coerceAtMost(lines.lastIndex)) }
                    }
                }
            }
        }

        // the live spectrum, small, over the seek line
        Spacer(
            Modifier
                .padding(horizontal = 80.dp)
                .fillMaxWidth()
                .height(34.dp)
                .graphicsLayer()
                .drawBehind {
                    val bands = pulse.bands()
                    val live = pulse.liveness()
                    val n = bands.size
                    val w = size.width / (n * 1.6f)
                    val p = palette()
                    for (i in 0 until n) {
                        val center = 1f - kotlin.math.abs(i - n / 2f) / (n / 2f)
                        val h = size.height * 0.8f * (0.08f + 0.92f * (bands[i] * live).coerceIn(0f, 1f)) * (0.4f + 0.6f * center)
                        val x = i * size.width / n + w / 2
                        val base = size.height * 0.8f
                        val tone = androidx.compose.ui.graphics.lerp(p.primary, p.accent, center)
                        drawLine(tone.copy(alpha = 0.35f + 0.65f * center), Offset(x, base), Offset(x, base - h), strokeWidth = w, cap = StrokeCap.Round)
                        // its faint reflection
                        drawLine(tone.copy(alpha = 0.12f * center), Offset(x, base + 2.dp.toPx()), Offset(x, base + 2.dp.toPx() + h * 0.25f), strokeWidth = w, cap = StrokeCap.Round)
                    }
                },
        )
        LyricsSeekLine(position, palette, Modifier.padding(horizontal = 28.dp))
        Spacer(Modifier.height(4.dp))
        FlagshipTransportRow(layout = FlagshipTransportLayout.REPLAY, replayLook = transportLook, modifier = Modifier.padding(horizontal = 14.dp))
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(horizontal = 20.dp)) {
            BottomTab(R.drawable.lyrics, stringResource(R.string.etc_tab_lyrics), true, accent, Modifier.weight(1f)) {}
            BottomTab(R.drawable.queue_music, stringResource(R.string.etc_up_next_open), false, accent, Modifier.weight(1f)) { actions.onQueue?.invoke() }
            BottomTab(R.drawable.sliders, stringResource(R.string.etc_equalizer), false, accent, Modifier.weight(1f)) { actions.onEqualizer?.invoke() }
            BottomTab(R.drawable.info, stringResource(R.string.etc_tab_details), false, accent, Modifier.weight(1f)) { actions.onOpenSheet?.invoke(SheetKind.SongDetails) }
        }
    }
}

@Composable
private fun LyricsSeekLine(position: LivePosition, palette: () -> ReplayPalette, modifier: Modifier) {
    val connection = LocalPlayerConnection.current
    val duration = com.mochyy.mochymusic.ui.player.styles.rememberDurationMs()
    val seconds = com.mochyy.mochymusic.ui.player.styles.rememberPlayedSeconds(position)
    Column(modifier.fillMaxWidth()) {
        Spacer(
            Modifier
                .fillMaxWidth()
                .height(24.dp)
                .graphicsLayer()
                .pointerInput(duration) {
                    detectTapGestures { connection?.seekTo((it.x / size.width * duration).toLong()) }
                }
                .drawBehind {
                    val y = size.height / 2
                    val f = (position.positionMs().toFloat() / duration).coerceIn(0f, 1f)
                    val p = palette()
                    drawLine(Color.White.copy(alpha = 0.18f), Offset(0f, y), Offset(size.width, y), strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round)
                    drawLine(Brush.horizontalGradient(listOf(p.primary, p.accent)), Offset(0f, y), Offset(size.width * f, y), strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round)
                    drawCircle(Color.White, radius = 7.dp.toPx(), center = Offset(size.width * f, y))
                },
        )
        Row(Modifier.fillMaxWidth()) {
            Text(com.mochyy.mochymusic.utils.makeTimeString(seconds * 1000L), color = InkSoft, fontSize = 13.sp)
            Spacer(Modifier.weight(1f))
            Text(if (duration > 1L) com.mochyy.mochymusic.utils.makeTimeString(duration) else "", color = InkSoft, fontSize = 13.sp)
        }
    }
}

@Composable
private fun CircleButton(icon: Int, description: String, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(46.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.08f)).border(1.dp, Color.White.copy(alpha = 0.12f), CircleShape).clickable(onClick = onClick),
    ) { Image(painterResource(icon), description, colorFilter = ColorFilter.tint(Ink), modifier = Modifier.size(22.dp)) }
}

@Composable
private fun StepButton(icon: Int, onClick: () -> Unit) {
    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(38.dp).clickable(onClick = onClick)) {
        Image(painterResource(icon), null, colorFilter = ColorFilter.tint(Ink), modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun BottomTab(icon: Int, label: String, on: Boolean, accent: Color, modifier: Modifier, onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(if (on) accent.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.06f))
            .border(1.dp, if (on) accent.copy(alpha = 0.8f) else Color.White.copy(alpha = 0.1f), RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
    ) {
        Image(painterResource(icon), null, colorFilter = ColorFilter.tint(Ink), modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(4.dp))
        Text(label, color = Ink, fontSize = 12.sp, maxLines = 1)
    }
}

// ---- the cinematic backdrop -------------------------------------------------------------------------------

/**
 * The page's backdrop, made from the playing song: its cover decoded tiny (40 px) and stretched to fill the page, which
 * blurs it for free (no blur effect runs, not even once), under a dark veil so the words stay readable; the song's
 * palette lights it from the top and the side; a ridge line along the bottom in the song's deep tone gives the page a
 * horizon. The cover crossfades and the colours ease over most of a second when the song changes, and a picture's
 * palette is the player's own, worked out once per picture. With no cover, REPLAY's dark base shows through.
 */
@Composable
private fun CinematicBackdrop(artwork: String?, palette: () -> ReplayPalette, modifier: Modifier) {
    val p = palette()
    val primary by animateColorAsState(p.primary, tween(4_500), label = "bdPrimary")
    val secondary by animateColorAsState(p.secondary, tween(4_500), label = "bdSecondary")
    val deep by animateColorAsState(p.deep, tween(4_500), label = "bdDeep")
    // REPLAY 2.0: the two lights drift slowly so the page feels alive; 12 steps a second, only while it's in front
    // (rememberSwayClock stops in the background and under minimal motion), and the veil keeps the words readable
    val drift = com.mochyy.mochymusic.etc.art.rememberSwayClock(periodMs = 26_000, fps = 12)
    val context = androidx.compose.ui.platform.LocalContext.current
    val request = remember(artwork) {
        coil3.request.ImageRequest.Builder(context)
            .data(artwork?.resize(120, 120))
            .size(40, 40)
            .crossfade(700)
            .build()
    }
    Box(modifier.background(Color(0xFF0B0B10))) {
        if (artwork != null) {
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                filterQuality = androidx.compose.ui.graphics.FilterQuality.High,
                modifier = Modifier.fillMaxSize().graphicsLayer { alpha = 0.55f },
            )
        }
        Spacer(
            Modifier
                .fillMaxSize()
                .drawWithCache {
                    val w = size.width
                    val h = size.height
                    val veil = Brush.verticalGradient(
                        0f to deep.copy(alpha = 0.55f).compositeOver(Color(0xFF07070B)).copy(alpha = 0.72f),
                        0.5f to Color(0xFF06060A).copy(alpha = 0.62f),
                        1f to Color(0xFF040406).copy(alpha = 0.90f),
                    )
                    val topLight = Brush.radialGradient(listOf(primary.copy(alpha = 0.30f), Color.Transparent), center = Offset(w * 0.85f, h * 0.05f), radius = w * 0.95f)
                    val sideLight = Brush.radialGradient(listOf(secondary.copy(alpha = 0.22f), Color.Transparent), center = Offset(w * 0.05f, h * 0.62f), radius = w * 0.8f)
                    val horizonGlow = Brush.verticalGradient(listOf(Color.Transparent, primary.copy(alpha = 0.18f), Color.Transparent), startY = h * 0.58f, endY = h * 0.8f)
                    val ridge = androidx.compose.ui.graphics.Path().apply {
                        moveTo(0f, h * 0.70f)
                        cubicTo(w * 0.18f, h * 0.64f, w * 0.30f, h * 0.69f, w * 0.45f, h * 0.66f)
                        cubicTo(w * 0.62f, h * 0.62f, w * 0.78f, h * 0.68f, w, h * 0.64f)
                        lineTo(w, h)
                        lineTo(0f, h)
                        close()
                    }
                    val ridgeFill = Brush.verticalGradient(listOf(deep.copy(alpha = 0.85f).compositeOver(Color(0xFF0A0A10)), Color(0xFF050507)), startY = h * 0.62f, endY = h)
                    onDrawBehind {
                        drawRect(veil)
                        val a = (drift?.value ?: 0f) * 2f * kotlin.math.PI.toFloat()
                        if (drift == null) {
                            drawRect(topLight)
                            drawRect(sideLight)
                        } else {
                            val top = Offset(w * (0.85f - 0.08f * kotlin.math.sin(a)), h * (0.05f + 0.04f * kotlin.math.cos(a)))
                            val side = Offset(w * (0.05f + 0.07f * kotlin.math.cos(a + 2f)), h * (0.62f + 0.05f * kotlin.math.sin(a + 2f)))
                            drawRect(Brush.radialGradient(listOf(primary.copy(alpha = 0.30f), Color.Transparent), center = top, radius = w * 0.95f))
                            drawRect(Brush.radialGradient(listOf(secondary.copy(alpha = 0.22f), Color.Transparent), center = side, radius = w * 0.8f))
                        }
                        drawRect(horizonGlow)
                        drawPath(ridge, ridgeFill, alpha = 0.75f)
                    }
                },
        )
    }
}

// ---- a lyric line ------------------------------------------------------------------------------------------

/**
 * One line. With word timing (from the lyrics source, never made up) the line being sung goes word by word: sung words
 * in the song's colour, the word being sung brighter, a touch larger and softly glowing, the coming words quiet. The
 * page recomposes this line only when the sung word changes, not every frame. A line without word timing lights as a
 * whole when it's reached.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun LyricLine(
    line: com.mochyy.mochymusic.lyrics.LyricsEntry,
    active: Boolean,
    past: Boolean,
    position: LivePosition,
    accent: Color,
    glow: Color,
    modifier: Modifier,
) {
    val words = line.words?.filter { it.text.isNotBlank() }?.takeIf { it.size > 1 }
    if (words == null || !active) {
        Text(
            text = line.text,
            color = when {
                active -> androidx.compose.ui.graphics.lerp(Ink, accent, 0.45f)
                past && words != null -> androidx.compose.ui.graphics.lerp(Ink, accent, 0.25f)
                else -> Ink
            },
            fontSize = 30.sp,
            lineHeight = 36.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
            modifier = modifier,
        )
        return
    }
    // the word being sung, from the live position (word times are in seconds); changes only at word boundaries
    val sung by remember(words, position) {
        derivedStateOf {
            val now = position.positionMs() / 1000.0
            var index = -1
            for (i in words.indices) if (words[i].startTime <= now) index = i else break
            index
        }
    }
    // spaced scripts get a space between words; scripts written without spaces keep their pieces together
    val spaced = line.text.contains(' ')
    androidx.compose.foundation.layout.FlowRow(modifier = modifier) {
        words.forEachIndexed { i, word ->
            val state = when {
                i < sung -> 2
                i == sung -> 1
                else -> 0
            }
            val color by animateColorAsState(
                when (state) {
                    1 -> androidx.compose.ui.graphics.lerp(Color.White, glow, 0.35f)
                    2 -> androidx.compose.ui.graphics.lerp(Ink, accent, 0.55f)
                    else -> Ink.copy(alpha = 0.42f)
                },
                tween(180),
                label = "wordColor",
            )
            val lift by animateFloatAsState(if (state == 1) 1.06f else 1f, spring(dampingRatio = 0.7f, stiffness = 500f), label = "wordLift")
            Text(
                text = if (spaced && i < words.lastIndex) word.text.trim() + " " else word.text.trim(),
                color = color,
                fontSize = 30.sp,
                lineHeight = 36.sp,
                fontWeight = FontWeight.Bold,
                style = androidx.compose.ui.text.TextStyle(
                    shadow = if (state == 1) androidx.compose.ui.graphics.Shadow(glow.copy(alpha = 0.55f), Offset.Zero, 18f) else null,
                ),
                modifier = Modifier.graphicsLayer {
                    scaleX = lift
                    scaleY = lift
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0.6f)
                },
            )
        }
    }
}

/**
 * The line being sung at [positionMs]: the last line starting at or before it, or -1 before the first. [times] are in
 * order (the page sorts them), so this is a binary search; one line out of order can't stall it.
 */
internal fun currentLineIndex(times: List<Long>, positionMs: Long): Int {
    var low = 0
    var high = times.lastIndex
    var found = -1
    while (low <= high) {
        val mid = (low + high) ushr 1
        if (times[mid] <= positionMs) {
            found = mid
            low = mid + 1
        } else {
            high = mid - 1
        }
    }
    return found
}

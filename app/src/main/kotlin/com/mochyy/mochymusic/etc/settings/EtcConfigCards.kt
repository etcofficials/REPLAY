// EtcConfigCards.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.R

/**
 * What a feature that needs ETC Labs' own registration is waiting for, said plainly where the feature would be:
 * a title, why it can't work in this build, and the exact steps that switch it on. Nothing on it pretends to work.
 */
@Composable
fun AwaitingConfigurationCard(title: String, body: String, steps: List<String>, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(22.dp)
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(1.dp, Color.White.copy(alpha = 0.08f), shape)
            .padding(horizontal = 20.dp, vertical = 18.dp),
    ) {
        Text(
            stringResource(R.string.etc_awaiting_label),
            color = MaterialTheme.colorScheme.primary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.sp,
        )
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        steps.forEachIndexed { i, step ->
            Text("${i + 1}. $step", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun DiscordAwaitingCard() {
    AwaitingConfigurationCard(
        title = stringResource(R.string.etc_discord_awaiting_title),
        body = stringResource(R.string.etc_discord_awaiting_body),
        steps = listOf(
            stringResource(R.string.etc_discord_awaiting_step1),
            stringResource(R.string.etc_discord_awaiting_step2),
            stringResource(R.string.etc_discord_awaiting_step3),
            stringResource(R.string.etc_discord_awaiting_step4),
        ),
    )
}

@Composable
fun GoogleAwaitingCard(modifier: Modifier = Modifier) {
    AwaitingConfigurationCard(
        title = stringResource(R.string.etc_google_awaiting_title),
        body = stringResource(R.string.etc_google_awaiting_body),
        steps = listOf(
            stringResource(R.string.etc_google_awaiting_step1),
            stringResource(R.string.etc_google_awaiting_step2),
            stringResource(R.string.etc_google_awaiting_step3),
            stringResource(R.string.etc_google_awaiting_step4),
        ),
        modifier = modifier,
    )
}

@Composable
fun DiscordNothingPlayingCard() {
    val shape = RoundedCornerShape(22.dp)
    Text(
        stringResource(R.string.etc_discord_nothing_playing),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(horizontal = 20.dp, vertical = 18.dp),
    )
}

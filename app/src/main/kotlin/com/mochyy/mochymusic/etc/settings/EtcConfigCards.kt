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
import com.mochyy.mochymusic.R

/** a plain card saying a feature isn't available in this version: a title and one sentence, nothing technical */
@Composable
fun UnavailableCard(title: String, body: String, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(22.dp)
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(1.dp, Color.White.copy(alpha = 0.08f), shape)
            .padding(horizontal = 20.dp, vertical = 18.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Discord status when this build has no REPLAY Discord application (what's needed is in docs/etc/CONFIGURATION.md) */
@Composable
fun DiscordAwaitingCard() {
    UnavailableCard(
        title = stringResource(R.string.discord_status_not_configured),
        body = stringResource(R.string.etc_discord_unavailable_body),
    )
}

/** REPLAY Account when this build has no REPLAY Cloud project (what's needed is in docs/etc/CONFIGURATION.md) */
@Composable
fun GoogleAwaitingCard(modifier: Modifier = Modifier) {
    UnavailableCard(
        title = stringResource(R.string.etc_google_unavailable_title),
        body = stringResource(R.string.etc_google_unavailable_body),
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

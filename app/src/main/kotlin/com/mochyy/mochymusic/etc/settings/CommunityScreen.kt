// CommunityScreen.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.settings

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.mochyy.mochymusic.BuildConfig
import com.mochyy.mochymusic.LocalPlayerAwareWindowInsets
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.etc.EtcBrand
import com.mochyy.mochymusic.etc.home.songEdge
import com.mochyy.mochymusic.etc.theme.LocalSongTheme

const val CommunityRoute = "etc_community"

/**
 * ETC Labs' own places, in one tidy screen: the Discord community, the support e-mail and the Instagram profile.
 * Every address comes from EtcBrand (one place). Nothing runs in the background: a tap opens the app that handles
 * the link, or the browser (or a chooser for mail) when that app isn't installed.
 */
@Composable
fun CommunityScreen(navController: NavController) {
    val context = LocalContext.current
    val theme = com.mochyy.mochymusic.etc.theme.LocalReplayTheme.current
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottom = LocalPlayerAwareWindowInsets.current.asPaddingValues().calculateBottomPadding()
    Column(Modifier.fillMaxSize().background(theme.background)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = top + 8.dp, start = 12.dp, end = 20.dp, bottom = 8.dp)) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(44.dp).clip(CircleShape).clickable { navController.navigateUp() }) {
                androidx.compose.foundation.Image(painterResource(R.drawable.arrow_back), stringResource(R.string.back_button_desc), colorFilter = ColorFilter.tint(theme.ink), modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.etc_community_title), color = theme.ink, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        }
        LazyColumn(
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = bottom + 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                ContactCard(
                    icon = R.drawable.discord, tint = Color(0xFF7C8CFF),
                    title = stringResource(R.string.etc_community_discord_title),
                    body = stringResource(R.string.etc_community_discord_body),
                    detail = EtcBrand.DiscordInviteUrl.removePrefix("https://"),
                    action = stringResource(R.string.etc_community_discord_action),
                ) { openDiscord(context) }
            }
            item {
                ContactCard(
                    icon = R.drawable.etc_mail, tint = null,
                    title = stringResource(R.string.etc_community_support_title),
                    body = stringResource(R.string.etc_community_support_body),
                    detail = EtcBrand.ContactEmail,
                    action = stringResource(R.string.etc_community_support_action),
                ) { emailSupport(context) }
            }
            item {
                ContactCard(
                    icon = R.drawable.etc_instagram, tint = null,
                    title = stringResource(R.string.etc_community_instagram_title),
                    body = stringResource(R.string.etc_community_instagram_body),
                    detail = EtcBrand.InstagramHandle,
                    action = stringResource(R.string.etc_community_instagram_action),
                ) { openInstagram(context) }
            }
        }
    }
}

@Composable
private fun ContactCard(icon: Int, tint: Color?, title: String, body: String, detail: String, action: String, onClick: () -> Unit) {
    val theme = com.mochyy.mochymusic.etc.theme.LocalReplayTheme.current
    val song = LocalSongTheme.current
    Column(
        Modifier
            .fillMaxWidth()
            .songEdge(radius = 22.dp, width = 1.dp, glow = 0.7f, alpha = 0.55f)
            .clip(RoundedCornerShape(22.dp))
            .background(theme.card)
            // a soft light in the song's colour from the corner
            .drawBehind { drawRect(Brush.radialGradient(listOf(song.value.primary.copy(alpha = 0.16f), Color.Transparent), center = Offset(size.width, 0f), radius = size.width * 0.9f)) }
            .clickable(onClick = onClick)
            .padding(18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.foundation.Image(painterResource(icon), null, colorFilter = tint?.let { ColorFilter.tint(it) }, modifier = Modifier.size(30.dp))
            Spacer(Modifier.width(14.dp))
            Text(title, color = theme.ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
        Text(body, color = theme.inkSoft, fontSize = 14.sp, modifier = Modifier.padding(top = 10.dp))
        Text(detail, color = theme.accent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 10.dp))
        Box(
            Modifier.padding(top = 14.dp).height(42.dp).clip(RoundedCornerShape(50)).background(theme.accent).padding(horizontal = 20.dp),
            contentAlignment = Alignment.Center,
        ) { Text(action, color = Color(0xFF14101A), fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
    }
}

// ---- opening the links: the app when it's installed, the browser (or a chooser) when it isn't

/** Opens [url] in [pkg] when that app is installed and handles it; otherwise in whatever opens web links. Returns false if nothing could. */
fun openLink(context: Context, url: String, pkg: String?): Boolean {
    val uri = Uri.parse(url)
    fun go(withPackage: String?): Boolean = try {
        context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).apply { if (withPackage != null) setPackage(withPackage) })
        true
    } catch (_: ActivityNotFoundException) {
        false
    }
    return (pkg != null && go(pkg)) || go(null)
}

fun openDiscord(context: Context) = openLink(context, EtcBrand.DiscordInviteUrl, "com.discord")

fun openInstagram(context: Context) = openLink(context, EtcBrand.InstagramUrl, "com.instagram.android")

/** the support e-mail address, a subject and a body, for the person's mail app */
fun supportMailIntent(subject: String, body: String): Intent =
    Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + EtcBrand.ContactEmail)).apply {
        putExtra(Intent.EXTRA_EMAIL, arrayOf(EtcBrand.ContactEmail))
        putExtra(Intent.EXTRA_SUBJECT, subject)
        putExtra(Intent.EXTRA_TEXT, body)
    }

fun emailSupport(context: Context): Boolean {
    val intent = supportMailIntent(
        subject = "REPLAY support (" + BuildConfig.VERSION_NAME + ")",
        body = "\n\n---\nREPLAY " + BuildConfig.VERSION_NAME + " (" + BuildConfig.VERSION_CODE + ")\nAndroid " + android.os.Build.VERSION.RELEASE + ", " + android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL,
    )
    return try {
        context.startActivity(Intent.createChooser(intent, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (_: ActivityNotFoundException) {
        // no mail app: the address goes to the clipboard so it can still be used
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        clipboard.setPrimaryClip(android.content.ClipData.newPlainText("ETC Labs support", EtcBrand.ContactEmail))
        android.widget.Toast.makeText(context, context.getString(R.string.etc_community_mail_copied, EtcBrand.ContactEmail), android.widget.Toast.LENGTH_LONG).show()
        false
    }
}

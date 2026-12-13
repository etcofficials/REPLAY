// LegalDocs.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.legal

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.edit
import androidx.navigation.NavController
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.AppTermsAcceptedKey
import com.mochyy.mochymusic.etc.EtcLegalAcceptedAtKey
import com.mochyy.mochymusic.etc.EtcPrivacyAcceptedKey
import com.mochyy.mochymusic.ui.component.SubSettingsScaffold
import com.mochyy.mochymusic.utils.dataStore
import kotlinx.coroutines.flow.first

/** REPLAY's two documents; their text is in res/raw */
enum class LegalDoc(val raw: Int, val route: String) {
    Terms(R.raw.replay_terms, "terms"),
    Privacy(R.raw.replay_privacy, "privacy"),
}

/**
 * REPLAY's Terms of Use and Privacy Policy: their current versions, reading them, and recording that they were
 * accepted. Mochy's terms were version 1; REPLAY's own Terms of Use start at 2, so anyone who accepted Mochy's (or an
 * earlier REPLAY build's) is asked once to accept REPLAY's. Bump a version only when a document changes materially.
 */
object LegalDocs {
    const val TermsVersion = 2
    const val PrivacyVersion = 1

    /** Settings: a document opened on its own */
    const val ViewerRoute = "etc_legal/{doc}"
    fun viewerRoute(doc: LegalDoc) = "etc_legal/${doc.route}"

    private val cache = HashMap<LegalDoc, String>()

    fun text(context: Context, doc: LegalDoc): String = synchronized(cache) {
        cache.getOrPut(doc) { context.resources.openRawResource(doc.raw).bufferedReader().use { it.readText() } }
    }

    /** the versions accepted and when, kept on this phone (and synced with the settings once REPLAY Cloud is on) */
    suspend fun recordAcceptance(context: Context) {
        context.dataStore.edit {
            it[AppTermsAcceptedKey] = TermsVersion
            it[EtcPrivacyAcceptedKey] = PrivacyVersion
            it[EtcLegalAcceptedAtKey] = System.currentTimeMillis()
        }
    }

    /** true when the person has accepted the current version of both */
    suspend fun accepted(context: Context): Boolean {
        val prefs = context.dataStore.data.first()
        return (prefs[AppTermsAcceptedKey] ?: 0) >= TermsVersion && (prefs[EtcPrivacyAcceptedKey] ?: 0) >= PrivacyVersion
    }
}

/**
 * A document set out for reading: its title, its version line, headings, paragraphs and bullet points, with a leading
 * "**Label:**" in bold. [bottomRoom] keeps the last lines clear of anything floating over the end.
 */
@Composable
fun LegalDocumentText(
    doc: LegalDoc,
    modifier: Modifier = Modifier,
    bottomRoom: Dp = 24.dp,
    ink: Color = Color.White,
    soft: Color = Color(0xFFBFC6C2),
    // false inside a page that already scrolls (a scroll inside a scroll would have no height to measure against)
    scrollable: Boolean = true,
) {
    val context = LocalContext.current
    val lines = remember(doc) { LegalDocs.text(context, doc).lines() }
    Column(
        modifier = modifier.then(if (scrollable) Modifier.verticalScroll(rememberScrollState()) else Modifier).padding(bottom = bottomRoom),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        lines.forEachIndexed { index, raw ->
            val line = raw.trimEnd()
            when {
                index == 0 -> Text(line, color = ink, fontSize = 22.sp, lineHeight = 27.sp, fontWeight = FontWeight.Bold)
                index == 1 -> Text(line, color = soft, fontSize = 13.sp)
                line.isBlank() -> Spacer(Modifier.height(2.dp))
                line.startsWith("## ") -> Text(line.removePrefix("## "), color = ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 10.dp))
                line.startsWith("- ") -> Text(withBold("•  " + line.removePrefix("- "), ink), color = soft, fontSize = 14.sp, lineHeight = 21.sp, modifier = Modifier.padding(start = 6.dp))
                else -> Text(withBold(line, ink), color = soft, fontSize = 14.sp, lineHeight = 21.sp)
            }
        }
    }
}

// "**Label:** rest" with the label in bold
private fun withBold(text: String, ink: Color): AnnotatedString = buildAnnotatedString {
    var rest = text
    while (true) {
        val start = rest.indexOf("**")
        val end = if (start >= 0) rest.indexOf("**", start + 2) else -1
        if (start < 0 || end < 0) {
            append(rest)
            break
        }
        append(rest.substring(0, start))
        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = ink)) { append(rest.substring(start + 2, end)) }
        rest = rest.substring(end + 2)
    }
}

/** Settings, About: a document on its own page */
@Composable
fun LegalViewerScreen(navController: NavController, docName: String?) {
    val doc = LegalDoc.entries.firstOrNull { it.route == docName } ?: LegalDoc.Terms
    val title = androidx.compose.ui.res.stringResource(if (doc == LegalDoc.Terms) R.string.etc_legal_terms else R.string.etc_legal_privacy)
    SubSettingsScaffold(title = title, onBack = { navController.navigateUp() }) {
        LegalDocumentText(doc, modifier = Modifier.padding(horizontal = 4.dp), bottomRoom = 48.dp, scrollable = false)
    }
}

/**
 * Shown over the app, once, when the person accepted an older version of the Terms of Use or the Privacy Policy than
 * the current one (including Mochy's original terms, version 1): the same page as during setup, and nothing else can be
 * used until it's accepted. It never shows during setup, which has its own copy of the page.
 */
@Composable
fun LegalReacceptGate(enabled: Boolean) {
    val context = LocalContext.current
    var due by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(enabled) {
        due = enabled && !LegalDocs.accepted(context)
    }
    if (!due) return
    androidx.compose.ui.window.Dialog(
        onDismissRequest = {},
        properties = androidx.compose.ui.window.DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        com.mochyy.mochymusic.ui.screens.setup.onboarding.TermsPage(entrance = { 1f }, onAgree = { due = false }, step = -1)
    }
}

/** a document over whatever is open (the About sheet has no page to navigate from) */
@Composable
fun LegalDocDialog(doc: LegalDoc, onDismiss: () -> Unit) {
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        androidx.compose.foundation.layout.Box(
            Modifier
                .fillMaxSize()
                .background(Color(0xFF0B0F0D))
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 22.dp),
        ) {
            LegalDocumentText(doc, modifier = Modifier.fillMaxSize().padding(top = 16.dp), bottomRoom = 80.dp)
            androidx.compose.material3.TextButton(
                onClick = onDismiss,
                modifier = Modifier.align(androidx.compose.ui.Alignment.BottomCenter).padding(bottom = 12.dp),
            ) { Text(androidx.compose.ui.res.stringResource(R.string.etc_migration_ok), fontSize = 16.sp) }
        }
    }
}

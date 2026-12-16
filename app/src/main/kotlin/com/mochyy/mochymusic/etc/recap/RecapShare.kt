// RecapShare.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.recap

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.FileProvider
import com.mochyy.mochymusic.R
import java.io.File
import java.time.format.TextStyle
import java.util.Locale

/** which parts of the recap go on a shared card; nothing about the account, and no listening records, is ever drawn */
data class ShareOptions(
    val time: Boolean = true,
    val songs: Boolean = true,
    val artists: Boolean = true,
    val personality: Boolean = true,
)

/** which card to draw */
enum class ShareKind(val key: String) { Summary("summary"), Time("time"), Songs("songs"), Artists("artists"), Personality("personality") }

/**
 * Draws a recap card as a 1080 x 1920 picture from the recap's own aggregated numbers (the same ones the stories show)
 * in the colours of the song on the page, saves it in the app's cache and returns an address the share sheet can read.
 * Only what the person ticked is drawn; the card is a picture, so it carries no names, ids or history.
 */
object RecapShare {
    private const val W = 1080
    private const val H = 1920

    fun personalityText(context: Context, p: PersonalityResult): String = when (p.kind) {
        Personality.Marathoner -> context.getString(R.string.etc_recap_p_marathoner, p.value)
        Personality.Loyalist -> context.getString(R.string.etc_recap_p_loyalist, p.value)
        Personality.Repeater -> context.getString(R.string.etc_recap_p_repeater, p.value)
        Personality.NightOwl -> context.getString(R.string.etc_recap_p_nightowl, p.value)
        Personality.EarlyBird -> context.getString(R.string.etc_recap_p_earlybird, p.value)
        Personality.Explorer -> context.getString(R.string.etc_recap_p_explorer, p.value)
        Personality.Balanced -> context.getString(R.string.etc_recap_p_balanced)
    }

    fun personalityTitle(context: Context, kind: Personality): String = context.getString(
        when (kind) {
            Personality.Marathoner -> R.string.etc_recap_pt_marathoner
            Personality.Loyalist -> R.string.etc_recap_pt_loyalist
            Personality.Repeater -> R.string.etc_recap_pt_repeater
            Personality.NightOwl -> R.string.etc_recap_pt_nightowl
            Personality.EarlyBird -> R.string.etc_recap_pt_earlybird
            Personality.Explorer -> R.string.etc_recap_pt_explorer
            Personality.Balanced -> R.string.etc_recap_pt_balanced
        },
    )

    fun render(context: Context, r: Recap, kind: ShareKind, options: ShareOptions, primary: Int, secondary: Int): Uri {
        val bitmap = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        draw(context, canvas, r, kind, options, primary, secondary)
        val dir = File(context.cacheDir, "recap_share").apply { mkdirs() }
        // old cards are tidied away: only the newest few stay
        dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(4)?.forEach { it.delete() }
        val file = File(dir, "replay-recap-${kind.key}-${System.currentTimeMillis()}.png")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        return FileProvider.getUriForFile(context, context.packageName + ".FileProvider", file)
    }

    private fun draw(context: Context, c: Canvas, r: Recap, kind: ShareKind, o: ShareOptions, primary: Int, secondary: Int) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = LinearGradient(0f, 0f, 0f, H.toFloat(), 0xFF0B0A10.toInt(), darken(primary, 0.35f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, W.toFloat(), H.toFloat(), paint)
        paint.shader = RadialGradient(W * 0.2f, H * 0.18f, W * 0.9f, withAlpha(primary, 0.55f), 0x00000000, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, W.toFloat(), H.toFloat(), paint)
        paint.shader = RadialGradient(W * 0.9f, H * 0.85f, W * 0.8f, withAlpha(secondary, 0.4f), 0x00000000, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, W.toFloat(), H.toFloat(), paint)

        val ink = 0xFFF4F1F8.toInt()
        val soft = 0xB8F4F1F8.toInt()
        val month = r.month.month.getDisplayName(TextStyle.FULL, Locale.getDefault()).uppercase() + " " + r.month.year
        val head = if (r.isFinal) month else context.getString(R.string.etc_recap_share_so_far, month)
        var y = 220f
        y = text(c, head, 64f, soft, y, bold = false, letterSpacing = 0.12f)
        y += 40f

        fun songLines(n: Int) = r.topSongs.take(n).mapIndexed { i, s -> "${i + 1}. ${s.title}" to s.artist }
        fun artistLines(n: Int) = r.topArtists.take(n).mapIndexed { i, a -> "${i + 1}. ${a.name}" to context.resources.getQuantityString(R.plurals.etc_recap_plays, a.plays, a.plays) }

        fun timeBlock() {
            y = text(c, context.getString(R.string.etc_recap_time_head), 56f, soft, y + 40f, bold = false)
            y = text(c, "${r.totalMinutes / 60}h ${r.totalMinutes % 60}m", 190f, primary, y + 190f, bold = true)
            y = text(c, context.getString(R.string.etc_recap_time_sub, r.tracksPlayed, r.distinctSongs, r.distinctArtists), 48f, ink, y + 50f, bold = false)
        }
        fun list(title: String, lines: List<Pair<String, String>>) {
            y = text(c, title, 56f, soft, y + 90f, bold = false)
            lines.forEach { (a, b) ->
                y = text(c, a, 64f, ink, y + 90f, bold = true)
                y = text(c, b, 46f, soft, y + 52f, bold = false)
            }
        }
        fun personalityBlock() {
            val p = r.personality ?: return
            y = text(c, context.getString(R.string.etc_recap_personality_head), 56f, soft, y + 90f, bold = false)
            y = text(c, personalityTitle(context, p.kind), 96f, primary, y + 120f, bold = true)
            y = textBlock(c, personalityText(context, p), 48f, ink, y + 40f)
        }

        when (kind) {
            ShareKind.Time -> timeBlock()
            ShareKind.Songs -> list(context.getString(R.string.etc_recap_top_songs), songLines(5))
            ShareKind.Artists -> list(context.getString(R.string.etc_recap_top_artists), artistLines(5))
            ShareKind.Personality -> personalityBlock()
            ShareKind.Summary -> {
                if (o.time) timeBlock()
                if (o.songs && r.topSongs.isNotEmpty()) list(context.getString(R.string.etc_recap_top_songs), songLines(3))
                if (o.artists && r.topArtists.isNotEmpty()) list(context.getString(R.string.etc_recap_top_artists), artistLines(3))
                if (o.personality) personalityBlock()
            }
        }
        text(c, "REPLAY by ETC Labs", 44f, soft, H - 140f, bold = true, letterSpacing = 0.08f)
    }

    private fun text(c: Canvas, s: String, size: Float, color: Int, baseline: Float, bold: Boolean, letterSpacing: Float = 0f): Float {
        val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            textSize = size
            typeface = if (bold) Typeface.create(Typeface.DEFAULT, Typeface.BOLD) else Typeface.DEFAULT
            this.letterSpacing = letterSpacing
        }
        val fitted = TextUtils.ellipsize(s, p, W - 160f, TextUtils.TruncateAt.END).toString()
        c.drawText(fitted, 80f, baseline, p)
        return baseline
    }

    /** a few lines of wrapped text */
    private fun textBlock(c: Canvas, s: String, size: Float, color: Int, top: Float): Float {
        val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; textSize = size }
        val layout = android.text.StaticLayout.Builder.obtain(s, 0, s.length, p, W - 160).setLineSpacing(10f, 1f).build()
        c.save(); c.translate(80f, top); layout.draw(c); c.restore()
        return top + layout.height
    }

    private fun withAlpha(color: Int, a: Float) = (color and 0x00FFFFFF) or ((a * 255).toInt().coerceIn(0, 255) shl 24)
    private fun darken(color: Int, f: Float): Int {
        val r = ((color shr 16) and 0xFF) * f
        val g = ((color shr 8) and 0xFF) * f
        val b = (color and 0xFF) * f
        return (0xFF shl 24) or (r.toInt() shl 16) or (g.toInt() shl 8) or b.toInt()
    }
}

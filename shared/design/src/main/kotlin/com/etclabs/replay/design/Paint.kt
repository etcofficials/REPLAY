// Paint.kt
// REPLAY (ETC LABS), shared by REPLAY for Android and REPLAY for Windows. REPLAY is built on Mochy Music by
// realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.etclabs.replay.design

import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * The drawing toolkit REPLAY's scenes and category artwork are painted with: skies, suns, clouds, ridges and hills,
 * water, cherry blossom branches, and the silhouettes (pagoda, torii, trees, city, figures) that give each card its
 * subject. Every shape is plain vector drawing, so it's sharp at any size and costs nothing to download; each scene is
 * painted once into a cached layer and only redrawn when its size or colours change.
 */
internal object Paint {
    fun sky(d: DrawScope, stops: List<Pair<Float, Color>>, top: Float = 0f, bottom: Float = d.size.height) {
        d.drawRect(Brush.verticalGradient(colorStops = stops.toTypedArray(), startY = top, endY = bottom), topLeft = Offset(0f, top), size = Size(d.size.width, bottom - top))
    }

    fun glow(d: DrawScope, center: Offset, radius: Float, color: Color, strength: Float = 1f) {
        d.drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.55f * strength), color.copy(alpha = 0.18f * strength), Color.Transparent), center, radius), radius, center)
    }

    fun sun(d: DrawScope, center: Offset, r: Float, core: Color, halo: Color) {
        glow(d, center, r * 7f, halo, 0.9f)
        glow(d, center, r * 2.6f, core, 1f)
        d.drawCircle(Brush.verticalGradient(listOf(core, lerp(core, halo, 0.5f)), center.y - r, center.y + r), r, center)
    }

    fun moon(d: DrawScope, center: Offset, r: Float, color: Color, sky: Color) {
        glow(d, center, r * 4f, color, 0.6f)
        d.drawCircle(color, r, center)
        d.drawCircle(sky, r * 0.86f, center + Offset(r * 0.45f, -r * 0.2f))
    }

    /** a soft cloud lit from below: several overlapping puffs, darker on top, glowing at the bottom */
    fun cloud(d: DrawScope, center: Offset, w: Float, h: Float, top: Color, bottom: Color, seed: Int) {
        val rnd = Random(seed)
        val puffs = 11
        for (i in 0 until puffs) {
            val t = i / (puffs - 1f)
            val x = center.x - w / 2 + w * t + (rnd.nextFloat() - 0.5f) * w * 0.08f
            val bump = sin(t * PI).toFloat()
            val rw = w * (0.16f + 0.10f * bump + rnd.nextFloat() * 0.05f)
            val rh = h * (0.45f + 0.45f * bump + rnd.nextFloat() * 0.12f)
            val y = center.y + h * 0.25f - rh * 0.5f
            d.drawOval(
                Brush.verticalGradient(listOf(top, bottom), y - rh / 2, y + rh / 2),
                topLeft = Offset(x - rw, y - rh / 2), size = Size(rw * 2, rh),
            )
        }
    }

    /** a band of thin cloud streaks across the sky */
    fun streaks(d: DrawScope, y: Float, color: Color, seed: Int, count: Int = 5) {
        val rnd = Random(seed)
        repeat(count) {
            val cx = d.size.width * rnd.nextFloat()
            val cy = y + (rnd.nextFloat() - 0.5f) * d.size.height * 0.06f
            val w = d.size.width * (0.25f + rnd.nextFloat() * 0.35f)
            val h = d.size.height * (0.008f + rnd.nextFloat() * 0.01f)
            d.drawOval(Brush.horizontalGradient(listOf(Color.Transparent, color, Color.Transparent), cx - w / 2, cx + w / 2), Offset(cx - w / 2, cy - h / 2), Size(w, h))
        }
    }

    /** a mountain range: jagged peaks across the width, each face shaded */
    fun ridge(d: DrawScope, baseY: Float, height: Float, color: Color, seed: Int, peaks: Int = 6, shade: Float = 0.12f) {
        val rnd = Random(seed)
        val w = d.size.width
        val pts = ArrayList<Offset>()
        pts += Offset(-w * 0.05f, baseY)
        val step = w * 1.1f / (peaks * 2)
        var x = -w * 0.05f
        for (i in 0 until peaks * 2) {
            x += step * (0.7f + rnd.nextFloat() * 0.6f)
            val up = i % 2 == 0
            val y = if (up) baseY - height * (0.55f + rnd.nextFloat() * 0.45f) else baseY - height * (0.15f + rnd.nextFloat() * 0.25f)
            pts += Offset(x, y)
        }
        pts += Offset(w * 1.05f, baseY)
        val p = Path().apply { moveTo(pts[0].x, pts[0].y); pts.drop(1).forEach { lineTo(it.x, it.y) }; lineTo(w * 1.05f, d.size.height); lineTo(-w * 0.05f, d.size.height); close() }
        d.drawPath(p, color)
        // the shaded side of each peak
        for (i in 1 until pts.size - 1 step 2) {
            val peak = pts[i]
            val next = pts.getOrNull(i + 1) ?: continue
            val s = Path().apply { moveTo(peak.x, peak.y); lineTo(next.x, next.y); lineTo(next.x, baseY + height); lineTo(peak.x + (next.x - peak.x) * 0.2f, baseY + height); close() }
            d.drawPath(s, Color.Black.copy(alpha = shade))
        }
    }

    /** rolling hills: a smooth line across the width */
    fun hills(d: DrawScope, baseY: Float, amp: Float, color: Color, seed: Int, waves: Int = 3, bottom: Float = d.size.height) {
        val rnd = Random(seed)
        val w = d.size.width
        val p = Path()
        p.moveTo(0f, bottom)
        p.lineTo(0f, baseY)
        val n = waves * 2
        var prev = Offset(0f, baseY)
        for (i in 1..n) {
            val x = w * i / n
            val y = baseY + (if (i % 2 == 1) -amp else amp * 0.3f) * (0.6f + rnd.nextFloat() * 0.6f)
            val c1 = Offset(prev.x + (x - prev.x) * 0.5f, prev.y)
            val c2 = Offset(prev.x + (x - prev.x) * 0.5f, y)
            p.cubicTo(c1.x, c1.y, c2.x, c2.y, x, y)
            prev = Offset(x, y)
        }
        p.lineTo(w, bottom)
        p.close()
        d.drawPath(p, color)
    }

    /** a line of round treetops along [baseY] */
    fun treeline(d: DrawScope, baseY: Float, size: Float, color: Color, seed: Int, from: Float = 0f, to: Float = d.size.width) {
        val rnd = Random(seed)
        var x = from
        while (x < to) {
            val r = size * (0.5f + rnd.nextFloat() * 0.6f)
            d.drawCircle(color, r, Offset(x, baseY - r * 0.4f))
            x += r * (1.0f + rnd.nextFloat() * 0.5f)
        }
        d.drawRect(color, Offset(from, baseY - size * 0.1f), Size(to - from, d.size.height - baseY + size))
    }

    /** a pine/cedar silhouette */
    fun pine(d: DrawScope, base: Offset, h: Float, color: Color) {
        val w = h * 0.42f
        val p = Path()
        for (i in 0 until 4) {
            val top = base.y - h + h * 0.22f * i
            val ww = w * (0.45f + 0.18f * i)
            p.moveTo(base.x, top)
            p.lineTo(base.x + ww / 2, top + h * 0.32f)
            p.lineTo(base.x - ww / 2, top + h * 0.32f)
            p.close()
        }
        d.drawPath(p, color)
        d.drawRect(color, Offset(base.x - h * 0.03f, base.y - h * 0.1f), Size(h * 0.06f, h * 0.1f))
    }

    /** water from [top] down, with the light's reflection broken into streaks under [lightX] */
    fun water(d: DrawScope, top: Float, bottom: Float, deep: Color, near: Color, light: Color, lightX: Float, seed: Int) {
        d.drawRect(Brush.verticalGradient(listOf(near, deep), top, bottom), Offset(0f, top), Size(d.size.width, bottom - top))
        val rnd = Random(seed)
        val rows = 14
        for (i in 0 until rows) {
            val t = i / rows.toFloat()
            val y = top + (bottom - top) * t * t + 2f
            val w = d.size.width * (0.04f + 0.10f * (1 - t)) * (0.6f + rnd.nextFloat())
            val x = lightX + (rnd.nextFloat() - 0.5f) * w * 0.6f
            d.drawLine(light.copy(alpha = 0.55f * (1 - t * 0.7f)), Offset(x - w / 2, y), Offset(x + w / 2, y), strokeWidth = 1.2f + 2.2f * t, cap = StrokeCap.Round)
        }
    }

    fun stars(d: DrawScope, count: Int, area: Rect, color: Color, seed: Int) {
        val rnd = Random(seed)
        repeat(count) {
            val c = Offset(area.left + area.width * rnd.nextFloat(), area.top + area.height * rnd.nextFloat())
            val r = 0.6f + rnd.nextFloat() * 1.4f
            d.drawCircle(color.copy(alpha = 0.35f + rnd.nextFloat() * 0.6f), r * d.density / 2f, c)
        }
    }

    // ---- cherry blossoms ------------------------------------------------------------------------------------

    /** one five-petal blossom */
    fun flower(d: DrawScope, c: Offset, r: Float, rot: Float, petal: Color, heart: Color) {
        d.rotate(rot, c) {
            for (i in 0 until 5) {
                val a = (i * 72f - 90f) * (PI / 180f).toFloat()
                val pc = Offset(c.x + cos(a) * r * 0.52f, c.y + sin(a) * r * 0.52f)
                rotate(i * 72f, pc) {
                    drawOval(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.95f).compositeOver(petal, 0.25f), petal), pc, r * 0.6f), Offset(pc.x - r * 0.36f, pc.y - r * 0.5f), Size(r * 0.72f, r))
                }
            }
            drawCircle(heart, r * 0.2f, c)
        }
    }

    /**
     * A blossoming branch from [from] to [to], bending by [bend] (a share of its length, to its left), [thick] at its
     * base: tapering wood with twigs, and clusters of flowers along it.
     */
    fun branch(d: DrawScope, from: Offset, to: Offset, bend: Float, thick: Float, wood: Color, petals: List<Color>, heart: Color, seed: Int, density: Float = 1f) {
        val rnd = Random(seed)
        val dx = to.x - from.x
        val dy = to.y - from.y
        val len = kotlin.math.sqrt(dx * dx + dy * dy)
        val nx = -dy / len
        val ny = dx / len
        fun at(t: Float): Offset {
            val b = sin(t * PI).toFloat() * bend * len
            return Offset(from.x + dx * t + nx * b, from.y + dy * t + ny * b)
        }
        // the wood: a tapering band drawn as many short round strokes, lit along its upper edge
        val steps = 40
        for (i in 0 until steps) {
            val t0 = i / steps.toFloat()
            val t1 = (i + 1) / steps.toFloat()
            d.drawLine(wood, at(t0), at(t1), strokeWidth = thick * (1f - t0 * 0.8f), cap = StrokeCap.Round)
        }
        for (i in 0 until steps) {
            val t0 = i / steps.toFloat()
            val t1 = (i + 1) / steps.toFloat()
            val lift = Offset(nx * thick * 0.2f * (1f - t0), ny * thick * 0.2f * (1f - t0))
            d.drawLine(lerp(wood, Color(0xFFB98A9A), 0.35f), at(t0) - lift, at(t1) - lift, strokeWidth = thick * 0.18f * (1f - t0 * 0.8f), cap = StrokeCap.Round)
        }
        // twigs, each with its own blossoms
        val twigs = (4 + (len / (d.size.width * 0.08f)).toInt()).coerceAtMost(12)
        val tips = ArrayList<Offset>()
        repeat(twigs) {
            val t = 0.2f + rnd.nextFloat() * 0.75f
            val start = at(t)
            val side = if (rnd.nextBoolean()) 1f else -1f
            val tl = len * (0.10f + rnd.nextFloat() * 0.14f)
            val ang = kotlin.math.atan2(dy, dx) + side * (0.5f + rnd.nextFloat() * 0.7f)
            val end = Offset(start.x + cos(ang) * tl, start.y + sin(ang) * tl)
            d.drawLine(wood, start, end, strokeWidth = thick * (0.45f - t * 0.3f).coerceAtLeast(0.12f), cap = StrokeCap.Round)
            tips += end
            tips += Offset((start.x + end.x) / 2, (start.y + end.y) / 2)
        }
        tips += to
        // blossoms all along the branch too, not only at its tips
        for (k in 3..9) tips += at(k / 10f)
        // the flowers: a few soft out-of-focus blooms behind, small crisp clusters in front, the wood showing between
        val r0 = minOf(thick * 0.75f, d.size.minDimension * 0.03f)
        for (c in tips) {
            repeat((2 * density).toInt().coerceAtLeast(1)) {
                val o = Offset(c.x + (rnd.nextFloat() - 0.5f) * r0 * 3f, c.y + (rnd.nextFloat() - 0.5f) * r0 * 2.6f)
                d.drawCircle(petals[rnd.nextInt(petals.size)].copy(alpha = 0.28f), r0 * (0.8f + rnd.nextFloat() * 0.6f), o)
            }
        }
        for (c in tips) {
            repeat((3 * density).toInt().coerceAtLeast(2)) {
                val o = Offset(c.x + (rnd.nextFloat() - 0.5f) * r0 * 2.6f, c.y + (rnd.nextFloat() - 0.5f) * r0 * 2.2f)
                flower(d, o, r0 * (0.7f + rnd.nextFloat() * 0.5f), rnd.nextFloat() * 72f, petals[rnd.nextInt(petals.size)], heart)
            }
            // a bud
            d.drawCircle(petals.last(), r0 * 0.22f, Offset(c.x + (rnd.nextFloat() - 0.5f) * r0 * 3.4f, c.y + (rnd.nextFloat() - 0.5f) * r0 * 3f))
        }
    }

    /** a rounded bush of blossom (the lower corners of a scene) */
    fun blossomBush(d: DrawScope, c: Offset, w: Float, h: Float, petals: List<Color>, heart: Color, seed: Int) {
        val rnd = Random(seed)
        repeat(26) {
            val o = Offset(c.x + (rnd.nextFloat() - 0.5f) * w, c.y + (rnd.nextFloat() - 0.5f) * h)
            d.drawCircle(petals[rnd.nextInt(petals.size)].copy(alpha = 0.3f), w * (0.06f + rnd.nextFloat() * 0.07f), o)
        }
        repeat(30) {
            val o = Offset(c.x + (rnd.nextFloat() - 0.5f) * w * 0.9f, c.y + (rnd.nextFloat() - 0.5f) * h * 0.9f)
            flower(d, o, w * (0.035f + rnd.nextFloat() * 0.03f), rnd.nextFloat() * 72f, petals[rnd.nextInt(petals.size)], heart)
        }
    }

    // ---- silhouettes -----------------------------------------------------------------------------------------

    /** a pagoda of [tiers] storeys standing on [base], [h] tall, with warm lit windows */
    fun pagoda(d: DrawScope, base: Offset, h: Float, tiers: Int, body: Color, roof: Color, window: Color) {
        val tierH = h / (tiers + 0.9f)
        var y = base.y
        for (i in 0 until tiers) {
            val bw = h * (0.42f - i * 0.065f)
            val bodyH = tierH * 0.55f
            // the storey with its lit windows
            d.drawRect(body, Offset(base.x - bw / 2, y - bodyH), Size(bw, bodyH))
            val wins = 3
            for (k in 0 until wins) {
                val ww = bw / (wins * 2f)
                val wx = base.x - bw / 2 + ww * 0.5f + k * ww * 2f
                glow(d, Offset(wx + ww / 2, y - bodyH * 0.5f), ww * 2.2f, window, 0.45f)
                d.drawRect(window, Offset(wx, y - bodyH * 0.78f), Size(ww, bodyH * 0.56f))
            }
            y -= bodyH
            // the roof, its eaves turned up at the ends
            val rw = bw * 1.55f
            val rh = tierH * 0.42f
            val p = Path().apply {
                moveTo(base.x - rw / 2 - rh * 0.6f, y - rh * 0.55f)
                cubicTo(base.x - rw / 2, y + rh * 0.05f, base.x - rw / 4, y - rh * 0.05f, base.x, y - rh * 0.1f)
                cubicTo(base.x + rw / 4, y - rh * 0.05f, base.x + rw / 2, y + rh * 0.05f, base.x + rw / 2 + rh * 0.6f, y - rh * 0.55f)
                cubicTo(base.x + rw * 0.3f, y - rh * 0.55f, base.x + bw * 0.25f, y - rh * 1.1f, base.x, y - rh * 1.2f)
                cubicTo(base.x - bw * 0.25f, y - rh * 1.1f, base.x - rw * 0.3f, y - rh * 0.55f, base.x - rw / 2 - rh * 0.6f, y - rh * 0.55f)
                close()
            }
            d.drawPath(p, roof)
            y -= rh * 1.05f
        }
        // the spire
        d.drawLine(roof, Offset(base.x, y), Offset(base.x, y - tierH * 0.9f), strokeWidth = h * 0.018f, cap = StrokeCap.Round)
        for (k in 1..4) d.drawLine(roof, Offset(base.x - h * 0.02f, y - tierH * 0.15f * k), Offset(base.x + h * 0.02f, y - tierH * 0.15f * k), strokeWidth = h * 0.008f)
    }

    /** a torii gate standing on [base], [h] tall */
    fun torii(d: DrawScope, base: Offset, h: Float, color: Color) {
        val w = h * 1.05f
        val post = h * 0.075f
        d.drawRect(color, Offset(base.x - w * 0.36f - post / 2, base.y - h * 0.86f), Size(post, h * 0.86f))
        d.drawRect(color, Offset(base.x + w * 0.36f - post / 2, base.y - h * 0.86f), Size(post, h * 0.86f))
        d.drawRect(color, Offset(base.x - w * 0.44f, base.y - h * 0.70f), Size(w * 0.88f, h * 0.06f))
        val top = Path().apply {
            moveTo(base.x - w * 0.58f, base.y - h * 0.95f)
            cubicTo(base.x - w * 0.3f, base.y - h * 0.86f, base.x + w * 0.3f, base.y - h * 0.86f, base.x + w * 0.58f, base.y - h * 0.95f)
            lineTo(base.x + w * 0.52f, base.y - h * 0.84f)
            cubicTo(base.x + w * 0.3f, base.y - h * 0.78f, base.x - w * 0.3f, base.y - h * 0.78f, base.x - w * 0.52f, base.y - h * 0.84f)
            close()
        }
        d.drawPath(top, color)
        d.drawRect(color, Offset(base.x - post * 0.35f, base.y - h * 0.84f), Size(post * 0.7f, h * 0.15f))
    }

    /** a flat-topped acacia tree */
    fun acacia(d: DrawScope, base: Offset, h: Float, color: Color) {
        d.drawLine(color, base, Offset(base.x - h * 0.05f, base.y - h * 0.62f), strokeWidth = h * 0.05f, cap = StrokeCap.Round)
        d.drawLine(color, Offset(base.x - h * 0.03f, base.y - h * 0.45f), Offset(base.x + h * 0.22f, base.y - h * 0.7f), strokeWidth = h * 0.03f, cap = StrokeCap.Round)
        d.drawLine(color, Offset(base.x - h * 0.04f, base.y - h * 0.55f), Offset(base.x - h * 0.3f, base.y - h * 0.72f), strokeWidth = h * 0.03f, cap = StrokeCap.Round)
        d.drawOval(color, Offset(base.x - h * 0.6f, base.y - h * 0.86f), Size(h * 1.2f, h * 0.2f))
        d.drawOval(color, Offset(base.x - h * 0.42f, base.y - h * 0.96f), Size(h * 0.8f, h * 0.18f))
    }

    /** a city skyline along [baseY] with a few lit windows */
    fun city(d: DrawScope, baseY: Float, maxH: Float, color: Color, lit: Color, seed: Int, from: Float = 0f, to: Float = d.size.width) {
        val rnd = Random(seed)
        var x = from
        while (x < to) {
            val bw = maxH * (0.16f + rnd.nextFloat() * 0.22f)
            val bh = maxH * (0.3f + rnd.nextFloat() * 0.7f)
            d.drawRect(color, Offset(x, baseY - bh), Size(bw, bh + 2f))
            val cols = (bw / (maxH * 0.06f)).toInt().coerceAtLeast(1)
            val rows = (bh / (maxH * 0.08f)).toInt()
            for (r in 0 until rows) for (c in 0 until cols) if (rnd.nextFloat() < 0.22f) {
                d.drawRect(lit.copy(alpha = 0.5f + rnd.nextFloat() * 0.5f), Offset(x + bw * (c + 0.3f) / cols, baseY - bh + maxH * 0.08f * (r + 0.4f)), Size(bw / cols * 0.4f, maxH * 0.03f))
            }
            x += bw + maxH * 0.02f
        }
    }

    /** a figure seen from behind wearing headphones, its shoulders at [base], [h] tall */
    fun listener(d: DrawScope, base: Offset, h: Float, color: Color, rim: Color) {
        val head = Offset(base.x, base.y - h * 0.72f)
        val hr = h * 0.15f
        val body = Path().apply {
            moveTo(base.x - h * 0.42f, base.y)
            cubicTo(base.x - h * 0.40f, base.y - h * 0.35f, base.x - h * 0.22f, base.y - h * 0.48f, base.x, base.y - h * 0.5f)
            cubicTo(base.x + h * 0.22f, base.y - h * 0.48f, base.x + h * 0.40f, base.y - h * 0.35f, base.x + h * 0.42f, base.y)
            close()
        }
        d.drawPath(body, color)
        d.drawRect(color, Offset(base.x - hr * 0.45f, head.y + hr * 0.6f), Size(hr * 0.9f, h * 0.12f))
        d.drawCircle(color, hr, head)
        // the headphones, with a little light catching their band
        d.drawArc(rim, 200f, 140f, false, Offset(head.x - hr * 1.12f, head.y - hr * 1.15f), Size(hr * 2.24f, hr * 2.1f), style = Stroke(width = hr * 0.22f, cap = StrokeCap.Round))
        d.drawRoundRect(color, Offset(head.x - hr * 1.25f, head.y - hr * 0.25f), Size(hr * 0.42f, hr * 0.8f), androidx.compose.ui.geometry.CornerRadius(hr * 0.2f))
        d.drawRoundRect(color, Offset(head.x + hr * 0.83f, head.y - hr * 0.25f), Size(hr * 0.42f, hr * 0.8f), androidx.compose.ui.geometry.CornerRadius(hr * 0.2f))
        d.drawArc(rim.copy(alpha = 0.7f), 250f, 70f, false, Offset(head.x - hr, head.y - hr), Size(hr * 2, hr * 2), style = Stroke(width = hr * 0.08f))
    }

    /** headphones resting on a surface at [c], [w] wide, a play mark glowing on the near ear cup */
    fun headphones(d: DrawScope, c: Offset, w: Float, body: Color, rim: Color, light: Color) {
        val h = w * 0.62f
        d.drawArc(body, 190f, 160f, false, Offset(c.x - w / 2, c.y - h), Size(w, h * 1.5f), style = Stroke(width = w * 0.12f, cap = StrokeCap.Round))
        d.drawArc(rim.copy(alpha = 0.55f), 200f, 70f, false, Offset(c.x - w / 2 + w * 0.02f, c.y - h + w * 0.02f), Size(w - w * 0.04f, h * 1.5f), style = Stroke(width = w * 0.025f, cap = StrokeCap.Round))
        val cup = Size(w * 0.38f, w * 0.46f)
        d.drawRoundRect(lerp(body, Color.Black, 0.35f), Offset(c.x + w * 0.24f, c.y - cup.height * 0.45f), Size(cup.width * 0.9f, cup.height), androidx.compose.ui.geometry.CornerRadius(cup.width * 0.4f))
        d.drawRoundRect(body, Offset(c.x - w * 0.63f, c.y - cup.height * 0.35f), cup, androidx.compose.ui.geometry.CornerRadius(cup.width * 0.42f))
        val pc = Offset(c.x - w * 0.44f, c.y + cup.height * 0.15f)
        glow(d, pc, w * 0.35f, light, 0.9f)
        val tri = Path().apply {
            moveTo(pc.x - w * 0.05f, pc.y - w * 0.07f); lineTo(pc.x + w * 0.075f, pc.y); lineTo(pc.x - w * 0.05f, pc.y + w * 0.07f); close()
        }
        d.drawPath(tri, light, style = Stroke(width = w * 0.016f, cap = StrokeCap.Round))
        d.drawRoundRect(rim.copy(alpha = 0.45f), Offset(c.x - w * 0.63f, c.y - cup.height * 0.35f), cup, androidx.compose.ui.geometry.CornerRadius(cup.width * 0.42f), style = Stroke(width = w * 0.012f))
    }

    fun rain(d: DrawScope, color: Color, seed: Int, count: Int = 70) {
        val rnd = Random(seed)
        repeat(count) {
            val x = d.size.width * rnd.nextFloat()
            val y = d.size.height * rnd.nextFloat()
            val l = d.size.height * (0.03f + rnd.nextFloat() * 0.05f)
            d.drawLine(color.copy(alpha = 0.25f + rnd.nextFloat() * 0.4f), Offset(x, y), Offset(x - l * 0.2f, y + l), strokeWidth = 1.2f, cap = StrokeCap.Round)
        }
    }

    fun vignette(d: DrawScope, strength: Float = 0.45f) {
        d.drawRect(Brush.radialGradient(listOf(Color.Transparent, Color.Black.copy(alpha = strength)), Offset(d.size.width / 2, d.size.height * 0.45f), d.size.maxDimension * 0.75f))
    }

    fun translate(d: DrawScope, dx: Float, dy: Float, block: DrawScope.() -> Unit) = d.translate(dx, dy, block)
}

internal fun Color.compositeOver(base: Color, amount: Float): Color = lerp(base, this, amount)

/**
 * Paints [paint] once into a picture the size of this box and draws that picture from then on: a scene or a card is
 * hundreds of shapes, and redrawing them on every frame (petals falling, a list scrolling) is what makes a phone
 * stutter. Painted again only when the size or the inputs [paint] reads change.
 */
fun androidx.compose.ui.Modifier.paintedOnce(factor: Float = 1f, paint: DrawScope.() -> Unit): androidx.compose.ui.Modifier =
    this.then(androidx.compose.ui.Modifier.drawWithCache {
        // a soft scene can be painted at a fraction of the screen's resolution and drawn stretched: [scale] 0.5 is a
        // quarter of the work and memory, and looks the same for gradients, haze and silhouettes
        val w = (size.width * factor).toInt()
        val h = (size.height * factor).toInt()
        if (w <= 0 || h <= 0) return@drawWithCache onDrawBehind { }
        val picture = androidx.compose.ui.graphics.ImageBitmap(w, h)
        val small = androidx.compose.ui.geometry.Size(w.toFloat(), h.toFloat())
        androidx.compose.ui.graphics.drawscope.CanvasDrawScope().draw(this, layoutDirection, androidx.compose.ui.graphics.Canvas(picture), small) {
            if (factor == 1f) paint() else scale(factor, factor, androidx.compose.ui.geometry.Offset.Zero) { paintAt(this, size / factor, paint) }
        }
        PaintHooks.finished(picture)
        onDrawBehind {
            drawImage(picture, dstSize = androidx.compose.ui.unit.IntSize(size.width.toInt(), size.height.toInt()), filterQuality = androidx.compose.ui.graphics.FilterQuality.Low)
        }
    })

/** runs [paint] as if the canvas were [full] in size (the caller has scaled the canvas down to fit) */
private fun paintAt(d: DrawScope, full: androidx.compose.ui.geometry.Size, paint: DrawScope.() -> Unit) {
    val scope = object : DrawScope by d { override val size: androidx.compose.ui.geometry.Size get() = full }
    scope.paint()
}

internal val Blend = BlendMode.SrcOver

/**
 * What an app does with a picture once [paintedOnce] has finished painting it. REPLAY for Windows marks it immutable,
 * so Skia keeps it on the graphics card instead of uploading it again for every frame; Android needs nothing.
 */
object PaintHooks {
    @Volatile var finished: (androidx.compose.ui.graphics.ImageBitmap) -> Unit = {}
}

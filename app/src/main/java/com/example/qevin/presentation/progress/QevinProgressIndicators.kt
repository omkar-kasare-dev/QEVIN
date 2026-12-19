package com.example.qevin.presentation.progress

import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/* ─────────────────────────────────────────────────────────────
 *  QEVIN — Neon Progress Indicators
 *  Quiet. Every Voice. In. Network.
 *
 *  1.  QevinPulse            7.  QevinUploadProgress
 *  2.  QevinOrbitalLoader    8.  QevinLoadingCard
 *  3.  QevinMessageWave      9.  QevinCircularSpinner
 *  4.  QevinHexaLoader      10.  QevinGlowDots
 *  5.  QevinInfinityFlow    11.  QevinBreathingCircle
 *  6.  QevinParticleRing    12.  QevinFlowingLine
 *
 *  Pure Compose (no extra dependencies besides material3 + foundation).
 *  Every indicator takes a Modifier, a size, a main color and a
 *  duration so it can be themed/tuned from the call site.
 * ───────────────────────────────────────────────────────────── */

object QevinColors {
    val Background = Color(0xFF0B0620)
    val CardTop = Color(0xFF1A0B4A)
    val CardBottom = Color(0xFF0F0630)
    val Dim = Color(0xFF3B1D8F)
    val Purple = Color(0xFF7C3AED)
    val Violet = Color(0xFF8B5CF6)
    val Light = Color(0xFFC4B5FD)
    val Glow = Color(0xFFEDE4FF)
    val Subtitle = Color(0xFF9F8CE0)
    val Accent = Color(0xFFA855F7)
}

/* ───────────────────────── helpers ───────────────────────── */

/** 0f..1f looping value. Read `.value` inside draw lambdas so only drawing is invalidated. */
@Composable
private fun rememberLoop(durationMs: Int, easing: Easing = LinearEasing): State<Float> {
    val transition = rememberInfiniteTransition(label = "qevin-loop")
    return transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(durationMs, easing = easing), RepeatMode.Restart),
        label = "qevin-progress"
    )
}

private fun wrap(x: Float): Float = x - floor(x)
private fun mix(a: Float, b: Float, t: Float): Float = a + (b - a) * t

/** Smooth 0 → 1 → 0 bell over one cycle of `phase`. */
private fun pulse(phase: Float): Float = 0.5f - 0.5f * cos(2f * PI.toFloat() * wrap(phase))

private fun polar(center: Offset, radius: Float, degrees: Float): Offset {
    val rad = degrees * PI.toFloat() / 180f
    return Offset(center.x + radius * cos(rad), center.y + radius * sin(rad))
}

private fun DrawScope.glowDot(
    center: Offset,
    radius: Float,
    color: Color,
    alpha: Float = 1f,
    glow: Float = 2.8f
) {
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(color.copy(alpha = 0.55f * alpha), Color.Transparent),
            center = center,
            radius = radius * glow
        ),
        radius = radius * glow,
        center = center
    )
    drawCircle(color.copy(alpha = alpha), radius, center)
}

private fun DrawScope.ringArc(
    center: Offset,
    radius: Float,
    startDeg: Float,
    sweepDeg: Float,
    strokeWidth: Float,
    brush: Brush? = null,
    color: Color = Color.White
) {
    val topLeft = Offset(center.x - radius, center.y - radius)
    val size = Size(radius * 2, radius * 2)
    val style = Stroke(strokeWidth, cap = StrokeCap.Round)
    if (brush != null) {
        drawArc(brush, startDeg, sweepDeg, false, topLeft, size, style = style)
    } else {
        drawArc(color, startDeg, sweepDeg, false, topLeft, size, style = style)
    }
}

/** The QEVIN "Q" mark: ring + diagonal tail. */
private fun DrawScope.drawQ(center: Offset, size: Float, color: Color) {
    val r = size * 0.40f
    val stroke = size * 0.13f
    drawCircle(color, r, center, style = Stroke(stroke))
    drawLine(
        color = color,
        start = Offset(center.x + r * 0.15f, center.y + r * 0.15f),
        end = Offset(center.x + r * 0.95f, center.y + r * 0.95f),
        strokeWidth = stroke,
        cap = StrokeCap.Round
    )
}

/* ─────────────── 1. QEVIN Pulse — subtle pulsing dots ─────────────── */

@Composable
fun QevinPulse(
    modifier: Modifier = Modifier,
    color: Color = QevinColors.Purple,
    highlight: Color = QevinColors.Glow,
    dotSize: Dp = 22.dp,
    spacing: Dp = 28.dp,
    durationMs: Int = 1400
) {
    val p = rememberLoop(durationMs)
    Canvas(modifier.size(width = spacing * 2 + dotSize * 2, height = dotSize * 3)) {
        val r = dotSize.toPx() / 2
        val gap = spacing.toPx() + dotSize.toPx()
        val cx = size.width / 2
        val cy = size.height / 2
        for (i in 0..2) {
            val k = pulse(p.value - i * 0.18f)
            val c = lerpColor(color.copy(alpha = 0.75f), highlight, k)
            glowDot(
                center = Offset(cx + (i - 1) * gap, cy),
                radius = r * mix(0.85f, 1.1f, k),
                color = c,
                alpha = mix(0.7f, 1f, k),
                glow = 2.2f
            )
        }
    }
}

/* ─────────────── 2. Orbital Loader — rotating orbital rings ─────────────── */

@Composable
fun QevinOrbitalLoader(
    modifier: Modifier = Modifier,
    size: Dp = 120.dp,
    color: Color = QevinColors.Violet,
    durationMs: Int = 2200
) {
    val p = rememberLoop(durationMs)
    Canvas(modifier.size(size)) {
        val c = center
        val s = this.size.minDimension
        val outer = s * 0.46f
        val inner = s * 0.31f
        val stroke = s * 0.022f

        // faint tracks
        drawCircle(color.copy(alpha = 0.18f), outer, c, style = Stroke(stroke))
        drawCircle(color.copy(alpha = 0.35f), inner, c, style = Stroke(stroke * 1.4f))
        drawCircle(
            Brush.radialGradient(listOf(color.copy(alpha = 0.25f), Color.Transparent), c, inner),
            inner, c
        )

        // outer arc (clockwise) + counter arc
        val a1 = p.value * 360f
        val a2 = 200f - p.value * 540f
        ringArc(c, outer, a1, 105f, stroke * 1.4f, color = QevinColors.Light)
        ringArc(c, outer, a2, 70f, stroke * 1.4f, color = color)

        // arc end-caps as glowing beads
        glowDot(polar(c, outer, a1 + 105f), stroke * 1.9f, QevinColors.Glow, glow = 2.4f)
        glowDot(polar(c, outer, a1), stroke * 1.3f, QevinColors.Light, glow = 2f)
        glowDot(polar(c, outer, a2 + 70f), stroke * 1.9f, QevinColors.Light, glow = 2.4f)

        drawQ(c, s * 0.30f, QevinColors.Light)
    }
}

/* ─────────────── 3. Message Wave — typing indicator ─────────────── */

@Composable
fun QevinMessageWave(
    modifier: Modifier = Modifier,
    barCount: Int = 7,
    barWidth: Dp = 9.dp,
    maxHeight: Dp = 90.dp,
    spacing: Dp = 9.dp,
    color: Color = QevinColors.Violet,
    durationMs: Int = 1300
) {
    val p = rememberLoop(durationMs)
    val width = barWidth * barCount + spacing * (barCount - 1)
    Canvas(modifier.size(width, maxHeight)) {
        val bw = barWidth.toPx()
        val gap = spacing.toPx()
        val mid = (barCount - 1) / 2f
        for (i in 0 until barCount) {
            // bell-shaped envelope: centre bar is tallest
            val dist = (i - mid) / mid
            val envelope = 1f - 0.72f * dist * dist
            val k = pulse(p.value - i * 0.09f)
            val h = size.height * envelope * mix(0.35f, 1f, k)
            val x = i * (bw + gap)
            val top = (size.height - h) / 2f
            drawRoundRect(
                brush = Brush.verticalGradient(
                    listOf(QevinColors.Glow.copy(alpha = mix(0.5f, 1f, envelope)), color),
                    startY = top, endY = top + h
                ),
                topLeft = Offset(x, top),
                size = Size(bw, h),
                cornerRadius = CornerRadius(bw / 2),
                alpha = mix(0.45f, 1f, envelope * (0.5f + 0.5f * k))
            )
        }
    }
}

/* ─────────────── 4. Hexa Loader — futuristic hexagon pulse ─────────────── */

private fun hexPoints(center: Offset, radius: Float): List<Offset> =
    List(6) { polar(center, radius, -90f + 60f * it) }

@Composable
fun QevinHexaLoader(
    modifier: Modifier = Modifier,
    size: Dp = 110.dp,
    color: Color = QevinColors.Violet,
    durationMs: Int = 2000
) {
    val p = rememberLoop(durationMs)
    Canvas(modifier.size(size)) {
        val s = this.size.minDimension
        val c = center
        val stroke = s * 0.035f
        val outer = hexPoints(c, s * 0.44f)

        // sequential edge highlight running around the hexagon
        for (i in 0..5) {
            val a = outer[i]
            val b = outer[(i + 1) % 6]
            val k = wrap(p.value - i / 6f)
            val lit = (1f - k * 2.2f).coerceAtLeast(0f)
            drawLine(color.copy(alpha = 0.28f), a, b, stroke, StrokeCap.Round)
            if (lit > 0f) {
                drawLine(
                    lerpColor(color, QevinColors.Glow, lit).copy(alpha = lit),
                    a, b, stroke * 1.5f, StrokeCap.Round
                )
            }
        }

        // inner breathing hexagon
        val breath = pulse(p.value)
        val inner = hexPoints(c, s * mix(0.13f, 0.17f, breath))
        val path = Path().apply {
            moveTo(inner[0].x, inner[0].y)
            for (i in 1..5) lineTo(inner[i].x, inner[i].y)
            close()
        }
        drawPath(
            path,
            QevinColors.Light.copy(alpha = mix(0.7f, 1f, breath)),
            style = Stroke(stroke, join = StrokeJoin.Round)
        )
        glowDot(c, s * 0.02f, QevinColors.Glow, alpha = breath, glow = 3f)
    }
}

/* ─────────────── 5. Infinity Flow — continuous loop ─────────────── */

@Composable
fun QevinInfinityFlow(
    modifier: Modifier = Modifier,
    width: Dp = 190.dp,
    color: Color = QevinColors.Violet,
    durationMs: Int = 2200
) {
    val p = rememberLoop(durationMs)
    Canvas(modifier.size(width, width * 0.5f)) {
        val steps = 160
        val a = size.width * 0.46f
        val stroke = size.height * 0.20f
        val pts = List(steps + 1) { i ->
            val t = 2f * PI.toFloat() * i / steps
            val d = 1f + sin(t) * sin(t)
            Offset(center.x + a * cos(t) / d, center.y + a * sin(t) * cos(t) / d * 1.25f)
        }

        // dim full track
        val track = Path().apply {
            moveTo(pts[0].x, pts[0].y)
            pts.drop(1).forEach { lineTo(it.x, it.y) }
        }
        drawPath(track, color.copy(alpha = 0.28f), style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))

        // bright comet with fading tail
        val head = (p.value * steps).toInt()
        val tail = 70
        for (j in 0 until tail) {
            val idx = ((head - j) % steps + steps) % steps
            val next = (idx + 1) % steps
            val k = 1f - j / tail.toFloat()
            drawLine(
                lerpColor(color, QevinColors.Light, k).copy(alpha = k.pow(1.4f)),
                pts[idx], pts[next],
                stroke * mix(0.35f, 1f, k),
                StrokeCap.Round
            )
        }
    }
}

/* ─────────────── 6. Particle Ring — dynamic particles ─────────────── */

private data class Spark(val angle: Float, val radius: Float, val size: Float, val seed: Float)

@Composable
fun QevinParticleRing(
    modifier: Modifier = Modifier,
    size: Dp = 120.dp,
    color: Color = QevinColors.Violet,
    sparkCount: Int = 22,
    durationMs: Int = 3200
) {
    val sparks = remember(sparkCount) {
        val rnd = Random(7)
        List(sparkCount) {
            Spark(rnd.nextFloat() * 360f, 1.04f + rnd.nextFloat() * 0.22f, 0.6f + rnd.nextFloat() * 1.2f, rnd.nextFloat())
        }
    }
    val p = rememberLoop(durationMs)
    Canvas(modifier.size(size)) {
        val s = this.size.minDimension
        val c = center
        val r = s * 0.36f
        drawCircle(color.copy(alpha = 0.32f), r, c, style = Stroke(s * 0.018f))

        // twinkling dust
        sparks.forEach { sp ->
            val tw = pulse(p.value * 2f + sp.seed)
            val ang = sp.angle + p.value * 40f
            drawCircle(
                QevinColors.Light.copy(alpha = 0.15f + 0.7f * tw),
                sp.size * density,
                polar(c, r * sp.radius, ang)
            )
        }

        // main orbiting particles (different speeds + sizes)
        val speeds = floatArrayOf(1f, -1f, 2f, 1f)
        val offs = floatArrayOf(-60f, 40f, 130f, 215f)
        val sizes = floatArrayOf(0.045f, 0.040f, 0.032f, 0.050f)
        for (i in speeds.indices) {
            val ang = offs[i] + p.value * 360f * speeds[i]
            val pos = polar(c, r, ang)
            glowDot(pos, s * sizes[i], lerpColor(color, QevinColors.Light, 0.45f), glow = 2.6f)
        }
    }
}

/* ─────────────── 7. Upload Progress — smooth file upload ─────────────── */

@Composable
fun QevinUploadProgress(
    progress: Float,
    modifier: Modifier = Modifier,
    color: Color = QevinColors.Purple,
    trackHeight: Dp = 14.dp
) {
    val animated by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(450, easing = FastOutSlowInEasing),
        label = "upload-progress"
    )
    val shimmer = rememberLoop(1600)

    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        CloudUploadIcon(Modifier.size(38.dp), QevinColors.Violet)
        Spacer(Modifier.width(10.dp))
        Box(
            Modifier
                .weight(1f)
                .height(trackHeight)
                .clip(RoundedCornerShape(50))
                .background(color.copy(alpha = 0.16f))
                .border(1.dp, color.copy(alpha = 0.4f), RoundedCornerShape(50))
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val w = size.width * animated
                if (w > 0f) {
                    drawRoundRect(
                        Brush.horizontalGradient(listOf(color, QevinColors.Light), 0f, max(w, 1f)),
                        size = Size(w, size.height),
                        cornerRadius = CornerRadius(size.height / 2)
                    )
                    // moving shine on the fill
                    val sx = (shimmer.value * (w + 60f)) - 30f
                    clipPath(Path().apply {
                        addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, 0f, w, size.height, CornerRadius(size.height / 2)))
                    }) {
                        drawRect(
                            Brush.horizontalGradient(
                                listOf(Color.Transparent, Color.White.copy(alpha = 0.35f), Color.Transparent),
                                sx - 30f, sx + 30f
                            ),
                            topLeft = Offset(sx - 30f, 0f),
                            size = Size(60f, size.height)
                        )
                    }
                }
            }
        }
        Spacer(Modifier.width(12.dp))
        Text(
            text = "${(animated * 100).roundToInt()}%",
            color = QevinColors.Light,
            fontSize = 18.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun CloudUploadIcon(modifier: Modifier, color: Color) {
    Canvas(modifier) {
        val k = size.width / 100f
        val stroke = Stroke(5.5f * k, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val cloud = Path().apply {
            moveTo(25f * k, 66f * k)
            cubicTo(6f * k, 66f * k, 2f * k, 40f * k, 24f * k, 38f * k)
            cubicTo(28f * k, 14f * k, 62f * k, 10f * k, 68f * k, 32f * k)
            cubicTo(94f * k, 28f * k, 98f * k, 66f * k, 72f * k, 66f * k)
        }
        drawPath(cloud, color, style = stroke)
        drawLine(color, Offset(50f * k, 82f * k), Offset(50f * k, 46f * k), 5.5f * k, StrokeCap.Round)
        val head = Path().apply {
            moveTo(37f * k, 58f * k); lineTo(50f * k, 45f * k); lineTo(63f * k, 58f * k)
        }
        drawPath(head, color, style = stroke)
    }
}

/* ─────────────── 8. Loading Card — elegant shimmer ─────────────── */

@Composable
fun QevinLoadingCard(
    modifier: Modifier = Modifier,
    width: Dp = 230.dp,
    height: Dp = 62.dp,
    color: Color = QevinColors.Purple,
    durationMs: Int = 1800
) {
    val p = rememberLoop(durationMs)
    Canvas(modifier.size(width, height)) {
        val w = size.width
        val h = size.height
        val corner = CornerRadius(h * 0.32f)
        val card = Path().apply {
            addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, 0f, w, h, corner))
        }
        drawPath(card, color.copy(alpha = 0.22f))

        // skeleton content
        drawCircle(color.copy(alpha = 0.55f), h * 0.30f, Offset(h * 0.55f, h / 2))
        val lx = h * 1.05f
        drawRoundRect(color.copy(alpha = 0.55f), Offset(lx, h * 0.28f), Size(w * 0.50f, h * 0.15f), CornerRadius(h))
        drawRoundRect(color.copy(alpha = 0.40f), Offset(lx, h * 0.55f), Size(w * 0.30f, h * 0.15f), CornerRadius(h))

        // diagonal shimmer sweep
        clipPath(card) {
            val band = w * 0.28f
            val skew = h * 0.9f
            val x = mix(-band - skew, w + band, p.value)
            val shine = Path().apply {
                moveTo(x + skew, 0f)
                lineTo(x + skew + band, 0f)
                lineTo(x + band, h)
                lineTo(x, h)
                close()
            }
            drawPath(
                shine,
                Brush.horizontalGradient(
                    listOf(Color.Transparent, color.copy(alpha = 0.85f), QevinColors.Light.copy(alpha = 0.6f), Color.Transparent),
                    startX = x, endX = x + band + skew
                )
            )
        }
    }
}

/* ─────────────── 9. Circular Spinner — minimal ring ─────────────── */

@Composable
fun QevinCircularSpinner(
    modifier: Modifier = Modifier,
    size: Dp = 76.dp,
    strokeWidth: Dp = 7.dp,
    color: Color = QevinColors.Violet,
    durationMs: Int = 1100
) {
    val p = rememberLoop(durationMs)
    Canvas(modifier.size(size)) {
        val sw = strokeWidth.toPx()
        val r = (this.size.minDimension - sw) / 2f
        drawCircle(color.copy(alpha = 0.25f), r, center, style = Stroke(sw))
        rotate(p.value * 360f, center) {
            val brush = Brush.sweepGradient(
                colorStops = arrayOf(
                    0f to Color.Transparent,
                    0.75f to QevinColors.Light,
                    1f to QevinColors.Light
                ),
                center = center
            )
            ringArc(center, r, 0f, 270f, sw, brush = brush)
        }
    }
}

/* ─────────────── 10. Glow Dots — soft bouncing dots ─────────────── */

@Composable
fun QevinGlowDots(
    modifier: Modifier = Modifier,
    dotCount: Int = 5,
    width: Dp = 170.dp,
    height: Dp = 64.dp,
    color: Color = QevinColors.Purple,
    durationMs: Int = 1500
) {
    val p = rememberLoop(durationMs)
    Canvas(modifier.size(width, height)) {
        val baseY = size.height * 0.78f
        val arch = size.height * 0.34f
        val bounce = size.height * 0.16f
        for (i in 0 until dotCount) {
            val f = if (dotCount == 1) 0.5f else i / (dotCount - 1f)
            val k = pulse(p.value - f * 0.45f)
            val x = size.width * (0.08f + 0.84f * f)
            val y = baseY - arch * sin(PI.toFloat() * f) - bounce * k
            val r = size.height * mix(0.065f, 0.12f, k)
            glowDot(
                Offset(x, y), r,
                lerpColor(color, QevinColors.Glow, k),
                alpha = mix(0.6f, 1f, k),
                glow = 2.6f
            )
        }
    }
}

/* ─────────────── 11. Breathing Circle — gentle breathing effect ─────────────── */

@Composable
fun QevinBreathingCircle(
    modifier: Modifier = Modifier,
    size: Dp = 120.dp,
    color: Color = QevinColors.Violet,
    durationMs: Int = 2600
) {
    val transition = rememberInfiniteTransition(label = "breath")
    val b = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(durationMs, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "breath-value"
    )
    Canvas(modifier.size(size)) {
        val s = this.size.minDimension
        val c = center
        val k = b.value
        // soft halos
        for (i in 3 downTo 1) {
            val rr = s * (0.30f + 0.07f * i + 0.05f * k * i)
            drawCircle(color.copy(alpha = (0.10f - 0.02f * i) * (0.6f + k)), rr, c)
        }
        drawCircle(
            Brush.radialGradient(listOf(color.copy(alpha = 0.55f * (0.5f + k * 0.5f)), Color.Transparent), c, s * 0.48f),
            s * 0.48f, c
        )
        val ringR = s * mix(0.27f, 0.31f, k)
        drawCircle(QevinColors.Dim.copy(alpha = 0.85f), ringR, c)
        drawCircle(color.copy(alpha = mix(0.6f, 1f, k)), ringR, c, style = Stroke(s * 0.02f))
        drawQ(c, s * mix(0.34f, 0.38f, k), QevinColors.Light)
    }
}

/* ─────────────── 12. Flowing Line — elegant progress line ─────────────── */

@Composable
fun QevinFlowingLine(
    modifier: Modifier = Modifier,
    width: Dp = 220.dp,
    height: Dp = 60.dp,
    color: Color = QevinColors.Violet,
    durationMs: Int = 2600
) {
    val p = rememberLoop(durationMs, FastOutSlowInEasing)
    val wave = rememberLoop(durationMs * 2)
    Canvas(modifier.size(width, height)) {
        val w = size.width
        val h = size.height
        val amp = h * 0.28f

        fun yAt(x: Float): Float {
            val t = x / w
            val envelope = sin(PI.toFloat() * t).coerceAtLeast(0f).pow(0.7f)
            return h * 0.55f + amp * envelope * sin(t * 2f * PI.toFloat() * 1.25f - wave.value * 2f * PI.toFloat())
        }

        fun pathTo(endX: Float) = Path().apply {
            moveTo(0f, yAt(0f))
            var x = 0f
            while (x < endX) { x += 3f; lineTo(min(x, endX), yAt(min(x, endX))) }
        }

        val stroke = Stroke(h * 0.06f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawPath(pathTo(w), color.copy(alpha = 0.12f), style = stroke)

        val headX = (w * p.value).coerceAtLeast(2f)
        drawPath(
            pathTo(headX),
            Brush.horizontalGradient(
                listOf(Color.Transparent, color, QevinColors.Light),
                startX = max(0f, headX - w * 0.7f),
                endX = headX + 1f
            ),
            style = stroke
        )
        glowDot(Offset(headX, yAt(headX)), h * 0.07f, QevinColors.Glow, glow = 3f)
    }
}

/* ───────────────────────── Gallery ───────────────────────── */

private data class IndicatorSpec(
    val title: String,
    val subtitle: String,
    val content: @Composable () -> Unit
)

@Composable
fun QevinProgressGalleryScreen(modifier: Modifier = Modifier) {
    // demo value that sweeps 0 → 100 % for the upload indicator
    var demoProgress by remember { mutableFloatStateOf(0.72f) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1800)
            demoProgress = if (demoProgress >= 0.99f) 0.05f else min(1f, demoProgress + 0.19f)
        }
    }

    val items = listOf(
        IndicatorSpec("1. QEVIN Pulse", "Subtle pulsing dots") { QevinPulse() },
        IndicatorSpec("2. Orbital Loader", "Rotating orbital rings") { QevinOrbitalLoader() },
        IndicatorSpec("3. Message Wave", "Typing indicator") { QevinMessageWave() },
        IndicatorSpec("4. Hexa Loader", "Futuristic hexagon pulse") { QevinHexaLoader() },
        IndicatorSpec("5. Infinity Flow", "Continuous loop") { QevinInfinityFlow() },
        IndicatorSpec("6. Particle Ring", "Dynamic particles") { QevinParticleRing() },
        IndicatorSpec("7. Upload Progress", "Smooth file upload") { QevinUploadProgress(demoProgress) },
        IndicatorSpec("8. Loading Card", "Elegant shimmer") { QevinLoadingCard() },
        IndicatorSpec("9. Circular Spinner", "Minimal ring") { QevinCircularSpinner() },
        IndicatorSpec("10. Glow Dots", "Soft bouncing dots") { QevinGlowDots() },
        IndicatorSpec("11. Breathing Circle", "Gentle breathing effect") { QevinBreathingCircle() },
        IndicatorSpec("12. Flowing Line", "Elegant progress line") { QevinFlowingLine() }
    )

    Column(modifier.fillMaxSize().background(QevinColors.Background).padding(16.dp)) {
        Text("QEVIN", color = QevinColors.Light, fontSize = 30.sp, fontWeight = FontWeight.Bold)
        Text(
            "Progress Indicator Samples",
            color = QevinColors.Subtitle,
            fontSize = 14.sp,
            modifier = Modifier.padding(bottom = 12.dp)
        )
        LazyVerticalGrid(
            columns = GridCells.Adaptive(300.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(items) { spec -> GalleryCard(spec) }
        }
    }
}

@Composable
private fun GalleryCard(spec: IndicatorSpec) {
    val shape = RoundedCornerShape(22.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .height(190.dp)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(QevinColors.CardTop, QevinColors.CardBottom)))
            .border(1.dp, QevinColors.Purple.copy(alpha = 0.35f), shape)
            .padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .width(4.dp)
                    .height(30.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(QevinColors.Accent)
            )
            Spacer(Modifier.width(10.dp))
            Column {
                Text(spec.title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text(spec.subtitle, color = QevinColors.Subtitle, fontSize = 12.sp)
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            spec.content()
        }
    }
}

@Preview(widthDp = 700, heightDp = 1100)
@Composable
private fun QevinProgressGalleryPreview() {
    QevinProgressGalleryScreen()
}
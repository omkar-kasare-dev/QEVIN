package com.example.qevin.presentation.progress

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.qevin.core.designsystem.color.QevinColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor

/**
 * QEVIN "Message Wave" typing indicator.
 *
 * A symmetric row of rounded bars (tallest in the middle) whose heights
 * ripple with staggered phases. Use it wherever someone is typing/speaking.
 *
 * Big (as in the design gallery):  QevinMessageWave()
 * Small (inside a chat bubble):    QevinMessageWave(barCount = 5, barWidth = 3.dp,
 *                                                   spacing = 3.dp, maxHeight = 18.dp)
 */
@Composable
fun QevinMessageWave(
    modifier: Modifier = Modifier,
    barCount: Int = 7,
    barWidth: Dp = 9.dp,
    maxHeight: Dp = 90.dp,
    spacing: Dp = 9.dp,
    color: Color = QevinColors.Primary,
    highlight: Color = QevinColors.Lavender,
    durationMs: Int = 1300
) {
    val transition = rememberInfiniteTransition(label = "qevin-message-wave")
    val progress = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(durationMs, easing = LinearEasing), RepeatMode.Restart),
        label = "qevin-message-wave-progress"
    )

    val totalWidth = barWidth * barCount + spacing * (barCount - 1)

    // `progress.value` is read inside the draw lambda, so each frame only redraws
    // and never recomposes the chat screen.
    Canvas(modifier.size(totalWidth, maxHeight)) {
        val bw = barWidth.toPx()
        val gap = spacing.toPx()
        val mid = (barCount - 1) / 2f

        for (i in 0 until barCount) {
            // Bell-shaped envelope: centre bar is the tallest.
            val dist = if (mid == 0f) 0f else (i - mid) / mid
            val envelope = 1f - 0.72f * dist * dist
            val k = pulse(progress.value - i * 0.09f)

            val h = size.height * envelope * mix(0.35f, 1f, k)
            val top = (size.height - h) / 2f

            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(highlight.copy(alpha = mix(0.5f, 1f, envelope)), color),
                    startY = top,
                    endY = top + h
                ),
                topLeft = Offset(i * (bw + gap), top),
                size = Size(bw, h),
                cornerRadius = CornerRadius(bw / 2f),
                alpha = mix(0.45f, 1f, envelope * (0.5f + 0.5f * k))
            )
        }
    }
}

private fun wrap(x: Float): Float = x - floor(x)
private fun mix(a: Float, b: Float, t: Float): Float = a + (b - a) * t

/** Smooth 0 → 1 → 0 bell over one cycle. */
private fun pulse(phase: Float): Float = 0.5f - 0.5f * cos(2f * PI.toFloat() * wrap(phase))
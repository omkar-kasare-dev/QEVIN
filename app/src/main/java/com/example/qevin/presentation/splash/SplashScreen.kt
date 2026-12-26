package com.example.qevin.presentation.splash

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.qevin.R
import com.example.qevin.core.designsystem.color.QevinColors
import com.example.qevin.core.designsystem.color.QevinDarkPalette
import com.example.qevin.presentation.progress.QevinOrbitalLoader

@Composable
fun SplashScreen(
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "qevin_splash_subtle")
    val pulseScale by transition.animateFloat(
        initialValue = 0.97f,
        targetValue = 1.04f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_scale"
    )
    val pulseAlpha by transition.animateFloat(
        initialValue = 0.16f,
        targetValue = 0.34f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_alpha"
    )

    val isDark = QevinColors.palette == QevinDarkPalette

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(QevinColors.Background)
    ) {
        // Decorative background curves
        SplashBackground(
            modifier = Modifier.fillMaxSize()
        )

        // Main logo and branding
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxWidth()
                .offset(y = (-28).dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(116.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(104.dp)
                        .scale(pulseScale)
                        .alpha(pulseAlpha)
                        .background(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    QevinColors.Lavender.copy(alpha = 0.5f),
                                    Color.Transparent
                                )
                            ),
                            shape = RoundedCornerShape(32.dp)
                        )
                )

                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = if (isDark) {
                        Color.White.copy(alpha = 0.05f)
                    } else {
                        Color.White.copy(alpha = 0.78f)
                    },
                    border = BorderStroke(
                        width = 1.dp,
                        color = QevinColors.Lavender.copy(alpha = 0.25f)
                    ),
                    modifier = Modifier.size(88.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(12.dp)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.qevin_logo),
                            contentDescription = "QEVIN logo",
                            modifier = Modifier
                                .size(64.dp)
                                .clip(RoundedCornerShape(16.dp)),
                            contentScale = ContentScale.Fit
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            Text(
                text = "QEVIN",
                color = QevinColors.TextPrimary,
                fontSize = 38.sp,
                fontWeight = FontWeight.Light,
                letterSpacing = 9.sp
            )

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = "Quiet. Every Voice. In. Network.",
                color = QevinColors.Lavender.copy(alpha = 0.95f),
                fontSize = 13.sp,
                letterSpacing = 1.6.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 24.dp)
            )
        }

        // Orbital loading indicator
        QevinOrbitalLoader(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = maxHeight * 0.10f),
            size = 76.dp,
            color = QevinColors.Lavender
        )
    }
}

@Composable
private fun SplashBackground(
    modifier: Modifier = Modifier
) {
    val background = QevinColors.Background
    val dark = QevinColors.palette == QevinDarkPalette

    val topColors = if (dark) {
        listOf(Color(0xFF211064), Color(0xFF10083C), background)
    } else {
        listOf(Color(0xFFDDD0FA), Color(0xFFEBE4FC), background)
    }
    val bottomColors = if (dark) {
        listOf(Color(0xFF16094C), Color(0xFF0B0630), background)
    } else {
        listOf(Color(0xFFE4DAFB), Color(0xFFEFEAFC), background)
    }

    Canvas(modifier = modifier) {
        val width = size.width
        val height = size.height

        // Top-left purple curve
        val topCenter = Offset(x = -width * 0.12f, y = -height * 0.10f)

        drawCircle(
            brush = Brush.linearGradient(
                colors = topColors,
                start = Offset(0f, 0f),
                end = Offset(width * 0.55f, height * 0.35f)
            ),
            radius = width * 0.62f,
            center = topCenter
        )

        // Cut out the center to create the curved ring
        drawCircle(color = background, radius = width * 0.51f, center = topCenter)

        // Bottom-right purple curve
        val bottomCenter = Offset(x = width * 1.12f, y = height * 1.08f)

        drawCircle(
            brush = Brush.linearGradient(
                colors = bottomColors,
                start = Offset(width, height),
                end = Offset(width * 0.55f, height * 0.55f)
            ),
            radius = width * 0.66f,
            center = bottomCenter
        )

        // Inner cut-out
        drawCircle(color = background, radius = width * 0.52f, center = bottomCenter)
    }
}
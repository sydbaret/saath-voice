package `in`.saath.voice.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlin.math.sin

@Composable
internal fun VoiceMic(
    isActive: Boolean,
    onTap: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scale by animateFloatAsState(
        targetValue = if (isActive) 1.12f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "MicScale"
    )
    val color by animateColorAsState(
        targetValue = if (isActive) Color(0xFF006D65) else Color.Black,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "MicColor"
    )
    Box(
        modifier = modifier
            .size(120.dp)
            .scale(scale)
            .clip(CircleShape)
            .background(color)
            .clickable(onClick = onTap)
    ) {
        if (!isActive) {
            Box(
                modifier = Modifier.size(36.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier.size(36.dp).clip(CircleShape).background(Color.Black)
                )
            }
        } else {
            Waveform(modifier = Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun Waveform(modifier: Modifier = Modifier) {
    val phase by rememberInfiniteTransition(label = "Waveform")
        .animateFloat(
            initialValue = 0f,
            targetValue = (2 * Math.PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(500, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "WaveformPhase"
        )
    val barCount = 40
    val barWidthPx = 6f
    Canvas(modifier) {
        val width = size.width
        val height = size.height
        val spacing = width / barCount
        val offset = (spacing - barWidthPx) / 2
        for (i in 0 until barCount) {
            val x = spacing * i + offset
            val angle = phase + (i * 0.35).toFloat()
            val amplitude = (sin(angle) + 1f) * 0.5f
            val barHeight = (amplitude * height * 0.75f) + (height * 0.25f)
            drawRect(
                color = Color(0xFF006D65).copy(alpha = 0.85f),
                topLeft = androidx.compose.ui.geometry.Offset(x, height - barHeight),
                size = androidx.compose.ui.geometry.Size(barWidthPx, barHeight)
            )
        }
    }
}

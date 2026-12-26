package `in`.saath.voice.ui

import `in`.saath.voice.R
import android.animation.ValueAnimator
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.*

@Composable
internal fun VoiceMic(
    active: Boolean, listening: Boolean, diameter: Dp, inputLevel: () -> Float,
    onTap: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressure = animateFloatAsState(if (pressed) .93f else 1f,
        spring(dampingRatio = .68f, stiffness = 650f), label = "Microphone press")
    val open = animateFloatAsState(if (active) 1f else 0f,
        tween(if (active) 330 else 260, easing = FastOutSlowInEasing), label = "Unfold")
    val haptic = LocalHapticFeedback.current
    val speak = stringResource(R.string.home_speak)
    Box(Modifier.fillMaxWidth().height(diameter), contentAlignment = Alignment.Center) {
        Box(Modifier.size(diameter).graphicsLayer {
            val scale = pressure.value * (1f - open.value * .95f)
            scaleX = scale
            scaleY = scale
            shape = CircleShape
            shadowElevation = 12.dp.toPx() * (1f - open.value)
            ambientShadowColor = Color.Black.copy(alpha = .35f)
            spotShadowColor = Color.Black.copy(alpha = .45f)
            alpha = ((1f - open.value) * 3f).coerceAtMost(1f)
            clip = true
        }.then(if (active) Modifier else Modifier.semantics { contentDescription = speak }
            .clickable(interactionSource = interaction, indication = null, role = Role.Button) {
                haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                onTap()
            })) {
            Canvas(Modifier.fillMaxSize()) {
                val t = open.value
                drawCircle(lerp(SaathInk.nearBlack, SaathInk.deepGreen, t))
                val unit = size.width * .35f / 32f
                translate(center.x - 16 * unit, center.y - 16 * unit) {
                    scale(unit, pivot = Offset.Zero) {
                        microphone(Color.White.copy(alpha = (1 - 2.5f * t).coerceAtLeast(0f)))
                    }
                }
            }
        }
        VoiceWave(Modifier.widthIn(max = diameter * 1.92f).fillMaxSize(),
            listening, inputLevel, open)
    }
}

// Level history advances in real time, independent of refresh rate or recognizer cadence.
// Short attack, longer release. Each successive bar follows the center by 24 ms.
private class Envelope {
    private val samples = FloatArray(18)
    private var last = 0f
    private var fraction = 0f
    private var level = 0f

    fun update(phase: Float, input: Float) {
        val now = phase * 2400f / (2 * PI).toFloat()
        val elapsed = (if (now >= last) now - last else 2400f - last + now).coerceAtMost(100f)
        last = now
        level += (input - level) * (1 - exp(-elapsed / if (input > level) 32f else 125f))
        fraction += elapsed / 24f
        while (fraction >= 1f) {
            samples.copyInto(samples, 1, 0, samples.lastIndex)
            samples[0] = level
            fraction--
        }
    }

    fun at(i: Int) = samples[i + 1] + (samples[i] - samples[i + 1]) * fraction
}

@Composable
internal fun VoiceWave(
    modifier: Modifier, listening: Boolean = true, inputLevel: () -> Float = { 0f },
    open: State<Float>? = null
) {
    val ready = animateFloatAsState(if (listening) 1f else 0f, tween(240), label = "Listen")
    val dynamic = ValueAnimator.areAnimatorsEnabled()
    val time = if (dynamic && (open == null || open.targetVisible())) {
        rememberInfiniteTransition(label = "Voice").animateFloat(
            0f, (2 * PI).toFloat(), infiniteRepeatable(tween(2400, easing = LinearEasing)), label = "Breath"
        )
    } else null
    val envelope = remember { Envelope() }
    Canvas(modifier) {
        val unfold = open?.value ?: 1f
        if (unfold == 0f) return@Canvas
        val spread = ((unfold - .32f) / .68f).coerceIn(0f, 1f)
        val phase = time?.value ?: 0f
        val live = ready.value
        if (dynamic) envelope.update(phase, if (listening) inputLevel() else 0f)
        val step = size.width / 33f
        val unit = step * .64f
        val color = lerp(SaathInk.nearBlack, SaathInk.deepGreen, live)
        for (bar in -15..15) {
            val index = abs(bar)
            val dot = index <= 1
            if (!dot && live == 0f) continue
            val edge = 1f - index / 16f
            val level = envelope.at(index)
            val texture = .66f + .22f * cos(bar * 1.93f + phase * 2) + .12f * sin(bar * .74f - phase)
            val resting = .048f + .105f * (.5f + .5f * cos(bar * .8f - phase))
            val amplitude = (resting + level * .83f) * texture * sqrt(edge)
            val width = unit * (if (dot) 1f + (1f - live) * (.7f + .3f * cos(phase * 2 - bar)) else live)
            val height = width + (size.height - unit) * amplitude * live * spread
            val x = center.x + step * bar * spread * (if (dot) 2.4f - 1.4f * live else 1f)
            drawRoundRect(color, Offset(x - width / 2, center.y - height / 2),
                Size(width, height), CornerRadius(width / 2), alpha = spread)
        }
    }
}

@Composable
private fun State<Float>.targetVisible(): Boolean = remember(this) { derivedStateOf { value > 0f } }.value

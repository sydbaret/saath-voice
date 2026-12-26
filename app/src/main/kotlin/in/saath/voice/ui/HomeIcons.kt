package `in`.saath.voice.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale

// Two voices sharing a smile. The adjacent wordmark supplies the accessible name.
@Composable
internal fun SaathMark() {
    Canvas(Modifier.size(SaathSize.mark)) {
        scale(size.minDimension / 36f, pivot = Offset.Zero) {
            drawCircle(SaathInk.mango, 11f, Offset(25f, 13f))
            drawCircle(SaathInk.cobalt, 14f, Offset(14f, 19f))
            drawPath(Path().apply {
                moveTo(3f, 25f)
                lineTo(1f, 34f)
                lineTo(12f, 31f)
                close()
            }, SaathInk.cobalt)
            drawArc(SaathInk.face, 32f, 116f, false, Offset(6.5f, 11.5f), Size(15f, 14f),
                style = Stroke(2.7f, cap = StrokeCap.Round))
        }
    }
}

// A single 32-unit grid, used at both action sizes. Every icon shares its button's label.
@Composable
internal fun HomeGlyph(icon: HomeAction, modifier: Modifier = Modifier, prominent: Boolean = false) {
    val ink = if (prominent) SaathInk.face else MaterialTheme.colorScheme.primary
    val accent = if (prominent) SaathInk.mango else ink
    Canvas(modifier) {
        scale(size.minDimension / 32f, pivot = Offset.Zero) {
            val pen = Stroke(if (prominent) 2.4f else 2.25f, cap = StrokeCap.Round)
            when (icon) {
                HomeAction.Speak -> {
                    drawRoundRect(ink, Offset(10.5f, 2f), Size(11f, 18f), CornerRadius(5.5f))
                    drawArc(ink, 0f, 180f, false, Offset(6f, 4.5f), Size(20f, 20f), style = pen)
                    drawLine(ink, Offset(16f, 24.5f), Offset(16f, 29f), pen.width)
                    drawLine(accent, Offset(12f, 29f), Offset(20f, 29f), pen.width, StrokeCap.Round)
                }
                HomeAction.Contacts, HomeAction.Add -> {
                    drawCircle(ink, 5f, Offset(12f, 10f), style = pen)
                    drawArc(ink, 180f, 180f, false, Offset(3f, 19f), Size(18f, 14f), style = pen)
                    if (icon == HomeAction.Add) {
                        drawLine(accent, Offset(25f, 10f), Offset(25f, 18f), pen.width, pen.cap)
                        drawLine(accent, Offset(21f, 14f), Offset(29f, 14f), pen.width, pen.cap)
                    } else {
                        drawArc(ink, -85f, 170f, false, Offset(16f, 6f), Size(9f, 9f), style = pen)
                        drawArc(ink, -80f, 80f, false, Offset(14f, 19f), Size(15f, 14f), style = pen)
                    }
                }
            }
        }
    }
}

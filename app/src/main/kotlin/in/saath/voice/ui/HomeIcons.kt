package `in`.saath.voice.ui

import `in`.saath.voice.R
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun Brand() {
    val name = stringResource(R.string.app_name)
    val logo = with(LocalDensity.current) { 27.dp.toSp() }
    Text("saath", Modifier.clearAndSetSemantics { contentDescription = name; heading() },
        color = SaathInk.nearBlack, fontWeight = FontWeight.Bold, fontSize = logo,
        lineHeight = logo * 1.25f, letterSpacing = logo * -.054f)
}

internal enum class HomeAction { Speak, Contacts, Add }

// The same outline is used in the central button and for voice input in the editor.
internal fun DrawScope.microphone(ink: Color) {
    val pen = Stroke(2.15f, cap = StrokeCap.Round)
    drawRoundRect(ink, Offset(10.7f, 2f), Size(10.6f, 18f), CornerRadius(5.3f), style = pen)
    drawArc(ink, 0f, 180f, false, Offset(5.7f, 4f), Size(20.6f, 20.6f), style = pen)
    drawLine(ink, Offset(16f, 24.6f), Offset(16f, 30f), pen.width, pen.cap)
}

@Composable
internal fun HomeGlyph(icon: HomeAction, modifier: Modifier = Modifier) {
    val ink = LocalContentColor.current
    Canvas(modifier.size(SaathSize.icon)) {
        scale(size.minDimension / 32f, pivot = Offset.Zero) {
            val pen = Stroke(2.2f, cap = StrokeCap.Round)
            if (icon == HomeAction.Speak) {
                microphone(ink)
            } else {
                drawCircle(ink, 5.1f, Offset(12f, 9.8f), style = pen)
                drawArc(ink, 180f, 180f, false, Offset(2.5f, 19f), Size(19f, 16f), style = pen)
                if (icon == HomeAction.Add) {
                    drawLine(ink, Offset(25f, 9f), Offset(25f, 17f), pen.width, pen.cap)
                    drawLine(ink, Offset(21f, 13f), Offset(29f, 13f), pen.width, pen.cap)
                } else {
                    drawArc(ink, -76f, 152f, false, Offset(16f, 5f), Size(10f, 10f), style = pen)
                    drawArc(ink, -62f, 62f, false, Offset(12f, 19f), Size(17f, 16f), style = pen)
                }
            }
        }
    }
}

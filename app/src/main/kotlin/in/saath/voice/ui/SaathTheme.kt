package `in`.saath.voice.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal object SaathSize {
    val tiny = 4.dp
    val small = 8.dp
    val medium = 12.dp
    val regular = 16.dp
    val gutter = 24.dp
    val large = 24.dp
    val section = 32.dp
    val icon = 24.dp
    val touch = 48.dp
    val action = 56.dp
    val landscapeHeight = 480.dp
    val maxWidth = 640.dp
}

internal object SaathInk {
    val nearBlack = Color(0xFF111211)
    val deepGreen = Color(0xFF006B49)
    val subtle = Color(0xFF606461)
    val mist = Color(0xFFF4F5F4)
}

private fun type(size: Int, leading: Int, weight: FontWeight) = TextStyle(
    fontFamily = FontFamily.SansSerif,
    fontSize = size.sp,
    lineHeight = leading.sp,
    fontWeight = weight,
    letterSpacing = 0.0.sp
)

private val SaathType = Typography(
    headlineLarge = type(32, 42, FontWeight.SemiBold).copy(lineBreak = LineBreak.Heading),
    headlineMedium = type(28, 38, FontWeight.SemiBold).copy(lineBreak = LineBreak.Heading),
    headlineSmall = type(23, 32, FontWeight.Medium),
    titleLarge = type(19, 28, FontWeight.Medium),
    titleMedium = type(17, 26, FontWeight.Medium),
    bodyLarge = type(17, 26, FontWeight.Normal),
    bodyMedium = type(15, 23, FontWeight.Normal),
    bodySmall = type(14, 22, FontWeight.Normal),
    labelLarge = type(16, 24, FontWeight.Medium),
    labelMedium = type(14, 22, FontWeight.Medium)
)

private val SaathShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

private val Light = lightColorScheme(
    primary = SaathInk.nearBlack,
    onPrimary = Color.White,
    primaryContainer = SaathInk.mist,
    onPrimaryContainer = SaathInk.nearBlack,
    secondary = SaathInk.deepGreen,
    onSecondary = Color.White,
    secondaryContainer = SaathInk.mist,
    onSecondaryContainer = SaathInk.nearBlack,
    tertiary = SaathInk.deepGreen,
    background = Color.White,
    onBackground = SaathInk.nearBlack,
    surface = Color.White,
    surfaceTint = Color.Transparent,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = SaathInk.mist,
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color.White,
    surfaceContainerHighest = SaathInk.mist,
    onSurface = SaathInk.nearBlack,
    onSurfaceVariant = SaathInk.subtle,
    surfaceVariant = SaathInk.mist,
    outline = Color(0xFF858986),
    outlineVariant = Color(0xFFE5E7E5)
)

@Composable
internal fun SaathTheme(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    MaterialTheme(colorScheme = Light, typography = SaathType, shapes = SaathShapes) {
        Surface(modifier.fillMaxSize()) {
            Box(
                Modifier.safeDrawingPadding().imePadding(),
                contentAlignment = Alignment.TopCenter
            ) {
                Box(
                    Modifier.widthIn(max = SaathSize.maxWidth).fillMaxSize()
                ) {
                    content()
                }
            }
        }
    }
}

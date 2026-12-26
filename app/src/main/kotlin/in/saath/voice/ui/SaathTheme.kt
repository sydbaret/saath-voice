package `in`.saath.voice.ui

import androidx.compose.foundation.isSystemInDarkTheme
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
    val gutter = 20.dp
    val large = 24.dp
    val section = 32.dp
    val mark = 36.dp
    val icon = 24.dp
    val routeIcon = 32.dp
    val touch = 48.dp
    val action = 56.dp
    val voiceHeader = 76.dp
    val route = 104.dp
    val compactWidth = 350.dp
    val shortHeight = 640.dp
    val wideWidth = 540.dp
    val landscapeHeight = 480.dp
    val landscapeAction = 160.dp
    val shallowAction = 136.dp
    val shallowHeight = 280.dp
    val compactAction = 176.dp
    val largeTextAction = 208.dp
    val maxAction = 232.dp
    val maxWidth = 640.dp
}

internal object SaathInk {
    val white = Color.White
    val nearBlack = Color(0xFF1A1A1A)
    val subtle = Color(0xFF6B7280)
    val deepGreen = Color(0xFF006D65)
    val surfaceVariant = Color(0xFFF3F4F6)
    val glow = deepGreen.copy(alpha = 0.15f)
    val cobalt = Color(0xFF3B82F6)
    val mango = Color(0xFFF59E0B)
    val face = Color(0xFFFCA5A5)
}

private fun type(size: Int, leading: Int, weight: FontWeight) = TextStyle(
    fontFamily = FontFamily.SansSerif,
    fontSize = size.sp,
    lineHeight = leading.sp,
    fontWeight = weight,
    letterSpacing = 0.0.sp
)

internal val SaathWordmark = type(12, 16, FontWeight.ExtraBold).copy(letterSpacing = (-0.4).sp)

private val SaathType = Typography(
    headlineLarge = type(22, 28, FontWeight.Bold).copy(lineBreak = LineBreak.Heading),
    headlineMedium = type(18, 26, FontWeight.SemiBold).copy(lineBreak = LineBreak.Heading),
    headlineSmall = type(16, 22, FontWeight.SemiBold),
    titleLarge = type(16, 24, FontWeight.SemiBold),
    titleMedium = type(14, 20, FontWeight.Medium),
    bodyLarge = type(14, 20, FontWeight.Normal),
    bodyMedium = type(13, 18, FontWeight.Normal),
    labelLarge = type(12, 16, FontWeight.Medium)
)

private val SaathShapes = Shapes(
    small = RoundedCornerShape(SaathSize.medium),
    medium = RoundedCornerShape(SaathSize.gutter),
    large = RoundedCornerShape(SaathSize.large),
    extraLarge = RoundedCornerShape(SaathSize.section)
)

private val Light = lightColorScheme(
    primary = SaathInk.deepGreen,
    onPrimary = SaathInk.white,
    primaryContainer = Color(0xFFD1FAE5),
    onPrimaryContainer = SaathInk.deepGreen,
    secondary = SaathInk.subtle,
    onSecondary = SaathInk.white,
    secondaryContainer = Color(0xFFF3F4F6),
    onSecondaryContainer = SaathInk.nearBlack,
    background = Color.White,
    onBackground = SaathInk.nearBlack,
    surface = Color.White,
    onSurface = SaathInk.nearBlack,
    onSurfaceVariant = SaathInk.subtle,
    surfaceVariant = SaathInk.surfaceVariant,
    outline = Color(0xFFD1D5DB),
    outlineVariant = Color(0xFFE5E7EB)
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

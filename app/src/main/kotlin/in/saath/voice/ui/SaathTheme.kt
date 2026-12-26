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
    val lift = 1.dp
    val maxWidth = 640.dp
}

// The action always has white lettering. Material primary also serves as text on the page.
internal object SaathInk {
    val cobalt = Color(0xFF3049C9)
    val midnight = Color(0xFF152141)
    val mist = Color(0xFFF3F6FF)
    val mango = Color(0xFFFFC56A)
    val face = Color.White
    val crest = Color(0xFF4868E8)
    val shade = Color(0xFF243AB1)
    val glow = mango.copy(alpha = .26f)
}

private val Light = lightColorScheme(
    primary = SaathInk.cobalt, onPrimary = Color.White,
    primaryContainer = Color(0xFFDCE5FF), onPrimaryContainer = Color(0xFF162D85),
    secondary = Color(0xFF455579), onSecondary = Color.White,
    secondaryContainer = Color(0xFFE5EBFF), onSecondaryContainer = SaathInk.midnight,
    tertiary = Color(0xFF785000), onTertiary = Color.White,
    tertiaryContainer = SaathInk.mango, onTertiaryContainer = SaathInk.midnight,
    background = SaathInk.mist, onBackground = SaathInk.midnight,
    surface = SaathInk.mist, onSurface = SaathInk.midnight,
    onSurfaceVariant = Color(0xFF475475), surfaceVariant = Color(0xFFE2E8FA),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White,
    surfaceContainer = Color(0xFFEBF0FF), surfaceContainerHigh = Color(0xFFE5EBFA),
    surfaceContainerHighest = Color(0xFFDCE3F7),
    outline = Color(0xFF697699), outlineVariant = Color(0xFFC6CFE9)
)

private val Dark = darkColorScheme(
    primary = Color(0xFFB3C3FF), onPrimary = Color(0xFF102967),
    primaryContainer = Color(0xFF253D80), onPrimaryContainer = Color(0xFFE4EAFF),
    secondary = Color(0xFFC2CEEF), onSecondary = SaathInk.midnight,
    secondaryContainer = Color(0xFF273656), onSecondaryContainer = SaathInk.mist,
    tertiary = SaathInk.mango, onTertiary = Color(0xFF412B00),
    tertiaryContainer = Color(0xFF654516), onTertiaryContainer = Color(0xFFFFE0AC),
    background = Color(0xFF0D152D), onBackground = SaathInk.mist,
    surface = Color(0xFF0D152D), onSurface = SaathInk.mist,
    onSurfaceVariant = Color(0xFFC0CAE4), surfaceVariant = Color(0xFF2C3959),
    surfaceContainerLowest = Color(0xFF080F20), surfaceContainerLow = Color(0xFF1B2949),
    surfaceContainer = Color(0xFF202F50), surfaceContainerHigh = Color(0xFF253455),
    surfaceContainerHighest = Color(0xFF303F62),
    outline = Color(0xFF969FC1), outlineVariant = Color(0xFF445578)
)

// Keep Android's native fallback fonts and natural tracking for Indic clusters.
private fun type(size: Int, leading: Int, weight: FontWeight) = TextStyle(
    fontFamily = FontFamily.SansSerif, fontSize = size.sp, lineHeight = leading.sp,
    fontWeight = weight, letterSpacing = 0.sp
)

internal val SaathWordmark = type(24, 34, FontWeight.ExtraBold).copy(letterSpacing = (-0.8).sp)

private val SaathType = Typography(
    headlineLarge = type(30, 42, FontWeight.Bold).copy(lineBreak = LineBreak.Heading),
    headlineMedium = type(26, 38, FontWeight.Bold).copy(lineBreak = LineBreak.Heading),
    headlineSmall = type(24, 34, FontWeight.SemiBold),
    titleLarge = type(22, 32, FontWeight.SemiBold),
    titleMedium = type(18, 28, FontWeight.SemiBold),
    bodyLarge = type(16, 24, FontWeight.Normal),
    bodyMedium = type(15, 22, FontWeight.Normal),
    labelLarge = type(16, 24, FontWeight.Medium)
)

private val SaathShapes = Shapes(
    small = RoundedCornerShape(SaathSize.medium),
    medium = RoundedCornerShape(SaathSize.gutter),
    large = RoundedCornerShape(SaathSize.large),
    extraLarge = RoundedCornerShape(SaathSize.section)
)

@Composable
internal fun SaathTheme(
    modifier: Modifier = Modifier,
    dark: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(colorScheme = if (dark) Dark else Light, typography = SaathType, shapes = SaathShapes) {
        Surface(modifier.fillMaxSize()) {
            Box(Modifier.safeDrawingPadding().imePadding(), contentAlignment = Alignment.TopCenter) {
                Box(Modifier.widthIn(max = SaathSize.maxWidth).fillMaxSize()) { content() }
            }
        }
    }
}

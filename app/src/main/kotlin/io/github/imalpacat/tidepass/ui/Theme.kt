package io.github.imalpacat.tidepass.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.imalpacat.tidepass.data.ThemeChoice

/** Colours with a fixed meaning. Teal is the network working, amber is "you are needed". Nothing else is coloured. */
@Immutable
data class TideColors(val water: Color, val waterDeep: Color, val attention: Color, val attentionContainer: Color)

private val LocalTide = staticCompositionLocalOf<TideColors> { error("TidepassTheme missing") }

val MaterialTheme.tide: TideColors
    @Composable get() = LocalTide.current

private val Light = lightColorScheme(
    primary = Color(0xFF0B6470), onPrimary = Color.White,
    primaryContainer = Color(0xFFCFE9EA), onPrimaryContainer = Color(0xFF06363D),
    secondary = Color(0xFF46606A), onSecondary = Color.White,
    secondaryContainer = Color(0xFFDDE8EA), onSecondaryContainer = Color(0xFF1B3138),
    background = Color(0xFFF4F7F7), onBackground = Color(0xFF102023),
    surface = Color(0xFFF4F7F7), onSurface = Color(0xFF102023),
    surfaceVariant = Color(0xFFE3EAEB), onSurfaceVariant = Color(0xFF4C5D62),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFFBFCFC),
    surfaceContainer = Color(0xFFECF1F1), surfaceContainerHigh = Color(0xFFE6ECED), surfaceContainerHighest = Color(0xFFDFE7E8),
    outline = Color(0xFF73858A), outlineVariant = Color(0xFFCFD9DB),
    error = Color(0xFFA8362A), onError = Color.White, errorContainer = Color(0xFFF9DEDA), onErrorContainer = Color(0xFF4A120B)
)

/** Not an inversion of the light scheme: surfaces are near-black sea, and the water is what gives light. */
private val Dark = darkColorScheme(
    primary = Color(0xFF86D5D3), onPrimary = Color(0xFF00363B),
    primaryContainer = Color(0xFF0E4A53), onPrimaryContainer = Color(0xFFC4ECEA),
    secondary = Color(0xFFB1C8CD), onSecondary = Color(0xFF1C3238),
    secondaryContainer = Color(0xFF20343A), onSecondaryContainer = Color(0xFFD0E2E5),
    background = Color(0xFF0B1214), onBackground = Color(0xFFE2EAEB),
    surface = Color(0xFF0B1214), onSurface = Color(0xFFE2EAEB),
    surfaceVariant = Color(0xFF253337), onSurfaceVariant = Color(0xFFA5B6BA),
    surfaceContainerLowest = Color(0xFF070C0E), surfaceContainerLow = Color(0xFF10191C),
    surfaceContainer = Color(0xFF141F22), surfaceContainerHigh = Color(0xFF1B282C), surfaceContainerHighest = Color(0xFF243236),
    outline = Color(0xFF7F9196), outlineVariant = Color(0xFF2E3D41),
    error = Color(0xFFFFB4A8), onError = Color(0xFF5F150C), errorContainer = Color(0xFF7A281C), onErrorContainer = Color(0xFFFFDAD4)
)

private val LightTide = TideColors(Color(0xFFBFE1E3), Color(0xFF8CC7CB), Color(0xFF94490A), Color(0xFFFBE6D3))
private val DarkTide = TideColors(Color(0xFF0E3B43), Color(0xFF14535D), Color(0xFFFFB877), Color(0xFF3D2712))

/**
 * System typeface on purpose: on a phone set to Chinese that is MiSans, Noto Sans SC or whatever the user
 * chose, and it always beats a bundled Latin font with a fallback. Line heights leave room for hanzi.
 */
private val Type = Typography().run {
    fun TextStyle.han(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) =
        copy(fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, letterSpacing = 0.sp, lineBreak = LineBreak.Paragraph)
    copy(
        displaySmall = displaySmall.han(34, 44, FontWeight.SemiBold).copy(lineBreak = LineBreak.Heading),
        headlineSmall = headlineSmall.han(24, 34, FontWeight.SemiBold).copy(lineBreak = LineBreak.Heading),
        titleLarge = titleLarge.han(20, 28, FontWeight.SemiBold),
        titleMedium = titleMedium.han(16, 24, FontWeight.Medium),
        titleSmall = titleSmall.han(14, 20, FontWeight.Medium),
        bodyLarge = bodyLarge.han(16, 26),
        bodyMedium = bodyMedium.han(14, 22),
        bodySmall = bodySmall.han(13, 20),
        labelLarge = labelLarge.han(16, 22, FontWeight.Medium),
        labelMedium = labelMedium.han(13, 18, FontWeight.Medium),
        labelSmall = labelSmall.han(12, 16, FontWeight.Medium)
    )
}

private val Shape = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun isDark(choice: ThemeChoice): Boolean = when (choice) {
    ThemeChoice.System -> isSystemInDarkTheme()
    ThemeChoice.Light -> false
    ThemeChoice.Dark -> true
}

@Composable
fun TidepassTheme(choice: ThemeChoice = ThemeChoice.System, content: @Composable () -> Unit) {
    val dark = isDark(choice)
    val scheme: ColorScheme = if (dark) Dark else Light
    CompositionLocalProvider(LocalTide provides if (dark) DarkTide else LightTide) {
        MaterialTheme(colorScheme = scheme, typography = Type, shapes = Shape, content = content)
    }
}

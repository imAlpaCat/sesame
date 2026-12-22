package io.github.imalpacat.sesame.ui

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
import io.github.imalpacat.sesame.data.ThemeChoice
import java.time.LocalTime

/** The room follows the clock. A light theme gets the two bright times of day, a dark theme the two dim ones. */
enum class Daylight(val key: String, val dark: Boolean, val wall: Color, val panel: Color) {
    Morning("morning", false, Color(0xFF9FB2C3), Color(0xFFEAF0F5)),
    Noon("noon", false, Color(0xFFA9B9AE), Color(0xFFEBF1ED)),
    Dusk("dusk", true, Color(0xFF3A2030), Color(0xFF452A3B)),
    Night("night", true, Color(0xFF23273A), Color(0xFF30354D));

    companion object {
        fun at(hour: Int, dark: Boolean) = when {
            dark -> if (hour in 15..19) Dusk else Night
            else -> if (hour in 4..10) Morning else Noon
        }
    }
}

/** Colours Material has no role for. [lit] is light coming through a door, [unlit] the outline of a dark one. */
@Immutable
data class RoomColors(val lit: Color, val unlit: Color, val onLit: Color, val attention: Color)

private val LocalRoomColors = staticCompositionLocalOf<RoomColors> { error("SesameTheme missing") }
private val LocalDaylight = staticCompositionLocalOf<Daylight> { error("SesameTheme missing") }

val MaterialTheme.room: RoomColors
    @Composable get() = LocalRoomColors.current
val MaterialTheme.daylight: Daylight
    @Composable get() = LocalDaylight.current

private val DayInk = Color(0xFF101D26)
private val DaySoft = Color(0xFF263B49)
private val NightInk = Color(0xFFF8F1E6)
private val NightSoft = Color(0xFFEFE8DC)
private val Lamp = Color(0xFFFFDFB9)
private val Umber = Color(0xFF2B1A06)

private fun day(light: Daylight) = lightColorScheme(
    primary = DayInk, onPrimary = Color.White,
    primaryContainer = DayInk, onPrimaryContainer = Color.White,
    secondary = DaySoft, onSecondary = Color.White,
    secondaryContainer = light.panel, onSecondaryContainer = DayInk,
    background = light.wall, onBackground = DayInk,
    surface = light.wall, onSurface = DayInk,
    surfaceVariant = light.panel, onSurfaceVariant = DaySoft,
    surfaceContainerLowest = light.panel, surfaceContainerLow = light.panel,
    surfaceContainer = light.panel, surfaceContainerHigh = light.panel, surfaceContainerHighest = light.panel,
    outline = DayInk.copy(alpha = 0.62f), outlineVariant = DayInk.copy(alpha = 0.16f),
    error = Color(0xFF8C1D10), onError = Color.White
)

private fun night(light: Daylight) = darkColorScheme(
    primary = Lamp, onPrimary = Umber,
    primaryContainer = Lamp, onPrimaryContainer = Umber,
    secondary = NightSoft, onSecondary = light.wall,
    secondaryContainer = light.panel, onSecondaryContainer = NightInk,
    background = light.wall, onBackground = NightInk,
    surface = light.wall, onSurface = NightInk,
    surfaceVariant = light.panel, onSurfaceVariant = NightSoft,
    surfaceContainerLowest = light.wall, surfaceContainerLow = light.wall,
    surfaceContainer = light.panel, surfaceContainerHigh = light.panel, surfaceContainerHighest = light.panel,
    outline = NightInk.copy(alpha = 0.62f), outlineVariant = NightInk.copy(alpha = 0.15f),
    error = Color(0xFFFFB4A0), onError = Color(0xFF4A0F05)
)

private val DayRoom = RoomColors(Color(0xFFFFF7E6), DayInk.copy(alpha = 0.46f), DayInk, Color(0xFF6E2404))
private val NightRoom = RoomColors(Color(0xFFFFDCB0), NightInk.copy(alpha = 0.46f), Umber, Color(0xFFFFB891))

/**
 * System typeface on purpose: on a phone set to Chinese that is MiSans, Noto Sans SC or whatever the user
 * chose, and it always beats a bundled Latin font with a fallback. Line heights leave room for hanzi.
 */
private val Type = Typography().run {
    fun TextStyle.han(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) =
        copy(fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, letterSpacing = 0.sp, lineBreak = LineBreak.Paragraph)
    copy(
        displaySmall = displaySmall.han(38, 48, FontWeight.Light).copy(lineBreak = LineBreak.Heading),
        headlineSmall = headlineSmall.han(22, 30, FontWeight.Normal).copy(lineBreak = LineBreak.Heading),
        titleLarge = titleLarge.han(22, 30, FontWeight.Light),
        titleMedium = titleMedium.han(17, 24, FontWeight.Medium),
        titleSmall = titleSmall.han(14, 20, FontWeight.Medium),
        bodyLarge = bodyLarge.han(16, 25),
        bodyMedium = bodyMedium.han(14, 22),
        bodySmall = bodySmall.han(13, 20),
        labelLarge = labelLarge.han(16, 22, FontWeight.Medium),
        labelMedium = labelMedium.han(14, 20, FontWeight.Medium),
        labelSmall = labelSmall.han(13, 18, FontWeight.Medium)
    )
}

private val Shape = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun isDark(choice: ThemeChoice): Boolean = when (choice) {
    ThemeChoice.System -> isSystemInDarkTheme()
    ThemeChoice.Light -> false
    ThemeChoice.Dark -> true
}

@Composable
fun SesameTheme(choice: ThemeChoice = ThemeChoice.System, hour: Int = LocalTime.now().hour, content: @Composable () -> Unit) {
    val daylight = Daylight.at(hour, isDark(choice))
    val scheme: ColorScheme = if (daylight.dark) night(daylight) else day(daylight)
    CompositionLocalProvider(LocalDaylight provides daylight, LocalRoomColors provides if (daylight.dark) NightRoom else DayRoom) {
        MaterialTheme(colorScheme = scheme, typography = Type, shapes = Shape, content = content)
    }
}

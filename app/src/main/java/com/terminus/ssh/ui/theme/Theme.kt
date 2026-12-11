package com.terminus.ssh.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.terminus.ssh.data.TerminalThemePreset

object TerminusColors {
    val Background = Color(0xFF0B1120)
    val Surface = Color(0xFF111A2E)
    val Card = Color(0xFF172236)
    val CardElevated = Color(0xFF1D2A42)
    val TerminalBg = Color(0xFF080D18)
    val Border = Color(0xFF26344F)

    val TextPrimary = Color(0xFFF1F5F9)
    val TextSecondary = Color(0xFF94A3B8)
    val TextMuted = Color(0xFF64748B)

    val AccentPurple = Color(0xFF7C6CF6)
    val AccentBlue = Color(0xFF4F9CF9)
    val AccentCyan = Color(0xFF38BDF8)

    val OnlineGreen = Color(0xFF22C55E)
    val OnlineGreenBg = Color(0xFF113526)
    val WarningAmber = Color(0xFFF59E0B)
    val ErrorRed = Color(0xFFEF4444)

    val PrimaryGradient = Brush.horizontalGradient(
        colors = listOf(AccentPurple, AccentBlue)
    )

    val ProgressGradient = Brush.horizontalGradient(
        colors = listOf(AccentPurple, AccentCyan)
    )
}

data class TerminalPalette(
    val bg: Color,
    val fg: Color,
    val green: Color,
    val cyan: Color,
    val yellow: Color,
    val red: Color,
    val blue: Color,
    val magenta: Color
)

fun TerminalThemePreset.toPalette(): TerminalPalette = when (this) {
    TerminalThemePreset.TERMINUS_DARK -> TerminalPalette(
        bg = Color(0xFF080D18),
        fg = Color(0xFFE2E8F0),
        green = Color(0xFF34D399),
        cyan = Color(0xFF22D3EE),
        yellow = Color(0xFFFBBF24),
        red = Color(0xFFF87171),
        blue = Color(0xFF60A5FA),
        magenta = Color(0xFFC084FC)
    )
    TerminalThemePreset.DRACULA -> TerminalPalette(
        bg = Color(0xFF282A36),
        fg = Color(0xFFF8F8F2),
        green = Color(0xFF50FA7B),
        cyan = Color(0xFF8BE9FD),
        yellow = Color(0xFFF1FA8C),
        red = Color(0xFFFF5555),
        blue = Color(0xFF6272A4),
        magenta = Color(0xFFFF79C6)
    )
    TerminalThemePreset.MONOKAI -> TerminalPalette(
        bg = Color(0xFF272822),
        fg = Color(0xFFF8F8F2),
        green = Color(0xFFA6E22E),
        cyan = Color(0xFF66D9EF),
        yellow = Color(0xFFE6DB74),
        red = Color(0xFFF92672),
        blue = Color(0xFF66D9EF),
        magenta = Color(0xFFAE81FF)
    )
    TerminalThemePreset.SOLARIZED_DARK -> TerminalPalette(
        bg = Color(0xFF002B36),
        fg = Color(0xFF839496),
        green = Color(0xFF859900),
        cyan = Color(0xFF2AA198),
        yellow = Color(0xFFB58900),
        red = Color(0xFFDC322F),
        blue = Color(0xFF268BD2),
        magenta = Color(0xFFD33682)
    )
}

private val DarkColors = darkColorScheme(
    primary = TerminusColors.AccentBlue,
    secondary = TerminusColors.AccentPurple,
    tertiary = TerminusColors.AccentCyan,
    background = TerminusColors.Background,
    surface = TerminusColors.Surface,
    surfaceVariant = TerminusColors.Card,
    onPrimary = Color.White,
    onSecondary = Color.White,
    onBackground = TerminusColors.TextPrimary,
    onSurface = TerminusColors.TextPrimary,
    onSurfaceVariant = TerminusColors.TextSecondary,
    outline = TerminusColors.Border,
    error = TerminusColors.ErrorRed
)

private val TerminusTypography = Typography(
    titleLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        letterSpacing = (-0.2).sp,
        color = TerminusColors.TextPrimary
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        color = TerminusColors.TextPrimary
    ),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        color = TerminusColors.TextPrimary
    ),
    bodySmall = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        color = TerminusColors.TextSecondary
    ),
    labelMedium = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        fontFamily = FontFamily.SansSerif
    )
)

@Composable
fun TerminusTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkColors,
        typography = TerminusTypography,
        content = content
    )
}

package io.github.noctis.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.sp

@Immutable
data class NoctisExtendedColors(
    val isDark: Boolean,
    val cardBorder: Color,
    val subtleDivider: Color,
    val frost: Color,
    val emerald: Color,
    val amber: Color,
    val rose: Color,
    val violet: Color,
    val teal: Color,
    val heroStart: Color,
    val heroEnd: Color
)

private val DarkExtended = NoctisExtendedColors(
    isDark = true,
    cardBorder = Color(0xFF1F2B3E),
    subtleDivider = Color(0xFF1A2333),
    frost = Color(0xFF38BDF8),
    emerald = Color(0xFF34D399),
    amber = Color(0xFFFBBF24),
    rose = Color(0xFFFB7185),
    violet = Color(0xFFA78BFA),
    teal = Color(0xFF2DD4BF),
    heroStart = Color(0xFF0E1B30),
    heroEnd = Color(0xFF0B1322)
)

private val LightExtended = NoctisExtendedColors(
    isDark = false,
    cardBorder = Color(0xFFE3EAF4),
    subtleDivider = Color(0xFFEAF0F7),
    frost = Color(0xFF0284C7),
    emerald = Color(0xFF059669),
    amber = Color(0xFFD97706),
    rose = Color(0xFFE11D48),
    violet = Color(0xFF7C3AED),
    teal = Color(0xFF0D9488),
    heroStart = Color(0xFFEEF7FF),
    heroEnd = Color(0xFFFFFFFF)
)

val LocalNoctisColors = staticCompositionLocalOf { DarkExtended }

private val NoctisDarkScheme = darkColorScheme(
    primary = Color(0xFF38BDF8),
    onPrimary = Color(0xFF032333),
    primaryContainer = Color(0xFF0C354D),
    onPrimaryContainer = Color(0xFFCBEFFF),
    secondary = Color(0xFF94A3B8),
    onSecondary = Color(0xFF0F172A),
    secondaryContainer = Color(0xFF1A2538),
    onSecondaryContainer = Color(0xFFD8E4F2),
    tertiary = Color(0xFFA78BFA),
    onTertiary = Color(0xFF1E1038),
    tertiaryContainer = Color(0xFF2C1F4A),
    onTertiaryContainer = Color(0xFFE9DDFF),
    background = Color(0xFF070B12),
    onBackground = Color(0xFFF1F5F9),
    surface = Color(0xFF070B12),
    onSurface = Color(0xFFF1F5F9),
    surfaceVariant = Color(0xFF151E2E),
    onSurfaceVariant = Color(0xFF94A3B8),
    surfaceContainerLowest = Color(0xFF05080F),
    surfaceContainerLow = Color(0xFF0F1624),
    surfaceContainer = Color(0xFF141D2E),
    surfaceContainerHigh = Color(0xFF1C273B),
    surfaceContainerHighest = Color(0xFF24324A),
    outline = Color(0xFF2D3B52),
    outlineVariant = Color(0xFF1E293B),
    error = Color(0xFFFB7185),
    onError = Color(0xFF3B0612),
    errorContainer = Color(0xFF4C0D1D),
    onErrorContainer = Color(0xFFFFD9DF)
)

private val NoctisLightScheme = lightColorScheme(
    primary = Color(0xFF0284C7),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD9F1FF),
    onPrimaryContainer = Color(0xFF03273B),
    secondary = Color(0xFF475569),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE6EEF7),
    onSecondaryContainer = Color(0xFF1E293B),
    tertiary = Color(0xFF7C3AED),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFEDE9FE),
    onTertiaryContainer = Color(0xFF2E1065),
    background = Color(0xFFF3F6FB),
    onBackground = Color(0xFF0F172A),
    surface = Color(0xFFF3F6FB),
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFE7EEF6),
    onSurfaceVariant = Color(0xFF526277),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color(0xFFF8FAFD),
    surfaceContainerHigh = Color(0xFFEDF2F9),
    surfaceContainerHighest = Color(0xFFE2E9F3),
    outline = Color(0xFFCBD5E1),
    outlineVariant = Color(0xFFE2E8F0),
    error = Color(0xFFE11D48),
    onError = Color.White,
    errorContainer = Color(0xFFFFE4E8),
    onErrorContainer = Color(0xFF4C0519)
)

private val NoctisTypography = Typography(
    headlineMedium = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 26.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.4).sp
    ),
    titleLarge = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 21.sp,
        lineHeight = 27.sp,
        letterSpacing = (-0.3).sp
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        letterSpacing = (-0.15).sp
    ),
    titleSmall = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodyLarge = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 15.sp,
        lineHeight = 21.sp
    ),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodySmall = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 17.sp
    ),
    labelLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    labelMedium = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelSmall = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp
    )
)

@Composable
fun NoctisTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val scheme = if (darkTheme) NoctisDarkScheme else NoctisLightScheme
    val extended = if (darkTheme) DarkExtended else LightExtended

    CompositionLocalProvider(LocalNoctisColors provides extended) {
        MaterialTheme(
            colorScheme = scheme,
            typography = NoctisTypography,
            content = content
        )
    }
}

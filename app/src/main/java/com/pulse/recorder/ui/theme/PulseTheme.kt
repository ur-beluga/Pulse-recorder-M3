package com.pulse.recorder.ui.theme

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
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.pulse.recorder.R
import com.pulse.recorder.model.PulseTheme
import com.pulse.recorder.model.ThemeMode

@Immutable
data class PulseColorTokens(
    val primary: Color,
    val onPrimary: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    val secondaryContainer: Color,
    val onSecondaryContainer: Color,
    val tertiary: Color,
    val tertiaryContainer: Color,
    val onTertiaryContainer: Color,
    val errorContainer: Color,
    val onErrorContainer: Color,
    val surface: Color,
    val surfaceLow: Color,
    val surfaceContainer: Color,
    val surfaceHigh: Color,
    val surfaceCard: Color,
    val onSurface: Color,
    val onSurfaceMuted: Color,
    val outlineSoft: Color,
    val rec: Color,
    val recGlow: Color,
    val isDark: Boolean
)

val RoseLight = PulseColorTokens(
    primary = Color(0xFFB51E4D),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFD9E2),
    onPrimaryContainer = Color(0xFF3E0017),
    secondaryContainer = Color(0xFFF7DCE3),
    onSecondaryContainer = Color(0xFF2B151C),
    tertiary = Color(0xFF84532E),
    tertiaryContainer = Color(0xFFFFDCBE),
    onTertiaryContainer = Color(0xFF2E1500),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    surface = Color(0xFFFFF8F9),
    surfaceLow = Color(0xFFFDF0F3),
    surfaceContainer = Color(0xFFF7E6EA),
    surfaceHigh = Color(0xFFF1DCE1),
    surfaceCard = Color(0xFFFFFFFF),
    onSurface = Color(0xFF21191B),
    onSurfaceMuted = Color(0xFF66565B),
    outlineSoft = Color(0x38837377),
    rec = Color(0xFFE11D48),
    recGlow = Color(0x42E11D48),
    isDark = false
)

val RoseDark = PulseColorTokens(
    primary = Color(0xFFFFB1C4),
    onPrimary = Color(0xFF630025),
    primaryContainer = Color(0xFF8E0037),
    onPrimaryContainer = Color(0xFFFFD9E2),
    secondaryContainer = Color(0xFF4B333B),
    onSecondaryContainer = Color(0xFFFFD9E2),
    tertiary = Color(0xFFF2BC92),
    tertiaryContainer = Color(0xFF5F3C1E),
    onTertiaryContainer = Color(0xFFFFDCBE),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    surface = Color(0xFF150F11),
    surfaceLow = Color(0xFF1D1518),
    surfaceContainer = Color(0xFF251C1F),
    surfaceHigh = Color(0xFF302529),
    surfaceCard = Color(0xFF21191B),
    onSurface = Color(0xFFF2E2E6),
    onSurfaceMuted = Color(0xFFB6A3A8),
    outlineSoft = Color(0x24D5C2C6),
    rec = Color(0xFFFB7185),
    recGlow = Color(0x4DFB7185),
    isDark = true
)

val IndigoLight = PulseColorTokens(
    primary = Color(0xFF4A44DF),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE1E0FF),
    onPrimaryContainer = Color(0xFF0E0664),
    secondaryContainer = Color(0xFFE3E2F7),
    onSecondaryContainer = Color(0xFF1A1A2C),
    tertiary = Color(0xFF006B5E),
    tertiaryContainer = Color(0xFF9CF3E2),
    onTertiaryContainer = Color(0xFF00201B),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    surface = Color(0xFFFAF9FF),
    surfaceLow = Color(0xFFF2F0FC),
    surfaceContainer = Color(0xFFE9E7F7),
    surfaceHigh = Color(0xFFE0DDF2),
    surfaceCard = Color(0xFFFFFFFF),
    onSurface = Color(0xFF191924),
    onSurfaceMuted = Color(0xFF5C5B6E),
    outlineSoft = Color(0x38777685),
    rec = Color(0xFFE11D48),
    recGlow = Color(0x3DE11D48),
    isDark = false
)

val IndigoDark = PulseColorTokens(
    primary = Color(0xFFC0C1FF),
    onPrimary = Color(0xFF1B1385),
    primaryContainer = Color(0xFF342C9E),
    onPrimaryContainer = Color(0xFFE1E0FF),
    secondaryContainer = Color(0xFF3A3B52),
    onSecondaryContainer = Color(0xFFE3E2F7),
    tertiary = Color(0xFF7FD7C7),
    tertiaryContainer = Color(0xFF004F45),
    onTertiaryContainer = Color(0xFF9CF3E2),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    surface = Color(0xFF101018),
    surfaceLow = Color(0xFF171722),
    surfaceContainer = Color(0xFF1F1F2D),
    surfaceHigh = Color(0xFF29293A),
    surfaceCard = Color(0xFF1A1A26),
    onSurface = Color(0xFFE7E6F4),
    onSurfaceMuted = Color(0xFFA9A8BC),
    outlineSoft = Color(0x24C7C5D6),
    rec = Color(0xFFFB7185),
    recGlow = Color(0x47FB7185),
    isDark = true
)

val SageLight = PulseColorTokens(
    primary = Color(0xFF1A6B42),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFA7F3C1),
    onPrimaryContainer = Color(0xFF002110),
    secondaryContainer = Color(0xFFD5E8D9),
    onSecondaryContainer = Color(0xFF0F2015),
    tertiary = Color(0xFF964721),
    tertiaryContainer = Color(0xFFFFDBCC),
    onTertiaryContainer = Color(0xFF351000),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    surface = Color(0xFFF6FBF6),
    surfaceLow = Color(0xFFEDF5EE),
    surfaceContainer = Color(0xFFE3EEE5),
    surfaceHigh = Color(0xFFD9E6DB),
    surfaceCard = Color(0xFFFFFFFF),
    onSurface = Color(0xFF161D18),
    onSurfaceMuted = Color(0xFF526056),
    outlineSoft = Color(0x38717972),
    rec = Color(0xFFD93829),
    recGlow = Color(0x3DD93829),
    isDark = false
)

val SageDark = PulseColorTokens(
    primary = Color(0xFF8CD9A7),
    onPrimary = Color(0xFF00381C),
    primaryContainer = Color(0xFF00522D),
    onPrimaryContainer = Color(0xFFA7F3C1),
    secondaryContainer = Color(0xFF304436),
    onSecondaryContainer = Color(0xFFD5E8D9),
    tertiary = Color(0xFFFFB596),
    tertiaryContainer = Color(0xFF742E0D),
    onTertiaryContainer = Color(0xFFFFDBCC),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    surface = Color(0xFF0D140F),
    surfaceLow = Color(0xFF141C16),
    surfaceContainer = Color(0xFF1B251E),
    surfaceHigh = Color(0xFF253028),
    surfaceCard = Color(0xFF17201A),
    onSurface = Color(0xFFE1EAE3),
    onSurfaceMuted = Color(0xFF9FAE9F),
    outlineSoft = Color(0x24C0C9C0),
    rec = Color(0xFFFF6E61),
    recGlow = Color(0x47FF6E61),
    isDark = true
)

val AmberLight = PulseColorTokens(
    primary = Color(0xFF994600),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFDCC7),
    onPrimaryContainer = Color(0xFF311200),
    secondaryContainer = Color(0xFFF5DFD1),
    onSecondaryContainer = Color(0xFF2B170A),
    tertiary = Color(0xFF00667C),
    tertiaryContainer = Color(0xFFBCEBFF),
    onTertiaryContainer = Color(0xFF001F27),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    surface = Color(0xFFFFF9F5),
    surfaceLow = Color(0xFFFBF1EA),
    surfaceContainer = Color(0xFFF4E7DE),
    surfaceHigh = Color(0xFFECE0D6),
    surfaceCard = Color(0xFFFFFFFF),
    onSurface = Color(0xFF211A15),
    onSurfaceMuted = Color(0xFF66564C),
    outlineSoft = Color(0x3884746A),
    rec = Color(0xFFD92D20),
    recGlow = Color(0x3DD92D20),
    isDark = false
)

val AmberDark = PulseColorTokens(
    primary = Color(0xFFFFB787),
    onPrimary = Color(0xFF512200),
    primaryContainer = Color(0xFF743300),
    onPrimaryContainer = Color(0xFFFFDCC7),
    secondaryContainer = Color(0xFF4E382A),
    onSecondaryContainer = Color(0xFFF5DFD1),
    tertiary = Color(0xFF7ED4EF),
    tertiaryContainer = Color(0xFF004D5E),
    onTertiaryContainer = Color(0xFFBCEBFF),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    surface = Color(0xFF16100C),
    surfaceLow = Color(0xFF1E1611),
    surfaceContainer = Color(0xFF271E18),
    surfaceHigh = Color(0xFF322720),
    surfaceCard = Color(0xFF221914),
    onSurface = Color(0xFFEFE3DA),
    onSurfaceMuted = Color(0xFFB8A599),
    outlineSoft = Color(0x24D7C3B7),
    rec = Color(0xFFFF6B57),
    recGlow = Color(0x47FF6B57),
    isDark = true
)

val LocalPulseColors = staticCompositionLocalOf { RoseLight }

fun resolveTokens(theme: PulseTheme, dark: Boolean): PulseColorTokens = when (theme) {
    PulseTheme.ROSE -> if (dark) RoseDark else RoseLight
    PulseTheme.INDIGO -> if (dark) IndigoDark else IndigoLight
    PulseTheme.SAGE -> if (dark) SageDark else SageLight
    PulseTheme.AMBER -> if (dark) AmberDark else AmberLight
}

fun swatchGradientColors(theme: PulseTheme): List<Color> = when (theme) {
    PulseTheme.ROSE -> listOf(Color(0xFFB51E4D), Color(0xFFFB7185))
    PulseTheme.INDIGO -> listOf(Color(0xFF4A44DF), Color(0xFF818CF8))
    PulseTheme.SAGE -> listOf(Color(0xFF1A6B42), Color(0xFF52C482))
    PulseTheme.AMBER -> listOf(Color(0xFF994600), Color(0xFFF59E0B))
}

val OutfitFontFamily = FontFamily(
    Font(R.font.outfit_medium, FontWeight.Medium),
    Font(R.font.outfit_semibold, FontWeight.SemiBold),
    Font(R.font.outfit_bold, FontWeight.Bold),
    Font(R.font.outfit_extrabold, FontWeight.ExtraBold)
)

val PlusJakartaSansFontFamily = FontFamily(
    Font(R.font.plus_jakarta_sans_medium, FontWeight.Medium),
    Font(R.font.plus_jakarta_sans_semibold, FontWeight.SemiBold),
    Font(R.font.plus_jakarta_sans_bold, FontWeight.Bold),
    Font(R.font.plus_jakarta_sans_bold, FontWeight.ExtraBold)
)

private val PulseTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = OutfitFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 68.sp,
        letterSpacing = (-2.8).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = OutfitFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 24.sp,
        letterSpacing = (-0.6).sp
    ),
    titleLarge = TextStyle(
        fontFamily = OutfitFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 20.sp,
        letterSpacing = (-0.4).sp
    ),
    titleMedium = TextStyle(
        fontFamily = OutfitFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 16.sp,
        letterSpacing = (-0.2).sp
    ),
    bodyLarge = TextStyle(
        fontFamily = PlusJakartaSansFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = PlusJakartaSansFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp
    ),
    bodySmall = TextStyle(
        fontFamily = PlusJakartaSansFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp
    ),
    labelLarge = TextStyle(
        fontFamily = PlusJakartaSansFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 14.sp
    ),
    labelMedium = TextStyle(
        fontFamily = PlusJakartaSansFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 12.sp
    ),
    labelSmall = TextStyle(
        fontFamily = PlusJakartaSansFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 11.sp
    )
)

@Composable
fun PulseAppTheme(
    pulseTheme: PulseTheme,
    themeMode: ThemeMode,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val tokens = resolveTokens(pulseTheme, dark)
    val scheme = if (dark) {
        darkColorScheme(
            primary = tokens.primary,
            onPrimary = tokens.onPrimary,
            primaryContainer = tokens.primaryContainer,
            onPrimaryContainer = tokens.onPrimaryContainer,
            secondaryContainer = tokens.secondaryContainer,
            onSecondaryContainer = tokens.onSecondaryContainer,
            tertiary = tokens.tertiary,
            tertiaryContainer = tokens.tertiaryContainer,
            onTertiaryContainer = tokens.onTertiaryContainer,
            errorContainer = tokens.errorContainer,
            onErrorContainer = tokens.onErrorContainer,
            background = tokens.surface,
            surface = tokens.surface,
            surfaceVariant = tokens.surfaceContainer,
            onSurface = tokens.onSurface,
            onSurfaceVariant = tokens.onSurfaceMuted,
            outline = tokens.outlineSoft
        )
    } else {
        lightColorScheme(
            primary = tokens.primary,
            onPrimary = tokens.onPrimary,
            primaryContainer = tokens.primaryContainer,
            onPrimaryContainer = tokens.onPrimaryContainer,
            secondaryContainer = tokens.secondaryContainer,
            onSecondaryContainer = tokens.onSecondaryContainer,
            tertiary = tokens.tertiary,
            tertiaryContainer = tokens.tertiaryContainer,
            onTertiaryContainer = tokens.onTertiaryContainer,
            errorContainer = tokens.errorContainer,
            onErrorContainer = tokens.onErrorContainer,
            background = tokens.surface,
            surface = tokens.surface,
            surfaceVariant = tokens.surfaceContainer,
            onSurface = tokens.onSurface,
            onSurfaceVariant = tokens.onSurfaceMuted,
            outline = tokens.outlineSoft
        )
    }

    CompositionLocalProvider(LocalPulseColors provides tokens) {
        MaterialTheme(
            colorScheme = scheme,
            typography = PulseTypography,
            content = content
        )
    }
}

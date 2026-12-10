package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.example.data.prefs.AppThemeStyle

private val AuroraEmeraldScheme = darkColorScheme(
    primary = EmeraldGlow,
    onPrimary = ObsidianBg,
    primaryContainer = EmeraldDim,
    onPrimaryContainer = EmeraldGlow,
    secondary = GoldAura,
    onSecondary = ObsidianBg,
    secondaryContainer = GoldDim,
    onSecondaryContainer = GoldAura,
    tertiary = SkyCyan,
    onTertiary = ObsidianBg,
    background = ObsidianBg,
    onBackground = PearlText,
    surface = ObsidianSurface,
    onSurface = PearlText,
    surfaceVariant = ObsidianSurfaceVariant,
    onSurfaceVariant = SlateMuted,
    outline = ObsidianBorder,
    error = RoseError,
    onError = ObsidianBg,
    errorContainer = RoseErrorContainer,
    onErrorContainer = RoseError
)

private val RoseBlossomScheme = darkColorScheme(
    primary = Color(0xFFFF6B9D),
    onPrimary = Color(0xFF1A0710),
    primaryContainer = Color(0xFF4C142B),
    onPrimaryContainer = Color(0xFFFFB3CE),
    secondary = Color(0xFFFFD166),
    onSecondary = Color(0xFF1F1604),
    secondaryContainer = Color(0xFF42310E),
    onSecondaryContainer = Color(0xFFFFE5A3),
    tertiary = Color(0xFFF472B6),
    onTertiary = Color(0xFF1A0710),
    background = Color(0xFF110710),
    onBackground = Color(0xFFFDF2F8),
    surface = Color(0xFF1C0D1A),
    onSurface = Color(0xFFFDF2F8),
    surfaceVariant = Color(0xFF2B1427),
    onSurfaceVariant = Color(0xFFD8B4C9),
    outline = Color(0xFF4B2542),
    error = RoseError,
    onError = Color(0xFF110710),
    errorContainer = RoseErrorContainer,
    onErrorContainer = RoseError
)

private val RoyalAmethystScheme = darkColorScheme(
    primary = Color(0xFFC084FC),
    onPrimary = Color(0xFF120721),
    primaryContainer = Color(0xFF341859),
    onPrimaryContainer = Color(0xFFE9D5FF),
    secondary = Color(0xFF38BDF8),
    onSecondary = Color(0xFF041A26),
    secondaryContainer = Color(0xFF0F344A),
    onSecondaryContainer = Color(0xFFBAE6FD),
    tertiary = GoldAura,
    onTertiary = Color(0xFF120721),
    background = Color(0xFF090714),
    onBackground = Color(0xFFF3E8FF),
    surface = Color(0xFF120F26),
    onSurface = Color(0xFFF3E8FF),
    surfaceVariant = Color(0xFF1D183B),
    onSurfaceVariant = Color(0xFFB5A9D6),
    outline = Color(0xFF352C61),
    error = RoseError,
    onError = Color(0xFF090714),
    errorContainer = RoseErrorContainer,
    onErrorContainer = RoseError
)

private val ShahiGoldScheme = darkColorScheme(
    primary = Color(0xFFFBBF24),
    onPrimary = Color(0xFF1C1303),
    primaryContainer = Color(0xFF453108),
    onPrimaryContainer = Color(0xFFFDE68A),
    secondary = Color(0xFFFB7185),
    onSecondary = Color(0xFF21070C),
    secondaryContainer = Color(0xFF4A131E),
    onSecondaryContainer = Color(0xFFFECDD3),
    tertiary = EmeraldGlow,
    onTertiary = Color(0xFF1C1303),
    background = Color(0xFF100C06),
    onBackground = Color(0xFFFEF7EC),
    surface = Color(0xFF1B150B),
    onSurface = Color(0xFFFEF7EC),
    surfaceVariant = Color(0xFF2A2112),
    onSurfaceVariant = Color(0xFFD4C19F),
    outline = Color(0xFF4A3A20),
    error = RoseError,
    onError = Color(0xFF100C06),
    errorContainer = RoseErrorContainer,
    onErrorContainer = RoseError
)

private val PearlLightScheme = lightColorScheme(
    primary = LightEmerald,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD0F5EC),
    onPrimaryContainer = Color(0xFF00382B),
    secondary = Color(0xFFD9468F),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFCE7F3),
    onSecondaryContainer = Color(0xFF500724),
    tertiary = LightGold,
    onTertiary = Color.White,
    background = LightBg,
    onBackground = LightInk,
    surface = LightSurface,
    onSurface = LightInk,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = Color(0xFF475569),
    outline = Color(0xFFCBD5E1),
    error = Color(0xFFBE123C),
    onError = Color.White,
    errorContainer = Color(0xFFFFE4E6),
    onErrorContainer = Color(0xFF881337)
)

@Composable
fun JannatTheme(
    themeStyle: AppThemeStyle = AppThemeStyle.AURORA_EMERALD,
    content: @Composable () -> Unit
) {
    val colorScheme = when (themeStyle) {
        AppThemeStyle.AURORA_EMERALD -> AuroraEmeraldScheme
        AppThemeStyle.ROSE_BLOSSOM -> RoseBlossomScheme
        AppThemeStyle.ROYAL_AMETHYST -> RoyalAmethystScheme
        AppThemeStyle.SHAHI_GOLD -> ShahiGoldScheme
        AppThemeStyle.PEARL_LIGHT -> PearlLightScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = JannatTypography,
        content = content
    )
}

package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

// ==============================================================================
// Adaptive Semantic App Colors (Credit, Paid, Warning, Hero, Signature Paper)
// ==============================================================================

@Immutable
data class AppColors(
    val isDark: Boolean,
    val creditText: Color,
    val creditSolid: Color,
    val onCreditSolid: Color,
    val creditContainer: Color,
    val onCreditContainer: Color,
    val creditBadge: Color,
    val onCreditBadge: Color,
    val paidText: Color,
    val paidSolid: Color,
    val onPaidSolid: Color,
    val paidContainer: Color,
    val onPaidContainer: Color,
    val paidBadge: Color,
    val onPaidBadge: Color,
    val warningText: Color,
    val warningAccent: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val infoText: Color,
    val infoContainer: Color,
    val heroGradientStart: Color,
    val heroGradientEnd: Color,
    val heroBorder: Color,
    val onHero: Color,
    val onHeroMuted: Color,
    val heroChipSurface: Color,
    val heroDivider: Color,
    val signaturePaper: Color,
    val signatureInk: Color,
    val signaturePlaceholder: Color,
    val signaturePlaceholderSub: Color,
    val signatureGuideLine: Color
)

private val LightAppColors = AppColors(
    isDark = false,
    creditText = LightCreditText,
    creditSolid = LightCreditSolid,
    onCreditSolid = LightOnCreditSolid,
    creditContainer = LightCreditContainer,
    onCreditContainer = LightOnCreditContainer,
    creditBadge = LightCreditBadge,
    onCreditBadge = LightOnCreditBadge,
    paidText = LightPaidText,
    paidSolid = LightPaidSolid,
    onPaidSolid = LightOnPaidSolid,
    paidContainer = LightPaidContainer,
    onPaidContainer = LightOnPaidContainer,
    paidBadge = LightPaidBadge,
    onPaidBadge = LightOnPaidBadge,
    warningText = LightWarningText,
    warningAccent = LightWarningAccent,
    warningContainer = LightWarningContainer,
    onWarningContainer = LightOnWarningContainer,
    infoText = LightInfoText,
    infoContainer = LightInfoContainer,
    heroGradientStart = Color(0xFFFFFFFF),
    heroGradientEnd = Color(0xFFEBF3F5),
    heroBorder = Color(0xFFD5E1E8),
    onHero = LightOnSurface,
    onHeroMuted = LightOnSurfaceVariant,
    heroChipSurface = Color(0xFFE3ECF2),
    heroDivider = Color(0xFFCBD5E1),
    signaturePaper = Color(0xFFFFFFFF),
    signatureInk = Color(0xFF0F172A),
    signaturePlaceholder = Color(0xFF64748B),
    signaturePlaceholderSub = Color(0xFF94A3B8),
    signatureGuideLine = Color(0xFFE2E8F0)
)

private val DarkAppColors = AppColors(
    isDark = true,
    creditText = DarkCreditText,
    creditSolid = DarkCreditSolid,
    onCreditSolid = DarkOnCreditSolid,
    creditContainer = DarkCreditContainer,
    onCreditContainer = DarkOnCreditContainer,
    creditBadge = DarkCreditBadge,
    onCreditBadge = DarkOnCreditBadge,
    paidText = DarkPaidText,
    paidSolid = DarkPaidSolid,
    onPaidSolid = DarkOnPaidSolid,
    paidContainer = DarkPaidContainer,
    onPaidContainer = DarkOnPaidContainer,
    paidBadge = DarkPaidBadge,
    onPaidBadge = DarkOnPaidBadge,
    warningText = DarkWarningText,
    warningAccent = DarkWarningAccent,
    warningContainer = DarkWarningContainer,
    onWarningContainer = DarkOnWarningContainer,
    infoText = DarkInfoText,
    infoContainer = DarkInfoContainer,
    heroGradientStart = Color(0xFF1A2538),
    heroGradientEnd = Color(0xFF131B2A),
    heroBorder = Color(0xFF2B3A55),
    onHero = DarkOnSurface,
    onHeroMuted = DarkOnSurfaceVariant,
    heroChipSurface = Color(0xFF233148),
    heroDivider = Color(0xFF33435C),
    signaturePaper = Color(0xFFEFF3F8), // Soft non-glaring paper tone for dark mode ink preview
    signatureInk = Color(0xFF0F172A),
    signaturePlaceholder = Color(0xFF475569),
    signaturePlaceholderSub = Color(0xFF64748B),
    signatureGuideLine = Color(0xFFCBD5E1)
)

val LocalAppColors = staticCompositionLocalOf { LightAppColors }

val MaterialTheme.appColors: AppColors
    @Composable
    @ReadOnlyComposable
    get() = LocalAppColors.current

// ==============================================================================
// Material 3 Color Schemes - Nuanced Dark & Soft Light
// ==============================================================================

private val DarkColorScheme = darkColorScheme(
    primary = BrandTealLight,
    onPrimary = Color(0xFF042F2C),
    primaryContainer = BrandTealContainerDark,
    onPrimaryContainer = BrandTealOnContainerDark,
    secondary = BrandSkyLight,
    onSecondary = Color(0xFF082F49),
    secondaryContainer = BrandSkyContainerDark,
    onSecondaryContainer = BrandSkyOnContainerDark,
    tertiary = DarkWarningText,
    onTertiary = Color(0xFF331D00),
    tertiaryContainer = DarkWarningContainer,
    onTertiaryContainer = DarkOnWarningContainer,
    background = DarkBackground,
    onBackground = DarkOnBackground,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceVariant,
    surfaceContainerLowest = DarkSurfaceContainerLowest,
    surfaceContainerLow = DarkSurfaceContainerLow,
    surfaceContainer = DarkSurfaceContainer,
    surfaceContainerHigh = DarkSurfaceContainerHigh,
    surfaceContainerHighest = DarkSurfaceContainerHighest,
    outline = DarkOutline,
    outlineVariant = DarkOutlineVariant,
    error = DarkCreditText,
    onError = DarkOnCreditSolid,
    errorContainer = DarkCreditContainer,
    onErrorContainer = DarkOnCreditContainer
)

private val LightColorScheme = lightColorScheme(
    primary = BrandTealDark,
    onPrimary = Color.White,
    primaryContainer = BrandTealContainerLight,
    onPrimaryContainer = Color(0xFF042F2C),
    secondary = BrandSky,
    onSecondary = Color.White,
    secondaryContainer = BrandSkyContainerLight,
    onSecondaryContainer = Color(0xFF0C4A6E),
    tertiary = LightWarningText,
    onTertiary = Color.White,
    tertiaryContainer = LightWarningContainer,
    onTertiaryContainer = LightOnWarningContainer,
    background = LightBackground,
    onBackground = LightOnBackground,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightOnSurfaceVariant,
    surfaceContainerLowest = LightSurfaceContainerLowest,
    surfaceContainerLow = LightSurfaceContainerLow,
    surfaceContainer = LightSurfaceContainer,
    surfaceContainerHigh = LightSurfaceContainerHigh,
    surfaceContainerHighest = LightSurfaceContainerHighest,
    outline = LightOutline,
    outlineVariant = LightOutlineVariant,
    error = LightCreditText,
    onError = Color.White,
    errorContainer = LightCreditContainer,
    onErrorContainer = LightOnCreditContainer
)

@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }
    val appColors = if (darkTheme) DarkAppColors else LightAppColors

    CompositionLocalProvider(LocalAppColors provides appColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            content = content
        )
    }
}

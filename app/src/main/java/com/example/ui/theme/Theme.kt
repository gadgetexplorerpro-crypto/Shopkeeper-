package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

data class SemanticFinancialColors(
    val positive: Color,
    val positiveContainer: Color,
    val negative: Color,
    val negativeContainer: Color,
    val warning: Color,
    val warningContainer: Color
)

val LocalFinancialColors = staticCompositionLocalOf {
    SemanticFinancialColors(
        positive = PositiveGreen,
        positiveContainer = PositiveGreenBg,
        negative = NegativeRed,
        negativeContainer = NegativeRedBg,
        warning = WarningAmber,
        warningContainer = WarningAmberBg
    )
}

private val LightColors = lightColorScheme(
    primary = EmeraldPrimary,
    onPrimary = EmeraldOnPrimary,
    primaryContainer = EmeraldPrimaryContainer,
    onPrimaryContainer = EmeraldOnPrimaryContainer,
    secondary = EmeraldSecondary,
    onSecondary = EmeraldOnSecondary,
    secondaryContainer = EmeraldSecondaryContainer,
    onSecondaryContainer = EmeraldOnSecondaryContainer,
    tertiary = SlateTertiary,
    onTertiary = SlateOnTertiary,
    tertiaryContainer = SlateTertiaryContainer,
    onTertiaryContainer = SlateOnTertiaryContainer,
    background = LightBackground,
    onBackground = LightOnBackground,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightOnSurfaceVariant,
    outline = LightOutline,
    error = NegativeRed,
    onError = Color.White,
    errorContainer = NegativeRedBg,
    onErrorContainer = NegativeRed
)

private val DarkColors = darkColorScheme(
    primary = DarkEmeraldPrimary,
    onPrimary = DarkEmeraldOnPrimary,
    primaryContainer = DarkEmeraldPrimaryContainer,
    onPrimaryContainer = DarkEmeraldOnPrimaryContainer,
    secondary = DarkEmeraldSecondary,
    onSecondary = DarkEmeraldOnSecondary,
    secondaryContainer = DarkEmeraldSecondaryContainer,
    onSecondaryContainer = DarkEmeraldOnSecondaryContainer,
    tertiary = SlateTertiaryContainer,
    onTertiary = SlateOnTertiaryContainer,
    background = DarkBackground,
    onBackground = DarkOnBackground,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceVariant,
    outline = DarkOutline,
    error = DarkNegativeRed,
    onError = Color(0xFF2B0707),
    errorContainer = DarkNegativeRedBg,
    onErrorContainer = DarkNegativeRed
)

private val ShopKeeperShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun ShopKeeperTheme(
    themeMode: String = "LIGHT",
    languageCode: String = "en",
    content: @Composable () -> Unit
) {
    val isDark = when (themeMode) {
        "DARK" -> true
        "LIGHT" -> false
        else -> isSystemInDarkTheme()
    }
    val isUrdu = languageCode == "ur"
    val layoutDirection = if (isUrdu) LayoutDirection.Rtl else LayoutDirection.Ltr
    val financialColors = if (isDark) {
        SemanticFinancialColors(
            positive = DarkPositiveGreen,
            positiveContainer = DarkPositiveGreenBg,
            negative = DarkNegativeRed,
            negativeContainer = DarkNegativeRedBg,
            warning = DarkWarningAmber,
            warningContainer = DarkWarningAmberBg
        )
    } else {
        SemanticFinancialColors(
            positive = PositiveGreen,
            positiveContainer = PositiveGreenBg,
            negative = NegativeRed,
            negativeContainer = NegativeRedBg,
            warning = WarningAmber,
            warningContainer = WarningAmberBg
        )
    }

    CompositionLocalProvider(
        LocalLayoutDirection provides layoutDirection,
        LocalFinancialColors provides financialColors
    ) {
        MaterialTheme(
            colorScheme = if (isDark) DarkColors else LightColors,
            typography = buildShopKeeperTypography(isUrdu),
            shapes = ShopKeeperShapes,
            content = content
        )
    }
}

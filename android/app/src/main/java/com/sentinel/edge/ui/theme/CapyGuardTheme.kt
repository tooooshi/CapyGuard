package com.sentinel.edge.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * CapyGuard Zen Design System tokens.
 * Warm stone dark surfaces paired with amber primary accents and emerald/coral semantic states.
 */
object CapyGuardColors {
    val Background = Color(0xFF12100E)
    val TopBarBackground = Color(0xFF0C0A09)
    val Surface = Color(0xFF1C1917)
    val SurfaceSubtle = Color(0xFF171412)
    val SurfaceVariant = Color(0xFF292524)

    val Primary = Color(0xFFD97706)
    val PrimaryContainer = Color(0xFF451A03)
    val OnPrimary = Color(0xFFFFFFFF)
    val OnPrimaryContainer = Color(0xFFFDE68A)

    val OnSurface = Color(0xFFFEF3C7)
    val OnSurfaceSecondary = Color(0xFFE7E5E4)
    val OnSurfaceMuted = Color(0xFFD6D3D1)
    val OnSurfaceVariant = Color(0xFFA8A29E)
    val OnSurfaceSubtle = Color(0xFF78716C)

    val Outline = Color(0xFF44403C)
    val OutlineAmber = Color(0xFF78350F)

    val Error = Color(0xFFF87171)
    val ErrorSoft = Color(0xFFFCA5A5)

    val Success = Color(0xFF10B981)
    val SuccessLight = Color(0xFF34D399)
    val SuccessText = Color(0xFF6EE7B7)
    val SuccessContainer = Color(0xFF064E3B)
    val SuccessBorder = Color(0xFF065F46)
    val SuccessButton = Color(0xFF059669)

    val Warning = Color(0xFFF59E0B)
    val WarningLight = Color(0xFFFBBF24)
    val WarningText = Color(0xFFFCD34D)
}

private val CapyGuardDarkColorScheme = darkColorScheme(
    primary = CapyGuardColors.Primary,
    onPrimary = CapyGuardColors.OnPrimary,
    primaryContainer = CapyGuardColors.PrimaryContainer,
    onPrimaryContainer = CapyGuardColors.OnPrimaryContainer,
    secondary = CapyGuardColors.Success,
    onSecondary = CapyGuardColors.OnPrimary,
    secondaryContainer = CapyGuardColors.SuccessContainer,
    onSecondaryContainer = CapyGuardColors.SuccessText,
    tertiary = CapyGuardColors.Warning,
    onTertiary = CapyGuardColors.Background,
    background = CapyGuardColors.Background,
    onBackground = CapyGuardColors.OnSurface,
    surface = CapyGuardColors.Surface,
    onSurface = CapyGuardColors.OnSurface,
    surfaceVariant = CapyGuardColors.SurfaceVariant,
    onSurfaceVariant = CapyGuardColors.OnSurfaceVariant,
    outline = CapyGuardColors.Outline,
    outlineVariant = CapyGuardColors.SurfaceVariant,
    error = CapyGuardColors.Error,
    onError = CapyGuardColors.Background
)

val CapyGuardTypography = Typography(
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 18.sp,
        lineHeight = 24.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 17.sp
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 11.sp,
        lineHeight = 15.sp
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Bold,
        fontSize = 10.sp,
        lineHeight = 14.sp
    )
)

@Composable
fun CapyGuardTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = CapyGuardDarkColorScheme,
        typography = CapyGuardTypography,
        content = content
    )
}

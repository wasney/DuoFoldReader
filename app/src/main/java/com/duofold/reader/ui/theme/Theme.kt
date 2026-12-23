package com.duofold.reader.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private val DarkColorScheme = darkColorScheme(
    primary = Color(0xFFD9A66C),
    onPrimary = Color(0xFF281807),
    primaryContainer = Color(0xFF4A3118),
    onPrimaryContainer = Color(0xFFFBE1C2),
    secondary = Color(0xFFA6B9A8),
    onSecondary = Color(0xFF172619),
    background = Color(0xFF12100E),
    onBackground = Color(0xFFEDE6DC),
    surface = Color(0xFF1B1815),
    onSurface = Color(0xFFEDE6DC),
    surfaceVariant = Color(0xFF28231E),
    onSurfaceVariant = Color(0xFFB5AAA0),
    outline = Color(0xFF4A423A)
)

private val LightColorScheme = lightColorScheme(
    primary = Color(0xFF8C5320),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFF7DEC3),
    onPrimaryContainer = Color(0xFF311904),
    secondary = Color(0xFF4F6653),
    onSecondary = Color(0xFFFFFFFF),
    background = Color(0xFFF7F2EA),
    onBackground = Color(0xFF1F1B17),
    surface = Color(0xFFFDF9F3),
    onSurface = Color(0xFF1F1B17),
    surfaceVariant = Color(0xFFECE3D6),
    onSurfaceVariant = Color(0xFF6B6258),
    outline = Color(0xFFD0C4B4)
)

private val DuoFoldTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 30.sp,
        lineHeight = 36.sp
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = 30.sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp
    )
)

@Composable
fun DuoFoldReaderTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme,
        typography = DuoFoldTypography,
        content = content
    )
}

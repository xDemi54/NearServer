package com.nearserver.app.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

// Teal-forward brand palette, used as the static fallback when dynamic color
// (Material You / Monet) is unavailable (Android < 12) or disabled.

private val BrandPrimary = Color(0xFF00696E)
private val BrandPrimaryDark = Color(0xFF4FD8DF)
private val BrandSecondary = Color(0xFF4A6362)
private val BrandTertiary = Color(0xFF4B607C)

val LightColors = lightColorScheme(
    primary = BrandPrimary,
    secondary = BrandSecondary,
    tertiary = BrandTertiary,
)

val DarkColors = darkColorScheme(
    primary = BrandPrimaryDark,
    secondary = Color(0xFFB1CCCB),
    tertiary = Color(0xFFB3C8E8),
)

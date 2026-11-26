package com.xiaoyumi.droidbuild.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

/**
 * Seed catalogue. Each entry is a reasonably saturated HSL hue; the full Material color roles are
 * derived from fixed tonal stops (see [seedScheme]) so no internal HCT API is required.
 */
enum class SeedColor(val key: String, val hue: Float, val saturation: Float) {
    BLUE("blue", 215f, 0.80f),
    GREEN("green", 152f, 0.62f),
    BROWN("brown", 30f, 0.55f),
    RED("red", 356f, 0.68f);

    companion object {
        fun fromKey(key: String): SeedColor = entries.firstOrNull { it.key == key } ?: BLUE
    }
}

/** Fixed Material-like tonal role for a custom hue/saturation. */
private fun tone(hue: Float, saturation: Float, lightness: Float) =
    Color.hsl(hue, saturation, lightness)

/**
 * Builds a complete Material 3 scheme from one seed.
 *
 * The seed fans out across the full M3 role set rather than only the primary roles:
 *  - P  tonal palette: primary and its containers/inverse
 *  - M  muted palette (same hue, low saturation): secondary
 *  - T  tertiary palette (rotated hue): tertiary
 *  - N  neutral palette (hint of the seed hue): surfaces and their five container steps,
 *       plus the bright/dim surface roles
 *  - NV neutral variant: outlines and variant surfaces
 *  - a fixed red error palette
 */
private fun seedScheme(seed: SeedColor, dark: Boolean): androidx.compose.material3.ColorScheme {
    val h = seed.hue
    val pSat = seed.saturation
    val mSat = (pSat * 0.35f).coerceAtMost(0.30f)
    val tHue = (h + 45f) % 360f
    val tSat = 0.40f
    val nSat = 0.06f
    val nvSat = 0.14f
    val errH = 4f
    val errSat = 0.70f

    return if (dark) {
        darkColorScheme(
            // Primary tonal palette
            primary = tone(h, pSat, 0.80f),
            onPrimary = tone(h, pSat, 0.10f),
            primaryContainer = tone(h, pSat, 0.30f),
            onPrimaryContainer = tone(h, pSat, 0.92f),
            inversePrimary = tone(h, pSat, 0.42f),
            // Secondary (muted)
            secondary = tone(h, mSat, 0.78f),
            onSecondary = tone(h, mSat, 0.10f),
            secondaryContainer = tone(h, mSat, 0.30f),
            onSecondaryContainer = tone(h, mSat, 0.92f),
            // Tertiary
            tertiary = tone(tHue, tSat, 0.80f),
            onTertiary = tone(tHue, tSat, 0.10f),
            tertiaryContainer = tone(tHue, tSat, 0.32f),
            onTertiaryContainer = tone(tHue, tSat, 0.92f),
            // Error
            error = tone(errH, errSat, 0.80f),
            onError = tone(errH, errSat, 0.10f),
            errorContainer = tone(errH, errSat, 0.30f),
            onErrorContainer = tone(errH, errSat, 0.92f),
            // Neutral background / surface
            background = tone(h, nSat, 0.10f),
            onBackground = tone(h, nSat, 0.90f),
            surface = tone(h, nSat, 0.10f),
            onSurface = tone(h, nSat, 0.90f),
            surfaceVariant = tone(h, nvSat, 0.30f),
            onSurfaceVariant = tone(h, nvSat, 0.82f),
            surfaceTint = tone(h, pSat, 0.80f),
            // Five surface container steps + bright/dim
            surfaceContainerLowest = tone(h, nSat, 0.06f),
            surfaceContainerLow = tone(h, nSat, 0.09f),
            surfaceContainer = tone(h, nSat, 0.13f),
            surfaceContainerHigh = tone(h, nSat, 0.18f),
            surfaceContainerHighest = tone(h, nSat, 0.23f),
            surfaceBright = tone(h, nSat, 0.24f),
            surfaceDim = tone(h, nSat, 0.07f),
            inverseSurface = tone(h, nSat, 0.90f),
            inverseOnSurface = tone(h, nSat, 0.10f),
            // Outlines + scrim
            outline = tone(h, nvSat, 0.60f),
            outlineVariant = tone(h, nvSat, 0.32f),
            scrim = Color.Black,
        )
    } else {
        lightColorScheme(
            // Primary tonal palette
            primary = tone(h, pSat, 0.42f),
            onPrimary = tone(h, pSat, 0.98f),
            primaryContainer = tone(h, pSat, 0.90f),
            onPrimaryContainer = tone(h, pSat, 0.10f),
            inversePrimary = tone(h, pSat, 0.74f),
            // Secondary (muted)
            secondary = tone(h, mSat, 0.42f),
            onSecondary = tone(h, mSat, 0.98f),
            secondaryContainer = tone(h, mSat, 0.88f),
            onSecondaryContainer = tone(h, mSat, 0.10f),
            // Tertiary
            tertiary = tone(tHue, tSat, 0.45f),
            onTertiary = tone(tHue, tSat, 0.98f),
            tertiaryContainer = tone(tHue, tSat, 0.90f),
            onTertiaryContainer = tone(tHue, tSat, 0.12f),
            // Error
            error = tone(errH, errSat, 0.42f),
            onError = tone(errH, errSat, 0.98f),
            errorContainer = tone(errH, errSat, 0.90f),
            onErrorContainer = tone(errH, errSat, 0.12f),
            // Neutral background / surface
            background = tone(h, nSat, 0.98f),
            onBackground = tone(h, nSat, 0.10f),
            surface = tone(h, nSat, 0.98f),
            onSurface = tone(h, nSat, 0.10f),
            surfaceVariant = tone(h, nvSat, 0.90f),
            onSurfaceVariant = tone(h, nvSat, 0.30f),
            surfaceTint = tone(h, pSat, 0.42f),
            // Five surface container steps + bright/dim
            surfaceContainerLowest = tone(h, nSat, 0.99f),
            surfaceContainerLow = tone(h, nSat, 0.97f),
            surfaceContainer = tone(h, nSat, 0.94f),
            surfaceContainerHigh = tone(h, nSat, 0.92f),
            surfaceContainerHighest = tone(h, nSat, 0.90f),
            surfaceBright = tone(h, nSat, 1.00f),
            surfaceDim = tone(h, nSat, 0.82f),
            inverseSurface = tone(h, nSat, 0.20f),
            inverseOnSurface = tone(h, nSat, 0.95f),
            // Outlines + scrim
            outline = tone(h, nvSat, 0.50f),
            outlineVariant = tone(h, nvSat, 0.80f),
            scrim = Color.Black,
        )
    }
}

@Composable
fun DroidBuildTheme(
    themeState: ThemeState,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val systemDark = isSystemInDarkTheme()
    val darkTheme = when (themeState.mode) {
        "light" -> false
        "dark" -> true
        else -> systemDark
    }
    val supportsDynamic = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    // Dynamic color is only applied on API 31+; otherwise the seed palette is used and the
    // seed is forced back to the default blue (see ThemeScreen for the disabled control).
    val colors = when {
        themeState.dynamic && supportsDynamic ->
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        else -> seedScheme(SeedColor.fromKey(themeState.seed), darkTheme)
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        val window = (view.context as? Activity)?.window
        if (window != null) {
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !darkTheme
        }
    }
    // Expressive theme: components pick up the expressive shapes, motion and container colors.
    // The project page's build progress bar is intentionally drawn separately so it stays a
    // thin straight bar instead of the expressive wavy style.
    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    MaterialExpressiveTheme(
        colorScheme = colors,
        typography = AppTypography,
        content = content,
    )
}

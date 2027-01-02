package app.beansontoast.tutti.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import app.beansontoast.tutti.platform.data.DarkPalette
import app.beansontoast.tutti.platform.data.LightPalette

/**
 * Dark-first Material 3 theme with dynamic colour (Android 12+).
 * [trueBlack] swaps background and surface for pure black, for OLED.
 *
 * Without dynamic colour (Android 11 and below) the scheme is Material 3's baseline: Erwann
 * preferred it to a brand scheme on his OnePlus (2026-10-24). What must follow the theme is that
 * nothing (messages, menus, the window) falls outside whichever scheme is in use.
 *
 * [lightPalette] and [darkPalette] swap the phone's colours for a fixed [Palettes] scheme
 * (2026-12-28): Sand or monochrome in light, monochrome in dark. Default keeps the above.
 */
@Composable
fun TuttiTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    trueBlack: Boolean = false,
    dynamicColor: Boolean = true,
    lightPalette: LightPalette = LightPalette.DEFAULT,
    darkPalette: DarkPalette = DarkPalette.DEFAULT,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val fixed = if (darkTheme) {
        when (darkPalette) {
            DarkPalette.DEFAULT -> null
            DarkPalette.MONO -> Palettes.monoDark
        }
    } else {
        when (lightPalette) {
            LightPalette.DEFAULT -> null
            LightPalette.SAND -> Palettes.sand
            LightPalette.MONO -> Palettes.monoLight
        }
    }
    val base = when {
        fixed != null -> fixed
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        darkTheme -> darkColorScheme()
        else -> lightColorScheme()
    }
    val scheme = if (darkTheme && trueBlack) {
        base.copy(background = Color.Black, surface = Color.Black)
    } else {
        base
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

package app.beansontoast.tutti.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/**
 * The fixed palettes beside the phone's own colours (Erwann, 2026-12-28). Each one fills every
 * role the screens read, the surface containers above all (the pad, the sheets, the rows), so
 * nothing falls back to a Material You tone from another scheme.
 */
internal object Palettes {
    /**
     * The landing page's light theme (tutti.beansontoast.app): ivory ground, warm stone
     * containers, ink for what is pressed or on. Values are the page's own tokens.
     */
    val sand: ColorScheme = run {
        val ink = Color(0xFF1C1B22)
        val ivory = Color(0xFFF2EDE4)
        lightColorScheme(
            primary = ink,
            onPrimary = ivory,
            primaryContainer = Color(0xFFD4CBBC),
            onPrimaryContainer = ink,
            inversePrimary = Color(0xFFC9BFAE),
            secondary = Color(0xFF57525C),
            onSecondary = ivory,
            secondaryContainer = Color(0xFFE0D8CB),
            onSecondaryContainer = ink,
            // The page's amber, darkened until it reads as text on ivory.
            tertiary = Color(0xFF8A5A1F),
            onTertiary = Color.White,
            tertiaryContainer = Color(0xFFEEDAC2),
            onTertiaryContainer = Color(0xFF3A2611),
            background = ivory,
            onBackground = ink,
            surface = ivory,
            onSurface = ink,
            surfaceVariant = Color(0xFFE0D8CB),
            onSurfaceVariant = Color(0xFF57525C),
            surfaceTint = Color(0xFF8C857C),
            inverseSurface = ink,
            inverseOnSurface = ivory,
            outline = Color(0xFF8C857C),
            outlineVariant = Color(0xFFD4CBBC),
            surfaceBright = Color(0xFFFBF8F2),
            surfaceDim = Color(0xFFDDD5C8),
            surfaceContainerLowest = Color(0xFFFBF8F2),
            surfaceContainerLow = Color(0xFFEEE8DE),
            surfaceContainer = Color(0xFFE9E3D8),
            surfaceContainerHigh = Color(0xFFE0D8CB),
            surfaceContainerHighest = Color(0xFFD4CBBC),
        )
    }

    /** Greys only, for a light room: near-black ink on near-white. */
    val monoLight: ColorScheme = run {
        val ink = Color(0xFF1B1B1B)
        lightColorScheme(
            primary = ink,
            onPrimary = Color.White,
            primaryContainer = Color(0xFFD6D6D6),
            onPrimaryContainer = ink,
            inversePrimary = Color(0xFFC6C6C6),
            secondary = Color(0xFF4A4A4A),
            onSecondary = Color.White,
            secondaryContainer = Color(0xFFE0E0E0),
            onSecondaryContainer = ink,
            tertiary = Color(0xFF3D3D3D),
            onTertiary = Color.White,
            tertiaryContainer = Color(0xFFE0E0E0),
            onTertiaryContainer = ink,
            background = Color(0xFFFAFAFA),
            onBackground = ink,
            surface = Color(0xFFFAFAFA),
            onSurface = ink,
            surfaceVariant = Color(0xFFE3E3E3),
            onSurfaceVariant = Color(0xFF4A4A4A),
            surfaceTint = Color(0xFF7A7A7A),
            inverseSurface = Color(0xFF2B2B2B),
            inverseOnSurface = Color(0xFFF2F2F2),
            outline = Color(0xFF7A7A7A),
            outlineVariant = Color(0xFFCFCFCF),
            surfaceBright = Color.White,
            surfaceDim = Color(0xFFDADADA),
            surfaceContainerLowest = Color.White,
            surfaceContainerLow = Color(0xFFF3F3F3),
            surfaceContainer = Color(0xFFEDEDED),
            surfaceContainerHigh = Color(0xFFE6E6E6),
            surfaceContainerHighest = Color(0xFFDEDEDE),
        )
    }

    /** Greys only, for a dark room. True black still applies on top. */
    val monoDark: ColorScheme = run {
        val paper = Color(0xFFE6E6E6)
        darkColorScheme(
            primary = paper,
            onPrimary = Color(0xFF121212),
            primaryContainer = Color(0xFF3A3A3A),
            onPrimaryContainer = Color(0xFFF2F2F2),
            inversePrimary = Color(0xFF4A4A4A),
            secondary = Color(0xFFC7C7C7),
            onSecondary = Color(0xFF1E1E1E),
            secondaryContainer = Color(0xFF3A3A3A),
            onSecondaryContainer = Color(0xFFF2F2F2),
            tertiary = Color(0xFFD0D0D0),
            onTertiary = Color(0xFF1E1E1E),
            tertiaryContainer = Color(0xFF3A3A3A),
            onTertiaryContainer = Color(0xFFF2F2F2),
            background = Color(0xFF121212),
            onBackground = paper,
            surface = Color(0xFF121212),
            onSurface = paper,
            surfaceVariant = Color(0xFF3A3A3A),
            onSurfaceVariant = Color(0xFFBDBDBD),
            surfaceTint = Color(0xFF8F8F8F),
            inverseSurface = paper,
            inverseOnSurface = Color(0xFF2B2B2B),
            outline = Color(0xFF8F8F8F),
            outlineVariant = Color(0xFF444444),
            surfaceBright = Color(0xFF383838),
            surfaceDim = Color(0xFF121212),
            surfaceContainerLowest = Color(0xFF0C0C0C),
            surfaceContainerLow = Color(0xFF1A1A1A),
            surfaceContainer = Color(0xFF1F1F1F),
            surfaceContainerHigh = Color(0xFF292929),
            surfaceContainerHighest = Color(0xFF333333),
        )
    }
}

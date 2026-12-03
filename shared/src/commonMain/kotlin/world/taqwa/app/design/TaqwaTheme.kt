package world.taqwa.app.design

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import world.taqwa.app.i18n.isLatinScriptUi

enum class ThemeMode { SYSTEM, LIGHT, DARK }

val LocalTaqwaColors = staticCompositionLocalOf { LightColors }

/**
 * Whether the theme in force is the dark one. Every colour a screen needs is already in
 * [LocalTaqwaColors]; this exists for the one thing that is *not* a theme role — a reciter's
 * monogram hue (`world.taqwa.app.recitation.ReciterHue`), which is per-reciter data from the
 * manifest and carries its own light and dark pair. Comparing the palette instance against
 * `DarkColors` would work and would break the day a third palette exists.
 */
val LocalTaqwaDark = staticCompositionLocalOf { false }

/**
 * Whether the phone asks for more contrast, as [TaqwaTheme] read it (accessibility round 2). Every
 * colour on a screen already follows it through [LocalTaqwaColors]; this is for the pictures of the
 * home-screen widgets (onboarding, Settings › Widgets), which draw the widgets' own palette
 * (`WidgetPalette`) and choose its high-contrast variant on the same flag as the real widgets
 * choose it on the phone's setting (spec §6). False whenever the setting is off.
 */
val LocalTaqwaHighContrast = staticCompositionLocalOf { false }

@Composable
fun TaqwaTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    SystemBarsAppearance(mode, dark)
    // The phone's own contrast setting (accessibility round 2, spec §4), read here beside the other
    // platform effect, so the body below composes in a test without the platform's observer.
    val highContrast by rememberPhoneHighContrast()
    TaqwaThemeBody(dark, highContrast, content)
}

/**
 * Everything [TaqwaTheme] provides except the system bars' appearance, which is a platform effect
 * (the simulator's test process does not survive it), so a test can compose the theme without it.
 * [highContrast] is the phone's contrast setting, read by [TaqwaTheme]; off, the palette is
 * [LightColors] or [DarkColors] itself.
 */
@Composable
internal fun TaqwaThemeBody(dark: Boolean, highContrast: Boolean = false, content: @Composable () -> Unit) {
    val colors = taqwaColors(dark, highContrast)
    // The family is built once here, for a Latin interface only; TaqwaText.faced and
    // TaqwaTypography read it instead of each building the five font files.
    val latinFamily = if (isLatinScriptUi()) manropeFamily() else null
    CompositionLocalProvider(
        LocalTaqwaColors provides colors,
        LocalTaqwaDark provides dark,
        LocalTaqwaHighContrast provides highContrast,
        LocalLatinFamily provides latinFamily,
    ) {
        MaterialTheme(
            colorScheme = if (dark) {
                darkColorScheme(
                    background = colors.background,
                    surface = colors.surface,
                    onBackground = colors.textPrimary,
                    onSurface = colors.textPrimary,
                    primary = colors.accent,
                )
            } else {
                lightColorScheme(
                    background = colors.background,
                    surface = colors.surface,
                    onBackground = colors.textPrimary,
                    onSurface = colors.textPrimary,
                    primary = colors.accent,
                )
            },
            typography = TaqwaTypography(),
            content = content,
        )
    }
}

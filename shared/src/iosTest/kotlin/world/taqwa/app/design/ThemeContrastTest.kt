package world.taqwa.app.design

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

/**
 * The theme hands every screen the palette for its darkness and the phone's contrast setting
 * (accessibility round 2, spec §4). With the setting off it is [LightColors] or [DarkColors] itself,
 * the very objects, which is what keeps every default screen as it was; the phone's setting is read
 * by [TaqwaTheme] and passed in, so the body composes here without the platform's observer.
 */
@OptIn(ExperimentalTestApi::class)
class ThemeContrastTest {

    /** What the theme tells the pictures of the widgets about the phone's contrast setting (spec §6). */
    private fun providedFlag(highContrast: Boolean?): Boolean {
        var flag: Boolean? = null
        runComposeUiTest {
            setContent {
                if (highContrast == null) TaqwaThemeBody(dark = false) { flag = LocalTaqwaHighContrast.current }
                else TaqwaThemeBody(dark = false, highContrast = highContrast) { flag = LocalTaqwaHighContrast.current }
            }
            waitForIdle()
        }
        return flag!!
    }

    private fun provided(dark: Boolean, highContrast: Boolean): Pair<TaqwaColors, Boolean> {
        var colors: TaqwaColors? = null
        var providedDark: Boolean? = null
        runComposeUiTest {
            // Not TaqwaTheme itself: its system-bar effect crashes the simulator test process.
            setContent {
                TaqwaThemeBody(dark = dark, highContrast = highContrast) {
                    colors = LocalTaqwaColors.current
                    providedDark = LocalTaqwaDark.current
                }
            }
            waitForIdle()
        }
        return colors!! to providedDark!!
    }

    @Test
    fun withThePhonesContrastOffTheThemeProvidesTheVeryPalettesOfToday() {
        assertSame(LightColors, provided(dark = false, highContrast = false).first)
        assertSame(DarkColors, provided(dark = true, highContrast = false).first)
    }

    @Test
    fun withItOnTheThemeProvidesTheHighContrastPalettes() {
        assertSame(HighContrastLightColors, provided(dark = false, highContrast = true).first)
        assertSame(HighContrastDarkColors, provided(dark = true, highContrast = true).first)
    }

    @Test
    fun theThemesDarknessIsTheSameInEitherContrast() {
        assertEquals(true, provided(dark = true, highContrast = true).second)
        assertEquals(false, provided(dark = false, highContrast = true).second)
    }

    @Test
    fun theThemeTellsAPictureOfAWidgetWhetherThePhoneAsksForContrast() {
        assertEquals(false, providedFlag(highContrast = null))
        assertEquals(false, providedFlag(highContrast = false))
        assertEquals(true, providedFlag(highContrast = true))
    }
}

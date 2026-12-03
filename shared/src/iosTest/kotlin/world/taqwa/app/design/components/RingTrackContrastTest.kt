package world.taqwa.app.design.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import world.taqwa.app.design.DarkColors
import world.taqwa.app.design.HighContrastDarkColors
import world.taqwa.app.design.HighContrastLightColors
import world.taqwa.app.design.LightColors
import world.taqwa.app.design.TaqwaThemeBody
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/**
 * The ring's track under the phone's contrast setting (accessibility round 2, spec §4): the track
 * and the part ticks read `track`, which the high-contrast palettes keep at today's hairline, so the
 * arc still reads against it; a ring drawn on the darker hairline would take the light ring's arc
 * from 3.11 to 1.17 : 1. At default settings the track is the hairline itself. The track tokens are
 * equal at default, so only a ring composed under a high-contrast palette shows which one it reads.
 */
@OptIn(ExperimentalTestApi::class)
class RingTrackContrastTest {

    /**
     * A 196 dp ring at two pixels a dp, half filled from the top (the right half, left to right)
     * with a part tick at a quarter (three o'clock, over the arc): the track's pixel at nine
     * o'clock, inside the 18 px stroke, and the tick's, inside its 2 px line across the stroke.
     */
    private fun ring(dark: Boolean, highContrast: Boolean): Pair<Int, Int> {
        var pixels = 0 to 0
        runComposeUiTest {
            setContent {
                TaqwaThemeBody(dark = dark, highContrast = highContrast) {
                    CompositionLocalProvider(
                        LocalDensity provides Density(2f),
                        LocalLayoutDirection provides LayoutDirection.Ltr,
                    ) {
                        Box(Modifier.size(196.dp)) { RingArc(progress = 0.5f, diameter = 196.dp, ticks = listOf(0.25f)) }
                    }
                }
            }
            waitForIdle()
            val map = onRoot().captureToImage().toPixelMap()
            pixels = map[8, 195].toArgb() to map[383, 195].toArgb()
        }
        return pixels
    }

    @Test
    fun atDefaultSettingsTheTrackAndTheTicksAreTodaysHairline() {
        assertEquals(LightColors.hairline.toArgb() to LightColors.hairline.toArgb(), ring(dark = false, highContrast = false))
        assertEquals(DarkColors.hairline.toArgb() to DarkColors.hairline.toArgb(), ring(dark = true, highContrast = false))
    }

    @Test
    fun underHighContrastTheTrackAndTheTicksKeepTodaysHairlineNotTheDarkerOne() {
        for ((dark, palette) in listOf(false to HighContrastLightColors, true to HighContrastDarkColors)) {
            val (track, tick) = ring(dark, highContrast = true)
            val today = (if (dark) DarkColors else LightColors).hairline.toArgb()
            assertEquals(today, track, "dark $dark: the track")
            assertEquals(today, tick, "dark $dark: the tick")
            assertNotEquals(palette.hairline.toArgb(), track, "dark $dark: not the high-contrast hairline")
        }
    }
}

package world.taqwa.app.feature.qibla

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runComposeUiTest
import world.taqwa.app.design.DarkColors
import world.taqwa.app.design.HighContrastDarkColors
import world.taqwa.app.design.LocalTaqwaColors
import world.taqwa.app.design.TaqwaThemeBody
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The aligned dial's amber halo under the phone's contrast setting in dark mode (accessibility round
 * 2, spec §4; Task 9's fix in QiblaDial). The glow's strength follows the theme's darkness, not the
 * palette's identity: the high-contrast dark palette keeps the dark palette's accent and background, so
 * the halo outside the lit rim is the same pixel with the setting on as off. Before the fix the dial
 * asked whether its palette was [DarkColors] itself, and under the high-contrast dark palette drew the
 * light theme's faint glow (0.35 of its strength).
 */
@OptIn(ExperimentalTestApi::class)
class QiblaDialContrastTest {

    /** The pixel straight below the dial's centre, 4 dp outside the lit rim's middle, where only the halo draws. */
    private fun ComposeUiTest.haloPixel(highContrast: Boolean): Pair<Color, Color> {
        var background = Color.Unspecified
        setContent {
            TaqwaThemeBody(dark = true, highContrast = highContrast) {
                val colors = LocalTaqwaColors.current
                background = colors.background
                Box(Modifier.background(colors.background).testTag(DIAL)) {
                    // Facing the qibla due north: the marker and the needle point up, away from the sample.
                    QiblaDial(headingDegrees = 0.0, bearingDegrees = 0.0, aligned = true, dimmed = false)
                }
            }
        }
        waitForIdle()
        val map = onNodeWithTag(DIAL).captureToImage().toPixelMap()
        val px = density.density
        val radius = DialSize.value / 2f
        val x = (radius * px).roundToInt()
        val y = ((radius + radius * RimR + 4f) * px).roundToInt()
        return map[x, y] to background
    }

    private fun distance(a: Color, b: Color) = abs(a.red - b.red) + abs(a.green - b.green) + abs(a.blue - b.blue)

    @Test
    fun theHaloIsTheDarkThemesWithThePhonesContrastSettingOn() {
        assertEquals(DarkColors.accent, HighContrastDarkColors.accent, "the high-contrast dark palette's accent")
        assertEquals(DarkColors.background, HighContrastDarkColors.background, "the high-contrast dark palette's ground")
        var off: Pair<Color, Color>? = null
        var on: Pair<Color, Color>? = null
        runComposeUiTest { off = haloPixel(highContrast = false) }
        runComposeUiTest { on = haloPixel(highContrast = true) }
        val (today, ground) = off!!
        val (contrast, _) = on!!
        assertTrue(distance(today, ground) > 0.05f, "no halo at the sample: $today on the ground $ground")
        assertTrue(distance(today, contrast) < 0.01f, "the halo is $contrast with the phone's contrast setting, $today without it")
    }

    private companion object {
        const val DIAL = "dial"

        /** The lit rim's middle as a share of the dial's radius (QiblaDial's outer circle, 82 of 93). */
        const val RimR = 82f / 93f
    }
}

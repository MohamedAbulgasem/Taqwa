package world.taqwa.app.feature.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import world.taqwa.app.design.TaqwaThemeBody
import world.taqwa.app.domain.WidgetBackground
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * The picture of the prayer widget in onboarding and Settings › Widgets follows the app's own
 * contrast flag (accessibility round 2, spec §6), as the real widgets follow the phone's. What this
 * holds: with the flag off the picture is, pixel for pixel, the one the theme draws when the flag
 * is left out, as every screen composes it at default settings, and it draws today's accent
 * #B5820B and not the high-contrast one; with the flag on it differs and draws the light card's
 * #8A6100 in place of #B5820B. It does not compare against the picture before round 2: today's
 * palettes are held byte for byte by `WidgetPaletteTest`, and the picture's alpha and palette
 * choice when the flag is off are read from the code.
 */
@OptIn(ExperimentalTestApi::class)
class WidgetPreviewContrastTest {

    /** Every pixel of the picture on a light card, at the default text size in 338 dp. */
    private fun picture(highContrast: Boolean?): List<Int> {
        var pixels: List<Int> = emptyList()
        runComposeUiTest {
            setContent {
                val body: @androidx.compose.runtime.Composable () -> Unit = {
                    Box(Modifier.width(338.dp)) {
                        WidgetPreview(WidgetBackground.LIGHT, systemIsDark = false, content = sampleWidgetContent())
                    }
                }
                // null: the theme as every test and the app at default settings compose it, the flag left out.
                if (highContrast == null) TaqwaThemeBody(dark = false, content = body)
                else TaqwaThemeBody(dark = false, highContrast = highContrast, content = body)
            }
            waitForIdle()
            val map = onRoot().captureToImage().toPixelMap()
            pixels = buildList(map.width * map.height) {
                for (y in 0 until map.height) for (x in 0 until map.width) add(map[x, y].toArgb())
            }
        }
        return pixels
    }

    @Test
    fun withThePhonesContrastOffThePictureIsTodays() {
        val today = picture(highContrast = null)
        assertEquals(today, picture(highContrast = false))
        assertTrue(today.any { it == Color(0xFFB5820B).toArgb() }, "today's accent is drawn")
        assertTrue(today.none { it == Color(0xFF8A6100).toArgb() }, "the high-contrast accent is not")
    }

    @Test
    fun withItOnThePictureDrawsTheHighContrastAccent() {
        val high = picture(highContrast = true)
        assertNotEquals(picture(highContrast = false), high)
        assertTrue(high.any { it == Color(0xFF8A6100).toArgb() }, "the high-contrast accent is drawn")
        assertTrue(high.none { it == Color(0xFFB5820B).toArgb() }, "today's accent is not")
    }
}

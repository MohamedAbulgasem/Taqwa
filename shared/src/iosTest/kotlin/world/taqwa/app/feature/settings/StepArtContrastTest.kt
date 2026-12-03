package world.taqwa.app.feature.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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

/**
 * The iPhone's step drawings in Settings › Widgets under the phone's contrast setting
 * (accessibility round 2, spec §4). Their pale grounds, the tile each drawing sits on and the
 * search drawing's field, are grounds and not edges: they read the track, which the high-contrast
 * palettes keep at today's hairline, so the phone slabs and the magnifier on them keep the
 * contrast they have today instead of losing it to a darker ground (the slab against its tile fell
 * from 2.84 to 1.86 : 1 in light, the magnifier from 1.99 to 1.54). The outlines and the small
 * marks stay on the hairline and darken as edges do. At default settings the track is the hairline
 * itself, so the drawings are today's there.
 */
@OptIn(ExperimentalTestApi::class)
class StepArtContrastTest {

    /** The search drawing at 40 dp on a 40-unit grid, one pixel a unit, left to right. */
    private fun search(dark: Boolean, highContrast: Boolean): (x: Int, y: Int) -> Int {
        var read: (Int, Int) -> Int = { _, _ -> 0 }
        runComposeUiTest {
            setContent {
                TaqwaThemeBody(dark = dark, highContrast = highContrast) {
                    CompositionLocalProvider(
                        LocalDensity provides Density(1f),
                        LocalLayoutDirection provides LayoutDirection.Ltr,
                    ) {
                        Box(Modifier.size(40.dp)) { StepArtwork(StepArt.SEARCH, 40.dp) }
                    }
                }
            }
            waitForIdle()
            val map = onRoot().captureToImage().toPixelMap()
            read = { x, y -> map[x, y].toArgb() }
        }
        return read
    }

    // Inside the field (9.5 to 30.5 across, 11.5 to 17.5 down), clear of its corners and the
    // magnifier at the start; inside the first text mark under it (18.5 to 30.5, 22 to 24.5).
    private val field = 24 to 14
    private val mark = 24 to 22

    private fun ((Int, Int) -> Int).at(point: Pair<Int, Int>) = this(point.first, point.second)

    @Test
    fun atDefaultSettingsTheTilesAreTodays() {
        assertEquals(Color(0xFFE7E5DD).copy(alpha = 0.5f), howToTile(LightColors))
        assertEquals(Color(0xFF232825).copy(alpha = 0.5f), howToTile(DarkColors))
    }

    @Test
    fun underHighContrastTheTilesKeepTheirDefaultGround() {
        assertEquals(howToTile(LightColors), howToTile(HighContrastLightColors))
        assertEquals(howToTile(DarkColors), howToTile(HighContrastDarkColors))
    }

    @Test
    fun atDefaultSettingsTheSearchFieldAndItsMarksAreTodays() {
        val light = search(dark = false, highContrast = false)
        assertEquals(Color(0xFFE7E5DD).toArgb(), light.at(field), "light field")
        assertEquals(Color(0xFFE7E5DD).toArgb(), light.at(mark), "light mark")
        val dark = search(dark = true, highContrast = false)
        assertEquals(Color(0xFF232825).toArgb(), dark.at(field), "dark field")
        assertEquals(Color(0xFF232825).toArgb(), dark.at(mark), "dark mark")
    }

    @Test
    fun underHighContrastTheSearchFieldKeepsItsGroundAndItsMarksDarken() {
        for (dark in listOf(false, true)) {
            val today = search(dark, highContrast = false)
            val high = search(dark, highContrast = true)
            val hairline = if (dark) HighContrastDarkColors.hairline else HighContrastLightColors.hairline
            assertEquals(today.at(field), high.at(field), "dark $dark: the field is the ground it is at default")
            assertEquals(hairline.toArgb(), high.at(mark), "dark $dark: a mark is drawn in the darker hairline")
        }
    }
}

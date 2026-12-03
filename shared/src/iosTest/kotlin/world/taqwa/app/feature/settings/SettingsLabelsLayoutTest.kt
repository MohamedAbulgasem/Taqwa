package world.taqwa.app.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import world.taqwa.app.design.LightColors
import world.taqwa.app.design.TaqwaThemeBody
import world.taqwa.app.design.components.TaqwaPrimaryButton
import world.taqwa.app.design.components.TaqwaRow
import world.taqwa.app.design.components.TaqwaTextLink
import world.taqwa.app.domain.WidgetBackground
import world.taqwa.app.feature.prayer.inLanguage
import world.taqwa.app.i18n.EnglishPlatformFormat
import world.taqwa.app.i18n.LocalPlatformFormat
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Task 5's components at the default text size, laid out and coloured as they were before
 * accessibility round 2 gave them their words (spec §5, "semantics only"): a downloaded surah's
 * row with its number, name, size and Delete, which the spec keeps in one `Row` so that no
 * centring in two steps moves the number or the size by a pixel; an adjustment row's label, offset
 * and steppers; the shared primary button and text link; a plain row's label and value; and the two
 * widget pictures. Each box is a node's, or the box around the ink a region drew where the node no
 * longer carries its words (the number and the size clear themselves). The numbers were read from
 * the code as it was before the words were added, in the simulator harness's own window.
 */
@OptIn(ExperimentalTestApi::class)
class SettingsLabelsLayoutTest {

    @Composable
    private fun Scene(content: @Composable () -> Unit) {
        val density = LocalDensity.current
        // Not TaqwaTheme: its system-bar effect crashes the simulator test process.
        TaqwaThemeBody(dark = false) {
            CompositionLocalProvider(
                LocalDensity provides Density(density.density, 1f),
                LocalPlatformFormat provides EnglishPlatformFormat,
            ) {
                Box(Modifier.testTag(SCENE).width(360.dp).background(LightColors.surface)) { content() }
            }
        }
    }

    private fun rect(left: Float, top: Float, right: Float, bottom: Float) = DpRect(left.dp, top.dp, right.dp, bottom.dp)

    /** Compose's own tolerance for a bounds assertion: half a dp, under a pixel at any density. */
    private fun assertSame(expected: List<DpRect>, actual: List<DpRect>, scene: String) {
        val shown = actual.joinToString(",\n") { "rect(${it.left.value}f, ${it.top.value}f, ${it.right.value}f, ${it.bottom.value}f)" }
        println("PIN $scene\n$shown")
        assertEquals(expected.size, actual.size, "$scene: boxes\n$shown")
        for (i in expected.indices) {
            val e = expected[i]
            val a = actual[i]
            val same = listOf(e.left to a.left, e.top to a.top, e.right to a.right, e.bottom to a.bottom)
                .all { (x, y) -> abs(x.value - y.value) <= 0.5f }
            assertTrue(same, "$scene: box $i is at $a, not $e\n$shown")
        }
    }

    /** The scene's pixels, read once. */
    private class Pixels(val map: androidx.compose.ui.graphics.PixelMap, val px: Float)

    private fun ComposeUiTest.pixels() = Pixels(onNodeWithTag(SCENE).captureToImage().toPixelMap(), density.density)

    /** The box around every pixel inside [region] that is not the surface, and whether [colour] is among them. */
    private fun Pixels.ink(region: DpRect, colour: Color): Pair<DpRect, Boolean> {
        var left = Int.MAX_VALUE
        var top = Int.MAX_VALUE
        var right = Int.MIN_VALUE
        var bottom = Int.MIN_VALUE
        var found = false
        val x0 = (region.left.value * px).toInt().coerceAtLeast(0)
        val x1 = (region.right.value * px).toInt().coerceAtMost(map.width)
        val y0 = (region.top.value * px).toInt().coerceAtLeast(0)
        val y1 = (region.bottom.value * px).toInt().coerceAtMost(map.height)
        for (y in y0 until y1) {
            for (x in x0 until x1) {
                val c = map[x, y]
                if (c == LightColors.surface) continue
                if (c == colour) found = true
                left = minOf(left, x)
                top = minOf(top, y)
                right = maxOf(right, x + 1)
                bottom = maxOf(bottom, y + 1)
            }
        }
        if (left == Int.MAX_VALUE) return rect(0f, 0f, 0f, 0f) to false
        return rect(left / px, top / px, right / px, bottom / px) to found
    }

    @Test
    fun aDownloadedSurahsRowKeepsItsPlaceAndItsInk() = inLanguage("en") {
        runComposeUiTest {
            setContent { Scene { SurahRow(DownloadedSurah(36, "Ya-Sin", 6_100_000)) {} } }
            waitForIdle()
            val scene = onNodeWithTag(SCENE).getUnclippedBoundsInRoot()
            val name = onNode(hasText("Ya-Sin"), useUnmergedTree = true).getUnclippedBoundsInRoot()
            val delete = onNode(hasClickAction(), useUnmergedTree = true).getUnclippedBoundsInRoot()
            val pixels = pixels()
            val (number, tertiary) = pixels.ink(DpRect(scene.left, scene.top, name.left, scene.bottom), LightColors.textTertiary)
            val (size, secondary) = pixels.ink(DpRect(name.right, scene.top, delete.left, scene.bottom), LightColors.textSecondary)
            val (nameInk, primary) = pixels.ink(name, LightColors.textPrimary)
            val (deleteInk, deleteSecondary) = pixels.ink(delete, LightColors.textSecondary)
            assertSame(
                listOf(
                    rect(0.0f, 0.0f, 360.0f, 52.0f),
                    rect(56.0f, 15.0f, 232.0f, 38.0f),
                    rect(295.0f, 4.0f, 360.0f, 48.0f),
                    rect(16.0f, 21.0f, 32.0f, 33.0f),
                    rect(242.0f, 21.0f, 285.0f, 33.0f),
                    rect(56.0f, 20.0f, 107.0f, 34.0f),
                    rect(307.0f, 21.0f, 348.0f, 32.0f),
                ),
                listOf(scene, name, delete, number, size, nameInk, deleteInk),
                "downloads row",
            )
            assertTrue(tertiary && secondary && primary && deleteSecondary, "the number, size, name or Delete changed colour")
        }
    }

    @Test
    fun anAdjustmentRowKeepsItsPlaceAndItsInk() = inLanguage("en") {
        runComposeUiTest {
            setContent { Scene { AdjustmentRow(label = "Fajr", clock = "5:17", minutes = 5, applied = true, onChange = {}) } }
            waitForIdle()
            val scene = onNodeWithTag(SCENE).getUnclippedBoundsInRoot()
            val steppers = onAllNodes(hasClickAction(), useUnmergedTree = true).fetchSemanticsNodes()
                .map { node -> node.boundsInRoot.let { r -> with(density) { DpRect(r.left.toDp(), r.top.toDp(), r.right.toDp(), r.bottom.toDp()) } } }
                .sortedBy { it.left.value }
            assertEquals(2, steppers.size)
            val pixels = pixels()
            val (label, primary) = pixels.ink(DpRect(scene.left, scene.top, steppers[0].left, scene.bottom), LightColors.textPrimary)
            val (offset, accent) = pixels.ink(DpRect(steppers[0].right, scene.top, steppers[1].left, scene.bottom), LightColors.accent)
            assertSame(
                listOf(
                    rect(0.0f, 0.0f, 360.0f, 62.0f),
                    rect(194.0f, 13.0f, 230.0f, 49.0f),
                    rect(308.0f, 13.0f, 344.0f, 49.0f),
                    rect(16.0f, 15.0f, 45.0f, 49.0f),
                    rect(243.0f, 25.0f, 295.0f, 39.0f),
                ),
                listOf(scene, steppers[0], steppers[1], label, offset),
                "adjustment row",
            )
            assertTrue(primary && accent, "the label or the offset changed colour")
        }
    }

    @Test
    fun theSharedButtonsKeepTheirPlaceAndTheirInk() = inLanguage("en") {
        runComposeUiTest {
            setContent {
                Scene {
                    Column {
                        TaqwaPrimaryButton("Continue", onClick = {})
                        TaqwaTextLink("Not now", onClick = {})
                        TaqwaPrimaryButton("Waiting", onClick = {}, enabled = false)
                    }
                }
            }
            waitForIdle()
            val buttons = onAllNodes(hasClickAction(), useUnmergedTree = true).fetchSemanticsNodes()
                .map { node -> node.boundsInRoot.let { r -> with(density) { DpRect(r.left.toDp(), r.top.toDp(), r.right.toDp(), r.bottom.toDp()) } } }
                .sortedBy { it.top.value }
            assertEquals(3, buttons.size)
            val pixels = pixels()
            val (link, secondary) = pixels.ink(buttons[1], LightColors.textSecondary)
            val (pill, primary) = pixels.ink(buttons[0], LightColors.textPrimary)
            assertSame(
                listOf(
                    rect(0.0f, 0.0f, 360.0f, 52.0f),
                    rect(0.0f, 52.0f, 360.0f, 100.0f),
                    rect(0.0f, 100.0f, 360.0f, 152.0f),
                    rect(150.0f, 71.0f, 211.0f, 83.0f),
                    rect(0.0f, 0.0f, 360.0f, 52.0f),
                ),
                buttons + link + pill,
                "shared buttons",
            )
            assertTrue(secondary && primary, "the link's label or the pill changed colour")
        }
    }

    @Test
    fun aPlainRowKeepsItsPlace() = inLanguage("en") {
        runComposeUiTest {
            setContent { Scene { Column { TaqwaRow("City", value = "Tripoli") } } }
            waitForIdle()
            val scene = onNodeWithTag(SCENE).getUnclippedBoundsInRoot()
            val label = onNode(hasText("City"), useUnmergedTree = true).getUnclippedBoundsInRoot()
            val value = onNode(hasText("Tripoli"), useUnmergedTree = true).getUnclippedBoundsInRoot()
            assertSame(
                listOf(rect(0.0f, 0.0f, 360.0f, 48.0f), rect(16.0f, 12.0f, 50.0f, 35.0f), rect(304.0f, 14.0f, 344.0f, 33.0f)),
                listOf(scene, label, value),
                "plain row",
            )
        }
    }

    @Test
    fun theWidgetPicturesKeepTheirPlaceAndTheirInk() = inLanguage("en") {
        runComposeUiTest {
            setContent { Scene { WidgetPreview(WidgetBackground.FOLLOW_THEME, systemIsDark = false, content = sampleWidgetContent()) } }
            waitForIdle()
            val scene = onNodeWithTag(SCENE).getUnclippedBoundsInRoot()
            val (ink, _) = pixels().ink(scene, Color.Transparent)
            assertSame(listOf(rect(0.0f, 0.0f, 360.0f, 128.0f), rect(0.0f, 0.0f, 360.0f, 128.0f)), listOf(scene, ink), "prayer widget picture")
        }
        runComposeUiTest {
            setContent { Scene { AyahWidgetPreview(WidgetBackground.FOLLOW_THEME, systemIsDark = false) } }
            waitForIdle()
            val scene = onNodeWithTag(SCENE).getUnclippedBoundsInRoot()
            val (ink, _) = pixels().ink(scene, Color.Transparent)
            assertSame(listOf(rect(0.0f, 0.0f, 360.0f, 273.0f), rect(0.0f, 0.0f, 360.0f, 273.0f)), listOf(scene, ink), "ayah widget picture")
        }
    }
}

private const val SCENE = "scene"

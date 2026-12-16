package world.taqwa.app.feature.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import world.taqwa.app.design.TaqwaThemeBody
import world.taqwa.app.domain.WidgetBackground
import world.taqwa.app.feature.prayer.dpRect
import world.taqwa.app.feature.prayer.inLanguage
import world.taqwa.app.feature.prayer.layoutOf
import world.taqwa.app.widget.WidgetContent
import world.taqwa.app.widget.WidgetPrayerRow
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The picture of the home-screen prayer widget (onboarding, and Settings › Widgets) draws its five
 * rows as the widget does: each name, then its time, apart. The card is a picture of a widget at a
 * fixed size, so under a Latin-script interface it is drawn at the default text size whatever the
 * reader's: at a larger one its words grew inside it and the names ran into the times
 * ("Maghrib · المغرب18:32" at the iPhone's largest size, a heap of words at twice the size on
 * Android, in 1.7.0 too). In onboarding's width on a 360 dp Android phone (296 dp) the Maghrib row
 * ran into its time even at the default size; there the rows shrink together, one size for all
 * five as the real widget sets them, until each fits. In the iPhone's onboarding width (338 dp)
 * they fit at their own 9 sp.
 */
@OptIn(ExperimentalTestApi::class)
class WidgetPreviewRowsTest {

    @Test
    fun everyNameEndsBeforeItsTimeAndThePictureDoesNotGrowWithTheText() {
        for (tag in listOf("en", "fr", "tr", "id", "ms")) inLanguage(tag) {
            for (width in listOf(296.dp, 338.dp)) {
                val atDefault = mutableMapOf<String, Dp>()
                for (fontScale in listOf(1f, 1.3f, 1.5f, 2f)) runComposeUiTest {
                    lateinit var content: WidgetContent
                    setContent {
                        val density = LocalDensity.current
                        TaqwaThemeBody(dark = false) {
                            content = sampleWidgetContent()
                            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                                Box(Modifier.width(width)) {
                                    WidgetPreview(WidgetBackground.FOLLOW_THEME, systemIsDark = false, content = content)
                                }
                            }
                        }
                    }
                    waitForIdle()
                    val what = "$tag in $width at ${fontScale}x"
                    val sizes = mutableSetOf<Float>()
                    for (row in content.rows) {
                        val name = onNodeWithText(row.displayName, useUnmergedTree = true).getUnclippedBoundsInRoot()
                        val layout = layoutOf(row.displayName)
                        val drawn = with(density) { (layout.getLineRight(0) - layout.getLineLeft(0)).toDp() }
                        val drawnRight = name.left + with(density) { layout.getLineRight(0).toDp() }
                        // The time on the name's own line: "18:32" is also the countdown's clock in both cards.
                        val time = onAllNodesWithText(row.clockTime, useUnmergedTree = true).fetchSemanticsNodes()
                            .map { node -> node.boundsInRoot.let { r -> with(density) { DpRect(r.left.toDp(), r.top.toDp(), r.right.toDp(), r.bottom.toDp()) } } }
                            .single { it.left >= name.left && it.top < name.bottom && name.top < it.bottom }
                        assertTrue(drawnRight <= time.left, "$what: \"${row.displayName}\" runs to $drawnRight, into its time at ${time.left}")
                        sizes += layout.layoutInput.style.fontSize.value
                        if (fontScale == 1f) {
                            atDefault[row.displayName] = drawn
                            if (width == 338.dp) assertEquals(9.sp, layout.layoutInput.style.fontSize, "$tag: the rows' own size at 1x in 338 dp")
                        } else {
                            val expected = atDefault.getValue(row.displayName)
                            assertTrue(abs((drawn - expected).value) <= 0.5f, "$what: \"${row.displayName}\" is $drawn long, $expected at the default size")
                        }
                    }
                    assertEquals(1, sizes.size, "$what: the rows are drawn at sizes $sizes, not one")
                }
            }
        }
    }

    /**
     * At the default size the rows keep their own 9 sp wherever they fit, and shrink only where
     * they do not: the room they need is measured afresh in each drawn row's own text and style,
     * and the picture is drawn just wide enough for that and just too narrow. The rows were once
     * measured in a style the Texts do not draw with (merged into Material's bodyLarge, whose
     * 0.5 sp tracking the drawn rows do not have), so they shrank where Manrope alone fits; 338 dp
     * has room to spare, so the test above could not see it.
     */
    @Test
    fun atTheDefaultSizeTheRowsShrinkOnlyWhereTheirOwnSizeDoesNotFit() {
        for (tag in listOf("en", "fr", "tr", "id", "ms")) inLanguage(tag) {
            var slack = 0.dp
            runComposeUiTest {
                val rows = picture(338.dp)
                assertEquals(9f, rowSize(rows), "$tag: the rows' own size at 1x in 338 dp")
                val first = onNodeWithText(rows.first().displayName, useUnmergedTree = true).getUnclippedBoundsInRoot()
                val time = onAllNodesWithText(rows.first().clockTime, useUnmergedTree = true).fetchSemanticsNodes()
                    .map { dpRect(it.boundsInRoot) }
                    .single { it.left >= first.left && it.top < first.bottom && first.top < it.bottom }
                val needed = with(density) { rows.maxOf { neededPx(it) }.toDp() }
                slack = (time.right - first.left) - needed
                assertTrue(slack > 2.dp, "$tag: the rows need $needed of the list's ${time.right - first.left} in 338 dp")
            }
            runComposeUiTest {
                val rows = picture(338.dp - slack + 1.dp)
                assertEquals(9f, rowSize(rows), "$tag: the rows fit at 9 sp in ${338.dp - slack + 1.dp}, yet are drawn smaller")
            }
            runComposeUiTest {
                val rows = picture(338.dp - slack - 1.dp)
                assertTrue(rowSize(rows) < 9f, "$tag: the rows do not fit at 9 sp in ${338.dp - slack - 1.dp}, yet keep it")
            }
        }
    }

    /** The picture at the default text size in [width]; its sample rows. */
    private fun ComposeUiTest.picture(width: Dp): List<WidgetPrayerRow> {
        lateinit var content: WidgetContent
        setContent {
            TaqwaThemeBody(dark = false) {
                content = sampleWidgetContent()
                Box(Modifier.width(width)) {
                    WidgetPreview(WidgetBackground.FOLLOW_THEME, systemIsDark = false, content = content)
                }
            }
        }
        waitForIdle()
        return content.rows
    }

    /** The one size, in sp, the rows are drawn at. */
    private fun ComposeUiTest.rowSize(rows: List<WidgetPrayerRow>): Float =
        rows.map { layoutOf(it.displayName).layoutInput.style.fontSize.value }.toSet().single()

    /** The px [row]'s name, its gap and its time need on one line, measured in the drawn name's own text and style. */
    private fun ComposeUiTest.neededPx(row: WidgetPrayerRow): Float {
        val input = layoutOf(row.displayName).layoutInput
        val measurer = TextMeasurer(input.fontFamilyResolver, input.density, input.layoutDirection)
        fun width(text: AnnotatedString) = measurer.measure(text, input.style, softWrap = false, maxLines = 1).size.width
        return width(input.text) + with(input.density) { 4.dp.toPx() } + width(AnnotatedString(row.clockTime))
    }
}

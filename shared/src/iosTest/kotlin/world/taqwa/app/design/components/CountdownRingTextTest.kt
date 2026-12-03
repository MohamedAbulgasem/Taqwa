package world.taqwa.app.design.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import world.taqwa.app.design.TaqwaThemeBody
import world.taqwa.app.feature.prayer.inLanguage
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The three texts inside the Prayer tab's ring — "MAGHRIB IN", the countdown and the clock time —
 * stay inside its stroke at every text size, on a phone held upright (196 dp) and sideways. In
 * 1.7.0 the label ran into the ring at twice the text size, and Manrope is wider; a larger text
 * size now draws the three a little smaller where they would reach the stroke, never smaller than
 * the default size draws them, and the default size is drawn exactly as Manrope alone draws it
 * (Mohamed's rule that accessibility work leaves the default look alone).
 *
 * Sideways the ring takes what its half of the screen can spare. A 360 dp phone held sideways has
 * about 130 dp for it (360 dp, less the status bar, the 61 dp tab bar, the gesture bar and the 120
 * dp the city and the dates keep); 120 dp is tested, the smallest ring in which the default size's
 * texts fit at all (below about 112 dp "MAGHRIB IN" at 11 sp is wider than the ring's top, in
 * either font, so no size at or above the default can stay inside it).
 *
 * A text's bounds are its whole line box, the room it is laid out in, not only its ink: every
 * corner of each lies inside the circle the stroke's inner edge draws.
 */
@OptIn(ExperimentalTestApi::class)
class CountdownRingTextTest {

    private fun ComposeUiTest.ring(
        diameter: Dp,
        fontScale: Float,
        label: String = "Maghrib in",
        countdown: String = COUNTDOWN,
        clockTime: String = CLOCK,
    ) {
        setContent {
            val density = LocalDensity.current
            TaqwaThemeBody(dark = false) {
                CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                    Box(Modifier.width(360.dp)) {
                        CountdownRing(
                            progress = 0.4f,
                            label = label,
                            countdown = countdown,
                            clockTime = clockTime,
                            diameter = diameter,
                            modifier = Modifier.testTag(RING),
                        )
                    }
                }
            }
        }
        waitForIdle()
    }

    private fun ComposeUiTest.layoutOf(text: String): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        onNodeWithText(text, useUnmergedTree = true).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        return layouts.single()
    }

    @Test
    fun ringTextsStayInsideTheStroke() = inLanguage("en") {
        val outside = mutableListOf<String>()
        for (diameter in DIAMETERS) for (fontScale in SCALES) {
            runComposeUiTest {
                ring(diameter, fontScale)
                val ring = onNodeWithTag(RING).getUnclippedBoundsInRoot()
                val centreX = (ring.left + ring.right) / 2
                val centreY = (ring.top + ring.bottom) / 2
                val inner = diameter / 2 - diameter * (9f / 196f)
                for (text in TEXTS) {
                    val b = onNodeWithText(text, useUnmergedTree = true).getUnclippedBoundsInRoot()
                    // The corner farthest from the centre.
                    val reach = hypot(
                        maxOf(centreX - b.left, b.right - centreX).value,
                        maxOf(centreY - b.top, b.bottom - centreY).value,
                    )
                    if (reach > inner.value + 0.5f) {
                        outside += "$diameter at ${fontScale}x: \"$text\" (${b.right - b.left} x ${b.bottom - b.top}) reaches $reach dp from the centre, the stroke is at $inner"
                    }
                }
            }
        }
        assertTrue(outside.isEmpty(), outside.joinToString("\n"))
    }

    @Test
    fun atTheDefaultTextSizeTheTextsAreTheirOwnSizes() = inLanguage("en") {
        for (diameter in DIAMETERS) {
            runComposeUiTest {
                ring(diameter, fontScale = 1f)
                assertEquals(11.sp, layoutOf(LABEL).layoutInput.style.fontSize, "the label at $diameter")
                assertEquals(36.sp * (diameter / CountdownRingSize), layoutOf(COUNTDOWN).layoutInput.style.fontSize, "the countdown at $diameter")
                assertEquals(14.sp, layoutOf(CLOCK).layoutInput.style.fontSize, "the clock time (caption) at $diameter")
            }
        }
    }

    /** Larger text may draw them smaller than it asks, never smaller than the default size draws them. */
    @Test
    fun aLargerTextSizeNeverDrawsThemSmallerThanTheDefault() = inLanguage("en") {
        val small = mutableListOf<String>()
        for (diameter in DIAMETERS) for (fontScale in SCALES.filter { it > 1f }) {
            runComposeUiTest {
                ring(diameter, fontScale)
                for ((text, default) in listOf(LABEL to 11f, COUNTDOWN to 36f * (diameter / CountdownRingSize), CLOCK to 14f)) {
                    val drawn = layoutOf(text).layoutInput.style.fontSize.value * fontScale
                    if (drawn < default - 0.01f) small += "$diameter at ${fontScale}x: \"$text\" is drawn at $drawn, the default is $default"
                }
            }
        }
        assertTrue(small.isEmpty(), small.joinToString("\n"))
    }

    /**
     * Arabic, Urdu and Bengali interfaces draw the ring's texts at their own sizes at every text
     * size, as 1.7.0 did (spec rule 2: identical to the pixel). At twice the size the Arabic-Indic
     * countdown at 72 sp is wider than the stroke's inner edge; the Latin-script shrink must not
     * reach it. Each text's size at 1.3 and 2 times is the size it has at the default text size.
     */
    @Test
    fun anArabicUrduOrBengaliInterfaceKeepsTheTextsAtTheirOwnSizes() {
        val changed = mutableListOf<String>()
        for ((tag, texts) in NON_LATIN_RINGS) inLanguage(tag) {
            val (label, countdown, clock) = texts
            for (diameter in DIAMETERS) {
                val sizes = mutableMapOf<Float, List<Float>>()
                for (fontScale in SCALES) {
                    runComposeUiTest {
                        ring(diameter, fontScale, label, countdown, clock)
                        sizes[fontScale] = texts.toList().map { layoutOf(it).layoutInput.style.fontSize.value }
                    }
                }
                for (fontScale in SCALES.filter { it > 1f }) {
                    if (sizes[fontScale] != sizes[1f]) changed += "$tag $diameter at ${fontScale}x: ${sizes[fontScale]} sp, the default size draws ${sizes[1f]}"
                }
            }
        }
        assertTrue(changed.isEmpty(), changed.joinToString("\n"))
    }
}

private const val RING = "ring"
private const val LABEL = "MAGHRIB IN"
private const val COUNTDOWN = "10:23:45"
private const val CLOCK = "19:27"
private val TEXTS = listOf(LABEL, COUNTDOWN, CLOCK)
private val DIAMETERS = listOf(CountdownRingSize, 120.dp)
private val SCALES = listOf(1f, 1.3f, 2f)

/** The label, countdown and clock time each of the three interfaces shows, in its own digits. */
private val NON_LATIN_RINGS = listOf(
    "ar" to Triple("متبقٍّ على المغرب", "١٠:٢٣:٤٥", "١٩:٢٧"),
    "ur" to Triple("مغرب میں باقی", "۱۰:۲۳:۴۵", "۱۹:۲۷"),
    "bn" to Triple("মাগরিব পর্যন্ত বাকি", "১০:২৩:৪৫", "১৯:২৭"),
)

package world.taqwa.app.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import world.taqwa.app.design.LocalTaqwaDark
import world.taqwa.app.design.TaqwaText
import world.taqwa.app.design.TaqwaThemeBody
import world.taqwa.app.design.mushafFamily
import world.taqwa.app.feature.prayer.inLanguage
import world.taqwa.app.feature.recitation.BackToAyahPill
import world.taqwa.app.feature.recitation.ReciterMonogram
import world.taqwa.app.feature.tasbeeh.Counter
import world.taqwa.app.feature.tasbeeh.CounterStack
import world.taqwa.app.feature.tasbeeh.TasbeehUiState
import world.taqwa.app.i18n.LocalPlatformFormat
import world.taqwa.app.i18n.createPlatformFormat
import world.taqwa.app.nav.Tab
import world.taqwa.app.recitation.Reciter
import world.taqwa.app.resources.Res
import world.taqwa.app.resources.tab_prayer
import world.taqwa.app.resources.tab_quran
import world.taqwa.app.resources.tab_settings
import world.taqwa.app.resources.tasbeeh_hint
import world.taqwa.app.resources.tasbeeh_of
import world.taqwa.app.resources.tasbeeh_round
import world.taqwa.app.tasbeeh.TasbeehPresets
import world.taqwa.app.tasbeeh.TasbeehState
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Large text in the shared components (accessibility round 2, spec §7; plan Task 6). At the default
 * text size every changed box is its old size and every text where it was, pinned with numbers read
 * from the code before the change, in the simulator harness's own window (density 1). Above it a
 * shape grows only where today's text is cut: a ring only where one of its lines crosses the stroke,
 * measured line by line and never past the room its caller gives; a row's value takes its own line
 * from 150 %, the audit's threshold; the tab bar and the "Back to ayah" pill grow only when their
 * text no longer fits their old height; a monogram's letter grows as today until its ink would leave
 * its disc. Characterization numbers (task notes, Taqwa-work/a11y-round-2/task6): the Prayer ring's
 * texts stay inside the stroke at every size in English, French, Turkish and Indonesian, since the
 * 1.8.0 type shrinks them there, and cross it from 1.15 in Arabic and Urdu, and in Bengali from 1.3 in
 * this harness's whole dp (at 1.15 its ten-hour countdown is 0.8 dp inside, and the screen's pixel
 * run at density 2.625 shows the ring grown there); the tasbeeh's cross it from 1.5 in every language
 * (Indonesian's 0.2 dp at 1.3 is whole-pixel centring, and its ring stays 196 there).
 */
@OptIn(ExperimentalTestApi::class)
class LargeTextComponentsTest {

    private fun ComposeUiTest.scene(fontScale: Float, density: Float? = null, content: @Composable () -> Unit) {
        val format = createPlatformFormat()
        setContent {
            val window = LocalDensity.current
            TaqwaThemeBody(dark = false) {
                CompositionLocalProvider(
                    LocalPlatformFormat provides format,
                    LocalDensity provides Density(density ?: window.density, fontScale),
                ) { content() }
            }
        }
        waitForIdle()
    }

    private fun ComposeUiTest.bounds(tag: String): DpRect = onNodeWithTag(tag, useUnmergedTree = true).getUnclippedBoundsInRoot()

    /** The drawn `Text` with these words: a cleared parent may carry the same words as its own. */
    private fun drawn(text: String) = hasText(text) and SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult)

    private fun ComposeUiTest.textBounds(text: String): DpRect = onNode(drawn(text), useUnmergedTree = true).getUnclippedBoundsInRoot()

    /**
     * Whether the drawn `Text` [node] is cut: its words laid out afresh in the width it is drawn in, with
     * its own lines, overflow and wrapping, against the height it is drawn at; a text that needs more
     * lines than it may have is cut too (its ellipsis, or its last line gone). As LargeTextScreensTest
     * and PlayerBarLargeTextTest read it. Not the layout its semantics answer with: for a plain text that
     * is laid out again (foundation 1.12.1, ParagraphLayoutCache.slowCreateTextLayoutResultOrNull) and on
     * the simulator is not always the drawn one (Task 7 ruling 10's ink probe), and its isLineEllipsized
     * is always false on iOS (SkiaParagraph.skiko.kt:277).
     */
    private fun isCut(node: SemanticsNode): Boolean {
        val fresh = fresh(node)
        return fresh.didOverflowHeight || fresh.size.height > node.size.height
    }

    private fun ComposeUiTest.isCut(text: String): Boolean = isCut(onNode(drawn(text), useUnmergedTree = true).fetchSemanticsNode())

    /** The drawn `Text` [node]'s words laid out afresh in the width it is drawn in ([isCut]). */
    private fun fresh(node: SemanticsNode): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
        val input = layouts.single().layoutInput
        val measurer = TextMeasurer(input.fontFamilyResolver, input.density, input.layoutDirection)
        return measurer.measure(
            input.text,
            input.style,
            overflow = input.overflow,
            softWrap = input.softWrap,
            maxLines = input.maxLines,
            constraints = Constraints(maxWidth = node.size.width.coerceAtLeast(1)),
        )
    }

    private fun near(a: Dp, b: Float) = abs(a.value - b) <= 0.5f

    /** A line's box as [left, top, right, bottom] from the ring's centre. */
    private fun ComposeUiTest.fromCentre(ring: DpRect, text: String): List<Float> {
        val cx = (ring.left + ring.right).value / 2
        val cy = (ring.top + ring.bottom).value / 2
        val b = textBounds(text)
        return listOf(b.left.value - cx, b.top.value - cy, b.right.value - cx, b.bottom.value - cy)
    }

    private fun assertBox(expected: List<Float>, actual: List<Float>, what: String) {
        assertTrue(expected.zip(actual).all { (e, a) -> abs(e - a) <= 0.5f }, "$what is at $actual, not $expected")
    }

    private fun assertBoxes(expected: List<List<Float>>, actual: List<List<Float>>, what: String) {
        val shown = actual.joinToString(", ") { b -> "listOf(" + b.joinToString(", ") { "${it}f" } + ")" }
        assertEquals(expected.size, actual.size, "$what: listOf($shown)")
        for (i in expected.indices) assertBox(expected[i], actual[i], "$what [$i] (all: listOf($shown))")
    }

    /** Every line's own box lies inside the stroke's inner edge, half a dp of rounding allowed. */
    private fun ComposeUiTest.assertInsideTheStroke(ring: DpRect, texts: List<String>, what: String) {
        val d = (ring.right - ring.left).value
        val inner = d / 2 - d * (9f / 196f)
        for (t in texts) {
            val (l, top, r, b) = fromCentre(ring, t)
            val reach = hypot(maxOf(abs(l), abs(r)), maxOf(abs(top), abs(b)))
            assertTrue(reach <= inner + 0.5f, "$what: \"$t\" reaches $reach dp from the centre of a $d dp ring, whose stroke is at $inner")
        }
    }

    // --- The Prayer ring --------------------------------------------------------------------------

    private class RingTexts(val tag: String, val label: String, val shown: String, val countdown: String, val clock: String)

    private val english = RingTexts("en", "Maghrib in", "MAGHRIB IN", "10:00:00", "12:58 PM")
    private val arabic = RingTexts("ar", "متبقٍّ على العشاء", "متبقٍّ على العشاء", "١٠:٠٠:٠٠", "١٢:٥٨ م")
    private val urdu = RingTexts("ur", "عشاء میں باقی", "عشاء میں باقی", "۱۰:۰۰:۰۰", "۱۲:۵۸ PM")
    private val bengali = RingTexts("bn", "মাগরিব পর্যন্ত বাকি", "মাগরিব পর্যন্ত বাকি", "১০:০০:০০", "১২:৫৮ PM")

    private fun ComposeUiTest.prayerRing(t: RingTexts, fontScale: Float, diameter: Dp = CountdownRingSize, room: Dp = diameter) {
        scene(fontScale) {
            Box(Modifier.width(400.dp)) {
                CountdownRing(0.4f, t.label, t.countdown, t.clock, Modifier.testTag(RING), diameter = diameter, room = room)
            }
        }
    }

    @Test
    fun theCountdownRingIsItsOwnSizeAtTheDefault() {
        for ((t, lines) in listOf(english to PRAYER_EN_AT_1, arabic to PRAYER_AR_AT_1)) inLanguage(t.tag) {
            runComposeUiTest {
                // The upright Prayer screen's call: its page scrolls, so the room is the row's width.
                prayerRing(t, 1f, room = Dp.Infinity)
                val ring = bounds(RING)
                assertTrue(near(ring.right - ring.left, 196f) && near(ring.bottom - ring.top, 196f), "${t.tag}: the ring is $ring")
                for ((text, box) in listOf(t.shown, t.countdown, t.clock).zip(lines)) assertBox(box, fromCentre(ring, text), "${t.tag} \"$text\"")
            }
        }
    }

    @Test
    fun theCountdownRingKeepsItsSizeWhereItsTextFits() {
        // English at 1.15, 1.3 and twice the size (the 1.8.0 type shrinks its texts to fit), and
        // Bengali at 1.15: each line where today's code puts it, in a 196 dp ring.
        val cases = listOf(
            Triple(english, 1.15f, PRAYER_EN_AT_1_15),
            Triple(english, 1.3f, PRAYER_EN_AT_1_3),
            Triple(english, 2f, PRAYER_EN_AT_2),
            Triple(bengali, 1.15f, PRAYER_BN_AT_1_15),
        )
        for ((t, scale, lines) in cases) inLanguage(t.tag) {
            runComposeUiTest {
                prayerRing(t, scale, room = Dp.Infinity)
                val ring = bounds(RING)
                assertTrue(near(ring.right - ring.left, 196f), "${t.tag} at $scale: the ring is ${ring.right - ring.left} wide")
                for ((text, box) in listOf(t.shown, t.countdown, t.clock).zip(lines)) assertBox(box, fromCentre(ring, text), "${t.tag} at $scale \"$text\"")
            }
        }
    }

    @Test
    fun theCountdownRingHoldsItsTextAtTwiceTheSize() {
        for (t in listOf(arabic, urdu, bengali)) inLanguage(t.tag) {
            for (scale in listOf(1.3f, 2f)) runComposeUiTest {
                prayerRing(t, scale, room = Dp.Infinity)
                val ring = bounds(RING)
                assertTrue(ring.right - ring.left > 196.dp, "${t.tag} at $scale: the ring stayed ${ring.right - ring.left}")
                assertTrue(ring.right - ring.left <= 400.dp, "${t.tag} at $scale: the ring passed its 400 dp row")
                assertInsideTheStroke(ring, listOf(t.shown, t.countdown, t.clock), "${t.tag} at $scale")
                assertEquals(1, fresh(onNode(drawn(t.countdown), useUnmergedTree = true).fetchSemanticsNode()).lineCount, "${t.tag} at $scale: the countdown wrapped")
                for (text in listOf(t.shown, t.countdown, t.clock)) {
                    assertFalse(isCut(text), "${t.tag} at $scale: \"$text\" is cut")
                }
            }
        }
    }

    @Test
    fun aRingSizedForItsRoomDoesNotGrow() = inLanguage("ar") {
        // Sideways Prayer: its ring is already shrunk for the pane's height, and its room is that diameter.
        runComposeUiTest {
            prayerRing(arabic, 2f, diameter = 150.dp)
            val ring = bounds(RING)
            assertTrue(near(ring.right - ring.left, 150f) && near(ring.bottom - ring.top, 150f), "the sideways ring is $ring")
        }
    }

    // --- A ring its room caps ---------------------------------------------------------------------

    /** The tasbeeh ring's three lines in its own sizes, each tagged, for [RingBox] and the old box alike. */
    private val ringLines: @Composable () -> Unit = {
        Text("ROUND 10", style = TaqwaText.sectionLabel, modifier = Modifier.testTag("line-0"))
        Text("100", style = TaqwaText.countdown.copy(fontSize = 56.sp), modifier = Modifier.testTag("line-1"))
        Text("of 100", style = TaqwaText.caption.copy(fontSize = 13.sp), modifier = Modifier.testTag("line-2"))
    }

    private fun ComposeUiTest.lineBoxes(): List<List<Float>> = (0..2).map { box(bounds("line-$it")) }

    /**
     * Where the room caps a ring below what its lines need (the tasbeeh on a short surface from about
     * 1.95 times on Android: the count "100" wraps at 196 dp), the lines are laid out as the old box's
     * column laid them out: each in the height the lines above it leave inside the ring, so what does not
     * fit is clipped by its own text inside the ring, as today, and nothing runs on below it (spec §7: a
     * ring whose room is its base still reaches the stroke "as it does today"). Where the lines fit, the
     * same: both are the old box to the pixel.
     */
    @Test
    fun aRingItsRoomCapsHoldsItsLinesAsTheOldBoxDid() = inLanguage("en") {
        for ((scale, room) in listOf(2f to 196f, 2f to 230f, 1.3f to 196f, 1.15f to 196f)) {
            var old: List<List<Float>> = emptyList()
            runComposeUiTest {
                scene(scale) {
                    Box(Modifier.size(room.dp).testTag(RING), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) { ringLines() }
                    }
                }
                old = lineBoxes()
            }
            runComposeUiTest {
                scene(scale) {
                    // The room is the height the caller gives it, as CounterStack gives the tasbeeh's.
                    Box(Modifier.size(400.dp, room.dp)) {
                        RingBox(base = CountdownRingSize, room = Dp.Infinity, modifier = Modifier.testTag(RING), ring = {}, lines = ringLines)
                    }
                }
                val ring = bounds(RING)
                assertTrue(near(ring.right - ring.left, room) && near(ring.bottom - ring.top, room), "at $scale in $room dp the ring is $ring")
                assertBoxes(old, lineBoxes(), "at $scale in $room dp the lines")
            }
        }
        // A slot below the base (the tasbeeh sideways at large text on a short pane, where the stack
        // runs out before the ring): the old box, coerced to the slot, measured its column in the slot's
        // height, so its lines stayed in the slot. So do RingBox's, each where the old box put it.
        for (scale in listOf(2f, 1.3f)) {
            val slot = 150f
            var old: List<List<Float>> = emptyList()
            runComposeUiTest {
                scene(scale) {
                    Box(Modifier.size(400.dp, slot.dp)) {
                        Box(Modifier.size(CountdownRingSize), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) { ringLines() }
                        }
                    }
                }
                old = lineBoxes()
            }
            runComposeUiTest {
                scene(scale) {
                    Box(Modifier.size(400.dp, slot.dp)) {
                        RingBox(base = CountdownRingSize, room = Dp.Infinity, modifier = Modifier.testTag(RING), ring = {}, lines = ringLines)
                    }
                }
                val lines = lineBoxes()
                assertBoxes(old, lines, "at $scale in a $slot dp slot the lines")
                for ((i, line) in lines.withIndex()) {
                    assertTrue(line[1] >= -0.5f && line[3] <= slot + 0.5f, "at $scale line $i runs past the $slot dp slot: $line")
                }
            }
        }
    }

    // --- The tasbeeh's ring -----------------------------------------------------------------------

    private val round10 = TasbeehUiState(state = TasbeehState(TasbeehPresets.DEFAULT_ID, 100, 10))

    private fun ComposeUiTest.tasbeehTexts(round: Int, count: Int): List<String> {
        val format = createPlatformFormat()
        return runBlocking {
            listOf(
                getString(Res.string.tasbeeh_round, format.localizedDigits(round)),
                format.localizedDigits(count),
                getString(Res.string.tasbeeh_of, format.localizedDigits(100)),
            )
        }
    }

    @Test
    fun theTasbeehRingIsItsOwnSizeAtTheDefault() = inLanguage("en") {
        runComposeUiTest {
            scene(1f) { Box(Modifier.testTag(RING)) { Counter(round10, 1f, 1f) } }
            val ring = bounds(RING)
            assertTrue(near(ring.right - ring.left, 196f) && near(ring.bottom - ring.top, 196f), "the ring is $ring")
            for ((text, box) in tasbeehTexts(10, 100).zip(TASBEEH_EN_AT_1)) assertBox(box, fromCentre(ring, text), "\"$text\"")
        }
    }

    @Test
    fun theTasbeehRingKeepsItsSizeWhereItsTextFits() = inLanguage("en") {
        for ((scale, lines) in listOf(1.15f to TASBEEH_EN_AT_1_15, 1.3f to TASBEEH_EN_AT_1_3)) runComposeUiTest {
            scene(scale) { Box(Modifier.size(400.dp, 800.dp)) { Box(Modifier.testTag(RING)) { Counter(round10, 1f, 1f) } } }
            val ring = bounds(RING)
            assertTrue(near(ring.right - ring.left, 196f), "at $scale the ring is ${ring.right - ring.left} wide")
            for ((text, box) in tasbeehTexts(10, 100).zip(lines)) assertBox(box, fromCentre(ring, text), "at $scale \"$text\"")
        }
    }

    @Test
    fun theTasbeehRingGrowsOnlyIntoTheHeightItsStackLeaves() = inLanguage("en") {
        val start = TasbeehUiState()
        val hint = runBlocking { getString(Res.string.tasbeeh_hint) }
        for (state in listOf(start, round10)) {
            val dhikr = state.preset.parts[state.currentPart].dhikr.arabic
            // A tall surface: the ring grows to hold its lines, and the dhikr and the hint stay on it.
            runComposeUiTest {
                scene(2f) {
                    Box(Modifier.size(400.dp, 800.dp).background(Color.White).testTag(SURFACE)) {
                        CounterStack(state, state.progress, 1f, CountdownRingSize, Modifier.fillMaxSize())
                    }
                }
                val surface = bounds(SURFACE)
                val ring = ringOf(state)
                assertTrue(ring.right - ring.left > 196.dp, "round ${state.state.round}: the ring stayed ${ring.right - ring.left}")
                assertInsideTheStroke(ring, tasbeehTexts(state.state.round, state.count), "round ${state.state.round}")
                assertTrue(textBounds(dhikr).top >= surface.top - 0.5.dp, "round ${state.state.round}: the dhikr starts above the surface")
                if (state === start) assertTrue(textBounds(hint).bottom <= surface.bottom + 0.5.dp, "the hint ends below the surface")
            }
            // A short one, where the other blocks leave the ring less than its base: it stays its base.
            runComposeUiTest {
                scene(2f) {
                    Box(Modifier.size(400.dp, 400.dp).background(Color.White).testTag(SURFACE)) {
                        CounterStack(state, state.progress, 1f, CountdownRingSize, Modifier.fillMaxSize())
                    }
                }
                // Every line is laid out in the base ring's width, as the old ring laid it out (a grown
                // ring would have let the round 10 count stay on one line, 220 dp wide)...
                // Nor does any line run on below the ring and off the surface: a ring its room caps
                // holds its lines as the old column did, each in what the lines above it leave.
                val surface = bounds(SURFACE)
                for (text in tasbeehTexts(state.state.round, state.count)) {
                    val b = textBounds(text)
                    assertTrue(b.right - b.left <= 196.5.dp, "round ${state.state.round}: \"$text\" is laid out ${b.right - b.left} wide")
                    assertTrue(b.bottom <= surface.bottom + 0.5.dp, "round ${state.state.round}: \"$text\" ends at ${b.bottom}, below the surface's ${surface.bottom}")
                }
                // ...and the drawn ring is its base (read where the stack's other blocks leave its
                // rows clear: at the start the count is a narrow 0).
                if (state === start) {
                    val ring = ringOf(state)
                    assertTrue(abs((ring.right - ring.left).value - 196f) <= 2f, "the short surface's ring is ${ring.right - ring.left}")
                }
            }
        }
    }

    /**
     * The ring's bounds: the square its round label, count and target are centred in. The ring's own
     * node has no semantics, so its size is the drawn ring's, read from the pixels: on the row through
     * the centre, the first pixel in from the surface's end edge that is not the surface's white.
     */
    private fun ComposeUiTest.ringOf(state: TasbeehUiState): DpRect {
        val texts = tasbeehTexts(state.state.round, state.count)
        val count = textBounds(texts[1])
        val cx = ((count.left + count.right) / 2).value
        val cy = ((textBounds(texts[0]).top + textBounds(texts[2]).bottom) / 2).value
        val map = onRoot().captureToImage().toPixelMap()
        val end = minOf(map.width, bounds(SURFACE).right.value.toInt()) - 1
        fun dist(a: Color, b: Color) = abs(a.red - b.red) + abs(a.green - b.green) + abs(a.blue - b.blue)
        // The widest chord within 40 dp of the lines' centre is the ring's diameter, wherever its
        // centre row is (the lines are centred on it only when they fit).
        var r = 0f
        for (row in (cy.toInt() - 40)..(cy.toInt() + 40)) {
            if (row !in 0 until map.height) continue
            val white = map[end, row]
            var x = end
            while (x > cx && dist(map[x, row], white) < 0.02f) x--
            r = maxOf(r, x + 1 - cx)
        }
        return DpRect((cx - r).dp, (cy - r).dp, (cx + r).dp, (cy + r).dp)
    }

    // --- The tab bar ------------------------------------------------------------------------------

    @Test
    fun theTabBarIsSixtyDpAtTheDefault() = inLanguage("en") {
        for (scale in listOf(1f, 1.15f, 1.3f)) runComposeUiTest {
            scene(scale) { Box(Modifier.width(400.dp)) { TaqwaTabBar(Tab.PRAYER, {}, Modifier.testTag(BAR)) } }
            val bar = bounds(BAR)
            assertTrue(near(bar.bottom - bar.top, 61f), "at $scale the bar is ${bar.bottom - bar.top} tall")
        }
    }

    @Test
    fun theTabBarGrowsToItsLabelsWhenTheyWrap() {
        for (tag in listOf("en", "fr", "id")) inLanguage(tag) {
            runComposeUiTest {
                scene(2f) { Box(Modifier.width(240.dp)) { TaqwaTabBar(Tab.PRAYER, {}, Modifier.testTag(BAR)) } }
                val bar = bounds(BAR)
                assertTrue(bar.bottom - bar.top > 61.dp, "$tag: the bar stayed ${bar.bottom - bar.top}")
                val labels = runBlocking { listOf(Res.string.tab_prayer, Res.string.tab_quran, Res.string.tab_settings).map { getString(it) } }
                for (label in labels) {
                    assertFalse(isCut(label), "$tag: \"$label\" is cut")
                    assertTrue(textBounds(label).bottom <= bar.bottom + 0.5.dp, "$tag: \"$label\" runs past the bar")
                }
            }
        }
    }

    // --- A row's value ----------------------------------------------------------------------------

    private val methodLabel = "Calculation method"
    private val methodValue = "Muslim World League, Fajr 18° and Isha 17°"

    // A cut value is read afresh ([isCut]): a value ellipsized on its one line needs more lines than it
    // may have.
    private fun ComposeUiTest.row(scale: Float, label: String = methodLabel, value: String = methodValue) {
        scene(scale) {
            Box(Modifier.width(320.dp)) {
                Box(Modifier.testTag(ROW)) { TaqwaRow(label, value = value, onClick = {}) }
            }
        }
    }

    @Test
    fun aRowsValueStaysOnTheLabelsLineAtTheDefault() = inLanguage("en") {
        runComposeUiTest {
            row(1f)
            val label = textBounds(methodLabel)
            val value = textBounds(methodValue)
            val centre = (value.top + value.bottom) / 2
            assertTrue(centre >= label.top && centre <= label.bottom, "the value ($value) is off the label's line ($label)")
            assertTrue(isCut(methodValue), "the value cut by design is no longer cut")
            assertBoxes(ROW_AT_1, listOf(bounds(ROW), label, value).map(::box), "the row, its label and its value at 1")
        }
    }

    @Test
    fun aRowsValueCutByDesignIsTodaysBelowTheAuditsThreshold() = inLanguage("en") {
        for ((scale, pinned) in listOf(1.15f to ROW_AT_1_15, 1.3f to ROW_AT_1_3)) runComposeUiTest {
            row(scale)
            val label = textBounds(methodLabel)
            val value = textBounds(methodValue)
            val centre = (value.top + value.bottom) / 2
            assertTrue(centre >= label.top && centre <= label.bottom, "at $scale the value ($value) is off the label's line ($label)")
            assertTrue(isCut(methodValue), "at $scale the value cut by design is no longer cut")
            assertBoxes(pinned, listOf(bounds(ROW), label, value).map(::box), "the row, its label and its value at $scale")
        }
        runComposeUiTest {
            row(1.3f, label = "City", value = "Tripoli")
            val label = textBounds("City")
            val value = textBounds("Tripoli")
            val centre = (value.top + value.bottom) / 2
            assertTrue(centre >= label.top && centre <= label.bottom, "a value that fits left the label's line")
            assertFalse(isCut("Tripoli"), "a value that fits is cut")
            assertBoxes(CITY_AT_1_3, listOf(bounds(ROW), label, value).map(::box), "the City row at 1.3")
        }
    }

    @Test
    fun aRowsValueTakesItsOwnLineFromTheAuditsThreshold() = inLanguage("en") {
        for (scale in listOf(1.5f, 2f)) runComposeUiTest {
            row(scale)
            val label = textBounds(methodLabel)
            val value = textBounds(methodValue)
            assertTrue(value.top >= label.bottom - 0.5.dp, "at $scale the value ($value) is not under the label ($label)")
            assertTrue(abs((value.left - label.left).value) <= 0.5f, "at $scale the value does not start where the label does")
            assertFalse(isCut(methodValue), "at $scale the value is still cut")
            assertTrue(value.bottom <= bounds(ROW).bottom, "at $scale the value runs past the row")
        }
    }

    /**
     * From 150 % too, a value that fits beside its label stays there when only the label wraps: the old
     * measuring gives the label what the value leaves, at least 60 % of the row, and the value its whole
     * width, so nothing is cut (spec §7: only "a value that would be cut on the label's line" goes under
     * it). The row is the old measuring's: the label at the row's start, wrapped in what the value
     * leaves it, and the value whole on one line at the row's end, both centred on the row's height.
     */
    @Test
    fun aRowsValueThatFitsBesideAWrappedLabelStaysBesideIt() = inLanguage("en") {
        val long = "Remind me before the voluntary prayers of the night"
        val short = "15 min"
        for (scale in listOf(1f, 1.3f, 1.5f, 2f)) runComposeUiTest {
            row(scale, label = long, value = short)
            val row = bounds(ROW)
            val label = textBounds(long)
            val value = textBounds(short)
            val what = "at $scale"
            assertTrue(abs((label.left - row.left).value - 16f) <= 0.5f, "$what the label starts at ${label.left}")
            assertTrue(abs((row.right - value.right).value - 16f) <= 0.5f, "$what the value ($value) is not at the row's end ($row)")
            assertTrue(value.left >= label.right + 12.dp - 0.5.dp, "$what the value ($value) is not beside the label ($label)")
            val rowCentre = ((row.top + row.bottom) / 2).value
            assertTrue(abs(((value.top + value.bottom) / 2).value - rowCentre) <= 0.5f, "$what the value ($value) is off the row's centre $rowCentre")
            assertTrue(abs(((label.top + label.bottom) / 2).value - rowCentre) <= 0.5f, "$what the label ($label) is off the row's centre $rowCentre")
            assertFalse(isCut(short), "$what the value is cut")
            assertFalse(isCut(long), "$what the label is cut")
            assertEquals(1, fresh(onNode(drawn(short), useUnmergedTree = true).fetchSemanticsNode()).lineCount, "$what the value wrapped")
        }
    }

    // --- The "Back to ayah" pill --------------------------------------------------------------------

    @Test
    fun theBackToAyahPillIsThirtyTwoDpAtTheDefaultAndGrowsAtTwice() = inLanguage("en") {
        for (scale in listOf(1f, 1.15f, 1.3f)) runComposeUiTest {
            scene(scale) { Box(Modifier.width(360.dp)) { BackToAyahPill(153, {}, Modifier.testTag(PILL)) } }
            assertBoxes(PILL_AT[scale].orEmpty(), listOf(box(bounds(PILL))), "the pill at $scale")
        }
        runComposeUiTest {
            scene(2f) { Box(Modifier.width(360.dp)) { BackToAyahPill(153, {}, Modifier.testTag(PILL)) } }
            val pill = bounds(PILL)
            assertTrue(pill.bottom - pill.top > 32.dp, "the pill stayed ${pill.bottom - pill.top}")
            val text = onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
            assertFalse(isCut(text.fetchSemanticsNode()), "the pill's words are cut")
        }
    }

    // --- The monogram's letter ------------------------------------------------------------------------

    private val reciters = listOf(
        "مشاري راشد العفاسي" to "AMBER", "عبد الباسط عبد الصمد" to "MOSS", "سعود الشريم" to "ROSE", "أبو بكر الشاطري" to "TEAL",
    ).map { (ar, hue) -> Reciter(id = ar, nameEn = "x", nameAr = ar, style = "murattal", kbps = 64, gapMs = 0, hue = hue, release = "r", totalBytes = 1L) }

    /** The letter's ink on its disc, at density 3 so a 32 dp disc is 96 pixels. */
    private class Ink(val outside: Int, val top: Int, val bottom: Int, val centreY: Float, val discPx: Int)

    private fun ComposeUiTest.ink(reciter: Reciter, disc: Int, fontScale: Float): Ink {
        val pad = 8
        scene(fontScale, density = 3f) {
            Box(Modifier.testTag(MONOGRAM).background(Color.White).padding(pad.dp)) { ReciterMonogram(reciter, disc.dp) }
        }
        val map = onNodeWithTag(MONOGRAM).captureToImage().toPixelMap()
        val discPx = disc * 3
        val c = pad * 3 + discPx / 2f
        val glyph = Color(reciter.hueColors.glyph(false))
        val discColour = Color(reciter.hueColors.disc(false))
        fun dist(a: Color, b: Color) = abs(a.red - b.red) + abs(a.green - b.green) + abs(a.blue - b.blue)
        var outside = 0
        var top = Int.MAX_VALUE
        var bottom = -1
        var sumY = 0f
        var n = 0
        for (y in 0 until map.height) for (x in 0 until map.width) {
            val p = map[x, y]
            val r = hypot(x + 0.5f - c, y + 0.5f - c)
            if (r > discPx / 2f + 1.5f) {
                if (dist(p, Color.White) > 0.1f) outside++
            } else if (r < discPx / 2f - 1.5f && dist(p, glyph) < dist(p, discColour)) {
                top = minOf(top, y); bottom = maxOf(bottom, y); sumY += y; n++
            }
        }
        return Ink(outside, top, bottom, if (n == 0) Float.NaN else sumY / n - pad * 3, discPx)
    }

    @Test
    fun aMonogramsLetterStaysWholeInsideItsDiscAtEveryTextSize() {
        val failures = mutableListOf<String>()
        for (reciter in reciters) for (disc in listOf(32, 40, 44)) {
            var atDefault: Ink? = null
            runComposeUiTest { atDefault = ink(reciter, disc, 1f) }
            val base = atDefault!!
            if (base.outside > 0) failures += "${reciter.monogram} on $disc dp: ink outside the disc at the default size"
            for (scale in listOf(1.15f, 1.3f, 1.4f, 1.5f, 1.6f, 1.8f, 2f)) {
                var at: Ink? = null
                runComposeUiTest { at = ink(reciter, disc, scale) }
                val ink = at!!
                val share = drawnLetterSize((disc * 0.5f).dp, (disc * 0.5f * scale).dp, (disc * MONOGRAM_LETTER_CAP).dp).value / disc
                val tall = (base.bottom - base.top + 1) * (share / 0.5f)
                when {
                    ink.outside > 0 -> failures += "${reciter.monogram} on $disc dp at $scale: ${ink.outside} pixels of ink outside the disc"
                    abs(ink.centreY - base.centreY) > 0.1f * ink.discPx ->
                        failures += "${reciter.monogram} on $disc dp at $scale: the letter moved from ${base.centreY} to ${ink.centreY} of ${ink.discPx} px"
                    ink.bottom - ink.top + 1 < 0.9f * tall ->
                        failures += "${reciter.monogram} on $disc dp at $scale: the letter is ${ink.bottom - ink.top + 1} px tall, cut from about $tall"
                }
            }
        }
        assertTrue(failures.isEmpty(), failures.joinToString("\n"))
    }

    /**
     * ReciterMonogram as it was before round 2 (27fa31358, the Task 6 base): the letter at half the disc
     * in sp on the line it inherits, lifted by nine hundredths of the disc. The pin below draws it beside
     * today's and compares every pixel.
     */
    @Composable
    private fun MonogramBeforeRoundTwo(reciter: Reciter, size: Dp) {
        val dark = LocalTaqwaDark.current
        val hue = reciter.hueColors
        Box(Modifier.size(size).background(Color(hue.disc(dark)), CircleShape), contentAlignment = Alignment.Center) {
            Text(
                reciter.monogram,
                fontFamily = mushafFamily(),
                fontSize = (size.value * 0.50f).sp,
                color = Color(hue.glyph(dark)),
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier.offset(y = -(size.value * 0.09f).dp).clearAndSetSemantics {},
            )
        }
    }

    /**
     * At the default text size every monogram is the one before round 2, pixel for pixel: each initial
     * the reciters have on each disc the app draws (32, 40 and 44 dp, and the picker's 56), in all ten
     * interfaces, at density 3, under the theme's own 24 sp line. So neither the letter's size rule nor
     * the line-height gate can move the 100 % letter unseen.
     */
    @Test
    fun aMonogramIsTheOneBeforeRoundTwoAtTheDefaultTextSize() {
        val failures = mutableListOf<String>()
        for (tag in listOf("en", "ar", "ur", "bn", "fr", "tr", "id", "fa", "ms", "hi")) inLanguage(tag) {
            for (reciter in reciters) for (disc in listOf(32, 40, 44, 56)) {
                val drawn = mutableListOf<IntArray>()
                for (before in listOf(true, false)) runComposeUiTest {
                    scene(1f, density = 3f) {
                        Box(Modifier.testTag(MONOGRAM).background(Color.White).padding(8.dp)) {
                            if (before) MonogramBeforeRoundTwo(reciter, disc.dp) else ReciterMonogram(reciter, disc.dp)
                        }
                    }
                    val map = onNodeWithTag(MONOGRAM).captureToImage().toPixelMap()
                    drawn += IntArray(map.width * map.height + 2) { i ->
                        when (i) {
                            0 -> map.width
                            1 -> map.height
                            else -> map[(i - 2) % map.width, (i - 2) / map.width].hashCode()
                        }
                    }
                }
                val (before, now) = drawn
                if (!before.contentEquals(now)) {
                    val differ = before.indices.count { before[it] != now.getOrNull(it) }
                    failures += "$tag ${reciter.monogram} on $disc dp: $differ of ${before.size - 2} pixels differ from before round 2"
                }
            }
        }
        assertTrue(failures.isEmpty(), failures.joinToString("\n"))
    }

    private companion object {
        const val RING = "ring"
        const val SURFACE = "surface"
        const val BAR = "bar"
        const val ROW = "row"
        const val PILL = "pill"
        const val MONOGRAM = "monogram"

        fun box(r: DpRect) = listOf(r.left.value, r.top.value, r.right.value, r.bottom.value)

        // Read on the code before the change (task notes, characterize-before.txt): each line's box
        // as [left, top, right, bottom] from the ring's centre, in dp.
        val PRAYER_EN_AT_1 = listOf(listOf(-39f, -41f, 41f, -26f), listOf(-74f, -26f, 75f, 23f), listOf(-28f, 23f, 29f, 42f))
        val PRAYER_AR_AT_1 = listOf(listOf(-39f, -38f, 40f, -24f), listOf(-76f, -24f, 76f, 21f), listOf(-21f, 21f, 21f, 38f))
        val PRAYER_EN_AT_1_15 = listOf(listOf(-44f, -46f, 45f, -29f), listOf(-82f, -29f, 83f, 25f), listOf(-31f, 25f, 32f, 46f))
        val PRAYER_EN_AT_1_3 = listOf(listOf(-44f, -46f, 44f, -29f), listOf(-82f, -29f, 82f, 25f), listOf(-31f, 25f, 32f, 46f))
        val PRAYER_EN_AT_2 = listOf(listOf(-43f, -45f, 44f, -29f), listOf(-81f, -29f, 82f, 25f), listOf(-31f, 25f, 32f, 46f))
        val PRAYER_BN_AT_1_15 = listOf(listOf(-54f, -54f, 55f, -35f), listOf(-81f, -35f, 81f, 29f), listOf(-37f, 29f, 37f, 54f))
        val TASBEEH_EN_AT_1 = listOf(listOf(-33f, -54f, 34f, -39f), listOf(-50f, -39f, 51f, 37f), listOf(-17f, 37f, 19f, 55f))
        val TASBEEH_EN_AT_1_15 = listOf(listOf(-38f, -62f, 39f, -45f), listOf(-58f, -45f, 58f, 43f), listOf(-21f, 43f, 21f, 63f))
        val TASBEEH_EN_AT_1_3 = listOf(listOf(-43f, -71f, 44f, -51f), listOf(-66f, -51f, 66f, 48f), listOf(-23f, 48f, 24f, 71f))

        // Read on the code before the change (task notes, pins-before.txt): the row, its label and its
        // value, and the pill, as [left, top, right, bottom] in dp.
        val ROW_AT_1 = listOf(listOf(0f, 0f, 320f, 48f), listOf(16f, 12f, 177f, 35f), listOf(189f, 14f, 304f, 33f))
        val ROW_AT_1_15 = listOf(listOf(0f, 0f, 320f, 78f), listOf(16f, 12f, 189f, 66f), listOf(201f, 28f, 304f, 50f))
        val ROW_AT_1_3 = listOf(listOf(0f, 0f, 320f, 84f), listOf(16f, 12f, 189f, 72f), listOf(201f, 29f, 304f, 54f))
        val CITY_AT_1_3 = listOf(listOf(0f, 0f, 320f, 54f), listOf(16f, 12f, 60f, 42f), listOf(253f, 14f, 304f, 39f))
        val PILL_AT = mapOf(
            1f to listOf(listOf(0f, 0f, 124f, 32f)),
            1.15f to listOf(listOf(0f, 0f, 138f, 32f)),
            1.3f to listOf(listOf(0f, 0f, 153f, 32f)),
        )
    }
}

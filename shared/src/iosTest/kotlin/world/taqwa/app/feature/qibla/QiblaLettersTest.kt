package world.taqwa.app.feature.qibla

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import world.taqwa.app.design.manropeFamily
import world.taqwa.app.feature.prayer.inLanguage
import world.taqwa.app.resources.Res
import world.taqwa.app.resources.qibla_cardinal_east
import world.taqwa.app.resources.qibla_cardinal_north
import world.taqwa.app.resources.qibla_cardinal_south
import world.taqwa.app.resources.qibla_cardinal_west
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The compass letters and the mini dial's N (accessibility round 2, spec §2 and §7, "Letters inside
 * drawings", audit vm-graphic-text). Each is drawn in sp inside a drawing sized in dp, so at large
 * text it ran onto the tick ring. Now each is today's size at the default text size and grows exactly
 * as today while its ink stays inside the ring; the four letters a dial draws stop together where the
 * ink of the one that reaches farthest would touch it, and never go below today's 100 % size, so a
 * dial too small for even that keeps today's letters.
 *
 * Ink is read on the pixels, not a box: each language's letters drawn alone, black on white, into an
 * image at density 3 as the drawing places them ([drawCardinal], [drawNorth]); a pixel more than a
 * quarter covered whose centre lies within half a pixel of the ring's inner edge touches it.
 */
@OptIn(ExperimentalTestApi::class)
class QiblaLettersTest {

    /** The four cardinals of each language, N E S W, as the seven folders write them. */
    private val cardinals = mapOf(
        "en" to listOf("N", "E", "S", "W"),
        "ar" to listOf("ش", "ق", "ج", "غ"),
        "bn" to listOf("উ", "পূ", "দ", "প"),
        "fr" to listOf("N", "E", "S", "O"),
        "id" to listOf("U", "T", "S", "B"),
        "tr" to listOf("K", "D", "G", "B"),
        "ur" to listOf("ش", "مش", "ج", "مغ"),
    )

    /** The default, then every 5 % to twice the size. */
    private val scales = (0..20).map { 1f + it * 0.05f }

    /** The full dial, a 320 dp phone's (288), and the dials of shorter, sideways screens. */
    private val dials = listOf(312f, 288f, 264f, 240f, 180f, 150f, 120f)

    /** The mini dial's one size, the Prayer card's. */
    private val minis = listOf(52f)

    @Test
    fun theLettersHereAreTheResourcesOwn() {
        for ((tag, four) in cardinals) inLanguage(tag) {
            val read = runBlocking {
                listOf(Res.string.qibla_cardinal_north, Res.string.qibla_cardinal_east, Res.string.qibla_cardinal_south, Res.string.qibla_cardinal_west)
                    .map { getString(it) }
            }
            assertEquals(four, read, tag)
        }
    }

    /** What [read] answers for each of [keys] in one composition under [fontScale], at density 3. */
    private fun <K> sizesAt(fontScale: Float, keys: List<K>, read: @Composable (K) -> TextUnit): Map<K, TextUnit> {
        val sizes = mutableMapOf<K, TextUnit>()
        runComposeUiTest {
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(3f, fontScale)) {
                    keys.forEach { sizes[it] = read(it) }
                }
            }
            waitForIdle()
        }
        return sizes
    }

    /** A dial's size and a language's letters. */
    private val dialCases = dials.flatMap { d -> cardinals.keys.map { d to it } }

    /** The compass letters' size on each dial in each language at [fontScale]. */
    private fun dialSizes(fontScale: Float) = sizesAt(fontScale, dialCases) { (d, tag) -> dialLetterSize(d.dp, cardinals.getValue(tag)) }

    private val miniCases = minis.flatMap { d -> cardinals.keys.map { d to it } }

    /** The north mark's size on each mini dial in each language at [fontScale]. */
    private fun miniSizes(fontScale: Float) = sizesAt(fontScale, miniCases) { (d, tag) -> miniDialNorthSize(d.dp, cardinals.getValue(tag)[0]) }

    @Test
    fun atTheDefaultSizeEachLetterIsTodays() {
        dialSizes(1f).forEach { (case, size) -> assertEquals(15.sp, size, "${case.second} on the dial at ${case.first} dp") }
        miniSizes(1f).forEach { (case, size) -> assertEquals(7.sp, size, "${case.second} on the mini dial at ${case.first} dp") }
    }

    /** Below its cap a letter is today's own size, the same sp, so it draws exactly as before. */
    @Test
    fun belowTheCapEachLetterIsTodays() {
        for (scale in scales) {
            dialSizes(scale).forEach { (case, size) ->
                val (d, tag) = case
                if (15f * scale <= dialLetterCap(d.dp, cardinals.getValue(tag)).value) assertEquals(15.sp, size, "$tag on the dial at $d dp at $scale")
            }
            miniSizes(scale).forEach { (case, size) ->
                val (d, tag) = case
                if (7f * scale <= miniDialNorthCap(d.dp, cardinals.getValue(tag)[0]).value) assertEquals(7.sp, size, "$tag on the mini dial at $d dp at $scale")
            }
        }
    }

    // --- The ink -----------------------------------------------------------------------------------

    /** The drawing's tools, from one composition at density 3 and the default text size. */
    private class Tools(val measurer: TextMeasurer, val family: FontFamily)

    /**
     * [block] with the tools, taken from a composition that has loaded the font; the drawing itself
     * runs after it, offscreen, outside the composition test's one-minute limit.
     */
    private fun withTools(block: Tools.() -> Unit) {
        var measurer: TextMeasurer? = null
        var family: FontFamily? = null
        runComposeUiTest {
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(3f, 1f)) {
                    measurer = rememberTextMeasurer()
                    family = manropeFamily()
                }
            }
            waitForIdle()
        }
        Tools(measurer!!, family!!).block()
    }

    /**
     * The farthest ink from a dial's centre, in dp, of what [draw] draws near [at] (dp, from the dial's
     * top-left) on a dial of [diameter]: drawn on white at density 3 into a crop of [side] dp around
     * [at], the dial's own coordinates moved into it, so a letter is read alone and fast.
     */
    private fun ink(diameter: Float, at: Offset, side: Float, draw: DrawScope.() -> Unit): Float {
        val px = (side * 3f).roundToInt()
        val ox = at.x * 3f - px / 2f
        val oy = at.y * 3f - px / 2f
        val image = ImageBitmap(px, px)
        CanvasDrawScope().draw(Density(3f, 1f), LayoutDirection.Ltr, Canvas(image), Size(px.toFloat(), px.toFloat())) {
            drawRect(Color.White)
            translate(-ox, -oy) { draw() }
        }
        val map = image.toPixelMap()
        val c = diameter * 3f / 2f
        var far = 0f
        for (y in 0 until map.height) for (x in 0 until map.width) {
            val p = map[x, y]
            if ((p.red + p.green + p.blue) / 3f < 0.75f) far = maxOf(far, hypot(x + 0.5f + ox - c, y + 0.5f + oy - c))
        }
        return far / 3f
    }

    private fun Tools.style(sizeDp: Float) =
        TextStyle(fontFamily = family, fontWeight = FontWeight.SemiBold, fontSize = sizeDp.sp, color = Color.Black)

    /** Each of a dial's four letters' farthest ink from the centre, in dp, at [sizeDp], each drawn alone as the dial places it. */
    private fun Tools.dialInk(four: List<String>, diameter: Float, sizeDp: Float): List<Float> {
        val label = diameter / 2f * LabelR
        val centrePx = Offset(diameter * 1.5f, diameter * 1.5f)
        return four.mapIndexed { i, letter ->
            val angle = (i * 90.0 - 90.0) * PI / 180.0
            val at = Offset(diameter / 2f + label * cos(angle).toFloat(), diameter / 2f + label * sin(angle).toFloat())
            ink(diameter, at, 3f * sizeDp + 12f) {
                drawCardinal(measurer, letter, style(sizeDp), centrePx, diameter * 1.5f * LabelR, angle)
            }
        }
    }

    /** The mini dial's north mark's farthest ink from the centre, in dp, at [sizeDp]. */
    private fun Tools.northInk(north: String, diameter: Float, sizeDp: Float): Float {
        val at = Offset(diameter / 2f, diameter / 2f * (1f - LABEL))
        return ink(diameter, at, 3f * sizeDp + 12f) {
            drawNorth(measurer, north, style(sizeDp), Offset(diameter * 1.5f, diameter * 1.5f), diameter * 1.5f)
        }
    }

    private fun dialEdge(diameter: Float) = diameter / 2f * TickRingR - TickStroke.value / 2f

    private fun miniEdge(diameter: Float) = diameter / 2f * TICKS - MiniTickStroke.value / 2f

    /**
     * The sizes from [cap] up to 5 % above it, every 0.02 dp: a letter's layout is whole pixels tall,
     * so its ink moves by half a pixel as it grows, and between the first size that touches and a
     * little above it some sizes do not, so a coarser step can miss the touch.
     */
    private fun above(cap: Float): Sequence<Float> = generateSequence(cap + 0.02f) { it + 0.02f }.takeWhile { it <= cap * 1.05f }

    /** Within half a pixel (at density 3) of the edge, or past it. */
    private fun touches(far: Float, edge: Float) = far + 0.5f / 3f >= edge

    /**
     * On every dial, at every text size, each language's letters stay inside the tick ring wherever
     * today's 100 % letters do; where even those touch it, the letters are today's 100 % size.
     */
    @Test
    fun theCompassLettersStayInsideTheTickRingAtEveryTextSize() {
        val sizes = scales.drop(1).associateWith { scale -> dialSizes(scale).mapValues { it.value.value * scale } }
        val failures = mutableListOf<String>()
        withTools {
            for (d in dials) {
                val edge = dialEdge(d)
                for ((tag, four) in cardinals) {
                    val atDefault = dialInk(four, d, 15f)
                    for (scale in scales.drop(1)) {
                        val drawn = sizes.getValue(scale).getValue(d to tag)
                        if (atDefault.any { touches(it, edge) }) {
                            if (abs(drawn - 15f) > 0.01f) failures += "$tag on $d dp at $scale: drawn at $drawn dp where today's 15 dp already touches the ring"
                            continue
                        }
                        dialInk(four, d, drawn).forEachIndexed { i, far ->
                            if (touches(far, edge)) failures += "$tag ${four[i]} on $d dp at $scale: ink reaches $far dp, the ring's edge $edge, drawn at $drawn dp"
                        }
                    }
                }
            }
        }
        assertTrue(failures.isEmpty(), failures.joinToString("\n"))
    }

    /**
     * Each language's cap is the largest size its letters allow, near enough: on every dial where it
     * lies above today's 100 % size its four letters fit at it, and within 5 % larger one of them
     * touches the ring, so no letter stops much before the ink of its farthest-reaching neighbour needs
     * it. Not tighter: half a pixel at density 3 is 1.2 to 1.7 % of the room on dials from 312 to 240
     * dp, and a letter's reach per dp moves by as much again from one dial size to the next on the
     * pixel grid alone (the characterization's largest gap is 4.4 %, French on a 288 dp dial).
     */
    @Test
    fun theCompassCapIsTheLargestSizeItsLettersAllow() {
        val failures = mutableListOf<String>()
        withTools {
            for (d in dials) {
                val edge = dialEdge(d)
                for ((tag, four) in cardinals) {
                    val cap = dialLetterCap(d.dp, four).value
                    if (cap <= 15f) continue
                    dialInk(four, d, cap).forEachIndexed { i, far -> if (touches(far, edge)) failures += "$tag ${four[i]} on $d dp touches the ring at the cap, $cap dp" }
                    if (above(cap).none { size -> dialInk(four, d, size).any { touches(it, edge) } }) failures += "$tag on $d dp: no letter touches the ring up to 5 % above the cap, $cap dp"
                }
            }
        }
        assertTrue(failures.isEmpty(), failures.joinToString("\n"))
    }

    /** The mini dial's N, as the compass letters: inside its ticks at every text size, on its 52 dp. */
    @Test
    fun theMiniDialsNorthStaysInsideItsTicksAtEveryTextSize() {
        val sizes = scales.drop(1).associateWith { scale -> miniSizes(scale).mapValues { it.value.value * scale } }
        val failures = mutableListOf<String>()
        withTools {
            for (d in minis) {
                val edge = miniEdge(d)
                for ((tag, four) in cardinals) {
                    val north = four[0]
                    val atDefault = northInk(north, d, 7f)
                    for (scale in scales.drop(1)) {
                        val drawn = sizes.getValue(scale).getValue(d to tag)
                        if (touches(atDefault, edge)) {
                            if (abs(drawn - 7f) > 0.01f) failures += "$tag on $d dp at $scale: drawn at $drawn dp where today's 7 dp already touches"
                            continue
                        }
                        val far = northInk(north, d, drawn)
                        if (touches(far, edge)) failures += "$tag $north on $d dp at $scale: ink reaches $far dp, the ticks' edge $edge, drawn at $drawn dp"
                    }
                }
            }
        }
        assertTrue(failures.isEmpty(), failures.joinToString("\n"))
    }

    /** The mini dial's cap is as near the largest its north allows, as the compass letters' is. */
    @Test
    fun theMiniDialsCapIsTheLargestSizeItsNorthAllows() {
        val failures = mutableListOf<String>()
        withTools {
            for (d in minis) {
                val edge = miniEdge(d)
                for (north in cardinals.values.map { it[0] }.distinct()) {
                    val cap = miniDialNorthCap(d.dp, north).value
                    if (cap <= 7f) continue
                    if (touches(northInk(north, d, cap), edge)) failures += "$north on $d dp touches its ticks at the cap, $cap dp"
                    if (above(cap).none { touches(northInk(north, d, it), edge) }) failures += "$north on $d dp does not touch its ticks up to 5 % above the cap, $cap dp"
                }
            }
        }
        assertTrue(failures.isEmpty(), failures.joinToString("\n"))
    }
}

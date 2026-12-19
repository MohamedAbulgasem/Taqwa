package world.taqwa.app.wear.face

import java.io.File
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.w3c.dom.Element
import world.taqwa.app.wear.complication.TestXml
import world.taqwa.app.wear.qibla.HostInk
import world.taqwa.app.wear.qibla.QiblaSweep

/**
 * Today's face chip, "Add the Taqwa face", stays inside a round screen (board card
 * bengali-wear-chip-width). At the end of Today's list the pill's bottom sits 40 dp above the
 * screen's bottom, and nothing bounded it across: Indonesian's pill, 223.7 dp wide, ran off the
 * 227 dp emulator's circle at its lower ends, and on a 192 dp watch French, Turkish and Malay did
 * too. [faceChipWidth] bounds it, and a longer phrase wraps onto a second line in a pill that wide.
 *
 * The geometry is the test's own, written apart from the helper's: a pill w by h dp keeps both end
 * caps inside the circle of radius R when each cap's centre, w/2 - h/2 across from the middle and
 * R - 40 - h/2 below it, lies at most R - h/2 from the middle.
 *
 * The words are measured as the host measures the chip's face: Manrope SemiBold (the pill's 700,
 * [world.taqwa.app.wear.app.WatchFonts.weight]) by Java2D, kerned, at 13 sp; the pill is 14 dp
 * wider than its words each side, and 9 dp taller above and below. A line of 13 sp Manrope is 18 dp
 * tall: its ascender and descender, 2732 of its 2000 units an em, are 35.5 px at 2 px a dp, drawn
 * on 36, so a one-line pill is 36 dp at the default size, as the committed shot draws it
 * (docs/superpowers/reports/2026-11-05-watch-face-push/c1-today-end.png: 72 px). A line is taken
 * as 18 dp times the font size at other sizes. Bengali, drawn in the system's Bengali font, which the
 * host model holds only for the Qibla page's words, is judged on the Wear emulator instead
 * (reports/wp55-wear-face-chip-preview).
 */
class FaceChipFitTest {

    @Test
    fun theLimitIsTheWidestOneLinePillWhoseEndsStayInsideTheCircle() {
        assertEquals(191.4f, faceChipWidth(227f, round = true), 0.5f, "the Wear AVD: 454 px at 2 px a dp")
        assertEquals(172.2f, faceChipWidth(192f, round = true), 0.5f, "a 384 px watch at 2 px a dp")
        for (screen in SCREENS) {
            val limit = faceChipWidth(screen, round = true).toDouble()
            assertTrue(inside(limit, pillHeight(lines = 1), screen), "on $screen dp a pill as wide as the limit, $limit dp, lets a cap out")
            assertFalse(inside(limit + 0.5, pillHeight(lines = 1), screen), "on $screen dp a pill half a dp wider than the limit, $limit dp, still fits")
        }
    }

    @Test
    fun aSquareScreensLimitIsItsWidthLessTheInsets() {
        // The 6 units at each end every line keeps from the screen's edge (WatchUnits.chordUnits),
        // a unit being the screen's two-hundredth.
        assertEquals(227f - 2 * 6f * 227f / 200f, faceChipWidth(227f, round = false), 1e-3f)
        assertEquals(192f - 2 * 6f * 192f / 200f, faceChipWidth(192f, round = false), 1e-3f)
    }

    @Test
    fun everyLatinChipStaysInsideTheRoundScreen() {
        val out = ArrayList<String>()
        for ((source, words) in latinPhrases()) for (screen in SCREENS) {
            val pill = laid(words, screen)
            if (!inside(pill.width, pill.height, screen)) out += "$source '$words' on $screen dp: $pill"
        }
        assertEquals(emptyList(), out)
    }

    @Test
    fun aWrappedChipKeepsEveryWordWhole() {
        // Android breaks a word that is wider than its line inside it: none may be.
        for ((source, words) in latinPhrases()) for (screen in SCREENS) {
            val room = faceChipWidth(screen, round = true) - ACROSS
            for (word in words.split(' ')) {
                assertTrue(width(word) <= room, "$source '$word' is ${"%.1f".format(width(word))} dp, wider than the chip's ${"%.1f".format(room)} dp on $screen dp")
            }
        }
    }

    @Test
    fun theEnglishChipKeepsItsOneLine() {
        // A guard: the limit leaves the English chip as it was drawn, one line, on every screen.
        val words = own("values")
        assertEquals("Add the Taqwa face", words)
        for (screen in SCREENS) {
            assertEquals(1, laid(words, screen).lines, "the English chip on $screen dp")
        }
    }

    @Test
    fun aSmallerFontSizeNarrowsTheLimitAndALargerOneKeepsIt() {
        for (screen in SCREENS) {
            val default = faceChipWidth(screen, round = true)
            // Below the default size the one-line pill is shorter (its line shrinks, its 18 dp of
            // padding does not), and a shorter pill at the same bottom fits less wide.
            for (scale in listOf(0.85f, 0.9f, 0.94f)) {
                val limit = faceChipWidth(screen, round = true, fontScale = scale).toDouble()
                assertTrue(inside(limit, pillHeight(lines = 1, fontScale = scale), screen), "on $screen dp at a font size of $scale the limit, $limit dp, lets a cap out")
            }
            // Above it the pill is taller, sits higher and fits wider: the default's limit holds
            // for every pill from one line at the default size to three at 1.3.
            for (scale in listOf(1.06f, 1.12f, 1.18f, 1.24f, 1.3f)) {
                assertEquals(default, faceChipWidth(screen, round = true, fontScale = scale), 1e-4f, "on $screen dp at a font size of $scale")
            }
            var height = pillHeight(lines = 1)
            while (height <= pillHeight(lines = 3, fontScale = 1.3f)) {
                assertTrue(inside(default.toDouble(), height, screen), "on $screen dp a pill $height dp tall at the limit, $default dp, lets a cap out")
                height += 0.5
            }
        }
    }

    // ---- The chip as Today lays it out

    private data class Pill(val width: Double, val height: Double, val lines: Int) {
        override fun toString() = "${"%.1f".format(width)} by ${"%.1f".format(height)} dp, $lines line${if (lines > 1) "s" else ""}"
    }

    /** [words] in the chip on a round screen [screen] dp across, at the default font size: on one line within the limit, or wrapped at it. */
    private fun laid(words: String, screen: Float): Pill {
        val limit = faceChipWidth(screen, round = true).toDouble()
        val one = width(words) + ACROSS
        if (one <= limit) return Pill(one, pillHeight(lines = 1), lines = 1)
        val lines = wrapped(words, limit - ACROSS)
        return Pill(limit, pillHeight(lines), lines)
    }

    /** How many lines [words] take in [room] dp, broken between words as a line fills. */
    private fun wrapped(words: String, room: Double): Int {
        var lines = 1
        var line = ""
        for (word in words.split(' ')) {
            val longer = if (line.isEmpty()) word else "$line $word"
            if (line.isNotEmpty() && width(longer) > room) {
                lines++
                line = word
            } else {
                line = longer
            }
        }
        return lines
    }

    /** [text]'s advance in dp at 13 sp, in the chip's Manrope SemiBold. */
    private fun width(text: String): Double = QiblaSweep.host(HostInk.Variant.UI).line(text, 600, rtl = false).advance * TEXT_SP.toDouble()

    /** Whether a pill [width] by [height] dp, its bottom 40 dp above the bottom of a round screen [screen] dp across, keeps both end caps inside the circle. */
    private fun inside(width: Double, height: Double, screen: Float): Boolean {
        val radius = screen / 2.0
        val cap = height / 2
        val across = width / 2 - cap
        val below = radius - BOTTOM - cap
        return hypot(across, below) + cap <= radius + 1e-3
    }

    private fun pillHeight(lines: Int, fontScale: Float = 1f): Double = DOWN + lines * LINE * fontScale

    // ---- The words

    /** Each Latin phrase the chip may show: the watch's own `face_add`, and the phone's (`WatchWords.face(...).add`), in English, French, Turkish, Indonesian and Malay. */
    private fun latinPhrases(): List<Pair<String, String>> =
        LATIN.flatMap { (folder, language) -> listOf("$folder face_add" to own(folder), "the phone's $language" to phones(language)) }

    private fun own(folder: String): String {
        val root = TestXml.parse(File(File(System.getProperty("taqwa.wearRes") ?: "src/main/res"), "$folder/strings.xml"))
        val list = root.getElementsByTagName("string")
        return (0 until list.length).map { list.item(it) as Element }.single { it.getAttribute("name") == "face_add" }.textContent
    }

    /** [language]'s `add` in `WatchWords.FACE`, as the phone writes it into the feed. */
    private fun phones(language: String): String {
        val text = File(System.getProperty("taqwa.watchWords") ?: "../shared/src/commonMain/kotlin/world/taqwa/app/watchfeed/WatchWords.kt").readText()
        val face = text.substring(text.indexOf("private val FACE:"))
        val start = face.indexOf("UiLanguage.$language to WatchFaceWords(")
        check(start >= 0) { "no $language in WatchWords.FACE" }
        return checkNotNull(Regex("""add = "([^"]*)"""").find(face, start)).groupValues[1]
    }

    private companion object {
        /** Round watches from 192 to 240 dp across: the Pixel Watch's 384 px and the Galaxy Watch 8 Classic's 438, the AVD's 454, a 480 px Galaxy. */
        val SCREENS = listOf(192f, 198f, 204f, 216f, 219f, 225f, 227f, 240f)

        val LATIN = listOf("values" to "ENGLISH", "values-fr" to "FRENCH", "values-tr" to "TURKISH", "values-in" to "INDONESIAN", "values-ms" to "MALAY")

        const val TEXT_SP = 13f

        /** The pill's padding across (14 dp each side) and down (9 dp above and below). */
        const val ACROSS = 28.0
        const val DOWN = 18.0

        /** A line of 13 sp Manrope in dp at the default size, as the committed shot draws it. */
        const val LINE = 18.0

        /** How far the pill's bottom sits above the screen's bottom at the end of Today's list. */
        const val BOTTOM = 40.0
    }
}

package world.taqwa.app.feature.quran

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The Bengali interface's Latin surah titles in the reader's header above the default size, as
 * Android lays them out (OB1). The iPhone's line breaker ends a line after a hyphen, so the round's iOS
 * tests find a whole-word layout for every name ("Al-" over "Mumtahanah") and cannot see what Android
 * draws: its breaker (Minikin) ends no line after a hyphen while hyphenation is off, Compose's default,
 * so on two lines a name wider than its line broke inside its word ("Al-Mumtahana" over "h" on a 360 dp
 * phone from 115 %, "Al-Mumta" over "hanah" on 320 dp), and in the Mushaf that title took a line more
 * than the one line held for the others, so the page moved on a turn into and out of its pages.
 *
 * Here Android's layout is modelled on the host, from the face the emulator draws these names in
 * (Roboto at weight 800 on the API 37 emulator, emulator-5556, shaped with HarfBuzz: [AndroidFace]) and
 * the way it draws them: hinted text (Compose's TextMotion.Static) at a size truncated to whole pixels,
 * each glyph's advance rounded to a whole pixel and its kerning added; checked against the emulator,
 * where 29 drawn titles were exactly as wide as this says (Taqwa-work/fixes-1.8.0/ob1, calib-*.json).
 * The room is the header's on a 1080 px wide phone at 320, 360 and 411 dp, each dp rounded as
 * Compose rounds it; the text sizes Android's own curve ([AndroidCurve]). The rule itself is the
 * header's: [latinTitleFit] (with Android's word that titles step down, [titlesStepDownOnOneLine]),
 * [wholeWordsSize] and [endsBetweenWords], with [ShrunkAsAtDefault] modelled as the default size's
 * shrink in its own pixels ([asAtDefault]).
 *
 * What holds what. This test holds the decision: which names take one line on Android, that none
 * breaks inside a word or passes the Mushaf's held lines, and that the step-down is reached. Its
 * checks of the stepped size compare the model's [asAtDefault] with itself, so they hold the model's
 * arithmetic, not the header's: the composable's side (one line, the step-down wired to
 * twoLinesWhole) and [ShrunkAsAtDefault]'s size under iOS's straight-line text scaling are held by
 * the iOS test ReaderHeaderTest.aTitleWithNoWholeWordLayoutIsDrawnAsAtTheDefaultSize, which turns the
 * step-down on there; its size in Android's own pixels under Android's curve (atLeastSp) only by the
 * devices step, cropping the title at 100, 130 and 200 % on the emulator (no host test lays the header
 * out under that curve: the shared module's host tests have no Android text stack).
 */
class ReaderTitleBreaksTest {

    @Test
    fun noBengaliTitleBreaksInsideAWordOnAndroidAboveTheDefaultSize() {
        val failures = mutableListOf<String>()
        var stepsDown = 0
        for (width in WIDTHS) for (scale in SCALES) {
            val room = Room(width)
            val held = room.heldLines(scale)
            for (title in TITLES) {
                val drawn = room.drawn(title, scale, latinTitleFit(stepsDown = true, wraps = room.wraps(title, scale)))
                val atDefault = room.asAtDefault(title)
                val what = "\"$title\" in $width dp at ${scale}x"
                if (drawn.steppedDown) stepsDown++
                when {
                    // Every line ends between words, or the name is cut on one line where the default size cuts it.
                    !drawn.lines.whole(title) && !(drawn.steppedDown && drawn.lines.ends.size == 1 && !atDefault.whole) ->
                        failures += "$what breaks inside its word: lines end at ${drawn.lines.ends}, ${drawn.px} px"
                    drawn.px < atDefault.px -> failures += "$what is ${drawn.px} px, under the ${atDefault.px} px the default size draws it at"
                    drawn.steppedDown && drawn.px != atDefault.px -> failures += "$what steps down to ${drawn.px} px, not the default size's ${atDefault.px}"
                    drawn.lines.ends.size > held -> failures += "$what takes ${drawn.lines.ends.size} lines where the Mushaf holds $held"
                }
            }
        }
        assertTrue(failures.isEmpty(), "${failures.size} titles not drawn by the rule:\n" + failures.take(40).joinToString("\n"))
        // The rule's new branch is reached: on 320 and 360 dp names had no whole-word layout.
        assertTrue(stepsDown > 0, "no title stepped down on one line")
    }

    /**
     * The model draws what the emulator drew before the change, where the rule was two lines with whole
     * words for every name: Al-Mumtahanah broken inside its word on a 360 dp phone at every size from 115 %
     * (the devfix step's "Al-Mumtahana" over "h"), on two lines where the Mushaf held one from 115 % to 180 %,
     * and on 411 dp every name whole.
     */
    @Test
    fun theModelBreaksWhatTheEmulatorBrokeBeforeTheChange() {
        val before = LatinTitleFit(maxLines = 2, asAtDefault = false)
        for (scale in SCALES) {
            val room = Room(360)
            val drawn = room.drawn("Al-Mumtahanah", scale, before)
            assertEquals(2, drawn.lines.ends.size, "Al-Mumtahanah at ${scale}x")
            assertTrue(!drawn.lines.whole("Al-Mumtahanah"), "Al-Mumtahanah at ${scale}x: ${drawn.lines.ends}")
            if (scale < 2f) assertEquals(1, room.heldLines(scale), "the 360 dp Mushaf's hold at ${scale}x")
            val wide = Room(411)
            for (title in TITLES) assertTrue(wide.drawn(title, scale, before).lines.whole(title), "\"$title\" in 411 dp at ${scale}x")
        }
    }

    /** At its 360 dp, 130 % and 200 %: Al-Mumtahanah steps down to the very pixels the default size draws it at, whole on one line. */
    @Test
    fun alMumtahanahIsDrawnOnAThreeHundredAndSixtyDpPhoneAsAtTheDefaultSize() {
        val room = Room(360)
        for (scale in listOf(1.3f, 2f)) {
            val drawn = room.drawn("Al-Mumtahanah", scale, latinTitleFit(stepsDown = true, wraps = room.wraps("Al-Mumtahanah", scale)))
            assertTrue(drawn.steppedDown, "at ${scale}x")
            assertEquals(listOf("Al-Mumtahanah".length), drawn.lines.ends, "at ${scale}x")
            assertEquals(room.asAtDefault("Al-Mumtahanah").px, drawn.px, "at ${scale}x")
        }
    }

    /** On 320 dp the three names the shrink's floor cuts at the default size (A53b) are cut on one line above it too, as there. */
    @Test
    fun theNamesTheFloorCutsAtTheDefaultSizeStayCutOnOneLine() {
        val room = Room(320)
        val cut = TITLES.filter { !room.asAtDefault(it).whole }
        assertEquals(listOf("Al-Mumtahanah", "Al-Muzzammil", "Al-Muddaththir"), cut)
        for (scale in SCALES) for (title in cut) {
            val drawn = room.drawn(title, scale, latinTitleFit(stepsDown = true, wraps = room.wraps(title, scale)))
            assertEquals(1, drawn.lines.ends.size, "\"$title\" at ${scale}x")
            assertEquals(room.asAtDefault(title).px, drawn.px, "\"$title\" at ${scale}x")
        }
    }

    /** Only "Ali 'Imran" may wrap on Android, at its space; every other name, hyphen and all, keeps one line. */
    @Test
    fun onAndroidOnlyTheNameWithASpaceWraps() {
        for (width in WIDTHS) for (scale in SCALES) {
            val room = Room(width)
            assertEquals(listOf("Ali 'Imran"), TITLES.filter { room.wraps(it, scale) }, "$width dp at ${scale}x")
        }
        assertEquals(LatinTitleFit(maxLines = 2, asAtDefault = false), latinTitleFit(stepsDown = true, wraps = true))
        assertEquals(LatinTitleFit(maxLines = 1, asAtDefault = true), latinTitleFit(stepsDown = true, wraps = false))
    }

    /**
     * Where titles do not step down (the iPhone: [titlesStepDownOnOneLine], the owner's call B1 of 1.8.0)
     * every title keeps round 2's two lines with whole words, whether its line breaker may end a line
     * between its words or not, as before OB1.
     */
    @Test
    fun withoutTheStepDownEveryTitleKeepsRoundTwosTwoLines() {
        for (wraps in listOf(true, false)) {
            assertEquals(LatinTitleFit(maxLines = 2, asAtDefault = false), latinTitleFit(stepsDown = false, wraps = wraps), "wraps $wraps")
        }
    }

    @Test
    fun theWholeWordSearchStepsDownToTheLeastAndNoFurther() {
        assertEquals(20f, wholeWordsSize(20f, 15f) { true })
        assertEquals(18.5f, wholeWordsSize(20f, 15f) { it <= 18.5f })
        assertEquals(15f, wholeWordsSize(20f, 15f) { it <= 15f })
        assertNull(wholeWordsSize(20f, 15f) { it < 15f })
        assertTrue(endsBetweenWords("Al-Mumtahanah", 3))
        assertTrue(endsBetweenWords("Ali 'Imran", 4))
        assertTrue(endsBetweenWords("Al-Mumtahanah", 13))
        assertTrue(!endsBetweenWords("Al-Mumtahanah", 12))
    }
}

private val WIDTHS = listOf(320, 360, 411)
private val SCALES = listOf(1.15f, 1.3f, 1.5f, 1.8f, 2f)

/** TaqwaText.rowLabel's size, the title's. */
private const val TITLE_SP = 17f

/** The default size's shrink floor and step, as ReaderHeader's ShrinkFloor and quarter point. */
private const val FLOOR = 0.75f
private const val STEP = 0.25f

/** Android's lines for a text: where each ends, and whether more were needed than it may take. */
private class Lines(val ends: List<Int>, val overflow: Boolean) {
    fun whole(text: String) = !overflow && ends.all { endsBetweenWords(text, it) }
}

/** A title as drawn: its lines, its size in whole pixels, and whether it took the default size's shrink. */
private class Drawn(val lines: Lines, val px: Int, val steppedDown: Boolean)

/** The default size's shrink of a title: its size in whole pixels, and whether it is whole on its one line there. */
private class AtDefault(val px: Int, val whole: Boolean)

/** The header's title room on a 1080 px wide phone [width] dp wide (wm density 540, 480 and 420 on the emulator). */
private class Room(width: Int) {
    /** Pixels to the dp: wm density 540, 480 and 420 over 160. */
    private val d = when (width) { 320 -> 3.375f; 360 -> 3f; 411 -> 2.625f; else -> error("$width dp") }

    /** Compose's Dp.roundToPx. */
    private fun px(dp: Float) = (dp * d).roundToInt()

    /** The row, less its 8 dp sides, the chevron (8 + 44 dp), two 4 dp gaps, the column's 4 dp sides and the three 48 dp buttons 6 dp apart. */
    val room = 1080 - 2 * px(8f) - px(8f) - px(44f) - 2 * px(4f) - 2 * px(4f) - 3 * px(48f) - 2 * px(6f)

    /** The pixels a size in points is drawn at: Android's curve, the density, truncated to whole pixels by the hinted face. */
    fun drawnPx(sp: Float, scale: Float) = floor(AndroidCurve.spToDp(sp, scale) * d).toInt()

    fun lines(text: String, px: Int, room: Int, maxLines: Int) = AndroidFace.lines(text, px, room, maxLines)

    /** Whether the line breaker, a pixel short of the text's own width, ends its first line between words (ReaderHeader's breaksBetweenWords, whose first try always breaks a text here). */
    fun wraps(text: String, scale: Float): Boolean {
        val px = drawnPx(TITLE_SP, scale)
        val width = ceil(AndroidFace.width(text, px)).toInt()
        val tight = lines(text, px, width - 1, 2)
        return tight.ends.size > 1 && tight.ends[0] < text.length && endsBetweenWords(text, tight.ends[0])
    }

    /** The Mushaf's held title lines: two where the widest title that wraps is wider than the room at its own size. */
    fun heldLines(scale: Float): Int {
        val px = drawnPx(TITLE_SP, scale)
        val widest = TITLES.filter { wraps(it, scale) }.maxOfOrNull { ceil(AndroidFace.width(it, px)).toInt() } ?: 0
        return if (widest > room) 2 else 1
    }

    /** ShrunkAsAtDefault: the default size's shrink in its own pixels, the largest quarter dp from the floor up that fits one line. */
    fun asAtDefault(text: String): AtDefault {
        fun fits(px: Float) = AndroidFace.lines(text, floor(px).toInt(), room, 1).whole(text)
        val own = TITLE_SP * d
        if (fits(own)) return AtDefault(floor(own).toInt(), true)
        val smallest = TITLE_SP * FLOOR * d
        val steps = ((own - smallest) / (STEP * d)).roundToInt()
        for (k in steps - 1 downTo 0) {
            val px = smallest + k * STEP * d
            if (fits(px)) return AtDefault(floor(px).toInt(), true)
        }
        return AtDefault(floor(smallest).toInt(), false)
    }

    /** The title as the header draws it above the default size with [fit]: OwnSizeOrWholeWords' sizes in points, then its fallback. */
    fun drawn(text: String, scale: Float, fit: LatinTitleFit): Drawn {
        val least = TITLE_SP / scale
        val whole = wholeWordsSize(TITLE_SP, least) { sp -> lines(text, drawnPx(sp, scale), room, fit.maxLines).whole(text) }
        if (whole != null) {
            val px = drawnPx(whole, scale)
            return Drawn(lines(text, px, room, fit.maxLines), px, false)
        }
        if (fit.asAtDefault) {
            val px = asAtDefault(text).px
            return Drawn(lines(text, px, room, fit.maxLines), px, true)
        }
        val px = drawnPx(least, scale)
        return Drawn(lines(text, px, room, fit.maxLines), px, false)
    }
}

/**
 * Android's font scaling from Android 14 at the five sizes the sweep reaches, as Compose's own
 * FontScaleConverterFactory has it (ui-unit 1.12.1, the platform's own tables): an sp between two
 * entries is interpolated, from 0 below the first.
 */
private object AndroidCurve {
    private val fromSp = floatArrayOf(8f, 10f, 12f, 14f, 18f, 20f, 24f, 30f, 100f)
    private val toDp = mapOf(
        1.15f to floatArrayOf(9.2f, 11.5f, 13.8f, 16.4f, 19.8f, 21.8f, 25.2f, 30f, 100f),
        1.3f to floatArrayOf(10.4f, 13f, 15.6f, 18.8f, 21.6f, 23.6f, 26.4f, 30f, 100f),
        1.5f to floatArrayOf(12f, 15f, 18f, 22f, 24f, 26f, 28f, 30f, 100f),
        1.8f to floatArrayOf(14.4f, 18f, 21.6f, 24.4f, 27.6f, 30.8f, 32.8f, 34.8f, 100f),
        2f to floatArrayOf(16f, 20f, 24f, 26f, 30f, 34f, 36f, 38f, 100f),
    )

    fun spToDp(sp: Float, scale: Float): Float {
        val to = toDp.getValue(scale)
        val i = fromSp.indexOfFirst { it >= sp }
        if (fromSp[i] == sp) return to[i]
        val (startSp, startDp) = if (i == 0) 0f to 0f else fromSp[i - 1] to to[i - 1]
        return startDp + (to[i] - startDp) * (sp - startSp) / (fromSp[i] - startSp)
    }
}

/**
 * Roboto (Roboto-Regular.ttf, the sans-serif family's weight 800 at wght 800 in the emulator's
 * fonts.xml) as the API 37 emulator draws the titles: each glyph's advance (a character, or the face's
 * fi and ffi ligatures) and each kerning pair's adjustment, in font units, 2048 to the point, from
 * HarfBuzz with the face's default features (Taqwa-work/fixes-1.8.0/ob1/tools/face_kt.py, which checks
 * them against HarfBuzz's own shaping of every title). Laid out as the hinted face lays it out, each
 * advance rounded to a whole pixel, the kerning not; and broken as Minikin breaks it: greedily, a line
 * ending only after a space (never after a hyphen while hyphenation is off), a word wider than the
 * line broken where the line runs out, trailing spaces not counted.
 */
private object AndroidFace {
    private val ADV = mapOf(
        " " to 510, "'" to 323, "-" to 864, "A" to 1385, "B" to 1315, "D" to 1328, "F" to 1122, "G" to 1396, "H" to 1443,
        "I" to 609, "J" to 1148, "K" to 1306, "L" to 1109, "M" to 1794, "N" to 1442, "Q" to 1413, "R" to 1324, "S" to 1271,
        "T" to 1281, "W" to 1786, "Y" to 1277, "Z" to 1246, "a" to 1092, "b" to 1153, "d" to 1152, "f" to 738, "ffi" to 1941,
        "fi" to 1276, "g" to 1174, "h" to 1151, "i" to 553, "j" to 544, "k" to 1107, "l" to 553, "m" to 1769, "n" to 1152,
        "q" to 1153, "r" to 763, "s" to 1051, "t" to 699, "u" to 1152, "w" to 1495, "y" to 1046, "z" to 1049,
    )
    private val KERN = mapOf(
        "'A" to -120, "'a" to -50, "'d" to -59, "'m" to -20, "A'" to -120, "An" to -40, "At" to -17, "Az" to 12,
        "Fa" to -34, "Fu" to -22, "Lu" to -19, "Ta" to -159, "Tu" to -70, "Wa" to -33, "Ya" to -65, "Yu" to -39,
        "Zu" to -19, "a'" to -25, "ay" to -15, "n'" to -84, "ra" to -32, "rq" to -19, "ry" to 18, "ya" to -15,
    )
    private const val UPEM = 2048f

    /** The text's glyphs, each the characters it draws. */
    private fun glyphs(text: String): List<String> {
        val out = mutableListOf<String>()
        var i = 0
        while (i < text.length) {
            val lig = listOf("ffi", "fi").firstOrNull { text.startsWith(it, i) }
            val glyph = lig ?: text[i].toString()
            out += glyph
            i += glyph.length
        }
        return out
    }

    /** Each glyph's start in the text and its width at [px]: rounded advance, plus the kerning with the next glyph. */
    private fun advances(text: String, px: Int): List<Triple<Int, Int, Float>> {
        val gs = glyphs(text)
        var at = 0
        return gs.mapIndexed { i, g ->
            val nominal = ADV[g] ?: error("no advance for \"$g\" in \"$text\"")
            val kern = if (i + 1 < gs.size) KERN[g + gs[i + 1]] ?: 0 else 0
            val start = at
            at += g.length
            Triple(start, g.length, (nominal * px / UPEM).roundToInt() + kern * px / UPEM)
        }
    }

    fun width(text: String, px: Int): Float = advances(text, px).sumOf { it.third.toDouble() }.toFloat()

    fun lines(text: String, px: Int, room: Int, maxLines: Int): Lines {
        val glyphs = advances(text, px)
        val ends = mutableListOf<Int>()
        var first = 0
        while (first < glyphs.size) {
            var width = 0f
            var last = first - 1
            var breakAfter = -1
            var i = first
            while (i < glyphs.size) {
                val (start, length, advance) = glyphs[i]
                val space = text[start] == ' '
                // A trailing space does not count; a glyph that does not fit ends the line before it.
                if (!space && width + advance > room && last >= first) break
                width += advance
                last = i
                if (space) breakAfter = i
                i++
            }
            val end = if (last == glyphs.size - 1) last else if (breakAfter >= first) breakAfter else last
            ends += glyphs[end].first + glyphs[end].second
            first = end + 1
        }
        return Lines(ends.take(maxLines), ends.size > maxLines)
    }
}

/** quran.db's 114 surahs' Latin names (the surah table's name_en), as the Bengali interface's header names them. */
private val TITLES = listOf(
    "Al-Fatihah", "Al-Baqarah", "Ali 'Imran", "An-Nisa", "Al-Ma'idah", "Al-An'am", "Al-A'raf", "Al-Anfal", "At-Tawbah",
    "Yunus", "Hud", "Yusuf", "Ar-Ra'd", "Ibrahim", "Al-Hijr", "An-Nahl", "Al-Isra", "Al-Kahf", "Maryam", "Taha",
    "Al-Anbiya", "Al-Hajj", "Al-Mu'minun", "An-Nur", "Al-Furqan", "Ash-Shu'ara", "An-Naml", "Al-Qasas", "Al-'Ankabut",
    "Ar-Rum", "Luqman", "As-Sajdah", "Al-Ahzab", "Saba", "Fatir", "Ya-Sin", "As-Saffat", "Sad", "Az-Zumar", "Ghafir",
    "Fussilat", "Ash-Shura", "Az-Zukhruf", "Ad-Dukhan", "Al-Jathiyah", "Al-Ahqaf", "Muhammad", "Al-Fath", "Al-Hujurat",
    "Qaf", "Adh-Dhariyat", "At-Tur", "An-Najm", "Al-Qamar", "Ar-Rahman", "Al-Waqi'ah", "Al-Hadid", "Al-Mujadilah",
    "Al-Hashr", "Al-Mumtahanah", "As-Saff", "Al-Jumu'ah", "Al-Munafiqun", "At-Taghabun", "At-Talaq", "At-Tahrim",
    "Al-Mulk", "Al-Qalam", "Al-Haqqah", "Al-Ma'arij", "Nuh", "Al-Jinn", "Al-Muzzammil", "Al-Muddaththir", "Al-Qiyamah",
    "Al-Insan", "Al-Mursalat", "An-Naba", "An-Nazi'at", "'Abasa", "At-Takwir", "Al-Infitar", "Al-Mutaffifin",
    "Al-Inshiqaq", "Al-Buruj", "At-Tariq", "Al-A'la", "Al-Ghashiyah", "Al-Fajr", "Al-Balad", "Ash-Shams", "Al-Layl",
    "Ad-Duha", "Ash-Sharh", "At-Tin", "Al-'Alaq", "Al-Qadr", "Al-Bayyinah", "Az-Zalzalah", "Al-'Adiyat", "Al-Qari'ah",
    "At-Takathur", "Al-'Asr", "Al-Humazah", "Al-Fil", "Quraysh", "Al-Ma'un", "Al-Kawthar", "Al-Kafirun", "An-Nasr",
    "Al-Masad", "Al-Ikhlas", "Al-Falaq", "An-Nas",
)

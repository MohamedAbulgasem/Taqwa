package world.taqwa.app.widget

import world.taqwa.app.domain.ObligatoryPrayers
import world.taqwa.app.domain.Prayer
import world.taqwa.app.i18n.PrayerNaming
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Sunrise on the Android two-column card (widget sunrise, D5 and D7). The five-row card decides:
 * [PrayerWidgetFit.choose] picks the card exactly as before, and the two-column card draws Sunrise as
 * a sixth row only where, with six, every row keeps the row floor (11 sp, each on its line at the
 * code's line model, 15 dp at 100 % and 15 x dp(11) / 11 above it), every row's name and time fit the
 * list's width as the phone measures them, and every other size on the card is the five-row card's;
 * elsewhere it draws the five-row card, exactly as with Show sunrise off. With the setting off (no
 * sunrise in the content) every card is the build before's to the bit.
 *
 * The widths are each language's widest row of the six, prayers in bold (the weight the current one
 * takes) and Sunrise regular, in em of the row's size: [WIDEST], shaped by HarfBuzz in emulator-5562's
 * own fonts (Roboto, Noto Naskh Arabic UI, Noto Sans Bengali UI), the sample day's times.
 */
class PrayerWidgetSunriseFitTest {

    @Test
    fun withShowSunriseOffEveryCardIsTheBuildBefores() {
        // At the default size and below, the build before's to the bit; above it the cards are 1.8.0's
        // (PrayerWidgetFitLinesTest), with Show sunrise off as choose() gives them.
        for ((name, scale) in FitSweep.scales) {
            val chosen = FitSweep.digest(scale) { w, h, twelveHour, text, s -> PrayerWidgetFit.choose(w, h, twelveHour, text, s) }
            OFF[name]?.let { assertEquals(it, chosen, "$name: choose") }
            val viaCard = FitSweep.digest(scale) { w, h, twelveHour, text, s ->
                val choice = PrayerWidgetFit.card(w, h, twelveHour, text, s, sixRowsEm = null)
                assertFalse(choice.drawsSunrise, "$name: $w x $h draws Sunrise with none to draw")
                choice.fit
            }
            assertEquals(chosen, viaCard, "$name: card with no sunrise")
        }
    }

    @Test
    fun aContentWithNoSunriseIsNeitherMeasuredNorGivenASixthRow() {
        // Show sunrise off, or a day without one: the content carries no sunrise, its rows are not
        // measured, and the card, its rows and its sentence are the five-row card's.
        val content = content("en", sunrise = null)
        for ((w, h) in listOf(396f to 252f, 333f to 178f, 267f to 150f, 396f to 118f, 190f to 190f, 70f to 60f)) {
            for ((_, scale) in FitSweep.scales) {
                val choice = PrayerWidgetFit.card(w, h, false, "1:05", scale, content) { error("measured with no sunrise") }
                assertEquals(PrayerCardChoice(PrayerWidgetFit.choose(w, h, false, "1:05", scale), false), choice)
                assertSame(content.rows, choice.listRows(content))
                val spoken = choice.spoken("Dhuhr in 1 hour", content, "en")
                assertEquals(if (choice.fit is TwoColumnFit) PrayerWidgetSpeech.withRows("Dhuhr in 1 hour", content.rows, "en") else "Dhuhr in 1 hour", spoken)
            }
        }
        assertFalse(PrayerWidgetFit.pictured(content, WidgetTextScale.Default) { error("measured with no sunrise") }.drawsSunrise)
    }

    @Test
    fun withItOnTheCardIsTheOneItIsWithItOffAndOnlyItsListChanges() {
        var six = 0
        var five = 0
        sweep { case ->
            val (w, h, twelveHour, text, scale, em) = case
            val off = PrayerWidgetFit.choose(w, h, twelveHour, text, scale)
            val on = PrayerWidgetFit.card(w, h, twelveHour, text, scale, em)
            assertEquals(off::class, on.fit::class, "$case: the card")
            if (!on.drawsSunrise) {
                assertEquals(off, on.fit, "$case: five rows")
                if (off is TwoColumnFit) five++
                return@sweep
            }
            six++
            val wide = assertIs<TwoColumnFit>(off, "$case")
            val drawn = assertIs<TwoColumnFit>(on.fit, "$case")
            assertEquals(wide.countdownSp.toRawBits(), drawn.countdownSp.toRawBits(), "$case: number")
            assertEquals(wide.labelSp.toRawBits(), drawn.labelSp.toRawBits(), "$case: label")
            assertEquals(wide.clockSp.toRawBits(), drawn.clockSp.toRawBits(), "$case: clock line")
            assertEquals(wide.leftWidthDp.toRawBits(), drawn.leftWidthDp.toRawBits(), "$case: block")
            assertEquals(wide.padVDp.toRawBits(), drawn.padVDp.toRawBits(), "$case: padding")
        }
        assertTrue(six > 500_000 && five > 100_000, "$six six-row cards, $five five-row two-column cards")
    }

    @Test
    fun whereverSunriseIsDrawnEveryRowKeepsTheFloorAndFitsItsHeightAndItsWidth() {
        var checked = 0
        sweep { case ->
            val (w, h, twelveHour, text, scale, em) = case
            val on = PrayerWidgetFit.card(w, h, twelveHour, text, scale, em)
            if (!on.drawsSunrise) return@sweep
            checked++
            val fit = on.fit as TwoColumnFit
            val off = PrayerWidgetFit.choose(w, h, twelveHour, text, scale) as TwoColumnFit
            val listHeight = Six.listHeight(h)
            assertTrue(fit.rowSp >= 11f, "$case: rows ${fit.rowSp} sp")
            assertTrue(6f * Six.minRow(scale) <= listHeight, "$case: six rows at the floor take ${6f * Six.minRow(scale)} dp of $listHeight")
            val lines = 6f * LINE * scale.dp(fit.rowSp)
            assertTrue(lines <= listHeight - fit.listInsetDp * 2f + 0.01f, "$case: six lines take $lines dp of ${listHeight - fit.listInsetDp * 2f}")
            val row = scale.dp(fit.rowSp) * em + ROW_GAP + SLACK
            assertTrue(row <= Six.listWidth(w, fit.leftWidthDp) + 0.01f, "$case: the widest row takes $row dp of ${Six.listWidth(w, fit.leftWidthDp)}")
            assertTrue(fit.rowSp <= off.rowSp, "$case: rows ${fit.rowSp} sp, ${off.rowSp} without Sunrise")
            assertEquals(Six.inset(h, scale).toRawBits(), fit.listInsetDp.toRawBits(), "$case: inset")
        }
        assertTrue(checked > 500_000, "$checked six-row cards")
    }

    @Test
    fun atTheDefaultSizeSixRowsAreDrawnExactlyWhereTheyFitAtTheSizeTheRuleGives() {
        // At 100 % the six rows take the five rows' size, held to 58 % of a sixth of the list (the
        // share a fifth gives the five rows' letters) and to the width the widest row needs whole,
        // never below 11 sp; they are drawn wherever six lines at the floor fit the list and that
        // size fits the width, and nowhere else. The widget's keptWhole step after card() changes only
        // the countdown block, never the rows or whether Sunrise is drawn.
        var six = 0
        var refused = 0
        for (scale in listOf(WidgetTextScale.Default, WidgetTextScale.linear(1f), WidgetTextScale.linear(0.85f))) {
            for ((w, h) in FitSweep.cells) for (twelveHour in FitSweep.clocks) for (em in WIDEST.values.distinct()) {
                val case = "$scale: $w x $h, 12h $twelveHour, $em em"
                val off = PrayerWidgetFit.choose(w, h, twelveHour, "1:05", scale)
                val on = PrayerWidgetFit.card(w, h, twelveHour, "1:05", scale, em)
                if (off !is TwoColumnFit) continue
                val expected = Six.atDefault(w, h, twelveHour, em)
                if (expected == null) {
                    refused++
                    assertFalse(on.drawsSunrise, "$case: six rows do not fit")
                } else {
                    six++
                    assertTrue(on.drawsSunrise, "$case: six rows at $expected sp fit")
                    assertEquals(expected.toRawBits(), (on.fit as TwoColumnFit).rowSp.toRawBits(), "$case: rows ${(on.fit as TwoColumnFit).rowSp}, $expected")
                }
            }
        }
        assertTrue(six > 50_000 && refused > 10_000, "$six six-row cards, $refused refused")
    }

    @Test
    fun aboveItTheSixRowsAreNeverSmallerThanAtTheDefaultSizeAndAreRefusedOnlyWhereTheLeastWouldBeCut() {
        // Round 2's rules within the six-row card: at large text a row keeps its 100 % size wherever
        // that drawn at the phone's size fits its room (its line in its sixth of the list inside the
        // inset, the widest row beside the block as drawn), else the largest that fits, never below
        // its 100 % size nor 11 sp, and never larger than the five rows are drawn; and the card keeps
        // its five rows only where that least size would be cut.
        var kept = 0
        var grown = 0
        var refused = 0
        sweep(FitSweep.enlarged) { case ->
            val (w, h, twelveHour, text, scale, em) = case
            val off = PrayerWidgetFit.choose(w, h, twelveHour, text, scale) as? TwoColumnFit ?: return@sweep
            val on = PrayerWidgetFit.card(w, h, twelveHour, text, scale, em)
            val atDefault = Six.atDefault(w, h, twelveHour, em)
            val lineRoom = Six.lineRoom(h, scale)
            val widthRoom = (Six.listWidth(w, off.leftWidthDp) - ROW_GAP - SLACK) / em
            if (!on.drawsSunrise) {
                refused++
                if (atDefault == null || 6f * Six.minRow(scale) > Six.listHeight(h)) return@sweep
                val least = maxOf(scale.dp(11f), atDefault)
                // Within the rounding of the two rooms either way: not held here.
                if (abs(least - minOf(lineRoom, widthRoom)) < 0.01f) return@sweep
                assertTrue(least > minOf(lineRoom, widthRoom), "$case: the least six rows, $least dp, fit $lineRoom and $widthRoom")
                return@sweep
            }
            val rows = (on.fit as TwoColumnFit).rowSp
            assertNotNull(atDefault, "$case: six rows above 100 % where they do not fit at 100 %")
            assertTrue(scale.dp(rows) >= atDefault - 0.001f, "$case: rows ${scale.dp(rows)} dp, $atDefault at 100 %")
            if (scale.dp(atDefault) <= minOf(lineRoom, widthRoom) && atDefault <= off.rowSp) {
                kept++
                assertEquals(atDefault, rows, "$case: keeps its 100 % sp")
            } else {
                grown++
            }
        }
        assertTrue(kept > 100_000 && grown > 10_000 && refused > 100_000, "$kept kept, $grown sized to their room, $refused refused")
    }

    @Test
    fun theCellsTheReportNamesDrawTheirRowsSo() {
        val en = WIDEST.getValue("en")
        val fr = WIDEST.getValue("fr")
        // emulator-5562's 4x2 (Pixel 8 Pro, 396 x 252 dp) and a 250 dp tall one: the rows keep their
        // 15 sp with Sunrise, in every language.
        for (h in listOf(252f, 250f)) for (em in WIDEST.values) {
            val choice = PrayerWidgetFit.card(396f, h, false, "1:05", WidgetTextScale.Default, em)
            assertTrue(choice.drawsSunrise, "396 x $h, $em em")
            assertEquals(15f, (choice.fit as TwoColumnFit).rowSp)
            assertEquals(8f, (choice.fit as TwoColumnFit).listInsetDp)
        }
        // A 360 dp phone's 4x2 about 170 dp tall: five rows at 14.62 sp, six at 12.18 (58 % of a
        // sixth of 126 dp), French included.
        val five = assertIs<TwoColumnFit>(PrayerWidgetFit.choose(333f, 170f, false, "1:05", WidgetTextScale.Default))
        assertNear(14.616f, five.rowSp, 0.001f)
        for (em in listOf(en, fr)) {
            val six = PrayerWidgetFit.card(333f, 170f, false, "1:05", WidgetTextScale.Default, em)
            assertTrue(six.drawsSunrise)
            assertNear(12.18f, (six.fit as TwoColumnFit).rowSp, 0.001f)
        }
        // The stock 4x1 (396 x 118): six rows at the floor exactly fill its 90 dp list, 15 dp each, with
        // no inset; the 4x1 at a display density of 585 (326 x 93) has 77 dp and keeps its five.
        val strip = PrayerWidgetFit.card(396f, 118f, false, "1:05", WidgetTextScale.Default, en)
        assertTrue(strip.drawsSunrise)
        assertEquals(11f, (strip.fit as TwoColumnFit).rowSp)
        assertEquals(0f, (strip.fit as TwoColumnFit).listInsetDp)
        assertFalse(PrayerWidgetFit.card(326f, 93f, false, "1:05", WidgetTextScale.Default, en).drawsSunrise)
        // The 4x2 the SizeMode note names (267 x 150): English draws six at 11 sp; French's
        // "Lever du soleil · الشروق" needs 128.4 dp at 11 sp beside a 95.2 dp block, and the list has
        // 117.8 beside the gap and the slack: five rows.
        val narrow = PrayerWidgetFit.card(267f, 150f, false, "1:05", WidgetTextScale.Default, en)
        assertTrue(narrow.drawsSunrise)
        assertEquals(11f, (narrow.fit as TwoColumnFit).rowSp)
        assertFalse(PrayerWidgetFit.card(267f, 150f, false, "1:05", WidgetTextScale.Default, fr).drawsSunrise)
        // At twice the size (Android's own curve) the Pixel's 4x2 keeps its list and its Sunrise.
        val at200 = AndroidFontScale.curve(2f, api = 36)
        val large = PrayerWidgetFit.card(396f, 252f, false, "1:05", at200, en)
        assertTrue(large.drawsSunrise)
        assertEquals(PrayerWidgetFit.choose(396f, 252f, false, "1:05", at200)::class, large.fit::class)
    }

    @Test
    fun theSentenceNamesTheRowsTheCardDraws() {
        // D7: the two-column card says its rows after the sentence, Sunrise after Fajr where it draws
        // it, by the interface's own name, as every row is said; no other card says a row.
        for (tag in listOf("en", "fr", "ar", "ur", "bn")) {
            val content = content(tag, sunrise = "6:58")
            val em = WIDEST.getValue(tag)
            var withSunrise = 0
            var without = 0
            for ((w, h) in FitSweep.cells) for ((_, scale) in listOf(FitSweep.scales[0], FitSweep.scales[5], FitSweep.scales.last())) {
                val choice = PrayerWidgetFit.card(w, h, false, "1:05", scale, content) { rows ->
                    assertEquals(listOf(Prayer.FAJR, Prayer.SUNRISE, Prayer.DHUHR, Prayer.ASR, Prayer.MAGHRIB, Prayer.ISHA), rows.map { it.prayer })
                    SixRowsEm(em, LINE_MODEL_ONLY)
                }
                val drawn = choice.listRows(content)
                val spoken = choice.spoken("S", content, tag)
                if (choice.fit !is TwoColumnFit) {
                    assertEquals("S", spoken)
                    continue
                }
                val said = spoken.split(". ").drop(1)
                assertEquals(drawn.map { "${PrayerNaming.name(it.prayer, tag)}, ${it.clockTime}" }, said, "$tag $w x $h")
                if (choice.drawsSunrise) {
                    withSunrise++
                    assertEquals(Prayer.SUNRISE, drawn[1].prayer)
                    assertEquals("${PrayerNaming.name(Prayer.SUNRISE, tag)}, 6:58", said[1])
                } else {
                    without++
                    assertEquals(content.rows, drawn)
                    assertEquals(PrayerWidgetSpeech.withRows("S", content.rows, tag), spoken)
                }
            }
            assertTrue(withSunrise > 1000 && without > 100, "$tag: $withSunrise said with Sunrise, $without without")
        }
    }

    @Test
    fun thePictureDrawsSunriseWhereThe4x2ItStandsForDrawsIt() {
        // The in-app picture of the two-column card asks the widget's own question for the cell it
        // stands for, a 360 dp phone's 4x2 (333 x 178 dp), at the size the picture is drawn at.
        for (tag in listOf("en", "fr", "ar", "ur", "bn")) {
            val content = content(tag, sunrise = "6:58")
            val em = WIDEST.getValue(tag)
            val pictured = PrayerWidgetFit.pictured(content, WidgetTextScale.Default) { SixRowsEm(em, BOX.getValue(tag)) }
            assertTrue(pictured.drawsSunrise, tag)
            assertEquals(PrayerWidgetFit.card(333f, 178f, false, "0:00", WidgetTextScale.Default, em, BOX.getValue(tag)), pictured)
        }
        val content = content("en", sunrise = "6:58")
        // Where no row would fit the 4x2's list whole, the picture keeps its five.
        assertFalse(PrayerWidgetFit.pictured(content, WidgetTextScale.Default) { SixRowsEm(20f, LINE_MODEL_ONLY) }.drawsSunrise)
        // At twice the size six rows at the floor (6 x 30 dp) pass the 4x2's 150 dp list.
        assertFalse(PrayerWidgetFit.pictured(content, AndroidFontScale.curve(2f, api = 36)) { SixRowsEm(WIDEST.getValue("ar"), LINE_MODEL_ONLY) }.drawsSunrise)
    }

    @Test
    fun aRowsBoxIsTheLeastHeightThatKeepsItsLinesInkWhole() {
        // A line its box holds is centred in it; a taller one is drawn from the box's top and cut at its bottom.
        assertNear(1.39f, PrayerWidgetFit.rowBoxEm(lineHeightEm = 1.7f, inkTopEm = 0.34f, inkBottomEm = 1.39f))
        // Ink below its line needs a box tall enough to centre the line with that ink inside.
        assertNear(1.5f, PrayerWidgetFit.rowBoxEm(lineHeightEm = 1.3f, inkTopEm = 0.2f, inkBottomEm = 1.4f))
        // Ink above its line's top likewise.
        assertNear(1.5f, PrayerWidgetFit.rowBoxEm(lineHeightEm = 1.3f, inkTopEm = -0.1f, inkBottomEm = 1.2f))
    }

    @Test
    fun aSixthRowWhoseInkWouldPassItsBoxKeepsTheFiveRows() {
        // emulator-5562 drew Urdu's طلوعِ آفتاب at 11 sp in the stock 4x1's 15 dp rows with its kasra
        // cut away: its line is drawn from the row's top, and the mark lies below the row. The six
        // rows' boxes as the phone measures them ([BOX]): the cells where a sixth row's ink would pass
        // its box keep the five rows, exactly as with the setting off.
        val en = WIDEST.getValue("en")
        val ur = WIDEST.getValue("ur")
        for ((tag, box) in BOX) {
            val stock = PrayerWidgetFit.card(396f, 118f, false, "1:05", WidgetTextScale.Default, WIDEST.getValue(tag), box)
            assertEquals(PrayerCardChoice(PrayerWidgetFit.choose(396f, 118f, false, "1:05", WidgetTextScale.Default), false), stock, "$tag: the stock 4x1")
        }
        // A 4x1 136 dp tall has 15.33 dp rows: 11 sp rows boxed at 1.39 em fit them, Urdu's 1.51 do not.
        assertTrue(PrayerWidgetFit.card(396f, 136f, false, "1:05", WidgetTextScale.Default, en, BOX.getValue("en")).drawsSunrise)
        assertFalse(PrayerWidgetFit.card(396f, 136f, false, "1:05", WidgetTextScale.Default, ur, BOX.getValue("ur")).drawsSunrise)
        // emulator-5562's 3x2 (293 x 252) and 4x2 (396 x 252) draw Urdu's six rows whole, as before.
        for (w in listOf(293f, 396f)) {
            val urdu = PrayerWidgetFit.card(w, 252f, false, "1:05", WidgetTextScale.Default, ur, BOX.getValue("ur"))
            assertTrue(urdu.drawsSunrise, "$w x 252")
            assertEquals(PrayerWidgetFit.card(w, 252f, false, "1:05", WidgetTextScale.Default, ur), urdu, "$w x 252: the six rows' sizes")
        }
    }

    @Test
    fun whereverSunriseIsDrawnEveryRowsInkStaysInItsBox() {
        var checked = 0
        for (box in BOX.values.distinct()) sweep { case ->
            val (w, h, twelveHour, text, scale, em) = case
            val on = PrayerWidgetFit.card(w, h, twelveHour, text, scale, em, box)
            if (!on.drawsSunrise) return@sweep
            checked++
            val fit = on.fit as TwoColumnFit
            val slot = (Six.listHeight(h) - fit.listInsetDp * 2f) / 6f
            assertTrue(scale.dp(fit.rowSp) * box <= slot + 0.01f, "$case, $box em boxes: ${scale.dp(fit.rowSp) * box} dp of a $slot dp row")
            // The ink asks nothing more where the rows' line already holds it.
            val lineOnly = PrayerWidgetFit.card(w, h, twelveHour, text, scale, em)
            if (scale.dp((lineOnly.fit as TwoColumnFit).rowSp) * box <= slot - 0.01f) assertEquals(lineOnly, on, "$case, $box em boxes")
        }
        assertTrue(checked > 500_000, "$checked six-row cards")
    }

    // -- helpers -------------------------------------------------------------------------------

    private data class Case(val w: Float, val h: Float, val twelveHour: Boolean, val text: String?, val scale: WidgetTextScale, val em: Float) {
        override fun toString() = "$scale: $w x $h, 12h $twelveHour, $text, $em em"
    }

    /** Every cell and clock, two countdowns (none, and one), at [scales], for four widths of the widest row. */
    private fun sweep(scales: List<Pair<String, WidgetTextScale>> = FitSweep.scales, block: (Case) -> Unit) {
        val widths = listOf(WIDEST.getValue("ar"), WIDEST.getValue("en"), WIDEST.getValue("fr"), 14f)
        for ((_, scale) in scales) for ((w, h) in FitSweep.cells) for (twelveHour in FitSweep.clocks) for (text in listOf(null, "1:05")) {
            for (em in widths) block(Case(w, h, twelveHour, text, scale, em))
        }
    }

    /** The six-row list as D5 states it, worked out on its own. */
    private object Six {
        fun padV(h: Float) = if (h < 110f) 8f else 14f
        fun listHeight(h: Float) = h - padV(h) * 2f
        fun minRow(scale: WidgetTextScale) = MIN_ROW_HEIGHT * scale.dp(11f) / 11f
        fun inset(h: Float, scale: WidgetTextScale) = ((listHeight(h) - 6f * minRow(scale)) / 2f).coerceIn(0f, 8f)

        /** The list's width beside a block [leftWidth] wide: the card less its padding, the gap and the block. */
        fun listWidth(w: Float, leftWidth: Float) = w - 16f * 2f - 12f - leftWidth

        /** The size whose line, at the line model, fits a sixth of the list inside its inset. */
        fun lineRoom(h: Float, scale: WidgetTextScale) = (listHeight(h) - inset(h, scale) * 2f) / 6f * 11f / MIN_ROW_HEIGHT

        /** The six rows' size at 100 %, or null where six rows are not drawn there. */
        fun atDefault(w: Float, h: Float, twelveHour: Boolean, em: Float): Float? {
            if (6f * MIN_ROW_HEIGHT > listHeight(h)) return null
            val five = PrayerWidgetFit.choose(w, h, twelveHour, "1:05", WidgetTextScale.Default) as? TwoColumnFit ?: return null
            val room = listWidth(w, five.leftWidthDp) - ROW_GAP - SLACK
            val size = maxOf(minOf(five.rowSp, (listHeight(h) - inset(h, WidgetTextScale.Default) * 2f) / 6f * 0.58f, room / em), 11f)
            return if (size > room / em) null else size
        }
    }

    private fun content(tag: String, sunrise: String?): WidgetContent {
        val times = mapOf(Prayer.FAJR to "5:35", Prayer.DHUHR to "12:46", Prayer.ASR to "16:03", Prayer.MAGHRIB to "18:32", Prayer.ISHA to "19:50")
        fun display(prayer: Prayer) = PrayerNaming.display(prayer, tag, PrayerNaming.name(prayer, tag))
        return WidgetContent(
            nextPrayerDisplayName = display(Prayer.MAGHRIB),
            countdownMinutes = 65,
            nextClockTime = "18:32",
            rows = ObligatoryPrayers.map { WidgetPrayerRow(it, display(it), times.getValue(it), isCurrent = it == Prayer.ASR) },
            ringProgress = 0.5f,
            countdownLabel = PrayerNaming.countdownLabel(Prayer.MAGHRIB, tag),
            nextPrayerShortName = PrayerNaming.shortName(Prayer.MAGHRIB, tag),
            sunrise = sunrise?.let { WidgetPrayerRow(Prayer.SUNRISE, display(Prayer.SUNRISE), it, isCurrent = false) },
        )
    }

    private fun assertNear(expected: Float, actual: Float, tolerance: Float = 0.0001f, where: String = "") =
        assertTrue(abs(expected - actual) <= tolerance, "${if (where.isEmpty()) "" else "$where: "}expected $expected, was $actual")

    private companion object {
        const val MIN_ROW_HEIGHT = 15f
        const val LINE = MIN_ROW_HEIGHT / 11f

        /** Between a row's name and its time, and the two pixels' rounding the check leaves, in dp. */
        const val ROW_GAP = 8f
        const val SLACK = 2f

        /**
         * Each language's widest row of the six, name and time, in em (HarfBuzz in emulator-5562's
         * fonts; 24-hour times, a one-digit hour for Fajr and Sunrise and two digits for the other
         * four, Arabic-Indic digits in Arabic, Bengali digits in Bengali): English and Indonesian Maghrib in bold,
         * French "Lever du soleil · الشروق", Urdu "طلوعِ آفتاب", Arabic المغرب in bold, Bengali মাগরিব in
         * bold, Turkish Akşam in bold.
         */
        val WIDEST = mapOf(
            "en" to 9.674f, "id" to 9.674f, "fr" to 11.671f, "tr" to 9.06f, "bn" to 9.35f, "ar" to 4.633f, "ur" to 6.169f,
        )

        /** A six rows' box that asks nothing of the rows beyond the line model ([PrayerWidgetFit.card]). */
        const val LINE_MODEL_ONLY = 0f

        /**
         * Each language's six rows' box, in em of the rows' size: the deepest the six rows' ink needs
         * ([PrayerWidgetFit.rowBoxEm]), as emulator-5562 measured it in the widget's own process
         * ([WidgetListWidths.rowBoxEm]: the line a TextView lays out, the glyphs' own bounds). The
         * Sunrise row is the deepest everywhere: الشروق's ق at 1.39, and Urdu's طلوعِ آفتاب at 1.51
         * with its kasra; the five prayer rows need 1.33 at most.
         */
        val BOX = mapOf(
            "en" to 1.39f, "id" to 1.39f, "fr" to 1.39f, "tr" to 1.39f, "bn" to 1.39f, "ar" to 1.39f, "ur" to 1.51f,
        )

        /**
         * [FitSweep.digest] of every card [PrayerWidgetFit.choose] gave at 926966f04, at the default text
         * size and below (309f82e38 gives the same). Above it the cards are 1.8.0's, held by
         * PrayerWidgetFitLinesTest against round 2's before W6 and the 1.8.0 rules.
         */
        val OFF = mapOf(
            "default" to 7677424984103952717L,
            "linear 0.85" to 7677424984103952717L,
            "linear 0.9" to 7677424984103952717L,
            "linear 1" to 7677424984103952717L,
        )
    }
}

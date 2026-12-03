package world.taqwa.app.widget

import world.taqwa.app.domain.ObligatoryPrayers
import world.taqwa.app.domain.Prayer
import world.taqwa.app.i18n.PrayerNaming
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * The prayer widget's countdown blocks at large text (1.8.0, the owner's answer of 29 November 2026
 * to W6): a two-column card that gives way above the default text size takes the stacked card again,
 * "Fajr in" over the number, as round 2 drew it before W6; a countdown block's clock line that would
 * not fit whole is left out, never drawn cut; each line is counted at its own height by its script
 * (D1's digits' half, choice 3); and where even the stacked card's heading and number would not fit
 * whole, owner call A2, choice 3: the stacked card with its
 * number shrunk to what the column leaves it beside the heading, never below the larger of the 100 %
 * card's number and the single cell's, and only below that the single cell's card. Below Android 10
 * every countdown is sized by its digits' width in the bold face Glance draws there. At the default
 * text size and below every card is the base's (309f82e38) to the bit, from Android 10 on.
 *
 * The digests are [FitSweep]'s, captured by a scratch probe in a worktree at 309f82e38 ([BASE_CHOOSE]
 * and the others), and at 309f82e38 with W6's gate taken out of `choose()`, the give-way calling
 * `stacked()` as round 2 did ([ROUND_TWO]); [AS_BUILT] by a probe at 4e978fdf9, fix/widgets-1.8.0.
 */
class PrayerWidgetFitLinesTest {

    @Test
    fun atTheDefaultSizeAndBelowEveryCardIsTheBasesWhateverItsLines() {
        val scales = FitSweep.scales.filter { (name, _) -> name in AT_MOST_DEFAULT } +
            // At 100 % the phone's own conversion is not even asked: a curve wrong at 1 gives the base's cards.
            ("wrong curve at 1" to WidgetTextScale.of(1f) { it * 1.3f })
        for ((name, scale) in scales) for ((linesName, lines) in LINES) {
            val where = "$name, $linesName lines"
            assertEquals(BASE_CHOOSE, FitSweep.digest(scale) { w, h, t, x, s -> PrayerWidgetFit.choose(w, h, t, x, s, lines) }, "$where: choose")
            assertEquals(
                BASE_CHOOSE_EXTRA,
                FitSweep.digestOver(FitSweep.extraCells, scale) { w, h, t, x, s -> FitSweep.bits(PrayerWidgetFit.choose(w, h, t, x, s, lines)) },
                "$where: choose in the extra cells",
            )
        }
        // With Show sunrise on, the six rows at the default size: each language's widest row and box.
        for ((name, scale) in scales.filter { (name, _) -> name == "default" || name == "linear 0.85" }) {
            for ((em, digest) in BASE_CARD) for ((linesName, lines) in LINES.take(2)) {
                val box = if (em == URDU_WIDEST) 1.51f else 1.39f
                val drawn = FitSweep.digestOver(FitSweep.cells + FitSweep.extraCells, scale) { w, h, t, x, s ->
                    val choice = PrayerWidgetFit.card(w, h, t, x, s, em, box, lines)
                    FitSweep.bits(choice.fit) + (if (choice.drawsSunrise) 1 else 0)
                }
                assertEquals(digest, drawn, "$name, $linesName lines: six rows of $em em")
            }
        }
    }

    @Test
    fun beforeTheirLinesAreCountedTheCardsAreRoundTwosAsBeforeW6() {
        // The cards before a clock line is left out or a stacked card gives way further: round 2's,
        // the give-way calling the stacked card as it did before W6. At the default size they are the
        // base's; above it the base's wherever no two-column card gives way.
        for ((name, scale) in FitSweep.scales) {
            val (cells, extra) = ROUND_TWO.getValue(name)
            assertEquals(cells, FitSweep.digest(scale) { w, h, t, x, s -> PrayerWidgetFit.roundTwoCard(w, h, t, x, s) }, "$name")
            assertEquals(
                extra,
                FitSweep.digestOver(FitSweep.extraCells, scale) { w, h, t, x, s -> FitSweep.bits(PrayerWidgetFit.roundTwoCard(w, h, t, x, s)) },
                "$name: the extra cells",
            )
        }
    }

    @Test
    fun aboveItAWideCardThatGivesWayTakesTheStackedCardItsNumberShrunkToItsColumnWhereItsHeadingAndNumberWouldBeCut() {
        // G2 and G5, and every card's sizes (G3): where the two-column card gives way the stacked card is
        // drawn with the sizes round 2 gives it, the number neither shrunk nor grown into a line left out,
        // wherever its heading and number, each on its line by its script and the heading on its two lines
        // where it is wider than the card, fit the cell's height (within the fit's 0.01 dp of float rounding).
        // Where they would pass it, owner call A2, choice 3: the stacked card again, its
        // number the largest the column leaves beside the heading as drawn (the heading at its size, a tenth
        // of the number, the number's line by its script), never larger than round 2's, and its clock line
        // left out; the single cell's card only where that number would be smaller than the floor, the
        // larger of the 100 % card's number in the cell and the single cell's at the phone's size, or where
        // no number is drawn. Every other card is round 2's, its sizes to the bit.
        var stacked = 0
        var shrunk = 0
        var single = 0
        var heldByTheFloor = 0
        var others = 0
        sweep { c ->
            val round = PrayerWidgetFit.roundTwoCard(c.w, c.h, c.twelveHour, c.text, c.scale)
            val now = PrayerWidgetFit.choose(c.w, c.h, c.twelveHour, c.text, c.scale, c.lines)
            val givenWay = c.h >= 80f && c.w >= (if (c.twelveHour) 250f else 230f) && round !is TwoColumnFit
            if (givenWay && round is StackedFit) {
                val headingAndNumber = Column.stacked(round, c.w, c.number, c.scale, c.lines, withClock = false)
                if (headingAndNumber <= c.h - 20f + TOLERANCE_DP) {
                    stacked++
                    val drawn = assertIs<StackedFit>(now, "$c: a stacked card of $headingAndNumber dp in ${c.h - 20f}")
                    assertEquals(round, drawn.copy(drawsClock = true), "$c: its sizes")
                    return@sweep
                }
                val number = Shrunk.number(round, c.w, c.h, c.scale, c.lines)
                val floor = Shrunk.floor(c.w, c.h, c.twelveHour, c.text, c.scale)
                if (c.number && number >= floor) {
                    shrunk++
                    val drawn = assertIs<StackedFit>(now, "$c: its heading and number take $headingAndNumber dp in ${c.h - 20f}, the number shrunk to $number dp at least $floor")
                    assertEquals(number, c.scale.dp(drawn.countdownSp), "$c: the largest number its column leaves")
                    assertEquals(round.copy(countdownSp = drawn.countdownSp, gapDp = c.scale.dp(drawn.countdownSp) * 0.10f, drawsClock = false), drawn, "$c: the heading and the clock line at round 2's sizes, the gap a tenth of the number, the clock line left out")
                    val column = Column.stacked(drawn, c.w, true, c.scale, c.lines, withClock = false)
                    assertTrue(column <= c.h - 20f + TOLERANCE_DP, "$c: its heading and number take $column dp in ${c.h - 20f}")
                    assertTrue(c.scale.dp(drawn.countdownSp) >= floor, "$c: the number ${c.scale.dp(drawn.countdownSp)} dp, the floor $floor")
                    assertTrue(drawn.countdownSp <= round.countdownSp, "$c: the number ${drawn.countdownSp} sp, round 2's ${round.countdownSp}")
                    assertTrue(c.scale.dp(drawn.countdownSp) * PrayerWidgetFit.countdownEm(c.text!!) <= c.w - 20f, "$c: the number within the card's width")
                } else {
                    single++
                    if (c.number) heldByTheFloor++
                    assertEquals(PrayerWidgetFit.singleCell(c.w, c.h, c.text, c.scale), now, "$c: its heading and number take $headingAndNumber dp in ${c.h - 20f}, the number would shrink to $number dp, the floor $floor")
                }
                return@sweep
            }
            others++
            when (now) {
                is StackedFit -> assertEquals(round, now.copy(drawsClock = true), "$c")
                is TwoColumnFit -> assertEquals(round, now.copy(drawsClock = true), "$c")
                else -> assertEquals(round, now, "$c")
            }
        }
        assertTrue(
            // The scratch probe counted 3,723,005 shrunk and 1,690,905 single cell's cards, each with a number.
            stacked > 100_000 && shrunk > 3_500_000 && single > 1_500_000 && heldByTheFloor > 1_500_000 && others > 1_000_000,
            "$stacked stacked, $shrunk with their number shrunk, $single single cell's cards ($heldByTheFloor held by the floor), $others others",
        )
    }

    @Test
    fun aboveItAClockLineIsLeftOutExactlyWhereItWouldNotFitWhole() {
        // G3 and G4: in the two-column card's block, the stacked card a wide card gives way to and the 2x2's
        // own, each line counted at its own height by its script, the heading on its two lines wherever it
        // is wider than the block or the card it is drawn in (its Text draws two lines at most), the clock
        // line is drawn wherever the block's column with it fits its height and its one line is whole in
        // the width, and left out wherever it would pass either. A column that passes by no more than 0.01 dp is round 2's own, its number sized to fill
        // the height exactly and a float's rounding over it: it fits.
        var drawn = 0
        var leftOut = 0
        var leftOutInLatin = 0
        var atTheEdge = 0
        var leftOutForAWrappedHeading = 0
        var leftOutForItsWidth = 0
        sweep { c ->
            val now = PrayerWidgetFit.choose(c.w, c.h, c.twelveHour, c.text, c.scale, c.lines)
            val (column, height, draws) = when (now) {
                is StackedFit -> Triple(Column.stacked(now, c.w, c.number, c.scale, c.lines, withClock = true), c.h - 20f, now.drawsClock)
                is TwoColumnFit -> Triple(Column.block(now, c.number, c.scale, c.lines, withClock = true), Column.listHeight(c.h), now.drawsClock)
                else -> return@sweep
            }
            val whole = Column.clockWhole(now, c.w, c.scale, c.lines)
            assertEquals(
                column <= height + TOLERANCE_DP && whole, draws,
                "$c: the ${now::class.simpleName}'s column with its clock line is $column dp in $height, the line whole in its width: $whole",
            )
            if (draws) drawn++ else leftOut++
            if (!whole && column <= height + TOLERANCE_DP) leftOutForItsWidth++
            if (!draws && c.lines == CountdownLines.LineModel) leftOutInLatin++
            if (column <= height + TOLERANCE_DP && column > height) atTheEdge++
            if (!draws && Column.wraps(now, c.w, c.scale, c.lines)) leftOutForAWrappedHeading++
        }
        assertTrue(drawn > 1_000_000 && leftOut > 100_000 && leftOutInLatin > 20_000, "$drawn drawn, $leftOut left out ($leftOutInLatin in Latin)")
        // The columns round 2 sized to fill the card exactly, a float's rounding over it, draw their clock line.
        assertTrue(atTheEdge > 1_000, "$atTheEdge drawn at the edge")
        assertTrue(leftOutForAWrappedHeading > 10_000, "$leftOutForAWrappedHeading left out under a heading on two lines")
        assertTrue(leftOutForItsWidth > 1_000, "$leftOutForItsWidth left out for their width alone")
    }

    @Test
    fun atTheDefaultSizeAndBelowEveryClockLineIsDrawn() {
        for ((name, scale) in FitSweep.scales.filter { (name, _) -> name in AT_MOST_DEFAULT }) {
            for ((w, h) in FitSweep.cells) for (twelveHour in FitSweep.clocks) for (text in FitSweep.texts) for ((_, lines) in LINES) {
                val fit = PrayerWidgetFit.choose(w, h, twelveHour, text, scale, lines)
                if (fit is StackedFit) assertTrue(fit.drawsClock, "$name: $w x $h, $text")
                if (fit is TwoColumnFit) assertTrue(fit.drawsClock, "$name: $w x $h, $text")
            }
        }
    }

    @Test
    fun theCellsTheOwnersAnswerNamesDrawTheseCards() {
        val at130 = AndroidFontScale.curve(1.3f, api = 36)
        val at200 = AndroidFontScale.curve(2f, api = 36)
        // The stock 4x1, 396 x 118 dp, which W6 drew as the single cell's card at 130 and 200 %. At 200 % in
        // English the stacked card again, "Fajr in" over the number: the number shrinks to its 51.92 dp room,
        // so the heading draws at its 100 % 14 dp, the two in 95.1 dp of the card's 98, and the clock line,
        // which would take the column to 122.3 dp, is left out. In Arabic-Indic digits the number's line and
        // the heading's are 1.70 of their size: 117.3 dp at round 2's sizes, so the number shrinks to what
        // the column leaves it (A2 choice 3), 41.2 dp, above the floor, the single cell's 38.
        val card = assertIs<StackedFit>(PrayerWidgetFit.choose(396f, 118f, false, "5:27", at200), "the 4x1 at 200 %")
        assertFalse(card.drawsClock, "the 4x1 at 200 %")
        assertNear(51.92f, at200.dp(card.countdownSp), 0.01f, "the 4x1's number at 200 %")
        assertNear(14.018f, at200.dp(card.labelSp), 0.01f, "the 4x1's heading at 200 %")
        val arabicIndic = assertIs<StackedFit>(PrayerWidgetFit.choose(396f, 118f, false, "٥:٢٧", at200, Measured.arabicIndic), "the 4x1 in ar-EG at 200 %")
        assertNear(41.205f, at200.dp(arabicIndic.countdownSp), 0.01f, "the 4x1's number in ar-EG at 200 %")
        // At 130 % the number keeps its size at round 2's sizes (from 30 sp Android's 130 % draws an sp at
        // itself), so the heading keeps today's sp, 18.8 dp: the two would take 101.6 dp of 98. The number
        // shrinks to 49.4 dp beside it (A2 choice 3), above the floor, the 100 % card's 33.04.
        val at130Card = assertIs<StackedFit>(PrayerWidgetFit.choose(396f, 118f, false, "5:27", at130), "the 4x1 at 130 %")
        assertNear(49.429f, at130.dp(at130Card.countdownSp), 0.01f, "the 4x1's number at 130 %")
        // 232 x 80 and 326 x 93: even the stacked card's heading and number pass the card at round 2's sizes
        // (67.3 and 75.7 dp in 60 and 73 at 105 % by the line model). 326 x 93 shrinks its number to its
        // column at each size (39.1, 36.5 and 39.6 dp, above the single cell's 30, 30 and 38). 232 x 80 does
        // at 105 % (30.23 dp, the single cell's 30); at 130 % the column leaves 27.7 dp, under the single
        // cell's 30, and at 200 % its stacked card's least number no longer fits its room: the single cell's
        // card, as W6 drew it.
        val at105 = AndroidFontScale.curve(1.05f, api = 36)
        assertNear(30.233f, at105.dp(assertIs<StackedFit>(PrayerWidgetFit.choose(232f, 80f, false, "1:05", at105), "232 x 80 at 1.05").countdownSp), 0.01f)
        assertIs<TinyFit>(PrayerWidgetFit.choose(232f, 80f, false, "1:05", at130), "232 x 80 at 1.3")
        assertIs<TinyFit>(PrayerWidgetFit.choose(232f, 80f, false, "1:05", at200), "232 x 80 at 2")
        for ((scale, number) in listOf(at105 to 39.068f, at130 to 36.494f, at200 to 39.582f)) {
            val fit = assertIs<StackedFit>(PrayerWidgetFit.choose(326f, 93f, false, "5:27", scale), "326 x 93 at $scale")
            assertNear(number, scale.dp(fit.countdownSp), 0.01f, "326 x 93's number at $scale")
            assertFalse(fit.drawsClock, "326 x 93 at $scale")
        }
        // The 2x2 the D1 report shot, 148 x 195 in ar-EG: at 100 % its clock line drawn (the base's card); at
        // 130 % left out, its column 187.8 dp in 175 with Arabic-Indic digits, and drawn in Latin digits (152.7).
        assertTrue(assertIs<StackedFit>(PrayerWidgetFit.choose(148f, 195f, false, "١:٠٥", WidgetTextScale.Default, Measured.arabicIndic)).drawsClock)
        assertFalse(assertIs<StackedFit>(PrayerWidgetFit.choose(148f, 195f, false, "١:٠٥", at130, Measured.arabicIndic)).drawsClock)
        assertTrue(assertIs<StackedFit>(PrayerWidgetFit.choose(148f, 195f, false, "1:05", at130)).drawsClock)
        // The tall 2x2, 190 x 252, at 200 %: the clock line fits in Latin digits (201.8 dp in 232), not in
        // Arabic-Indic digits (248.7).
        assertTrue(assertIs<StackedFit>(PrayerWidgetFit.choose(190f, 252f, false, "1:05", at200)).drawsClock)
        assertFalse(assertIs<StackedFit>(PrayerWidgetFit.choose(190f, 252f, false, "١:٠٥", at200, Measured.arabicIndic)).drawsClock)
        // The 4x2s keep their list at 130 %, and the clock line under the number where it fits.
        for ((w, h) in listOf(396f to 170f, 396f to 252f)) {
            val wide = assertIs<TwoColumnFit>(PrayerWidgetFit.choose(w, h, false, "5:27", at130), "$w x $h")
            assertTrue(wide.drawsClock, "$w x $h")
        }
    }

    @Test
    fun aboveItTheStock4x1DrawsTheStackedCardItsNumberShrunkToItsColumn() {
        // A2 choice 3 on the launcher's own 4x1, 396 x 118 dp: at 130 and 150 % (Android 14's tables, which
        // Android 15 and 16 keep there) the heading keeps today's 14.02 sp, drawn at 18.81 and 22.01 dp, and
        // round 2's 51.92 dp number beside it would take the column to 101.6 and 106.0 dp of the card's 98.
        // The number shrinks to what the column leaves, 49.43 and 46.45 dp; the clock line is left out, and
        // the number stays above the floor, the 100 % card's 33.04 dp (the single cell's is 30).
        for (api in listOf(34, 36)) for ((fontScale, number) in listOf(1.3f to 49.429f, 1.5f to 46.451f)) {
            val scale = AndroidFontScale.curve(fontScale, api)
            assertStock4x1(scale, "5:27", CountdownLines.LineModel, number, floor = 33.04f, "api $api at $fontScale")
        }
        // The lines measured on emulator-5562: ar-EG (Arabic-Indic digits and the Arabic heading, 1.70 of
        // their size) and Bengali (1.47), under their longest heading's width ("Maghrib in"), at 130, 150
        // and 200 %. At 200 % the number had shrunk already in round 2, so the heading is at its 100 %
        // 14.02 dp, and the floor is the single cell's 38 dp.
        val at130 = AndroidFontScale.curve(1.3f, api = 36)
        val at150 = AndroidFontScale.curve(1.5f, api = 36)
        val at200 = AndroidFontScale.curve(2f, api = 36)
        for ((lines, text, numbers) in listOf(
            Triple(Measured.arabicIndicMaghrib, "٥:٢٧", listOf(36.677f, 33.658f, 41.205f)),
            Triple(Measured.bengaliMaghrib, "৫:২৭", listOf(44.806f, 41.813f, 49.295f)),
        )) {
            assertStock4x1(at130, text, lines, numbers[0], floor = 33.04f, "$text at 130 %")
            assertStock4x1(at150, text, lines, numbers[1], floor = 33.04f, "$text at 150 %")
            assertStock4x1(at200, text, lines, numbers[2], floor = 38f, "$text at 200 %")
        }
    }

    private fun assertStock4x1(scale: WidgetTextScale, text: String, lines: CountdownLines, number: Float, floor: Float, where: String) {
        val round = assertIs<StackedFit>(PrayerWidgetFit.roundTwoCard(396f, 118f, false, text, scale), where)
        assertTrue(Column.stacked(round, 396f, true, scale, lines, withClock = false) > 98f + TOLERANCE_DP, "$where: round 2's heading and number pass the card")
        val card = assertIs<StackedFit>(PrayerWidgetFit.choose(396f, 118f, false, text, scale, lines), where)
        assertFalse(card.drawsClock, "$where: the clock line")
        assertEquals(round.labelSp, card.labelSp, "$where: the heading keeps its size")
        assertNear(number, scale.dp(card.countdownSp), 0.01f, "$where: the number")
        val column = Column.stacked(card, 396f, true, scale, lines, withClock = false)
        assertTrue(column <= 98f + TOLERANCE_DP, "$where: the heading and the number take $column dp in 98")
        assertNear(floor, Shrunk.floor(396f, 118f, false, text, scale), 0.001f, "$where: the floor")
        assertTrue(scale.dp(card.countdownSp) >= floor, "$where: the number ${scale.dp(card.countdownSp)} dp, the floor $floor")
    }

    @Test
    fun aCellWhoseShrunkNumberWouldBeSmallerThanTheFloorKeepsTheSingleCellsCard() {
        // 233 x 80, a wide card on a launcher's single row of tall cells: at 130 and 150 % on Android's curves
        // and at a straight 130 % its stacked card's heading and number pass the card's 60 dp, and the column
        // would leave the number 27.7, 25.6 and 30.7 dp, under the single cell's own number there (30, 30
        // and 36.8 dp): the single cell's card, the short name over a larger number. At 105 % the column
        // leaves 30.23 dp, the single cell's 30: the stacked card.
        for (scale in listOf(AndroidFontScale.curve(1.3f, api = 36), AndroidFontScale.curve(1.5f, api = 36), WidgetTextScale.linear(1.3f))) {
            val round = assertIs<StackedFit>(PrayerWidgetFit.roundTwoCard(233f, 80f, false, "1:05", scale), "$scale")
            val number = Shrunk.number(round, 233f, 80f, scale, CountdownLines.LineModel)
            val single = PrayerWidgetFit.singleCell(233f, 80f, "1:05", scale)
            assertTrue(number < scale.dp(single.countdownSp), "$scale: the number would shrink to $number dp, the single cell's is ${scale.dp(single.countdownSp)}")
            assertEquals(single, PrayerWidgetFit.choose(233f, 80f, false, "1:05", scale), "$scale")
        }
        val at105 = AndroidFontScale.curve(1.05f, api = 36)
        val card = assertIs<StackedFit>(PrayerWidgetFit.choose(233f, 80f, false, "1:05", at105))
        assertNear(30.233f, at105.dp(card.countdownSp), 0.01f, "233 x 80 at 105 %")
        assertTrue(at105.dp(card.countdownSp) >= at105.dp(PrayerWidgetFit.singleCell(233f, 80f, "1:05", at105).countdownSp))
    }

    @Test
    fun everyCellOutsideTheShrunkGiveWayIsTheAsBuiltCardToTheBit() {
        // C4: every card at 100 % and below, and above it every cell that is not a stacked card a wide card
        // gave way to whose heading and number at round 2's sizes pass the card, is the one 4e978fdf9 drew,
        // its sizes to the bit, in every script's lines and below Android 10's bold widths. Those cells are
        // hashed as a marker, 7, as the scratch probe at 4e978fdf9 hashed them (a2/digests/base.txt), and
        // counted.
        val cells = FitSweep.cells + FitSweep.extraCells
        for ((name, scale) in FitSweep.scales) {
            val enlarged = name !in AT_MOST_DEFAULT
            for ((set, lineSets) in listOf("swept" to SWEPT_LINES, "plain" to LINES.drop(1))) {
                var hash = FNV_START
                var marked = 0
                for ((w, h) in cells) for (twelveHour in FitSweep.clocks) for (text in FitSweep.texts) for ((_, lines) in lineSets) {
                    val values = if (enlarged && shrinkCell(w, h, twelveHour, text, scale, lines, null)) {
                        marked++
                        intArrayOf(7)
                    } else {
                        FitSweep.bits(PrayerWidgetFit.choose(w, h, twelveHour, text, scale, lines))
                    }
                    for (v in values) hash = mix(hash, v)
                }
                assertEquals(AS_BUILT.getValue("$set|$name"), hash to marked, "$set lines at $name")
            }
        }
        for ((name, scale) in BELOW_ANDROID_TEN_NAMED) {
            var hash = FNV_START
            var marked = 0
            for ((w, h) in cells) for (twelveHour in FitSweep.clocks) for ((text, bold) in Measured.boldWidth) {
                val values = if (name !in AT_MOST_DEFAULT && shrinkCell(w, h, twelveHour, text, scale, CountdownLines.LineModel, bold)) {
                    marked++
                    intArrayOf(7)
                } else {
                    FitSweep.bits(PrayerWidgetFit.choose(w, h, twelveHour, text, scale, countdownWidthEm = bold))
                }
                for (v in values) hash = mix(hash, v)
            }
            assertEquals(AS_BUILT.getValue("bold|$name"), hash to marked, "bold widths at $name")
        }
    }

    /** Whether a wide card gave way to a stacked card whose heading and number at round 2's sizes pass the card: A2 choice 3's cells. */
    private fun shrinkCell(w: Float, h: Float, twelveHour: Boolean, text: String?, scale: WidgetTextScale, lines: CountdownLines, widthEm: Float?): Boolean {
        val round = PrayerWidgetFit.roundTwoCard(w, h, twelveHour, text, scale, widthEm)
        return w >= (if (twelveHour) 250f else 230f) && round is StackedFit &&
            Column.stacked(round, w, text != null, scale, lines, withClock = false) > h - 20f + TOLERANCE_DP
    }

    private fun mix(hash: Long, value: Int): Long {
        var h = hash
        var v = value
        repeat(4) {
            h = (h xor (v and 0xff).toLong()) * 0x100000001b3L
            v = v ushr 8
        }
        return h
    }

    @Test
    fun aColumnRoundTwoFittedExactlyKeepsItsClockLine() {
        // Round 2 shrinks a number to what its column leaves it, so the column with its clock line fills
        // the card exactly, and a float's rounding can put it a hair over. On Android 9 (every line within
        // the model there) the one-cell card Launcher3 gives a widget, 60 or 61 x 118 dp, at 200 %: its
        // column is 98.000015 dp in 98, and the clock line under the number is drawn, as the base drew it.
        for (w in listOf(60f, 61f)) {
            val card = assertIs<StackedFit>(PrayerWidgetFit.choose(w, 118f, false, "1:05", WidgetTextScale.linear(2f), countdownWidthEm = 1.99f), "$w x 118")
            assertTrue(card.drawsClock, "$w x 118 at 200 %")
        }
        // The same edge in a two-column block: 295 x 143 at Android's 140 %, its column 7.6e-6 dp over.
        val wide = assertIs<TwoColumnFit>(PrayerWidgetFit.choose(295f, 143f, false, "0:08", AndroidFontScale.curve(1.4f, api = 36)))
        assertTrue(wide.drawsClock, "295 x 143 at 1.4")
    }

    @Test
    fun aboveItAHeadingWiderThanItsCardIsCountedOnItsTwoLines() {
        // The heading's Text draws two lines at most, and a heading wider than the card wraps onto its
        // second. The 2x2 the review shot on emulator-5562, 190 x 252 dp at Android's 200 % with Maghrib
        // next: its stacked card draws the heading at 17 sp (29 dp) in 170 dp, the number at 72 sp (75.2 dp)
        // and the clock line at 22 sp (35 dp). "মাগরিব পর্যন্ত বাকি" is 8.002 em, 232 dp: two lines. Counted
        // on one the column was 216.6 dp of 232 and the clock line was drawn, cut through its digits;
        // counted on its two it is 259.2, and the clock line is left out.
        val at200 = AndroidFontScale.curve(2f, api = 36)
        val bengali = assertIs<StackedFit>(PrayerWidgetFit.choose(190f, 252f, false, "১:০৫", at200, Measured.bengaliMaghrib))
        assertEquals(17f, bengali.labelSp)
        assertEquals(72f, bengali.countdownSp)
        assertFalse(bengali.drawsClock, "bn 190 x 252 at 200 %")
        assertTrue(assertIs<StackedFit>(PrayerWidgetFit.choose(190f, 252f, false, "১:০৫", at200, Measured.bengali)).drawsClock, "on one line")
        // Arabic, its heading 6.214 em (180 dp) over Latin digits: 260.9 dp on two lines, left out too.
        assertFalse(assertIs<StackedFit>(PrayerWidgetFit.choose(190f, 252f, false, "0:43", at200, Measured.arabicMaghribLatinDigits)).drawsClock)
        // "Fajr in" is one line there: its clock line is drawn, as it was.
        assertTrue(assertIs<StackedFit>(PrayerWidgetFit.choose(190f, 252f, false, "0:43", at200, CountdownLines.LineModel.copy(headingWidthEm = 2.768f))).drawsClock)
        // At the default size nothing is counted: the same cells draw the base's card, the clock line too.
        for (lines in listOf(Measured.bengaliMaghrib, Measured.arabicMaghribLatinDigits)) {
            assertTrue(assertIs<StackedFit>(PrayerWidgetFit.choose(190f, 252f, false, "১:০৫", WidgetTextScale.Default, lines)).drawsClock)
        }
    }

    @Test
    fun aboveItAClockLineWiderThanItsCardIsLeftOut() {
        // The clock line draws one line, so one wider than its card would be drawn cut at its end. A 2x2
        // 168 x 230 dp at Android's 200 %: its number keeps 72 sp (75.2 dp, its 75.5 dp room), so the clock
        // line keeps 22 sp, 35 dp, where "12:58 PM" (4.242 em) is 148.5 dp in the card's 146: left out,
        // though its column (201.8 dp of 210) fits. "6:32 PM" (3.68 em, 128.8 dp) is whole: drawn.
        val at200 = AndroidFontScale.curve(2f, api = 36)
        val fajrIn = CountdownLines.LineModel.copy(headingWidthEm = 2.768f)
        val long = assertIs<StackedFit>(PrayerWidgetFit.choose(168f, 230f, true, "1:05", at200, fajrIn.copy(clockWidthEm = Measured.LATIN_12H_CLOCK)))
        assertEquals(72f, long.countdownSp)
        assertEquals(22f, long.clockSp)
        assertFalse(long.drawsClock, "12:58 PM in 168 x 230 at 200 %")
        assertTrue(assertIs<StackedFit>(PrayerWidgetFit.choose(168f, 230f, true, "1:05", at200, fajrIn.copy(clockWidthEm = Measured.SHORT_12H_CLOCK))).drawsClock)
        // At the default size nothing is measured: drawn, as the base drew it.
        assertTrue(assertIs<StackedFit>(PrayerWidgetFit.choose(168f, 230f, true, "1:05", WidgetTextScale.Default, fajrIn.copy(clockWidthEm = 9f))).drawsClock)
    }

    @Test
    fun belowAndroidTenALatinCountdownOfTenHoursKeepsTheTwoColumnBlockOfAndroidTen() {
        // Roboto Bold draws "12:34" 2.56 em wide, over the block's 2.51 em but within the 6 dp beside it
        // (102.4 dp in the 106.4 dp block at 40 sp): the number is whole in the block as it is, so on
        // Android 8 and 9 the card is the one from Android 10, its five or six rows too, at 100 % in every
        // cell. Only a measured number the block cannot hold with 2 dp to spare widens it (Bengali's 2.80 em).
        var twoColumn = 0
        for ((w, h) in FitSweep.cells + FitSweep.extraCells) for (twelveHour in FitSweep.clocks) {
            val tenNow = PrayerWidgetFit.choose(w, h, twelveHour, "12:34", WidgetTextScale.Default)
            if (tenNow !is TwoColumnFit) continue
            twoColumn++
            assertEquals(tenNow, PrayerWidgetFit.choose(w, h, twelveHour, "12:34", WidgetTextScale.Default, countdownWidthEm = 2.56f), "$w x $h, 12h $twelveHour")
            assertEquals(
                PrayerWidgetFit.card(w, h, twelveHour, "12:34", WidgetTextScale.Default, 9.674f, 1.39f),
                PrayerWidgetFit.card(w, h, twelveHour, "12:34", WidgetTextScale.Default, 9.674f, 1.39f, countdownWidthEm = 2.56f),
                "$w x $h, 12h $twelveHour, six rows",
            )
        }
        assertTrue(twoColumn > 50_000, "$twoColumn two-column cells")
        for ((w, h) in listOf(291f to 253f, 396f to 252f, 298f to 170f)) {
            val card = assertIs<TwoColumnFit>(PrayerWidgetFit.choose(w, h, false, "12:34", WidgetTextScale.Default, countdownWidthEm = 2.56f))
            assertNear(card.countdownSp * 2.51f + 6f, card.leftWidthDp, 0.001f, "$w x $h")
            assertTrue(card.countdownSp * 2.56f <= card.leftWidthDp - 2f, "$w x $h")
        }
    }

    @Test
    fun theSentenceIsTheSameWhicheverCardIsDrawnAndSaysTheClockTimeEvenWhereItsLineIsLeftOut() {
        // G6: the card's sentence is its own, the day's rows after it only on the two-column card, which is
        // drawn in exactly the base's cells; a card that leaves its clock line out still says the time.
        for ((name, scale) in FitSweep.scales) for ((linesName, lines) in LINES.take(2)) {
            val twoColumn = FitSweep.digestOver(FitSweep.cells + FitSweep.extraCells, scale) { w, h, t, x, s ->
                intArrayOf(if (PrayerWidgetFit.choose(w, h, t, x, s, lines) is TwoColumnFit) 1 else 0)
            }
            assertEquals(BASE_TWO_COLUMN.getValue(name), twoColumn, "$name, $linesName lines")
        }
        val content = content("en")
        val sentence = "Maghrib in 1 hour, 5 minutes, at 18:32"
        val stacked = StackedFit(51.92f, 14f, 17.65f, 5.19f, drawsClock = false)
        assertEquals(sentence, PrayerCardChoice(stacked, drawsSunrise = false).spoken(sentence, content, "en"))
        assertEquals(sentence, PrayerCardChoice(stacked.copy(drawsClock = true), drawsSunrise = false).spoken(sentence, content, "en"))
        val wide = TwoColumnFit(33f, 12.5f, 11.9f, 88.8f, 8f, 3.5f, 11f, drawsClock = false)
        assertEquals(
            PrayerCardChoice(wide.copy(drawsClock = true), drawsSunrise = false).spoken(sentence, content, "en"),
            PrayerCardChoice(wide, drawsSunrise = false).spoken(sentence, content, "en"),
        )
    }

    @Test
    fun sunriseIsDrawnInTheSameCellsAsInTheBaseWhateverTheLines() {
        // G7: the six-row rule applies only where the two-column card is drawn, and that card, its sizes and
        // its six rows are the base's at every size; a block that leaves its clock line out changes no row.
        for ((name, scale) in FitSweep.scales) for ((em, lines) in listOf(9.674f to LINES[0].second, 4.633f to Measured.arabicIndic, 9.35f to Measured.bengali, URDU_WIDEST to Measured.arabicLatinDigits)) {
            val box = if (em == URDU_WIDEST) 1.51f else 1.39f
            val six = FitSweep.digestOver(FitSweep.cells + FitSweep.extraCells, scale) { w, h, t, x, s ->
                val choice = PrayerWidgetFit.card(w, h, t, x, s, em, box, lines)
                val fit = choice.fit
                if (fit is TwoColumnFit) FitSweep.bits(fit.copy(drawsClock = true)) + (if (choice.drawsSunrise) 1 else 0) else intArrayOf(9)
            }
            assertEquals(BASE_SIX.getValue("$name|$em"), six, "$name: six rows of $em em")
        }
    }

    @Test
    fun belowAndroidTenEveryCountdownIsWholeAtEveryTextSize() {
        // H1: Android 8 and 9 draw the countdown's Medium weight bold, its digits wider than the model's
        // 0.56 em. Sized by its measured width there, the number fits its room at every text size those
        // phones offer, the stacked card's number 2 dp inside its width for the pixels' rounding.
        var checked = 0
        for (scale in BELOW_ANDROID_TEN_SCALES) for ((w, h) in FitSweep.cells + FitSweep.extraCells) for (twelveHour in FitSweep.clocks) {
            for ((text, bold) in Measured.boldWidth) {
                val fit = PrayerWidgetFit.choose(w, h, twelveHour, text, scale, countdownWidthEm = bold)
                val number = scale.dp(fit.countdownSp) * bold
                val where = "$scale: $w x $h, 12h $twelveHour, $text"
                val (room, floor) = when (fit) {
                    is StackedFit -> (w - 20f - 2f) to 24f
                    is TinyFit -> (w - 8f) to 14f
                    is TwoColumnFit -> (fit.leftWidthDp - 2f) to 22f
                    is StripFit -> (w * 0.5f) to 18f
                }
                // A number held at its least size in a room narrower than that is cut by design.
                if (fit.countdownSp <= floor && scale.dp(floor) * bold > room) continue
                checked++
                assertTrue(number <= room + 0.001f, "$where: the ${fit::class.simpleName}'s number takes $number dp of $room")
            }
        }
        assertTrue(checked > 1_000_000, "$checked countdowns")
    }

    @Test
    fun belowAndroidTenTheSmallWidgetsNumberNoLongerEndsInAnEllipsis() {
        // The Infinix report's side finding: on Android 9 a 2x2 about 140 dp wide drew "1:05" at 61.2 sp,
        // 1.96 em by the model, which Roboto Bold draws 1.99 em wide: 121.8 dp in its 120. Sized by its
        // bold width it is 59.3 sp, 118 dp, 2 dp inside its width.
        val before = assertIs<StackedFit>(PrayerWidgetFit.choose(140f, 250f, false, "1:05", WidgetTextScale.Default))
        assertNear(61.2245f, before.countdownSp, 0.001f)
        assertTrue(before.countdownSp * 1.99f > 120f)
        val after = assertIs<StackedFit>(PrayerWidgetFit.choose(140f, 250f, false, "1:05", WidgetTextScale.Default, countdownWidthEm = 1.99f))
        assertNear(118f / 1.99f, after.countdownSp, 0.001f)
        // A Bengali countdown of ten hours or more ("১২:৩৪", 2.80 em in bold) in the two-column card: its
        // block was 2.51 em wide and 6 dp more, 106.4 dp at 40 sp for a number 112 dp wide.
        val wide = assertIs<TwoColumnFit>(PrayerWidgetFit.choose(396f, 252f, false, "১২:৩৪", WidgetTextScale.Default, countdownWidthEm = 2.80f))
        assertTrue(wide.countdownSp * 2.80f <= wide.leftWidthDp - 2f, "${wide.countdownSp} sp in ${wide.leftWidthDp} dp")
        // Where the bold digits are narrower than the model (Arabic-Indic, 1.37 em against 1.96), the model
        // sizes the number as from Android 10, but for the stacked card's 2 dp.
        val narrow = PrayerWidgetFit.choose(70f, 60f, false, "١:٠٥", WidgetTextScale.Default, countdownWidthEm = 1.37f)
        assertEquals(PrayerWidgetFit.choose(70f, 60f, false, "١:٠٥", WidgetTextScale.Default), narrow)
    }

    @Test
    fun belowAndroidTenOnlyTheCountdownChangesAtTheDefaultSize() {
        // The owner's rule for the default size has the Android 8-9 countdown as its one exception: there the
        // number is sized by its bold width, and the texts beside it keep the sizes they are drawn at from
        // Android 10 (the devices step's Android 9 2x2 had its Bengali heading drawn about 11 % smaller with
        // the number). In every cell the card is the same kind, and its heading and clock line, the strip's
        // label and time, or the single cell's short name, are the ones from Android 10.
        var resized = 0
        var checked = 0
        for ((w, h) in FitSweep.cells + FitSweep.extraCells) for (twelveHour in FitSweep.clocks) for ((text, bold) in Measured.boldWidth) {
            val ten = PrayerWidgetFit.choose(w, h, twelveHour, text, WidgetTextScale.Default)
            val nine = PrayerWidgetFit.choose(w, h, twelveHour, text, WidgetTextScale.Default, countdownWidthEm = bold)
            val where = "$w x $h, 12h $twelveHour, $text"
            checked++
            if (nine.countdownSp != ten.countdownSp) resized++
            when (ten) {
                is StackedFit -> {
                    val fit = assertIs<StackedFit>(nine, where)
                    assertEquals(ten.labelSp to ten.clockSp, fit.labelSp to fit.clockSp, "$where: heading and clock line")
                }
                is TwoColumnFit -> {
                    val fit = assertIs<TwoColumnFit>(nine, where)
                    assertEquals(ten.labelSp to ten.clockSp, fit.labelSp to fit.clockSp, "$where: heading and clock line")
                }
                is StripFit -> assertEquals(ten.smallSp, assertIs<StripFit>(nine, where).smallSp, "$where: label and time")
                is TinyFit -> assertEquals(ten.labelSp, assertIs<TinyFit>(nine, where).labelSp, "$where: short name")
            }
        }
        assertTrue(resized > 10_000, "$resized of $checked countdowns resized")
    }

    // -- helpers -------------------------------------------------------------------------------

    private data class Case(val w: Float, val h: Float, val twelveHour: Boolean, val text: String?, val scale: WidgetTextScale, val lines: CountdownLines) {
        val number = text != null
        override fun toString() = "$scale: $w x $h, 12h $twelveHour, $text, $lines"
    }

    /** Every enlarged size, every cell (the extra ones too), clock and countdown, for each script's lines. */
    private fun sweep(block: (Case) -> Unit) {
        for ((_, scale) in FitSweep.enlarged) for ((w, h) in FitSweep.cells + FitSweep.extraCells) for (twelveHour in FitSweep.clocks) {
            for (text in FitSweep.texts) for ((_, lines) in SWEPT_LINES) block(Case(w, h, twelveHour, text, scale, lines))
        }
    }

    /** A countdown block's texts as the phone draws them, each on its line by its script ([CountdownLines]). */
    private object Column {
        fun listHeight(h: Float) = h - 2f * (if (h < 110f) 8f else 14f)

        /**
         * The heading as drawn at [size] dp in a room [room] dp wide: one line, or its two where it is wider
         * than the room less 2 dp for the pixels' rounding ([CountdownLines.headingWidthEm] 0: one line).
         */
        fun heading(lines: CountdownLines, size: Float, room: Float): Float =
            size * if (lines.headingWidthEm > 0f && lines.headingWidthEm * size > room - 2f) lines.headingTwoLinesEm else lines.headingEm

        /** Whether the card's clock line, one line, is whole in the block's or the card's width less 2 dp. */
        fun clockWhole(fit: PrayerCardFit, w: Float, scale: WidgetTextScale, lines: CountdownLines): Boolean = when (fit) {
            is StackedFit -> lines.clockWidthEm * scale.dp(fit.clockSp) <= w - 20f - 2f
            is TwoColumnFit -> lines.clockWidthEm * scale.dp(fit.clockSp) <= fit.leftWidthDp - 2f
            else -> true
        }

        /** Whether the card's heading is drawn on two lines. */
        fun wraps(fit: PrayerCardFit, w: Float, scale: WidgetTextScale, lines: CountdownLines): Boolean = when (fit) {
            is StackedFit -> heading(lines, scale.dp(fit.labelSp), w - 20f) > lines.headingEm * scale.dp(fit.labelSp)
            is TwoColumnFit -> heading(lines, scale.dp(fit.labelSp), fit.leftWidthDp) > lines.headingEm * scale.dp(fit.labelSp)
            else -> false
        }

        /** The stacked card in a cell [w] dp wide: the heading, a tenth of the number, the number, 0.6 of that tenth, the clock line. */
        fun stacked(fit: StackedFit, w: Float, number: Boolean, scale: WidgetTextScale, lines: CountdownLines, withClock: Boolean): Float {
            var column = heading(lines, scale.dp(fit.labelSp), w - 20f)
            if (number) column += fit.gapDp + lines.numberEm * scale.dp(fit.countdownSp)
            if (withClock) column += fit.gapDp * 0.6f + lines.clockEm * scale.dp(fit.clockSp)
            return column
        }

        /** The two-column card's block: the heading, 2 dp, the number, 2 dp, the clock line. */
        fun block(fit: TwoColumnFit, number: Boolean, scale: WidgetTextScale, lines: CountdownLines, withClock: Boolean): Float {
            var column = heading(lines, scale.dp(fit.labelSp), fit.leftWidthDp)
            if (number) column += 2f + lines.numberEm * scale.dp(fit.countdownSp)
            if (withClock) column += 2f + lines.clockEm * scale.dp(fit.clockSp)
            return column
        }
    }

    /**
     * Owner call A2, choice 3, for a stacked card a wide card gave way to whose heading and
     * number at round 2's sizes pass the card: the number as drawn that the column leaves beside the heading
     * at its size (on its two lines where it wraps), a tenth of the number between them and the number's
     * line by its script, never larger than round 2's; and the floor it must reach.
     */
    private object Shrunk {
        fun number(round: StackedFit, w: Float, h: Float, scale: WidgetTextScale, lines: CountdownLines): Float {
            val heading = Column.heading(lines, scale.dp(round.labelSp), w - 20f)
            val room = (h - 20f - heading) / (0.10f + lines.numberEm)
            return scale.dp(scale.sp(minOf(room, scale.dp(round.countdownSp))))
        }

        /** The larger of the 100 % card's number in the cell and the single cell's card's number at the phone's size. */
        fun floor(w: Float, h: Float, twelveHour: Boolean, text: String?, scale: WidgetTextScale): Float =
            maxOf(
                PrayerWidgetFit.roundTwoCard(w, h, twelveHour, text, WidgetTextScale.Default).countdownSp,
                scale.dp(PrayerWidgetFit.singleCell(w, h, text, scale).countdownSp),
            )
    }

    private fun content(tag: String): WidgetContent {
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
        )
    }

    private fun assertNear(expected: Float, actual: Float, tolerance: Float = 0.0001f, where: String = "") =
        assertTrue(abs(expected - actual) <= tolerance, "${if (where.isEmpty()) "" else "$where: "}expected $expected, was $actual")

    /**
     * The lines and widths measured on the emulators, in em of a text's size at 100 px: a line as the
     * widget's TextView lays it out (its font padding and, from Android 9, its fallback fonts' line
     * spacing), never counted shorter than the line model's 15/11, which Latin text and digits keep.
     * [WidgetCountdownFaces.lines] in the widget's own process on emulator-5562 (Android 16): an Arabic
     * or Urdu heading 1.70, Arabic-Indic digits 1.70, a Bengali heading and Bengali digits 1.47, Latin
     * within the model. On emulator-5564 (Android 9) every script's line is 1.34, within the model.
     */
    private object Measured {
        const val LINE = 15f / 11f

        /** An Arabic heading (Noto Naskh Arabic, 1.70 of its size on emulator-5562) over Latin digits. */
        val arabicLatinDigits = CountdownLines(1.70f, LINE, LINE)

        /** ar-EG: the Arabic heading over Arabic-Indic digits, which fall back to Noto Naskh Arabic, 1.70. */
        val arabicIndic = CountdownLines(1.70f, 1.70f, 1.70f)

        /** Bengali: Noto Sans Bengali, its heading and its digits 1.47 of their size. */
        val bengali = CountdownLines(1.47f, 1.47f, 1.47f)

        /**
         * The longest headings, "Maghrib in" and its kin, one line's width in em of their size in the bold
         * face (CoreText over emulator-5562's own font files, review-fit/swift): their Text draws two lines
         * at most, counted here at twice the line, as the widget's StaticLayout of two is never counted
         * shorter than the line model's two.
         */
        val maghribDans = CountdownLines.LineModel.copy(headingWidthEm = 6.156f)
        val arabicMaghribLatinDigits = arabicLatinDigits.copy(headingWidthEm = 6.214f)
        val arabicIndicMaghrib = arabicIndic.copy(headingWidthEm = 6.214f)
        val bengaliMaghrib = bengali.copy(headingWidthEm = 8.002f)

        /**
         * The 12-hour clock lines' widths in em of their size in the regular face (CoreText over the same
         * font files, fix-A/swift, each character in the face Android falls back to): "12:58 PM" 4.242,
         * "٣:٥٨ م" 2.274, "১২:৫৮ PM" 4.362; "6:32 PM" 3.680.
         */
        const val LATIN_12H_CLOCK = 4.242f
        const val ARABIC_INDIC_12H_CLOCK = 2.274f
        const val BENGALI_12H_CLOCK = 4.362f
        const val SHORT_12H_CLOCK = 3.680f

        /**
         * The countdowns' widths in Android 9's bold face (emulator-5564, 100 px; app_process, and
         * [WidgetCountdownFaces.widthEm] in the widget's process agrees): Roboto Bold, Noto Naskh Arabic UI
         * Bold, Noto Sans Bengali Bold.
         */
        val boldWidth = mapOf("0:08" to 1.99f, "1:05" to 1.99f, "12:34" to 2.56f, "١:٠٥" to 1.37f, "১২:৩৪" to 2.80f)
    }

    private companion object {
        val AT_MOST_DEFAULT = setOf("default", "linear 0.85", "linear 0.9", "linear 1")

        val LINES = listOf(
            "Latin" to CountdownLines.LineModel,
            "Arabic-Indic" to Measured.arabicIndic,
            "Arabic over Latin digits" to Measured.arabicLatinDigits,
            "Bengali" to Measured.bengali,
        )

        /**
         * Latin as the model counts it, then French's longest heading, and the Arabic-Indic and Bengali
         * lines under their longest headings, each over its 12-hour clock line's width.
         */
        val SWEPT_LINES = listOf(
            LINES[0],
            "French, Maghrib dans, 12 h" to Measured.maghribDans.copy(clockWidthEm = Measured.LATIN_12H_CLOCK),
            "Arabic-Indic, Maghrib, 12 h" to Measured.arabicIndicMaghrib.copy(clockWidthEm = Measured.ARABIC_INDIC_12H_CLOCK),
            "Bengali, Maghrib, 12 h" to Measured.bengaliMaghrib.copy(clockWidthEm = Measured.BENGALI_12H_CLOCK),
        )

        /** What a column may pass its height by and still fit: a float's rounding, as the fit allows it. */
        const val TOLERANCE_DP = 0.01f

        /** Android 9 scales text in a straight line: its four sizes, and twice the size, as adb can set it. */
        val BELOW_ANDROID_TEN_SCALES = listOf(0.85f, 1f, 1.15f, 1.3f, 2f).map { if (it == 1f) WidgetTextScale.Default else WidgetTextScale.linear(it) }

        const val URDU_WIDEST = 6.169f

        /** Android 9's sizes as [BELOW_ANDROID_TEN_SCALES], by the names the scratch probe at 4e978fdf9 gave them. */
        val BELOW_ANDROID_TEN_NAMED = listOf("linear 0.85" to WidgetTextScale.linear(0.85f), "default" to WidgetTextScale.Default) +
            listOf(1.15f, 1.3f, 2f).map { "linear $it" to WidgetTextScale.linear(it) }

        const val FNV_START = -0x340d631b7bdddcdbL

        /**
         * choose() as built at 4e978fdf9 (fix/widgets-1.8.0), captured by a scratch probe in a worktree at it
         * (a2/digests/base.txt): FNV-1a over every cell (the extra ones too), clock, countdown and line set, in
         * that order, A2 choice 3's cells above the default size hashed as 7; with the number of those cells.
         * "swept" is [SWEPT_LINES], "plain" the other three of [LINES], "bold" Android 9's bold widths.
         */
        val AS_BUILT = mapOf(
            "swept|default" to (5027959519175923525L to 0),
            "plain|default" to (-2717963600676656463L to 0),
            "swept|linear 0.85" to (5027959519175923525L to 0),
            "plain|linear 0.85" to (-2717963600676656463L to 0),
            "swept|linear 0.9" to (5027959519175923525L to 0),
            "plain|linear 0.9" to (-2717963600676656463L to 0),
            "swept|linear 1" to (5027959519175923525L to 0),
            "plain|linear 1" to (-2717963600676656463L to 0),
            "swept|linear 1.15" to (-2213291574138069679L to 221_640),
            "plain|linear 1.15" to (-6033812040189495161L to 182_505),
            "swept|linear 1.3" to (-5947479825328247015L to 300_020),
            "plain|linear 1.3" to (7444530516701886562L to 294_645),
            "swept|linear 1.5" to (2170795182796472637L to 321_366),
            "plain|linear 1.5" to (4620584511621777474L to 328_761),
            "swept|linear 2" to (2572124447246985229L to 199_054),
            "plain|linear 2" to (-2377130949462369900L to 241_254),
            "swept|api36 1.05" to (-2447077656679213159L to 44_500),
            "plain|api36 1.05" to (-4604066968625898674L to 33_375),
            "swept|api36 1.1" to (33822426066841825L to 106_100),
            "plain|api36 1.1" to (8123867132270700800L to 79_575),
            "swept|api36 1.15" to (-5758414577438057679L to 181_520),
            "plain|api36 1.15" to (-6293412958588386882L to 136_140),
            "swept|api36 1.2" to (6441787144936959965L to 247_080),
            "plain|api36 1.2" to (-5778374590532739762L to 185_310),
            "swept|api36 1.25" to (-341813382629881355L to 331_920),
            "plain|api36 1.25" to (-762634316165357518L to 248_940),
            "swept|api36 1.3" to (2445138443056757729L to 383_000),
            "plain|api36 1.3" to (-3211244702031600502L to 287_250),
            "swept|api36 1.4" to (-3285807075752243363L to 438_660),
            "plain|api36 1.4" to (4253598544634028514L to 328_995),
            "swept|api36 1.5" to (-3836246527716629915L to 455_500),
            "plain|api36 1.5" to (7024857291829702700L to 341_625),
            "swept|api36 1.65" to (-3532780822547653811L to 364_500),
            "plain|api36 1.65" to (-8813128960992991946L to 367_565),
            "swept|api36 1.8" to (4011296192650541491L to 390_545),
            "plain|api36 1.8" to (4264871427738144015L to 393_795),
            "swept|api36 1.9" to (-3820845066611909685L to 410_995),
            "plain|api36 1.9" to (-3397171854532704729L to 417_065),
            "swept|api36 2.0" to (-7448284601543547879L to 419_230),
            "plain|api36 2.0" to (-1736009841117462355L to 441_255),
            "swept|api34 1.2" to (-4699883235319657867L to 266_360),
            "plain|api34 1.2" to (-1759788377968362170L to 199_770),
            "swept|api34 1.25" to (-499472902343601083L to 331_920),
            "plain|api34 1.25" to (2049439022870150038L to 248_940),
            "bold|linear 0.85" to (-3514689225066511420L to 0),
            "bold|default" to (-3514689225066511420L to 0),
            "bold|linear 1.15" to (-3519602058605490099L to 49_985),
            "bold|linear 1.3" to (6465432640250723557L to 51_795),
            "bold|linear 2.0" to (9073364328870453881L to 0),
        )

        /** The base's choose at the default size and below over [FitSweep.cells], and over [FitSweep.extraCells]. */
        const val BASE_CHOOSE = 7677424984103952717L
        const val BASE_CHOOSE_EXTRA = -8400658496819002135L

        /** The base's card with Show sunrise on, by each language's widest row in em (its box 1.39 em, 1.51 for Urdu), at the default size and below. */
        val BASE_CARD = mapOf(
            9.674f to 3921444041610786617L,
            11.671f to -21931145454878551L,
            9.06f to 2198200457927756897L,
            9.35f to 7047759721779735085L,
            4.633f to -4155307270632790219L,
            6.169f to -3472515681546470683L,
        )

        /** The base's two-column cards and whether each draws Sunrise, every other card as one number, by text size and widest row. */
        val BASE_SIX = mapOf(
            "default|9.674" to -2549468155339333967L,
            "default|9.35" to 1142893695750528965L,
            "default|4.633" to 6489183274349501693L,
            "default|6.169" to -835484497874033747L,
            "linear 0.85|9.674" to -2549468155339333967L,
            "linear 0.85|9.35" to 1142893695750528965L,
            "linear 0.85|4.633" to 6489183274349501693L,
            "linear 0.85|6.169" to -835484497874033747L,
            "linear 0.9|9.674" to -2549468155339333967L,
            "linear 0.9|9.35" to 1142893695750528965L,
            "linear 0.9|4.633" to 6489183274349501693L,
            "linear 0.9|6.169" to -835484497874033747L,
            "linear 1|9.674" to -2549468155339333967L,
            "linear 1|9.35" to 1142893695750528965L,
            "linear 1|4.633" to 6489183274349501693L,
            "linear 1|6.169" to -835484497874033747L,
            "linear 1.15|9.674" to -7244723085891664888L,
            "linear 1.15|9.35" to 6332451470365953272L,
            "linear 1.15|4.633" to -1257045727552566096L,
            "linear 1.15|6.169" to 6916166671167501928L,
            "linear 1.3|9.674" to 1498497317928502610L,
            "linear 1.3|9.35" to -6217481175207900378L,
            "linear 1.3|4.633" to -2367508910756317070L,
            "linear 1.3|6.169" to 6656334946167394030L,
            "linear 1.5|9.674" to -4097621210052477307L,
            "linear 1.5|9.35" to -8165555749552046267L,
            "linear 1.5|4.633" to 2366925940509216845L,
            "linear 1.5|6.169" to 1853383267363905292L,
            "linear 2|9.674" to -7765110506085530638L,
            "linear 2|9.35" to -599585819391017766L,
            "linear 2|4.633" to -3127649845240721702L,
            "linear 2|6.169" to 8607275029216867962L,
            "api36 1.05|9.674" to 4071298535313576252L,
            "api36 1.05|9.35" to 3126318676986701484L,
            "api36 1.05|4.633" to 2921308690992829792L,
            "api36 1.05|6.169" to 2677196861949101424L,
            "api36 1.1|9.674" to 3627597255198121559L,
            "api36 1.1|9.35" to -3588549509573375449L,
            "api36 1.1|4.633" to 2286253823421766835L,
            "api36 1.1|6.169" to -7500834729723530433L,
            "api36 1.15|9.674" to 4602231446084755589L,
            "api36 1.15|9.35" to -3252627453505520875L,
            "api36 1.15|4.633" to -1309730255572905955L,
            "api36 1.15|6.169" to 6439376319968787573L,
            "api36 1.2|9.674" to -8989870103633570295L,
            "api36 1.2|9.35" to -4883410213268497431L,
            "api36 1.2|4.633" to -4821964972152673615L,
            "api36 1.2|6.169" to -6672853560941869559L,
            "api36 1.25|9.674" to 2437101841086207021L,
            "api36 1.25|9.35" to 2078466209051960789L,
            "api36 1.25|4.633" to 3765206458651194965L,
            "api36 1.25|6.169" to -1176093487887828079L,
            "api36 1.3|9.674" to 2962683165855245585L,
            "api36 1.3|9.35" to 7214534685145304001L,
            "api36 1.3|4.633" to -2672049690142415791L,
            "api36 1.3|6.169" to -704973199033278515L,
            "api36 1.4|9.674" to -7871970561747353949L,
            "api36 1.4|9.35" to -903758516602867029L,
            "api36 1.4|4.633" to -3683985418041688645L,
            "api36 1.4|6.169" to -4194312414819112397L,
            "api36 1.5|9.674" to -6918413790588161407L,
            "api36 1.5|9.35" to -128280095210863103L,
            "api36 1.5|4.633" to 4970181215247134041L,
            "api36 1.5|6.169" to 368050125169935669L,
            "api36 1.65|9.674" to 8685724575290021447L,
            "api36 1.65|9.35" to -8886635220366925817L,
            "api36 1.65|4.633" to 7929849559665373643L,
            "api36 1.65|6.169" to -2739527581316946637L,
            "api36 1.8|9.674" to -6457268514672361368L,
            "api36 1.8|9.35" to -7280696313678573040L,
            "api36 1.8|4.633" to -3050058980722853168L,
            "api36 1.8|6.169" to -8654295811179535336L,
            "api36 1.9|9.674" to -4908625955906753669L,
            "api36 1.9|9.35" to -2356501510035955349L,
            "api36 1.9|4.633" to 4679201346941761355L,
            "api36 1.9|6.169" to -8898366383823632857L,
            "api36 2.0|9.674" to -8570300323161628712L,
            "api36 2.0|9.35" to 1141605043061949256L,
            "api36 2.0|4.633" to -3266301407145447540L,
            "api36 2.0|6.169" to 3405705321912009324L,
            "api34 1.2|9.674" to -8915076481295616071L,
            "api34 1.2|9.35" to 4226415336783962617L,
            "api34 1.2|4.633" to 6201345251321712241L,
            "api34 1.2|6.169" to 670593986876322741L,
            "api34 1.25|9.674" to 4359701340329402949L,
            "api34 1.25|9.35" to -5407521073213126067L,
            "api34 1.25|4.633" to 496619921094304701L,
            "api34 1.25|6.169" to 6951801577313710257L,
        )

        /** Which of the base's cards are two-column ones, by text size. */
        val BASE_TWO_COLUMN = mapOf(
            "default" to -316041695712598091L,
            "linear 0.85" to -316041695712598091L,
            "linear 0.9" to -316041695712598091L,
            "linear 1" to -316041695712598091L,
            "linear 1.15" to -1109987174249682844L,
            "linear 1.3" to -6998870514541987676L,
            "linear 1.5" to 1590004018452648100L,
            "linear 2" to -2964517781260786940L,
            "api36 1.05" to -3882720969945179932L,
            "api36 1.1" to -1605330327217337916L,
            "api36 1.15" to -5322598188702822091L,
            "api36 1.2" to 4632565071499584149L,
            "api36 1.25" to -5020755749644249867L,
            "api36 1.3" to 1756185924616328213L,
            "api36 1.4" to 6980248156813640772L,
            "api36 1.5" to 2228814250407785316L,
            "api36 1.65" to 6864337855663094340L,
            "api36 1.8" to -7060532092692193884L,
            "api36 1.9" to -9136395447421509692L,
            "api36 2.0" to -7520724101105212156L,
            "api34 1.2" to 2418435708785506581L,
            "api34 1.25" to -5020755749644249867L,
        )

        /** Round 2's choose before W6 (309f82e38 with the give-way calling stacked() ungated), over [FitSweep.cells] and over [FitSweep.extraCells]. */
        val ROUND_TWO = mapOf(
            "default" to (7677424984103952717L to -8400658496819002135L),
            "linear 0.85" to (7677424984103952717L to -8400658496819002135L),
            "linear 0.9" to (7677424984103952717L to -8400658496819002135L),
            "linear 1" to (7677424984103952717L to -8400658496819002135L),
            "linear 1.15" to (-1298604615225700603L to -7210084746948637515L),
            "linear 1.3" to (1271883858016333227L to 7473260969131589955L),
            "linear 1.5" to (-8441819227485361979L to -7370234202701107331L),
            "linear 2" to (-5791945830269500109L to 2310040971280746302L),
            "api36 1.05" to (6623787694696837673L to -6810611879873276808L),
            "api36 1.1" to (6777967131590999549L to -1259882923042997931L),
            "api36 1.15" to (-8675470460771644039L to -4298146582150104852L),
            "api36 1.2" to (994724563764525549L to 8522246768672077096L),
            "api36 1.25" to (-7480396958926228975L to -8528405400165467839L),
            "api36 1.3" to (3405213457156137097L to -7602567224674603220L),
            "api36 1.4" to (6292655455467744845L to -7223504545335998228L),
            "api36 1.5" to (7971986058570326201L to 1726845870377624314L),
            "api36 1.65" to (-2459756311525317255L to -5214374946984576320L),
            "api36 1.8" to (-224380170803361052L to -5431091438379375192L),
            "api36 1.9" to (5554647935704242658L to -1435450255024615541L),
            "api36 2.0" to (6669338436297160293L to 3855463314433369676L),
            "api34 1.2" to (3912274658173700645L to -5942927142590207272L),
            "api34 1.25" to (2300098448493672365L to -304825320253017007L),
        )
    }
}

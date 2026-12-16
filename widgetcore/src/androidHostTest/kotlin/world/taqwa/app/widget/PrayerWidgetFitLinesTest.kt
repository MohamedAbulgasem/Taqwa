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
 * text size and below every card is the base's (309f82e38) to the bit, from Android 10 on, as choose()
 * and card() give it; the widget then passes it through PrayerWidgetFit.keptWhole, which changes a card
 * there only where a line taller than the line model or a heading on two lines would cut its time under
 * the number as measured (the keptWhole tests below).
 *
 * The digests are [FitSweep]'s, captured by a scratch probe in a worktree at 309f82e38 ([BASE_CHOOSE]
 * and the others), and at 309f82e38 with W6's gate taken out of `choose()`, the give-way calling
 * `stacked()` as round 2 did ([ROUND_TWO]); [AS_BUILT] by a probe at 4e978fdf9, fix/widgets-1.8.0.
 */
class PrayerWidgetFitLinesTest {

    @Test
    fun atTheDefaultSizeAndBelowEveryCardIsTheBasesWhateverItsLines() {
        // choose() and card(), before the widget's keptWhole step, which the keptWhole tests below hold.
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
        // In choose()'s card; keptWhole may then leave a clock line out where it would be drawn cut.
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

    @Test
    fun atTheDefaultSizeAPersianBlockKeepsTheTimeUnderItsNumberWhole() {
        // emulator-5572 (Android 16, Pixel launcher): the Persian 4x2 dragged to one row, 339 x 93 dp. Round 2's
        // card draws a 26.04 sp number in a block 77 dp tall, by the line model; drawn in Noto Naskh Arabic, the
        // heading, the number and the clock line are 1.70 of their size, and the clock's digits reach 1.08 of
        // its size below its line's top: 81.6 dp, so only the tops of the time's digits showed. Kept whole,
        // the number is what the column leaves it beside the heading and the clock line, 23.3 sp, every other
        // size its own. These lines leave the number's ink unmeasured, at its line; the lines measured on screen keep
        // its own size, its box ending under its ink (aKeptWholeBlockSetsItsTimeUnderItsNumberAsALatinBlockDoes).
        val base = assertIs<TwoColumnFit>(PrayerWidgetFit.choose(339f, 93f, false, "۱:۲۲", WidgetTextScale.Default, Measured.persian))
        assertTrue(Column.blockToTheClocksInk(base, Measured.persian) > 77f + TOLERANCE_DP, "the base card's clock line is cut")
        val kept = assertIs<TwoColumnFit>(keptWhole(339f, 93f, "۱:۲۲", Measured.persian))
        assertNear((77f - 12f * 1.70f - 4f - 12f * 1.08f) / 1.70f, kept.countdownSp, 0.001f, "339 x 93")
        assertEquals(base.copy(countdownSp = kept.countdownSp, clockBoxDp = kept.clockBoxDp), kept, "339 x 93: the number alone changes, and the clock line's box")
        assertTrue(kept.drawsClock)
        // The stock 4x1, 396 x 118: the number 33.04 sp by the line model, 30.41 kept whole.
        val stock = assertIs<TwoColumnFit>(keptWhole(396f, 118f, "۱:۲۲", Measured.persian))
        assertNear(30.406f, stock.countdownSp, 0.01f, "396 x 118")
        assertTrue(stock.drawsClock)
        // A Pixel's 2x2, 190 x 196: the stacked card's 72 sp number, its column 186.6 dp to the clock's ink in
        // 176, shrinks to 66.3 sp, the gap above it a tenth of it, its heading and clock line at their sizes.
        val square = assertIs<StackedFit>(PrayerWidgetFit.choose(190f, 196f, false, "۱:۲۲", WidgetTextScale.Default, Measured.persian))
        assertEquals(72f, square.countdownSp)
        val squareKept = assertIs<StackedFit>(keptWhole(190f, 196f, "۱:۲۲", Measured.persian))
        assertNear((176f - 17f * 1.70f - 22f * 1.08f) / 1.86f, squareKept.countdownSp, 0.001f, "190 x 196")
        assertEquals(square.copy(countdownSp = squareKept.countdownSp, gapDp = squareKept.countdownSp * 0.10f, clockBoxDp = squareKept.clockBoxDp), squareKept)
        // The 4x2 the in-app picture stands for, 333 x 178, draws its block whole: the base's card.
        assertEquals(PrayerWidgetFit.choose(333f, 178f, false, "۱:۲۲", WidgetTextScale.Default), keptWhole(333f, 178f, "۱:۲۲", Measured.persian))
        // The 2x2 the D1 report shot in ar-EG at 100 %, 148 x 195: its column passes its 175 dp by 13 dp, all
        // of it under the clock's digits, which stay whole. The base's card, as the owner's answer has it.
        val d1 = PrayerWidgetFit.choose(148f, 195f, false, "١:٠٥", WidgetTextScale.Default, Measured.arabicIndicInk)
        assertEquals(d1, keptWhole(148f, 195f, "١:٠٥", Measured.arabicIndicInk))
    }

    @Test
    fun atTheDefaultSizeAnArabicHeadingOnTwoLinesLeavesTheClockLineOutRatherThanCutIt() {
        // emulator-5572, ar-EG, the same one-row cell: "متبقٍّ على العشاء" wraps in the 71.4 dp block, and its
        // two lines left the clock line no room at all. Beside the heading and the clock line the number would be
        // under the card's least 22 sp: the clock line is left out, as above the default size, and the number is
        // what the column leaves it beside the heading. These lines leave the number's ink at its line, so it is
        // 20.1 sp; the next test holds the number by its digits' ink as the phone measures it.
        val lines = Measured.arabicIndicMaghrib.copy(clockInkEm = Measured.NASKH_DIGITS_INK)
        val kept = assertIs<TwoColumnFit>(keptWhole(339f, 93f, "١:١٧", lines))
        assertFalse(kept.drawsClock)
        assertNear((77f - 2f * 12f * 1.70f - 2f) / 1.70f, kept.countdownSp, 0.001f, "339 x 93")
        assertTrue(Column.blockToTheClocksInk(kept, lines) <= 77f + TOLERANCE_DP)
    }

    @Test
    fun aBlockThatLeavesItsClockLineOutDrawsItsNumberAsLargeAsItsInkFits() {
        // emulator-5572 (Android 16, Pixel launcher), ar-EG, Maghrib next in an hour and 14 minutes, the 4x2 dragged to one row,
        // 339.2 x 93.07 dp (5 December 2026). The heading wraps and the clock line is left out, so the number is the
        // block's last line: Noto Naskh Arabic's line is 1.70 of its size, while the Arabic-Indic digits' ink ends 1.14
        // of it below the line's top, as WidgetCountdownFaces measured them in the widget's own process. Counted by its
        // line the number was 20.2 sp (build 6), much smaller than 1.8.0's 26.06 sp, which the phone drew whole with
        // its time clipped away under it. Counted by its ink it keeps the base card's 26.06 sp, the largest whose ink
        // the column holds under the heading being 30.1 sp, never more than the base's.
        val (w, h) = 339.2f to 93.06667f
        val inside = h - 16f
        val lines = Measured.arabicIndicOnScreen
        val choice = PrayerWidgetFit.card(w, h, false, "١:١٤", WidgetTextScale.Default, null, lines = lines)
        val base = assertIs<TwoColumnFit>(choice.fit)
        assertNear(26.0587f, base.countdownSp, 0.001f, "the base card's number")
        assertTrue(Column.wrapsAsDrawn(base, w, WidgetTextScale.Default, lines), "the heading wraps")
        val kept = assertIs<TwoColumnFit>(PrayerWidgetFit.keptWhole(choice, w, h, "١:١٤", WidgetTextScale.Default, lines).fit)
        assertFalse(kept.drawsClock, "the clock line left out")
        assertEquals(base.countdownSp, kept.countdownSp, "the base card's number")
        val heading = 2f * 12f * 1.70f
        assertNear((inside - heading - 2f) / 1.14f, 30.058f, 0.01f, "the most its ink would allow")
        assertTrue(heading + 2f + 1.14f * kept.countdownSp <= inside + TOLERANCE_DP, "its ink whole")
        assertTrue(heading + 2f + 1.70f * kept.countdownSp > inside, "its line passes the block, its ink does not")
        assertTrue(Column.blockToTheClocksInk(kept, lines) <= inside + TOLERANCE_DP)
        // Where the column holds less ink than the base's number, the number is what it holds: the same lines in a
        // shorter block, 339.2 x 84, whose base number of 23.5 sp leaves its ink 22.1 sp under the heading.
        val short = PrayerWidgetFit.card(w, 84f, false, "١:١٤", WidgetTextScale.Default, null, lines = lines)
        val shortKept = assertIs<TwoColumnFit>(PrayerWidgetFit.keptWhole(short, w, 84f, "١:١٤", WidgetTextScale.Default, lines).fit)
        assertFalse(shortKept.drawsClock)
        assertTrue(shortKept.countdownSp < short.fit.countdownSp)
        assertNear(68f - heading - 2f, 1.14f * shortKept.countdownSp, 0.01f, "84 dp: the number's ink fills the block")
        // At 85 % the heading, 0.85 of 12 sp, keeps one line in the block, which is whole as drawn: the base's card,
        // its clock line drawn, as build 6 had it.
        for (scale in listOf(WidgetTextScale.linear(0.85f), AndroidFontScale.curve(0.85f, api = 36))) {
            val small = PrayerWidgetFit.card(w, h, false, "١:١٤", scale, null, lines = lines)
            assertTrue((small.fit as TwoColumnFit).drawsClock)
            assertEquals(small, PrayerWidgetFit.keptWhole(small, w, h, "١:١٤", scale, lines), "$scale")
        }
        // French and Malay, whose headings wrap there too, keep the base card's 26.04 sp number, as since build 6.
        for (latin in listOf(Measured.frenchMaghrib, Measured.malayMaghrib)) {
            val card = PrayerWidgetFit.card(339f, 93f, false, "1:04", WidgetTextScale.Default, null, lines = latin.copy(numberInkEm = Measured.LATIN_DIGITS_INK))
            val latinKept = assertIs<TwoColumnFit>(PrayerWidgetFit.keptWhole(card, 339f, 93f, "1:04", WidgetTextScale.Default, latin.copy(numberInkEm = Measured.LATIN_DIGITS_INK)).fit)
            assertFalse(latinKept.drawsClock)
            assertNear(26.04f, latinKept.countdownSp, 0.01f)
        }
    }

    @Test
    fun aStackedCardWhoseNumberItsTextViewWouldEllipsizeDrawsItAsLargeAsItIsWholeAndEveryOtherCardIsItsOwn() {
        // Build 7 finding 2, older than this branch (the released 1.8.0 drew it too): where the stacked card's number is
        // sized by its width, round 2's model fills the width inside the card's padding exactly, and the TextView, as wide
        // as its text rounded up to a whole pixel, drew it ellipsized on emulator-5572's Pixel launcher at density 560
        // (78 x 104 and 78 x 224 dp) and 720 (137.3 x 166.7, 137.3 x 258, 60.7 x 166.7, 60.7 x 258). The widget now
        // measures the number in its own process at its size (WidgetCountdownFaces.width). Here the width is a model,
        // the model's em times a ratio around Roboto Medium's own (its digits a little narrower or wider than 0.56 em at
        // different sizes, as the pixels round them), at three densities: a card whose number is whole is the card
        // without the measure to the bit, and a stacked card whose number is not draws it at the largest size that is
        // whole, the gap a tenth of it and every other size its own. The pinned digests are choose() without the measure
        // and do not move.
        val cells = FitSweep.cells.filter { (w, _) -> w < 230f } + FitSweep.extraCells
        val scales = FitSweep.scales.filter { (name, _) -> name in setOf("default", "linear 0.85", "api36 1.3", "api36 2") }
        var changed = 0
        var whole = 0
        for (density in listOf(2.625f, 3.5f, 4.5f)) for (ratio in listOf(0.996f, 1.004f)) for ((name, scale) in scales) {
            for ((w, h) in cells) for (twelveHour in FitSweep.clocks) for (text in listOf("0:08", "1:05", "12:34", "١:٠٥")) {
                val width = CountdownWidth(density) { px -> PrayerWidgetFit.countdownEm(text) * ratio * px }
                val before = PrayerWidgetFit.choose(w, h, twelveHour, text, scale)
                val now = PrayerWidgetFit.choose(w, h, twelveHour, text, scale, countdownWidth = width)
                val where = "$w x $h, $text, ratio $ratio at density $density, $name"
                if (before !is StackedFit || width.wholeIn(scale.drawn(before.countdownSp), w, 10f)) {
                    whole++
                    assertEquals(before, now, "$where: its number is whole, the card its own")
                    continue
                }
                changed++
                val drawn = assertIs<StackedFit>(now, where)
                assertTrue(drawn.countdownSp < before.countdownSp, "$where: smaller")
                assertTrue(width.wholeIn(scale.drawn(drawn.countdownSp), w, 10f), "$where: whole")
                assertFalse(width.wholeIn(scale.drawn(drawn.countdownSp) + 0.02f, w, 10f), "$where: as large as it is whole")
                assertEquals(before.copy(countdownSp = drawn.countdownSp, gapDp = scale.dp(drawn.countdownSp) * 0.10f), drawn, "$where: every other size its own")
            }
        }
        assertTrue(changed > 0 && whole > changed, "changed $changed, whole $whole")
        // With no measure, as in the pinned digests, every card is the model's.
        assertEquals(PrayerWidgetFit.choose(78f, 104f, false, "1:05", WidgetTextScale.Default), PrayerWidgetFit.choose(78f, 104f, false, "1:05", WidgetTextScale.Default, countdownWidth = null))
        // A one-pixel overflow is enough: 78 x 104 at density 3.5 has 203 px inside its padding (273 - 2 x 35); round 2's
        // number, 58 / 1.96 dp, 203 px wide by the model, is 204 with one pixel more, and is drawn at 202 px wide, 0.15 dp smaller.
        val onePixelOver = CountdownWidth(3.5f) { px -> PrayerWidgetFit.countdownEm("1:05") * px + 1f }
        val model = assertIs<StackedFit>(PrayerWidgetFit.choose(78f, 104f, false, "1:05", WidgetTextScale.Default))
        val kept = assertIs<StackedFit>(PrayerWidgetFit.choose(78f, 104f, false, "1:05", WidgetTextScale.Default, countdownWidth = onePixelOver))
        assertNear(58f / 1.96f, model.countdownSp, 0.001f, "the model's number")
        assertNear(202f / 3.5f / 1.96f, kept.countdownSp, 0.001f, "the largest whole number")
        assertNear(kept.countdownSp * 0.10f, kept.gapDp, 0.0001f, "the gap a tenth of it")
    }

    @Test
    fun anArabicScriptCardBoxesItsNumberWhereALatinCardInTheSameCellDrawsItsOwnLines() {
        // Build 7's UI check (emulator-5556, Android 16, Pixel launcher, 5 December 2026): an English, French or Malay card
        // drawn on a widget whose last card was Persian, ar-EG or Urdu kept that card's boxes, 378 and 115 px tall in the
        // 2x2 where a fresh card's lines are 360 and 111, so its heading and number sat about 3 dp higher and its time
        // 1.9 dp lower; the one-row card moved about 0.8 dp. The fit was the same either way: a block's sizes depend only
        // on its own lines. This holds the two cards the launcher met, a boxed Arabic-script card and a Latin card at its
        // lines' own height in the same cell. How the widget draws a box so that a launcher cannot keep it on the next
        // card's TextView, on every Android version, is held where the widget draws it, in androidApp's
        // BlockLineLauncherTest, with Glance's own RemoteViews.
        val cells = listOf(161.6f to 202.13333f, 339.2f to 93.06667f)
        val earlier = listOf("fa" to (Measured.persianOnScreen to "۱:۱۴"), "ar-EG" to (Measured.arabicIndicOnScreen to "١:١٤"), "ur-IN" to (Measured.urduOnScreen to "۱:۱۴"))
        val latin = listOf("en" to Measured.englishOnScreen, "fr" to Measured.frenchOnScreen, "ms" to Measured.englishOnScreen.copy(headingWidthEm = 6.748f))
        for ((w, h) in cells) for ((before, pair) in earlier) for ((after, lines) in latin) {
            val (beforeLines, beforeText) = pair
            val beforeCard = PrayerWidgetFit.keptWhole(
                PrayerWidgetFit.card(w, h, false, beforeText, WidgetTextScale.Default, null, lines = beforeLines), w, h, beforeText, WidgetTextScale.Default, beforeLines,
            ).fit
            val latinCard = PrayerWidgetFit.keptWhole(
                PrayerWidgetFit.card(w, h, false, "1:04", WidgetTextScale.Default, null, lines = lines), w, h, "1:04", WidgetTextScale.Default, lines,
            ).fit
            val where = "$before then $after in $w x $h"
            assertTrue(beforeCard.numberHeightOrNull() is LineHeight.Box, "$where: the earlier card boxes its number")
            if (h > 150f) assertEquals(LineHeight.OwnLine to LineHeight.OwnLine, latinCard.lineHeights(), "$where: the Latin 2x2's lines are their own")
        }
    }

    private fun PrayerCardFit.lineHeights(): Pair<LineHeight, LineHeight>? = when (this) {
        is StackedFit -> numberHeight to clockHeight
        is TwoColumnFit -> numberHeight to clockHeight
        else -> null
    }

    private fun PrayerCardFit.numberHeightOrNull(): LineHeight? = lineHeights()?.first

    @Test
    fun aKeptWholeBlockSetsItsTimeUnderItsNumberAsALatinBlockDoes() {
        // emulator-5572 (Android 16, Pixel launcher), Maghrib next, 4 and 5 December 2026. Noto Naskh Arabic's line is
        // 1.70 of its size, and its digits' ink ends 1.14 of it below the line's top, so a kept-whole block counted by
        // its lines left the empty foot of the number's line between the number and the time: the Persian 2x2,
        // 161.6 x 202.1 dp, shrank its number to 69 sp and drew a column taller than the card, laid out from the
        // card's top, the time 10 dp over its rounded foot under a wide empty band; the Persian and Urdu one-row
        // cards, 339.2 x 93.07, shrank their number to 22.9 sp and set the time in the block's corner. A Latin number's
        // line, Roboto's, ends 0.26 of its size under its digits. Now the number's box ends so (1.14 + 0.26 of it), the
        // clock line's box under its own ink, or at the block's foot where that comes first, and the number is the
        // largest whose box the column holds beside the heading and the clock line's ink, never larger than its own.
        val (w, h) = 339.2f to 93.06667f
        val inside = h - 16f
        for ((name, lines) in listOf("ur-IN" to Measured.urduOnScreen, "fa" to Measured.persianOnScreen)) {
            val choice = PrayerWidgetFit.card(w, h, false, "۱:۱۴", WidgetTextScale.Default, null, lines = lines)
            val base = assertIs<TwoColumnFit>(choice.fit, name)
            assertFalse(Column.wrapsAsDrawn(base, w, WidgetTextScale.Default, lines), "$name: its heading keeps its line")
            val kept = assertIs<TwoColumnFit>(PrayerWidgetFit.keptWhole(choice, w, h, "۱:۱۴", WidgetTextScale.Default, lines).fit, name)
            assertTrue(kept.drawsClock, name)
            assertEquals(base.countdownSp, kept.countdownSp, "$name: the base card's 26.06 sp, as 1.8.0 drew it")
            assertNear((1.14f + 0.26f) * kept.countdownSp, kept.numberBoxDp, 0.001f, "$name: the number's box")
            assertNear(0.26f * kept.countdownSp, kept.numberBoxDp - 1.14f * kept.countdownSp, 0.001f, "$name: a Latin share under its digits")
            // The clock line's box is the block's foot, 16.18 dp, under its 13.68 dp of ink and over its 20.4 dp line.
            assertNear(inside - 12f * 1.70f - 4f - kept.numberBoxDp, kept.clockBoxDp, 0.001f, "$name: the clock's box")
            assertTrue(1.14f * 12f < kept.clockBoxDp && kept.clockBoxDp < 1.70f * 12f, name)
            assertNear(inside, Column.blockLaidOut(kept, lines), 0.01f, "$name: the block laid out fills its height")
            assertEquals(base.copy(numberBoxDp = kept.numberBoxDp, clockBoxDp = kept.clockBoxDp), kept, "$name: every other size its own")
            // At 85 % its block is whole as drawn, laid out by its lines: the base's card, as since build 6.
            for (scale in listOf(WidgetTextScale.linear(0.85f), AndroidFontScale.curve(0.85f, api = 36))) {
                val small = PrayerWidgetFit.card(w, h, false, "۱:۱۴", scale, null, lines = lines)
                assertEquals(small, PrayerWidgetFit.keptWhole(small, w, h, "۱:۱۴", scale, lines), "$name at $scale")
            }
        }
        // The 2x2, 161.6 x 202.13: in Persian, ar-EG and ur-IN the stacked card keeps its 72 sp number, its box 100.8 dp,
        // the clock line's 30.8, and the column, 171.9 dp laid out in 182.1, is centred in the card as a Latin one is.
        val (sw, sh) = 161.6f to 202.13333f
        for ((name, pair) in listOf("fa" to (Measured.persianOnScreen to "۱:۱۴"), "ar-EG" to (Measured.arabicIndicOnScreen to "١:١٤"), "ur-IN" to (Measured.urduOnScreen to "۱:۱۴"))) {
            val (lines, text) = pair
            val choice = PrayerWidgetFit.card(sw, sh, false, text, WidgetTextScale.Default, null, lines = lines)
            val base = assertIs<StackedFit>(choice.fit, name)
            assertTrue(Column.stackedToTheClocksInk(base, sw, lines) > sh - 20f, "$name: counted by its lines the column passes the card")
            val kept = assertIs<StackedFit>(PrayerWidgetFit.keptWhole(choice, sw, sh, text, WidgetTextScale.Default, lines).fit, name)
            assertEquals(72f, kept.countdownSp, name)
            assertEquals(base.copy(numberBoxDp = kept.numberBoxDp, clockBoxDp = kept.clockBoxDp), kept, "$name: the gap and every size its own")
            assertNear(1.40f * 72f, kept.numberBoxDp, 0.001f, name)
            assertNear(1.40f * 22f, kept.clockBoxDp, 0.001f, name)
            assertNear(17f * 1.70f + 7.2f + 1.40f * 72f + 4.32f + 1.40f * 22f, Column.stackedLaidOut(kept, sw, lines), 0.01f, name)
            assertTrue(Column.stackedLaidOut(kept, sw, lines) < sh - 20f, "$name: centred, not laid from the top")
        }
        // Latin blocks whose heading keeps its line are not checked: English is choose()'s card in both cells.
        for ((cw, ch) in listOf(w to h, sw to sh)) {
            val english = PrayerWidgetFit.card(cw, ch, false, "1:14", WidgetTextScale.Default, null, lines = Measured.englishMaghrib.copy(numberInkEm = Measured.LATIN_DIGITS_INK))
            assertEquals(english, PrayerWidgetFit.keptWhole(english, cw, ch, "1:14", WidgetTextScale.Default, Measured.englishMaghrib.copy(numberInkEm = Measured.LATIN_DIGITS_INK)), "en $cw x $ch")
        }
    }

    @Test
    fun aLatinBlockWhoseHeadingKeepsItsLineIsCheckedByItsOwnLinesOnlyWhereItsTimeShowsInPart() {
        // emulator-5572 (Android 16, Pixel launcher) at density 720, 5 December 2026: the 3x2, 214.0 x 166.7 dp, draws the
        // stacked card, its heading on one line in English and French, and the bottoms of its time's digits were cut, the
        // time's line given 15.9 dp where its digits' ink ends 23.5 dp down; at the density 600 grid, 560 and 720 no other
        // cell drew a time in part (widget-fit-b7/latin). By Roboto's own lines, 1.34 of their size, keptWhole checks such a
        // block where its time's line would show only part of its digits, and sizes it as it sizes every block it checks:
        // the number 67.3 sp, its box ending under its ink, the time whole under it.
        val (w, h) = 214f to 166.66667f
        val inside = h - 20f
        for ((name, lines) in listOf("en" to Measured.englishOnScreen, "fr" to Measured.frenchOnScreen)) {
            val choice = PrayerWidgetFit.card(w, h, false, "1:03", WidgetTextScale.Default, null, lines = lines)
            val base = assertIs<StackedFit>(choice.fit, name)
            assertEquals(72f, base.countdownSp, name)
            assertFalse(Column.wrapsAsDrawn(base, w, WidgetTextScale.Default, lines), "$name: its heading keeps its line")
            val room = inside - 17f * 1.34f - 7.2f - 72f * 1.34f - 4.32f
            assertNear(15.887f, room, 0.01f, "$name: the time's line as laid out")
            assertTrue(room > 0.33f * 22f && room < 1.07f * 22f, "$name: part of the digits shows")
            val kept = assertIs<StackedFit>(PrayerWidgetFit.keptWhole(choice, w, h, "1:03", WidgetTextScale.Default, lines).fit, name)
            assertNear((inside - 17f * 1.34f - 22f * 1.07f) / (1.33f + 0.16f), kept.countdownSp, 0.001f, "$name: the number")
            assertTrue(kept.drawsClock, name)
            assertNear(1.33f * kept.countdownSp, kept.numberBoxDp, 0.001f, "$name: the number's box")
            assertTrue(1.07f * 22f <= kept.clockBoxDp + TOLERANCE_DP, "$name: the time's ink in its box")
            assertTrue(Column.stackedLaidOut(kept, w, lines.copy(headingEm = 1.34f, numberEm = 1.34f, clockEm = 1.34f)) <= inside + TOLERANCE_DP, name)
            // Without its own lines measured, the block is not checked: choose()'s card, as before.
            val unmeasured = lines.copy(ownHeadingEm = 0f, ownNumberEm = 0f, ownClockEm = 0f, clockInkTopEm = 0f)
            assertEquals(choice, PrayerWidgetFit.keptWhole(choice, w, h, "1:03", WidgetTextScale.Default, unmeasured), "$name unmeasured")
        }
        // Every other cell reached on screen draws its time whole, or none of its digits at all, and is choose()'s card:
        // density 600 (1x1 is checked for its heading, which the 2 dp of slack counts as wrapping), 560 and 720.
        val reached = listOf(
            161.6f to 202.13333f, 161.6f to 93.06667f, 72.8f to 202.13333f,
            172f to 224f, 172f to 104f, 78f to 104f, 78f to 224f, 172f to 344f,
            137.33333f to 166.66667f, 137.33333f to 258f, 60.666668f to 166.66667f,
        )
        for ((cw, ch) in reached) for ((name, lines) in listOf("en" to Measured.englishOnScreen, "fr" to Measured.frenchOnScreen)) {
            val choice = PrayerWidgetFit.card(cw, ch, false, "1:03", WidgetTextScale.Default, null, lines = lines)
            if (Column.wrapsAsDrawn(choice.fit, cw, WidgetTextScale.Default, lines)) continue
            assertEquals(choice, PrayerWidgetFit.keptWhole(choice, cw, ch, "1:03", WidgetTextScale.Default, lines), "$name $cw x $ch")
        }
        // The review's cells by calculation: 190 x 170 cuts the digits' bottoms and 150 x 150 shows only their tops, so
        // both are checked; 190 x 122 and 120 x 120 show none of the time, 176 x 176 all of it, and stay choose()'s.
        for ((cw, ch, changes) in listOf(Triple(190f, 170f, true), Triple(150f, 150f, true), Triple(190f, 122f, false), Triple(120f, 120f, false), Triple(176f, 176f, false))) {
            val choice = PrayerWidgetFit.card(cw, ch, false, "1:03", WidgetTextScale.Default, null, lines = Measured.englishOnScreen)
            val kept = PrayerWidgetFit.keptWhole(choice, cw, ch, "1:03", WidgetTextScale.Default, Measured.englishOnScreen)
            assertEquals(changes, kept != choice, "$cw x $ch")
        }
        // Over every cell at 100 % and 85 %, a Latin block whose heading keeps its line changes exactly where its time, laid out
        // by its own lines, shows in part, and then draws it whole: its column, its boxes as laid out, within the card.
        var changed = 0
        fun where(cw: Float, ch: Float) = "$cw x $ch"
        for (scale in listOf(WidgetTextScale.Default, WidgetTextScale.linear(0.85f))) for ((cw, ch) in FitSweep.cells + FitSweep.extraCells) {
            for (text in listOf("0:08", "1:05", "12:34")) for (lines in listOf(Measured.englishOnScreen, Measured.frenchOnScreen)) {
                val choice = PrayerWidgetFit.card(cw, ch, false, text, scale, null, lines = lines)
                val fit = choice.fit
                if (fit !is StackedFit && fit !is TwoColumnFit) continue
                if (Column.wrapsAsDrawn(fit, cw, scale, lines)) continue
                val own = lines.copy(headingEm = 1.34f, numberEm = 1.34f, clockEm = 1.34f)
                val clock = scale.drawn(if (fit is StackedFit) fit.clockSp else (fit as TwoColumnFit).clockSp)
                val room = when (fit) {
                    is StackedFit -> ch - 20f - Column.stackedLaidOut(fit.copy(drawsClock = false), cw, own, scale) - fit.gapDp * 0.6f
                    is TwoColumnFit -> Column.listHeight(ch) - Column.blockLaidOut(fit.copy(drawsClock = false), own, scale) - 2f
                    else -> error(where(cw, ch))
                }
                val partly = room > 0.33f * clock && room < 1.07f * clock - 0.0005f * clock
                val kept = PrayerWidgetFit.keptWhole(choice, cw, ch, text, scale, lines)
                val where = "$scale $cw x $ch $text ${lines.headingWidthEm}"
                if (!partly) {
                    assertEquals(choice, kept, where)
                    continue
                }
                changed++
                when (val drawn = kept.fit) {
                    is StackedFit -> assertTrue(
                        if (drawn.drawsClock) Column.stackedToTheClocksInk(drawn, cw, own, scale) <= ch - 20f + TOLERANCE_DP && Column.stackedLaidOut(drawn, cw, own, scale) <= ch - 20f + TOLERANCE_DP
                        else Column.stackedToTheClocksInk(drawn, cw, own, scale) <= ch - 20f + TOLERANCE_DP,
                        "$where: whole",
                    )
                    is TwoColumnFit -> assertTrue(
                        Column.blockToTheClocksInk(drawn, own, scale) <= Column.listHeight(ch) + TOLERANCE_DP && (!drawn.drawsClock || Column.blockLaidOut(drawn, own, scale) <= Column.listHeight(ch) + TOLERANCE_DP),
                        "$where: whole",
                    )
                    else -> error(where)
                }
            }
        }
        assertTrue(changed in 1..200_000, "$changed Latin cards changed")
    }

    @Test
    fun belowTheDefaultSizeABlockIsCheckedAsTheLauncherDrawsIt() {
        // The review of 4 December 2026: the launcher draws the widget's sp at the phone's text size below
        // 100 % too, so at 85 % the Persian one-row cell, 339 x 93, draws its heading, number and clock line
        // 0.85 of their sp. The base card's 26.04 sp number is 37.6 dp there, and its block reaches the clock's
        // ink at about 70 dp (its texts 0.85 of the 77.6 dp they take at 100 %, its 4 dp of gaps as they are),
        // inside its 77: the base's card, where counting each sp as a dp had cut the number to 23.3 sp.
        // Android 16 scales below 100 % in a straight line.
        for (scale in listOf(WidgetTextScale.linear(0.85f), AndroidFontScale.curve(0.85f, api = 36))) {
            val choice = PrayerWidgetFit.card(339f, 93f, false, "۱:۲۲", scale, null, lines = Measured.persian)
            val base = assertIs<TwoColumnFit>(choice.fit)
            assertEquals(26.04f, base.countdownSp, 0.01f)
            // Its texts at 0.85, the two 2 dp gaps as they are.
            assertNear(0.85f * (Column.blockToTheClocksInk(base, Measured.persian) - 4f) + 4f, Column.blockToTheClocksInk(base, Measured.persian, scale), 0.001f, "$scale")
            assertTrue(Column.blockToTheClocksInk(base, Measured.persian, scale) <= 77f, "$scale: whole as drawn")
            assertEquals(choice, PrayerWidgetFit.keptWhole(choice, 339f, 93f, "۱:۲۲", scale, Measured.persian), "$scale: the base's card")
        }
        // At 100 % the same cell is still kept whole as build 5 made it: 23.3 sp, its clock line drawn.
        val kept = assertIs<TwoColumnFit>(keptWhole(339f, 93f, "۱:۲۲", Measured.persian))
        assertNear((77f - 12f * 1.70f - 4f - 12f * 1.08f) / 1.70f, kept.countdownSp, 0.001f, "339 x 93 at 100 %")
        assertTrue(kept.drawsClock)
        // ar-EG at 85 %: "متبقٍّ على العشاء" is 63.4 dp wide drawn at 0.85 of 12 sp, inside the 71.4 dp block, so
        // it keeps one line, and the block is whole as drawn: the base's card, its clock line drawn.
        val arabic = Measured.arabicIndicMaghrib.copy(clockInkEm = Measured.NASKH_DIGITS_INK)
        val eightyFive = WidgetTextScale.linear(0.85f)
        val arabicChoice = PrayerWidgetFit.card(339f, 93f, false, "١:١٧", eightyFive, null, lines = arabic)
        assertEquals(arabicChoice, PrayerWidgetFit.keptWhole(arabicChoice, 339f, 93f, "١:١٧", eightyFive, arabic))
        // Where a block must still shrink below 100 %, its number is the sp drawn at the height the column
        // leaves it: a Pixel's 2x2 at 85 %, made shorter, 190 x 170, where the base's stacked card would pass it.
        val square = PrayerWidgetFit.card(190f, 170f, false, "۱:۲۲", eightyFive, null, lines = Measured.persian)
        val squareBase = assertIs<StackedFit>(square.fit)
        assertTrue(Column.stackedToTheClocksInk(squareBase, 190f, Measured.persian, eightyFive) > 150f + TOLERANCE_DP, "the base's card passes the card as drawn")
        val squareKept = assertIs<StackedFit>(PrayerWidgetFit.keptWhole(square, 190f, 170f, "۱:۲۲", eightyFive, Measured.persian).fit)
        assertTrue(squareKept.drawsClock)
        val numberDp = (150f - 17f * 0.85f * 1.70f - 22f * 0.85f * 1.08f) / 1.86f
        assertNear(numberDp / 0.85f, squareKept.countdownSp, 0.001f, "190 x 170 at 85 %")
        assertNear(numberDp * 0.10f, squareKept.gapDp, 0.0001f, "the gap, a tenth of the number as drawn")
        assertNear(150f, Column.stackedToTheClocksInk(squareKept, 190f, Measured.persian, eightyFive), 0.01f, "the column fills the card")
    }

    @Test
    fun atTheDefaultSizeALatinHeadingOnTwoLinesLeavesTheClockLineOutRatherThanCutIt() {
        // emulator-5572 (Android 16, Pixel launcher), Maghrib next, the 4x2 dragged to one row, 339 x 93 dp:
        // "Maghrib dans", "Menuju Maghrib", "Akşam vaktine" and "Maghrib dalam" are wider than the
        // 71.4 dp block at 12 sp and take two lines, and only the tops of the time under the 26.04 sp number
        // showed. Measured, the block reaches the clock's ink at 85.1 dp in 77. Beside the heading and the clock
        // line the number would be 20.1 sp, under the card's least 22: the clock line is left out, the number
        // keeps its size, and the list beside it still shows the time. "Maghrib in" keeps one line, and its
        // card is the base's to the bit.
        for ((name, lines) in listOf(
            "fr" to Measured.frenchMaghrib,
            "id" to Measured.indonesianMaghrib,
            "tr" to Measured.turkishMaghrib,
            "ms" to Measured.malayMaghrib,
        )) {
            val base = assertIs<TwoColumnFit>(PrayerWidgetFit.choose(339f, 93f, false, "1:04", WidgetTextScale.Default, lines), name)
            assertNear(2f * 12f * Measured.LINE + 4f + 26.04f * Measured.LINE + 12f * Measured.LATIN_DIGITS_INK, Column.blockToTheClocksInk(base, lines), 0.01f, name)
            assertTrue(Column.blockToTheClocksInk(base, lines) > 77f + TOLERANCE_DP, "$name: the base card's clock line is cut")
            val kept = assertIs<TwoColumnFit>(keptWhole(339f, 93f, "1:04", lines), name)
            assertEquals(base.copy(drawsClock = false), kept, "$name: the clock line left out, every size its own")
            assertTrue(Column.blockToTheClocksInk(kept, lines) <= 77f + TOLERANCE_DP, name)
            // At 85 % the heading, 0.85 of 12 sp, keeps one line in the block, which is then whole as drawn.
            val eightyFive = WidgetTextScale.linear(0.85f)
            val small = PrayerWidgetFit.card(339f, 93f, false, "1:04", eightyFive, null, lines = lines)
            assertEquals(small, PrayerWidgetFit.keptWhole(small, 339f, 93f, "1:04", eightyFive, lines), "$name at 85 %")
            // The 2x2, about 162 x 202 dp, draws the heading on one line and its block whole: the base's card.
            val square = PrayerWidgetFit.card(162f, 202f, false, "1:00", WidgetTextScale.Default, null, lines = lines)
            assertIs<StackedFit>(square.fit)
            assertEquals(square, PrayerWidgetFit.keptWhole(square, 162f, 202f, "1:00", WidgetTextScale.Default, lines), "$name: 2x2")
        }
        val english = PrayerWidgetFit.card(339f, 93f, false, "1:04", WidgetTextScale.Default, null, lines = Measured.englishMaghrib)
        assertTrue(Column.blockToTheClocksInk(english.fit as TwoColumnFit, Measured.englishMaghrib) <= 77f, "en: whole")
        assertEquals(english, PrayerWidgetFit.keptWhole(english, 339f, 93f, "1:04", WidgetTextScale.Default, Measured.englishMaghrib))
        // Every Latin card whose heading keeps its line stays the base's, even where the line model counts its column
        // past the card (the next test), as the sweep below holds over every cell.
    }

    @Test
    fun atTheDefaultSizeALatinCardWhoseHeadingKeepsItsLineIsTheBasesWhateverTheLineModelCounts() {
        // The review of build 6 (4 December 2026). WidgetCountdownFaces counts no line shorter than the line model,
        // 15/11 of a size, so a Latin block's lines are the model's, and round 2 sized the default-size stacked card
        // by that model without holding its column to the card: the model counts many a short stacked card's column
        // past it. In English, an hour and five minutes to go, 190 x 122 reaches the clock's ink at 121.1 dp in 102 by
        // the model. Checked so, its 53.7 sp number had shrunk to 41.2 sp, 190 x 170's 72 to 67.8, 150 x 150's 66 to
        // 54.7, 120 x 120's 51 to 41.1, 176 x 176's 72 to 71.7 (whose time Roboto's own lines, 1.33 of their size with
        // their font padding, leave whole), and 216 x 80 had lost its clock line. keptWhole checks a block only where
        // a line is taller than the model or the heading wraps as drawn: these are choose()'s cards, at 100 % and 85 %.
        val cells = listOf(190f to 122f, 190f to 170f, 150f to 150f, 120f to 120f, 176f to 176f, 216f to 80f, 162f to 202f)
        val scales = listOf(WidgetTextScale.Default, WidgetTextScale.linear(0.85f), AndroidFontScale.curve(0.85f, api = 36))
        for (scale in scales) for ((w, h) in cells) for (text in listOf("1:05", "0:08", "12:34")) {
            val where = "$scale: $w x $h, $text"
            val choice = PrayerWidgetFit.card(w, h, false, text, scale, null, lines = Measured.englishMaghrib)
            val base = assertIs<StackedFit>(choice.fit, where)
            assertFalse(Column.wrapsAsDrawn(base, w, scale, Measured.englishMaghrib), "$where: Maghrib in keeps its line")
            assertEquals(choice, PrayerWidgetFit.keptWhole(choice, w, h, text, scale, Measured.englishMaghrib), where)
        }
        // By the model each of the cells the review named passes the card at 100 %, the 2x2 a Pixel gives, 162 x 202, does not.
        for ((w, h) in cells) {
            val base = assertIs<StackedFit>(PrayerWidgetFit.choose(w, h, false, "1:05", WidgetTextScale.Default, Measured.englishMaghrib))
            val ink = Column.stackedToTheClocksInk(base, w, Measured.englishMaghrib)
            assertEquals(w != 162f, ink > h - 20f + TOLERANCE_DP, "$w x $h: $ink dp to the clock's ink in ${h - 20f}")
        }
        val short = assertIs<StackedFit>(PrayerWidgetFit.choose(190f, 122f, false, "1:05", WidgetTextScale.Default, Measured.englishMaghrib))
        assertNear(121.08f, Column.stackedToTheClocksInk(short, 190f, Measured.englishMaghrib), 0.01f, "190 x 122 by the model")
        // French, Indonesian, Turkish and Malay too, wherever their longest heading keeps its line as drawn.
        var latin = 0
        for ((name, lines) in listOf("fr" to Measured.frenchMaghrib, "id" to Measured.indonesianMaghrib, "tr" to Measured.turkishMaghrib, "ms" to Measured.malayMaghrib)) {
            for (scale in scales) for ((w, h) in cells) {
                val choice = PrayerWidgetFit.card(w, h, false, "1:05", scale, null, lines = lines)
                if (Column.wrapsAsDrawn(choice.fit, w, scale, lines)) continue
                latin++
                assertEquals(choice, PrayerWidgetFit.keptWhole(choice, w, h, "1:05", scale, lines), "$name, $scale: $w x $h")
            }
        }
        assertTrue(latin > 70, "$latin Latin cards")
        // Where the heading wraps the block is checked: "Maghrib in" at 11 sp is wider than a 68 x 80 cell's 48 dp, its
        // two lines leave the clock line no room, and it is left out, the block whole.
        val narrow = PrayerWidgetFit.card(68f, 80f, false, "1:05", WidgetTextScale.Default, null, lines = Measured.englishMaghrib)
        assertTrue(Column.wrapsAsDrawn(narrow.fit, 68f, WidgetTextScale.Default, Measured.englishMaghrib), "68 x 80: Maghrib in wraps")
        val narrowKept = assertIs<StackedFit>(PrayerWidgetFit.keptWhole(narrow, 68f, 80f, "1:05", WidgetTextScale.Default, Measured.englishMaghrib).fit)
        assertFalse(narrowKept.drawsClock, "68 x 80: the clock line left out")
        assertTrue(Column.stackedToTheClocksInk(narrowKept, 68f, Measured.englishMaghrib) <= 60f + TOLERANCE_DP, "68 x 80: whole")
    }

    @Test
    fun atTheDefaultSizeEveryCardIsTheBasesWhereverItsTimeIsWholeAndKeptWholeElsewhere() {
        // Every cell, clock and countdown at the default size and below, in Latin's lines and in each script's
        // measured ones: a block whose ink, as the launcher draws it (at 85 % each text 0.85 of its sp), reaches
        // no lower than its height is the base's card to the bit, whatever its script, as is every card with
        // no number, and every block whose lines are the line model's and whose heading keeps its line as drawn,
        // whatever the model counts (Latin's, as round 2 sized them); elsewhere only the number shrinks (and the
        // stacked card's gap with it, a tenth of the number as drawn), or the clock line is left out, and the block
        // is then whole: where the clock line stays under a shrunk number, the column as drawn fills the block's height.
        var whole = 0
        var byTheModel = 0
        var shrunk = 0
        var leftOut = 0
        for ((name, scale) in FitSweep.scales.filter { (name, _) -> name == "default" || name == "linear 0.85" }) {
            for ((w, h) in FitSweep.cells + FitSweep.extraCells) for (twelveHour in FitSweep.clocks) for (text in FitSweep.texts) {
                for ((linesName, lines) in KEPT_LINES) {
                    val choice = PrayerWidgetFit.card(w, h, twelveHour, text, scale, null, lines = lines)
                    val kept = PrayerWidgetFit.keptWhole(choice, w, h, text, scale, lines)
                    val where = "$name: $w x $h, 12h $twelveHour, $text, $linesName"
                    val fit = choice.fit
                    val ink = when (fit) {
                        is TwoColumnFit -> Column.blockToTheClocksInk(fit, lines, scale)
                        is StackedFit -> Column.stackedToTheClocksInk(fit, w, lines, scale)
                        else -> null
                    }
                    val inside = when (fit) {
                        is TwoColumnFit -> Column.listHeight(h)
                        else -> h - 20f
                    }
                    // Only a line taller than the model, or a heading on two lines as drawn, makes keptWhole check a block.
                    val beyondTheModel = Column.tallerThanTheModel(lines) || Column.wrapsAsDrawn(fit, w, scale, lines)
                    if (text == null || ink == null || ink <= inside + TOLERANCE_DP || !beyondTheModel) {
                        assertEquals(choice, kept, where)
                        if (ink != null && text != null) if (ink <= inside + TOLERANCE_DP) whole++ else byTheModel++
                        continue
                    }
                    val drawn = kept.fit
                    assertEquals(choice.drawsSunrise, kept.drawsSunrise, where)
                    when (drawn) {
                        is TwoColumnFit -> {
                            val base = fit as TwoColumnFit
                            assertEquals(
                                base.copy(countdownSp = drawn.countdownSp, drawsClock = drawn.drawsClock, numberBoxDp = drawn.numberBoxDp, clockBoxDp = drawn.clockBoxDp),
                                drawn, "$where: the number and its boxes alone",
                            )
                            assertTrue(drawn.countdownSp <= base.countdownSp, where)
                            boxes(drawn.numberBoxDp, drawn.clockBoxDp, drawn.drawsClock, scale.drawn(drawn.countdownSp), scale.drawn(drawn.clockSp), lines, where)
                            if (drawn.numberBoxDp > 0f || drawn.clockBoxDp > 0f || !drawn.drawsClock) assertTrue(Column.blockLaidOut(drawn, lines, scale) <= inside + TOLERANCE_DP, "$where: laid out within the block")
                            val drawnInk = Column.blockToTheClocksInk(drawn, lines, scale)
                            assertTrue(drawnInk <= inside + TOLERANCE_DP, "$where: $drawnInk dp in $inside")
                            if (drawn.drawsClock) assertTrue(drawn.countdownSp >= 22f, where)
                            if (drawn.drawsClock && drawn.countdownSp < base.countdownSp) assertNear(inside, drawnInk, 0.01f, "$where: the column fills the block")
                        }
                        is StackedFit -> {
                            val base = fit as StackedFit
                            assertEquals(
                                base.copy(countdownSp = drawn.countdownSp, gapDp = drawn.gapDp, drawsClock = drawn.drawsClock, numberBoxDp = drawn.numberBoxDp, clockBoxDp = drawn.clockBoxDp),
                                drawn, "$where: the number and its boxes alone",
                            )
                            boxes(drawn.numberBoxDp, drawn.clockBoxDp, drawn.drawsClock, scale.drawn(drawn.countdownSp), scale.drawn(drawn.clockSp), lines, where)
                            if (drawn.numberBoxDp > 0f || drawn.clockBoxDp > 0f || !drawn.drawsClock) assertTrue(Column.stackedLaidOut(drawn, w, lines, scale) <= inside + TOLERANCE_DP, "$where: laid out within the card")
                            if (scale == WidgetTextScale.Default) assertEquals(drawn.countdownSp * 0.10f, drawn.gapDp, "$where: the gap")
                            assertNear(scale.drawn(drawn.countdownSp) * 0.10f, drawn.gapDp, 0.001f, "$where: the gap, a tenth of the number as drawn")
                            assertTrue(drawn.countdownSp <= base.countdownSp, where)
                            val drawnInk = Column.stackedToTheClocksInk(drawn, w, lines, scale)
                            assertTrue(drawnInk <= inside + TOLERANCE_DP, "$where: $drawnInk dp in $inside")
                            if (drawn.drawsClock) assertTrue(drawn.countdownSp >= 24f, where)
                            if (drawn.drawsClock && drawn.countdownSp < base.countdownSp) assertNear(inside, drawnInk, 0.01f, "$where: the column fills the card")
                        }
                        else -> error("$where: a ${drawn::class.simpleName}")
                    }
                    if (drawn.let { it is TwoColumnFit && it.drawsClock || it is StackedFit && it.drawsClock }) shrunk++ else leftOut++
                }
            }
        }
        assertTrue(
            whole > 100_000 && byTheModel > 10_000 && shrunk > 10_000 && leftOut > 1_000,
            "$whole whole, $byTheModel left as the line model sized them, $shrunk shrunk, $leftOut left out",
        )
        // Above the default size the card is choose()'s, whose lines are counted already.
        for ((_, scale) in FitSweep.enlarged.take(4)) for ((w, h) in listOf(339f to 93f, 396f to 118f, 190f to 196f, 148f to 195f)) {
            for ((_, lines) in KEPT_LINES) {
                val choice = PrayerWidgetFit.card(w, h, false, "۱:۲۲", scale, null, lines = lines)
                assertEquals(choice, PrayerWidgetFit.keptWhole(choice, w, h, "۱:۲۲", scale, lines), "$scale: $w x $h")
            }
        }
    }

    /**
     * A kept-whole block's boxes: the number's, where it is set, shorter than its line and never shorter than its ink; the clock
     * line's, where it is set, never shorter than its ink and only under a drawn clock line.
     */
    private fun boxes(numberBox: Float, clockBox: Float, drawsClock: Boolean, number: Float, clock: Float, lines: CountdownLines, where: String) {
        if (numberBox > 0f) {
            assertTrue(numberBox < lines.numberEm * number, "$where: the number's box $numberBox is shorter than its line")
            assertTrue(lines.numberInkEm * number <= numberBox + TOLERANCE_DP, "$where: the number's ink in its box $numberBox")
        }
        if (clockBox > 0f) {
            assertTrue(drawsClock, "$where: a clock box under a drawn clock line")
            assertTrue(lines.clockInkEm * clock <= clockBox + TOLERANCE_DP && clockBox < lines.clockEm * clock, "$where: the clock's box $clockBox")
        }
    }

    private fun keptWhole(w: Float, h: Float, text: String, lines: CountdownLines): PrayerCardFit =
        PrayerWidgetFit.keptWhole(PrayerWidgetFit.card(w, h, false, text, WidgetTextScale.Default, null, lines = lines), w, h, text, WidgetTextScale.Default, lines).fit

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

        /** Whether a line of the block is taller than the line model, as no Latin line is counted. */
        fun tallerThanTheModel(lines: CountdownLines): Boolean = maxOf(lines.headingEm, lines.numberEm, lines.clockEm) > Measured.LINE + 0.001f

        /**
         * Whether the card's heading is drawn on two lines at the default size and below, at the size the launcher
         * draws it at [scale] ([WidgetTextScale.drawn]), in the block's or the card's width less 2 dp.
         */
        fun wrapsAsDrawn(fit: PrayerCardFit, w: Float, scale: WidgetTextScale, lines: CountdownLines): Boolean = when (fit) {
            is StackedFit -> lines.headingWidthEm > 0f && lines.headingWidthEm * scale.drawn(fit.labelSp) > w - 20f - 2f
            is TwoColumnFit -> lines.headingWidthEm > 0f && lines.headingWidthEm * scale.drawn(fit.labelSp) > fit.leftWidthDp - 2f
            else -> false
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

        /**
         * The two-column card's block at the default size and below, its number drawn, down to the clock
         * line's ink ([CountdownLines.clockInkEm]), or to the number's ink ([CountdownLines.numberInkEm]) where the
         * clock line is left out;
         * each text as the launcher draws it at [scale], its sp at the phone's text size below 100 % too.
         */
        fun blockToTheClocksInk(fit: TwoColumnFit, lines: CountdownLines, scale: WidgetTextScale = WidgetTextScale.Default): Float {
            val above = heading(lines, scale.drawn(fit.labelSp), fit.leftWidthDp) + 2f
            return if (fit.drawsClock) above + numberBox(fit.numberBoxDp, lines, scale.drawn(fit.countdownSp)) + 2f + lines.clockInkEm * scale.drawn(fit.clockSp)
            else above + lines.numberInkEm * scale.drawn(fit.countdownSp)
        }

        /** The stacked card at the default size and below in a cell [w] dp wide, as [blockToTheClocksInk] counts the block. */
        fun stackedToTheClocksInk(fit: StackedFit, w: Float, lines: CountdownLines, scale: WidgetTextScale = WidgetTextScale.Default): Float {
            val above = heading(lines, scale.drawn(fit.labelSp), w - 20f) + fit.gapDp
            return if (fit.drawsClock) above + numberBox(fit.numberBoxDp, lines, scale.drawn(fit.countdownSp)) + fit.gapDp * 0.6f + lines.clockInkEm * scale.drawn(fit.clockSp)
            else above + lines.numberInkEm * scale.drawn(fit.countdownSp)
        }

        /** The number's box as laid out: the box keptWhole gives it, or its own line ([boxDp] 0). */
        fun numberBox(boxDp: Float, lines: CountdownLines, number: Float): Float = if (boxDp > 0f) boxDp else lines.numberEm * number

        /** The two-column block as the phone lays it out, each line's box whole: what the block centres. */
        fun blockLaidOut(fit: TwoColumnFit, lines: CountdownLines, scale: WidgetTextScale = WidgetTextScale.Default): Float {
            val column = heading(lines, scale.drawn(fit.labelSp), fit.leftWidthDp) + 2f + numberBox(fit.numberBoxDp, lines, scale.drawn(fit.countdownSp))
            val clock = if (fit.clockBoxDp > 0f) fit.clockBoxDp else lines.clockEm * scale.drawn(fit.clockSp)
            return if (fit.drawsClock) column + 2f + clock else column
        }

        /** The stacked card's column as the phone lays it out, each line's box whole: what the card centres. */
        fun stackedLaidOut(fit: StackedFit, w: Float, lines: CountdownLines, scale: WidgetTextScale = WidgetTextScale.Default): Float {
            val column = heading(lines, scale.drawn(fit.labelSp), w - 20f) + fit.gapDp + numberBox(fit.numberBoxDp, lines, scale.drawn(fit.countdownSp))
            val clock = if (fit.clockBoxDp > 0f) fit.clockBoxDp else lines.clockEm * scale.drawn(fit.clockSp)
            return if (fit.drawsClock) column + fit.gapDp * 0.6f + clock else column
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
         * How far below its line's top a clock line's digits reach, in em of its size (Persian, 4 December
         * 2026; the font files on emulator-5572, Android 16). Noto Naskh Arabic's digits sit on the baseline,
         * its ascent of 1.069 under the line's top, and Roboto's colon reaches 0.006 under it; Bengali's
         * reach 0.026 under a baseline at Roboto's top, 1.056; Latin digits 0.01 under it.
         */
        const val NASKH_DIGITS_INK = 1.08f
        const val BENGALI_DIGITS_INK = 1.09f
        const val LATIN_DIGITS_INK = 1.07f

        /**
         * The Latin one-row headings with Maghrib next, one line's width in em in Roboto Bold (wght 700, the
         * variable Roboto-Regular.ttf pulled off emulator-5572, Android 16; widget-fit-b6/scripts/latin-widths.py):
         * "Maghrib dans" 6.156, as [maghribDans] has it, "Menuju Maghrib" 7.34, "Akşam vaktine" 6.642,
         * "Maghrib dalam" 6.748, "Maghrib in" 4.809. Their lines are the model's, as the widget counts Latin
         * lines, and their clock line's digits reach [LATIN_DIGITS_INK] below its top.
         */
        val frenchMaghrib = maghribDans.copy(clockInkEm = LATIN_DIGITS_INK)
        val indonesianMaghrib = CountdownLines.LineModel.copy(headingWidthEm = 7.34f, clockInkEm = LATIN_DIGITS_INK)
        val turkishMaghrib = CountdownLines.LineModel.copy(headingWidthEm = 6.642f, clockInkEm = LATIN_DIGITS_INK)
        val malayMaghrib = CountdownLines.LineModel.copy(headingWidthEm = 6.748f, clockInkEm = LATIN_DIGITS_INK)
        val englishMaghrib = CountdownLines.LineModel.copy(headingWidthEm = 4.809f, clockInkEm = LATIN_DIGITS_INK)

        /** "مانده تا مغرب" on one line in the bold face, in em: the picture's label, 10 sp on emulator-5572. */
        const val PERSIAN_MAGHRIB = 5.07f

        /** Persian: its heading and its digits in Noto Naskh Arabic, 1.70 of their size. */
        val persian = CountdownLines(1.70f, 1.70f, 1.70f, headingWidthEm = PERSIAN_MAGHRIB, clockInkEm = NASKH_DIGITS_INK)

        /** ar-EG's lines with their digits' ink. */
        val arabicIndicInk = arabicIndic.copy(clockInkEm = NASKH_DIGITS_INK)

        /**
         * The block's lines as [WidgetCountdownFaces.lines] measured them in the widget's own process on emulator-5572
         * (Android 16, 5 December 2026), Maghrib next, the countdown and the time in Arabic-Indic or Persian digits: every line Noto Naskh
         * Arabic's 1.70 of its size, and the digits' ink, of the number and of the clock line alike, 1.14 of it below the
         * line's top (the platform's own bounds under its baseline; the font files alone gave the clock 1.08). The
         * headings one line wide: ar-EG "متبقٍّ على المغرب" 6.27 em, ur-IN "مغرب میں باقی" 5.76, fa "مانده تا مغرب" 5.19.
         */
        const val NASKH_INK_ON_SCREEN = 1.14f
        val arabicIndicOnScreen = CountdownLines(1.70f, 1.70f, 1.70f, headingWidthEm = 6.27f, clockWidthEm = 1.66f, clockInkEm = NASKH_INK_ON_SCREEN, numberInkEm = NASKH_INK_ON_SCREEN)
        val urduOnScreen = CountdownLines(1.70f, 1.70f, 1.70f, headingWidthEm = 5.76f, clockWidthEm = 1.73f, clockInkEm = NASKH_INK_ON_SCREEN, numberInkEm = NASKH_INK_ON_SCREEN)
        val persianOnScreen = CountdownLines(1.70f, 1.70f, 1.70f, headingWidthEm = 5.19f, clockWidthEm = 1.73f, clockInkEm = NASKH_INK_ON_SCREEN, numberInkEm = NASKH_INK_ON_SCREEN)

        /**
         * English and French with Maghrib next as [WidgetCountdownFaces.lines] measured them on emulator-5572 (5 December
         * 2026): their lines held to the line model, as the widget counts them, and their own lines, Roboto's, 1.34 of their
         * size, the clock line's digits' ink from 0.33 to 1.07 of its size below its line's top, the number's to 1.07.
         */
        val englishOnScreen = CountdownLines.LineModel.copy(
            headingWidthEm = 4.81f, clockWidthEm = 2.48f, clockInkEm = 1.07f, numberInkEm = 1.07f,
            ownHeadingEm = 1.34f, ownNumberEm = 1.34f, ownClockEm = 1.34f, clockInkTopEm = 0.33f,
        )
        val frenchOnScreen = englishOnScreen.copy(headingWidthEm = 6.16f)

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

        /**
         * Latin as the model counts it, then French's longest heading, which wraps in a one-row block, and
         * each script's lines under its longest heading, each with its digits' ink: the lines
         * [PrayerWidgetFit.keptWhole] is swept over at the default size and below.
         */
        val KEPT_LINES = listOf(
            LINES[0],
            "French, Maghrib dans" to Measured.frenchMaghrib,
            "Persian, Maghrib" to Measured.persian,
            "Arabic-Indic, Maghrib" to Measured.arabicIndicMaghrib.copy(clockInkEm = Measured.NASKH_DIGITS_INK),
            "Arabic over Latin digits, Maghrib" to Measured.arabicMaghribLatinDigits.copy(clockInkEm = Measured.LATIN_DIGITS_INK),
            "Bengali, Maghrib" to Measured.bengaliMaghrib.copy(clockInkEm = Measured.BENGALI_DIGITS_INK),
            "ar-EG on screen" to Measured.arabicIndicOnScreen,
            "ur-IN on screen" to Measured.urduOnScreen,
            "fa on screen" to Measured.persianOnScreen,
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

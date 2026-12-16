package world.taqwa.app.widget

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * How the Android prayer widget fits its cell (accessibility round 2, spec §6, audit pl-widget-fit).
 * Until round 2 every size was worked out from the cell in dp as if text were drawn at 100 %, and
 * the launcher draws Glance's sp at the phone's text size, so from 115 % the number ran out of its
 * block and at 200 % the list was a heap. [PrayerWidgetFit] measures with the phone's scale above
 * 100 % and gives way to the next simpler card exactly where the scaled least text no longer fits
 * its room (and the room fits it at 100 %), and nowhere else; at 100 % (and below) every choice
 * and every size is today's, held here against [Today], a copy of the formulas that were inline in
 * `TaqwaGlanceWidget.kt` before round 2. These are [PrayerWidgetFit.choose]'s cards; the widget then
 * applies [PrayerWidgetFit.keptWhole], held in PrayerWidgetFitLinesTest, which changes a card at 100 %
 * and below only where a line taller than the line model or a heading on two lines would cut the time
 * under its number as measured. Above 100 % the sweeps run at straight-line scales and on
 * Android's own curves ([AndroidFontScale], the tables of the Android SDK's sources).
 */
class PrayerWidgetFitTest {

    private val texts = listOf(null, "0:08", "1:05", "12:34", "١:٠٥", "১২:৩৪")

    private fun cells(): Sequence<Pair<Float, Float>> = sequence {
        var w = 40f
        while (w <= 420f) {
            var h = 40f
            while (h <= 320f) {
                yield(w to h)
                h += 2f
            }
            w += 3f
        }
    }

    @Test
    fun atTheDefaultTextSizeEveryCardIsTodays() {
        // choose()'s card, as the widget's keptWhole step receives it (PrayerWidgetFitLinesTest holds that step).
        val scales = listOf(
            WidgetTextScale.Default,
            WidgetTextScale.linear(1f),
            // At 100 % the phone's own conversion is not even asked: a curve that is wrong at 1
            // still gives today's card.
            WidgetTextScale.of(1f) { it * 1.3f },
        )
        for (scale in scales) for ((w, h) in cells()) for (twelveHour in listOf(false, true)) for (text in texts) {
            assertEquals(Today.fit(w, h, twelveHour, text), PrayerWidgetFit.choose(w, h, twelveHour, text, scale), "$w x $h, 12h $twelveHour, $text")
        }
    }

    @Test
    fun belowTheDefaultTextSizeEveryCardIsTodaysToo() {
        // Small text is drawn smaller than its room, which cuts nothing: round 2 changes nothing there.
        // keptWhole then checks the countdown block as drawn at this size (PrayerWidgetFitLinesTest).
        for (fontScale in listOf(0.85f, 0.9f)) {
            val scale = WidgetTextScale.linear(fontScale)
            for ((w, h) in cells()) for (text in texts) {
                assertEquals(Today.fit(w, h, false, text), PrayerWidgetFit.choose(w, h, false, text, scale), "$fontScale: $w x $h, $text")
            }
        }
    }

    @Test
    fun todaysCardsAtTheCellsTheCodeNamesArePinned() {
        // The 4x2 a launcher drew at 267 x 150 dp (the SizeMode.Exact note), the Pixel's 190 dp 2x2,
        // a strip and a single cell, at 100 %.
        val wide = assertIs<TwoColumnFit>(PrayerWidgetFit.choose(267f, 150f, false, "1:05", WidgetTextScale.Default))
        // 223 dp beside the padding and the gap; 40 % of it over "12:34"'s 2.51 em.
        assertNear(35.53785f, wide.countdownSp, 0.001f)
        assertNear(13.50438f, wide.labelSp, 0.001f)
        assertNear(12.79363f, wide.clockSp, 0.001f)
        assertNear(95.2f, wide.leftWidthDp, 0.001f)
        assertEquals(14f, wide.padVDp)
        assertEquals(8f, wide.listInsetDp)
        // (223 - 95.2 - 8) / 10.1 em: the width, not the height (12.3), sets the rows.
        assertNear(11.86139f, wide.rowSp, 0.001f)
        val square = assertIs<StackedFit>(PrayerWidgetFit.choose(190f, 190f, false, "1:05", WidgetTextScale.Default))
        assertEquals(72f, square.countdownSp)
        assertEquals(17f, square.labelSp)
        assertEquals(22f, square.clockSp)
        assertNear(7.2f, square.gapDp)
        val strip = assertIs<StripFit>(PrayerWidgetFit.choose(250f, 70f, false, "1:05", WidgetTextScale.Default))
        assertEquals(35f, strip.countdownSp)
        assertEquals(13f, strip.smallSp)
        val tiny = assertIs<TinyFit>(PrayerWidgetFit.choose(70f, 60f, false, "1:05", WidgetTextScale.Default))
        assertNear(27.6f, tiny.countdownSp)
        assertEquals(12f, tiny.labelSp)
    }

    @Test
    fun aboveItATextKeepsTodaysSizeWhereTodaysFitsItsRoom() {
        // Today's size is the one before round 2, which drew today's sp at the phone's scale. A
        // number that shares its column with the label and the clock line (the two-column block,
        // the stacked card, the single cell) has its share of the height as its room, and, wherever
        // that column fits at 100 %, what the column leaves it beside the label and the clock line at
        // their 100 % size. The strip's number has half the strip's height and half its width. A row
        // of the list has its height to itself, so its room is that height at the code's line model,
        // and its width (Today.rowBudget).
        for (scale in enlarged()) for ((w, h) in cells()) for (twelveHour in listOf(false, true)) for (text in texts) {
            val today = Today.fit(w, h, twelveHour, text)
            val now = PrayerWidgetFit.choose(w, h, twelveHour, text, scale)
            if (now::class != today::class) continue
            val where = "$scale: $w x $h, 12h $twelveHour, $text"
            val number = text != null
            // Where the column's fit at 100 % is within the rounding of two sums, the code and this
            // test may read it either way: not held here.
            if (abs(Today.column(today, number, WidgetTextScale.Default) - Today.columnHeight(today, h)) < 0.01f) continue
            val budget = Today.countdownBudget(w, h, twelveHour, text)
            val column = if (number && Today.columnFits(today, number, h)) Today.numberColumnRoom(today, h) else Float.POSITIVE_INFINITY
            assertNumberKeptOrLargestThatFits(scale, today.countdown(), now.countdown(), budget, column, Today.least(now), "$where number")
            if (today is TwoColumnFit && now is TwoColumnFit) {
                // The rows' room beside the block as it is drawn now: a block as wide as its number.
                val rows = Today.rowBudget(w, h, twelveHour, now.leftWidthDp, scale)
                assertKeptOrLargestThatFits(scale, today.rowSp, now.rowSp, rows, 11f, "$where rows")
            }
        }
    }

    /**
     * [now] is [todays], the same sp, wherever [todays] drawn at [scale] fits its [room]. Where it
     * no longer does, [now] draws at the largest size that fits, never below the size [todays] draws
     * at 100 % nor below the card's [least] sp (a block widened by its number can leave the rows less
     * room than they had at 100 %; the longest name then gives at its end).
     */
    private fun assertKeptOrLargestThatFits(scale: WidgetTextScale, todays: Float, now: Float, room: Float, least: Float, where: String) {
        if (scale.dp(todays) <= room) assertEquals(todays, now, "$where keeps today's size")
        else assertNear(maxOf(room, todays, scale.dp(least)), scale.dp(now), 0.01f, where)
    }

    /**
     * The number: [todays] wherever that drawn at [scale] fits both its own [room] and what its
     * [column] leaves it. Elsewhere the size its own room gives it (as [assertKeptOrLargestThatFits]),
     * and where that passes what the column leaves, that: never below [todays]' 100 % size, which the
     * column holds wherever it fits at 100 %, though it may be below the card's [least] sp.
     */
    private fun assertNumberKeptOrLargestThatFits(
        scale: WidgetTextScale,
        todays: Float,
        now: Float,
        room: Float,
        column: Float,
        least: Float,
        where: String,
    ) {
        if (scale.dp(todays) <= minOf(room, column)) return assertEquals(todays, now, "$where keeps today's size")
        val own = if (scale.dp(todays) <= room) scale.dp(todays) else maxOf(room, todays, scale.dp(least))
        assertNear(minOf(own, column), scale.dp(now), 0.01f, where)
    }

    @Test
    fun aboveItARowDrawsAsBeforeRoundTwoWhereThatFitsWhole() {
        // The review's measure: before round 2 the launcher drew today's sp at the phone's scale.
        // Wherever that size still fits whole in the card as it is drawn now (its line, 15/11 of its
        // size, within its fifth of the list inside the inset, and the longest row beside the block),
        // a row is drawn at that size, not smaller. (The strip's number keeps its 100 % room, so the
        // label and the time beside it keep their width: aboveItACardsTextColumnFitsWhereverItFitsAtTheDefaultSize.)
        val line = MIN_ROW_HEIGHT_DP / 11f
        var rows = 0
        for (scale in enlarged()) for ((w, h) in cells()) for (twelveHour in listOf(false, true)) for (text in texts) {
            val today = Today.fit(w, h, twelveHour, text)
            val now = PrayerWidgetFit.choose(w, h, twelveHour, text, scale)
            val where = "$scale: $w x $h, 12h $twelveHour, $text"
            if (today is TwoColumnFit && now is TwoColumnFit) {
                val before = scale.dp(today.rowSp)
                val fifth = (Today.listHeight(h) - now.listInsetDp * 2) / 5f
                val listWidth = (w - 44f) - now.leftWidthDp - 8f
                val em = if (twelveHour) 11.68f else 10.1f
                if (line * before <= fifth - 0.001f && before * em <= listWidth - 0.001f) {
                    rows++
                    assertTrue(scale.dp(now.rowSp) >= before - 0.001f, "$where: rows ${scale.dp(now.rowSp)} dp, $before before round 2")
                }
            }
        }
        assertTrue(rows > 250_000, "$rows rows")
    }

    @Test
    fun aboveItACardsTextColumnFitsWhereverItFitsAtTheDefaultSize() {
        // The review of the follow-ups: wherever a card's texts fit their column at 100 % (label,
        // number and clock line, each on its line at the code's line model, with the gaps between
        // them, within the card's height inside its padding; on the strip the label over its time),
        // they fit it at the phone's size, Android's own curves included, where the number hardly
        // grows from 30 sp while the label and the clock line grow by up to 90 %. Before this the
        // strip's label and time ran past its height in 3,078 of 7,560 strips 150-400 x 60-79 dp at
        // Android's 180 %, and the Pixel's 190 x 190 2x2 cut its clock line at 180 and 200 %.
        var checked = 0
        var grown = 0
        for (scale in enlarged()) for ((w, h) in cells()) for (twelveHour in listOf(false, true)) for (text in texts) {
            val today = Today.fit(w, h, twelveHour, text)
            val now = PrayerWidgetFit.choose(w, h, twelveHour, text, scale)
            if (now::class != today::class) continue
            val number = text != null
            val height = Today.columnHeight(today, h)
            // Fits at 100 % by more than the rounding of two sums (a column already past its height
            // at 100 % is cut by design, and left as it is).
            if (Today.column(today, number, WidgetTextScale.Default) > height - 0.01f) continue
            checked++
            if (Today.column(today, number, scale) > height) grown++
            val drawn = Today.column(now, number, scale)
            assertTrue(drawn <= height + 0.01f, "$scale: $w x $h, 12h $twelveHour, $text: the ${now::class.simpleName}'s texts take $drawn dp in $height")
        }
        // The sweep reaches the cards whose texts, at today's sizes drawn at the phone's scale, would pass.
        assertTrue(checked > 500_000 && grown > 10_000, "$checked columns, $grown that today's sizes would cut")
    }

    @Test
    fun theReviewsColumnsKeepTheirLabelAndClockWhole() {
        val line = MIN_ROW_HEIGHT_DP / 11f
        // A 155 x 70 strip at Android's 180 %: its number stays in its 100 % room, 35 dp (30.2 sp), so
        // the label and the time beside it keep their 50 dp of width, and they draw at their 100 %
        // size, 13 dp: two lines of 35.5 dp in the strip's 54. Keeping the number's 35 sp (39.46 dp)
        // had left them 41.7 dp of width, and at 13 sp (23 dp) their two lines took 62.7 dp.
        val at180 = AndroidFontScale.curve(1.8f, api = 34)
        val strip = assertIs<StripFit>(PrayerWidgetFit.choose(155f, 70f, false, "1:05", at180))
        assertNear(35f, at180.dp(strip.countdownSp), 0.001f)
        assertNear(13f, at180.dp(strip.smallSp), 0.001f)
        // A 150 x 60 strip at Android's 150 %, where a 30 sp number draws 30 dp: the number keeps its
        // 30 sp, and the label and the time, which would draw 20 dp (two lines of 54.5 dp in 44),
        // draw at their 100 % 13 dp.
        val at150 = AndroidFontScale.curve(1.5f, api = 36)
        val short = assertIs<StripFit>(PrayerWidgetFit.choose(150f, 60f, false, "1:05", at150))
        assertEquals(30f, short.countdownSp)
        assertNear(13f, at150.dp(short.smallSp), 0.001f)
        assertTrue(2f * line * at150.dp(short.smallSp) <= 44f)
        // The Pixel's 190 x 190 2x2 at Android's 180 % and 200 %: the 72 sp number fits what its column
        // leaves it (73.9 and 75.2 dp of 76.67), and the label and the clock line, which would draw
        // 26.8 and 31.8 dp at 180 %, 29 and 35 dp at 200 % (a column of 192.5 and 201.9 dp in 170),
        // draw at their 100 % 17 and 22 dp.
        for (fontScale in listOf(1.8f, 2f)) {
            val curve = AndroidFontScale.curve(fontScale, api = 36)
            val square = assertIs<StackedFit>(PrayerWidgetFit.choose(190f, 190f, false, "1:05", curve))
            assertEquals(72f, square.countdownSp, "at $fontScale")
            assertNear(17f, curve.dp(square.labelSp), 0.001f, "at $fontScale label")
            assertNear(22f, curve.dp(square.clockSp), 0.001f, "at $fontScale clock")
            val column = line * (curve.dp(square.labelSp) + curve.dp(square.countdownSp) + curve.dp(square.clockSp)) + square.gapDp * 1.6f
            assertTrue(column <= 170f, "at $fontScale the column is $column dp")
        }
        // At a straight-line 115 % (Android 13 and older) the same card's number would draw 82.8 dp in
        // its 83.6 dp share; beside the label and the clock line at 17 and 22 dp the column leaves it
        // (170 - 39 x 15/11) / (15/11 + 0.16) = 76.67 dp, still above its 72 dp at 100 %.
        val linear = WidgetTextScale.linear(1.15f)
        val older = assertIs<StackedFit>(PrayerWidgetFit.choose(190f, 190f, false, "1:05", linear))
        assertNear(76.6706f, linear.dp(older.countdownSp), 0.01f)
        assertNear(17f, linear.dp(older.labelSp), 0.001f)
        assertNear(22f, linear.dp(older.clockSp), 0.001f)
    }

    @Test
    fun theReviewsCardsDrawTheirRowsAsBeforeRoundTwo() {
        // A 380 x 170 4x2 at Android's 115 %: before round 2 its rows drew 14.62 sp at 16.92 dp, a
        // 23.1 dp line in a 25.2 dp fifth, the longest row 171 dp in 222 dp: nothing cut. They had
        // shrunk to 14.62 dp, their 58 % share of the fifth.
        val at115 = AndroidFontScale.curve(1.15f, api = 34)
        val wide = assertIs<TwoColumnFit>(PrayerWidgetFit.choose(380f, 170f, false, "1:05", at115))
        assertNear(14.616f, wide.rowSp, 0.0001f)
        assertNear(16.92f, at115.dp(wide.rowSp), 0.01f)
        // At 130 % that size (19.23 dp) no longer fits the fifth: the rows draw at the largest that
        // does, 25.2 x 11 / 15 = 18.48 dp, not at 14.62.
        val at130 = AndroidFontScale.curve(1.3f, api = 34)
        val wider = assertIs<TwoColumnFit>(PrayerWidgetFit.choose(380f, 170f, false, "1:05", at130))
        assertNear(18.48f, at130.dp(wider.rowSp), 0.01f)
        // Straight-line 115 %: a 346 x 172 card of 24-hour times keeps 17.08 dp (had 14.85), its
        // longest row 172.5 dp in the 172.54 dp beside its 121.46 dp block.
        val linear = WidgetTextScale.linear(1.15f)
        val card = assertIs<TwoColumnFit>(PrayerWidgetFit.choose(346f, 172f, false, "1:05", linear))
        assertNear(17.0752f, linear.dp(card.rowSp), 0.001f)
    }

    @Test
    fun aboveItNoTextIsDrawnSmallerThanAtTheDefaultSize() {
        // Within a card (a card that gives way draws its own sizes): the number, the label, the clock
        // line, the strip's small text, the list's rows and the stacked card's gap. The rows too
        // where the number keeps its size and so widens its block: the longest name then gives at
        // its end, not the rows' size (at 115 % a 333 x 178 card of 12-hour times drew its rows at
        // 13.66 dp, 14.95 at 100 %).
        for (scale in enlarged()) for ((w, h) in cells()) for (twelveHour in listOf(false, true)) for (text in texts) {
            val today = Today.fit(w, h, twelveHour, text)
            val now = PrayerWidgetFit.choose(w, h, twelveHour, text, scale)
            if (now::class != today::class) continue
            val where = "$scale: $w x $h, 12h $twelveHour, $text"
            for ((todays, nows) in drawn(today, WidgetTextScale.Default).zip(drawn(now, scale))) {
                assertTrue(nows.second >= todays.second - 0.01f, "$where: ${nows.first} ${nows.second} dp, ${todays.second} at 100 %")
            }
        }
    }

    @Test
    fun aboveItTheRowsKeepTheirDefaultSizeBesideAWiderBlock() {
        // A 360 dp phone's 4x2, about 333 x 178, with 12-hour times. At 100 % the number is 40 sp in a
        // 106.4 dp block and the rows 14.95 sp, the longest row exactly as wide as the list. At 115 %
        // the number keeps its 40 sp (46 dp in a room of 46.06), its block is 121.46 dp, and the rows
        // keep their 14.95 dp beside it: the longest name gives at its end, the rows do not shrink.
        val atDefault = assertIs<TwoColumnFit>(PrayerWidgetFit.choose(333f, 178f, true, "1:05", WidgetTextScale.Default))
        assertNear(14.94863f, atDefault.rowSp, 0.001f)
        val scale = WidgetTextScale.linear(1.15f)
        val now = assertIs<TwoColumnFit>(PrayerWidgetFit.choose(333f, 178f, true, "1:05", scale))
        assertEquals(40f, now.countdownSp)
        assertNear(121.46f, now.leftWidthDp, 0.001f)
        assertNear(atDefault.rowSp, scale.dp(now.rowSp), 0.001f)
        // Where the room beside the block still holds a larger row, the row is the largest that fits,
        // as before: a big 4x2 (350 x 200, 24-hour times) at 130 % draws its rows at 16.79 dp.
        val big = assertIs<TwoColumnFit>(PrayerWidgetFit.choose(350f, 200f, false, "1:05", WidgetTextScale.linear(1.3f)))
        assertNear(16.79f, WidgetTextScale.linear(1.3f).dp(big.rowSp), 0.01f)
    }

    /** Every size a card draws, by name, in dp: its texts at [scale], and the stacked card's gap. */
    private fun drawn(fit: PrayerCardFit, scale: WidgetTextScale): List<Pair<String, Float>> = when (fit) {
        is TwoColumnFit -> listOf("number" to fit.countdownSp, "label" to fit.labelSp, "clock" to fit.clockSp, "rows" to fit.rowSp)
            .map { (name, sp) -> name to scale.dp(sp) }
        is StackedFit -> listOf("number" to fit.countdownSp, "label" to fit.labelSp, "clock" to fit.clockSp)
            .map { (name, sp) -> name to scale.dp(sp) } + ("gap" to fit.gapDp)
        is StripFit -> listOf("number" to fit.countdownSp, "small" to fit.smallSp).map { (name, sp) -> name to scale.dp(sp) }
        is TinyFit -> listOf("number" to fit.countdownSp, "label" to fit.labelSp).map { (name, sp) -> name to scale.dp(sp) }
    }

    @Test
    fun whereTheNumberShrankOrTheirColumnWouldBeCutTheLabelAndClockDrawAtTheirDefaultSize() {
        // Otherwise a label and a clock line sized in sp from a shrunk number grow past the share of
        // the card the number leaves them: at twice the size the 2x2's label drew 22.6 dp, not 17.
        // And where the number keeps its size (from 30 sp Android 14's curves hardly grow it) they
        // would grow past their column: the label and the clock line at today's sp, drawn at the
        // phone's size, beside the number as drawn, would pass the card's height where at 100 % they
        // fit. Elsewhere they keep today's sp.
        var held = 0
        for (scale in enlarged()) for ((w, h) in cells()) for (twelveHour in listOf(false, true)) for (text in texts) {
            val today = Today.fit(w, h, twelveHour, text)
            val now = PrayerWidgetFit.choose(w, h, twelveHour, text, scale)
            if (now::class != today::class) continue
            val number = text != null
            val height = Today.columnHeight(today, h)
            val wouldBe = Today.columnBeside(today, now.countdownSp, number, scale)
            // Within the rounding of two sums of the height either way: not held here.
            if (abs(Today.column(today, number, WidgetTextScale.Default) - height) < 0.01f || abs(wouldBe - height) < 0.01f) continue
            val shrunk = now.countdownSp < today.countdownSp
            val cut = Today.columnFits(today, number, h) && wouldBe > height
            val where = "$scale: $w x $h, 12h $twelveHour, $text"
            if (cut && !shrunk) held++
            for ((todays, nows) in others(today).zip(others(now))) {
                if (shrunk || cut) assertNear(todays, scale.dp(nows), 0.01f, where) else assertEquals(todays, nows, where)
            }
        }
        assertTrue(held > 10_000, "$held cards held for their column alone")
    }

    private fun others(fit: PrayerCardFit): List<Float> = when (fit) {
        is TwoColumnFit -> listOf(fit.labelSp, fit.clockSp)
        is StackedFit -> listOf(fit.labelSp, fit.clockSp)
        is StripFit -> listOf(fit.smallSp)
        is TinyFit -> listOf(fit.labelSp)
    }

    @Test
    fun aboveItACardGivesWayExactlyWhereItsLeastTextNoLongerFits() {
        // Both ways: a card whose least text fits its room stays the card it is at 100 %, and one
        // whose least text no longer fits gives way. The list's room is its height, five rows of
        // 11 sp each on its own line (15 dp at 100 %), not the 58 % of a row's fifth its letters are
        // sized to; the strip's number gives way for its half of the width, never for the height;
        // and with no honest countdown (null) there is no number to cut.
        // A two-column card that gives way takes the stacked card, as round 2 drew it, wherever its
        // heading and its number fit the cell's height by the line model (a clock line that would not is
        // left out; the owner's answer to W6 of 29 November 2026); where they would not, the stacked card
        // with its number shrunk to what its column leaves it beside the heading, wherever that number is
        // at least the 100 % card's and the single cell's (owner call A2, choice 3), and
        // the single cell's card elsewhere.
        for (scale in enlarged()) for ((w, h) in cells()) for (twelveHour in listOf(false, true)) for (text in texts) {
            val now = PrayerWidgetFit.choose(w, h, twelveHour, text, scale)
            val where = "$scale: $w x $h, 12h $twelveHour, $text"
            val number = text != null
            val stackedFits = !number || fits(scale, Today.stackedBudget(w, h, text), 24f)
            val given = PrayerWidgetFit.roundTwoCard(w, h, twelveHour, text, scale)
            val headingAndNumber = (given as? StackedFit)?.let { Today.headingAndNumber(it, number, scale) }
            // A column over the height by no more than a float's rounding fits, as the fit allows it (0.01 dp).
            val stackedHolds = headingAndNumber != null && headingAndNumber <= h - 20f + 0.01f
            val today = Today.fit(w, h, twelveHour, text)
            val shrinkHolds = number && given is StackedFit &&
                Today.shrunkNumber(given, h, scale) >= maxOf(today.countdownSp, scale.dp(PrayerWidgetFit.singleCell(w, h, text, scale).countdownSp))
            val expected = when (today) {
                is TwoColumnFit -> when {
                    (!number || fits(scale, Today.twoColumnCountdownBudget(w, h), 22f)) && fiveRowsFit(h, scale) -> TwoColumnFit::class
                    stackedFits && (stackedHolds || shrinkHolds) -> StackedFit::class
                    else -> TinyFit::class
                }
                is StackedFit -> if (stackedFits) StackedFit::class else TinyFit::class
                is StripFit -> if (!number || fits(scale, Today.stripWidthBudget(w, text), 18f)) StripFit::class else TinyFit::class
                is TinyFit -> TinyFit::class
            }
            assertEquals(expected, now::class, where)
            if (now is TwoColumnFit && Today.listHeight(h) >= 5f * MIN_ROW_HEIGHT_DP) {
                // The rows as drawn, each on its line, fit the list inside its inset (where five
                // rows fit at 100 %: below that the list is cut by design, as it always was).
                val rows = 5f * MIN_ROW_HEIGHT_DP / 11f * scale.dp(now.rowSp)
                assertTrue(rows <= Today.listHeight(h) - now.listInsetDp * 2 + 0.01f, "$where: rows $rows")
            }
        }
    }

    @Test
    fun aWideCardThatGivesWayTakesTheStackedCardAndLeavesOutAClockLineThatWouldBeCut() {
        // The owner's answer to W6 of 29 November 2026 (it replaces W6's choice 2): a wide card that gives
        // way takes the stacked card again, "Fajr in" over the number, its clock line left out where it
        // would not fit whole. Where even the heading and the number would not fit, owner call A2,
        // choice 3: the number shrinks to what the column leaves it beside the heading, and
        // the single cell's card only where that number would be smaller than the 100 % card's or the
        // single cell's.
        val line = MIN_ROW_HEIGHT_DP / 11f
        // At Android's 105 % a 232 x 80 card's stacked card would take 67.3 dp for its heading and number
        // alone in 60: the number shrinks to the 30.23 dp the column leaves beside the heading (11.55 dp),
        // just over the single cell's 30, the two in 60 dp, the clock line left out.
        val at105 = AndroidFontScale.curve(1.05f, api = 36)
        val card = PrayerWidgetFit.choose(232f, 80f, false, "1:05", at105)
        val short = assertIs<StackedFit>(card, "232 x 80 at 1.05: the ${card::class.simpleName}'s texts take ${Today.column(card, true, at105)} dp in ${Today.columnHeight(card, 80f)}")
        assertTrue(!short.drawsClock)
        assertTrue(Today.headingAndNumber(short, true, at105) <= 60f + 0.01f)
        assertNear(30.233f, at105.dp(short.countdownSp), 0.01f, "232 x 80 at 1.05")
        // The cells shot on emulator-5562: 326 x 93 (the 4x1 at a display density of 585), whose heading and
        // number take about 75 dp of its 73 at round 2's sizes, shrinks its number to its column at 105, 130
        // and 200 %; the launcher's own 4x1, 396 x 118, at 130 %, where the heading keeps today's 14 sp
        // (18.8 dp) beside a number that keeps its size and the two take 101.6 dp of its 98, shrinks its
        // number to 49.4 dp; and at 200 % it draws the stacked card as round 2 drew it, the number shrunk
        // to its room and the heading at its 100 % 14 dp, the two in 95.1 dp, without the clock line,
        // which would take the column to 122.3.
        for (fontScale in listOf(1.05f, 1.3f, 2f)) {
            val curve = AndroidFontScale.curve(fontScale, api = 36)
            val fit = PrayerWidgetFit.choose(326f, 93f, false, "5:27", curve)
            val stacked = assertIs<StackedFit>(fit, "326 x 93 at $fontScale: the ${fit::class.simpleName}'s texts take ${Today.column(fit, true, curve)} dp in ${Today.columnHeight(fit, 93f)}")
            val lines = Today.headingAndNumber(stacked, true, curve)
            assertTrue(lines <= 93f - 20f + 0.01f && !stacked.drawsClock, "326 x 93 at $fontScale: $lines dp in 73")
        }
        val at130four = AndroidFontScale.curve(1.3f, api = 36)
        val shrunk = assertIs<StackedFit>(PrayerWidgetFit.choose(396f, 118f, false, "5:27", at130four), "396 x 118 at 1.3")
        assertNear(49.429f, at130four.dp(shrunk.countdownSp), 0.01f, "396 x 118 at 1.3")
        assertTrue(!shrunk.drawsClock && Today.headingAndNumber(shrunk, true, at130four) <= 98f + 0.01f, "396 x 118 at 1.3")
        val at200four = AndroidFontScale.curve(2f, api = 36)
        val fourByOne = assertIs<StackedFit>(PrayerWidgetFit.choose(396f, 118f, false, "5:27", at200four), "396 x 118 at 2")
        assertTrue(!fourByOne.drawsClock, "396 x 118 at 2 draws its clock line")
        assertNear(95.1f, Today.headingAndNumber(fourByOne, true, at200four), 0.05f, "396 x 118 at 2")
        // The tall case: a 232 x 182 card at Android's 200 %, whose number no longer fits its block, takes
        // the stacked card as round 2 drew it: its column at 100 % passes the cell (162.88 dp in 162), so its
        // texts keep today's sp, the number 72 sp (75.2 dp) and the heading 17 sp (29 dp); the clock line,
        // which would take the column to 201.8 dp, is left out.
        val at200 = AndroidFontScale.curve(2f, api = 36)
        val tall = assertIs<StackedFit>(PrayerWidgetFit.choose(232f, 182f, false, "1:05", at200))
        assertEquals(72f, tall.countdownSp)
        assertEquals(17f, tall.labelSp)
        assertTrue(!tall.drawsClock)
        assertNear(149.6f, Today.headingAndNumber(tall, true, at200), 0.05f)
        // Two dp shorter and two dp taller, the stacked card too.
        assertIs<StackedFit>(PrayerWidgetFit.choose(232f, 180f, false, "1:05", at200))
        assertIs<StackedFit>(PrayerWidgetFit.choose(232f, 184f, false, "1:05", at200))
    }

    @Test
    fun whereverACardGivesWayTheCardItTakesFitsWhole() {
        // Over every cell, clock and text, at Android's curves and straight-line scales: wherever a card
        // gives way, its texts in the card it takes, each on its line at the code's line model, fit the
        // cell's height inside the padding as they are drawn at the phone's size; a stacked card's clock
        // line only where it is drawn. (At 100 % and below nothing gives way:
        // atTheDefaultTextSizeEveryCardIsTodays.) A strip that gives way for its width in a cell whose
        // single cell's card passes its height even at 100 % is not held here: that give-way is the
        // owner's call (owner-calls.md W7).
        var given = 0
        var tiny = 0
        var stacked = 0
        var withoutTheClock = 0
        for (scale in enlarged()) for ((w, h) in cells()) for (twelveHour in listOf(false, true)) for (text in texts) {
            val today = Today.fit(w, h, twelveHour, text)
            val now = PrayerWidgetFit.choose(w, h, twelveHour, text, scale)
            if (now::class == today::class) continue
            val where = "$scale: $w x $h, 12h $twelveHour, $text: ${today::class.simpleName} to ${now::class.simpleName}"
            val number = text != null
            val height = Today.columnHeight(now, h)
            val atDefault = when (now) {
                is StackedFit -> Today.column(Today.stackedAtDefault(w, h, text), number, WidgetTextScale.Default)
                is TinyFit -> Today.column(Today.tinyAtDefault(w, h, text), number, WidgetTextScale.Default)
                else -> error("$where: a card gives way only to the stacked card or the single cell's card")
            }
            if (today is StripFit && atDefault > height + 0.01f) continue
            given++
            if (now is StackedFit) {
                stacked++
                if (!now.drawsClock) withoutTheClock++
                val drawn = if (now.drawsClock) Today.column(now, number, scale) else Today.headingAndNumber(now, number, scale)
                assertTrue(drawn <= height + 0.01f, "$where: its texts take $drawn dp in $height (its clock line drawn: ${now.drawsClock})")
            } else {
                val drawn = Today.column(now, number, scale)
                tiny++
                assertTrue(drawn <= height + 0.01f, "$where: its texts take $drawn dp in $height")
            }
        }
        assertTrue(given > 200_000 && tiny > 20_000 && stacked > 100_000 && withoutTheClock > 50_000, "$given given way: $tiny single cell's cards, $stacked stacked cards, $withoutTheClock without their clock line")
    }

    @Test
    fun atTheFirstStepsAboveTheDefaultTheCodesWideCellsKeepTheirList() {
        // The 4x2 the code names (267 x 150) and a 300 x 140 cell keep their list until five 11 sp
        // rows or the 22 sp number no longer fit: what larger text cuts before that is the end of
        // the longest bilingual names, which give by design (on the 4x2 from 115 %).
        for ((cell, fontScale) in listOf(
            (267f to 150f) to 1.15f, (267f to 150f) to 1.3f, (267f to 150f) to 1.5f,
            (300f to 140f) to 1.05f, (300f to 140f) to 1.15f, (300f to 140f) to 1.45f,
        )) {
            val (w, h) = cell
            assertIs<TwoColumnFit>(PrayerWidgetFit.choose(w, h, false, "1:05", WidgetTextScale.linear(fontScale)), "$w x $h at $fontScale")
        }
        // At 130 % the 4x2's rows are drawn at the least 11 sp (14.3 dp), each in a fifth of 106 dp.
        val wide = assertIs<TwoColumnFit>(PrayerWidgetFit.choose(267f, 150f, false, "1:05", WidgetTextScale.linear(1.3f)))
        assertEquals(11f, wide.rowSp)
        assertEquals(8f, wide.listInsetDp)
        // From 150 % five 11 sp rows need 112.5 dp, and 300 x 140's list has 112: the list gives way to
        // the stacked card, its heading and number in 112.8 dp of its 120, its clock line left out (the
        // column would be 145.1 dp, as at 100 %).
        val short = assertIs<StackedFit>(PrayerWidgetFit.choose(300f, 140f, false, "1:05", WidgetTextScale.linear(1.5f)))
        assertTrue(!short.drawsClock)
        // From 162 % the 4x2's number no longer fits its block (22 sp, 35.6 dp, in 35.5): the stacked card,
        // its heading and number in 119.8 dp of its 130, without the clock line (153.7 dp with it).
        val wider = assertIs<StackedFit>(PrayerWidgetFit.choose(267f, 150f, false, "1:05", WidgetTextScale.linear(1.62f)))
        assertTrue(!wider.drawsClock)
    }

    @Test
    fun aStripGivesWayForItsWidthAlone() {
        val twice = WidgetTextScale.linear(2f)
        // 250 x 70 at twice the size: the least number, 18 sp, draws 36 dp, one 49 dp line in the
        // strip's 54. Half the height (35 dp) is the size the number is drawn at 100 %, not a reason
        // to give way, so the strip keeps its number, its label and its time, the label and the time
        // at 13 dp.
        val strip = assertIs<StripFit>(PrayerWidgetFit.choose(250f, 70f, false, "1:05", twice))
        assertEquals(18f, strip.countdownSp)
        assertNear(6.5f, strip.smallSp, 0.01f)
        // A short strip too: its number's 49 dp line overflows the strip's 34 dp, and the single
        // cell's name over a 28 dp number would overflow its 42 dp as well (the test below).
        assertIs<StripFit>(PrayerWidgetFit.choose(250f, 50f, false, "12:34", twice))
        // A narrow strip whose least number, 36 dp x 2.52 em = 90.7 dp, outgrows its 75 dp half of the
        // width is the single cell's card, whose number (0.46 x 70 = 32.2 dp) is larger than the
        // strip's at 100 % (150 x 0.5 / 2.52 = 29.8 dp).
        val narrow = assertIs<TinyFit>(PrayerWidgetFit.choose(150f, 70f, false, "12:34", twice))
        assertTrue(twice.dp(narrow.countdownSp) >= Today.stripWidthBudget(150f, "12:34") - 0.01f)
        // With no honest countdown that strip draws no number, so it keeps its label and its time.
        assertIs<StripFit>(PrayerWidgetFit.choose(150f, 70f, false, null, twice))
    }

    @Test
    fun whereAStripsNumberNoLongerFitsItsHeightTheSingleCellWouldNotFitEither() {
        // Why the strip gives way for its width alone. By the code's line model (a line 15/11 of its
        // size), wherever the strip's least number (18 sp) no longer fits the strip's height inside
        // its 8 dp padding, the single cell's name over its number no longer fits inside its 4 dp:
        // giving way would leave text cut and drop the time. Held up to 200 %, Android's largest.
        val line = MIN_ROW_HEIGHT_DP / 11f
        var cut = 0
        for (scale in enlarged()) for ((w, h) in cells()) for (text in texts.filterNotNull()) {
            if (h >= 80f || w < 100f) continue
            val inner = h - 16f
            if (inner < line * 18f || line * scale.dp(18f) <= inner) continue
            cut++
            val single = PrayerWidgetFit.singleCell(w, h, text, scale)
            val lines = line * (scale.dp(single.countdownSp) + scale.dp(single.labelSp))
            assertTrue(lines > h - 8f, "$scale: $w x $h, $text: the single cell's $lines dp fit ${h - 8f}")
        }
        assertTrue(cut > 1000, "$cut strips")
    }

    @Test
    fun atTwiceTheTextTheWideCardBecomesTheStackedCardWithoutItsClockLineAndTheSquaresNumberFits() {
        val scale = WidgetTextScale.linear(2f)
        // The 4x2 the code names gives way to the stacked card: its number shrinks to its 66 dp room
        // (33 sp), so its heading draws at its 100 % 17 dp, the two in 119.8 dp of the card's 130. Its
        // clock line, at its 100 % 22 dp, would take the column to 153.7 dp: left out.
        val wide = assertIs<StackedFit>(PrayerWidgetFit.choose(267f, 150f, false, "1:05", scale))
        assertEquals(33f, wide.countdownSp)
        assertEquals(8.5f, wide.labelSp)
        assertEquals(11f, wide.clockSp)
        assertTrue(!wide.drawsClock)
        assertNear(119.8f, Today.headingAndNumber(wide, true, scale), 0.05f)
        val square = assertIs<StackedFit>(PrayerWidgetFit.choose(190f, 190f, false, "1:05", scale))
        // 0.44 x 190 = 83.6 dp of height for the number (today's 72 sp drew 144 dp at twice), but its
        // column, beside the label and the clock line at 17 and 22 dp, leaves it 76.67 dp: 38.34 sp.
        assertNear(38.335f, square.countdownSp, 0.01f)
        assertNear(7.667f, square.gapDp, 0.01f)
        // Its label and clock line draw at 17 and 22 dp, as at 100 %.
        assertNear(8.5f, square.labelSp, 0.01f)
        assertNear(11f, square.clockSp, 0.01f)
    }

    @Test
    fun atTheFirstStepsAboveTheDefaultAWideCardThatFitsStaysWide() {
        // A big 4x2 (350 x 200) keeps its list at 130 %: every text still fits where it is.
        val scale = WidgetTextScale.linear(1.3f)
        val wide = assertIs<TwoColumnFit>(PrayerWidgetFit.choose(350f, 200f, false, "1:05", scale))
        assertTrue(scale.dp(wide.rowSp) <= Today.rowBudget(350f, 200f, false, wide.leftWidthDp, scale) + 0.01f)
        assertTrue(wide.rowSp > 11f, "${wide.rowSp}")
        // The block is as wide as its number is drawn, so the list beside it never runs under it.
        assertNear(scale.dp(wide.countdownSp) * 2.51f + 6f, wide.leftWidthDp, 0.01f)
    }

    @Test
    fun theScalesInverseDrawsAtTheRoomItWasGiven() {
        val curve = AndroidFontScale.curve(2f, api = 36)
        for (dp in listOf(11f, 22f, 33.3f, 66f, 140f)) {
            assertNear(dp / 2f, WidgetTextScale.linear(2f).sp(dp), 0.001f)
            val sp = curve.sp(dp)
            assertTrue(curve.dp(sp) <= dp + 0.001f && curve.dp(sp) > dp - 0.01f, "$dp -> $sp -> ${curve.dp(sp)}")
        }
        assertEquals(12.5f, WidgetTextScale.Default.sp(12.5f))
        assertEquals(12.5f, WidgetTextScale.Default.dp(12.5f))
    }

    // -- helpers -------------------------------------------------------------------------------

    /**
     * Text sizes above the default: straight lines, as before Android 14, and Android's own curves,
     * at every size its tables name (105 to 200 %) and between them, where it interpolates two
     * tables (125, 140, 165, 190 %); and Android 14's at 120 and 125 %, which it interpolates
     * between 115 and 130 %, having no 120 % table.
     */
    private fun enlarged() = listOf(
        WidgetTextScale.linear(1.15f),
        WidgetTextScale.linear(1.3f),
        WidgetTextScale.linear(1.5f),
        WidgetTextScale.linear(2f),
    ) + listOf(1.05f, 1.1f, 1.15f, 1.2f, 1.25f, 1.3f, 1.4f, 1.5f, 1.65f, 1.8f, 1.9f, 2f).map { AndroidFontScale.curve(it, api = 36) } +
        listOf(1.2f, 1.25f).map { AndroidFontScale.curve(it, api = 34) }

    /** Whether a least size fits its room at the phone's scale, or overflows it at 100 % too. */
    private fun fits(scale: WidgetTextScale, budget: Float, least: Float) =
        budget < least || scale.dp(least) <= budget

    /** Whether five rows at the least size, each on its own line, fit the list's height, or do not at 100 % either. */
    private fun fiveRowsFit(h: Float, scale: WidgetTextScale): Boolean {
        val listHeight = Today.listHeight(h)
        return listHeight < 5f * MIN_ROW_HEIGHT_DP || 5f * (MIN_ROW_HEIGHT_DP * scale.dp(11f) / 11f) <= listHeight
    }

    private fun PrayerCardFit.countdown() = countdownSp

    private fun assertNear(expected: Float, actual: Float, tolerance: Float = 0.0001f, where: String = "") =
        assertTrue(abs(expected - actual) <= tolerance, "${if (where.isEmpty()) "" else "$where: "}expected $expected, was $actual")
}

/** One prayer row at the least row size (11 sp) on its own line, in dp, at 100 %: the code's own line model. */
private const val MIN_ROW_HEIGHT_DP = 15f

/**
 * The layout of the prayer widget as `TaqwaGlanceWidget.kt` worked it out before round 2, copied
 * formula for formula (Dp and TextUnit read as their Float values, the same operations in the same
 * order), so the test can hold today's cards to the last bit.
 */
private object Today {
    private const val COUNTDOWN_EM = 2.51f
    private const val LONGEST_ROW_EM = 10.1f
    private const val DAY_PERIOD_MARKER_EM = 1.58f

    private fun Float.sp(min: Float, max: Float): Float = coerceIn(min, max)

    private fun countdownEm(text: String): Float =
        text.count { it.isDigit() } * 0.56f + text.count { !it.isDigit() } * 0.28f

    private fun em(text: String?) = text?.let { countdownEm(it) } ?: COUNTDOWN_EM

    fun twoColumnMinWidth(twelveHour: Boolean) = if (twelveHour) 250f else 230f

    fun fit(w: Float, h: Float, twelveHour: Boolean, text: String?): PrayerCardFit = when {
        h < 80f && w < 100f -> tiny(w, h, text)
        h < 80f -> strip(w, h, text)
        w >= twoColumnMinWidth(twelveHour) -> twoColumn(w, h, twelveHour)
        else -> stacked(w, h, text)
    }

    /** The stacked card the cell would draw at 100 %, whichever card it draws there. */
    fun stackedAtDefault(w: Float, h: Float, text: String?): StackedFit = stacked(w, h, text)

    /** The single cell's card the cell would draw at 100 %, whichever card it draws there. */
    fun tinyAtDefault(w: Float, h: Float, text: String?): TinyFit = tiny(w, h, text)

    fun least(fit: PrayerCardFit) = when (fit) {
        is TwoColumnFit -> 22f
        is StackedFit -> 24f
        is StripFit -> 18f
        is TinyFit -> 14f
    }

    fun countdownBudget(w: Float, h: Float, twelveHour: Boolean, text: String?): Float = when (fit(w, h, twelveHour, text)) {
        is TwoColumnFit -> twoColumnCountdownBudget(w, h)
        is StackedFit -> stackedBudget(w, h, text)
        is StripFit -> stripBudget(w, h, text)
        is TinyFit -> minOf((w - 12f) / em(text), h * 0.46f)
    }

    fun twoColumnCountdownBudget(w: Float, h: Float): Float {
        val available = w - 16f * 2 - 12f
        return minOf(h * 0.28f, available * 0.40f / COUNTDOWN_EM)
    }

    fun stackedBudget(w: Float, h: Float, text: String?) = minOf((w - 10f * 2) / em(text), h * 0.44f)

    /**
     * The strip's number's room, in dp: half the strip's height and its half of the width, the room
     * it is drawn in at 100 %, which leaves the label and the time beside it their 100 % width.
     */
    fun stripBudget(w: Float, h: Float, text: String?) = minOf(h * 0.50f, stripWidthBudget(w, text))

    /** The strip's number's half of the width, beside the label and its time. */
    fun stripWidthBudget(w: Float, text: String?) = (w * 0.5f) / em(text)

    /** The size whose line, at the code's line model (15 dp for 11 sp), is [height] dp tall. */
    private fun onItsLine(height: Float) = height * 11f / MIN_ROW_HEIGHT_DP

    /** The two-column list's height inside the card's vertical padding. */
    fun listHeight(h: Float): Float {
        val padV = if (h < 110f) 8f else 14f
        return h - padV * 2
    }

    /** A text's line at the code's line model, in dp: 15/11 of its size. */
    private fun line(size: Float) = size * MIN_ROW_HEIGHT_DP / 11f

    /**
     * The height a card's texts share, in dp, as `TaqwaGlanceWidget.kt` lays them out: the block's
     * inside the card's vertical padding, the stacked card's inside its 10 dp, the strip's label and
     * time inside its 8 dp, the single cell's inside its 4 dp.
     */
    fun columnHeight(fit: PrayerCardFit, h: Float): Float = when (fit) {
        is TwoColumnFit -> listHeight(h)
        is StackedFit -> h - 20f
        is StripFit -> h - 16f
        is TinyFit -> h - 8f
    }

    /**
     * A card's texts drawn at [scale], each on its line, with the gaps `TaqwaGlanceWidget.kt` puts
     * between them: the block's label, 2 dp, number, 2 dp, clock line; the stacked card's label, its
     * gap, number, 0.6 of the gap, clock line; the strip's label over its time (two lines); the
     * single cell's short name over its number. With no honest countdown ([number] false) the number
     * and the gap above it are not drawn.
     */
    fun column(fit: PrayerCardFit, number: Boolean, scale: WidgetTextScale): Float = when (fit) {
        is TwoColumnFit -> columnOf(fit, fit.countdownSp, number, scale, fit.labelSp, fit.clockSp)
        is StackedFit -> columnOf(fit, fit.countdownSp, number, scale, fit.labelSp, fit.clockSp)
        is StripFit -> 2f * line(scale.dp(fit.smallSp))
        is TinyFit -> line(scale.dp(fit.labelSp)) + (if (number) line(scale.dp(fit.countdownSp)) else 0f)
    }

    /** A stacked card's heading and number at the phone's [scale], each on its line, with the tenth of the number between them: the card without its clock line. */
    fun headingAndNumber(fit: StackedFit, number: Boolean, scale: WidgetTextScale): Float =
        line(scale.dp(fit.labelSp)) + (if (number) fit.gapDp + line(scale.dp(fit.countdownSp)) else 0f)

    /**
     * Owner call A2, choice 3: the number, as drawn at the phone's [scale], that a stacked
     * card's column in a cell [h] dp tall leaves beside its heading as drawn (one line at the code's line
     * model) with a tenth of the number between them, never larger than the card's own number.
     */
    fun shrunkNumber(fit: StackedFit, h: Float, scale: WidgetTextScale): Float {
        val heading = scale.dp(fit.labelSp) * (MIN_ROW_HEIGHT_DP / 11f)
        val room = (h - 20f - heading) / (0.10f + MIN_ROW_HEIGHT_DP / 11f)
        return scale.dp(scale.sp(minOf(room, scale.dp(fit.countdownSp))))
    }

    /** Today's card's texts at the phone's [scale] beside a number of [numberSp], as the code weighs its hold. */
    fun columnBeside(today: PrayerCardFit, numberSp: Float, number: Boolean, scale: WidgetTextScale): Float = when (today) {
        is TwoColumnFit -> columnOf(today, numberSp, number, scale, today.labelSp, today.clockSp)
        is StackedFit -> columnOf(today, numberSp, number, scale, today.labelSp, today.clockSp)
        is StripFit -> 2f * line(scale.dp(today.smallSp))
        is TinyFit -> line(scale.dp(today.labelSp)) + (if (number) line(scale.dp(numberSp)) else 0f)
    }

    private fun columnOf(fit: PrayerCardFit, numberSp: Float, number: Boolean, scale: WidgetTextScale, labelSp: Float, clockSp: Float): Float {
        val texts = line(scale.dp(labelSp)) + line(scale.dp(clockSp))
        val numberLine = line(scale.dp(numberSp))
        return when (fit) {
            is StackedFit -> {
                val gap = scale.dp(numberSp) * 0.10f
                texts + (if (number) gap + numberLine else 0f) + gap * 0.6f
            }
            else -> texts + (if (number) 2f + numberLine else 0f) + 2f
        }
    }

    /** Whether today's card's texts fit their column at 100 %. */
    fun columnFits(today: PrayerCardFit, number: Boolean, h: Float) = column(today, number, WidgetTextScale.Default) <= columnHeight(today, h)

    /**
     * The most a number may be drawn at, in dp, in today's card's column beside its label and clock
     * line at their 100 % size; the strip's number is not in its column.
     */
    fun numberColumnRoom(today: PrayerCardFit, h: Float): Float = when (today) {
        is TwoColumnFit -> (listHeight(h) - line(today.labelSp) - line(today.clockSp) - 4f) / line(1f)
        is StackedFit -> (h - 20f - line(today.labelSp) - line(today.clockSp)) / (line(1f) + 0.16f)
        is TinyFit -> (h - 8f - line(today.labelSp)) / line(1f)
        is StripFit -> Float.POSITIVE_INFINITY
    }

    /**
     * The size a row's height allows, at the phone's scale: its line (the code's line model) within
     * its fifth of the list, inside the inset five rows at 11 sp leave at that scale.
     */
    fun rowHeightBudget(h: Float, scale: WidgetTextScale): Float {
        val padV = if (h < 110f) 8f else 14f
        val listHeight = h - padV * 2
        val minRow = MIN_ROW_HEIGHT_DP * scale.dp(11f) / 11f
        val listInset = ((listHeight - 5f * minRow) / 2f).coerceIn(0f, 8f)
        return onItsLine((listHeight - listInset * 2) / 5f)
    }

    /** A row's room, its line in its fifth of the list and the longest row's width, beside a block [leftWidth] wide, at the phone's scale. */
    fun rowBudget(w: Float, h: Float, twelveHour: Boolean, leftWidth: Float, scale: WidgetTextScale): Float {
        val available = w - 16f * 2 - 12f
        val rowByHeight = rowHeightBudget(h, scale)
        val longestRowEm = if (twelveHour) LONGEST_ROW_EM + DAY_PERIOD_MARKER_EM else LONGEST_ROW_EM
        val rowByWidth = (available - leftWidth - 8f) / longestRowEm
        return minOf(rowByHeight, rowByWidth)
    }

    private fun twoColumn(w: Float, h: Float, twelveHour: Boolean): TwoColumnFit {
        val padH = 16f
        val padV = if (h < 110f) 8f else 14f
        val columnGap = 12f
        val available = w - padH * 2 - columnGap
        val countdown = minOf(h * 0.28f, available * 0.40f / COUNTDOWN_EM).sp(22f, 40f)
        val leftWidth = countdown * COUNTDOWN_EM + 6f
        val label = (countdown * 0.38f).sp(12f, 15f)
        val clock = (countdown * 0.36f).sp(12f, 14f)
        val listHeight = h - padV * 2
        val listInset = ((listHeight - 5f * MIN_ROW_HEIGHT_DP) / 2f).coerceIn(0f, 8f)
        val innerHeight = listHeight - listInset * 2
        val rowByHeight = innerHeight / 5f * 0.58f
        val longestRowEm = if (twelveHour) LONGEST_ROW_EM + DAY_PERIOD_MARKER_EM else LONGEST_ROW_EM
        val rowByWidth = (available - leftWidth - 8f) / longestRowEm
        val rowText = minOf(rowByHeight, rowByWidth).sp(11f, 15f)
        return TwoColumnFit(countdown, label, clock, leftWidth, padV, listInset, rowText)
    }

    private fun stacked(w: Float, h: Float, text: String?): StackedFit {
        val pad = 10f
        val em = em(text)
        val countdown = minOf((w - pad * 2) / em, h * 0.44f).sp(24f, 72f)
        val label = (countdown * 0.27f).sp(11f, 17f)
        val clock = (countdown * 0.34f).sp(12f, 22f)
        val gap = countdown * 0.10f
        return StackedFit(countdown, label, clock, gap)
    }

    private fun strip(w: Float, h: Float, text: String?): StripFit {
        val em = em(text)
        val countdown = minOf(h * 0.50f, (w * 0.5f) / em).sp(18f, 36f)
        val small = (countdown * 0.45f).sp(11f, 13f)
        return StripFit(countdown, small)
    }

    private fun tiny(w: Float, h: Float, text: String?): TinyFit {
        val em = em(text)
        val countdown = minOf((w - 12f) / em, h * 0.46f).sp(14f, 30f)
        val label = (countdown * 0.5f).sp(9f, 12f)
        return TinyFit(countdown, label)
    }
}

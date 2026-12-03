package world.taqwa.app.widget

/**
 * The phone's text size as the launcher will draw a widget's sp, for [PrayerWidgetFit]. Glance hands
 * every font size to the launcher in sp, and the launcher draws it at the phone's text size, while
 * the widget's room is measured in dp; [dp] is what an sp draws at, and [sp] the inverse, the sp that
 * draws at a room. At the default text size and below both are the number itself, and the phone is
 * not even asked: every card is then the card it was before accessibility round 2.
 *
 * The Android widget builds it from `TypedValue.applyDimension(COMPLEX_UNIT_SP, …)`, so Android 14's
 * non-linear scaling, where large sizes grow less than small ones, is the platform's own.
 */
class WidgetTextScale private constructor(
    private val fontScale: Float,
    private val spToDp: (Float) -> Float,
) {
    /** Whether text is drawn larger than its sp: only then does the phone's size change a card. */
    internal val enlarged = fontScale > 1f

    /** What [sp] draws at, in dp. */
    fun dp(sp: Float): Float = if (enlarged) spToDp(sp) else sp

    /**
     * The largest sp that draws within [dp], found by halving (the phone's scale is a rising curve
     * and an sp never draws smaller than itself above the default size, so the answer lies between
     * 0 and [dp]).
     */
    fun sp(dp: Float): Float {
        if (!enlarged || dp <= 0f) return dp
        if (spToDp(dp) <= dp) return dp
        var low = 0f
        var high = dp
        repeat(40) {
            val middle = (low + high) / 2f
            if (spToDp(middle) <= dp) low = middle else high = middle
        }
        return low
    }

    override fun toString(): String = "text at $fontScale"

    companion object {
        /** The default text size: every size is the number itself. */
        val Default = WidgetTextScale(1f) { it }

        fun of(fontScale: Float, spToDp: (Float) -> Float) = WidgetTextScale(fontScale, spToDp)

        /** Text that grows in a straight line, as it did before Android 14. */
        fun linear(fontScale: Float) = WidgetTextScale(fontScale) { it * fontScale }
    }
}

/** One of the prayer widget's four cards, with every size it is drawn at. */
sealed interface PrayerCardFit {
    val countdownSp: Float
}

/** Two blocks side by side, iOS's medium widget on Android: the countdown block, then the five prayers. */
data class TwoColumnFit(
    override val countdownSp: Float,
    val labelSp: Float,
    val clockSp: Float,
    /** The countdown block, exactly as wide as "12:34" is drawn at [countdownSp]. */
    val leftWidthDp: Float,
    val padVDp: Float,
    val listInsetDp: Float,
    val rowSp: Float,
    /**
     * Whether the block draws its clock line under the number. Above the default text size it is left
     * out where it would not fit whole ([PrayerWidgetFit.choose]); everywhere else it is drawn.
     */
    val drawsClock: Boolean = true,
) : PrayerCardFit

/** The 2x2 and everything square-ish: label, countdown, clock time, stacked and centred. */
data class StackedFit(
    override val countdownSp: Float,
    val labelSp: Float,
    val clockSp: Float,
    /** Under the label; the clock line sits 0.6 of it under the countdown. */
    val gapDp: Float,
    /**
     * Whether the card draws its clock line under the number. Above the default text size it is left
     * out where it would not fit whole ([PrayerWidgetFit.choose]); everywhere else it is drawn.
     */
    val drawsClock: Boolean = true,
) : PrayerCardFit

/**
 * How tall each line of a countdown block is drawn, in em of its own size (1.8.0): the heading
 * ("Fajr in") by its script, the number and the clock line by their digits, each as the widget's
 * TextView lays it out and never counted shorter than the code's line model, 15/11 of a size, which
 * Latin text and digits keep. Arabic-Indic digits and an Arabic heading fall back to Noto Naskh
 * Arabic, whose lines are 1.70 of the size on Android 16, Bengali's 1.47; Android 9's fonts keep every
 * script within the line model (`WidgetCountdownFaces` measures them on the phone).
 * [PrayerWidgetFit.choose] reads them only above the default text size.
 *
 * The heading's Text draws two lines at most, and a heading wider than the block or the card it is
 * drawn in wraps onto its second: [headingWidthEm] is its width on one line, in em of its size in the
 * bold face it is drawn in (0 where it was not measured, and it is then counted on one line), and
 * [headingTwoLinesEm] its two lines, never counted shorter than twice the line model. The clock line
 * draws one line: [clockWidthEm] is its width in the regular face (0 where it was not measured), and a
 * clock line wider than its room would be drawn cut, so it is left out too.
 */
data class CountdownLines(
    val headingEm: Float,
    val numberEm: Float,
    val clockEm: Float,
    val headingWidthEm: Float = 0f,
    val headingTwoLinesEm: Float = 2f * headingEm,
    val clockWidthEm: Float = 0f,
) {
    companion object {
        /** Every line at the code's line model, as Latin text and digits are counted. */
        val LineModel = CountdownLines(15f / 11f, 15f / 11f, 15f / 11f)
    }
}

/** A single launcher row, two or more cells wide: label and clock, then the countdown. */
data class StripFit(
    override val countdownSp: Float,
    val smallSp: Float,
) : PrayerCardFit

/** One cell: the prayer's short name and the countdown. */
data class TinyFit(
    override val countdownSp: Float,
    val labelSp: Float,
) : PrayerCardFit

/**
 * The list's six rows, Sunrise among them, as the phone draws them, in em of the rows' size
 * ([WidgetListWidths.sixRows]), for [PrayerWidgetFit.card]'s six-row check (widget sunrise, D5):
 * [widest] is the widest row's name and time, and [box] the least height a row's box needs for the ink
 * of every row's name and time to stay whole ([PrayerWidgetFit.rowBoxEm]).
 */
data class SixRowsEm(val widest: Float, val box: Float)

/**
 * What the prayer widget draws in a cell (widget sunrise, D5): the card [PrayerWidgetFit.choose]
 * picks, and whether its list draws the day's Sunrise as a sixth row. Where it does, [fit] is that
 * two-column card with the six rows' inset and size, every other size its own; elsewhere it is the
 * chosen card itself, exactly as with Show sunrise off.
 */
data class PrayerCardChoice(val fit: PrayerCardFit, val drawsSunrise: Boolean) {
    /** The rows the card's list draws from [content]: the five prayers, and Sunrise after Fajr where [drawsSunrise]. */
    fun listRows(content: WidgetContent): List<WidgetPrayerRow> = content.listRows(drawsSunrise)

    /**
     * What a screen reader says for the card: [sentence], and on the two-column card the rows its list
     * draws after it, Sunrise among them where it is drawn (D7); [sentence] alone on every other card.
     */
    fun spoken(sentence: String, content: WidgetContent, languageTag: String): String =
        if (fit is TwoColumnFit) PrayerWidgetSpeech.withList(sentence, content, languageTag, drawsSunrise) else sentence
}

/**
 * Which card the prayer widget draws in a cell, and at which sizes (accessibility round 2, spec §6,
 * audit pl-widget-fit). The numbers are the ones `TaqwaGlanceWidget.kt` always worked out from the
 * measured cell; they moved here, unchanged, so they can be tested.
 *
 * They were worked out as if text were drawn at 100 %: every font size is the room it is given, in
 * dp, written as sp. The launcher draws sp at the phone's text size, so from about 115 % the number
 * ran out of its block and at 200 % the list was a heap of clipped rows. Above the default size a
 * text keeps today's size (today's sp, which the launcher drew at the phone's size before round 2)
 * wherever that still fits its room, and is the largest that fits where it no longer does
 * ([WidgetTextScale.sp] turns a room into the sp that draws within it), never smaller in its card
 * than at 100 %; where the number had to shrink, the card's label and clock line are drawn at their
 * 100 % size, so the card is drawn as it is at 100 %. A number that keeps its size widens its
 * block, and where the list beside it is then narrower than the rows' 100 % size needs, the rows
 * keep that size while the longest name gives at its end, as it does wherever the list is narrow.
 *
 * A text's room is what it has on the card. The number in the two-column block, in the stacked card
 * and in the single cell's card shares its column's height with the label and the clock line, so its
 * share of the height is its room there. The strip's number has half the strip's height and half its
 * width, the room it is drawn in at 100 %, and keeps it: a larger number would narrow the label and
 * the time beside it below their 100 % width. A row of the list has its height to itself, so its room
 * is that height at the code's own line model (a line 15/11 of its size, [MIN_ROW_HEIGHT_DP] for
 * 11 sp), not the share of it its letters are sized to at 100 %: its line within its fifth of the
 * list inside the inset, and the longest row within the list's width beside the block.
 *
 * Each card's texts also share a column ([TextColumn]): the label over the number over the clock
 * line, each on its line at the line model, with the gaps between them, within the card's height
 * inside its padding; on the strip, the label over its time beside the number. Wherever that column
 * fits at 100 %, it fits at the phone's size too: the label and the clock line keep today's sp
 * unless their column would then pass the height (on Android 14's curves a large number hardly grows
 * while they grow by up to 90 %), where they are drawn at their 100 % size; and where even then the
 * column would pass it, the number is the largest it leaves, never below its 100 % size, which the
 * column holds by design (a wide card's stacked card is the exception: there its number shrinks to
 * its column, A2 choice 3, below). A column that does not fit at 100 % is left as it is, as every
 * room is.
 *
 * A card gives way to the next simpler one only where its least size, drawn at the phone's size,
 * would be cut: where it leaves the room it has on the card, a room it fits at 100 %. The list
 * gives way to the stacked card when five rows at 11 sp no longer fit its height, or its least
 * number its block, and the strip gives way to the single cell's card only for its half of the
 * width (see [strip]). A number that is not drawn, with no honest countdown, is no reason to give
 * way. A room the least size already overflows at 100 % is not a large-text cut and is left as it
 * is; so is the rows' width, where the longest bilingual name is the part that gives, by design. The
 * cell widths and heights that pick a card keep their values. These are round 2's cards
 * ([roundTwoCard]).
 *
 * Above the default size each countdown block's lines are then counted at their own height by their
 * script ([CountdownLines], 1.8.0, the owner's answer of 29 November 2026 to W6), the heading on its
 * two lines wherever it is wider than the block or the card it is drawn in: a clock line that would
 * not fit whole under the number, in its height or in its width, in the two-column card's block or in
 * a stacked card, is left out rather than drawn cut, the heading and the number keeping their sizes; and where a two-column card
 * gave way and even the stacked card's heading and number would not fit the card whole, its number
 * shrinks to what the column leaves it beside the heading (A2 choice 3, [numberShrunkToItsColumn]),
 * never below the 100 % card's number nor the single cell's card's, and only where it would have to
 * does the card give way further, to the single cell's card. A column over its height by no more than
 * [FIT_TOLERANCE_DP] fits: round 2 sizes a shrunk number so its column fills the card exactly, and a
 * float's rounding must not decide it. At the default size and below, every card and every size is
 * today's to the bit, from Android 10 on.
 *
 * Below Android 10 Glance draws the countdown's medium weight bold, its digits wider than the
 * model's ([countdownEm]): there every countdown is sized by its width as measured in that face, so
 * it is whole at every text size, and the stacked card's number leaves [COUNTDOWN_WIDTH_SLACK_DP] of
 * its width for the pixels' rounding. The two-column block keeps its width wherever the measured
 * number fits it ([twoColumnHolding]).
 */
object PrayerWidgetFit {

    /** Below this height the cell is a single launcher row and the card becomes a strip. */
    private const val STRIP_MAX_HEIGHT = 80f

    /** Below this width a strip is a single cell and carries the countdown alone. */
    private const val TINY_MAX_WIDTH = 100f

    /**
     * From this width the card has room for the prayer list beside the countdown. Derived, not
     * guessed: the smallest countdown block is 61 dp, the longest row needs 11.5 sp x 10.1 em beside
     * it, plus padding and gaps, which comes to about 230 dp. A Pixel's 2x2 is 190 dp and stays a
     * stacked card; a 3x2 or 4x2 on any launcher measured so far clears it.
     *
     * This is the width for a card of 24-hour times, the default. A card whose times carry a 12-hour
     * marker needs [TWO_COLUMN_MIN_WIDTH_12_HOUR].
     */
    private const val TWO_COLUMN_MIN_WIDTH = 230f

    /**
     * The same threshold for a card showing 12-hour times ("6:32 PM"), whose longest row is
     * [LONGEST_ROW_EM] + [DAY_PERIOD_MARKER_EM] = 11.68 em instead of 10.1: the smallest countdown
     * block is 61 dp, the row needs 11.5 sp x 11.68 em (134.3 dp), plus the same 8 dp of slack,
     * 2 x 16 dp of padding and 12 dp gap: 61 + 134.3 + 8 + 32 + 12 = 247.3, which comes to about
     * 250 dp. Chosen per card, so a 24-hour widget keeps the 230 dp it always had.
     */
    private const val TWO_COLUMN_MIN_WIDTH_12_HOUR = 250f

    /** "12:34" in the widget face: two digits, a colon and two more, in em. The two-column card
     * sizes its countdown block to this worst case so the prayer list beside it never moves. */
    private const val COUNTDOWN_EM = 2.51f

    /** The longest prayer row, "Maghrib · المغرب" in bold and "18:32" beside it, in em. */
    private const val LONGEST_ROW_EM = 10.1f

    /**
     * What a 12-hour time adds to that row, "6:32 PM" against "18:32": two capitals at about 0.65 em
     * each and a space at 0.28 em. Added only to a card whose times carry a marker, so a card of
     * 24-hour times is laid out with exactly the numbers it had before the 12-hour option existed.
     */
    private const val DAY_PERIOD_MARKER_EM = 1.58f

    /** One prayer row at the smallest row size (11 sp) with its line height, in dp, at 100 %: the
     * code's line model, a line 15/11 of its size. */
    private const val MIN_ROW_HEIGHT_DP = 15f

    /**
     * What the stacked card's number leaves of its width below Android 10, where it is sized by its
     * measured width ([choose]'s `countdownWidthEm`), in dp: the TextView rounds its width up to a
     * whole pixel, and the cell and its padding are rounded to pixels too; two dp hold that at every
     * density from 1, as [ROW_WIDTH_SLACK_DP] does for the list's rows. The other cards' numbers have
     * room to spare beside their width (the single cell's 4 dp, the two-column block's 6).
     */
    private const val COUNTDOWN_WIDTH_SLACK_DP = 2f

    /**
     * What a countdown block's column may pass its height by and still fit, in dp, above the default
     * text size: a float's rounding. Round 2 shrinks a number to what its column leaves it, so the column
     * with its clock line is the height exactly, give or take 0.00002 dp; a hundredth of a dp is under a
     * tenth of a pixel at every density a phone has.
     */
    private const val FIT_TOLERANCE_DP = 0.01f

    /**
     * What the heading's and the clock line's width checks leave for the pixels' rounding, in dp: a
     * TextView is its text's width rounded up to a whole pixel, in a block or a card that is rounded to
     * pixels too; as [ROW_WIDTH_SLACK_DP]. A heading within it of its room is counted on two lines, and
     * a clock line within it is left out.
     */
    private const val TEXT_WIDTH_SLACK_DP = 2f

    /** The stacked card's padding on every side, in dp, as `TaqwaGlanceWidget.kt` draws it. */
    private const val STACKED_PAD_DP = 10f

    /** The list's rows with the day's Sunrise among them (widget sunrise, D5). */
    private const val SIX_ROWS = 6f

    /** Between a row's name and its time, as `TaqwaGlanceWidget.kt` spaces them. */
    private const val ROW_GAP_DP = 8f

    /**
     * What the six-row card's width check leaves for the launcher's rounding, in dp: the name and the
     * time are two views, each as wide as its text rounded up to a whole pixel, beside a block and a
     * gap that are rounded to pixels too; two dp hold that at every density from 1.
     */
    private const val ROW_WIDTH_SLACK_DP = 2f

    /** The cell the in-app picture of the two-column card stands for: a 360 dp phone's 4x2, about 333 x 178 dp. */
    internal const val PICTURED_WIDTH_DP = 333f
    internal const val PICTURED_HEIGHT_DP = 178f

    /**
     * The width of the countdown actually on screen, in em: a digit is about 0.56 em and the colon
     * 0.28 em in the system face. "0:08" is 1.96 em, "12:34" is 2.52. The single-block cards size
     * the number for the string they have rather than for the worst case, which is why the 2x2 no
     * longer draws a 56 sp number inside a card that could hold 70.
     */
    fun countdownEm(text: String): Float =
        text.count { it.isDigit() } * 0.56f + text.count { !it.isDigit() } * 0.28f

    /**
     * The card for a [widthDp] x [heightDp] cell. [twelveHour] is whether the card's times carry a
     * day-period marker; [countdownText] is the countdown as drawn ("1:05"), or null when there is
     * no honest countdown and no number is drawn.
     *
     * [lines] are the heights of the countdown block's lines as the phone draws them, and the heading's
     * width, read only above the default text size: there a clock line that would not fit whole is left
     * out, and a stacked card a two-column card gave way to whose heading and number would not fit whole
     * draws its number shrunk to what its column leaves it, or gives way further, to the single cell's
     * card, where that number would be smaller than at 100 % or than the single cell's card's ([numberShrunkToItsColumn]).
     * [countdownWidthEm] is the countdown's width in em in the face
     * it is drawn in below Android 10, where that face is bold; null from Android 10, where the model's
     * [countdownEm] sizes it.
     */
    fun choose(
        widthDp: Float,
        heightDp: Float,
        twelveHour: Boolean,
        countdownText: String?,
        scale: WidgetTextScale,
        lines: CountdownLines = CountdownLines.LineModel,
        countdownWidthEm: Float? = null,
    ): PrayerCardFit {
        val card = roundTwoCard(widthDp, heightDp, twelveHour, countdownText, scale, countdownWidthEm)
        if (!scale.enlarged) return card
        val drawsNumber = countdownText != null
        return when (card) {
            is TwoColumnFit -> card.copy(
                drawsClock = fits(blockColumn(card, drawsNumber, scale, lines, withClock = true), card.listHeight(heightDp)) &&
                    lines.clockWhole(scale.dp(card.clockSp), card.leftWidthDp),
            )
            is StackedFit -> {
                val inside = heightDp - STACKED_PAD_DP * 2
                val gaveWay = widthDp >= twoColumnMinWidth(twelveHour)
                val drawn = if (gaveWay && !fits(stackedColumn(card, widthDp, drawsNumber, scale, lines, withClock = false), inside)) {
                    val single = tiny(widthDp, heightDp, drawnEm(countdownText, countdownWidthEm), drawsNumber, scale, drawnEm(countdownText, null))
                    numberShrunkToItsColumn(card, widthDp, heightDp, twelveHour, countdownText, scale, lines, countdownWidthEm, single) ?: return single
                } else {
                    card
                }
                drawn.copy(
                    drawsClock = fits(stackedColumn(drawn, widthDp, drawsNumber, scale, lines, withClock = true), inside) &&
                        lines.clockWhole(scale.dp(drawn.clockSp), widthDp - STACKED_PAD_DP * 2),
                )
            }
            else -> card
        }
    }

    /**
     * The stacked card a wide card gave way to, where its heading and number at round 2's sizes would pass
     * the card (A2 choice 3): its number shrunk to what the column leaves it, or null where the single cell's
     * card [single] stays. The heading keeps the size it is drawn at, counted by its script and on its two
     * lines where it wraps; the number is the largest, as drawn, whose line by its script fits the card's
     * height inside its padding beside the heading and a tenth of the number between them (the gap
     * [stacked] gives it), the sp found through the phone's own scale. It never grows, so it stays within
     * the width [stacked] allows it, and the clock line is left out by [choose]'s own check. It is drawn
     * only at or above the floor, the larger of the number the card draws in the cell at the default text
     * size and the single cell's card's number at the phone's size: never smaller than at 100 %, nor than
     * the single cell's card would draw it. With no number drawn there is nothing to shrink.
     */
    private fun numberShrunkToItsColumn(
        card: StackedFit,
        w: Float,
        h: Float,
        twelveHour: Boolean,
        countdownText: String?,
        scale: WidgetTextScale,
        lines: CountdownLines,
        countdownWidthEm: Float?,
        single: TinyFit,
    ): StackedFit? {
        if (countdownText == null) return null
        val heading = lines.headingDp(scale.dp(card.labelSp), w - STACKED_PAD_DP * 2)
        val room = (h - STACKED_PAD_DP * 2 - heading) / (0.10f + lines.numberEm)
        val countdown = scale.sp(minOf(room, scale.dp(card.countdownSp)))
        val number = scale.dp(countdown)
        val atDefault = roundTwoCard(w, h, twelveHour, countdownText, WidgetTextScale.Default, countdownWidthEm).countdownSp
        if (number < maxOf(atDefault, scale.dp(single.countdownSp))) return null
        return card.copy(countdownSp = countdown, gapDp = number * 0.10f)
    }

    /**
     * Round 2's card for the cell, before its lines are counted ([choose]): the two-column card, which
     * gives way to the stacked card, the stacked card, which gives way to the single cell's card, and
     * the strip, which gives way to it too, each where its least size drawn at the phone's size would be
     * cut, as round 2 drew them before W6.
     */
    internal fun roundTwoCard(
        widthDp: Float,
        heightDp: Float,
        twelveHour: Boolean,
        countdownText: String?,
        scale: WidgetTextScale,
        countdownWidthEm: Float? = null,
    ): PrayerCardFit {
        val em = drawnEm(countdownText, countdownWidthEm)
        // The texts beside the number are sized from the number the model gives, so below Android 10,
        // where the number is sized by its bold width, they keep the sizes they have from Android 10.
        val textsEm = drawnEm(countdownText, null)
        // With no honest countdown no number is drawn, and a number not drawn cannot be cut.
        val drawsNumber = countdownText != null
        if (heightDp < STRIP_MAX_HEIGHT) {
            if (widthDp >= TINY_MAX_WIDTH) strip(widthDp, heightDp, em, drawsNumber, scale, textsEm)?.let { return it }
            return tiny(widthDp, heightDp, em, drawsNumber, scale, textsEm)
        }
        if (widthDp >= twoColumnMinWidth(twelveHour)) {
            twoColumnHolding(widthDp, heightDp, twelveHour, drawsNumber, scale, countdownWidthEm)?.let { return it }
        }
        stacked(widthDp, heightDp, em, drawsNumber, scale, widthSlack = countdownWidthEm != null, textsEm = textsEm)?.let { return it }
        return tiny(widthDp, heightDp, em, drawsNumber, scale, textsEm)
    }

    /** The countdown's width in em: the model's, or below Android 10 its measured width there where that is wider. */
    private fun drawnEm(countdownText: String?, countdownWidthEm: Float?): Float {
        val model = countdownText?.let { countdownEm(it) } ?: return COUNTDOWN_EM
        return if (countdownWidthEm != null) maxOf(model, countdownWidthEm) else model
    }

    private fun twoColumnMinWidth(twelveHour: Boolean) = if (twelveHour) TWO_COLUMN_MIN_WIDTH_12_HOUR else TWO_COLUMN_MIN_WIDTH

    /**
     * The two-column card, its block "12:34" wide by the model ([COUNTDOWN_EM]) and 6 dp more, or null
     * where it gives way. Below Android 10, where the countdown is measured in the bold face drawn there
     * ([countdownWidthEm]), the block widens to that width only where the number would not fit it with
     * [COUNTDOWN_WIDTH_SLACK_DP] to spare: Bengali digits of ten hours or more ("১২:৩৪", 2.80 em). Roboto
     * Bold's "12:34" (2.56 em) fits within the 6 dp beside the block at every size the card draws it,
     * so a Latin card on Android 8 and 9 is the one from Android 10.
     */
    private fun twoColumnHolding(w: Float, h: Float, twelveHour: Boolean, drawsNumber: Boolean, scale: WidgetTextScale, countdownWidthEm: Float?): TwoColumnFit? {
        val card = twoColumn(w, h, twelveHour, drawsNumber, scale) ?: return null
        if (countdownWidthEm == null || !drawsNumber) return card
        val number = scale.dp(card.countdownSp) * countdownWidthEm
        return if (fits(number + COUNTDOWN_WIDTH_SLACK_DP, card.leftWidthDp)) card else twoColumn(w, h, twelveHour, drawsNumber, scale, countdownWidthEm)
    }

    /** Whether a column [column] dp tall fits [height] dp: within it, or over it by no more than [FIT_TOLERANCE_DP]. */
    private fun fits(column: Float, height: Float): Boolean = column <= height + FIT_TOLERANCE_DP

    /**
     * The heading drawn at [size] dp in a room [room] dp wide, in dp: its line, or its two lines where it
     * is wider than the room less [TEXT_WIDTH_SLACK_DP] (its Text draws two at most); one line where
     * its width was not measured.
     */
    private fun CountdownLines.headingDp(size: Float, room: Float): Float =
        size * if (headingWidthEm > 0f && headingWidthEm * size > room - TEXT_WIDTH_SLACK_DP) headingTwoLinesEm else headingEm

    /** Whether the clock line drawn at [size] dp is whole on its one line in a room [room] dp wide; so where its width was not measured. */
    private fun CountdownLines.clockWhole(size: Float, room: Float): Boolean =
        clockWidthEm <= 0f || clockWidthEm * size <= room - TEXT_WIDTH_SLACK_DP

    /**
     * The two-column card's block as drawn, each line by its script: the label (in the block's width, on
     * its two lines where it wraps), 2 dp, the number, 2 dp, the clock line.
     */
    private fun blockColumn(fit: TwoColumnFit, drawsNumber: Boolean, scale: WidgetTextScale, lines: CountdownLines, withClock: Boolean): Float {
        var column = lines.headingDp(scale.dp(fit.labelSp), fit.leftWidthDp)
        if (drawsNumber) column += 2f + lines.numberEm * scale.dp(fit.countdownSp)
        if (withClock) column += 2f + lines.clockEm * scale.dp(fit.clockSp)
        return column
    }

    /**
     * The stacked card as drawn in a cell [w] dp wide, each line by its script: the label (in the card's
     * width inside its padding, on its two lines where it wraps), its gap, the number, 0.6 of the gap,
     * the clock line.
     */
    private fun stackedColumn(fit: StackedFit, w: Float, drawsNumber: Boolean, scale: WidgetTextScale, lines: CountdownLines, withClock: Boolean): Float {
        var column = lines.headingDp(scale.dp(fit.labelSp), w - STACKED_PAD_DP * 2)
        if (drawsNumber) column += fit.gapDp + lines.numberEm * scale.dp(fit.countdownSp)
        if (withClock) column += fit.gapDp * 0.6f + lines.clockEm * scale.dp(fit.clockSp)
        return column
    }

    /** The block's height inside the card's vertical padding, which the list shares. */
    private fun TwoColumnFit.listHeight(h: Float): Float = h - padVDp * 2

    /**
     * What the widget draws in a [widthDp] x [heightDp] cell (widget sunrise, D5): the card [choose]
     * picks, exactly as it picks it with Show sunrise off, so Sunrise never makes a card give way; and,
     * where that card is the two-column one and [sixRowsEm] is given (the content carries the day's
     * Sunrise), Sunrise as the list's sixth row wherever the six rows fit ([sixRows]). [sixRowsEm] is
     * the widest of the six rows, its name and its time, in em of the rows' size as the phone draws
     * them; null with Show sunrise off, and then the answer is [choose]'s card to the bit.
     * [sixRowsBoxEm] is the least height, in em of the rows' size, a row's box needs for the six rows'
     * ink to stay whole ([rowBoxEm]); 0 asks nothing of it beyond the line model.
     */
    fun card(
        widthDp: Float,
        heightDp: Float,
        twelveHour: Boolean,
        countdownText: String?,
        scale: WidgetTextScale,
        sixRowsEm: Float?,
        sixRowsBoxEm: Float = 0f,
        lines: CountdownLines = CountdownLines.LineModel,
        countdownWidthEm: Float? = null,
    ): PrayerCardChoice {
        val fit = choose(widthDp, heightDp, twelveHour, countdownText, scale, lines, countdownWidthEm)
        if (sixRowsEm == null || fit !is TwoColumnFit) return PrayerCardChoice(fit, drawsSunrise = false)
        val six = sixRows(fit, widthDp, heightDp, twelveHour, scale, sixRowsEm, sixRowsBoxEm) ?: return PrayerCardChoice(fit, drawsSunrise = false)
        return PrayerCardChoice(six, drawsSunrise = true)
    }

    /**
     * [card] for [content]: its six rows are measured by [measure] only where it carries the day's
     * Sunrise, which it does only while Show sunrise is on; elsewhere the answer is [choose]'s card.
     */
    fun card(
        widthDp: Float,
        heightDp: Float,
        twelveHour: Boolean,
        countdownText: String?,
        scale: WidgetTextScale,
        content: WidgetContent?,
        lines: CountdownLines = CountdownLines.LineModel,
        countdownWidthEm: Float? = null,
        measure: (List<WidgetPrayerRow>) -> SixRowsEm,
    ): PrayerCardChoice {
        val six = content?.takeIf { it.sunrise != null }?.let { measure(it.listRows(withSunrise = true)) }
        return card(widthDp, heightDp, twelveHour, countdownText, scale, six?.widest, six?.box ?: 0f, lines, countdownWidthEm)
    }

    /**
     * The card the in-app picture of the two-column card pictures: the widget's own [card] for the
     * cell the picture stands for, a 360 dp phone's 4x2 ([PICTURED_WIDTH_DP] x [PICTURED_HEIGHT_DP]),
     * at the size the picture is drawn at ([scale]), with a number drawn, as the picture always draws
     * one. So the picture draws Sunrise where that card draws it, through the same decision.
     */
    fun pictured(content: WidgetContent, scale: WidgetTextScale, measure: (List<WidgetPrayerRow>) -> SixRowsEm): PrayerCardChoice =
        card(PICTURED_WIDTH_DP, PICTURED_HEIGHT_DP, content.carriesDayPeriodMarker(), "0:00", scale, content, measure = measure)

    /**
     * The least height, in em of its size, a list row's box needs for a text's ink to stay whole, the
     * text laid out on one line [lineHeightEm] tall as a TextView lays it out (its font padding
     * included), its ink from [inkTopEm] to [inkBottomEm] below the line's top (widget sunrise, D5).
     * The row centres a line its box can hold; a line taller than its box is drawn from the box's top
     * and cut at its bottom, which is how the Urdu Sunrise row's kasra was lost at the floor
     * (طلوعِ آفتاب, 11 sp in a 15 dp row). Ink within its line needs the box only down to its
     * bottom; ink below the line, or above its top, needs a box tall enough to centre the line with
     * that ink inside.
     */
    fun rowBoxEm(lineHeightEm: Float, inkTopEm: Float, inkBottomEm: Float): Float {
        val forTheBottom = maxOf(inkBottomEm, 2f * inkBottomEm - lineHeightEm)
        val forTheTop = if (inkTopEm >= 0f) 0f else lineHeightEm - 2f * inkTopEm
        return maxOf(forTheBottom, forTheTop)
    }

    /**
     * The single cell's card for any cell, as [choose] draws it below [TINY_MAX_WIDTH] and where a
     * card gives way to it; for the test that holds why a strip never gives way for its height.
     */
    internal fun singleCell(widthDp: Float, heightDp: Float, countdownText: String?, scale: WidgetTextScale): TinyFit =
        tiny(widthDp, heightDp, countdownText?.let { countdownEm(it) } ?: COUNTDOWN_EM, countdownText != null, scale)

    private fun twoColumn(w: Float, h: Float, twelveHour: Boolean, drawsNumber: Boolean, scale: WidgetTextScale, blockEm: Float = COUNTDOWN_EM): TwoColumnFit? {
        val padH = 16f
        // A single launcher row on a tall-celled phone still clears the strip threshold, and there
        // the card cannot spare its two-row padding: the rows were clipped at the baseline.
        val padV = if (h < 110f) 8f else 14f
        val columnGap = 12f
        val available = w - padH * 2 - columnGap
        // The countdown block is exactly as wide as "12:34" needs at its size, no wider: every dp it
        // does not use goes to the prayer list, whose bilingual names are the longest text on the card.
        val room = minOf(h * 0.28f, available * 0.40f / blockEm)
        if (drawsNumber && outgrows(room, 22f, scale)) return null
        val today = room.coerceIn(22f, 40f)
        // The label and the clock line are sized from the block "12:34" wide by the model, so a block
        // widened for a measured number below Android 10 leaves them the sizes they have from Android 10.
        val textsToday = minOf(h * 0.28f, available * 0.40f / COUNTDOWN_EM).coerceIn(22f, 40f)
        // The block's column: the label, 2 dp, the number, 2 dp, the clock line, in the card's
        // height inside its vertical padding.
        val block = TextColumn(h - padV * 2, drawsNumber, gaps = if (drawsNumber) 4f else 2f, gapPerDp = 0f)
        val (countdown, sizes) = scale.inColumn(
            block, room, today, 22f, 40f,
            listOf((textsToday * 0.38f).coerceIn(12f, 15f), (textsToday * 0.36f).coerceIn(12f, 14f)),
        )
        val (label, clock) = sizes
        val leftWidth = scale.dp(countdown) * blockEm + 6f
        // The list sits inside its own vertical inset, so the five rows gather slightly toward the
        // middle of the card rather than touching the top and bottom padding, as iOS's do. The inset
        // is only what the height can spare: five rows at the smallest size need about 15 dp each
        // (at 100 %), and on a one-row cell that leaves nothing, so the rows keep the full height.
        val listHeight = h - padV * 2
        val minRowHeight = MIN_ROW_HEIGHT_DP * scale.dp(11f) / 11f
        // Each row has a fifth of the list's height to itself, and its line at the least size is
        // cut only when five of them no longer fit that height; then the list gives way.
        if (overflows(listHeight, 5f * MIN_ROW_HEIGHT_DP, 5f * minRowHeight)) return null
        val listInset = ((listHeight - 5f * minRowHeight) / 2f).coerceIn(0f, 8f)
        val longestRowEm = if (twelveHour) LONGEST_ROW_EM + DAY_PERIOD_MARKER_EM else LONGEST_ROW_EM
        // Today's rows, as they were sized before round 2 (today's block and inset, 58 % of a row's
        // fifth): above 100 % they keep that sp wherever it still fits a row's room in the card as
        // it is drawn now, its line in its fifth of the list and the longest row beside the block;
        // elsewhere they are the largest that fits, never below their 100 % size nor 11 sp. A number
        // that keeps its size widens its block, and where the list beside it is then narrower than
        // the rows' 100 % size needs, the longest name gives at its end, as it does wherever the
        // list is narrow. At 100 % and below the rows are today's.
        val todaysRow = rowRoom(available, today * blockEm + 6f, listHeight, todaysListInset(listHeight), longestRowEm)
            .coerceIn(11f, 15f)
        val rowLineRoom = minOf(onItsLine((listHeight - listInset * 2) / 5f), (available - leftWidth - 8f) / longestRowEm)
        val rowText = scale.keptOnItsLine(todaysRow, rowLineRoom, 11f)
        return TwoColumnFit(countdown, label, clock, leftWidth, padV, listInset, rowText)
    }

    /**
     * The two-column [card] with the day's Sunrise as a sixth row, or null where six rows do not fit
     * and the card keeps its five, exactly as with Show sunrise off (widget sunrise, D5). Only the
     * list changes: the number, the label, the clock line, the block and the padding are [card]'s.
     *
     * Six rows are drawn where, with six, every row keeps the row floor: 11 sp, each on its line at the
     * code's line model, [MIN_ROW_HEIGHT_DP] at 100 % and that times dp(11) / 11 at the phone's size,
     * six of them in the list's height (as five of them are the two-column card's own give-way); and
     * where every row's name and time fit the list's width whole, measured: [sixRowsEm] is the widest
     * of the six, in em of the rows' size, against the list beside the block less the 8 dp between a
     * name and its time and [ROW_WIDTH_SLACK_DP]. The five-row card's longest name gives at its end
     * where its list is narrow, by design; the six-row card is drawn only where none does.
     *
     * The six rows' size at 100 % is the five rows' own, held to 58 % of a sixth of the list (the share
     * of a fifth the five rows' letters are sized to) and to the width the widest row needs whole,
     * never below 11 sp: the rows grow no larger with Sunrise and shrink only where a sixth or the
     * width needs it. Above 100 % round 2's rule for the rows holds within the six-row card
     * ([keptOnItsLine]): that size wherever it still fits a row's room in the card as drawn (its line
     * in its sixth of the list inside the inset, the widest row beside the block as drawn), else the
     * largest that fits, never below its 100 % size nor 11 sp, and never larger than the five rows are
     * drawn; where even that least size would be cut, the card keeps its five rows.
     *
     * Every row's ink must also stay inside its box as the phone draws it: [sixRowsBoxEm] of the rows'
     * drawn size within a sixth of the list inside the inset, held like the width (a row sized to its
     * box where that binds, the five rows kept where even the least size would lose ink).
     */
    private fun sixRows(card: TwoColumnFit, w: Float, h: Float, twelveHour: Boolean, scale: WidgetTextScale, sixRowsEm: Float, sixRowsBoxEm: Float): TwoColumnFit? {
        val padH = 16f
        val columnGap = 12f
        val available = w - padH * 2 - columnGap
        val listHeight = h - card.padVDp * 2
        val minRowHeight = MIN_ROW_HEIGHT_DP * scale.dp(11f) / 11f
        if (SIX_ROWS * minRowHeight > listHeight) return null
        val listInset = ((listHeight - SIX_ROWS * minRowHeight) / 2f).coerceIn(0f, 8f)
        // The card at 100 %: its rows' size, and its block, which at 100 % is as wide as today's number.
        val atDefault = twoColumn(w, h, twelveHour, drawsNumber = true, WidgetTextScale.Default) ?: return null
        val todaysInset = ((listHeight - SIX_ROWS * MIN_ROW_HEIGHT_DP) / 2f).coerceIn(0f, 8f)
        val todaysByHeight = (listHeight - todaysInset * 2f) / SIX_ROWS * 0.58f
        val todaysByWidth = (available - atDefault.leftWidthDp - ROW_GAP_DP - ROW_WIDTH_SLACK_DP) / sixRowsEm
        val todaysByInk = boxRoom((listHeight - todaysInset * 2f) / SIX_ROWS, sixRowsBoxEm)
        val todays = maxOf(minOf(atDefault.rowSp, todaysByHeight, todaysByWidth, todaysByInk), 11f)
        val slot = (listHeight - listInset * 2f) / SIX_ROWS
        val lineRoom = onItsLine(slot)
        val widthRoom = (available - card.leftWidthDp - ROW_GAP_DP - ROW_WIDTH_SLACK_DP) / sixRowsEm
        val inkRoom = boxRoom(slot, sixRowsBoxEm)
        val rowText = minOf(card.rowSp, scale.keptOnItsLine(todays, minOf(lineRoom, widthRoom, inkRoom), 11f))
        val drawn = scale.dp(rowText)
        if (drawn > lineRoom || drawn > widthRoom || drawn > inkRoom) return null
        return card.copy(listInsetDp = listInset, rowSp = rowText)
    }

    /** The largest drawn size whose ink, [boxEm] of it, a row's box [slot] dp tall holds; unbounded where [boxEm] asks nothing. */
    private fun boxRoom(slot: Float, boxEm: Float): Float = if (boxEm > 0f) slot / boxEm else Float.MAX_VALUE

    /**
     * The size a prayer row's letters were given before round 2, in dp: the smaller of what the
     * list's height and its width beside a block [leftWidth] wide allow, the list sitting inside
     * [listInset].
     */
    private fun rowRoom(available: Float, leftWidth: Float, listHeight: Float, listInset: Float, longestRowEm: Float): Float {
        val innerHeight = listHeight - listInset * 2
        // The letters are sized to 58 % of a row's fifth; held to 11 sp, a row's line still fits it.
        val rowByHeight = innerHeight / 5f * 0.58f
        // "Maghrib · المغرب" in bold plus its time is about ten em, and a 12-hour time's marker adds
        // about one and a half more; this room is what lets that fit the list column whole, and
        // the height only ever makes it larger, never the width smaller.
        val rowByWidth = (available - leftWidth - 8f) / longestRowEm
        return minOf(rowByHeight, rowByWidth)
    }

    /** The size, in dp, whose line at the code's line model ([MIN_ROW_HEIGHT_DP] for 11 sp) is [height] dp tall. */
    private fun onItsLine(height: Float): Float = height * 11f / MIN_ROW_HEIGHT_DP

    /** The list's inset at 100 %: what five rows at the least size on their lines leave of its height. */
    private fun todaysListInset(listHeight: Float): Float = ((listHeight - 5f * MIN_ROW_HEIGHT_DP) / 2f).coerceIn(0f, 8f)

    /**
     * The stacked card, or null where its least number would be cut. [widthSlack] is for a number sized
     * by its measured width below Android 10, which leaves [COUNTDOWN_WIDTH_SLACK_DP] of the width;
     * the label and the clock line are sized from the number [textsEm] (the model's width) and the
     * whole width give, so there they keep the sizes they have from Android 10.
     */
    private fun stacked(
        w: Float,
        h: Float,
        em: Float,
        drawsNumber: Boolean,
        scale: WidgetTextScale,
        widthSlack: Boolean = false,
        textsEm: Float = em,
    ): StackedFit? {
        val pad = STACKED_PAD_DP
        // The label and clock line take about 1.3 em of the countdown between them, so the number is
        // capped at 44% of the height, and by whatever the width allows for its own digits.
        val width = if (widthSlack) w - pad * 2 - COUNTDOWN_WIDTH_SLACK_DP else w - pad * 2
        val room = minOf(width / em, h * 0.44f)
        if (drawsNumber && outgrows(room, 24f, scale)) return null
        val today = room.coerceIn(24f, 72f)
        val textsToday = minOf((w - pad * 2) / textsEm, h * 0.44f).coerceIn(24f, 72f)
        val todays = listOf((textsToday * 0.27f).coerceIn(11f, 17f), (textsToday * 0.34f).coerceIn(12f, 22f))
        // The card's column: the label, a tenth of the number (above a drawn number only), the
        // number, 0.6 of that tenth, the clock line, in the card's height inside its padding.
        val card = TextColumn(h - pad * 2, drawsNumber, gaps = 0f, gapPerDp = if (drawsNumber) 0.16f else 0.06f)
        val (countdown, sizes) = scale.inColumn(card, room, today, 24f, 72f, todays)
        val (label, clock) = sizes
        val gap = scale.dp(countdown) * 0.10f
        return StackedFit(countdown, label, clock, gap)
    }

    /**
     * The strip's number has half the width beside the label and its time, and the strip gives way
     * to the single cell's card, which has no label beside the number, when the least number is
     * drawn wider than that. Not for the height: the number has the strip's whole height to itself
     * (half of it is only the size it is drawn at 100 %), and wherever its least size no longer fits
     * that height, the single cell's name over its number no longer fits the cell either, by the same
     * line model, at every text size Android offers (up to 200 %): giving way would leave text cut
     * and drop the time. Above 100 % the number stays within the room it is drawn in at 100 %, half
     * the height and half the width, so the label and the time beside it keep at least the width they
     * had (Android 14's curves would let it draw larger there, narrowing them). The label and the time
     * are two lines (a label that wraps takes a third, which the fit cannot know) in the strip's height
     * inside its 8 dp padding: they keep today's sp unless the number had to shrink or those two lines
     * would pass the height, where they fit at 100 %; there they are drawn at their 100 % size.
     */
    private fun strip(w: Float, h: Float, em: Float, drawsNumber: Boolean, scale: WidgetTextScale, textsEm: Float = em): StripFit? {
        val room = minOf(h * 0.50f, (w * 0.5f) / em)
        if (drawsNumber && outgrows((w * 0.5f) / em, 18f, scale)) return null
        val today = room.coerceIn(18f, 36f)
        val countdown = scale.fitting(room, 18f, 36f)
        // The label and the time are sized from the number the model's width ([textsEm]) gives.
        val small = (minOf(h * 0.50f, (w * 0.5f) / textsEm).coerceIn(18f, 36f) * 0.45f).coerceIn(11f, 13f)
        val held = countdown < today || overflows(h - 8f * 2, 2f * lineOf(small), 2f * lineOf(scale.dp(small)))
        return StripFit(countdown, scale.asToday(small, held))
    }

    private fun tiny(w: Float, h: Float, em: Float, drawsNumber: Boolean, scale: WidgetTextScale, textsEm: Float = em): TinyFit {
        val room = minOf((w - 12f) / em, h * 0.46f)
        val today = room.coerceIn(14f, 30f)
        // The short name is sized from the number the model's width ([textsEm]) gives.
        val textsToday = minOf((w - 12f) / textsEm, h * 0.46f).coerceIn(14f, 30f)
        // The cell's column: the short name over the number, in its height inside its 4 dp padding.
        val cell = TextColumn(h - 4f * 2, drawsNumber, gaps = 0f, gapPerDp = 0f)
        val (countdown, sizes) = scale.inColumn(cell, room, today, 14f, 30f, listOf((textsToday * 0.5f).coerceIn(9f, 12f)))
        return TinyFit(countdown, sizes.single())
    }

    /**
     * A card's texts as one column: the label over the number over the clock line, each on its line at
     * the code's line model ([lineOf]), with [gaps] dp between them that do not follow the number and
     * [gapPerDp] dp more for each dp the number is drawn at, within [height] dp. [drawsNumber] is
     * whether the number's own line is in it (with no honest countdown it is not drawn).
     */
    private class TextColumn(val height: Float, val drawsNumber: Boolean, val gaps: Float, val gapPerDp: Float) {
        /** The column's height, the number drawn at [number] dp and the texts beside it at [others] dp in all. */
        fun tall(number: Float, others: Float): Float =
            lineOf(others) + (if (drawsNumber) lineOf(number) else 0f) + gaps + gapPerDp * number

        /** The most the number may be drawn at, in dp, with the texts beside it at [others] dp in all. */
        fun numberRoom(others: Float): Float =
            (height - lineOf(others) - gaps) / ((if (drawsNumber) lineOf(1f) else 0f) + gapPerDp)
    }

    /**
     * The number and the texts beside it (the label and the clock line, or the short name) in a card's
     * [column], drawn before round 2 at [today] and [todays] sp. The number is [fitting] its own [room],
     * between [least] and [most]. Then, wherever the column fits at 100 %, it is made to fit at the
     * phone's size: the number is at most what the column leaves it beside the other texts at their
     * 100 % size, which is never below its own 100 % size (the column holds those by design); and the
     * other texts keep today's sp unless the number had to shrink or the column, they at today's sp,
     * would pass its height: there they are drawn at their 100 % size, as where the number shrank. At
     * the default size the column is the one at 100 %, so every size is today's to the bit.
     */
    private fun WidgetTextScale.inColumn(
        column: TextColumn,
        room: Float,
        today: Float,
        least: Float,
        most: Float,
        todays: List<Float>,
    ): Pair<Float, List<Float>> {
        val others = todays.sum()
        val atDefault = column.tall(today, others)
        var countdown = fitting(room, least, most)
        if (overflows(column.height, atDefault, column.tall(dp(countdown), others))) countdown = sp(column.numberRoom(others))
        val drawnOthers = todays.fold(0f) { sum, size -> sum + dp(size) }
        val held = countdown < today || overflows(column.height, atDefault, column.tall(dp(countdown), drawnOthers))
        return countdown to todays.map { asToday(it, held) }
    }

    /** A text's line at the code's line model, in dp: 15/11 of its size ([MIN_ROW_HEIGHT_DP] for 11 sp). */
    private fun lineOf(size: Float): Float = size * MIN_ROW_HEIGHT_DP / 11f

    /**
     * The sp between [least] and [most] for a text given [room] dp: [most] while that still draws
     * within the room, else the sp that draws at the room, held to [least]. At the default size this
     * is the room itself held to the two, exactly as before.
     */
    private fun WidgetTextScale.fitting(room: Float, least: Float, most: Float): Float =
        if (dp(most) <= room) most else sp(room).coerceIn(least, most)

    /**
     * The sp for a text with [room] dp to itself (its height at the line model, and its width) that
     * was drawn at [today] sp before round 2: [today] while that still draws within the room, else the
     * largest sp that does, never below [least] nor below the sp that draws at [today]'s 100 % size.
     * At the default size this is [today] itself, exactly as before.
     */
    private fun WidgetTextScale.keptOnItsLine(today: Float, room: Float, least: Float): Float =
        if (dp(today) <= room) today else maxOf(sp(room), least, sp(today))

    /**
     * A text sized from the countdown ([size], today's for this cell): today's, unless it is [held]:
     * where the number had to shrink to fit its room at the phone's size, or where the card's column
     * of texts would pass its height. Then this text is drawn at the size it is drawn at 100 % — the
     * card is then drawn as it is at 100 %, which fits by design, rather than with a label and a clock
     * line that grow past the share of the card the number left them.
     */
    private fun WidgetTextScale.asToday(size: Float, held: Boolean): Float = if (held) sp(size) else size

    /**
     * Whether a card's least size, drawn at the phone's size, leaves a [room] it fits at 100 %. A
     * room smaller than the least size is overflowed at 100 % too, by design, and is not a reason
     * to give way. Never true at the default size or below.
     */
    private fun outgrows(room: Float, least: Float, scale: WidgetTextScale): Boolean =
        overflows(room, least, scale.dp(least))

    /**
     * Whether a text that takes [atDefault] dp at 100 % and [now] dp at the phone's size leaves a
     * [room] it fits at 100 %. [now] equals [atDefault] at the default size and below, so this is
     * never true there.
     */
    private fun overflows(room: Float, atDefault: Float, now: Float): Boolean = room >= atDefault && now > room
}

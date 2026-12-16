package world.taqwa.app.feature.settings

// The widget picture's fit decisions as pure functions of what its texts measure, in px, so a JVM
// test can hold them to a phone's own faces (Android 16's Noto Naskh Arabic, whose lines are 1.70
// of their size) where the Compose UI tests, which run only on the simulator, draw another face.
// The composables in WidgetPreview.kt measure, these decide, and the composables draw what they say.

/** One line of text as measured: its width and height, in px. */
internal data class LineBox(val width: Int, val height: Int)

/** A list row's name and its time, each measured on one line at the row's own size, in px. */
internal data class RowWidths(val name: Int, val time: Int)

/**
 * How the wide card's countdown column draws its label, its countdown and the time under it
 * ([countdownBlockFor]): at [share] of their own sizes, and with the label on one line, the column
 * at least [labelOnOneLine] px wide, where that is not null.
 */
internal data class CountdownBlock(val share: Float, val labelOnOneLine: Int?) {
    companion object {
        /** The column as the card has always drawn it. */
        val AsDrawn = CountdownBlock(1f, null)
    }
}

/**
 * The wide card's countdown column at its own sizes, in px, as the card lays it out.
 *
 * [room] is the column's height in the card and [rowWidth] the width of the row it shares with the
 * list, [columnGap] apart. [label] is the label on one line; [labelWrapped] the label's height
 * wrapped, on two lines at most, in the column's width, which is its widest word's (the column's
 * IntrinsicSize.Min); [number] the countdown and [time] the time under it, each on one line. [rows]
 * are the list's rows at their own size, a row's name and time [rowGap] apart.
 */
internal data class CountdownMeasures(
    val room: Int,
    val rowWidth: Int,
    val columnGap: Int,
    val label: LineBox,
    val labelWrapped: Int,
    val number: LineBox,
    val time: LineBox,
    val rows: List<RowWidths>,
    val rowGap: Float,
)

/**
 * The wide card's countdown column in the room [measures] give it (Persian, 4 December 2026).
 * Wherever the label, on two lines at most, the countdown and the time fit the card's height, as
 * they do at the default text size in every language whose digits are Western, and under Bengali
 * and Hindi, the column is drawn as it always was ([CountdownBlock.AsDrawn]). Persian's digits, and
 * Arabic's and Urdu's own where the phone writes them, are drawn with the label in Noto Naskh
 * Arabic on Android 16, and there a label on two lines pushed the time out of the card.
 *
 * There the label is drawn on one line, as the widget's own countdown block, sized for the widest
 * countdown, draws it, wherever the column then fits and the list beside the widened column still
 * holds every row at its own size; else the three are drawn at one share of their size, the largest
 * at which [tallAt] (the column's height at that share, its label on two lines at most) fits the
 * room, to a step of 1/64, down to half. Where even half does not fit, the label is drawn on one
 * line at the largest share at which the three, each on one line ([oneLineAt] a share: the label,
 * the countdown and the time), fit the room, down to half; at half the label on two lines is still
 * taller than the room only at the largest text sizes, where the list beside is drawn smaller too
 * ([fiveRowsShareFor]).
 */
internal fun countdownBlockFor(
    measures: CountdownMeasures,
    tallAt: (share: Float) -> Int,
    oneLineAt: (share: Float) -> List<LineBox>,
): CountdownBlock {
    val m = measures
    if (m.labelWrapped + m.number.height + m.time.height <= m.room) return CountdownBlock.AsDrawn
    val list = m.rowWidth - maxOf(m.label.width, m.number.width, m.time.width) - m.columnGap
    val rowsHeld = m.rows.all { it.name + m.rowGap + it.time <= list }
    if (m.label.height + m.number.height + m.time.height <= m.room && rowsHeld) {
        return CountdownBlock(1f, m.label.width)
    }
    val share = largestShare { tallAt(it) <= m.room }
    if (tallAt(share) <= m.room) return CountdownBlock(share, null)
    // Even at half their sizes, the label on two lines, the three were taller than the room and the
    // time was cut: in onboarding at 200 % under Persian and Egyptian Arabic on Android. There the
    // label is drawn on one line too, at the largest share at which the three lines fit, down to half.
    fun fitsOnOneLine(at: Float) = oneLineAt(at).sumOf { it.height } <= m.room
    val oneLineShare = if (fitsOnOneLine(1f)) 1f else largestShare(::fitsOnOneLine)
    return CountdownBlock(oneLineShare, oneLineAt(oneLineShare).first().width)
}

/**
 * A list row's name and its time, each measured on one line at the share the row is tried at, in px,
 * and [timeInk], how far below its line's top the time's ink reaches: its whole line where that was
 * not measured. A time written in digits alone sits on its baseline, and the part of its line under
 * the baseline holds no ink (as [world.taqwa.app.widget.CountdownLines.clockInkEm] counts the real
 * widget's clock line).
 */
internal data class RowBoxes(val name: LineBox, val time: LineBox, val timeInk: Int = time.height)

/**
 * The share of their own size the wide card's six rows, Sunrise among them, are drawn at, one for
 * all six as the real widget sets them (widget sunrise, D2), in a list [listWidth] wide and
 * [listHeight] tall, each null where unbounded: 1 wherever every row's name and its time
 * ([rowsAt] a share), [rowGap] apart, fit the width and the six rows' lines, each as tall as the
 * taller of its two, fit the height between them; else the largest share down to half their size
 * at which they do, to a step of 1/64, in every language, the sixth row being new; and null where
 * even half does not, when the card draws its five rows as with Show sunrise off.
 */
internal fun sixRowsShareFor(listWidth: Int?, listHeight: Int?, rowGap: Float, rowsAt: (share: Float) -> List<RowBoxes>): Float? {
    fun fits(share: Float): Boolean {
        var height = 0
        for (row in rowsAt(share)) {
            if (listWidth != null && row.name.width + rowGap + row.time.width > listWidth) return false
            height += maxOf(row.name.height, row.time.height)
        }
        return listHeight == null || height <= listHeight
    }
    if (fits(1f)) return 1f
    if (!fits(0.5f)) return null
    return largestShare(::fits)
}

/**
 * The share of their own size the wide card's five rows are drawn at under a language not written
 * in Latin script, which draws the picture at the phone's own text size (spec rule 2): 1 wherever
 * the five rows ([rowsAt] a share) are drawn whole in [listHeight] and every row's name and its
 * time, [rowGap] apart, fit [listWidth], each bound left out where it is null; else the largest
 * share at which they do, to a step of 1/64, down to half.
 *
 * The rows are drawn whole where the first four rows' lines, each as tall as the taller of its name
 * and its time, and the last row's time down to its ink ([RowBoxes.timeInk]) fit [listHeight], and
 * the last row's line ends within [spill] px under it. The list's column measures each row against
 * the room left, so where the five lines are taller than the list the last row gets only what the
 * four above leave: its time, which clips to that, keeps its digits whole wherever their ink fits
 * it, and its name, drawn past its box, runs into the card's padding below the list, which is
 * [spill] tall. So under Arabic, Urdu and Persian on Android at 115 % (one Noto Naskh Arabic line at
 * 9 sp is 67 px there, five 335 px of the list's 315) the last row's 47 px hold its time's digits
 * and the five are drawn at their own size, as build 6 drew them (review of build 7). From 130 % the
 * last row's time was cut: in onboarding under Persian and Egyptian Arabic, whose lines in Noto
 * Naskh Arabic are 1.70 of their size. Hindi's paired names («फ़ज्र · الفجر») are wide as well as
 * tall, and at 200 % on Android and at the iPhone's largest accessibility size they were drawn over
 * their times (check of build 7); the picture passes [listWidth] above the default text size only.
 */
internal fun fiveRowsShareFor(
    listWidth: Int?,
    listHeight: Int?,
    rowGap: Float,
    spill: Int = 0,
    rowsAt: (share: Float) -> List<RowBoxes>,
): Float {
    fun fits(share: Float): Boolean {
        val rows = rowsAt(share)
        if (listWidth != null && rows.any { it.name.width + rowGap + it.time.width > listWidth }) return false
        if (listHeight == null || rows.isEmpty()) return true
        val above = rows.dropLast(1).sumOf { maxOf(it.name.height, it.time.height) }
        val last = rows.last()
        return above + last.timeInk <= listHeight && above + maxOf(last.name.height, last.time.height) <= listHeight + spill
    }
    return if (fits(1f)) 1f else largestShare(::fits)
}

/**
 * The share of their own sizes the small card's label, countdown and time are drawn at: 1 wherever
 * the three, each on one line ([linesAt] a share), are no wider than [roomWidth] and stacked no
 * taller than [roomHeight], as they are at the default text size in every language; else the
 * largest share at which they are, to a step of 1/64, down to half, as [countdownBlockFor] shrinks
 * the wide card's column. Every language not written in Latin script draws the picture at the
 * phone's own text size, and there the time under the small card's countdown was cut at larger
 * sizes: under Persian on Android the three need about 87 dp of the card's 88 at the default size
 * and 113 at 130 %.
 */
internal fun smallCardShare(roomWidth: Int, roomHeight: Int, linesAt: (share: Float) -> List<LineBox>): Float {
    fun fits(share: Float): Boolean {
        val lines = linesAt(share)
        return lines.all { it.width <= roomWidth } && lines.sumOf { it.height } <= roomHeight
    }
    return if (fits(1f)) 1f else largestShare(::fits)
}

/**
 * The largest share, to a step of 1/64 below 1 and down to half, at which [fits] holds; half where
 * none does. A smaller share only ever needs less room, so the steps are searched by halving.
 */
private fun largestShare(fits: (share: Float) -> Boolean): Float {
    var low = 1
    var high = ShareSteps
    while (low < high) {
        val mid = (low + high) / 2
        if (fits(1f - mid.toFloat() / (2 * ShareSteps))) high = mid else low = mid + 1
    }
    return 1f - low.toFloat() / (2 * ShareSteps)
}

/** Down to half the size, in [ShareSteps] steps. */
private const val ShareSteps = 32

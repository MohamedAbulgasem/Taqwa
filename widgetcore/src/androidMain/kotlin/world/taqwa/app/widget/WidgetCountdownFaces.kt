package world.taqwa.app.widget

import android.graphics.Paint
import android.os.Build
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint

/**
 * The prayer widget's countdown block as the phone draws it, for [PrayerWidgetFit.choose] (1.8.0): each
 * line's height by its script ([lines]), and below Android 10 the countdown's width in the face it is
 * drawn in there ([widthEm]). Measured by the platform's own text layout in the faces Glance gives the
 * widget's text ([WidgetListWidths.face]): the heading bold, the number medium, the clock line regular.
 * The host tests take the numbers: [android.graphics.Paint] has no fonts there.
 */
object WidgetCountdownFaces {
    private const val REFERENCE_PX = 100f

    /** A width no countdown block's line reaches at [REFERENCE_PX], so each is laid out on one line. */
    private const val LAYOUT_WIDTH_PX = 100_000

    /** The code's line model, 15/11 of a size, which no line is counted shorter than. */
    private const val LINE_MODEL_EM = 15f / 11f

    private const val NORMAL = 400
    private const val MEDIUM = 500
    private const val BOLD = 700

    /**
     * Each line of the block, in em of its size: [heading] ("Fajr in") bold, [countdown] ("1:05", null
     * where none is drawn) medium and [clock] (the prayer's time) regular, each on one line as the widget's TextView
     * lays it out (its font padding included and, from Android 9, its fallback fonts' line spacing, as a
     * widget's text has them), never shorter than the line model. Arabic-Indic digits and an Arabic
     * heading fall back to Noto Naskh Arabic, whose lines are taller than Roboto's.
     *
     * And the heading's width on one line, in em of its size, and its two lines, for where it is wider
     * than its room and wraps (its Text draws two lines at most): laid out as two lines of the whole
     * heading, so each counts every face the heading falls back to, never shorter than twice the model.
     * And the clock line's width, which its one line must hold whole.
     */
    fun lines(heading: String, countdown: String?, clock: String): CountdownLines = CountdownLines(
        headingEm = lineEm(heading, BOLD),
        numberEm = countdown?.let { lineEm(it, MEDIUM) } ?: LINE_MODEL_EM,
        clockEm = lineEm(clock, NORMAL),
        headingWidthEm = if (heading.isEmpty()) 0f else Layout.getDesiredWidth(heading, paint(BOLD)) / REFERENCE_PX,
        headingTwoLinesEm = if (heading.isEmpty()) 2f * LINE_MODEL_EM else heightEm("$heading\n$heading", BOLD, lines = 2),
        clockWidthEm = if (clock.isEmpty()) 0f else Layout.getDesiredWidth(clock, paint(NORMAL)) / REFERENCE_PX,
    )

    /**
     * Below Android 10, [countdown]'s width in em in the face Glance draws it in there, the default
     * face in bold (Glance's Medium); null from Android 10, where the model's
     * [PrayerWidgetFit.countdownEm] sizes it as it always has.
     */
    fun widthEm(countdown: String): Float? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) return null
        return Layout.getDesiredWidth(countdown, paint(MEDIUM)) / REFERENCE_PX
    }

    private fun lineEm(text: String, weight: Int): Float = if (text.isEmpty()) LINE_MODEL_EM else heightEm(text, weight, lines = 1)

    /** [text] laid out in [lines] lines as the widget's TextView lays it out, in em, never shorter than [lines] of the line model. */
    private fun heightEm(text: String, weight: Int, lines: Int): Float {
        val builder = StaticLayout.Builder.obtain(text, 0, text.length, paint(weight), LAYOUT_WIDTH_PX).setIncludePad(true).setMaxLines(lines)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) builder.setUseLineSpacingFromFallbacks(true)
        return maxOf(lines * LINE_MODEL_EM, builder.build().height / REFERENCE_PX)
    }

    private fun paint(weight: Int) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = REFERENCE_PX
        typeface = WidgetListWidths.face(weight)
    }
}

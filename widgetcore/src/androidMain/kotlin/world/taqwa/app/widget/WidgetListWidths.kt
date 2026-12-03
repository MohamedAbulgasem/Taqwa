package world.taqwa.app.widget

import android.content.res.Resources
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.os.Build
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import world.taqwa.app.domain.Prayer

/**
 * How wide the prayer widget's list rows are drawn, for [PrayerWidgetFit.card]'s six-row check
 * (widget sunrise, D5): the widest row's name and time, in em of the rows' size, measured by the
 * platform's own text layout, so Arabic, Urdu and Bengali are measured as they are shaped. The face
 * is the one Glance gives a widget's text: from Android 10 the phone's text face
 * (`TextAppearance.DeviceDefault`'s family) at weight 400 or 700, as Glance's own text appearances
 * set it; before Android 10 the default face, regular or bold.
 *
 * A prayer row is measured in bold, the weight the current prayer takes, so the answer stays the
 * same as the day's prayers come and go; Sunrise, never current, is measured regular. The host
 * tests take the widths as numbers: [android.graphics.Paint] has no fonts there.
 *
 * Each row's height is measured the same way ([rowBoxEm]): its line as the widget's TextView lays it
 * out, and its ink, so a row whose marks reach below its line (the kasra in Urdu's طلوعِ آفتاب)
 * is not drawn in a box that cuts them.
 */
object WidgetListWidths {
    private const val REFERENCE_PX = 100f

    /** A width no row's one line reaches at [REFERENCE_PX], so a row is laid out on one line. */
    private const val LAYOUT_WIDTH_PX = 100_000

    /** The six rows, Sunrise among them, as [PrayerWidgetFit.card] measures them. */
    fun sixRows(rows: List<WidgetPrayerRow>): SixRowsEm = SixRowsEm(widest = widestRowEm(rows), box = rowBoxEm(rows))

    fun widestRowEm(rows: List<WidgetPrayerRow>): Float {
        if (rows.isEmpty()) return 0f
        val regular = paint(bold = false)
        val bold = paint(bold = true)
        return rows.maxOf { row ->
            val paint = if (row.prayer == Prayer.SUNRISE) regular else bold
            (Layout.getDesiredWidth(row.displayName, paint) + Layout.getDesiredWidth(row.clockTime, paint)) / REFERENCE_PX
        }
    }

    /**
     * The least height, in em of the rows' size, a row's box needs for the ink of each of [rows]'
     * names and times to stay whole ([PrayerWidgetFit.rowBoxEm]), a prayer in both weights it is
     * drawn in and Sunrise regular: each text on one line as a TextView lays it out (its font
     * padding included and, from Android 9, its fallback fonts' line spacing, as a widget's text has
     * them), its ink the platform's own bounds of its shaped glyphs. Those bounds reach a little
     * below the pixels drawn (about 0.05 em on emulator-5562), so a row is given a box its glyphs'
     * whole outlines fit, on any launcher's rendering of them.
     */
    fun rowBoxEm(rows: List<WidgetPrayerRow>): Float {
        if (rows.isEmpty()) return 0f
        val regular = paint(bold = false)
        val bold = paint(bold = true)
        return rows.maxOf { row ->
            val paints = if (row.prayer == Prayer.SUNRISE) listOf(regular) else listOf(regular, bold)
            paints.maxOf { paint -> maxOf(boxEm(row.displayName, paint), boxEm(row.clockTime, paint)) }
        }
    }

    private fun boxEm(text: String, paint: TextPaint): Float {
        val builder = StaticLayout.Builder.obtain(text, 0, text.length, paint, LAYOUT_WIDTH_PX).setIncludePad(true).setMaxLines(1)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) builder.setUseLineSpacingFromFallbacks(true)
        val line = builder.build()
        val ink = Rect().also { paint.getTextBounds(text, 0, text.length, it) }
        val baseline = line.getLineBaseline(0).toFloat()
        return PrayerWidgetFit.rowBoxEm(line.height / REFERENCE_PX, (baseline + ink.top) / REFERENCE_PX, (baseline + ink.bottom) / REFERENCE_PX)
    }

    private fun paint(bold: Boolean) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = REFERENCE_PX
        typeface = face(if (bold) 700 else 400)
    }

    /**
     * The face Glance draws a widget's text in at [weight] (400, 500 or 700, its Normal, Medium and
     * Bold): from Android 10 the phone's text face at that weight, as Glance's own text appearances set
     * it; before Android 10 the default face, bold from Medium up, as Glance's text appearances there
     * draw Medium bold.
     */
    internal fun face(weight: Int): Typeface {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return if (weight >= 500) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        val base = deviceDefaultFamily()?.let { Typeface.create(it, Typeface.NORMAL) } ?: Typeface.DEFAULT
        return Typeface.create(base, weight, false)
    }

    /** The family `TextAppearance.DeviceDefault` names ("sans-serif" on the emulator), or null where it names none. */
    private fun deviceDefaultFamily(): String? = runCatching {
        val attributes = Resources.getSystem().newTheme()
            .obtainStyledAttributes(android.R.style.TextAppearance_DeviceDefault, intArrayOf(android.R.attr.fontFamily))
        try {
            attributes.getString(0)
        } finally {
            attributes.recycle()
        }
    }.getOrNull()
}

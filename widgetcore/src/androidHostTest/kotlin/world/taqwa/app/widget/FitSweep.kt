package world.taqwa.app.widget

/**
 * The cells, clocks, countdowns and text sizes the sunrise fit tests sweep (widget sunrise, D1 and
 * D5), and a digest of every card over them, so the cards drawn with Show sunrise off can be held
 * to the build before's to the bit.
 *
 * The cells are [PrayerWidgetFitTest]'s grid, 40 to 420 dp wide and 40 to 320 dp tall in 3 x 2 dp
 * steps, and a 1 dp grid over the wide cells a launcher gives a two-column card: from 228 to 420 dp
 * wide, one launcher row (80 to 130 dp tall, the stock 4x1 among them), the short and the usual
 * 4x2 (140 to 190 dp) and the tall one (230 to 270 dp). [extraCells] adds the 2x2 cells at every dp,
 * odd heights included (140 to 200 dp wide, 180 to 260 tall), and the short wide cells around 232 x 80.
 */
internal object FitSweep {

    val texts: List<String?> = listOf(null, "0:08", "1:05", "12:34", "١:٠٥", "১২:৩৪")

    val clocks = listOf(false, true)

    val cells: List<Pair<Float, Float>> by lazy {
        buildList {
            var w = 40f
            while (w <= 420f) {
                var h = 40f
                while (h <= 320f) {
                    add(w to h)
                    h += 2f
                }
                w += 3f
            }
            val bands = (80..130) + (140..190) + (230..270)
            for (width in 228..420) for (height in bands) add(width.toFloat() to height.toFloat())
        }
    }

    /** The cells the 1.8.0 fit tests add (lane A): 2x2 cells at every dp, and the short wide cells around 232 x 80. */
    val extraCells: List<Pair<Float, Float>> by lazy {
        buildList {
            for (w in 140..200) for (h in 180..260) add(w.toFloat() to h.toFloat())
            for (w in 228..240) for (h in 76..100) add(w.toFloat() to h.toFloat())
        }
    }

    /** Every text size the fit tests know: the default, below it, and above it on straight lines and on Android's curves. */
    val scales: List<Pair<String, WidgetTextScale>> = listOf(
        "default" to WidgetTextScale.Default,
        "linear 0.85" to WidgetTextScale.linear(0.85f),
        "linear 0.9" to WidgetTextScale.linear(0.9f),
        "linear 1" to WidgetTextScale.linear(1f),
        "linear 1.15" to WidgetTextScale.linear(1.15f),
        "linear 1.3" to WidgetTextScale.linear(1.3f),
        "linear 1.5" to WidgetTextScale.linear(1.5f),
        "linear 2" to WidgetTextScale.linear(2f),
    ) + listOf(1.05f, 1.1f, 1.15f, 1.2f, 1.25f, 1.3f, 1.4f, 1.5f, 1.65f, 1.8f, 1.9f, 2f).map { "api36 $it" to AndroidFontScale.curve(it, api = 36) } +
        listOf(1.2f, 1.25f).map { "api34 $it" to AndroidFontScale.curve(it, api = 34) }

    /** The sizes above the default alone. */
    val enlarged: List<Pair<String, WidgetTextScale>> = scales.filter { (name, _) ->
        (name.substringAfter(' ').toFloatOrNull() ?: 1f) > 1f
    }

    /**
     * A card as numbers: its kind, then each of its sizes' bits, in the order its class declares them;
     * and, only where a countdown block leaves its clock line out (1.8.0), a last -1, so a card that
     * draws it is the same numbers as before the clock line could be left out.
     */
    fun bits(fit: PrayerCardFit): IntArray = when (fit) {
        is TwoColumnFit -> intArrayOf(
            0, fit.countdownSp.toRawBits(), fit.labelSp.toRawBits(), fit.clockSp.toRawBits(), fit.leftWidthDp.toRawBits(),
            fit.padVDp.toRawBits(), fit.listInsetDp.toRawBits(), fit.rowSp.toRawBits(),
        ) + clockLeftOut(fit.drawsClock)
        is StackedFit -> intArrayOf(1, fit.countdownSp.toRawBits(), fit.labelSp.toRawBits(), fit.clockSp.toRawBits(), fit.gapDp.toRawBits()) +
            clockLeftOut(fit.drawsClock)
        is StripFit -> intArrayOf(2, fit.countdownSp.toRawBits(), fit.smallSp.toRawBits())
        is TinyFit -> intArrayOf(3, fit.countdownSp.toRawBits(), fit.labelSp.toRawBits())
    }

    private fun clockLeftOut(drawsClock: Boolean): IntArray = if (drawsClock) intArrayOf() else intArrayOf(-1)

    /** FNV-1a, 64 bits, over every card [card] gives at [scale] for every cell, clock and countdown, in that order. */
    fun digest(scale: WidgetTextScale, card: (Float, Float, Boolean, String?, WidgetTextScale) -> PrayerCardFit): Long =
        digestOver(cells, scale) { w, h, twelveHour, text, s -> bits(card(w, h, twelveHour, text, s)) }

    /** FNV-1a, 64 bits, over the numbers [numbers] gives at [scale] for each of [over]'s cells, every clock and countdown, in that order. */
    fun digestOver(over: List<Pair<Float, Float>>, scale: WidgetTextScale, numbers: (Float, Float, Boolean, String?, WidgetTextScale) -> IntArray): Long {
        var hash = -0x340d631b7bdddcdbL
        for ((w, h) in over) for (twelveHour in clocks) for (text in texts) {
            for (value in numbers(w, h, twelveHour, text, scale)) {
                var v = value
                repeat(4) {
                    hash = (hash xor (v and 0xff).toLong()) * 0x100000001b3L
                    v = v ushr 8
                }
            }
        }
        return hash
    }
}

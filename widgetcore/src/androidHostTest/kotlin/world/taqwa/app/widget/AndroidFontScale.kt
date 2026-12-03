package world.taqwa.app.widget

/**
 * Android's own font scaling, as `TypedValue.applyDimension(COMPLEX_UNIT_SP, …)` draws an sp from
 * Android 14: `FontScaleConverterFactory` and `FontScaleConverterImpl`, copied from the Android
 * SDK's sources. android-35, android-36 and android-37.0 carry these eight tables and apply them
 * from 1.03; android-34 (Android 14) carries only 1.15, 1.3, 1.5, 1.8 and 2.0, the same values, and
 * applies them from 1.13. A table is keyed as the factory keys it, `(int) (scale * 100f)` in float
 * arithmetic, so the 1.05 table is key 104 (1.05f * 100f is 104.99999), its scale 1.04 where two
 * tables are interpolated; the first table's scale less 0.01 (0.02 on android-34) is where curves
 * begin. A size between two tables interpolates them; below the first table, or where a scale has
 * no table on both sides, text grows in a straight line. Within a table an sp between two entries is
 * interpolated, from 0 below the first, and past 100 sp scaled by the last.
 */
internal object AndroidFontScale {
    private val fromSp = floatArrayOf(8f, 10f, 12f, 14f, 18f, 20f, 24f, 30f, 100f)

    private fun key(scale: Float): Int = (scale * 100f).toInt()

    private val tables = sortedMapOf(
        key(1.05f) to floatArrayOf(8.4f, 10.5f, 12.6f, 14.8f, 18.6f, 20.6f, 24.4f, 30f, 100f),
        key(1.1f) to floatArrayOf(8.8f, 11f, 13.2f, 15.6f, 19.2f, 21.2f, 24.8f, 30f, 100f),
        key(1.15f) to floatArrayOf(9.2f, 11.5f, 13.8f, 16.4f, 19.8f, 21.8f, 25.2f, 30f, 100f),
        key(1.2f) to floatArrayOf(9.6f, 12f, 14.4f, 17.2f, 20.4f, 22.4f, 25.6f, 30f, 100f),
        key(1.3f) to floatArrayOf(10.4f, 13f, 15.6f, 18.8f, 21.6f, 23.6f, 26.4f, 30f, 100f),
        key(1.5f) to floatArrayOf(12f, 15f, 18f, 22f, 24f, 26f, 28f, 30f, 100f),
        key(1.8f) to floatArrayOf(14.4f, 18f, 21.6f, 24.4f, 27.6f, 30.8f, 32.8f, 34.8f, 100f),
        key(2f) to floatArrayOf(16f, 20f, 24f, 26f, 30f, 34f, 36f, 38f, 100f),
    )

    private val androidFourteen = listOf(1.15f, 1.3f, 1.5f, 1.8f, 2f).map(::key)

    fun curve(fontScale: Float, api: Int): WidgetTextScale {
        val known = if (api >= 35) tables else tables.filterKeys { it in androidFourteen }.toSortedMap()
        val firstCurve = known.firstKey() / 100f - (if (api >= 35) 0.01f else 0.02f)
        val table = if (fontScale < firstCurve) null else tableFor(fontScale, known)
        return WidgetTextScale.of(fontScale) { sp -> table?.let { (from, to) -> lookup(sp, from, to) } ?: (sp * fontScale) }
    }

    private fun tableFor(fontScale: Float, known: java.util.SortedMap<Int, FloatArray>): Pair<FloatArray, FloatArray> {
        val key = key(fontScale)
        known[key]?.let { return fromSp to it }
        val lower = known.headMap(key).keys.lastOrNull()
        val higher = known.tailMap(key + 1).keys.firstOrNull()
        if (lower == null || higher == null) return floatArrayOf(1f) to floatArrayOf(fontScale)
        val point = ((fontScale - lower / 100f) / (higher / 100f - lower / 100f)).coerceIn(0f, 1f)
        val start = known.getValue(lower)
        val end = known.getValue(higher)
        return fromSp to FloatArray(fromSp.size) { i ->
            val a = lookup(fromSp[i], fromSp, start)
            a + (lookup(fromSp[i], fromSp, end) - a) * point
        }
    }

    private fun lookup(sp: Float, from: FloatArray, to: FloatArray): Float {
        val index = from.binarySearch(sp)
        if (index >= 0) return to[index]
        val lower = -(index + 1) - 1
        if (lower >= from.size - 1) return sp * (to.last() / from.last())
        val (startSp, startDp) = if (lower == -1) 0f to 0f else from[lower] to to[lower]
        val t = ((sp - startSp) / (from[lower + 1] - startSp)).coerceIn(0f, 1f)
        return startDp + (to[lower + 1] - startDp) * t
    }
}

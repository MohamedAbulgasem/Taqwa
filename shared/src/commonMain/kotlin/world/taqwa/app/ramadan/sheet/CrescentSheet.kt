package world.taqwa.app.ramadan.sheet

/**
 * The look of the Ramadan timetable, on paper and on taqwa.world: a young moon of thirty discs over the iftar column, one
 * disc for each day, and the month in three tens. The owner chose it on 25 December 2026.
 *
 * This is the one home of its drawing and its numbers. The app lays its sheet out from here, and tools/timetables hands them to
 * the site, so nothing here may come from Compose or from a platform.
 *
 * Points, y down, from the paper's top. A path holds only absolute M, L, C and Z; numbers that go on after an L or a C
 * repeat it.
 */
object CrescentSheet {
    /** The moon's radius on paper; the site draws the same two paths larger or smaller. */
    const val MOON_RADIUS: Float = 58f

    /** The middle of the moon, from the paper's top. The three lines beside it stand level with it. */
    const val MOON_MIDDLE: Float = 85.03f

    /** The box of [MOON]: x from the middle of the iftar column, y from the paper's top. */
    const val MOON_LEFT: Float = -65.49f
    const val MOON_TOP: Float = 28f
    const val MOON_RIGHT: Float = 45.67f
    const val MOON_FOOT: Float = 142.07f

    const val MOON_COLOUR: Long = 0xFFF2D599
    const val THIRTY_COLOUR: Long = 0xFFE3A21C

    /** The body of the moon. x counts from the middle of the iftar column. Never mirrored: right to left only the column moves. */
    const val MOON: String =
            "M2.53 28C28.7 34.94 46.59 59.06 45.63 86.13 44.67 113.19 25.11 135.98 -1.49 141.04 -28.1 146.1 -54.66 132.08 " +
            "-65.49 107.27 -53.36 128.38 -28.86 139.1 -5.12 133.67 18.62 128.25 36.04 107.95 37.8 83.66 39.55 59.37 25.24 " +
            "36.79 2.53 28Z"

    /** Its thirty discs, from the 1st at the upper horn to the 30th at the lower one. The same place, never mirrored. */
    const val THIRTY: String =
            "M23.19 39.1C23.19 39.66 22.74 40.12 22.18 40.12 21.62 40.12 21.16 39.66 21.16 39.1 21.16 38.54 21.62 38.09 " +
            "22.18 38.09 22.74 38.09 23.19 38.54 23.19 39.1ZM25.39 40.99C25.39 41.62 24.88 42.13 24.25 42.13 23.62 42.13 " +
            "23.11 41.62 23.11 40.99 23.11 40.36 23.62 39.85 24.25 39.85 24.88 39.85 25.39 40.36 25.39 40.99ZM27.76 43.24" +
            "C27.76 43.95 27.18 44.52 26.47 44.52 25.76 44.52 25.18 43.95 25.18 43.24 25.18 42.52 25.76 41.95 26.47 41.95 " +
            "27.18 41.95 27.76 42.52 27.76 43.24ZM30.26 45.91C30.26 46.71 29.62 47.36 28.81 47.36 28.01 47.36 27.37 46.71 " +
            "27.37 45.91 27.37 45.11 28.01 44.46 28.81 44.46 29.62 44.46 30.26 45.11 30.26 45.91ZM32.87 49.08C32.87 49.98 " +
            "32.14 50.71 31.25 50.71 30.35 50.71 29.62 49.98 29.62 49.08 29.62 48.18 30.35 47.45 31.25 47.45 32.14 47.45 " +
            "32.87 48.18 32.87 49.08ZM35.53 52.83C35.53 53.84 34.71 54.66 33.7 54.66 32.69 54.66 31.87 53.84 31.87 52.83 " +
            "31.87 51.82 32.69 51.01 33.7 51.01 34.71 51.01 35.53 51.82 35.53 52.83ZM38.13 57.25C38.13 58.38 37.21 59.29 " +
            "36.09 59.29 34.96 59.29 34.05 58.38 34.05 57.25 34.05 56.12 34.96 55.21 36.09 55.21 37.21 55.21 38.13 56.12 " +
            "38.13 57.25ZM40.55 62.4C40.55 63.66 39.53 64.67 38.28 64.67 37.02 64.67 36.01 63.66 36.01 62.4 36.01 61.15 " +
            "37.02 60.13 38.28 60.13 39.53 60.13 40.55 61.15 40.55 62.4ZM42.61 68.34C42.61 69.73 41.48 70.85 40.1 70.85 " +
            "38.71 70.85 37.59 69.73 37.59 68.34 37.59 66.95 38.71 65.83 40.1 65.83 41.48 65.83 42.61 66.95 42.61 68.34Z" +
            "M44.09 75.07C44.09 76.59 42.86 77.82 41.34 77.82 39.82 77.82 38.58 76.59 38.58 75.07 38.58 73.54 39.82 72.31 " +
            "41.34 72.31 42.86 72.31 44.09 73.54 44.09 75.07ZM44.75 82.52C44.75 84.17 43.41 85.51 41.76 85.51 40.11 85.51 " +
            "38.77 84.17 38.77 82.52 38.77 80.86 40.11 79.53 41.76 79.53 43.41 79.53 44.75 80.86 44.75 82.52ZM44.32 90.54" +
            "C44.32 92.32 42.88 93.75 41.11 93.75 39.33 93.75 37.9 92.32 37.9 90.54 37.9 88.77 39.33 87.34 41.11 87.34 42.88 " +
            "87.34 44.32 88.77 44.32 90.54ZM42.56 98.89C42.56 100.77 41.04 102.28 39.17 102.28 37.3 102.28 35.78 100.77 " +
            "35.78 98.89 35.78 97.02 37.3 95.5 39.17 95.5 41.04 95.5 42.56 97.02 42.56 98.89ZM39.33 107.22C39.33 109.17 " +
            "37.76 110.74 35.81 110.74 33.87 110.74 32.29 109.17 32.29 107.22 32.29 105.27 33.87 103.7 35.81 103.7 37.76 " +
            "103.7 39.33 105.27 39.33 107.22ZM34.62 115.12C34.62 117.11 33.01 118.71 31.02 118.71 29.04 118.71 27.43 117.11 " +
            "27.43 115.12 27.43 113.14 29.04 111.53 31.02 111.53 33.01 111.53 34.62 113.14 34.62 115.12ZM28.54 122.2C28.54 " +
            "124.19 26.93 125.79 24.95 125.79 22.96 125.79 21.36 124.19 21.36 122.2 21.36 120.22 22.96 118.61 24.95 118.61 " +
            "26.93 118.61 28.54 120.22 28.54 122.2ZM21.39 128.13C21.39 130.08 19.81 131.66 17.86 131.66 15.92 131.66 14.34 " +
            "130.08 14.34 128.13 14.34 126.19 15.92 124.61 17.86 124.61 19.81 124.61 21.39 126.19 21.39 128.13ZM13.54 132.72" +
            "C13.54 134.59 12.02 136.11 10.14 136.11 8.27 136.11 6.75 134.59 6.75 132.72 6.75 130.85 8.27 129.33 10.14 " +
            "129.33 12.02 129.33 13.54 130.85 13.54 132.72ZM5.39 135.9C5.39 137.67 3.96 139.11 2.19 139.11 0.41 139.11 -1.02 " +
            "137.67 -1.02 135.9 -1.02 134.13 0.41 132.69 2.19 132.69 3.96 132.69 5.39 134.13 5.39 135.9ZM-2.66 137.76C-2.66 " +
            "139.42 -4 140.76 -5.65 140.76 -7.3 140.76 -8.64 139.42 -8.64 137.76 -8.64 136.11 -7.3 134.77 -5.65 134.77 -4 " +
            "134.77 -2.66 136.11 -2.66 137.76ZM-10.32 138.48C-10.32 140 -11.56 141.24 -13.08 141.24 -14.6 141.24 -15.83 140 " +
            "-15.83 138.48 -15.83 136.96 -14.6 135.73 -13.08 135.73 -11.56 135.73 -10.32 136.96 -10.32 138.48ZM-17.4 138.28" +
            "C-17.4 139.66 -18.53 140.79 -19.91 140.79 -21.3 140.79 -22.42 139.66 -22.42 138.28 -22.42 136.89 -21.3 135.76 " +
            "-19.91 135.76 -18.53 135.76 -17.4 136.89 -17.4 138.28ZM-23.79 137.38C-23.79 138.63 -24.8 139.65 -26.06 139.65 " +
            "-27.31 139.65 -28.33 138.63 -28.33 137.38 -28.33 136.12 -27.31 135.11 -26.06 135.11 -24.8 135.11 -23.79 136.12 " +
            "-23.79 137.38ZM-29.44 136C-29.44 137.12 -30.36 138.04 -31.48 138.04 -32.61 138.04 -33.52 137.12 -33.52 136 " +
            "-33.52 134.87 -32.61 133.95 -31.48 133.95 -30.36 133.95 -29.44 134.87 -29.44 136ZM-34.39 134.31C-34.39 135.32 " +
            "-35.2 136.13 -36.21 136.13 -37.22 136.13 -38.04 135.32 -38.04 134.31 -38.04 133.3 -37.22 132.48 -36.21 132.48 " +
            "-35.2 132.48 -34.39 133.3 -34.39 134.31ZM-38.67 132.45C-38.67 133.35 -39.4 134.08 -40.3 134.08 -41.2 134.08 " +
            "-41.92 133.35 -41.92 132.45 -41.92 131.55 -41.2 130.82 -40.3 130.82 -39.4 130.82 -38.67 131.55 -38.67 132.45Z" +
            "M-42.35 130.53C-42.35 131.33 -43 131.98 -43.8 131.98 -44.6 131.98 -45.25 131.33 -45.25 130.53 -45.25 129.73 " +
            "-44.6 129.08 -43.8 129.08 -43 129.08 -42.35 129.73 -42.35 130.53ZM-45.51 128.62C-45.51 129.33 -46.09 129.91 " +
            "-46.8 129.91 -47.51 129.91 -48.08 129.33 -48.08 128.62 -48.08 127.91 -47.51 127.33 -46.8 127.33 -46.09 127.33 " +
            "-45.51 127.91 -45.51 128.62ZM-48.21 126.77C-48.21 127.4 -48.72 127.91 -49.35 127.91 -49.99 127.91 -50.5 127.4 " +
            "-50.5 126.77 -50.5 126.14 -49.99 125.62 -49.35 125.62 -48.72 125.62 -48.21 126.14 -48.21 126.77ZM-50.52 125.01" +
            "C-50.52 125.57 -50.97 126.02 -51.53 126.02 -52.09 126.02 -52.55 125.57 -52.55 125.01 -52.55 124.44 -52.09 " +
            "123.99 -51.53 123.99 -50.97 123.99 -50.52 124.44 -50.52 125.01Z"

    /** The mark in the foot, in a square of [MARK_SPACE]: the arch of the app's icon, and under its crown the Ramadan icon's crescent. */
    const val MARK_SPACE: Float = 1024f
    const val MARK_STROKE: Float = 88f
    const val MARK_SIZE: Float = 12f
    const val MARK_ARCH: String = "M292 780L292 520C292 372 380 268 512 216 644 268 732 372 732 520L732 780"

    /** The crescent of the mark, in the place of its dot. Never mirrored. */
    const val MARK_CRESCENT: String =
            "M429.1 399.2C441.43 427.44 471.65 443.39 501.92 437.63 532.19 431.87 554.45 405.94 555.55 375.14 556.64 344.35 " +
            "536.28 316.9 506.5 309 526.32 331.44 526.56 365.07 507.06 387.79 487.56 410.51 454.29 415.38 429.1 399.2Z"

    /** The three lines at the reading start: the month and its year, the city, the days. */
    const val TITLE_SIZE: Float = 28f
    const val PLACE_SIZE: Float = 20f
    const val PLACE_WEIGHT: Int = 600

    /**
     * A long city steps down by half a point while it would come nearer than [MOON_AIR] to the moon. Still too wide at
     * [PLACE_LEAST] it takes two lines, [PLACE_STEP] apart, and all that stands under it moves down by as much.
     */
    const val PLACE_LEAST: Float = 14f
    const val PLACE_STEP: Float = 18f
    const val MOON_AIR: Float = 20f

    const val RANGE_SIZE: Float = 10.5f

    /** The title's baseline under [MOON_MIDDLE], the city's under the title's, the range's under the city's. */
    data class Lines(val title: Float, val place: Float, val range: Float)

    fun lines(language: String): Lines = when (language) {
        "ar", "fa" -> Lines(-13.5f, 30f, 20f)
        "ur" -> Lines(-19f, 35f, 24f)
        "bn" -> Lines(-13.5f, 30f, 20f)
        "hi" -> Lines(-14.5f, 30f, 20f)
        else -> Lines(-13f, 28f, 19.5f)
    }

    /** Where the band of the column heads begins, from the paper's top. */
    const val HEADS_TOP_A4: Float = 151f
    const val HEADS_TOP_LETTER: Float = 148f

    /** The foot's lower edge, from the paper's. */
    const val FOOT_EDGE: Float = 30f

    /** The width of the table and the foot on both papers, centred. */
    const val WIDTH: Float = 539f

    /** The cells, and the end of suhoor and iftar a little larger. Where a sheet needs smaller type, both step down together. */
    const val BODY_SIZE: Float = 11f
    const val STRONG_SIZE: Float = 12.5f

    /** The month in tens: more air before the 11th and the 21st, and in its middle an amber rule in place of the row's. */
    val TENS: List<Int> = listOf(11, 21)
    const val TENS_GAP: Float = 6f
    const val TENS_RULE: Float = 0.6f

    /** The foot's line height, by its type size. */
    const val FOOT_LEADING: Float = 1.2f
}

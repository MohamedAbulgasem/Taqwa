package world.taqwa.app.ramadan.sheet

/**
 * "Get Taqwa" in the foot of the Ramadan timetable: a QR code of [ADDRESS], which opens the App Store on an iPhone and Google
 * Play on an Android phone (site/campaigns.json, the channel "ramadan"). The owner asked for it on 26 December 2026, for the
 * sheets that go from hand to hand.
 *
 * As [CrescentSheet] is for the rest of the sheet, this is the one home of the code's drawing and its numbers: the app lays its
 * sheet out from here, and tools/timetables hands them to the site, so nothing here may come from Compose or from a platform.
 *
 * A sheet once printed keeps its code for good, so the address must go on leading to the stores. GetTaqwaCodeTest reads it
 * back out of [CODE], as a phone does.
 */
object GetTaqwaCode {
    const val ADDRESS: String = "https://taqwa.world/get/ramadan/"

    /**
     * The dark modules in a square of [MODULES] to a side (version 3, level M), as the outlines of all that touches: absolute M,
     * L and Z, as in [CrescentSheet]. Never mirrored.
     */
    const val MODULES: Int = 29
    const val CODE: String =
            "M0 0L7 0 7 7 0 7ZM8 0L11 0 11 1 10 1 10 2 8 2ZM13 0L16 0 16 1 14 1 14 2 13 2ZM19 0L21 0 21 1 19 1ZM22 0L29 0 29 7 " +
            "22 7ZM1 1L1 6 6 6 6 1ZM11 1L12 1 12 2 11 2ZM16 1L19 1 19 2 17 2 17 3 16 3ZM23 1L23 6 28 6 28 1ZM2 2L5 2 5 5 2 5ZM10 " +
            "2L11 2 11 3 10 3ZM19 2L21 2 21 3 19 3ZM24 2L27 2 27 5 24 5ZM8 3L10 3 10 4 8 4ZM14 3L16 3 16 4 15 4 15 5 14 5ZM17 " +
            "3L19 3 19 4 17 4ZM12 4L13 4 13 5 12 5ZM16 4L17 4 17 5 19 5 19 4 20 4 20 5 21 5 21 7 20 7 20 6 19 6 19 7 20 7 20 9 " +
            "22 9 22 8 23 8 23 9 25 9 25 11 24 11 24 10 19 10 19 9 17 9 17 8 16 8 16 10 14 10 14 11 11 11 11 10 13 10 13 8 14 8 " +
            "14 9 15 9 15 7 16 7 16 6 15 6 15 5 16 5ZM9 5L11 5 11 7 10 7 10 6 9 6ZM13 5L14 5 14 6 13 6ZM8 6L9 6 9 8 8 8ZM12 6L13 " +
            "6 13 7 12 7ZM14 6L15 6 15 7 14 7ZM17 6L17 7 18 7 18 6ZM0 8L1 8 1 9 2 9 2 11 3 11 3 10 4 10 4 11 5 11 5 10 4 10 4 9 " +
            "5 9 5 8 8 8 8 10 9 10 9 8 10 8 10 9 11 9 11 10 10 10 10 11 6 11 6 12 8 12 8 13 9 13 9 14 7 14 7 13 5 13 5 14 7 14 7 " +
            "15 6 15 6 16 5 16 5 17 4 17 4 14 3 14 3 13 4 13 4 12 3 12 3 13 1 13 1 12 0 12 0 11 1 11 1 10 0 10ZM2 8L4 8 4 9 2 9Z" +
            "M11 8L12 8 12 9 11 9ZM25 8L26 8 26 9 25 9ZM27 8L29 8 29 10 28 10 28 9 27 9ZM6 9L6 10 7 10 7 9ZM16 10L17 10 17 12 16 " +
            "12ZM26 10L28 10 28 11 26 11ZM10 11L11 11 11 13 9 13 9 12 10 12ZM20 11L24 11 24 13 23 13 23 12 22 12 22 13 21 13 21 " +
            "12 20 12ZM28 11L29 11 29 12 28 12ZM12 12L13 12 13 13 12 13ZM14 12L16 12 16 13 15 13 15 14 14 14ZM17 12L18 12 18 14 " +
            "17 14 17 16 16 16 16 15 15 15 15 14 16 14 16 13 17 13ZM19 12L20 12 20 13 21 13 21 14 20 14 20 15 19 15ZM25 12L27 12 " +
            "27 13 29 13 29 15 28 15 28 18 27 18 27 21 29 21 29 22 28 22 28 23 27 23 27 22 26 22 26 24 25 24 25 25 26 25 26 26 " +
            "24 26 24 27 23 27 23 25 22 25 22 26 21 26 21 25 20 25 20 23 19 23 19 22 20 22 20 20 21 20 21 19 23 19 23 17 24 17 " +
            "24 18 25 18 25 19 24 19 24 20 26 20 26 18 25 18 25 17 24 17 24 15 25 15 25 16 26 16 26 17 27 17 27 15 26 15 26 13 " +
            "25 13ZM11 13L12 13 12 14 14 14 14 15 12 15 12 16 10 16 10 15 9 15 9 14 11 14ZM22 13L23 13 23 14 22 14ZM0 14L3 14 3 " +
            "15 2 15 2 16 1 16 1 15 0 15ZM21 14L22 14 22 15 23 15 23 16 22 16 22 18 20 18 20 15 21 15ZM23 14L24 14 24 15 23 15Z" +
            "M7 15L9 15 9 17 10 17 10 21 9 21 9 22 10 22 10 21 11 21 11 22 13 22 13 23 10 23 10 24 8 24 8 21 6 21 6 20 7 20 7 19 " +
            "5 19 5 18 8 18 8 16 7 16ZM14 15L15 15 15 16 16 16 16 17 15 17 15 18 16 18 16 17 18 17 18 18 17 18 17 19 19 19 19 22 " +
            "18 22 18 21 13 21 13 18 14 18ZM2 16L3 16 3 17 2 17ZM6 16L7 16 7 17 6 17ZM12 16L13 16 13 17 12 17ZM18 16L19 16 19 17 " +
            "18 17ZM1 17L2 17 2 18 1 18ZM3 17L4 17 4 19 3 19ZM11 17L12 17 12 19 11 19ZM0 18L1 18 1 19 0 19ZM4 19L5 19 5 20 4 20Z" +
            "M8 19L8 20 9 20 9 19ZM1 20L4 20 4 21 1 21ZM11 20L12 20 12 21 11 21ZM21 21L21 24 24 24 24 21ZM0 22L7 22 7 29 0 29Z" +
            "M14 22L15 22 15 23 16 23 16 24 13 24 13 23 14 23ZM17 22L18 22 18 23 17 23ZM22 22L23 22 23 23 22 23ZM1 23L1 28 6 28 " +
            "6 23ZM18 23L19 23 19 24 18 24ZM28 23L29 23 29 24 28 24ZM2 24L5 24 5 27 2 27ZM10 24L12 24 12 25 11 25 11 26 10 26Z" +
            "M17 24L18 24 18 26 15 26 15 25 17 25ZM26 24L28 24 28 25 26 25ZM8 25L9 25 9 26 10 26 10 27 8 27ZM12 25L14 25 14 26 " +
            "13 26 13 27 11 27 11 26 12 26ZM28 25L29 25 29 27 28 27ZM14 26L15 26 15 27 16 27 16 28 14 28 14 29 10 29 10 27 11 27 " +
            "11 28 13 28 13 27 14 27ZM18 26L20 26 20 27 21 27 21 28 22 28 22 27 23 27 23 29 18 29ZM26 26L27 26 27 27 26 27ZM24 " +
            "27L26 27 26 29 25 29 25 28 24 28ZM27 27L28 27 28 29 27 29ZM8 28L9 28 9 29 8 29Z"

    /**
     * The code's side on paper, 19 mm. It stands in the foot's far corner: on the right of a left-to-right sheet, on the left of
     * the others. At 54 points three readers still read it from a picture of the page 1000 dots high; at 48 one of them stops at 1200.
     */
    const val SIZE: Float = 54f

    /** From the foot's rule down to the code, and from the code down to its words. */
    const val UNDER_RULE: Float = 8f
    const val WORDS_UNDER: Float = 3.5f

    /** The words: in the middle under the code; where they are wider than it, flush with the sheet's edge, as the code is. */
    const val WORDS_SIZE: Float = 7.5f
    const val WORDS_WEIGHT: Int = 700

    /** The least ground between the foot's texts and the code, or its words where they reach farther. */
    const val CLEAR: Float = 12f
}

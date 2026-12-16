package world.taqwa.app.i18n

/**
 * The mark between two parts of one line (the reader's juz and page, the Prayer header's two
 * dates, the Qibla card's bearing and distance, a notification's words and its time), decided in
 * one place from the interface language and the digits the line is drawn in. No caller picks it
 * by hand.
 *
 * Beside Eastern Arabic digits the middle dot reads as a digit: Persian's zero (U+06F0) is a small
 * dot, so juz 3 and page 42 drawn with the dot between them can read as juz 30, and Arabic's zero
 * (U+0660) is the same small dot. So the owner's ruling of 5 December 2026: a bar wherever a line
 * is drawn with Eastern Arabic digits, which is
 *
 * - Persian always: its phones draw the Extended Arabic-Indic digits, and the watches, which draw
 *   Western ones, keep the same mark, so one interface never shows two;
 * - Arabic and Urdu only where their digits are Arabic-Indic or Extended Arabic-Indic (Egyptian
 *   Arabic, an Arabic phone set to Arabic-Indic digits, Urdu in India); Arabic and Urdu with
 *   Western digits keep the dot;
 * - every other language the dot, exactly as before.
 *
 * The bar is held to the part before it by a no-break space and followed by an ordinary one, so a
 * line that wraps there ends in the bar and the next line never starts with it.
 */
object LineSeparator {
    /** The separator every line drew before, and still draws outside the cases above. */
    val DOT: String = " ${Char(0x00B7)} "

    /** The bar: a no-break space, the vertical line and a space. */
    val BAR: String = "${Char(0x00A0)}| "

    /** The separator for a line in [language] drawn with digits whose zero is [digitZero]. */
    fun of(language: UiLanguage, digitZero: Char): String = when (language) {
        UiLanguage.PERSIAN -> BAR
        UiLanguage.ARABIC, UiLanguage.URDU -> if (digitZero in EASTERN_ZEROS) BAR else DOT
        else -> DOT
    }

    /**
     * The same, from a language tag ("fa-IR", "ar-EG") and the platform's own rendering of the
     * digit zero for it (`localizedDigits(0)`: U+06F0, U+0660 or "0").
     */
    fun of(languageTag: String, localizedZero: String): String =
        of(UiLanguage.of(languageTag), zeroOf(localizedZero))

    /**
     * The digit in the platform's rendering of zero: its first digit, so that a bidi mark a
     * formatter may put before it changes nothing, as in NumberMarks; "0" when there is none.
     */
    fun zeroOf(localizedZero: String): Char = localizedZero.firstOrNull { it.isDigit() } ?: '0'

    /** [text] with every [DOT] it holds written as [separator]; [text] itself when that is the dot. */
    fun apply(text: String, separator: String): String =
        if (separator == DOT) text else text.replace(DOT, separator)

    /** The zeros of the Arabic-Indic (U+0660) and Extended Arabic-Indic (U+06F0) digit sets. */
    private val EASTERN_ZEROS = setOf(Char(0x0660), Char(0x06F0))
}

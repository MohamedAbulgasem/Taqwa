package world.taqwa.app.i18n

/**
 * The marks inside a number (the decimal mark and the mark between groups of three), decided in one
 * place from the interface language and the digits the number is drawn in, as [LineSeparator]
 * decides the mark between two parts of a line. The method notes' angles and the Qibla distance
 * take their marks from here. The recitation sizes (NumberStyle) take only the Arabic decimal mark
 * from here and write their Western and Bengali marks themselves, held to [decimal]'s table by
 * NumberMarksLinesTest; the website's city pages follow the same rule in their own Python.
 *
 * Beside Eastern Arabic digits a Latin full stop reads as a digit: Persian's zero (U+06F0) and
 * Arabic's (U+0660) are a small dot, so 18.5 degrees drawn with a full stop between Persian digits
 * can read as 1805, the same trouble the bar solved for the line separator. So the owner's ruling
 * of 5 December 2026 (E17): a number drawn with Arabic-Indic or Extended Arabic-Indic digits takes
 * the marks CLDR gives those digits in Persian, Arabic and Urdu,
 *
 * - the decimal mark U+066B ARABIC DECIMAL SEPARATOR, and
 * - the thousands mark U+066C ARABIC THOUSANDS SEPARATOR,
 *
 * whatever the language: the digit set decides before the language does, so a Samsung phone in
 * ar-LY that draws Arabic-Indic digits takes the Arabic marks with them. Western digits keep the
 * marks they always had, by language, and Bengali digits a point and a comma, as Bangladesh writes
 * them:
 *
 * - decimal: a comma for French, Turkish and Indonesian, a point everywhere else ([decimal]);
 * - thousands: a narrow no-break space for French, a point for Turkish and Indonesian, a comma
 *   everywhere else ([thousands]), from 100,000 on without the lakh grouping (no caller reaches it);
 * - the point of a figure that has always been written with a point in every language, an angle's
 *   (Egypt's 19.5 degrees, in French too), stays a point beside Western digits ([point]).
 */
object NumberMarks {

    /** U+066B ARABIC DECIMAL SEPARATOR, written with Arabic-Indic and Extended Arabic-Indic digits. */
    val ARABIC_DECIMAL_SEPARATOR: Char = Char(0x066B)

    /** U+066C ARABIC THOUSANDS SEPARATOR, written with Arabic-Indic and Extended Arabic-Indic digits. */
    val ARABIC_THOUSANDS_SEPARATOR: Char = Char(0x066C)

    /** U+202F NARROW NO-BREAK SPACE: French grouping, which never lets a number break across lines. */
    val NARROW_NO_BREAK_SPACE: Char = Char(0x202F)

    /** Whether digits whose zero is [digitZero] are Arabic-Indic (U+0660) or Extended Arabic-Indic (U+06F0). */
    fun easternDigits(digitZero: Char): Boolean = digitZero in EASTERN_ZEROS

    /** The decimal mark for a number in [language] drawn with digits whose zero is [digitZero]. */
    fun decimal(language: UiLanguage, digitZero: Char): Char = when {
        easternDigits(digitZero) -> ARABIC_DECIMAL_SEPARATOR
        digitZero == BENGALI_ZERO -> '.'
        language in COMMA_DECIMAL_LANGUAGES -> ','
        else -> '.'
    }

    /** The mark between groups of three for a number in [language] drawn with digits whose zero is [digitZero]. */
    fun thousands(language: UiLanguage, digitZero: Char): Char = when {
        easternDigits(digitZero) -> ARABIC_THOUSANDS_SEPARATOR
        digitZero == BENGALI_ZERO -> ','
        language == UiLanguage.FRENCH -> NARROW_NO_BREAK_SPACE
        language == UiLanguage.TURKISH || language == UiLanguage.INDONESIAN -> '.'
        else -> ','
    }

    /**
     * The point of a figure every Western-digit language has always written with a point (an
     * angle): the Arabic decimal mark beside Eastern Arabic digits, the full stop beside any other.
     */
    fun point(digitZero: Char): Char = if (easternDigits(digitZero)) ARABIC_DECIMAL_SEPARATOR else '.'

    /**
     * The same three from a language tag ("fa-IR", "ar-EG") and the platform's own rendering of the
     * digit zero for it (`localizedDigits(0)`): its first digit counts, so a mark the platform puts
     * around it changes nothing, and an empty one reads as Western.
     */
    fun decimal(languageTag: String, localizedZero: String): Char = decimal(UiLanguage.of(languageTag), zeroOf(localizedZero))

    fun thousands(languageTag: String, localizedZero: String): Char = thousands(UiLanguage.of(languageTag), zeroOf(localizedZero))

    fun point(localizedZero: String): Char = point(zeroOf(localizedZero))

    private fun zeroOf(localizedZero: String): Char = localizedZero.firstOrNull { it.isDigit() } ?: '0'

    private val EASTERN_ZEROS = setOf(Char(0x0660), Char(0x06F0))
    private val BENGALI_ZERO = Char(0x09E6)
    private val COMMA_DECIMAL_LANGUAGES = setOf(UiLanguage.FRENCH, UiLanguage.TURKISH, UiLanguage.INDONESIAN)
}

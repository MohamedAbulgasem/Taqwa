package world.taqwa.app.i18n

/**
 * Which digits the countdown in the Prayer screen's ring is written in. It lives apart from
 * [CountdownFormatter], which needs `PlatformFormat` and so Compose, so that the website's
 * timetable generator (`tools/timetables`) can compile the same rule and a city page counts down in
 * the app's digits.
 */
object CountdownDigits {

    /**
     * Set by the on-device check in Task 22's verification step. Defaults to `false` — the
     * conservative, always-correct choice — until someone confirms Arabic-Indic glyphs are
     * tabular in the system Arabic face on both an Android OEM Arabic font and iOS's SF Arabic.
     */
    const val ARABIC_INDIC_DIGITS_VERIFIED_TABULAR = false

    /**
     * ar-EG and ar-SA default to Arabic-Indic digits; ar-LY, ar-MA, ar-TN and ar-DZ default to
     * Western already, so the fallback question never arises for them. Bengali defaults to its
     * own digits everywhere, and Persian to the Extended Arabic-Indic ones in Iran and Afghanistan
     * alike, and the same tabular-width question applies to both (the three-languages design,
     * 3 December 2026: Persian's ring counts in Western digits, as ar-EG's and Bengali's do).
     */
    fun defaultsToArabicIndicDigits(languageTag: String): Boolean =
        languageTag.uppercase() in setOf("AR-EG", "AR-SA") ||
            UiLanguage.of(languageTag).let { it == UiLanguage.BENGALI || it == UiLanguage.PERSIAN }

    /** True when the countdown for [languageTag] is written in Western digits rather than the locale's own. */
    fun westernFallback(languageTag: String, tabularDigitsVerified: Boolean = ARABIC_INDIC_DIGITS_VERIFIED_TABULAR): Boolean =
        defaultsToArabicIndicDigits(languageTag) && !tabularDigitsVerified

    /**
     * The same answer for a caller that can ask the platform which digits it writes: [ownZero] is
     * the format's own zero (`PlatformFormat.localizedDigits(0)`). Every locale whose zero is not the
     * Western one counts down in Western digits until the glyphs are verified tabular, so the ring
     * does not shift each second: Arabic in Iraq, Jordan or Kuwait, Urdu in India on Android (an
     * iPhone's writes Western digits there anyway), any phone set to its own numbering (`-u-nu-`),
     * and the tags [defaultsToArabicIndicDigits] names, which it reads without asking (the owner's
     * yes of 18 December 2026, Urdu in India included). The one-argument form is that tag rule
     * alone, for a caller with no format to ask.
     */
    fun westernFallback(languageTag: String, ownZero: String, tabularDigitsVerified: Boolean = ARABIC_INDIC_DIGITS_VERIFIED_TABULAR): Boolean =
        !tabularDigitsVerified && (defaultsToArabicIndicDigits(languageTag) || ownZero != "0")
}

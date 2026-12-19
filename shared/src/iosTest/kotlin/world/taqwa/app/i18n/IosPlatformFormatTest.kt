package world.taqwa.app.i18n

import kotlinx.datetime.LocalDate
import platform.Foundation.NSLocale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * The real iOS formatter on the simulator, the iOS twin of `AndroidPlatformFormatTest`, and the only
 * check of the 12-hour markers iOS itself supplies. The rule under test is the same: the platform's
 * own day-period symbol (`NSDateFormatter`'s `AMSymbol` and `PMSymbol` for the language), joined to
 * the digits by U+00A0, before them only in Turkish. Where the expectation is a whole string it is
 * what Foundation's CLDR data gives; for English the shape is checked and the marker is whatever
 * Foundation returns, so a Foundation that spells it differently does not fail the test.
 *
 * It builds [IosPlatformFormat] for a given locale and language, never the simulator's own, so the
 * expectations do not depend on how the simulator is set up. The joining space is written as an
 * escape because a literal U+00A0 in source is invisible.
 */
class IosPlatformFormatTest {
    private fun format(identifier: String, language: String, clock: ClockFormat) =
        IosPlatformFormat(clock, NSLocale(localeIdentifier = identifier), language)

    @Test
    fun `twenty four hour is unchanged`() {
        assertEquals("18:32", format("en_US", "en-US", ClockFormat.TWENTY_FOUR_HOUR).clockTime(18, 32))
        assertEquals("3:07", format("en_GB", "en-GB", ClockFormat.TWENTY_FOUR_HOUR).clockTime(3, 7))
        assertEquals("18:32", format("tr_TR", "tr-TR", ClockFormat.TWENTY_FOUR_HOUR).clockTime(18, 32))
        // The digit-set guard: 24-hour keeps each locale's own numerals and has no marker.
        assertEquals("١٨:٣٢", format("ar_EG", "ar-EG", ClockFormat.TWENTY_FOUR_HOUR).clockTime(18, 32))
    }

    @Test
    fun `turkish puts the marker first`() {
        assertEquals("ÖS\u00A06:32", format("tr_TR", "tr-TR", ClockFormat.TWELVE_HOUR).clockTime(18, 32))
        assertEquals("ÖÖ\u00A05:44", format("tr_TR", "tr-TR", ClockFormat.TWELVE_HOUR).clockTime(5, 44))
    }

    @Test
    fun `egyptian arabic keeps its digits and puts its own marker after them`() {
        val arabic = format("ar_EG", "ar-EG", ClockFormat.TWELVE_HOUR)
        assertEquals("٦:٣٢\u00A0م", arabic.clockTime(18, 32))
        assertEquals("٥:٤٤\u00A0ص", arabic.clockTime(5, 44))
    }

    @Test
    fun `english puts the platform's marker after the digits`() {
        for ((identifier, language) in listOf("en_US" to "en-US", "en_GB" to "en-GB")) {
            val english = format(identifier, language, ClockFormat.TWELVE_HOUR)
            val evening = english.clockTime(18, 32)
            val night = english.clockTime(0, 5)
            val noon = english.clockTime(12, 5)
            assertTrue(evening.startsWith("6:32\u00A0"), "$language evening: $evening")
            assertTrue(night.startsWith("12:05\u00A0"), "$language just after midnight: $night")
            assertTrue(noon.startsWith("12:05\u00A0"), "$language just after noon: $noon")
            val pm = evening.substringAfter('\u00A0')
            val am = night.substringAfter('\u00A0')
            // A real marker, not a fallback: letters only, and morning and evening told apart.
            assertTrue(pm.isNotEmpty() && pm.all { it.isLetter() || it == '.' }, "$language pm marker: $pm")
            assertTrue(am.isNotEmpty() && am.all { it.isLetter() || it == '.' }, "$language am marker: $am")
            assertNotEquals(am, pm, language)
            assertEquals(pm, noon.substringAfter('\u00A0'), "$language noon is after noon")
        }
    }

    // The watch feed's words (plan 2, Task 1), the twins of AndroidPlatformFormatTest's: the date
    // words and the day markers in the words locale, and the clock figures without a day period.

    private val sunday = LocalDate(2026, 10, 18)

    @Test
    fun clockFiguresLeaveTheDayPeriodOut() {
        val twelve = format("en_US", "en-US", ClockFormat.TWELVE_HOUR)
        assertEquals("4:10", twelve.clockFigures(16, 10))
        assertEquals("12:05", twelve.clockFigures(0, 5))
        assertEquals("16:10", format("en_US", "en-US", ClockFormat.TWENTY_FOUR_HOUR).clockFigures(16, 10))
    }

    @Test
    fun arabicIndicFiguresInTwelveHours() {
        assertEquals("٤:١٠", format("ar_SA", "ar-SA", ClockFormat.TWELVE_HOUR).clockFigures(16, 10))
    }

    @Test
    fun dayPeriodsAreTheLocalesOwn() {
        assertEquals("AM" to "PM", format("en_US", "en-US", ClockFormat.TWELVE_HOUR).dayPeriods(UiLanguage.ENGLISH))
        assertEquals("ص" to "م", format("ar_SA", "ar-SA", ClockFormat.TWELVE_HOUR).dayPeriods(UiLanguage.ARABIC))
    }

    @Test
    fun shortWeekdayAndMonthAreCldrsAbbreviations() {
        val english = format("en_US", "en-US", ClockFormat.TWENTY_FOUR_HOUR)
        assertEquals("Sun" to "Oct", english.shortWeekday(sunday, UiLanguage.ENGLISH) to english.shortMonth(sunday, UiLanguage.ENGLISH))
        // Foundation's CLDR abbreviates the Arabic weekday without its article, where the JVM's
        // (AndroidPlatformFormatTest) writes it in full: the rule is the platform's own `EEE`, so
        // the expectation follows Foundation and the code does not change. The month is the same.
        val arabic = format("ar_SA", "ar-SA", ClockFormat.TWENTY_FOUR_HOUR)
        assertEquals("أحد" to "أكتوبر", arabic.shortWeekday(sunday, UiLanguage.ARABIC) to arabic.shortMonth(sunday, UiLanguage.ARABIC))
    }

    @Test
    fun longWeekdayAndMonthAreCldrsFullForms() {
        val english = format("en_US", "en-US", ClockFormat.TWENTY_FOUR_HOUR)
        assertEquals("Sunday" to "October", english.longWeekday(sunday, UiLanguage.ENGLISH) to english.longMonth(sunday, UiLanguage.ENGLISH))
        val arabic = format("ar_SA", "ar-SA", ClockFormat.TWENTY_FOUR_HOUR)
        assertEquals("الأحد" to "أكتوبر", arabic.longWeekday(sunday, UiLanguage.ARABIC) to arabic.longMonth(sunday, UiLanguage.ARABIC))
        val hebrew = format("he_IL", "he-IL", ClockFormat.TWENTY_FOUR_HOUR)
        assertEquals("Sunday" to "October", hebrew.longWeekday(sunday, UiLanguage.ENGLISH) to hebrew.longMonth(sunday, UiLanguage.ENGLISH))
    }

    @Test
    fun outsideTheSevenTheDateWordsAreTheInterfaceLanguages() {
        val f = format("he_IL", "he-IL", ClockFormat.TWENTY_FOUR_HOUR)
        assertEquals("Sun" to "Oct", f.shortWeekday(sunday, UiLanguage.ENGLISH) to f.shortMonth(sunday, UiLanguage.ENGLISH))
        assertEquals("Sunday" to "October", f.longWeekday(sunday, UiLanguage.ENGLISH) to f.longMonth(sunday, UiLanguage.ENGLISH))
        assertEquals("AM" to "PM", f.dayPeriods(UiLanguage.ENGLISH))
        assertEquals("${f.localizedDigits(16)}:${f.localizedDigits(10)}", f.clockFigures(16, 10))
        // The app's own longDate and clockTime are unchanged: still the locale's own words and day
        // period, never the words locale's.
        val longDate = f.longDate(sunday)
        assertFalse(longDate.contains("October"), "longDate: $longDate")
        assertTrue(longDate.contains(f.localizedDigits(2026)), "longDate: $longDate")
        val twelve = format("he_IL", "he-IL", ClockFormat.TWELVE_HOUR).clockTime(16, 10)
        assertTrue(twelve.startsWith("4:10"), "clockTime: $twelve")
        assertFalse(twelve.endsWith("PM"), "clockTime keeps the locale's own marker: $twelve")
    }

    @Test
    fun theWordsFollowTheLanguageNotTheFormat() {
        val english = format("en_US", "en-US", ClockFormat.TWELVE_HOUR)
        assertEquals("أحد" to "أكتوبر", english.shortWeekday(sunday, UiLanguage.ARABIC) to english.shortMonth(sunday, UiLanguage.ARABIC))
        assertEquals("ص" to "م", english.dayPeriods(UiLanguage.ARABIC))
        assertEquals("18", english.localizedDigits(18))
        val arabic = format("ar_SA", "ar-SA", ClockFormat.TWELVE_HOUR)
        assertEquals("Sun" to "Oct", arabic.shortWeekday(sunday, UiLanguage.ENGLISH) to arabic.shortMonth(sunday, UiLanguage.ENGLISH))
        assertEquals("AM" to "PM", arabic.dayPeriods(UiLanguage.ENGLISH))
        assertEquals("١٨", arabic.localizedDigits(18))
    }

    @Test
    fun theZeroTheRingAsksForIsTheLocalesOwnWhereNoTagRuleNamesIt() {
        // The countdown ring's Western fallback reads this zero (CountdownDigits.westernFallback):
        // Iraqi Arabic writes its own digits at its default, though the tag rule does not name it,
        // and Emirati Arabic writes Western ones. Apple's Indian Urdu writes Western digits at its
        // default, unlike Android's (whose own digits AndroidPlatformFormatTest holds), so the
        // iPhone's ring is Western there anyway; an Urdu iPhone set to its own digits asks for
        // their zero.
        assertEquals(Char(0x0660).toString(), format("ar_IQ", "ar-IQ", ClockFormat.TWENTY_FOUR_HOUR).localizedDigits(0))
        assertEquals(Char(0x06F0).toString(), format("ur_IN@numbers=arabext", "ur-IN", ClockFormat.TWENTY_FOUR_HOUR).localizedDigits(0))
        assertEquals("0", format("ar_AE", "ar-AE", ClockFormat.TWENTY_FOUR_HOUR).localizedDigits(0))
    }

    // An iPhone in Urdu (India) set to Urdu's own digits (Language & Region, Numbers: Urdu, the
    // locale ur_IN@numbers=arabext) once seemed to draw «۲۰۲٦» and a countdown of mixed digits. The
    // formatters write every number in the Extended Arabic-Indic digits, U+06F0 to U+06F9, none in the
    // Arabic-Indic ones, U+0660 to U+0669, and none Western: no line mixes two forms, and the six is
    // U+06F6, which an Urdu face draws in Urdu's own shape. The countdown ring is the one exception,
    // by the owner's yes of 18 December 2026: Western there, every digit (CountdownDigits). A guard,
    // which held when it was written; the mix was not reproduced.

    private val urduDigits = format("ur_IN@numbers=arabext", "ur-IN", ClockFormat.TWENTY_FOUR_HOUR)

    /** The digit sets [text] writes its digits in. */
    private fun digitSets(text: String): Set<String> = text.filter { it.isDigit() }.map {
        when (it.code) {
            in 0x30..0x39 -> "Western"
            in 0x0660..0x0669 -> "Arabic-Indic"
            in 0x06F0..0x06F9 -> "Extended Arabic-Indic"
            else -> "U+" + it.code.toString(16)
        }
    }.toSet()

    @Test
    fun urduIndiaWithUrduDigitsWritesEveryNumberInThoseDigits() {
        val extended = setOf("Extended Arabic-Indic")
        val date = urduDigits.longDate(LocalDate(2026, 12, 18))
        assertEquals(extended, digitSets(date), "longDate: $date")
        assertEquals(6, date.count { it.isDigit() }, "longDate: $date")
        for (n in (0..99) + 2026) assertEquals(extended, digitSets(urduDigits.localizedDigits(n)), "localizedDigits($n)")
        for (clock in ClockFormat.entries) {
            val time = format("ur_IN@numbers=arabext", "ur-IN", clock).clockTime(18, 5)
            assertEquals(extended, digitSets(time), "$clock clockTime: $time")
        }
        val left = 1.hours + 5.minutes + 6.seconds
        val ring = CountdownFormatter.countdown(left, urduDigits, tabularDigitsVerified = false)
        assertEquals(setOf("Western"), digitSets(ring), "the ring: $ring")
        // Should the glyphs ever be verified tabular, the ring takes the phone's digits, every one.
        val own = CountdownFormatter.countdown(left, urduDigits, tabularDigitsVerified = true)
        assertEquals(extended, digitSets(own), "the ring in the phone's digits: $own")
    }

    @Test
    fun urduIndiaWritesItsOwnSix() {
        assertEquals(Char(0x06F6).toString(), urduDigits.localizedDigits(6))
        val date = urduDigits.longDate(LocalDate(2026, 12, 26))
        assertTrue(Char(0x06F6) in date && Char(0x0666) !in date, "longDate: $date")
    }

    // A language's name inside a sentence. The Malay and Indonesian sentences say "bahasa" before
    // the name themselves ("dalam bahasa %2$s", "suara bahasa %1$s"), so the name must not bring
    // its own: Foundation's "Bahasa Melayu" goes in as "Melayu", and only under Malay, while the
    // list row keeps Foundation's name. The names are Foundation's own, the simulator's the same as
    // the Mac's.

    @Test
    fun underMalayTheSentenceDropsTheBahasaOfFoundationsBahasaMelayu() {
        val malay = format("ms_MY", "ms-MY", ClockFormat.TWENTY_FOUR_HOUR)
        assertEquals("Bahasa Melayu", malay.languageName("ms"))
        assertEquals("Melayu", malay.languageNameInSentence("ms"))
    }

    @Test
    fun underMalayANameWithoutBahasaGoesInAsTheListRowHasIt() {
        val malay = format("ms_MY", "ms-MY", ClockFormat.TWENTY_FOUR_HOUR)
        assertEquals("Inggeris", malay.languageName("en"))
        assertEquals("Inggeris", malay.languageNameInSentence("en"))
        for (code in UiLanguage.codes) {
            val inSentence = malay.languageNameInSentence(code)
            assertFalse(inSentence.startsWith("Bahasa", ignoreCase = true), "$code: $inSentence")
            if (code != "ms") assertEquals(malay.languageName(code), inSentence, code)
        }
    }

    // Indonesian's sentences say "bahasa" before the name as Malay's do, and Foundation's Indonesian
    // names carry no "Bahasa" of their own, so nothing is dropped. Should a Foundation ever write one
    // ("Bahasa Indonesia"), the loop fails, and the sentence rule must take Indonesian in too.
    @Test
    fun underIndonesianFoundationsNamesGoInAsTheyAre() {
        val indonesian = format("id_ID", "id-ID", ClockFormat.TWENTY_FOUR_HOUR)
        assertEquals("Indonesia", indonesian.languageName("id"))
        assertEquals("Indonesia", indonesian.languageNameInSentence("id"))
        assertEquals("Melayu", indonesian.languageName("ms"))
        assertEquals("Melayu", indonesian.languageNameInSentence("ms"))
        for (code in UiLanguage.codes) {
            val inSentence = indonesian.languageNameInSentence(code)
            assertFalse(inSentence.startsWith("Bahasa", ignoreCase = true), "$code: $inSentence")
            assertEquals(indonesian.languageName(code), inSentence, code)
        }
    }

    @Test
    fun underEnglishTheSentenceHasTheListRowsName() {
        for ((identifier, language) in listOf("en_US" to "en-US", "en_GB" to "en-GB")) {
            val english = format(identifier, language, ClockFormat.TWENTY_FOUR_HOUR)
            assertEquals("Malay", english.languageNameInSentence("ms"), language)
            for (code in UiLanguage.codes) {
                assertEquals(english.languageName(code), english.languageNameInSentence(code), "$language $code")
            }
        }
    }

    // Direction marks (LRM, RLM, ALM) come and go with the platform's data; digits, sign and order
    // are what the rule is about. Spaces are kept as the platform writes them.
    private fun plain(text: String) = text
        .filterNot { it == '\u200E' || it == '\u200F' || it == '\u061C' }

    @Test
    fun aPercentIsWrittenTheWayTheLanguageWritesIt() {
        val arabicIndic = "\u0664\u0665"
        val persian = "\u06F4\u06F5"
        val arabicPercent = "\u066A"
        assertEquals("45%", plain(format("en_US", "en-US", ClockFormat.TWENTY_FOUR_HOUR).percent(45)))
        assertEquals("%45", plain(format("tr_TR", "tr-TR", ClockFormat.TWENTY_FOUR_HOUR).percent(45)))
        // French keeps the number and its sign together: a no-break space, narrow or not.
        val french = plain(format("fr_FR", "fr-FR", ClockFormat.TWENTY_FOUR_HOUR).percent(45))
        assertTrue(french == "45\u202F%" || french == "45\u00A0%", french)
        assertEquals(arabicIndic + arabicPercent, plain(format("ar_EG", "ar-EG", ClockFormat.TWENTY_FOUR_HOUR).percent(45)))
        assertEquals(persian + arabicPercent, plain(format("fa_IR", "fa-IR", ClockFormat.TWENTY_FOUR_HOUR).percent(45)))
    }

    @Test
    fun aPercentKeepsEveryWholeNumberFromNoneToAll() {
        for (n in 0..100) {
            assertEquals(format("en_US", "en-US", ClockFormat.TWENTY_FOUR_HOUR).localizedDigits(n) + "%", plain(format("en_US", "en-US", ClockFormat.TWENTY_FOUR_HOUR).percent(n)), "$n")
        }
    }
}

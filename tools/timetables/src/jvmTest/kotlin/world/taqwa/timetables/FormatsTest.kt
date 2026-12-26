package world.taqwa.timetables

import kotlinx.datetime.LocalDate
import world.taqwa.app.i18n.DigitGrouping
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The formats a city page uses are the ones the app's Android formatter produces for a reader in
 * that country: CLDR digits and dates for the page language in the city's country.
 */
class FormatsTest {

    private val friday = LocalDate(2026, 9, 25)

    @Test
    fun libyanArabicUsesWesternDigitsAsTheAppDoesForALibyanReader() {
        assertEquals("5:35", Formats("ar", "LY").clock(5, 35))
    }

    @Test
    fun egyptianArabicUsesArabicIndicDigits() {
        assertEquals("٥:٣٥", Formats("ar", "EG").clock(5, 35))
    }

    @Test
    fun bengaliUsesBengaliDigits() {
        assertEquals("১৩:০০", Formats("bn", "BD").clock(13, 0))
    }

    @Test
    fun pakistaniUrduUsesWesternDigits() {
        assertEquals("13:00", Formats("ur", "PK").clock(13, 0))
    }

    @Test
    fun theHourIsNeverPaddedAndTheMinuteAlwaysIs() {
        assertEquals("5:07", Formats("en", "LY").clock(5, 7))
        assertEquals("13:00", Formats("en", "LY").clock(13, 0))
    }

    @Test
    fun englishFallsBackToBritishOrderWhereCldrHasNoEnglishForTheCountry() {
        assertEquals("25 September 2026", Formats("en", "LY").longDate(friday))
    }

    @Test
    fun englishFollowsTheCountryWhereCldrHasIt() {
        assertEquals("September 25, 2026", Formats("en", "US").longDate(friday))
    }

    @Test
    fun aLanguagesOwnFormHasNoCountry() {
        // Ruling R114: the "How Taqwa checks" page dates every row one way per language.
        assertEquals("25 September 2026", Formats.forLanguage("en").longDate(friday))
        assertEquals("25 septembre 2026", Formats.forLanguage("fr").longDate(friday))
        assertEquals("25 Eylül 2026", Formats.forLanguage("tr").longDate(friday))
        assertEquals("٠١٢٣٤٥٦٧٨٩", Formats.forLanguage("ar").digitSet())
        assertEquals("০১২৩৪৫৬৭৮৯", Formats.forLanguage("bn").digitSet())
        assertEquals("0123456789", Formats.forLanguage("ur").digitSet())
    }

    @Test
    fun theDayOfTheMonthIsNeverPadded() {
        val text = Formats("en", "ZA").longDate(LocalDate(2026, 9, 5))
        assertTrue(!text.contains("05"), text)
        assertTrue(text.contains("5"), text)
    }

    @Test
    fun monthTitlesAreInThePageLanguage() {
        assertEquals("September 2026", Formats("en", "LY").monthYear(2026, 9))
        assertEquals("Eylül 2026", Formats("tr", "TR").monthYear(2026, 9))
        assertTrue(Formats("fr", "MA").monthYear(2026, 9).startsWith("septembre"), Formats("fr", "MA").monthYear(2026, 9))
    }

    @Test
    fun weekdaysAreInThePageLanguage() {
        assertEquals("Friday", Formats("en", "LY").weekday(friday))
        assertEquals("الجمعة", Formats("ar", "LY").weekday(friday))
        assertEquals("Fri", Formats("en", "LY").weekdayShort(friday))
    }

    @Test
    fun countryNamesAreCldrNamesInThePageLanguage() {
        assertEquals("Libya", Formats("en", "LY").countryName("LY"))
        assertEquals("ليبيا", Formats("ar", "LY").countryName("LY"))
        assertEquals("Libye", Formats("fr", "LY").countryName("LY"))
    }

    @Test
    fun distancesAreGroupedAsTheAppGroupsThem() {
        // The app's localizedGroupedKm, which is DigitGrouping: truncated, local digits, and the
        // thousands mark of the page's language and digits. App = site rests on distance()
        // calling that same function with the page's own locale and digits; these literals are
        // the ones the app's QiblaDistanceTest holds its readers to.
        val nnbsp = DigitGrouping.NARROW_NO_BREAK_SPACE
        val arabicMark = DigitGrouping.ARABIC_THOUSANDS_SEPARATOR
        assertEquals("2,916", Formats("en", "LY").distance(2916.9))
        assertEquals("2.916", Formats("tr", "TR").distance(2916.9))
        assertEquals("2.916", Formats("id", "ID").distance(2916.9))
        assertEquals("12${nnbsp}345", Formats("fr", "FR").distance(12345.0))
        assertEquals("2${nnbsp}916", Formats("fr", "TN").distance(2916.0))
        assertEquals("٢${arabicMark}٩١٦", Formats("ar", "EG").distance(2916.2))
        assertEquals("2,916", Formats("ar", "LY").distance(2916.2))
        assertEquals("2,916", Formats("ar", "TN").distance(2916.2))
        assertEquals("2,916", Formats("ur", "PK").distance(2916.2))
        assertEquals("২,৯১৬", Formats("bn", "BD").distance(2916.2))
        assertEquals("৯৮৭", Formats("bn", "BD").distance(987.0))
    }

    @Test
    fun bearingsAreTruncatedAsTheAppTruncatesThem() {
        assertEquals("109°", Formats("en", "LY").bearing(109.8))
        assertEquals("١٠٩°", Formats("ar", "EG").bearing(109.8))
    }

    @Test
    fun utcOffsetsReadLikeTheRestOfThePage() {
        assertEquals("UTC+2", Formats("en", "LY").utcOffset(2 * 3600))
        assertEquals("UTC+5:30", Formats("en", "IN").utcOffset(5 * 3600 + 30 * 60))
        assertEquals("UTC−4", Formats("en", "US").utcOffset(-4 * 3600))
        assertEquals("UTC", Formats("en", "GB").utcOffset(0))
        assertEquals("UTC+٣", Formats("ar", "SA").utcOffset(3 * 3600))
    }

    @Test
    fun hijriDatesUseTheAppsMonthNamesAndTheLocalDigits() {
        assertEquals("12 Rabi’ al-Thani 1448", Formats("en", "LY").hijri(1448, 4, 12))
        assertEquals("١٢ ربيع الآخر ١٤٤٨", Formats("ar", "EG").hijri(1448, 4, 12))
        assertEquals("12 ربيع الآخر 1448", Formats("ar", "LY").hijri(1448, 4, 12))
    }

    @Test
    fun theFullDatePutsTheWeekdayWhereTheLanguagePutsIt() {
        assertEquals("25 Eylül 2026 Cuma", Formats("tr", "TR").fullDate(friday))
        assertEquals("Jumat, 25 September 2026", Formats("id", "ID").fullDate(friday))
        assertEquals("vendredi 25 septembre 2026", Formats("fr", "FR").fullDate(friday))
        assertTrue(Formats("en", "LY").fullDate(LocalDate(2026, 9, 5)).endsWith(" 5 September 2026"))
    }

    @Test
    fun palestineIsCalledPalestineInEveryLanguage() {
        assertEquals("Palestine", Formats("en", "PS").countryName("PS"))
        assertEquals("فلسطين", Formats("ar", "PS").countryName("PS"))
        assertEquals("Filistin", Formats("tr", "TR").countryName("PS"))
        assertEquals("Libya", Formats("en", "PS").countryName("LY"))
    }

    @Test
    fun theDigitSetIsWhatThePageScriptWritesTheCountdownIn() {
        assertEquals("0123456789", Formats("ar", "LY").digitSet())
        assertEquals("٠١٢٣٤٥٦٧٨٩", Formats("ar", "EG").digitSet())
        assertEquals("০১২৩৪৫৬৭৮৯", Formats("bn", "BD").digitSet())
    }

    @Test
    fun aHijriSpanNamesTheYearOnceWhenBothMonthsShareIt() {
        val english = Formats("en", "LY")
        assertEquals("Rabi’ al-Thani 1448", english.hijriSpan(listOf(1448 to 4)))
        assertEquals("Rabi’ al-Awwal – Rabi’ al-Thani 1448", english.hijriSpan(listOf(1448 to 3, 1448 to 4)))
        assertEquals("Dhu al-Hijjah 1448 – Muharram 1449", english.hijriSpan(listOf(1448 to 12, 1449 to 1)))
    }

    @Test
    fun aDayOfRamadanIsAShortWeekdayAndDateInTheLanguagesOwnOrder() {
        val first = LocalDate(2027, 2, 8)
        val expected = mapOf(
            "en" to "GB" to "Mon 8 Feb", "en" to "ZA" to "Mon 8 Feb", "en" to "US" to "Mon, Feb 8", "ar" to "DZ" to "الاثنين، 8 فيفري",
            "ar" to "EG" to "الاثنين، ٨ فبراير", "fr" to "FR" to "lun. 8 févr.", "tr" to "TR" to "8 Şub Pzt", "id" to "ID" to "Sen, 8 Feb",
            "ur" to "GB" to "پیر، 8 فروری", "bn" to "GB" to "সোম, ৮ ফেব", "fa" to "GB" to "دوشنبه ۸ فوریه", "ms" to "MY" to "Isn, 8 Feb",
            "hi" to "GB" to "सोम, 8 फ़र॰",
        )
        for ((locale, text) in expected) assertEquals(text, Formats(locale.first, locale.second).shortDay(first), "$locale")
    }

    @Test
    fun aRangeWritesItsYearOnceWhereBothDaysShareIt() {
        val expected = mapOf(
            "en" to "GB" to "8 Feb – 9 Mar 2027", "en" to "ZA" to "8 Feb – 9 Mar 2027", "en" to "US" to "Feb 8 – Mar 9, 2027",
            "ar" to "DZ" to "8 فيفري – 9 مارس 2027", "fr" to "FR" to "8 févr. – 9 mars 2027", "tr" to "TR" to "8 Şub – 9 Mar 2027",
            "id" to "ID" to "8 Feb – 9 Mar 2027", "ur" to "GB" to "8 فروری – 9 مارچ، 2027", "bn" to "GB" to "৮ ফেব – ৯ মার্চ, ২০২৭",
            "fa" to "GB" to "۸ فوریه تا ۹ مارس ۲۰۲۷", "ms" to "MY" to "8 Feb – 9 Mac 2027", "hi" to "GB" to "8 फ़र॰ – 9 मार्च 2027",
        )
        for ((locale, text) in expected) {
            assertEquals(text, Formats(locale.first, locale.second).dateRange(LocalDate(2027, 2, 8), LocalDate(2027, 3, 9)), "$locale")
        }
        assertEquals("26 Dec 2030 – 24 Jan 2031", Formats("en", "GB").dateRange(LocalDate(2030, 12, 26), LocalDate(2031, 1, 24)))
    }

    @Test
    fun theFirstOfAMonthIsAnOrdinalInFrenchAsInTheApp() {
        val french = Formats("fr", "FR")
        assertEquals("lun. 1er mars", french.shortDay(LocalDate(2027, 3, 1)))
        assertEquals("1er janvier 2027", french.longDate(LocalDate(2027, 1, 1)))
        assertEquals("lundi 1er mars 2027", french.fullDate(LocalDate(2027, 3, 1)))
        assertEquals("1er Ramadan 1448", french.hijri(1448, 9, 1))
        assertEquals("1er Ramadan", french.hijriDayMonth(9, 1))
        assertEquals("1er mars – 1er avr. 2027", french.dateRange(LocalDate(2027, 3, 1), LocalDate(2027, 4, 1)))
        assertEquals("1er déc. 2030 – 1er janv. 2031", french.dateRange(LocalDate(2030, 12, 1), LocalDate(2031, 1, 1)))
        for (country in listOf("DZ", "TN", "MA", "BE", "CH", "CA", "")) {
            assertTrue(Formats("fr", country).longDate(LocalDate(2027, 3, 1)).startsWith("1er mars"), country)
        }
    }

    @Test
    fun everyOtherFrenchDayAndEveryOtherLanguagesFirstIsAPlainNumber() {
        val french = Formats("fr", "FR")
        for (day in listOf(11, 21, 31)) {
            val date = LocalDate(2027, 3, day)
            assertEquals("$day mars 2027", french.longDate(date))
            assertTrue(french.shortDay(date).endsWith(" $day mars"), french.shortDay(date))
            if (day < 30) assertEquals("$day Ramadan 1448", french.hijri(1448, 9, day))
        }
        // A month's name alone, a bare number and a time have no first.
        assertEquals("mars 2027", french.monthYear(2027, 3))
        assertEquals("1", french.digits(1))
        assertEquals("1:00", french.clock(1, 0))
        for (language in listOf("en", "ar", "tr", "id", "ur", "bn", "fa", "ms", "hi")) {
            val f = Formats(language, "")
            for (text in listOf(f.longDate(LocalDate(2027, 3, 1)), f.shortDay(LocalDate(2027, 3, 1)), f.hijri(1448, 9, 1))) {
                assertTrue(!Regex("\\der").containsMatchIn(text), "$language $text")
            }
        }
    }
}

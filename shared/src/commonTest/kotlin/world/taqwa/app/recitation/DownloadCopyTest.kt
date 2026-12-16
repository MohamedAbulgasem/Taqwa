package world.taqwa.app.recitation

import world.taqwa.app.i18n.DigitGrouping
import world.taqwa.app.i18n.LineSeparator
import world.taqwa.app.i18n.UiLanguage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DownloadCopyTest {

    private val nine = (9.3 * MEGABYTE).toLong()
    private val whole = (58.2 * MEGABYTE).toLong()

    @Test
    fun progressReadsAsOneLineWithTheUnitOnce() {
        assertEquals(
            "Al-Baqarah · 9.3 of 58.2\u00A0MB",
            DownloadCopy.progress("Al-Baqarah", nine, whole, "en-GB", NumberStyle.WESTERN),
        )
    }

    @Test
    fun arabicProgressUsesArabicIndicDigitsAndSeparator() {
        assertEquals(
            "البقرة" + LineSeparator.BAR + "٩٫٣ من ٥٨٫٢\u00A0م.ب",
            DownloadCopy.progress("البقرة", nine, whole, "ar-EG", NumberStyle.ARABIC_INDIC),
        )
    }

    @Test
    fun aPersianReaderGetsTheExtendedDigitsAndTheArabicDecimalMark() {
        // A Persian phone draws ۰-۹ with ٫ everywhere, so its sizes do too, as an Egyptian
        // phone's Arabic-Indic ones do.
        assertEquals(
            "البقرة" + LineSeparator.BAR + "۹٫۳ از ۵۸٫۲\u00A0مگابایت",
            DownloadCopy.progress("البقرة", nine, whole, "fa-IR", NumberStyle.EXTENDED_ARABIC_INDIC),
        )
    }

    @Test
    fun aMalayReaderWritesTheDecimalWithAPointNotAsIndonesianDoes() {
        assertEquals(
            "Al-Baqarah · 9.3 daripada 58.2\u00A0MB",
            DownloadCopy.progress("Al-Baqarah", nine, whole, "ms-MY", NumberStyle.of("ms-MY", "0")),
        )
    }

    @Test
    fun aLibyanReaderKeepsWesternDigitsUnderArabicWords() {
        // The style is the platform's answer, not the language's: ar-LY formats with 0-9.
        assertEquals(
            "البقرة · 9.3 من 58.2\u00A0م.ب",
            DownloadCopy.progress("البقرة", nine, whole, "ar-LY", NumberStyle.WESTERN),
        )
    }

    @Test
    fun aSizeNeverWrapsAwayFromItsUnitInAnyLanguage() {
        // The shade wraps a long line at its spaces, so the total is joined to its unit by a
        // no-break space, as the app's own size strings join theirs (SizeUnitsResourcesTest).
        for (language in UiLanguage.entries) {
            val line = DownloadCopy.progress("Al-Baqarah", nine, whole, language.code, NumberStyle.WESTERN)
            assertTrue("58.2\u00A0" in line, "${language.code}: $line")
            assertFalse("58.2 " in line, "${language.code}: $line")
        }
        // Urdu's unit is two words, and its halves stay together too.
        assertEquals(
            "البقرة · 58.2\u00A0ایم\u00A0بی میں سے 9.3",
            DownloadCopy.progress("البقرة", nine, whole, "ur-PK", NumberStyle.WESTERN),
        )
        // An Indian Urdu phone draws the extended digits, so its line takes the bar (LineSeparator).
        assertEquals(
            "البقرة" + LineSeparator.BAR + "۵۸٫۲\u00A0ایم\u00A0بی میں سے ۹٫۳",
            DownloadCopy.progress("البقرة", nine, whole, "ur-IN", NumberStyle.EXTENDED_ARABIC_INDIC),
        )
        assertEquals(
            "আল-বাকারা · ৫৮.২\u00A0এমবি-এর মধ্যে ৯.৩",
            DownloadCopy.progress("আল-বাকারা", nine, whole, "bn-BD", NumberStyle.BENGALI),
        )
        assertEquals(
            "अल-बक़रह · 58.2\u00A0एमबी में से 9.3",
            DownloadCopy.progress("अल-बक़रह", nine, whole, "hi-IN", NumberStyle.WESTERN),
        )
    }

    @Test
    fun theBatchLineCountsSurahsInEveryLanguage() {
        assertEquals(
            "Mishary Rashid Alafasy · 12 of 114\u00A0surahs",
            DownloadCopy.batch("Mishary Rashid Alafasy", 12, 114, "en", NumberStyle.WESTERN),
        )
        assertEquals("العفاسي" + LineSeparator.BAR + "١٢ من ١١٤\u00A0سورة", DownloadCopy.batch("العفاسي", 12, 114, "ar", NumberStyle.ARABIC_INDIC))
        assertEquals("Alafasy · 12 sur 114\u00A0sourates", DownloadCopy.batch("Alafasy", 12, 114, "fr", NumberStyle.WESTERN_COMMA))
        assertEquals("Alafasy · 114\u00A0sureden 12", DownloadCopy.batch("Alafasy", 12, 114, "tr-TR", NumberStyle.WESTERN_COMMA))
        assertEquals("Alafasy · 12 dari 114\u00A0surah", DownloadCopy.batch("Alafasy", 12, 114, "id", NumberStyle.WESTERN_COMMA))
        assertEquals("العفاسی · 114 میں سے 12\u00A0سورتیں", DownloadCopy.batch("العفاسی", 12, 114, "ur-PK", NumberStyle.WESTERN))
        assertEquals("আল-আফাসি · ১১৪টির মধ্যে ১২টি\u00A0সূরা", DownloadCopy.batch("আল-আফাসি", 12, 114, "bn-BD", NumberStyle.BENGALI))
        assertEquals("العفاسي" + LineSeparator.BAR + "۱۲ از ۱۱۴\u00A0سوره", DownloadCopy.batch("العفاسي", 12, 114, "fa-IR", NumberStyle.EXTENDED_ARABIC_INDIC))
        assertEquals("Alafasy · 12 daripada 114\u00A0surah", DownloadCopy.batch("Alafasy", 12, 114, "ms-MY", NumberStyle.WESTERN))
        assertEquals("अल-अफ़ासी · 114\u00A0सूरतों में से 12", DownloadCopy.batch("अल-अफ़ासी", 12, 114, "hi-IN", NumberStyle.WESTERN))
    }

    @Test
    fun theChannelIsNamedInTheInterfaceLanguage() {
        assertEquals("Downloads", DownloadCopy.channelName("en"))
        assertEquals("التنزيلات", DownloadCopy.channelName("ar-LY"))
        assertEquals("Téléchargements", DownloadCopy.channelName("fr-FR"))
        assertEquals("İndirmeler", DownloadCopy.channelName("tr"))
        assertEquals("Unduhan", DownloadCopy.channelName("in-ID"))
        assertEquals("دانلودها", DownloadCopy.channelName("fa-AF"))
        assertEquals("Muat turun", DownloadCopy.channelName("ms-MY"))
        assertEquals("डाउनलोड", DownloadCopy.channelName("hi-IN"))
        assertEquals("Downloads", DownloadCopy.channelName("de"), "an unknown language falls back to English")
    }

    @Test
    fun megabytesRoundToOneDecimalInTheGivenStyle() {
        assertEquals("0.0", DownloadCopy.megabytes(0L, NumberStyle.WESTERN))
        assertEquals("1.0", DownloadCopy.megabytes(1024L * 1024L, NumberStyle.WESTERN))
        assertEquals("0.5", DownloadCopy.megabytes(512L * 1024L, NumberStyle.WESTERN))
        assertEquals("58,2", DownloadCopy.megabytes(whole, NumberStyle.WESTERN_COMMA))
        assertEquals("৫৮.২", DownloadCopy.megabytes(whole, NumberStyle.BENGALI))
        assertEquals("۵۸٫۲", DownloadCopy.megabytes(whole, NumberStyle.EXTENDED_ARABIC_INDIC))
    }

    @Test
    fun gigabytesRoundToOneDecimal() {
        assertEquals("1.0", DownloadCopy.gigabytes(GIGABYTE, NumberStyle.WESTERN))
        assertEquals("0.9", DownloadCopy.gigabytes(902L * MEGABYTE, NumberStyle.WESTERN))
        assertEquals("١٫٦", DownloadCopy.gigabytes(1625L * MEGABYTE, NumberStyle.ARABIC_INDIC))
    }

    @Test
    fun theUnitSwitchesAtAThousandRoundedMegabytes() {
        assertEquals(false, DownloadCopy.useGigabytes(999L * MEGABYTE))
        assertEquals(true, DownloadCopy.useGigabytes(1000L * MEGABYTE))
    }

    @Test
    fun theNumberStyleFollowsThePlatformDigitsFirstAndTheLanguageSecond() {
        assertEquals(NumberStyle.ARABIC_INDIC, NumberStyle.of("ar-EG", "٠"))
        assertEquals(NumberStyle.WESTERN, NumberStyle.of("ar-LY", "0"))
        assertEquals(NumberStyle.BENGALI, NumberStyle.of("bn-BD", "০"))
        assertEquals(NumberStyle.EXTENDED_ARABIC_INDIC, NumberStyle.of("fa-IR", "۰"))
        assertEquals(NumberStyle.EXTENDED_ARABIC_INDIC, NumberStyle.of("ur-IN", "۰"))
        // A Persian phone set to Western digits writes them as English does.
        assertEquals(NumberStyle.WESTERN, NumberStyle.of("fa-IR", "0"))
        // Malay is not Indonesian: CLDR writes ms 1,234.5, so its decimal is a point.
        assertEquals(NumberStyle.WESTERN, NumberStyle.of("ms-MY", "0"))
        assertEquals(NumberStyle.WESTERN, NumberStyle.of("hi-IN", "0"))
        assertEquals(NumberStyle.WESTERN_COMMA, NumberStyle.of("fr-FR", "0"))
        assertEquals(NumberStyle.WESTERN_COMMA, NumberStyle.of("tr-TR", "0"))
        assertEquals(NumberStyle.WESTERN_COMMA, NumberStyle.of("id-ID", "0"))
        assertEquals(NumberStyle.WESTERN, NumberStyle.of("ur-PK", "0"))
        assertEquals(NumberStyle.WESTERN, NumberStyle.of("en-GB", "0"))
        assertTrue(NumberStyle.entries.all { it.apply("9.3").length == 3 })
    }

    @Test
    fun theDistancesThousandsMarkIsNeverTheDecimalMarkTheSameReaderSeesInASize() {
        // DigitGrouping's mark is the partner of this decimal: "2,916 km" beside "58.2 MB" for an
        // English or Libyan reader, "2.916 km" beside "58,2 MB" for a Turkish one, never one mark
        // meaning both. The pairs are every interface language with the digits its platform draws.
        val readers = listOf(
            "en-GB" to "0", "ar-LY" to "0", "ar-MA" to "0", "ar-EG" to "٠", "ar-SA" to "٠",
            "fr-FR" to "0", "tr-TR" to "0", "id-ID" to "0", "in-ID" to "0", "ur-PK" to "0",
            "ur-IN" to "۰", "bn-BD" to "০", "bn-BD" to "0", "de-DE" to "0",
            "fa-IR" to "۰", "fa-AF" to "۰", "fa-IR" to "0", "ms-MY" to "0", "hi-IN" to "0",
        )
        for ((tag, zero) in readers) {
            val decimal = NumberStyle.of(tag, zero).apply(".")
            val thousands = DigitGrouping.separator(tag, zero).toString()
            assertTrue(decimal != thousands, "$tag writes both its decimal and its thousands as $decimal")
        }
    }

    private companion object {
        const val MEGABYTE = 1024L * 1024L
        const val GIGABYTE = 1024L * 1024L * 1024L
    }
}

package world.taqwa.app.i18n

import world.taqwa.app.watchfeed.DigitSetFormat
import world.taqwa.app.watchfeed.DigitSets
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val ARABIC_INDIC = "٠١٢٣٤٥٦٧٨٩"

private class FakePlatformFormat(private val tag: String, private val useArabicIndic: Boolean) : PlatformFormat {
    override fun languageTag() = tag
    override fun localizedDigits(number: Int): String =
        if (useArabicIndic) number.toString().map { ARABIC_INDIC[it - '0'] }.joinToString("") else number.toString()
    override fun clockTime(hour: Int, minute: Int): String = "${localizedDigits(hour)}:${localizedDigits(minute)}"
}

class CountdownFormatterTest {

    @Test
    fun egyptianArabicUsesArabicIndicDigitsWhenTabularIsVerified() {
        val format = FakePlatformFormat("ar-EG", useArabicIndic = true)
        assertEquals("١:٠٥:٠٠", CountdownFormatter.countdown(65.minutes, format, tabularDigitsVerified = true))
    }

    @Test
    fun egyptianArabicFallsBackToWesternDigitsWhenTabularIsNotVerified() {
        val format = FakePlatformFormat("ar-EG", useArabicIndic = true)
        assertEquals("1:05:00", CountdownFormatter.countdown(65.minutes, format, tabularDigitsVerified = false))
    }

    @Test
    fun libyanArabicNeverFallsBackBecauseItAlreadyDefaultsToWestern() {
        val format = FakePlatformFormat("ar-LY", useArabicIndic = false)
        assertEquals("1:05:00", CountdownFormatter.countdown(65.minutes, format, tabularDigitsVerified = false))
    }

    @Test
    fun englishIsUnaffectedByTheFallbackFlagEitherWay() {
        val format = FakePlatformFormat("en", useArabicIndic = false)
        assertEquals("1:05:00", CountdownFormatter.countdown(65.minutes, format, tabularDigitsVerified = false))
        assertEquals("1:05:00", CountdownFormatter.countdown(65.minutes, format, tabularDigitsVerified = true))
    }

    @Test
    fun minutesAreAlwaysTwoDigitsEvenWhenSingleDigit() {
        val format = FakePlatformFormat("en", useArabicIndic = false)
        assertEquals("0:05:00", CountdownFormatter.countdown(5.minutes, format, tabularDigitsVerified = true))
    }

    @Test
    fun secondsAreShownSoAShortCountdownCannotBeReadAsSeconds() {
        val format = FakePlatformFormat("en", useArabicIndic = false)
        assertEquals("0:20:15", CountdownFormatter.countdown(20.minutes + 15.seconds, format, tabularDigitsVerified = true))
        assertEquals("3:00:59", CountdownFormatter.countdown(3.hours + 59.seconds, format, tabularDigitsVerified = true))
        assertEquals("10:00:00", CountdownFormatter.countdown(10.hours, format, tabularDigitsVerified = true))
    }

    @Test
    fun secondsTruncateRatherThanRoundAndNeverGoNegative() {
        val format = FakePlatformFormat("en", useArabicIndic = false)
        assertEquals("0:00:59", CountdownFormatter.countdown(59_900.milliseconds, format, tabularDigitsVerified = true))
        assertEquals("0:00:00", CountdownFormatter.countdown((-5).seconds, format, tabularDigitsVerified = true))
    }

    @Test
    fun defaultsToArabicIndicDigitsIsTheSpecsTwoLocalesBengaliAndPersian() {
        assertEquals(true, CountdownFormatter.defaultsToArabicIndicDigits("ar-EG"))
        assertEquals(true, CountdownFormatter.defaultsToArabicIndicDigits("ar-SA"))
        // Bengali defaults to its own digits in every region, and the tabular question is the same.
        assertEquals(true, CountdownFormatter.defaultsToArabicIndicDigits("bn-BD"))
        assertEquals(true, CountdownFormatter.defaultsToArabicIndicDigits("bn"))
        // So does Persian, in Iran and Afghanistan alike (the three-languages design).
        assertEquals(true, CountdownFormatter.defaultsToArabicIndicDigits("fa-IR"))
        assertEquals(true, CountdownFormatter.defaultsToArabicIndicDigits("fa-AF"))
        listOf("ar-LY", "ar-MA", "ar-TN", "ar-DZ", "ar", "en", "ur-PK", "tr", "id", "fr", "ms-MY", "hi-IN").forEach {
            assertEquals(false, CountdownFormatter.defaultsToArabicIndicDigits(it), it)
        }
    }

    // The ring asks the format which digits it writes, not only the tag: Arabic in Iraq, Jordan or
    // Kuwait, and Urdu in India, write their own digits at their defaults, and a phone set to its
    // own numbering (-u-nu-) writes them in any region. Until those glyphs are verified tabular,
    // each would shift the ring every second, so each counts down in Western digits.

    @Test
    fun everyFormatWritingItsOwnDigitsCountsDownInWesternOnes() {
        val formats = listOf(
            DigitSetFormat(DigitSets.ARABIC_INDIC, "ar-IQ"),
            DigitSetFormat(DigitSets.ARABIC_INDIC, "ar-JO"),
            DigitSetFormat(DigitSets.ARABIC_INDIC, "ar-KW"),
            DigitSetFormat(DigitSets.ARABIC_INDIC, "ar-LY-u-nu-arab"),
            DigitSetFormat(DigitSets.EXTENDED_ARABIC_INDIC, "ur-IN"),
            DigitSetFormat(DigitSets.EXTENDED_ARABIC_INDIC, "ur-PK-u-nu-arabext"),
            DigitSetFormat(DigitSets.DEVANAGARI, "hi-IN-u-nu-deva"),
        )
        for (format in formats) {
            assertEquals("1:05:00", CountdownFormatter.countdown(65.minutes, format, tabularDigitsVerified = false), format.languageTag())
        }
    }

    @Test
    fun aFormatWritingWesternDigitsIsUnchanged() {
        val emirati = DigitSetFormat(DigitSets.WESTERN, "ar-AE")
        assertEquals("1:05:00", CountdownFormatter.countdown(65.minutes, emirati, tabularDigitsVerified = false))
        assertEquals("1:05:00", CountdownFormatter.countdown(65.minutes, emirati, tabularDigitsVerified = true))
    }

    @Test
    fun verifiedTabularDigitsKeepTheFormatsOwnDigits() {
        val d = DigitSets.ARABIC_INDIC
        val iraqi = DigitSetFormat(d, "ar-IQ")
        assertEquals("${d[1]}:${d[0]}${d[5]}:${d[0]}${d[0]}", CountdownFormatter.countdown(65.minutes, iraqi, tabularDigitsVerified = true))
    }

    @Test
    fun westernFallbackFollowsTheZeroTheFormatWrites() {
        val arabicIndicZero = DigitSets.ARABIC_INDIC[0]
        assertEquals(true, CountdownDigits.westernFallback("ar-IQ", arabicIndicZero, tabularDigitsVerified = false))
        assertEquals(true, CountdownDigits.westernFallback("ur-IN", DigitSets.EXTENDED_ARABIC_INDIC[0], tabularDigitsVerified = false))
        assertEquals(false, CountdownDigits.westernFallback("ar-AE", "0", tabularDigitsVerified = false))
        assertEquals(false, CountdownDigits.westernFallback("en", "0", tabularDigitsVerified = false))
        // The tag rule stays in the union, so the one-argument form and this one never disagree.
        assertEquals(true, CountdownDigits.westernFallback("ar-EG", "0", tabularDigitsVerified = false))
        // Verified tabular glyphs keep every format's own digits.
        assertEquals(false, CountdownDigits.westernFallback("ar-IQ", arabicIndicZero, tabularDigitsVerified = true))
        assertEquals(false, CountdownDigits.westernFallback("ar-EG", arabicIndicZero, tabularDigitsVerified = true))
        // Unverified by default.
        assertEquals(true, CountdownDigits.westernFallback("ar-IQ", arabicIndicZero))
    }
}

package world.taqwa.app.i18n

import world.taqwa.app.feature.qibla.localizedGroupedKm
import world.taqwa.app.feature.settings.formatAngle
import world.taqwa.app.recitation.DownloadCopy
import world.taqwa.app.recitation.NumberStyle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/**
 * The marks inside the app's real numbers come from [NumberMarks] (ruling E17): a method's angle in
 * About these times, the Qibla distance and the recitation sizes. Beside Eastern Arabic digits the
 * Arabic marks, beside Western digits exactly the text every language drew before.
 */
class NumberMarksLinesTest {

    private class Format(private val tag: String, private val zero: Int = '0'.code) : PlatformFormat {
        override fun languageTag() = tag
        override fun localizedDigits(number: Int): String =
            number.toString().map { Char(zero + (it - '0')) }.joinToString("")
        override fun clockTime(hour: Int, minute: Int) = "${localizedDigits(hour)}:${localizedDigits(minute)}"
    }

    private val arabicIndic = 0x0660
    private val extended = 0x06F0
    private val bengali = 0x09E6
    private val decimal = Char(0x066B)
    private val thousands = Char(0x066C)
    private val minus = Char(0x2212)

    /** [text]'s ASCII digits in the set whose zero is [zero]. */
    private fun digits(text: String, zero: Int): String =
        text.map { if (it in '0'..'9') Char(zero + (it - '0')) else it }.joinToString("")

    @Test
    fun `an angle takes the Arabic decimal mark beside Eastern digits`() {
        assertEquals(digits("18", extended) + decimal + digits("5", extended), formatAngle(18.5, Format("fa-IR", extended)))
        assertEquals(digits("19", arabicIndic) + decimal + digits("5", arabicIndic), formatAngle(19.5, Format("ar-EG", arabicIndic)))
        assertEquals(digits("18", arabicIndic) + decimal + digits("3", arabicIndic), formatAngle(18.3, Format("ar-SA", arabicIndic)))
        assertEquals(digits("15", extended) + decimal + digits("6", extended), formatAngle(15.586, Format("ur-IN", extended)))
        assertEquals(minus + digits("0", extended) + decimal + digits("8", extended), formatAngle(-0.8333, Format("fa", extended)))
        // A whole degree has no mark to change.
        assertEquals(digits("18", extended), formatAngle(18.0, Format("fa-IR", extended)))
    }

    @Test
    fun `an angle beside Western digits is the text it always was in every language`() {
        for (tag in listOf("en", "en-GB", "fa-IR", "ar", "ar-LY", "ar-SA", "ur-PK", "ur-IN", "hi-IN", "ms-MY", "fr-FR", "tr-TR", "id-ID")) {
            assertEquals("18.5", formatAngle(18.5, Format(tag)), tag)
            assertEquals("19.5", formatAngle(19.5, Format(tag)), tag)
            assertEquals("18", formatAngle(18.0, Format(tag)), tag)
            assertEquals("${minus}0.8", formatAngle(-0.8333, Format(tag)), tag)
        }
        // Bengali digits keep the point, as Bangladesh writes it.
        assertEquals(digits("18", bengali) + "." + digits("5", bengali), formatAngle(18.5, Format("bn-BD", bengali)))
    }

    @Test
    fun `the Qibla distance takes the Arabic thousands mark beside Eastern digits and the old mark beside Western ones`() {
        assertEquals(digits("6", extended) + thousands + digits("558", extended), localizedGroupedKm(6558.4, Format("fa-IR", extended)))
        assertEquals(digits("6", extended) + thousands + digits("558", extended), localizedGroupedKm(6558.4, Format("ur-IN", extended)))
        assertEquals(digits("4", arabicIndic) + thousands + digits("496", arabicIndic), localizedGroupedKm(4496.0, Format("ar-EG", arabicIndic)))
        assertEquals("6,558", localizedGroupedKm(6558.4, Format("fa-IR")))
        assertEquals("4,496", localizedGroupedKm(4496.0, Format("ar")))
        assertEquals("4,793", localizedGroupedKm(4793.0, Format("ur-PK")))
        assertEquals("6,558", localizedGroupedKm(6558.4, Format("en")))
        assertEquals("6,558", localizedGroupedKm(6558.4, Format("hi-IN")))
        assertEquals(digits("6", bengali) + "," + digits("558", bengali), localizedGroupedKm(6558.4, Format("bn-BD", bengali)))
    }

    @Test
    fun `the recitation sizes take the same decimal mark as the helper`() {
        val cases = listOf(
            "fa-IR" to extended, "fa-IR" to '0'.code, "ar-EG" to arabicIndic, "ar" to '0'.code, "ar-SA" to arabicIndic,
            "ur-IN" to extended, "ur-PK" to '0'.code, "en" to '0'.code, "bn-BD" to bengali, "hi-IN" to '0'.code,
            "fr-FR" to '0'.code, "tr-TR" to '0'.code, "id-ID" to '0'.code, "ms-MY" to '0'.code,
        )
        for ((tag, zero) in cases) {
            val zeroText = Char(zero).toString()
            val style = NumberStyle.of(tag, zeroText)
            val size = DownloadCopy.megabytes(61_027_123L, style)
            assertEquals(NumberMarks.decimal(tag, zeroText), size[size.length - 2], "$tag: $size")
        }
        // Beside Eastern digits no Latin mark at all.
        val persian = DownloadCopy.megabytes(61_027_123L, NumberStyle.of("fa-IR", Char(extended).toString()))
        assertFalse('.' in persian || ',' in persian, persian)
    }
}

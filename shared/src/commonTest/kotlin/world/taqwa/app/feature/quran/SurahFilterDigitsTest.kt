package world.taqwa.app.feature.quran

import world.taqwa.app.quran.ReadingMode
import world.taqwa.app.quran.Revelation
import world.taqwa.app.quran.Surah
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The surah filter reads a number in whatever digits the keyboard types (B28). Built on a [Ready]
 * directly, so it needs no view model and stays clear of [QuranRootViewModelTest]. The native
 * digits are made from each script's zero by code, never typed, so no tool or editor can fold them.
 */
class SurahFilterDigitsTest {

    private val surahs = listOf(
        Surah(1, "name1", "Al-Fatihah", "The Opening", Revelation.MAKKI, 7, 1, 1, aliases = listOf("Fatiha")),
        Surah(2, "name2", "Al-Baqarah", "The Cow", Revelation.MADANI, 286, 2, 1, aliases = listOf("Baqara")),
        Surah(18, arabicKahf(), "Al-Kahf", "The Cave", Revelation.MAKKI, 110, 293, 15),
        Surah(114, "name114", "An-Nas", "Mankind", Revelation.MAKKI, 6, 604, 30),
    )

    private fun ready(filter: String) = QuranRootUiState.Ready(
        surahs = surahs,
        juzs = emptyList(),
        continueCard = null,
        filter = filter,
        tab = RootTab.SURAH,
        mode = ReadingMode.TRANSLATION,
        translationId = "en.sahih",
    )

    private fun found(filter: String) = ready(filter).filteredSurahs.map { it.number }

    /** [ascii]'s digits written with the digits whose zero is [zero]. */
    private fun native(zero: Int, ascii: String) =
        ascii.map { if (it in '0'..'9') Char(zero + (it - '0')) else it }.joinToString("")

    private fun arabicKahf() = charArrayOf(Char(0x0627), Char(0x0644), Char(0x0643), Char(0x0647), Char(0x0641)).concatToString()

    private val arabicIndic = 0x0660
    private val persian = 0x06F0
    private val bengali = 0x09E6
    private val devanagari = 0x0966

    @Test
    fun filteringByAnArabicIndicNumberMatches() {
        assertEquals(listOf(114), found(native(arabicIndic, "114")))
    }

    @Test
    fun filteringByAPersianNumberMatches() {
        assertEquals(listOf(18), found(native(persian, "18")))
    }

    @Test
    fun filteringByABengaliNumberMatches() {
        assertEquals(listOf(18), found(native(bengali, "18")))
    }

    @Test
    fun filteringByADevanagariNumberMatches() {
        assertEquals(listOf(18), found(native(devanagari, "18")))
    }

    @Test
    fun aMixedQueryOfAsciiAndNativeDigitsFolds() {
        assertEquals(listOf(18), found("1" + native(arabicIndic, "8")))
    }

    @Test
    fun anAsciiNumberStillMatches() {
        assertEquals(listOf(114), found("114"))
    }

    @Test
    fun nativeDigitsDoNotChangeNameMatches() {
        assertEquals(listOf(18), found("kahf"))
        assertEquals(listOf(18), found(arabicKahf()))
    }

    @Test
    fun theHelperFoldsEveryScriptAndLeavesTheRest() {
        assertEquals("123 a", (native(arabicIndic, "123") + " a").asciiDigits())
        assertEquals("1", native(persian, "1").asciiDigits())
        assertEquals("1", native(bengali, "1").asciiDigits())
        assertEquals("9", native(devanagari, "9").asciiDigits())
        assertEquals("Al-Kahf 18", "Al-Kahf 18".asciiDigits())
    }
}

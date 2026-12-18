package world.taqwa.app.quran

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * [SearchQuery.reference]: a surah and an ayah typed into the Quran search as "2:255", in any
 * script's digits. The native digits are made from each script's zero by code, never typed, so no
 * tool or editor can fold them.
 */
class SearchQueryReferenceTest {

    /** [ascii]'s digits written with the digits whose zero is [zero]. */
    private fun native(zero: Int, ascii: String) =
        ascii.map { if (it in '0'..'9') Char(zero + (it - '0')) else it }.joinToString("")

    private val arabicIndic = 0x0660
    private val persian = 0x06F0
    private val bengali = 0x09E6

    @Test
    fun aSurahAndAnAyahJoinedByAColonAreAReference() {
        assertEquals(2 to 255, SearchQuery.reference("2:255"))
        assertEquals(1 to 1, SearchQuery.reference("1:1"))
        assertEquals(114 to 6, SearchQuery.reference("114:6"))
    }

    @Test
    fun spacesAroundTheNumbersAreAllowed() {
        assertEquals(2 to 255, SearchQuery.reference(" 2 : 255 "))
        assertEquals(2 to 255, SearchQuery.reference("2 :255"))
    }

    @Test
    fun aReferenceInArabicIndicOrPersianDigitsIsRead() {
        assertEquals(2 to 255, SearchQuery.reference(native(arabicIndic, "2:255")))
        assertEquals(2 to 255, SearchQuery.reference(native(persian, "2:255")))
        assertEquals(18 to 10, SearchQuery.reference(native(bengali, "18:10")))
    }

    // A surah number alone stays the surah filter's, and no surah 0 or 115, no ayah 0, nothing
    // missing either side of the colon and nothing beside the numbers makes a reference.
    @Test
    fun whatIsNotASurahAndAnAyahIsNoReference() {
        for (query in listOf("18", "0:1", "115:1", "2:", ":255", "2:0", "2:255:1", "a2:255", "2:25x", "2 255", "2:99999999999", ":", "")) {
            assertNull(SearchQuery.reference(query), query)
        }
    }
}

package world.taqwa.app.recitation

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The order a whole-Quran request asks for its surahs in (Q5, 18 Dec 2026). Asked for from a
 * surah's download sheet, that surah goes first, so the play the sheet promises waits for one surah
 * rather than for every surah before it; asked for from Settings, there is no such surah and the
 * batch keeps surah order. Both platforms build their list with [wholeQuranOrder], and both start
 * the list in its order: Android enqueues one work per surah in it, iOS admits and resumes in it.
 */
class WholeQuranOrderTest {

    private val all = listOf(1, 2, 36, 112)

    @Test
    fun aWholeQuranAskedFromASheetPutsThatSurahFirst() {
        assertEquals(listOf(36, 1, 2, 112), wholeQuranOrder(all, emptySet(), 36))
    }

    @Test
    fun surahsTheReaderOwnsAreLeftOutBehindTheSheetSurah() {
        assertEquals(listOf(36, 2, 112), wholeQuranOrder(all, setOf(1), 36))
    }

    /** Characterisation: from Settings no surah goes first, and the catalogue's order does not matter. */
    @Test
    fun aWholeQuranWithNoSheetKeepsSurahOrder() {
        assertEquals(listOf(1, 2, 36, 112), wholeQuranOrder(listOf(112, 36, 2, 1), emptySet(), null))
    }

    /** Characterisation: the sheet's surah is already on the phone, so it is not asked for at all. */
    @Test
    fun aSheetSurahTheReaderOwnsChangesNothing() {
        assertEquals(listOf(1, 2, 112), wholeQuranOrder(all, setOf(36), 36))
    }

    /** Characterisation: a surah this voice does not have is never added to its batch. */
    @Test
    fun aSheetSurahThisVoiceDoesNotHaveChangesNothing() {
        assertEquals(listOf(1, 2, 36, 112), wholeQuranOrder(all, emptySet(), 50))
    }
}

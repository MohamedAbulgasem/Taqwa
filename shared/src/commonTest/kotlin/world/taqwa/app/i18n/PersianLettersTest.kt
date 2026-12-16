package world.taqwa.app.i18n

import world.taqwa.app.recitation.Reciter
import kotlin.test.Test
import kotlin.test.assertEquals

class PersianLettersTest {
    private fun letters(vararg codes: Int): String = codes.joinToString("") { Char(it).toString() }

    // Mishary Rashid Alafasy as the manifest publishes it, and as Persian writes it.
    private val misharyArabic = letters(
        0x0645, 0x0634, 0x0627, 0x0631, 0x064A, 0x0020, 0x0631, 0x0627, 0x0634, 0x062F, 0x0020,
        0x0627, 0x0644, 0x0639, 0x0641, 0x0627, 0x0633, 0x064A,
    )
    private val misharyPersian = letters(
        0x0645, 0x0634, 0x0627, 0x0631, 0x06CC, 0x0020, 0x0631, 0x0627, 0x0634, 0x062F, 0x0020,
        0x0627, 0x0644, 0x0639, 0x0641, 0x0627, 0x0633, 0x06CC,
    )

    // Abu Bakr ash-Shatri: the kaf and the hamza on the alef.
    private val abuBakrArabic = letters(
        0x0623, 0x0628, 0x0648, 0x0020, 0x0628, 0x0643, 0x0631, 0x0020,
        0x0627, 0x0644, 0x0634, 0x0627, 0x0637, 0x0631, 0x064A,
    )
    private val abuBakrPersian = letters(
        0x0623, 0x0628, 0x0648, 0x0020, 0x0628, 0x06A9, 0x0631, 0x0020,
        0x0627, 0x0644, 0x0634, 0x0627, 0x0637, 0x0631, 0x06CC,
    )

    private fun reciter(nameAr: String) = Reciter(
        id = "ar.test", nameEn = "Mishary Rashid Alafasy", nameAr = nameAr, style = "murattal", kbps = 64,
        gapMs = 0, hue = "amber", release = "audio-ar.test-v1", totalBytes = 0L,
    )

    @Test
    fun `the Arabic yeh and kaf become the Persian ones and nothing else changes`() {
        assertEquals(misharyPersian, persianLetters(misharyArabic))
        assertEquals(abuBakrPersian, persianLetters(abuBakrArabic))
        // The alef maqsura is the Persian yeh too.
        assertEquals(letters(0x0645, 0x0635, 0x0637, 0x0641, 0x06CC), persianLetters(letters(0x0645, 0x0635, 0x0637, 0x0641, 0x0649)))
        // A name with neither letter, and Latin text, come back as they were.
        val abdulBasit = letters(0x0639, 0x0628, 0x062F, 0x0020, 0x0627, 0x0644, 0x0628, 0x0627, 0x0633, 0x0637)
        assertEquals(abdulBasit, persianLetters(abdulBasit))
        assertEquals("Alafasy", persianLetters("Alafasy"))
    }

    @Test
    fun `a reciter is named in Persian letters under Persian alone`() {
        val alafasy = reciter(misharyArabic)
        assertEquals(misharyPersian, alafasy.displayName(UiLanguage.PERSIAN))
        assertEquals(misharyArabic, alafasy.displayName(UiLanguage.ARABIC))
        assertEquals(misharyArabic, alafasy.displayName(UiLanguage.URDU))
        for (language in UiLanguage.entries.filterNot { it.arabicScript }) {
            assertEquals("Mishary Rashid Alafasy", alafasy.displayName(language), language.code)
        }
        assertEquals(misharyPersian, alafasy.arabicScriptName(UiLanguage.PERSIAN))
        assertEquals(misharyArabic, alafasy.arabicScriptName(UiLanguage.ARABIC))
        // The disc keeps the manifest's letter.
        assertEquals(letters(0x0645), alafasy.monogram)
    }
}

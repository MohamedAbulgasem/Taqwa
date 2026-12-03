package world.taqwa.app.feature.quran

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * What a search hit's reference says to a screen reader (accessibility round 2, spec §5): the surah's
 * name as drawn, then the ayah in words, where the row draws "Al-Baqarah · 2:255" and a phone voice
 * read the dot as a word and the reference as a clock time.
 */
class SearchHitSpeechTest {

    @Test
    fun `a hit says its surah and then its ayah`() {
        assertEquals("Al-Baqarah, Ayah 255", hitSpokenReference("Al-Baqarah", "Ayah 255", rtl = false))
    }

    @Test
    fun `under an Arabic or Urdu interface the two are joined by the Arabic comma`() {
        assertEquals("البقرة، الآية ٢٥٥", hitSpokenReference("البقرة", "الآية ٢٥٥", rtl = true))
    }

    @Test
    fun `a hit whose surah is not known says its ayah alone`() {
        assertEquals("Ayah 255", hitSpokenReference(null, "Ayah 255", rtl = false))
    }
}

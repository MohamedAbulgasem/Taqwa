package world.taqwa.app.quran

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class QuranTextTest {

    @Test
    fun roundelIsArabicIndicDigitsAfterANonBreakingSpace() {
        assertEquals("نص ٢٥٥", QuranText.withMarker("نص", 255))
        assertEquals("نص ٧", QuranText.withMarker("نص", 7))
    }

    @Test
    fun roundelNeverUsesTheOrnamentOrWordJoiner() {
        val s = QuranText.withMarker("نص", 12)
        assertFalse('۝' in s)
        assertFalse('⁠' in s)
    }

    @Test
    fun searchNormaliserDropsHarakatAndFoldsAlef() {
        assertEquals("الحمد لله", QuranText.normaliseForSearch("ٱلْحَمْدُ لِلَّهِ"))
        assertEquals("ايمان", QuranText.normaliseForSearch("إيمَان"))
    }

    @Test
    fun aPersianOrUrduKeyboardsYehAndKehehFindTheArabicText() {
        // \u06CC and \u06A9, which the Quran's text never holds, fold to its ي and ك.
        assertEquals("رحيم", QuranText.normaliseForSearch("رح\u06CCم"))
        assertEquals("الكتاب", QuranText.normaliseForSearch("ال\u06A9تاب"))
        assertEquals(QuranText.normaliseForSearch("ٱلْكِتَابُ"), QuranText.normaliseForSearch("ال\u06A9تاب"))
    }

    @Test
    fun aSurahsNameIsFoundWithItsTaaMarbutaWrittenAsAHeh() {
        // A Persian reader writes البقرة as "بقره", an Urdu one as "بقر\u06C1".
        val baqarah = QuranText.normaliseSurahName("البقرة")
        assertTrue(baqarah.contains(QuranText.normaliseSurahName("بقره")))
        assertTrue(baqarah.contains(QuranText.normaliseSurahName("بقر\u06C1")))
        assertTrue(QuranText.normaliseSurahName("الفاتحة").contains(QuranText.normaliseSurahName("فاتح\u06C0")))
        // The ayah search keeps the taa and the heh apart: they are two letters there.
        assertFalse(QuranText.normaliseForSearch("بقرة") == QuranText.normaliseForSearch("بقره"))
    }

    @Test
    fun splitMarkerReversesWithMarkerExactly() {
        val marked = QuranText.withMarker("نص", 255)
        val (base, marker) = QuranText.splitMarker(marked)
        assertEquals("نص" + QuranText.MARKER_SEPARATOR, base)
        assertEquals("٢٥٥", marker)
        assertEquals(marked, base + marker)
    }

    // An Urdu keyboard's heh goal (U+06C1), its form with a hamza (U+06C2) and its round taa
    // (U+06C3), which the Quran's text never holds, fold to the Arabic heh and taa marbuta: Allah
    // typed with the heh goal is searched as Allah written with the Arabic heh, and zakat likewise.
    @Test
    fun anUrduKeyboardsHehAndTaaFindTheArabicText() {
        val allah = QuranText.normaliseForSearch("\u0627\u0644\u0644\u0647")
        assertEquals(allah, QuranText.normaliseForSearch("\u0627\u0644\u0644\u06C1"))
        assertEquals(allah, QuranText.normaliseForSearch("\u0627\u0644\u0644\u06C2"))
        assertEquals(
            QuranText.normaliseForSearch("\u0627\u0644\u0632\u0643\u0648\u0629"),
            QuranText.normaliseForSearch("\u0627\u0644\u0632\u0643\u0648\u06C3"),
        )
    }
}

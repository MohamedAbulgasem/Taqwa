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
}

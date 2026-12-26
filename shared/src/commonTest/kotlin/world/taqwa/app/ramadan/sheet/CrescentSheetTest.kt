package world.taqwa.app.ramadan.sheet

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** What the app's sheet and the site both rely on: the two paths as they were drawn, and the numbers that belong together. */
class CrescentSheetTest {
    private fun letters(path: String) = path.filter { it.isLetter() }
    private fun numbers(path: String) = Regex("-?\\d+(\\.\\d+)?").findAll(path).map { it.value.toFloat() }.toList()

    @Test fun thirtyDiscsStandInOneMoon() {
        assertEquals("MCZ", letters(CrescentSheet.MOON))
        assertEquals("MCZ".repeat(30), letters(CrescentSheet.THIRTY))
        numbers(CrescentSheet.THIRTY).chunked(26).also { assertEquals(30, it.size) }.forEach { assertEquals(26, it.size) }
    }
    @Test fun everyDiscStandsInsideTheMoonsBox() = numbers(CrescentSheet.THIRTY).chunked(2).forEach { (x, y) ->
        assertTrue(x >= CrescentSheet.MOON_LEFT && x <= CrescentSheet.MOON_RIGHT, "$x")
        assertTrue(y >= CrescentSheet.MOON_TOP && y <= CrescentSheet.MOON_FOOT, "$y")
    }
    @Test fun theMoonStandsOverTheHeadsOnBothPapers() {
        assertEquals((CrescentSheet.MOON_TOP + CrescentSheet.MOON_FOOT) / 2, CrescentSheet.MOON_MIDDLE, 0.01f)
        assertTrue(CrescentSheet.MOON_FOOT + 5f < CrescentSheet.HEADS_TOP_LETTER)
        assertTrue(CrescentSheet.HEADS_TOP_LETTER <= CrescentSheet.HEADS_TOP_A4)
    }
    @Test fun theMarksCrescentStandsUnderItsArch() {
        val xs = numbers(CrescentSheet.MARK_CRESCENT).chunked(2)
        xs.forEach { (x, y) -> assertTrue(x > 380f && x < 644f && y > 268f && y < 520f, "$x $y") }
    }
    @Test fun everyLanguageHasItsLines() {
        assertEquals(CrescentSheet.Lines(-13f, 28f, 19.5f), CrescentSheet.lines("en"))
        assertEquals(CrescentSheet.lines("ar"), CrescentSheet.lines("fa"))
        listOf("en", "ar", "fr", "tr", "id", "ms", "ur", "fa", "bn", "hi").forEach { tag ->
            val l = CrescentSheet.lines(tag)
            assertTrue(CrescentSheet.MOON_MIDDLE + l.title + l.place + l.range < CrescentSheet.HEADS_TOP_LETTER, tag)
        }
    }
}

package world.taqwa.app.wear.tasbeeh

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import world.taqwa.app.wear.app.WatchUnits
import world.taqwa.app.wear.app.farEdge
import world.taqwa.app.wear.qibla.HostInk
import world.taqwa.app.wear.qibla.QiblaSweep

/**
 * The Tasbeeh page's first-run hint ends in no ellipsis in the languages the host can measure.
 *
 * `LineText` sizes the box once, at the line's largest size (10), so its room is the round screen's
 * chord at that size's far edge; the text is shrunk to the floor (9) before it is cut. So a hint fits
 * when its width at the floor, in Manrope SemiBold kerned (the page's own face, as the host reads it),
 * is no wider than that chord. The hints in Arabic script, Bengali and Devanagari are drawn in the
 * system's fonts, which the host measures only for the Qibla page's own words: they are judged on
 * the Wear emulator (`reports/wp9-qibla-sweep-persian`).
 */
class TasbeehHintFitTest {

    private val latin = mapOf("en" to "ENGLISH", "fr" to "FRENCH", "tr" to "TURKISH", "id" to "INDONESIAN", "ms" to "MALAY")

    @Test
    fun everyLatinHintFitsTheChordAtTheFloorWithoutAnEllipsis() {
        val hint = TasbeehType.hint
        val room = WatchUnits.chordUnits(farEdge(TasbeehType.HINT_Y, centred = false, line = hint, size = hint.range(1f).endInclusive), round = true, inset = TasbeehType.HINT_INSET)
        assertEquals(100.4f, room, 0.1f)
        val host = QiblaSweep.host(HostInk.Variant.UI)
        val cut = latin.mapNotNull { (code, name) ->
            val words = QiblaSweep.watchWord(name, "bezelHint")
            val width = host.line(words, 600, rtl = false).advance * hint.floor
            if (width > room) "$code '$words' is ${"%.1f".format(width)} units at ${hint.floor}, the room is ${"%.1f".format(room)}" else null
        }
        assertEquals(emptyList(), cut)
    }

    @Test
    fun theEnglishHintStillFitsAtTen() {
        // The drawing's own size: every hint that fits at 10 is drawn at 10 (97.6 units against 100.4).
        val hint = TasbeehType.hint
        val room = WatchUnits.chordUnits(farEdge(TasbeehType.HINT_Y, centred = false, line = hint, size = 10f), round = true, inset = TasbeehType.HINT_INSET)
        val words = QiblaSweep.watchWord("ENGLISH", "bezelHint")
        assertEquals("Turn the bezel or tap", words)
        assertTrue(QiblaSweep.host(HostInk.Variant.UI).line(words, 600, rtl = false).advance * 10f <= room)
    }
}

package world.taqwa.app.feature.settings

import java.text.Bidi
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The custom adhan row's caption, "%1$s \u00B7 %2$s" (name, then length), drawn under a right-to-left
 * interface. The name keeps its extension ("mp3"), Latin letters that pull the digits after them
 * into one left-to-right run, so a bare name reads "mp3 \u00B7 3:45" with the Arabic letters last.
 * [customVoiceName] isolates it, and the line reads name at the right, length at the left, like the
 * bundled rows above it.
 */
class CustomAdhanCaptionBidiTest {

    private val arabicLetters = "\u0623\u0630\u0627\u0646"
    private val persianLetters = "\u0627\u0630\u0627\u0646"
    private val arabicName = "$arabicLetters.mp3"
    private val persianName = "$persianLetters.mp3"
    private val latinName = "adhan.mp3"

    /**
     * The line as it is drawn, left to right, character by character (so right-to-left letters come
     * out reversed: [onScreen] writes them that way), with the isolate marks, which draw nothing, dropped.
     */
    private fun visual(line: String, rtl: Boolean): String {
        val bidi = Bidi(line, if (rtl) Bidi.DIRECTION_RIGHT_TO_LEFT else Bidi.DIRECTION_LEFT_TO_RIGHT)
        val count = bidi.runCount
        val levels = ByteArray(count) { bidi.getRunLevel(it).toByte() }
        val order = Array<Any>(count) { it }
        Bidi.reorderVisually(levels, 0, order, 0, count)
        return order.joinToString("") { run ->
            val i = run as Int
            val text = line.substring(bidi.getRunStart(i), bidi.getRunLimit(i))
            if (bidi.getRunLevel(i) % 2 == 1) text.reversed() else text
        }.filterNot { it == '\u2068' || it == '\u2069' }
    }

    /** [word] as it is laid out on screen, left to right. */
    private fun onScreen(word: String) = word.reversed()

    private fun caption(name: String, length: String, rtl: Boolean) =
        "${customVoiceName(name, rtl)} \u00B7 $length"

    @Test
    fun aRecordingsNameComesBeforeItsLengthRightToLeft() {
        // Left to right on screen: the length at the left end, then the name whole.
        assertEquals(
            "3:45 \u00B7 mp3." + onScreen(arabicLetters),
            visual(caption(arabicName, "3:45", rtl = true), rtl = true),
        )
    }

    @Test
    fun aPersianRecordingsNameComesBeforeItsLengthRightToLeft() {
        assertEquals(
            "\u06F3:\u06F4\u06F5 \u00B7 mp3." + onScreen(persianLetters),
            visual(caption(persianName, "\u06F3:\u06F4\u06F5", rtl = true), rtl = true),
        )
    }

    @Test
    fun aLatinRecordingsNameComesBeforeItsLengthRightToLeft() {
        assertEquals("3:45 \u00B7 adhan.mp3", visual(caption(latinName, "3:45", rtl = true), rtl = true))
    }

    @Test
    fun aRecordingsNameIsLeftAsItIsLeftToRight() {
        for (name in listOf(arabicName, persianName, latinName)) {
            assertEquals(name, customVoiceName(name, rtl = false))
        }
    }

    @Test
    fun aNameIsIsolatedRightToLeft() {
        assertEquals("\u2068$arabicName\u2069", customVoiceName(arabicName, rtl = true))
    }
}

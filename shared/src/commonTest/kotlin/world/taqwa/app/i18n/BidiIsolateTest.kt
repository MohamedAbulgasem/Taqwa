package world.taqwa.app.i18n

import world.taqwa.app.widget.isIosPlatform
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

// First-strong isolate and pop-directional isolate, written as escapes: in source they are invisible.
private const val FSI = "\u2068"
private const val PDI = "\u2069"
private const val NBSP = "\u00A0"
private const val RLM = "\u200F"

/**
 * The one isolate every spliced clock time goes through. Its promise to the default setting is the
 * first test: a 24-hour time, in any of the digit sets the app writes, is returned untouched, so a
 * sentence built with it is byte for byte the sentence built without it.
 */
class BidiIsolateTest {

    @Test
    fun `a twenty four hour time comes back byte for byte`() {
        for (time in listOf("18:32", "3:07", "0:05", "١٨:٣٢", "٣:٠٧", "১৮:৩২", "۱۸:۳۲")) {
            assertEquals(time, isolatedClock(time))
        }
    }

    @Test
    fun `a time that carries a day period marker is isolated`() {
        // The marker after (English and Urdu, Latin), after in its own script (Arabic), and before (Turkish).
        for (time in listOf("6:32${NBSP}PM", "6:32${NBSP}pm", "٦:٣٢${NBSP}م", "ÖS${NBSP}6:32", "৬:৩২${NBSP}PM")) {
            assertEquals("$FSI$time$PDI", isolatedClock(time))
        }
    }

    @Test
    fun `isolated wraps any run in a first strong isolate and its pop`() {
        assertEquals("${FSI}Umm al-Qura$PDI", isolated("Umm al-Qura"))
        assertEquals("${FSI}أم القرى$PDI", isolated("أم القرى"))
    }

    @Test
    fun `unbroken keeps a date on one line and changes nothing else`() {
        // At twice the size the Prayer header broke "· 5" over "Disember 2026" (Malay) and «· 5» over
        // «दिसंबर 2026» (Hindi); a no-break space between each part keeps the date whole.
        assertEquals("5${NBSP}Disember${NBSP}2026", unbroken("5 Disember 2026"))
        assertEquals("5${NBSP}दिसंबर${NBSP}2026", unbroken("5 दिसंबर 2026"))
        assertEquals("December${NBSP}5,${NBSP}2026", unbroken("December 5, 2026"))
        assertEquals("۵${NBSP}دسامبر${NBSP}۲۰۲۶", unbroken("۵ دسامبر ۲۰۲۶"))
        // A date with no plain space, or one a locale already joins, comes back as it was.
        assertEquals("2026年12月5日", unbroken("2026年12月5日"))
        assertEquals("5${NBSP}Dec", unbroken("5${NBSP}Dec"))
    }

    @Test
    fun `joinedToNext holds a distance to its unit`() {
        assertEquals("23° · मक्का तक 6,558${NBSP}किमी", joinedToNext("23° · मक्का तक 6,558 किमी", "6,558"))
        assertEquals("23° · 6,558${NBSP}km to Makkah", joinedToNext("23° · 6,558 km to Makkah", "6,558"))
        assertEquals("°۲۳ · ۶٬۵۵۸${NBSP}کیلومتر تا مکه", joinedToNext("°۲۳ · ۶٬۵۵۸ کیلومتر تا مکه", "۶٬۵۵۸"))
        // Nothing to join: no space after it, or not there at all.
        assertEquals("6,558", joinedToNext("6,558", "6,558"))
        assertEquals("23° · 900 km", joinedToNext("23° · 900 km", "6,558"))
    }

    /**
     * ur-IN on 12 hours writes Extended Arabic-Indic digits beside the Latin AM and PM, which Compose
     * on Android measured left to right and drew right to left, so the line broke inside the marker.
     * Only that shape takes the right-to-left mark, and on Android alone.
     */
    @Test
    fun `an Urdu twelve hour time in Urdu digits takes a right to left mark on its own line`() {
        val urduIndia = listOf("\u06F7:\u06F5\u06F0${NBSP}PM", "\u06F3:\u06F5\u06F6${NBSP}AM", "\u06F1\u06F2:\u06F4\u06F2${NBSP}PM")
        for (time in urduIndia) {
            assertTrue(measuresLeftToRight(time), time)
            assertEquals(if (isIosPlatform) time else "$RLM$time", clockLine(time))
        }
        assertTrue(measuresLeftToRight("\u0667:\u0665\u0660${NBSP}PM"), "Arabic-Indic digits beside a Latin marker")
    }

    @Test
    fun `every other time on its own line comes back byte for byte`() {
        val others = listOf(
            "18:32", "6:32${NBSP}PM", "6:32${NBSP}pm", "\u06F1\u06F8:\u06F3\u06F2", "\u0661\u0668:\u0663\u0662",
            "\u0666:\u0663\u0662${NBSP}\u0645", "\u06F6:\u06F3\u06F2${NBSP}\u0628.\u0638.", "\u09EC:\u09E9\u09E8${NBSP}PM",
            "\u0AEC:\u0AE9\u0AE8${NBSP}PM", "\u096C:\u0969\u0968${NBSP}pm", "\u00D6S${NBSP}6:32",
        )
        for (time in others) {
            assertFalse(measuresLeftToRight(time), time)
            assertEquals(time, clockLine(time))
        }
    }
}

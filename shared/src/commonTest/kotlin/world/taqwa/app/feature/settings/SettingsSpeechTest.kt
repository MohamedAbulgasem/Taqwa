package world.taqwa.app.feature.settings

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * What one settings stop says for the texts it stands for (accessibility round 2, spec §5): a
 * downloaded surah's number, name and size, and an adjustment's offset and time, each said as one
 * where a screen reader used to stop on every text.
 */
class SettingsSpeechTest {

    @Test
    fun `a downloaded surah says its number then its name then its size`() {
        assertEquals("36, Ya-Sin, 6.1 MB", spokenParts("36", "Ya-Sin", "6.1 MB", rtl = false))
    }

    @Test
    fun `under an Arabic or Urdu interface the parts are joined by the Arabic comma`() {
        assertEquals("٣٦، يس، 6.1 م.ب", spokenParts("٣٦", "يس", "6.1 م.ب", rtl = true))
        assertEquals("+٥ دقائق، ٥:١٧", spokenParts("+٥ دقائق", "٥:١٧", rtl = true))
    }

    @Test
    fun `an adjustment says its offset then the time it gives`() {
        assertEquals("+5 min, 5:17", spokenParts("+5 min", "5:17", rtl = false))
    }

    @Test
    fun `a part that is not there is left out`() {
        // Without a location an adjustment has no time to give: it says its offset alone.
        assertEquals("+5 min", spokenParts("+5 min", null, rtl = false))
        assertEquals("−2 min", spokenParts("−2 min", null, rtl = true))
    }
}

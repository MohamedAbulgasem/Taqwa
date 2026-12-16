package world.taqwa.app.widget

import kotlin.test.Test
import kotlin.test.assertEquals

class WidgetDigitsTest {

    @Test
    fun egyptianArabicGetsArabicIndicDigits() {
        assertEquals("١:٠٥", WidgetDigits.localize("1:05", "ar-EG"))
    }

    @Test
    fun libyanArabicStaysWesternByCldrDefault() {
        assertEquals("1:05", WidgetDigits.localize("1:05", "ar-LY"))
    }

    @Test
    fun englishStaysWestern() {
        assertEquals("1:05", WidgetDigits.localize("1:05", "en"))
    }

    @Test
    fun nonDigitCharactersPassThroughUnchanged() {
        assertEquals("h:mm ٠١٢٣", WidgetDigits.localize("h:mm 0123", "ar-EG"))
        assertEquals("h:mm 0123", WidgetDigits.localize("h:mm 0123", "ar-LY"))
    }

    @Test
    fun otherMaghrebAdjacentRegionsAlsoStayWestern() {
        listOf("ar-MA", "ar-TN", "ar-DZ", "ar-EH", "ar-MR").forEach { tag ->
            assertEquals("1:05", WidgetDigits.localize("1:05", tag), tag)
        }
    }

    @Test
    fun saudiArabicAndBareArabicGetArabicIndicDigits() {
        assertEquals("١:٠٥", WidgetDigits.localize("1:05", "ar-SA"))
        assertEquals("١:٠٥", WidgetDigits.localize("1:05", "ar"))
    }

    @Test
    fun matchIsCaseInsensitiveOnTheTag() {
        assertEquals("1:05", WidgetDigits.localize("1:05", "AR-ly"))
        assertEquals("١:٠٥", WidgetDigits.localize("1:05", "AR-eg"))
    }

    // -- The explicit choice, which is what every widget with a mirror uses (D2) ---------------

    @Test
    fun theExplicitChoiceOverridesWhateverTheTagWouldHaveSaid() {
        // An `ar-LY` device whose own ICU data renders Arabic-Indic digits — the S23 under a
        // per-app locale — is exactly the case the tag rule gets wrong.
        assertEquals("١:٠٥", WidgetDigits.localize("1:05", arabicIndic = true))
        // And the other direction: an `ar-EG` tag on a device the app is drawing Western digits on.
        assertEquals("1:05", WidgetDigits.localize("1:05", arabicIndic = false))
    }

    @Test
    fun theExplicitChoiceLeavesEverythingButAsciiDigitsAlone() {
        assertEquals("h:mm ٠١٢٣", WidgetDigits.localize("h:mm 0123", arabicIndic = true))
    }

    @Test
    fun theTagRuleIsExposedForCallersWithNoMirrorToConsult() {
        assertEquals(true, WidgetDigits.defaultsToArabicIndic("ar-EG"))
        assertEquals(false, WidgetDigits.defaultsToArabicIndic("ar-LY"))
        assertEquals(false, WidgetDigits.defaultsToArabicIndic("en-GB"))
    }

    @Test
    fun theRecordedChoiceDrawsTheLanguagesOwnDigits() {
        // A Bengali app records "native digits"; the widget then counts in ০-৯, not Arabic-Indic.
        assertEquals("১:০৫", WidgetDigits.localize("1:05", true, "bn-BD"))
        assertEquals("٠:٢١", WidgetDigits.localize("0:21", true, "ar-EG"))
        assertEquals("۱:۰۵", WidgetDigits.localize("1:05", true, "ur-PK"))
        assertEquals("۱:۰۵", WidgetDigits.localize("1:05", true, "fa-IR"))
        // A Hindi phone set to Devanagari digits counts down in them beside its clock times.
        assertEquals("\u0967:\u0966\u096B", WidgetDigits.localize("1:05", true, "hi-IN-u-nu-deva"))
        assertEquals("1:05", WidgetDigits.localize("1:05", false, "hi-IN"))
        assertEquals("1:05", WidgetDigits.localize("1:05", true, "ms-MY"))
        // Western stays Western whatever the flag says, and a Western language ignores it.
        assertEquals("1:05", WidgetDigits.localize("1:05", false, "bn-BD"))
        assertEquals("1:05", WidgetDigits.localize("1:05", true, "en-GB"))
        assertEquals("1:05", WidgetDigits.localize("1:05", true, ""))
    }
}

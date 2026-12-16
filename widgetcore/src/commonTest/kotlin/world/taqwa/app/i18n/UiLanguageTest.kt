package world.taqwa.app.i18n

import world.taqwa.app.domain.Prayer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class UiLanguageTest {

    @Test
    fun aTagResolvesByItsLanguageAloneAndUnknownOnesFallBackToEnglish() {
        assertEquals(UiLanguage.URDU, UiLanguage.of("ur-PK"))
        assertEquals(UiLanguage.BENGALI, UiLanguage.of("bn_BD"))
        assertEquals(UiLanguage.FRENCH, UiLanguage.of("FR"))
        assertEquals(UiLanguage.ARABIC, UiLanguage.of("ar-LY"))
        assertEquals(UiLanguage.PERSIAN, UiLanguage.of("fa-IR"))
        assertEquals(UiLanguage.PERSIAN, UiLanguage.of("fa-AF"))
        assertEquals(UiLanguage.MALAY, UiLanguage.of("ms-MY"))
        assertEquals(UiLanguage.MALAY, UiLanguage.of("ms_BN"))
        assertEquals(UiLanguage.HINDI, UiLanguage.of("hi-IN"))
        assertEquals(UiLanguage.ENGLISH, UiLanguage.of("de-DE"))
        // Codes the app has no folder for read as English, Dari's and Standard Malay's ISO 639-3 among them.
        assertEquals(UiLanguage.ENGLISH, UiLanguage.of("prs-AF"))
        assertEquals(UiLanguage.ENGLISH, UiLanguage.of("zsm"))
        assertEquals(UiLanguage.ENGLISH, UiLanguage.of(null))
        assertEquals(UiLanguage.ENGLISH, UiLanguage.of(""))
    }

    @Test
    fun javasLegacyIndonesianCodeIsIndonesian() {
        // Locale.getLanguage() still answers "in" on Android; the tag form answers "id".
        assertEquals(UiLanguage.INDONESIAN, UiLanguage.of("in-ID"))
        assertEquals(UiLanguage.INDONESIAN, UiLanguage.of("id"))
    }

    @Test
    fun directionAndScriptAreSeparateQuestions() {
        assertTrue(UiLanguage.URDU.rtl)
        assertFalse(UiLanguage.URDU.latinScript)
        assertTrue(UiLanguage.URDU.arabicScript)
        assertFalse(UiLanguage.BENGALI.rtl)
        assertFalse(UiLanguage.BENGALI.latinScript)
        assertFalse(UiLanguage.BENGALI.arabicScript)
        assertTrue(UiLanguage.TURKISH.latinScript)
        assertFalse(UiLanguage.TURKISH.rtl)
        // Persian as Urdu: right to left, in the Arabic script; Malay Latin, as Indonesian;
        // Hindi as Bengali, neither.
        assertTrue(UiLanguage.PERSIAN.rtl)
        assertFalse(UiLanguage.PERSIAN.latinScript)
        assertTrue(UiLanguage.PERSIAN.arabicScript)
        assertFalse(UiLanguage.MALAY.rtl)
        assertTrue(UiLanguage.MALAY.latinScript)
        assertFalse(UiLanguage.MALAY.arabicScript)
        assertFalse(UiLanguage.HINDI.rtl)
        assertFalse(UiLanguage.HINDI.latinScript)
        assertFalse(UiLanguage.HINDI.arabicScript)
        assertEquals(listOf("en", "ar", "fr", "tr", "id", "ur", "bn", "fa", "ms", "hi"), UiLanguage.codes)
    }

    @Test
    fun everyLanguageNamesEveryPrayerAndPhrasesTheCountdown() {
        for (language in UiLanguage.entries) {
            for (prayer in Prayer.entries) {
                val name = PrayerNaming.name(prayer, language.code)
                assertTrue(name.isNotBlank(), "${language.code} has no name for $prayer")
                val label = PrayerNaming.countdownLabel(prayer, language.code)
                assertTrue(label.contains(name) && !label.contains("{prayer}"), "${language.code}: $label")
            }
        }
    }

    @Test
    fun arabicScriptInterfacesShowTheirOwnNameAloneAndTheRestPairItWithTheArabic() {
        assertEquals("فجر", PrayerNaming.display(Prayer.FAJR, "ur-PK", "Fajr"))
        assertEquals("الفجر", PrayerNaming.display(Prayer.FAJR, "ar", "Fajr"))
        assertEquals("ফজর · الفجر", PrayerNaming.display(Prayer.FAJR, "bn", "ফজর"))
        assertEquals("صبح", PrayerNaming.display(Prayer.FAJR, "fa-IR", "صبح"))
        assertEquals("Subuh · الفجر", PrayerNaming.display(Prayer.FAJR, "ms-MY", "Subuh"))
        assertEquals("फ़ज्र · الفجر", PrayerNaming.display(Prayer.FAJR, "hi-IN", "फ़ज्र"))
        assertEquals("Sabah · الفجر", PrayerNaming.display(Prayer.FAJR, "tr", "Sabah"))
        assertEquals("Fajr · الفجر", PrayerNaming.display(Prayer.FAJR, "en-GB", "Fajr"))
    }


    @Test
    fun aRegionalTagKeepsItsScriptRule() {
        // The widgets' footer rule is asked with the mirror's full tag, never a bare code.
        assertTrue(UiLanguage.of("ur-PK").arabicScript)
        assertTrue(UiLanguage.of("ar-EG").arabicScript)
        assertTrue(UiLanguage.of("fa-AF").arabicScript)
        assertFalse(UiLanguage.of("bn-BD").arabicScript)
        assertFalse(UiLanguage.of("hi-IN").arabicScript)
        assertFalse(UiLanguage.of("tr-TR").arabicScript)
    }
}

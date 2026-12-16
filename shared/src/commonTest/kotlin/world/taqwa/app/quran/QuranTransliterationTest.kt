package world.taqwa.app.quran

import world.taqwa.app.domain.GeoLocation
import world.taqwa.app.i18n.UiLanguage
import world.taqwa.app.prayer.PrayerTimesEngine
import world.taqwa.app.prayer.engine.registry.Registry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The Malaysia rule (route B of the three-languages design, 3 December 2026): the Quran's
 * transliteration is not offered under the Malay interface, nor at a place in Malaysia, read as the
 * engine reads it for JAKIM's timetable and on either side of a border; with no stored location the
 * phone's zone decides. The interface is given by its code, as the routes give `uiLanguage().code`:
 * Malay is "ms", `UiLanguage.MALAY`'s code. That a Malay interface reaches the rule as "ms" needs
 * `UiLanguage`'s Malay entry and not the `values-ms` strings alone; QuranTransliterationInterfaceTest
 * holds it over the strings.
 */
class QuranTransliterationTest {

    private val london = GeoLocation(51.507, -0.128, "Europe/London", "London", "GB")
    private val jakarta = GeoLocation(-6.175, 106.827, "Asia/Jakarta", "Jakarta", "ID")
    private val singapore = GeoLocation(1.29, 103.85, "Asia/Singapore", "Singapore", "SG")
    private val kualaLumpur = GeoLocation(3.139, 101.687, "Asia/Kuala_Lumpur", "Kuala Lumpur", "MY")
    private val kuching = GeoLocation(1.553, 110.359, "Asia/Kuching", "Kuching", "MY")

    /** A fix by the causeway: its nearest city in Singapore, the phone's zone Malaysia's (ruling R259). */
    private val woodlands = GeoLocation(1.438, 103.789, "Asia/Kuala_Lumpur", "Woodlands", "SG", alsoCountryCode = "MY")

    /** The other way round: its nearest city in Johor, the phone on Singapore's zone. */
    private val johorBahru = GeoLocation(1.4655, 103.7578, "Asia/Singapore", "Johor Bahru", "MY", alsoCountryCode = "SG")

    /** Locations an old install stored before countries were: the engine reads the country from the zone. */
    private val kualaLumpurWithoutACountry = GeoLocation(3.139, 101.687, "Asia/Kuala_Lumpur")
    private val jakartaWithoutACountry = GeoLocation(-6.175, 106.827, "Asia/Jakarta")

    private val londonZone = "Europe/London"

    private val everyPlace = listOf(
        london, jakarta, singapore, kualaLumpur, kuching, woodlands, johorBahru,
        kualaLumpurWithoutACountry, jakartaWithoutACountry,
    )

    /** Every interface the app speaks but Malay, which the rule is about: Persian and Hindi among them. */
    private val otherInterfaces = (UiLanguage.entries - UiLanguage.MALAY).map { it.code }

    @Test fun `a Malay interface is never offered it`() {
        for (location in listOf(null, london, jakarta, singapore, kualaLumpur)) {
            assertFalse(QuranTransliteration.offered("ms", location, londonZone), "ms at $location")
        }
        // However the code is spelt: a tag with its region, or in capitals.
        assertFalse(QuranTransliteration.offered("ms-MY", london, londonZone))
        assertFalse(QuranTransliteration.offered("MS", london, londonZone))
    }

    @Test fun `a Malay phone's tag reaches the rule as the Malay interface`() {
        // The path the app takes: the tag to UiLanguage, and the rule on its code.
        assertEquals(UiLanguage.MALAY, UiLanguage.of("ms-MY"))
        assertEquals("ms", UiLanguage.MALAY.code)
        assertFalse(QuranTransliteration.offered(UiLanguage.of("ms-MY").code, london, londonZone))
        assertFalse(QuranTransliteration.offered(UiLanguage.of("ms-BN").code, null, londonZone))
        // Persian and Hindi are other interfaces, offered it in London.
        assertTrue(QuranTransliteration.offered(UiLanguage.of("fa-IR").code, london, londonZone))
        assertTrue(QuranTransliteration.offered(UiLanguage.of("hi-IN").code, london, londonZone))
    }

    @Test fun `a place in Malaysia is never offered it under any interface`() {
        for (ui in otherInterfaces + "ms") {
            assertFalse(QuranTransliteration.offered(ui, kualaLumpur, londonZone), "$ui in Kuala Lumpur")
            assertFalse(QuranTransliteration.offered(ui, kuching, londonZone), "$ui in Kuching")
        }
    }

    @Test fun `a second country of Malaysia counts as Malaysia`() {
        assertFalse(QuranTransliteration.offered("en", woodlands, londonZone))
        assertFalse(QuranTransliteration.offered("en", johorBahru, londonZone))
        // Singapore itself, with no second country, is not Malaysia.
        assertTrue(QuranTransliteration.offered("en", singapore, londonZone))
    }

    @Test fun `a location stored without a country is placed by its zone`() {
        assertFalse(QuranTransliteration.offered("en", kualaLumpurWithoutACountry, londonZone))
        assertTrue(QuranTransliteration.offered("en", jakartaWithoutACountry, londonZone))
    }

    @Test fun `with no location the phone's zone decides`() {
        assertFalse(QuranTransliteration.offered("en", null, "Asia/Kuala_Lumpur"))
        assertFalse(QuranTransliteration.offered("en", null, "Asia/Kuching"))
        for (zone in listOf("Europe/London", "Asia/Singapore", "Asia/Jakarta", "Asia/Brunei", "UTC")) {
            assertTrue(QuranTransliteration.offered("en", null, zone), zone)
        }
    }

    @Test fun `a stored location outranks the phone's zone`() {
        // The zone stands in only where no place is stored: a place abroad is offered on a Malaysian
        // phone, and a place in Malaysia is not on a phone set to another zone.
        assertTrue(QuranTransliteration.offered("en", london, "Asia/Kuala_Lumpur"))
        assertFalse(QuranTransliteration.offered("en", kualaLumpur, londonZone))
    }

    @Test fun `every other interface elsewhere is offered it`() {
        for (ui in otherInterfaces) {
            for (location in listOf(null, london, jakarta, singapore, jakartaWithoutACountry)) {
                assertTrue(QuranTransliteration.offered(ui, location, londonZone), "$ui at $location")
            }
        }
    }

    @Test fun `a region in the language's tag is not the place`() {
        // The device region alone (en-MY) is not Malaysia: the rule is the interface and the place.
        assertTrue(QuranTransliteration.offered("en-MY", london, londonZone))
        assertTrue(QuranTransliteration.offered("en-MY", null, londonZone))
    }

    @Test fun `the rule reads Malaysia where the JAKIM timetable is followed`() {
        for (location in everyPlace) {
            val place = PrayerTimesEngine.placeOf(location)
            val sides = listOfNotNull(place, Registry.alsoPlace(place))
            val jakim = sides.any { Registry.automaticEntry(it).id == "my.jakim" }
            assertEquals(jakim, QuranTransliteration.inMalaysia(location, londonZone), "$location")
        }
    }

    @Test fun `the transliteration's id is the one the reader loads`() {
        assertEquals("en.transliteration", QuranTransliteration.ID)
    }
}

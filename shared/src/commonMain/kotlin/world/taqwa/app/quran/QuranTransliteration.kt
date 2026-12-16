package world.taqwa.app.quran

import world.taqwa.app.domain.GeoLocation
import world.taqwa.app.i18n.UiLanguage
import world.taqwa.app.prayer.PrayerTimesEngine
import world.taqwa.app.prayer.ZoneCountries

/**
 * Whether the Quran's Latin transliteration may be offered: the Malaysia rule, route B of the
 * three-languages design (3 December 2026). Not under the Malay interface, and not at a place in
 * Malaysia, read as the engine reads it for JAKIM's timetable — the stored country, else the
 * country of the stored zone ([PrayerTimesEngine.placeOf]) — and on either side of a border: a fix
 * whose second country is Malaysia counts (ruling R259). With no place stored the phone's own zone
 * stands in, and Asia/Kuala_Lumpur and Asia/Kuching are Malaysia's ([ZoneCountries]). A device
 * region alone (en-MY) is neither.
 *
 * Where it is not offered the reader neither loads nor draws the line, the reading sheet has no
 * switch for it and the credits leave out its row; the stored choice is kept, so leaving Malaysia or
 * the Malay interface brings it back. The du'a lines' transliteration, the dhikr labels and the
 * Latin surah names are not verses and are not this rule's.
 */
object QuranTransliteration {
    /** Tanzil's transliteration, quran.db's one [TextKind.TRANSLITERATION] text: never a translation. */
    const val ID = "en.transliteration"

    /** Malaysia's ISO 3166-1 code, the country JAKIM's entry is read in. */
    private const val MALAYSIA = "MY"

    /**
     * [uiLanguage] is the interface's own language, `uiLanguage().code` (a tag's region is not
     * read): Malay when `UiLanguage.of` reads it as [UiLanguage.MALAY], as the `values-ms` strings'
     * `ui_language` does (QuranTransliterationInterfaceTest holds the whole path, from each strings
     * folder's `ui_language` to the rule); [location] the stored place, null when none is;
     * [deviceZoneId] the phone's zone, which is read only then.
     */
    fun offered(uiLanguage: String, location: GeoLocation?, deviceZoneId: String): Boolean =
        !malay(uiLanguage) && !inMalaysia(location, deviceZoneId)

    /** Whether [location], or with none stored the phone's zone [deviceZoneId], is in Malaysia as the engine reads it. */
    internal fun inMalaysia(location: GeoLocation?, deviceZoneId: String): Boolean {
        if (location == null) return ZoneCountries.of(deviceZoneId) == MALAYSIA
        val place = PrayerTimesEngine.placeOf(location)
        return place.countryCode.equals(MALAYSIA, ignoreCase = true) ||
            place.alsoCountryCode.equals(MALAYSIA, ignoreCase = true)
    }

    private fun malay(uiLanguage: String): Boolean = UiLanguage.of(uiLanguage) == UiLanguage.MALAY
}

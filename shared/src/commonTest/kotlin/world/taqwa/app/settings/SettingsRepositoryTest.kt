package world.taqwa.app.settings

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.TimeZone
import okio.Path.Companion.toPath
import world.taqwa.app.city.WithdrawnCities
import world.taqwa.app.design.ThemeMode
import world.taqwa.app.domain.AsrMadhab
import world.taqwa.app.domain.CalculationMethodId
import world.taqwa.app.domain.GeoLocation
import world.taqwa.app.domain.HighLatitudePreference
import world.taqwa.app.domain.LocationSource
import world.taqwa.app.domain.AdhanVoice
import world.taqwa.app.domain.DuhaTiming
import world.taqwa.app.domain.NotificationSettings
import world.taqwa.app.domain.ObligatoryPrayers
import world.taqwa.app.domain.Prayer
import world.taqwa.app.domain.PrayerSound
import world.taqwa.app.i18n.ClockFormat
import world.taqwa.app.quran.ReadingMode
import world.taqwa.app.quran.ReadingPosition
import world.taqwa.app.quran.ReadingSettings
import kotlin.random.Random
import kotlin.random.nextULong
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * An empty store of its own for one test: a fixed name would carry what an earlier run (or another
 * worktree, or the other target) wrote into the next, so each store gets a random suffix, like the
 * other store tests in this module.
 *
 * DataStore's OkioStorage requires an absolute path (it asserts Path.isAbsolute): a relative
 * "build/test-$name.preferences_pb" happens to work on the JVM (cwd == project dir) but is rejected
 * at runtime on iosSimulatorArm64Test with "OkioStorage requires absolute paths, but did not get an
 * absolute path". The Kotlin/Native test binary is a bare executable (not an app-sandboxed .app
 * bundle) that runs directly on the host Mac, so it shares the same POSIX filesystem as the JVM test
 * process — "/tmp" is writable and absolute on both, and never ends up committed to the repo.
 */
private fun freshStore(name: String) = run {
    val path = "/tmp/taqwa-test-$name-${Random.nextULong()}.preferences_pb".toPath()
    PreferenceDataStoreFactory.createWithPath { path }
}

class SettingsRepositoryTest {

    private fun repo(name: String) = SettingsRepository(freshStore(name))

    @Test
    fun locationSourceDefaultsToManualSoTheToggleIsOffBeforeAnyoneGrantsAnything() = runTest {
        assertEquals(LocationSource.MANUAL, repo("location-source-default").locationSource.first())
    }

    @Test
    fun locationSourceRoundTripsBothWays() = runTest {
        val r = repo("location-source-round-trip")
        r.setLocationSource(LocationSource.GPS)
        assertEquals(LocationSource.GPS, r.locationSource.first())
        // And back: turning "Use my location" off is a real, persisted state, not the absence
        // of one — which was the whole bug.
        r.setLocationSource(LocationSource.MANUAL)
        assertEquals(LocationSource.MANUAL, r.locationSource.first())
    }

    @Test
    fun storingALocationLeavesTheSourceAloneSoACancelledCitySearchCannotFlipTheToggle() = runTest {
        val r = repo("location-source-independent")
        r.setLocationSource(LocationSource.GPS)
        r.setLocation(GeoLocation(51.5, -0.12, "Europe/London", "London", "GB"))
        assertEquals(LocationSource.GPS, r.locationSource.first())
    }

    // -- a location save never writes a method or a timetable (spec §8) -------------------------

    @Test
    fun aLocationSaveInSaudiArabiaWritesNoMethodAndLeavesTheTimetableAutomatic() = runTest {
        val store = freshStore("t9-method-country-sa")
        val repo = SettingsRepository(store)
        repo.setLocation(GeoLocation(24.7136, 46.6753, "Asia/Riyadh", countryCode = "SA"))
        assertEquals("automatic", repo.prayerSettings.first().timetable)
        assertEquals(null, store.data.first()[SettingsKeys.METHOD])
    }

    @Test
    fun relocationNeverOverwritesATimetableTheUserChose() = runTest {
        val repo = repo("t9-timetable-user-chosen")
        repo.setTimetable("other.moonsighting")
        repo.setLocation(GeoLocation(24.7136, 46.6753, "Asia/Riyadh", countryCode = "SA"))
        assertEquals("other.moonsighting", repo.prayerSettings.first().timetable)
    }

    @Test
    fun aPrayerSettingWriteNeverWritesTheOldMethodKeys() = runTest {
        // The old keys are an old install's, read once by the migration; nothing writes them now.
        val store = freshStore("t9-no-old-keys")
        val repo = SettingsRepository(store)
        repo.setSchool("hanafi")
        repo.setHijriOffsetDays(1)
        repo.setShowSunrise(true)
        repo.setMinuteAdjustments(mapOf(Prayer.ISHA to 2))
        val stored = store.data.first()
        assertEquals(null, stored[SettingsKeys.METHOD])
        assertEquals(null, stored[SettingsKeys.METHOD_USER_CHOSEN])
        assertEquals(null, stored[SettingsKeys.MADHAB])
        assertEquals("hanafi", repo.prayerSettings.first().school)
    }

    @Test
    fun themeModeDefaultsToSystem() = runTest {
        assertEquals(ThemeMode.SYSTEM, repo("theme-default").themeMode.first())
    }

    @Test
    fun themeModeRoundTrips() = runTest {
        val r = repo("theme-roundtrip")
        r.setThemeMode(ThemeMode.DARK)
        assertEquals(ThemeMode.DARK, r.themeMode.first())
    }

    @Test
    fun clockFormatDefaultsToTwentyFourHourSoNoUpgradeChangesAScreen() = runTest {
        assertEquals(ClockFormat.TWENTY_FOUR_HOUR, repo("clock-default").clockFormat.first())
    }

    @Test
    fun clockFormatRoundTrips() = runTest {
        val r = repo("clock-roundtrip")
        r.setClockFormat(ClockFormat.TWELVE_HOUR)
        assertEquals(ClockFormat.TWELVE_HOUR, r.clockFormat.first())
        r.setClockFormat(ClockFormat.TWENTY_FOUR_HOUR)
        assertEquals(ClockFormat.TWENTY_FOUR_HOUR, r.clockFormat.first())
    }

    @Test
    fun theHijriOffsetRoundTripsWithinTheRangeTheScreenOffers() = runTest {
        val r = repo("hijri-offset")
        assertEquals(0, r.prayerSettings.first().hijriOffsetDays)
        r.setHijriOffsetDays(-1)
        assertEquals(-1, r.prayerSettings.first().hijriOffsetDays)
        r.setHijriOffsetDays(5)
        assertEquals(1, r.prayerSettings.first().hijriOffsetDays)
    }

    @Test
    fun showSunriseRoundTrips() = runTest {
        val r = repo("sunrise-roundtrip")
        r.setShowSunrise(true)
        assertEquals(true, r.prayerSettings.first().showSunrise)
    }

    @Test
    fun showSunriseDefaultsToOff() = runTest {
        assertEquals(false, repo("sunrise").prayerSettings.first().showSunrise)
    }

    @Test
    fun unknownStoredValueFallsBackToDefaultRatherThanCrashing() = runTest {
        val r = repo("corrupt")
        r.setThemeMode(ThemeMode.DARK)
        // simulate a value written by a future version
        r.writeRawThemeForTest("PLAID")
        assertEquals(ThemeMode.SYSTEM, r.themeMode.first())
    }

    @Test
    fun anUnknownStoredClockFormatFallsBackToTwentyFourHourRatherThanCrashing() = runTest {
        val store = freshStore("clock-corrupt")
        val r = SettingsRepository(store)
        r.setClockFormat(ClockFormat.TWELVE_HOUR)
        // simulate a value written by a future version
        store.edit { it[SettingsKeys.CLOCK_FORMAT] = "SWATCH_BEATS" }
        assertEquals(ClockFormat.TWENTY_FOUR_HOUR, r.clockFormat.first())
    }

    @Test
    fun locationIsNullUntilOneIsChosen() = runTest {
        assertEquals(null, repo("loc-empty").location.first())
    }

    @Test
    fun locationRoundTripsIncludingTimezone() = runTest {
        val r = repo("loc-roundtrip")
        r.setLocation(GeoLocation(51.5074, -0.1278, "Europe/London", "London", "GB"))
        val got = r.location.first()!!
        assertEquals("Europe/London", got.timeZoneId)
        assertEquals("London", got.cityName)
    }

    /**
     * A city whose zone is newer than the phone's time zone data (Kyiv on Android 9) is stored as
     * picked, and read as a zone the phone can parse: every reader of the location parses it, the
     * prayer engine included, and one that cannot crashes on every launch.
     */
    @Test
    fun aStoredZoneThePhoneCannotParseReadsAsOneItCan() = runTest {
        val r = repo("loc-unparseable-zone")
        r.setLocation(GeoLocation(50.4501, 30.5234, "Mars/Olympus_Mons", "Kyiv", "UA"))

        val got = r.location.first()!!

        assertEquals(TimeZone.currentSystemDefault().id, got.timeZoneId)
        assertEquals("UA", got.countryCode)
    }

    /**
     * The zone the city was picked in is what the Location screen names and what is stored again:
     * the stand-in is for the arithmetic only. A location read and written back keeps the picked
     * zone, so a phone whose zone data is updated later still finds it.
     */
    @Test
    fun theZoneAsPickedIsKeptBesideTheOneThePhoneCanParse() = runTest {
        val r = repo("loc-picked-zone")
        r.setLocation(GeoLocation(50.4501, 30.5234, "Mars/Olympus_Mons", "Kyiv", "UA"))

        r.setLocation(r.location.first()!!)
        val got = r.location.first()!!

        assertEquals("Mars/Olympus_Mons", got.pickedTimeZoneId)
        assertEquals(TimeZone.currentSystemDefault().id, got.timeZoneId)
    }

    @Test
    fun aZoneThePhoneParsesIsTheZoneAsPickedToo() = runTest {
        val r = repo("loc-picked-zone-known")
        r.setLocation(GeoLocation(51.5074, -0.1278, "Europe/London", "London", "GB"))

        val got = r.location.first()!!

        assertEquals("Europe/London", got.pickedTimeZoneId)
        assertEquals("Europe/London", got.timeZoneId)
    }

    @Test
    fun theCityIdRoundTripsAlongsideTheEnglishName() = runTest {
        val r = repo("loc-city-id-roundtrip")
        r.setLocation(GeoLocation(51.5074, -0.1278, "Europe/London", "London", "GB", cityId = 2643743))
        val got = r.location.first()!!
        assertEquals(2643743, got.cityId)
        // The name stays the English snapshot: the id is what the language follows, not a
        // replacement for it.
        assertEquals("London", got.cityName)
    }

    @Test
    fun aLocationStoredWithoutACityIdReadsBackWithNull() = runTest {
        val r = repo("loc-city-id-absent")
        r.setLocation(GeoLocation(51.5074, -0.1278, "Europe/London", "London", "GB"))
        assertEquals(null, r.location.first()!!.cityId)
    }

    /**
     * A row the city list has withdrawn stood at a point that is not its town's, so a phone that
     * picked it holds another place's times under the town's name. Read back, it is no location:
     * the app asks for the place again (ruling R212).
     */
    @Test
    fun aLocationPickedFromAWithdrawnRowReadsAsNone() = runTest {
        for (row in WithdrawnCities.rows) {
            val r = repo("loc-withdrawn-${row.id}")
            r.setLocation(GeoLocation(row.latitude, row.longitude, "Asia/Jakarta", row.name, "ID", cityId = row.id))
            assertNull(r.location.first(), "${row.name} (${row.id}) picked before it was withdrawn")
        }
    }

    /** An install from before ids were stored holds only the name; a backfill gave it a neighbour's id. */
    @Test
    fun aWithdrawnRowPickedBeforeIdsWereStoredReadsAsNoneToo() = runTest {
        for (row in WithdrawnCities.rows) {
            val r = repo("loc-withdrawn-name-${row.id}")
            r.setLocation(GeoLocation(row.latitude, row.longitude, "Asia/Jakarta", row.name, "ID"))
            assertNull(r.location.first(), "${row.name} by name alone")
            r.setLocation(GeoLocation(row.latitude, row.longitude, "Asia/Jakarta", row.name, "ID", cityId = row.id + 1))
            assertNull(r.location.first(), "${row.name} with a neighbour's id")
        }
    }

    /**
     * Someone really standing at the row's point is where they are, whatever city is nearest: with the row gone that can be
     * another of its name (Sarwar, 21 km on), and before the update it was the row itself. Asked again, "Use my location"
     * would only store the same place.
     */
    @Test
    fun aFixAtAWithdrawnRowsPointKeepsItsLocation() = runTest {
        for (row in WithdrawnCities.rows) {
            val r = repo("loc-withdrawn-fix-${row.id}")
            for (id in listOf(row.id, row.id + 1)) {
                r.setLocation(GeoLocation(row.latitude, row.longitude, "Asia/Jakarta", row.name, "ID", cityId = id))
                r.setLocationSource(LocationSource.GPS)
                assertEquals(id, r.location.first()?.cityId, "a fix at ${row.name}'s old point")
            }
            r.setLocationSource(LocationSource.MANUAL)
            r.setLocation(GeoLocation(row.latitude, row.longitude, "Asia/Jakarta", cityName = null, countryCode = "ID", cityId = row.id + 1))
            assertEquals(row.id + 1, r.location.first()?.cityId, "a place with no name at ${row.name}'s old point")
        }
    }

    /**
     * An earlier adjustment confirmed at a withdrawn row's point was set against another place's times. Kept confirmed, it
     * would show Fajr early at the right ones; so it stays, and waits to be confirmed again. Any other move keeps it.
     */
    @Test
    fun aPlaceChosenAfterAWithdrawnOneLeavesEarlierAdjustmentsToBeConfirmedAgain() = runTest {
        val confirmed = mapOf(Prayer.FAJR to "id.kemenag")
        val row = WithdrawnCities.rows.first()
        for (source in LocationSource.entries) {
            val r = repo("loc-withdrawn-adjustment-$source")
            r.setLocation(GeoLocation(row.latitude, row.longitude, "Asia/Jakarta", row.name, "ID", cityId = row.id))
            r.setMinuteAdjustment(Prayer.FAJR, -4, confirmedUnder = "id.kemenag")
            assertEquals(confirmed, r.prayerSettings.first().confirmedAdjustments)

            r.setLocation(GeoLocation(-7.369, 108.533, "Asia/Jakarta", "Banjar", "ID", cityId = 1650233))
            r.setLocationSource(source)
            assertEquals(emptyMap(), r.prayerSettings.first().confirmedAdjustments, "chosen as $source")
            assertEquals(-4, r.prayerSettings.first().minuteAdjustments[Prayer.FAJR])

            r.setMinuteAdjustment(Prayer.FAJR, -4, confirmedUnder = "id.kemenag")
            r.setLocation(GeoLocation(-6.215, 106.845, "Asia/Jakarta", "Jakarta", "ID", cityId = 1642911))
            assertEquals(confirmed, r.prayerSettings.first().confirmedAdjustments, "from one good place to another")
        }
    }

    /** The row's name and id elsewhere are another place: only the withdrawn point is withdrawn. */
    @Test
    fun aWithdrawnRowsNameElsewhereKeepsItsLocation() = runTest {
        for (row in WithdrawnCities.rows) {
            val r = repo("loc-withdrawn-elsewhere-${row.id}")
            r.setLocation(GeoLocation(row.latitude + 0.5, row.longitude - 0.5, "Asia/Jakarta", row.name, "ID", cityId = row.id))
            assertEquals(row.name, r.location.first()?.cityName, "${row.name} half a degree away")
        }
    }

    /** A row that was the right town's at a point some kilometres off: whoever picked it is read at the town, not asked. */
    @Test
    fun aLocationPickedFromARowThatMovedReadsAtItsTown() = runTest {
        for (row in WithdrawnCities.movedRows) {
            val r = repo("loc-moved-${row.id}")
            for (id in listOf(row.id, null)) {
                r.setLocation(GeoLocation(row.latitude, row.longitude, "Asia/Jakarta", row.name, "ID", cityId = id))
                val read = r.location.first()
                assertEquals(row.townLatitude, read?.latitude ?: 0.0, 0.00051, row.name)
                assertEquals(row.townLongitude, read?.longitude ?: 0.0, 0.00051, row.name)
                assertEquals(row.name to id, read?.cityName to read?.cityId)
            }
        }
    }

    /** A fix there has the row's name and id, as the nearest city's, and stays where the phone is. */
    @Test
    fun aFixAtAMovedRowsOldPointKeepsItsLocation() = runTest {
        for (row in WithdrawnCities.movedRows) {
            val r = repo("loc-moved-fix-${row.id}")
            r.setLocation(GeoLocation(row.latitude, row.longitude, "Asia/Jakarta", row.name, "ID", cityId = row.id))
            r.setLocationSource(LocationSource.GPS)
            assertEquals(row.latitude, r.location.first()?.latitude ?: 0.0, 0.00051, "a fix at ${row.name}'s old point")
            assertEquals(row.longitude, r.location.first()?.longitude ?: 0.0, 0.00051, "a fix at ${row.name}'s old point")
        }
    }

    /** What an older build left out is filled in for such a pick too, and it still reads at its town. */
    @Test
    fun aBackfillReachesALocationPickedFromARowThatMoved() = runTest {
        val row = WithdrawnCities.movedRows.first()
        val r = repo("loc-moved-backfill")
        r.setLocation(GeoLocation(row.latitude, row.longitude, "Africa/Cairo", row.name))
        assertTrue(r.backfillLocation(assertNotNull(r.location.first()), row.id, "EG", "Giza"))
        val read = assertNotNull(r.location.first())
        assertEquals(listOf<Any?>(row.id, "EG", "Giza"), listOf(read.cityId, read.countryCode, read.region))
        assertEquals(row.townLatitude, read.latitude, 0.00051)
    }

    @Test
    fun aBackfillFillsOnlyWhatTheLocationLacksAndLeavesTheRestAlone() = runTest {
        val r = repo("loc-city-id-backfill")
        r.setLocation(GeoLocation(51.5074, -0.1278, "Europe/London", "London", "GB"))
        val stored = r.location.first()!!
        // The region is new: the times may change (ruling R53).
        assertEquals(true, r.backfillLocation(stored, cityId = 2643743, countryCode = "FR", region = "England"))
        val got = r.location.first()!!
        assertEquals(2643743, got.cityId)
        assertEquals("England", got.region)
        assertEquals("London", got.cityName)
        assertEquals("Europe/London", got.timeZoneId)
        // A country it already had is kept.
        assertEquals("GB", got.countryCode)
        // Nothing left to fill: nothing that moves the times was written.
        assertEquals(false, r.backfillLocation(got, cityId = 1, countryCode = "FR", region = "Kent"))
    }

    @Test
    fun theBackfillIsRememberedUntilTheNextLocation() = runTest {
        val r = repo("loc-backfill-done")
        r.setLocation(GeoLocation(1.28967, 103.85007, "Asia/Singapore", "Singapore", "SG", cityId = 1880252))
        assertEquals(false, r.locationBackfilled.first())
        r.backfillLocation(r.location.first()!!, cityId = 1880252, countryCode = "SG", region = "")
        assertEquals(true, r.locationBackfilled.first())
        assertEquals(null, r.location.first()!!.region)
        r.setLocation(GeoLocation(51.5074, -0.1278, "Europe/London", "London", "GB"))
        assertEquals(false, r.locationBackfilled.first())
    }

    @Test
    fun aBackfillForALocationSinceReplacedIsDropped() = runTest {
        val r = repo("loc-backfill-stale")
        r.setLocation(GeoLocation(51.5074, -0.1278, "Europe/London", "London"))
        val old = r.location.first()!!
        r.setLocation(GeoLocation(30.06263, 31.24967, "Africa/Cairo", "Cairo"))
        assertEquals(false, r.backfillLocation(old, cityId = 2643743, countryCode = "GB", region = "England"))
        val got = r.location.first()!!
        assertEquals(null, got.cityId)
        assertEquals(null, got.countryCode)
        assertEquals(null, got.region)
    }

    @Test
    fun theRegionRoundTripsAndALaterLocationWithoutOneClearsIt() = runTest {
        val r = repo("loc-region")
        r.setLocation(GeoLocation(36.75, 5.06, "Africa/Algiers", "Béjaïa", "DZ", cityId = 2505329, region = "Béjaïa"))
        assertEquals("Béjaïa", r.location.first()!!.region)
        r.setLocation(GeoLocation(30.0, 31.0, "Africa/Cairo"))
        assertEquals(null, r.location.first()!!.region)
    }

    @Test
    fun aLaterLocationWithNoCityClearsTheIdRatherThanKeepingTheOldCitys() = runTest {
        val r = repo("loc-city-id-cleared")
        r.setLocation(GeoLocation(51.5074, -0.1278, "Europe/London", "London", "GB", cityId = 2643743))
        r.setLocation(GeoLocation(30.0, 31.0, "Africa/Cairo"))
        assertEquals(null, r.location.first()!!.cityId)
    }

    // -- the name the header remembers (D1) ----------------------------------------------------

    @Test
    fun aFreshInstallRemembersNoDisplayNameAtAll() = runTest {
        assertEquals(null, repo("loc-city-name-absent").resolvedCityName.first())
    }

    @Test
    fun theDisplayNameRoundTripsWithTheLanguageItWasResolvedIn() = runTest {
        val r = repo("loc-city-name-roundtrip")
        r.setLocation(
            GeoLocation(51.5074, -0.1278, "Europe/London", "London", "GB", cityId = 2643743),
            ResolvedCityName("\u0644\u0646\u062F\u0646", "ar-LY"),
        )
        assertEquals(ResolvedCityName("\u0644\u0646\u062F\u0646", "ar-LY"), r.resolvedCityName.first())
        // Still only a caption for the id: the English snapshot underneath is untouched.
        assertEquals("London", r.location.first()!!.cityName)
    }

    @Test
    fun aNameWrittenOnItsOwnLeavesTheRestOfTheLocationAlone() = runTest {
        val r = repo("loc-city-name-write")
        r.setLocation(GeoLocation(51.5074, -0.1278, "Europe/London", "London", "GB", cityId = 2643743))
        r.setResolvedCityName(ResolvedCityName("\u0644\u0646\u062F\u0646", "ar-LY"))
        val got = r.location.first()!!
        assertEquals(2643743, got.cityId)
        assertEquals("London", got.cityName)
        assertEquals("Europe/London", got.timeZoneId)
        assertEquals("\u0644\u0646\u062F\u0646", r.resolvedCityName.first()!!.name)
    }

    @Test
    fun replacingTheLocationClearsTheRememberedNameSoItCannotOutliveItsCity() = runTest {
        val r = repo("loc-city-name-cleared")
        r.setLocation(
            GeoLocation(51.5074, -0.1278, "Europe/London", "London", "GB", cityId = 2643743),
            ResolvedCityName("\u0644\u0646\u062F\u0646", "ar-LY"),
        )
        // A GPS fix that landed nowhere near a bundled city: no id, and so no name either.
        r.setLocation(GeoLocation(30.0, 31.0, "Africa/Cairo"))
        assertEquals(null, r.location.first()!!.cityId)
        assertEquals(null, r.resolvedCityName.first(), "London's Arabic name survived the move")
    }

    @Test
    fun minuteAdjustmentsDefaultToEmpty() = runTest {
        assertEquals(emptyMap(), repo("adj-default").prayerSettings.first().minuteAdjustments)
    }

    @Test
    fun minuteAdjustmentsSurviveARoundTrip() = runTest {
        val r = repo("adj-roundtrip")
        r.setMinuteAdjustments(mapOf(Prayer.FAJR to 5, Prayer.ISHA to -3))
        assertEquals(
            mapOf(Prayer.FAJR to 5, Prayer.ISHA to -3),
            r.prayerSettings.first().minuteAdjustments,
        )
    }

    @Test
    fun aMalformedStoredAdjustmentYieldsAnEmptyMapRatherThanCrashing() = runTest {
        val r = repo("adj-corrupt")
        r.writeRawMinuteAdjustmentsForTest("NOON:5,FAJR:later,,:::")
        assertEquals(emptyMap(), r.prayerSettings.first().minuteAdjustments)
    }

    @Test
    fun widgetBackgroundDefaultsToFollowTheme() = runTest {
        assertEquals(world.taqwa.app.domain.WidgetBackground.FOLLOW_THEME, repo("widget-default").widgetBackground.first())
    }

    @Test
    fun widgetBackgroundRoundTrips() = runTest {
        val r = repo("widget-roundtrip")
        r.setWidgetBackground(world.taqwa.app.domain.WidgetBackground.DARK)
        assertEquals(world.taqwa.app.domain.WidgetBackground.DARK, r.widgetBackground.first())
    }

    @Test
    fun readingSettingsDefaultToTheDeviceLanguageWhenNothingIsStored() = runTest {
        val d = repo("reading-default").readingSettings("ar-LY").first()
        assertEquals(ReadingMode.MUSHAF, d.mode)
        assertEquals("ar.muyassar", d.translationId)
    }

    @Test
    fun readingSettingsRoundTripAndOverrideOnlyTheStoredKeys() = runTest {
        val r = repo("reading-roundtrip")
        // Only the size is ever written — mode and translation must keep following the
        // language default, not silently pin to whatever ReadingSettings() defaults to.
        val current = r.readingSettings("ar-LY").first()
        r.setReadingSettings(current.copy(arabicSizeSp = 32))
        val after = r.readingSettings("ar-LY").first()
        assertEquals(32, after.arabicSizeSp)
        assertEquals(ReadingMode.MUSHAF, after.mode)
        assertEquals("ar.muyassar", after.translationId)
    }

    @Test
    fun readingPositionIsNullUntilAllThreeKeysAreStored() = runTest {
        assertEquals(null, repo("reading-position-empty").readingPosition.first())
    }

    // The merge is field by field: a store holding only the size must still hand back the
    // language's own defaults for the two keys it never saw, not ReadingSettings()'s English ones.
    @Test
    fun aPartiallyWrittenStoreFallsBackPerFieldToTheLanguageDefaults() = runTest {
        val store = freshStore("reading-partial")
        store.edit { it.clear(); it[SettingsKeys.QURAN_SIZE] = 34 }
        val settings = SettingsRepository(store).readingSettings("ar-EG").first()
        assertEquals(34, settings.arabicSizeSp)
        assertEquals(ReadingMode.MUSHAF, settings.mode)
        assertEquals("ar.muyassar", settings.translationId)
        assertEquals(false, settings.transliteration)
    }

    @Test
    fun readingPositionStaysNullWhenOnlyTwoOfTheThreeKeysExist() = runTest {
        val store = freshStore("reading-position-partial")
        store.edit { it.clear(); it[SettingsKeys.QURAN_LAST_SURAH] = 2; it[SettingsKeys.QURAN_LAST_AYAH] = 255 }
        assertEquals(null, SettingsRepository(store).readingPosition.first())
        store.edit { it[SettingsKeys.QURAN_LAST_PAGE] = 42 }
        assertEquals(ReadingPosition(surah = 2, ayah = 255, page = 42), SettingsRepository(store).readingPosition.first())
    }

    @Test
    fun readingPositionRoundTrips() = runTest {
        val r = repo("reading-position-roundtrip")
        r.setReadingPosition(ReadingPosition(surah = 2, ayah = 255, page = 42))
        assertEquals(ReadingPosition(surah = 2, ayah = 255, page = 42), r.readingPosition.first())
    }

    /**
     * A GPS fix arrives with metre precision and prayer times do not need it: three decimals is
     * about 110 m, which moves no prayer time by a second and no qibla bearing by a visible
     * amount. Storing the rounded value is the "we could not reconstruct your street even if the
     * file leaked" half of the location promise.
     */
    @Test fun storedCoordinatesAreRoundedToThreeDecimals() = runTest {
        val r = repo("loc-rounding")
        r.setLocation(GeoLocation(51.5074123, -0.1278456, "Europe/London", "London", "GB"))
        val got = r.location.first()!!
        assertEquals(51.507, got.latitude)
        assertEquals(-0.128, got.longitude)
    }

    // -- the never-early engine's own settings (Task 9, spec §2.2) -------------------------------

    @Test
    fun theNewPrayerSettingsFieldsDefaultToAutomaticAndOff() = runTest {
        val s = repo("t9-prayer-fields-default").prayerSettings.first()
        assertEquals("automatic", s.timetable)
        assertEquals("automatic", s.school)
        assertEquals(false, s.showBothAsr)
        assertEquals(false, s.showWhereDiffer)
        assertEquals(false, s.saudiFajrLater)
        assertEquals(emptyMap(), s.confirmedAdjustments)
        assertEquals(null, s.legacyHighLatitude)
    }

    @Test
    fun theTimetableSchoolAndTheTwoSwitchesRoundTripPerField() = runTest {
        val r = repo("t9-prayer-fields-roundtrip")
        r.setTimetable("other.mwl")
        r.setSchool("hanafi")
        r.setShowBothAsr(true)
        r.setShowWhereDiffer(true)
        r.setSaudiFajrLater(true)
        val s = r.prayerSettings.first()
        assertEquals("other.mwl", s.timetable)
        assertEquals("hanafi", s.school)
        assertEquals(true, s.showBothAsr)
        assertEquals(true, s.showWhereDiffer)
        assertEquals(true, s.saudiFajrLater)
    }

    @Test
    fun confirmedAdjustmentsRoundTripPerPrayer() = runTest {
        val r = repo("t9-confirmed-adjustments")
        r.setConfirmedAdjustments(mapOf(Prayer.MAGHRIB to "other.turkey"))
        assertEquals(
            mapOf(Prayer.MAGHRIB to "other.turkey"),
            r.prayerSettings.first().confirmedAdjustments,
        )
    }

    @Test
    fun legacyHighLatitudeIsKeptOnlyWhileTheTimetableNamesAnOtherMethod() = runTest {
        val r = repo("t9-legacy-high-lat")
        r.setLegacyHighLatitude(HighLatitudePreference.MIDDLE_OF_NIGHT)
        assertEquals(null, r.prayerSettings.first().legacyHighLatitude, "Automatic ignores it")
        r.setTimetable("other.karachi")
        assertEquals(
            HighLatitudePreference.MIDDLE_OF_NIGHT,
            r.prayerSettings.first().legacyHighLatitude,
        )
    }

    @Test
    fun theSunniAndCautiousCardsDefaultToUnseenAndRoundTrip() = runTest {
        val r = repo("t9-cards-seen")
        assertEquals(false, r.sunniCardSeen.first())
        assertEquals(false, r.cautiousCardSeen.first())
        r.setSunniCardSeen(true)
        r.setCautiousCardSeen(true)
        assertEquals(true, r.sunniCardSeen.first())
        assertEquals(true, r.cautiousCardSeen.first())
    }

    /** Home's watch card: one flag, set by its x and cleared by its Undo, absent until then. */
    @Test
    fun theHomeWatchCardStaysUntilItsXAndUndoBringsItBack() = runTest {
        val r = repo("home-watch-card")
        assertEquals(false, r.homeWatchCardDismissed.first())
        r.setHomeWatchCardDismissed(true)
        assertEquals(true, r.homeWatchCardDismissed.first())
        r.setHomeWatchCardDismissed(false)
        assertEquals(false, r.homeWatchCardDismissed.first())
    }
}

class PrayerSettingsMigrationTest {

    // Raw, pre-migration stores: each test writes only the old-style keys a real install of the
    // previous build would have, then reads through SettingsRepository to see what the spec §8
    // migration derives from them.
    private fun rawStore(name: String) = freshStore("migration-$name")

    @Test
    fun aUkProfileWithMwlAndNoFlagMigratesToAutomatic() = runTest {
        val store = rawStore("uk-mwl-no-flag")
        store.edit {
            it.clear()
            it[SettingsKeys.METHOD] = CalculationMethodId.MUSLIM_WORLD_LEAGUE.name
            it[SettingsKeys.LOCATION_COUNTRY] = "GB"
        }
        assertEquals("automatic", SettingsRepository(store).prayerSettings.first().timetable)
    }

    @Test
    fun aPakistaniProfileWithKarachiAndNoFlagMigratesToAutomatic() = runTest {
        val store = rawStore("pk-karachi-no-flag")
        store.edit {
            it.clear()
            it[SettingsKeys.METHOD] = CalculationMethodId.KARACHI.name
            it[SettingsKeys.LOCATION_COUNTRY] = "PK"
        }
        assertEquals("automatic", SettingsRepository(store).prayerSettings.first().timetable)
    }

    @Test
    fun aChosenTehranMigratesToAutomatic() = runTest {
        val store = rawStore("chosen-tehran")
        store.edit {
            it.clear()
            it[SettingsKeys.METHOD] = CalculationMethodId.TEHRAN.name
            it[SettingsKeys.METHOD_USER_CHOSEN] = true
            it[SettingsKeys.LOCATION_COUNTRY] = "IR"
        }
        assertEquals("automatic", SettingsRepository(store).prayerSettings.first().timetable)
    }

    @Test
    fun aChosenMwlMigratesToItsOwnEntry() = runTest {
        val store = rawStore("chosen-mwl")
        store.edit {
            it.clear()
            it[SettingsKeys.METHOD] = CalculationMethodId.MUSLIM_WORLD_LEAGUE.name
            it[SettingsKeys.METHOD_USER_CHOSEN] = true
            it[SettingsKeys.LOCATION_COUNTRY] = "GB"
        }
        assertEquals("other.mwl", SettingsRepository(store).prayerSettings.first().timetable)
    }

    @Test
    fun aMigratedTimetableIsNotConfirmedUntilTheUserConfirmsIt() = runTest {
        val store = rawStore("chosen-isna-unconfirmed")
        store.edit {
            it.clear()
            it[SettingsKeys.METHOD] = CalculationMethodId.ISNA.name
            it[SettingsKeys.METHOD_USER_CHOSEN] = true
            it[SettingsKeys.LOCATION_COUNTRY] = "GB"
        }
        val repo = SettingsRepository(store)
        val migrated = repo.prayerSettings.first()
        assertEquals("other.isna", migrated.timetable)
        assertEquals(false, migrated.timetableConfirmed)
        assertEquals(null, store.data.first()[SettingsKeys.PRAYER_TIMETABLE_CONFIRMED])
        repo.setTimetableConfirmed("other.isna", "gb.london.lupt")
        assertEquals(true, repo.prayerSettings.first().timetableConfirmed)
        // Another timetable needs its own confirmation.
        repo.setTimetable("other.mwl")
        assertEquals(false, repo.prayerSettings.first().timetableConfirmed)
        repo.setTimetableConfirmed(null, null)
        repo.setTimetable("other.isna")
        assertEquals(false, repo.prayerSettings.first().timetableConfirmed)
    }

    @Test
    fun aStoredHanafiAsrStaysHanafi() = runTest {
        val store = rawStore("asr-hanafi")
        store.edit { it.clear(); it[SettingsKeys.MADHAB] = AsrMadhab.HANAFI.name }
        assertEquals("hanafi", SettingsRepository(store).prayerSettings.first().school)
    }

    @Test
    fun aStoredStandardAsrMigratesToAutomatic() = runTest {
        val store = rawStore("asr-standard")
        store.edit { it.clear(); it[SettingsKeys.MADHAB] = AsrMadhab.STANDARD.name }
        assertEquals("automatic", SettingsRepository(store).prayerSettings.first().school)
    }

    @Test
    fun aNegativeMaghribAdjustmentStaysButIsUnconfirmed() = runTest {
        val store = rawStore("negative-maghrib")
        store.edit { it.clear(); it[SettingsKeys.MINUTE_ADJUSTMENTS] = "MAGHRIB:-2" }
        val settings = SettingsRepository(store).prayerSettings.first()
        assertEquals(-2, settings.minuteAdjustments[Prayer.MAGHRIB])
        assertEquals(null, settings.confirmedAdjustments[Prayer.MAGHRIB])
    }

    @Test
    fun theMigrationRunsOnlyOnce() = runTest {
        val store = rawStore("runs-once")
        store.edit {
            it.clear()
            it[SettingsKeys.METHOD] = CalculationMethodId.MOONSIGHTING_COMMITTEE.name
            it[SettingsKeys.METHOD_USER_CHOSEN] = true
        }
        val repo = SettingsRepository(store)
        assertEquals("other.moonsighting", repo.prayerSettings.first().timetable)
        // A later Settings screen picks a different entry directly, writing only the new key.
        store.edit { it[SettingsKeys.PRAYER_TIMETABLE] = "other.karachi" }
        // Were the migration to run again, it would recompute "other.moonsighting" from the
        // still-unchanged calculation_method key and stomp the screen's own write.
        assertEquals("other.karachi", repo.prayerSettings.first().timetable)
    }

    // -- review round 1: a switch flipped before the first-ever read must not lose the method ----

    @Test
    fun aSwitchSetterCalledBeforeAnyReadStillMigratesAChosenMwlCorrectly() = runTest {
        val store = rawStore("switch-before-any-read")
        store.edit {
            it.clear()
            it[SettingsKeys.METHOD] = CalculationMethodId.MUSLIM_WORLD_LEAGUE.name
            it[SettingsKeys.METHOD_USER_CHOSEN] = true
        }
        val repo = SettingsRepository(store)
        // No prayerSettings collection has ever happened yet — this switch setter is the very
        // first write to touch this store.
        repo.setShowBothAsr(true)
        val settings = repo.prayerSettings.first()
        assertEquals("other.mwl", settings.timetable, "the chosen method must not be lost")
        assertEquals(true, settings.showBothAsr)
    }

    @Test
    fun theMigrationApproximatedByTwoSequentialFirstWritesYieldsTheSameResult() = runTest {
        val store = rawStore("two-first-writes")
        store.edit {
            it.clear()
            it[SettingsKeys.METHOD] = CalculationMethodId.MOONSIGHTING_COMMITTEE.name
            it[SettingsKeys.METHOD_USER_CHOSEN] = true
        }
        val repo = SettingsRepository(store)
        // Two different setters, each capable of triggering the migration, called one after the
        // other on a store neither has migrated yet — approximating two concurrent first writes
        // (DataStore serialises real concurrent `edit` calls; this exercises the same "whoever
        // runs first derives, the other only adds its own field" contract sequentially).
        repo.setShowBothAsr(true)
        repo.setSaudiFajrLater(true)
        val settings = repo.prayerSettings.first()
        assertEquals("other.moonsighting", settings.timetable)
        assertEquals(true, settings.showBothAsr)
        assertEquals(true, settings.saudiFajrLater)
    }

    // -- review round 1: migratedTimetable over every method, at home and away -------------------

    @Test
    fun migratedTimetableCoversEveryMethodsHomeAndAwayCountry() {
        data class Case(val method: CalculationMethodId, val country: String?, val expected: String)
        val cases = listOf(
            // No stand-in country exists for these two — always their own Other entry.
            Case(CalculationMethodId.MUSLIM_WORLD_LEAGUE, "GB", "other.mwl"),
            Case(CalculationMethodId.MUSLIM_WORLD_LEAGUE, null, "other.mwl"),
            Case(CalculationMethodId.MOONSIGHTING_COMMITTEE, "GB", "other.moonsighting"),
            // TEHRAN is always Automatic, regardless of country (it is leaving the registry).
            Case(CalculationMethodId.TEHRAN, "IR", "automatic"),
            Case(CalculationMethodId.TEHRAN, "DE", "automatic"),
            // ISNA: home is US or CA.
            Case(CalculationMethodId.ISNA, "US", "automatic"),
            Case(CalculationMethodId.ISNA, "CA", "automatic"),
            Case(CalculationMethodId.ISNA, "GB", "other.isna"),
            // EGYPTIAN: home is EG.
            Case(CalculationMethodId.EGYPTIAN, "EG", "automatic"),
            Case(CalculationMethodId.EGYPTIAN, "SA", "other.egyptian"),
            // UMM_AL_QURA: home is SA.
            Case(CalculationMethodId.UMM_AL_QURA, "SA", "automatic"),
            Case(CalculationMethodId.UMM_AL_QURA, "AE", "other.ummalqura"),
            // KARACHI: home is BD per spec §8 — not Pakistan.
            Case(CalculationMethodId.KARACHI, "BD", "automatic"),
            Case(CalculationMethodId.KARACHI, "PK", "other.karachi"),
            // DUBAI: home is AE.
            Case(CalculationMethodId.DUBAI, "AE", "automatic"),
            Case(CalculationMethodId.DUBAI, "SA", "other.dubai"),
            // KUWAIT: home is KW.
            Case(CalculationMethodId.KUWAIT, "KW", "automatic"),
            Case(CalculationMethodId.KUWAIT, "SA", "other.kuwait"),
            // QATAR: home is QA.
            Case(CalculationMethodId.QATAR, "QA", "automatic"),
            Case(CalculationMethodId.QATAR, "SA", "other.qatar"),
            // SINGAPORE: home is SG, MY, ID or BN.
            Case(CalculationMethodId.SINGAPORE, "SG", "automatic"),
            Case(CalculationMethodId.SINGAPORE, "MY", "automatic"),
            Case(CalculationMethodId.SINGAPORE, "ID", "automatic"),
            Case(CalculationMethodId.SINGAPORE, "BN", "automatic"),
            Case(CalculationMethodId.SINGAPORE, "GB", "other.singapore"),
            // TURKEY: home is TR.
            Case(CalculationMethodId.TURKEY, "TR", "automatic"),
            Case(CalculationMethodId.TURKEY, "DE", "other.turkey"),
        )
        for (case in cases) {
            assertEquals(
                case.expected,
                migratedTimetable(case.method, userChosen = true, countryCode = case.country),
                "${case.method} in ${case.country}",
            )
        }
        // Every CalculationMethodId is covered above at least once.
        assertEquals(
            CalculationMethodId.entries.toSet(),
            cases.map { it.method }.toSet(),
        )
    }
}

class NotificationSettingsStorageTest {

    private fun repo(name: String) = SettingsRepository(freshStore("notif-$name"))

    @Test
    fun everyPrayerDefaultsToTakbir() = runTest {
        val s = repo("defaults").notificationSettings.first()
        ObligatoryPrayers.forEach { assertEquals(PrayerSound.TAKBIR, s.soundFor(it), "$it") }
    }

    @Test
    fun notificationsAreOnByDefault() = runTest {
        assertTrue(repo("enabled").notificationSettings.first().enabled)
    }

    @Test
    fun remindBeforeDefaultsToNever() = runTest {
        assertEquals(0, repo("lead").notificationSettings.first().remindBeforeMinutes)
    }

    @Test
    fun soundsRoundTripPerPrayer() = runTest {
        val r = repo("roundtrip")
        val s = r.notificationSettings.first()
        r.setNotificationSettings(
            s.copy(sounds = s.sounds + mapOf(Prayer.FAJR to PrayerSound.ADHAN,
                                             Prayer.ISHA to PrayerSound.SILENT)),
        )
        val back = r.notificationSettings.first()
        assertEquals(PrayerSound.ADHAN, back.soundFor(Prayer.FAJR))
        assertEquals(PrayerSound.SILENT, back.soundFor(Prayer.ISHA))
        assertEquals(PrayerSound.TAKBIR, back.soundFor(Prayer.ASR))
    }

    @Test
    fun writingPrayerSettingsDoesNotResetTheChosenSounds() = runTest {
        val r = repo("independent")
        val s = r.notificationSettings.first()
        r.setNotificationSettings(s.copy(sounds = s.sounds + (Prayer.FAJR to PrayerSound.ADHAN)))
        r.setHijriOffsetDays(1)
        assertEquals(PrayerSound.ADHAN, r.notificationSettings.first().soundFor(Prayer.FAJR))
    }

    @Test
    fun anUnknownStoredSoundFallsBackToTakbirRatherThanCrashing() = runTest {
        val r = repo("corrupt-sound")
        r.writeRawSoundForTest(Prayer.MAGHRIB, "TRUMPET")
        assertEquals(PrayerSound.TAKBIR, r.notificationSettings.first().soundFor(Prayer.MAGHRIB))
    }

    @Test
    fun theAdhanVoiceDefaultsToTheOriginalRecording() = runTest {
        assertEquals(AdhanVoice.ORIGINAL, repo("voice-default").notificationSettings.first().voice)
    }

    @Test
    fun tahajjudIsOffUntilSomeoneTurnsItOn() = runTest {
        val s = repo("tahajjud-default").notificationSettings.first()
        assertEquals(false, s.tahajjud)
        assertEquals(PrayerSound.NOTIFICATION, s.tahajjudSound)
    }

    @Test
    fun tahajjudAndItsSoundRoundTrip() = runTest {
        val r = repo("tahajjud-roundtrip")
        r.setNotificationSettings(
            r.notificationSettings.first().copy(tahajjud = true, tahajjudSound = PrayerSound.TAKBIR),
        )
        val s = r.notificationSettings.first()
        assertEquals(true, s.tahajjud)
        assertEquals(PrayerSound.TAKBIR, s.tahajjudSound)
    }

    @Test
    fun aStoredTahajjudSoundItDoesNotOfferFallsBackToTheChime() = runTest {
        val r = repo("tahajjud-adhan")
        r.setNotificationSettings(
            r.notificationSettings.first().copy(tahajjud = true, tahajjudSound = PrayerSound.ADHAN),
        )
        assertEquals(PrayerSound.NOTIFICATION, r.notificationSettings.first().tahajjudSound)
    }

    @Test
    fun `the adhkar reminder is off until someone turns it on`() = runTest {
        val s = repo("adhkar-reminder-default").notificationSettings.first()
        assertEquals(false, s.adhkar)
        assertEquals(PrayerSound.NOTIFICATION, s.adhkarSound)
    }

    @Test
    fun `the adhkar reminder and its sound round trip`() = runTest {
        val r = repo("adhkar-reminder-roundtrip")
        r.setNotificationSettings(
            r.notificationSettings.first().copy(adhkar = true, adhkarSound = PrayerSound.SILENT),
        )
        val s = r.notificationSettings.first()
        assertEquals(true, s.adhkar)
        assertEquals(PrayerSound.SILENT, s.adhkarSound)
        // Its own keys: neither Tahajjud nor the adhkar progress is touched by it.
        assertEquals(false, s.tahajjud)
        assertEquals(PrayerSound.NOTIFICATION, s.tahajjudSound)
    }

    @Test
    fun `a stored adhkar sound it does not offer falls back to the chime`() = runTest {
        val r = repo("adhkar-reminder-adhan")
        r.setNotificationSettings(
            r.notificationSettings.first().copy(adhkar = true, adhkarSound = PrayerSound.ADHAN),
        )
        assertEquals(PrayerSound.NOTIFICATION, r.notificationSettings.first().adhkarSound)
    }

    @Test
    fun theAdhanVoiceRoundTrips() = runTest {
        val r = repo("voice-roundtrip")
        r.setNotificationSettings(r.notificationSettings.first().copy(voice = AdhanVoice.AZEEZ))
        assertEquals(AdhanVoice.AZEEZ, r.notificationSettings.first().voice)
    }

    @Test
    fun anUnknownStoredAdhanVoiceFallsBackToTheOriginal() = runTest {
        val r = repo("corrupt-voice")
        r.writeRawAdhanVoiceForTest("MUEZZIN_OF_MARS")
        assertEquals(AdhanVoice.ORIGINAL, r.notificationSettings.first().voice)
    }

    @Test
    fun choosingAVoiceLeavesThePerPrayerSoundsAlone() = runTest {
        val r = repo("voice-independent")
        val s = r.notificationSettings.first()
        r.setNotificationSettings(s.copy(sounds = s.sounds + (Prayer.FAJR to PrayerSound.ADHAN)))
        r.setNotificationSettings(r.notificationSettings.first().copy(voice = AdhanVoice.AZEMI))
        val back = r.notificationSettings.first()
        assertEquals(PrayerSound.ADHAN, back.soundFor(Prayer.FAJR))
        assertEquals(AdhanVoice.AZEMI, back.voice)
    }

    @Test
    fun theLeadOptionsStartAtNever() {
        assertEquals(0, NotificationSettings.LeadOptions.first())
    }

    // Duha and Iqama (Duha and Iqama spec §3.1).

    @Test
    fun `Duha and Iqama are off by default with their own defaults`() {
        val s = NotificationSettings()
        assertEquals(false, s.duha)
        assertEquals(DuhaTiming.BEST, s.duhaTiming)
        assertEquals(PrayerSound.NOTIFICATION, s.duhaSound)
        assertEquals(false, s.iqama)
        assertEquals(PrayerSound.NOTIFICATION, s.iqamaSound)
        assertEquals(
            listOf(15, 10, 10, 5, 10),
            ObligatoryPrayers.map { s.iqamaMinutesFor(it) },
        )
    }

    @Test
    fun `the iqama options run from Off to thirty minutes in fives`() {
        assertEquals(listOf(0, 5, 10, 15, 20, 25, 30), NotificationSettings.IqamaOptions)
        ObligatoryPrayers.forEach {
            assertTrue(NotificationSettings.IqamaDefaults.getValue(it) in NotificationSettings.IqamaOptions, "$it")
        }
    }

    @Test
    fun `Duha and Iqama offer the sounds of Tahajjud and never the adhan`() {
        assertEquals(NotificationSettings.TahajjudSounds, NotificationSettings.DuhaSounds)
        assertEquals(NotificationSettings.TahajjudSounds, NotificationSettings.IqamaSounds)
    }

    @Test
    fun `a gap never set reads as the default of its prayer`() {
        val s = NotificationSettings(iqamaMinutes = mapOf(Prayer.FAJR to 20))
        assertEquals(20, s.iqamaMinutesFor(Prayer.FAJR))
        assertEquals(5, s.iqamaMinutesFor(Prayer.MAGHRIB))
    }

    @Test
    fun `absent Duha and Iqama keys read as the defaults`() = runTest {
        val s = repo("duha-iqama-default").notificationSettings.first()
        assertEquals(NotificationSettings().duha, s.duha)
        assertEquals(DuhaTiming.BEST, s.duhaTiming)
        assertEquals(PrayerSound.NOTIFICATION, s.duhaSound)
        assertEquals(false, s.iqama)
        assertEquals(PrayerSound.NOTIFICATION, s.iqamaSound)
        ObligatoryPrayers.forEach {
            assertEquals(NotificationSettings.IqamaDefaults.getValue(it), s.iqamaMinutesFor(it), "$it")
        }
    }

    @Test
    fun `Duha and its timing and sound round trip`() = runTest {
        val r = repo("duha-roundtrip")
        r.setNotificationSettings(
            r.notificationSettings.first().copy(duha = true, duhaTiming = DuhaTiming.START, duhaSound = PrayerSound.TAKBIR),
        )
        val s = r.notificationSettings.first()
        assertEquals(true, s.duha)
        assertEquals(DuhaTiming.START, s.duhaTiming)
        assertEquals(PrayerSound.TAKBIR, s.duhaSound)
        // Its own keys: Tahajjud and the adhkar reminder are not touched by it.
        assertEquals(false, s.tahajjud)
        assertEquals(false, s.adhkar)
        assertEquals(false, s.iqama)
    }

    @Test
    fun `Iqama and the gap of each prayer and its sound round trip`() = runTest {
        val r = repo("iqama-roundtrip")
        val gaps = mapOf(Prayer.FAJR to 20, Prayer.DHUHR to 0, Prayer.ASR to 15, Prayer.MAGHRIB to 10, Prayer.ISHA to 30)
        r.setNotificationSettings(
            r.notificationSettings.first().copy(iqama = true, iqamaMinutes = gaps, iqamaSound = PrayerSound.SILENT),
        )
        val s = r.notificationSettings.first()
        assertEquals(true, s.iqama)
        assertEquals(PrayerSound.SILENT, s.iqamaSound)
        ObligatoryPrayers.forEach { assertEquals(gaps.getValue(it), s.iqamaMinutesFor(it), "$it") }
        assertEquals(false, s.duha)
    }

    @Test
    fun `the gaps are kept while Iqama is off`() = runTest {
        val r = repo("iqama-kept")
        r.setNotificationSettings(
            r.notificationSettings.first().copy(iqama = true, iqamaMinutes = mapOf(Prayer.FAJR to 25, Prayer.ISHA to 0)),
        )
        r.setNotificationSettings(r.notificationSettings.first().copy(iqama = false))
        r.setNotificationSettings(r.notificationSettings.first().copy(iqama = true))
        val s = r.notificationSettings.first()
        assertEquals(25, s.iqamaMinutesFor(Prayer.FAJR))
        assertEquals(0, s.iqamaMinutesFor(Prayer.ISHA))
        assertEquals(10, s.iqamaMinutesFor(Prayer.DHUHR))
    }

    @Test
    fun `only the gaps that differ from their defaults are stored`() = runTest {
        // Absent means its default, so a later change to IqamaDefaults reaches everyone who never
        // chose a gap: a gap equal to its default is never written, and choosing it again removes it.
        val store = freshStore("notif-iqama-sparse")
        val r = SettingsRepository(store)
        val fajr = SettingsKeys.iqamaMinutesKey(Prayer.FAJR)
        r.setNotificationSettings(
            r.notificationSettings.first().copy(iqama = true, iqamaMinutes = NotificationSettings.IqamaDefaults + (Prayer.FAJR to 25)),
        )
        var stored = store.data.first()
        assertEquals(25, stored[fajr])
        ObligatoryPrayers.filter { it != Prayer.FAJR }.forEach {
            assertNull(stored[SettingsKeys.iqamaMinutesKey(it)], "$it")
        }
        r.setNotificationSettings(r.notificationSettings.first().copy(iqamaMinutes = NotificationSettings.IqamaDefaults))
        stored = store.data.first()
        ObligatoryPrayers.forEach { assertNull(stored[SettingsKeys.iqamaMinutesKey(it)], "$it") }
        assertEquals(NotificationSettings.IqamaDefaults.getValue(Prayer.FAJR), r.notificationSettings.first().iqamaMinutesFor(Prayer.FAJR))
    }

    @Test
    fun `a stored Duha or Iqama sound they do not offer falls back to the chime`() = runTest {
        val r = repo("duha-iqama-adhan")
        r.setNotificationSettings(
            r.notificationSettings.first().copy(
                duha = true, duhaSound = PrayerSound.ADHAN, iqama = true, iqamaSound = PrayerSound.ADHAN,
            ),
        )
        val s = r.notificationSettings.first()
        assertEquals(PrayerSound.NOTIFICATION, s.duhaSound)
        assertEquals(PrayerSound.NOTIFICATION, s.iqamaSound)
    }

    @Test
    fun `an unknown stored Duha timing reads as the best time`() = runTest {
        val r = repo("duha-timing-corrupt")
        r.writeRawDuhaTimingForTest("AT_DAWN")
        assertEquals(DuhaTiming.BEST, r.notificationSettings.first().duhaTiming)
    }

    @Test
    fun `a stored gap the setting does not offer reads as the default of that prayer`() = runTest {
        val r = repo("iqama-gap-corrupt")
        r.writeRawIqamaMinutesForTest(Prayer.ASR, 7)
        r.writeRawIqamaMinutesForTest(Prayer.FAJR, -5)
        val s = r.notificationSettings.first()
        assertEquals(10, s.iqamaMinutesFor(Prayer.ASR))
        assertEquals(15, s.iqamaMinutesFor(Prayer.FAJR))
    }
}

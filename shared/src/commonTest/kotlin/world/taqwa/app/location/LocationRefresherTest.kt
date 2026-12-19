package world.taqwa.app.location

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import okio.Path.Companion.toPath
import world.taqwa.app.city.CityRepository
import world.taqwa.app.domain.GeoLocation
import world.taqwa.app.domain.LocationSource
import world.taqwa.app.notifications.RescheduleTrigger
import world.taqwa.app.settings.SettingsRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.assertNull

private class FixedProvider(
    private val coordinates: Pair<Double, Double>?,
    /** What the platform last knew without a fix; defaults to the fix itself. */
    private val lastKnown: Pair<Double, Double>? = coordinates,
    /** False: [coordinates] is an old cache the foreground fell back to when no new fix came (H6-3). */
    private val fresh: Boolean = true,
) : LocationProvider {
    var callCount = 0
        private set
    var lastKnownReads = 0
        private set

    override suspend fun permission(): LocationPermission =
        if (coordinates == null && lastKnown == null) LocationPermission.NOT_REQUESTED else LocationPermission.GRANTED

    override suspend fun requestPermission(): LocationPermission = permission()
    override suspend fun currentCoordinates(): Pair<Double, Double>? {
        callCount++
        return coordinates
    }

    override suspend fun currentFix(): LocationFix? =
        currentCoordinates()?.let { (latitude, longitude) -> LocationFix(latitude, longitude, fresh) }

    override suspend fun lastKnownCoordinates(): Pair<Double, Double>? {
        lastKnownReads++
        return lastKnown
    }
}

/** A provider whose fresh fix takes [fixMillis] of (virtual) time, with a last known position beside it. */
private class SlowFixProvider(
    private val fixMillis: Long,
    private val lastKnown: Pair<Double, Double>?,
) : LocationProvider {
    var lastKnownReads = 0
        private set

    override suspend fun permission(): LocationPermission = LocationPermission.GRANTED
    override suspend fun requestPermission(): LocationPermission = LocationPermission.GRANTED
    override suspend fun currentCoordinates(): Pair<Double, Double>? {
        delay(fixMillis)
        return lastKnown
    }

    override suspend fun lastKnownCoordinates(): Pair<Double, Double>? {
        lastKnownReads++
        return lastKnown
    }
}

/** Cape Town and Istanbul, the review's own travel scenario, plus Riyadh for the method default. */
private val CITIES = """
    id,name,region,country,countryCode,lat,lon,tz
    3369157,Cape Town,Western Cape,South Africa,ZA,-33.92584,18.42322,Africa/Johannesburg
    745044,Istanbul,Istanbul,Turkey,TR,41.01384,28.94966,Europe/Istanbul
    108410,Riyadh,Riyadh,Saudi Arabia,SA,24.68773,46.72185,Asia/Riyadh
""".trimIndent()

class LocationRefresherTest {

    private fun settings(name: String) = SettingsRepository(
        PreferenceDataStoreFactory.createWithPath { "/tmp/taqwa-refresher-$name.preferences_pb".toPath() },
    )

    private fun refresher(
        settings: SettingsRepository,
        coordinates: Pair<Double, Double>?,
        zoneId: String,
        provider: FixedProvider = FixedProvider(coordinates),
    ) = LocationRefresher(
        locationRepository = LocationRepository(provider),
        cityRepository = CityRepository(loadCsv = { CITIES }),
        settings = settings,
        currentZoneId = { zoneId },
    )

    private val capeTown = GeoLocation(-33.9258, 18.4232, "Africa/Johannesburg", "Cape Town", "ZA")

    @Test
    fun flyingToIstanbulReResolvesAndPersistsTheNewLocation() = runTest {
        val settings = settings("flew")
        settings.setLocation(capeTown)
        settings.setLocationSource(LocationSource.GPS)
        val refreshed = refresher(settings, 41.0138 to 28.9496, "Europe/Istanbul")
            .refreshFor(RescheduleTrigger.APP_FOREGROUND)

        assertEquals("Istanbul", refreshed?.cityName)
        assertEquals("Europe/Istanbul", refreshed?.timeZoneId)
        val stored = settings.location.first()
        assertEquals("Istanbul", stored?.cityName)
        assertEquals("Europe/Istanbul", stored?.timeZoneId)
    }

    @Test
    fun aRefreshThatMovesTheUserRecordsThatTheLocationCameFromAFix() = runTest {
        val settings = settings("source-gps")
        settings.setLocation(capeTown)
        settings.setLocationSource(LocationSource.GPS)
        refresher(settings, 41.0138 to 28.9496, "Europe/Istanbul")
            .refreshFor(RescheduleTrigger.APP_FOREGROUND)

        // A GPS-sourced user who has moved still gets the "Use my location" toggle recorded as
        // ON — the fix and the toggle must never disagree.
        assertEquals(LocationSource.GPS, settings.locationSource.first())
    }

    @Test
    fun walkingAcrossTownLeavesTheStoredLocationAlone() = runTest {
        val settings = settings("walked")
        settings.setLocation(capeTown)
        settings.setLocationSource(LocationSource.GPS)
        // What the store holds, not the fix handed to it: the repository rounds coordinates to
        // three decimals on the way in, and "left alone" means that stored value.
        val before = settings.location.first()
        // ~2 km away, same zone: below the 5 km threshold.
        val refreshed = refresher(settings, -33.9258 to 18.4448, "Africa/Johannesburg")
            .refreshFor(RescheduleTrigger.APP_FOREGROUND)

        assertEquals(before?.latitude, refreshed?.latitude)
        assertEquals(before?.longitude, settings.location.first()?.longitude)
    }

    @Test
    fun aTimezoneChangeAloneIsEnoughToReResolve() = runTest {
        val settings = settings("zone-only")
        settings.setLocation(capeTown)
        settings.setLocationSource(LocationSource.GPS)
        // Same coordinates, different reported zone — the device crossed a zone boundary or the
        // user corrected the system setting.
        val refreshed = refresher(settings, -33.9258 to 18.4232, "Africa/Maputo")
            .refreshFor(RescheduleTrigger.TIMEZONE_CHANGED)

        assertEquals("Africa/Maputo", refreshed?.timeZoneId)
        assertEquals("Africa/Maputo", settings.location.first()?.timeZoneId)
    }

    // ── The fix's budget on a zone change (WP42): the receiver's 8 s is shared with the steps after it ──

    @Test
    fun aZoneChangeWaitsAtMostThreeSecondsForAFix() = runTest {
        val settings = settings("zone-budget")
        settings.setLocation(capeTown)
        settings.setLocationSource(LocationSource.GPS)
        val before = settings.location.first()
        // The phone changed zone, and no provider answers for 9 s: the cache is all there is by 3 s.
        val provider = SlowFixProvider(fixMillis = 9_000, lastKnown = -33.9258 to 18.4232)
        val refreshed = LocationRefresher(
            locationRepository = LocationRepository(provider),
            cityRepository = CityRepository(loadCsv = { CITIES }),
            settings = settings,
            currentZoneId = { "Africa/Maputo" },
        ).refreshFor(RescheduleTrigger.TIMEZONE_CHANGED)

        assertTrue(currentTime <= 3_000, "waited ${currentTime} ms")
        assertEquals(1, provider.lastKnownReads)
        // The cache is stale, so it never re-zones the place it did not move (H6-3).
        assertEquals(before, refreshed)
        assertEquals(before, settings.location.first())
        assertEquals(LocationSource.GPS, settings.locationSource.first())
    }

    @Test
    fun aForegroundStillWaitsForItsFullFix() = runTest {
        val settings = settings("foreground-budget")
        settings.setLocation(capeTown)
        settings.setLocationSource(LocationSource.GPS)
        // A fix that takes 5 s is past the zone change's 3 s but inside the foreground's own limit.
        val provider = SlowFixProvider(fixMillis = 5_000, lastKnown = 41.0138 to 28.9496)
        val refreshed = LocationRefresher(
            locationRepository = LocationRepository(provider),
            cityRepository = CityRepository(loadCsv = { CITIES }),
            settings = settings,
            currentZoneId = { "Europe/Istanbul" },
        ).refreshFor(RescheduleTrigger.APP_FOREGROUND)

        assertEquals(5_000, currentTime)
        assertEquals("Istanbul", refreshed?.cityName)
    }

    // ── A stale position (H6-3): it may move the place, never re-zone a place it did not move ──

    @Test
    fun aStaleFixUnderANewZoneLeavesTheStoredPlaceAndItsSourceAsTheyWere() = runTest {
        val settings = settings("stale-new-zone")
        settings.setLocation(capeTown)
        settings.setLocationSource(LocationSource.GPS)
        val before = settings.location.first()
        // The phone landed in another zone with Taqwa closed, and no new fix came: all there is, is the cache of
        // the place it left. Writing that point under the new zone would hold Cape Town to Maputo's clock.
        val provider = FixedProvider(-33.9258 to 18.4232, fresh = false)
        val refreshed = refresher(settings, -33.9258 to 18.4232, "Africa/Maputo", provider)
            .refreshFor(RescheduleTrigger.APP_FOREGROUND)

        assertEquals(1, provider.callCount)
        assertEquals(before, refreshed)
        assertEquals(before, settings.location.first())
        assertEquals("Africa/Johannesburg", settings.location.first()?.timeZoneId)
        assertEquals(LocationSource.GPS, settings.locationSource.first())
    }

    @Test
    fun aTimezoneChangeWithOnlyAStaleFixLeavesTheStoredPlaceAlone() = runTest {
        val settings = settings("stale-zone-event")
        settings.setLocation(capeTown)
        settings.setLocationSource(LocationSource.GPS)
        val before = settings.location.first()
        val provider = FixedProvider(-33.9258 to 18.4232, fresh = false)
        val refreshed = refresher(settings, -33.9258 to 18.4232, "Africa/Maputo", provider)
            .refreshFor(RescheduleTrigger.TIMEZONE_CHANGED)

        assertEquals(before, refreshed)
        assertEquals(before, settings.location.first())
        assertEquals(LocationSource.GPS, settings.locationSource.first())
    }

    @Test
    fun aStaleFixFarFromTheStoredPlaceStillMovesIt() = runTest {
        val settings = settings("stale-far")
        settings.setLocation(capeTown)
        settings.setLocationSource(LocationSource.GPS)
        // The newest position the phone has, though no new fix came: as the cache always did, it moves the place.
        val refreshed = refresher(settings, 41.0138 to 28.9496, "Europe/Istanbul", FixedProvider(41.0138 to 28.9496, fresh = false))
            .refreshFor(RescheduleTrigger.APP_FOREGROUND)

        assertEquals("Istanbul", refreshed?.cityName)
        assertEquals("Europe/Istanbul", settings.location.first()?.timeZoneId)
    }

    @Test
    fun aBackgroundRefreshThatSeesTheStoredPlaceUnderANewZoneLeavesItAlone() = runTest {
        val settings = settings("bg-new-zone")
        settings.setLocation(capeTown)
        settings.setLocationSource(LocationSource.GPS)
        val before = settings.location.first()
        // A prayer alarm or iOS's refresh task after the landing: the cache has no age, so it is as stale as the
        // foreground's fallback, and the next prayer alarm must not make the write the foreground refused.
        val provider = FixedProvider(coordinates = null, lastKnown = -33.9258 to 18.4232)
        val refreshed = refresher(settings, null, "Africa/Maputo", provider)
            .refreshFor(RescheduleTrigger.ALARM_FIRED)

        assertEquals(1, provider.lastKnownReads)
        assertEquals(before, refreshed)
        assertEquals(before, settings.location.first())
    }

    @Test
    fun aManuallyChosenCityIsNeverOverwrittenWhenLocationWasNeverGranted() = runTest {
        val settings = settings("manual-city")
        settings.setLocation(capeTown)
        settings.setLocationSource(LocationSource.MANUAL)
        val refreshed = refresher(settings, coordinates = null, zoneId = "Europe/Istanbul")
            .refreshFor(RescheduleTrigger.APP_FOREGROUND)

        assertEquals("Cape Town", refreshed?.cityName)
        assertEquals("Cape Town", settings.location.first()?.cityName)
    }

    @Test
    fun aManuallyPickedCityIsNeverSwappedBackOnForeground() = runTest {
        val settings = settings("manual-foreground")
        settings.setLocation(capeTown)
        settings.setLocationSource(LocationSource.MANUAL)
        // Permission is in fact granted and a GPS fix to Istanbul is sitting right there — the
        // point of the fix is that a deliberate choice wins even when a fix is available.
        val provider = FixedProvider(41.0138 to 28.9496)
        val refreshed = refresher(settings, 41.0138 to 28.9496, "Europe/Istanbul", provider)
            .refreshFor(RescheduleTrigger.APP_FOREGROUND)

        assertEquals(0, provider.callCount)
        assertEquals("Cape Town", refreshed?.cityName)
        assertEquals("Cape Town", settings.location.first()?.cityName)
        assertEquals(LocationSource.MANUAL, settings.locationSource.first())
    }

    @Test
    fun gpsSourceStillReResolvesOnForeground() = runTest {
        val settings = settings("gps-foreground")
        settings.setLocation(capeTown)
        settings.setLocationSource(LocationSource.GPS)
        val provider = FixedProvider(41.0138 to 28.9496)
        val refreshed = refresher(settings, 41.0138 to 28.9496, "Europe/Istanbul", provider)
            .refreshFor(RescheduleTrigger.APP_FOREGROUND)

        assertEquals(1, provider.callCount)
        assertEquals("Istanbul", refreshed?.cityName)
        assertEquals("Istanbul", settings.location.first()?.cityName)
        assertEquals(LocationSource.GPS, settings.locationSource.first())
    }

    @Test
    fun aManuallyPickedCityKeepsItsZoneWhenTheDeviceZoneChanges() = runTest {
        val settings = settings("manual-timezone")
        settings.setLocation(capeTown)
        settings.setLocationSource(LocationSource.MANUAL)
        // The traveller flew to Istanbul; the device zone follows, but the picked city does not.
        val provider = FixedProvider(41.0138 to 28.9496)
        val refreshed = refresher(settings, 41.0138 to 28.9496, "Europe/Istanbul", provider)
            .refreshFor(RescheduleTrigger.TIMEZONE_CHANGED)

        assertEquals(0, provider.callCount)
        assertEquals("Cape Town", refreshed?.cityName)
        assertEquals("Africa/Johannesburg", settings.location.first()?.timeZoneId)
        assertEquals(LocationSource.MANUAL, settings.locationSource.first())
    }

    @Test
    fun triggersThatAreAboutTheScheduleDoNotCostAGpsRead() = runTest {
        val settings = settings("boot")
        settings.setLocation(capeTown)
        val refreshed = refresher(settings, 41.0138 to 28.9496, "Europe/Istanbul")
            .refreshFor(RescheduleTrigger.BOOT_COMPLETED)

        assertEquals("Cape Town", refreshed?.cityName)
        assertEquals("Cape Town", settings.location.first()?.cityName)
    }

    // ── The background wake-ups (spec §16.5) ────────────────────────────────────────────

    @Test
    fun aBackgroundRefreshMovesWithThePhonesLastKnownPositionAndAsksForNoFix() = runTest {
        val settings = settings("bg-moved")
        settings.setLocation(capeTown)
        settings.setLocationSource(LocationSource.GPS)
        val provider = FixedProvider(coordinates = null, lastKnown = 41.0138 to 28.9496)
        val refreshed = refresher(settings, null, "Europe/Istanbul", provider)
            .refreshFor(RescheduleTrigger.BACKGROUND_REFRESH)

        assertEquals("Istanbul", refreshed?.cityName)
        assertEquals("Istanbul", settings.location.first()?.cityName)
        assertEquals(0, provider.callCount)
        assertEquals(1, provider.lastKnownReads)
    }

    @Test
    fun aPrayerAlarmDoesTheSame() = runTest {
        val settings = settings("alarm-moved")
        settings.setLocation(capeTown)
        settings.setLocationSource(LocationSource.GPS)
        val provider = FixedProvider(coordinates = null, lastKnown = 41.0138 to 28.9496)
        val refreshed = refresher(settings, null, "Europe/Istanbul", provider)
            .refreshFor(RescheduleTrigger.ALARM_FIRED)

        assertEquals("Istanbul", refreshed?.cityName)
        assertEquals(0, provider.callCount)
    }

    @Test
    fun aBackgroundRefreshWithNothingCachedKeepsTheStoredLocation() = runTest {
        val settings = settings("bg-nothing")
        settings.setLocation(capeTown)
        settings.setLocationSource(LocationSource.GPS)
        val refreshed = refresher(settings, 41.0138 to 28.9496, "Africa/Johannesburg", FixedProvider(41.0138 to 28.9496, lastKnown = null))
            .refreshFor(RescheduleTrigger.BACKGROUND_REFRESH)

        assertEquals("Cape Town", refreshed?.cityName)
        assertEquals("Cape Town", settings.location.first()?.cityName)
    }

    @Test
    fun aBackgroundRefreshNeverTouchesAManuallyPickedCity() = runTest {
        val settings = settings("bg-manual")
        settings.setLocation(capeTown)
        settings.setLocationSource(LocationSource.MANUAL)
        val provider = FixedProvider(coordinates = null, lastKnown = 41.0138 to 28.9496)
        val refreshed = refresher(settings, null, "Europe/Istanbul", provider)
            .refreshFor(RescheduleTrigger.BACKGROUND_REFRESH)

        assertEquals("Cape Town", refreshed?.cityName)
        assertEquals(0, provider.lastKnownReads)
        assertEquals(LocationSource.MANUAL, settings.locationSource.first())
    }

    @Test
    fun hasMovedReadsTheCacheAndComparesAgainstTheStoredPlace() = runTest {
        val settings = settings("has-moved")
        settings.setLocation(capeTown)
        settings.setLocationSource(LocationSource.GPS)

        val far = refresher(settings, null, "Africa/Johannesburg", FixedProvider(null, lastKnown = 41.0138 to 28.9496))
        val near = refresher(settings, null, "Africa/Johannesburg", FixedProvider(null, lastKnown = -33.93 to 18.44))
        val blind = refresher(settings, null, "Africa/Johannesburg", FixedProvider(null, lastKnown = null))

        assertEquals(true, far.hasMoved())
        assertEquals(false, near.hasMoved())
        assertEquals(false, blind.hasMoved())
        // The cheap question changes nothing by itself.
        assertEquals("Cape Town", settings.location.first()?.cityName)
    }

    @Test
    fun hasMovedIsFalseUnderAManualCityWhateverThePhoneSays() = runTest {
        val settings = settings("has-moved-manual")
        settings.setLocation(capeTown)
        settings.setLocationSource(LocationSource.MANUAL)
        val provider = FixedProvider(null, lastKnown = 41.0138 to 28.9496)

        assertEquals(false, refresher(settings, null, "Africa/Johannesburg", provider).hasMoved())
        assertEquals(0, provider.lastKnownReads)
    }

    @Test
    fun aUserWhoHasNoStoredLocationYetIsNotGivenOne() = runTest {
        val settings = settings("no-location")
        assertNull(
            refresher(settings, 41.0138 to 28.9496, "Europe/Istanbul")
                .refreshFor(RescheduleTrigger.APP_FOREGROUND),
        )
    }

    /** Almaty and Balykchy, either side of the Kyrgyz border from Cholpon-Ata (rulings R256 and R259). */
    private val borderCities = """
        id,name,region,country,countryCode,lat,lon,tz
        1526384,Almaty,Almaty,Kazakhstan,KZ,43.25,76.91667,Asia/Almaty
        1528121,Balykchy,Issyk-Kul,Kyrgyzstan,KG,42.46017,76.18709,Asia/Bishkek
    """.trimIndent()

    private fun borderRefresher(settings: SettingsRepository, coordinates: Pair<Double, Double>, zoneId: String) = LocationRefresher(
        locationRepository = LocationRepository(FixedProvider(coordinates)),
        cityRepository = CityRepository(loadCsv = { borderCities }),
        settings = settings,
        currentZoneId = { zoneId },
    )

    // Cholpon-Ata: Almaty is the nearest city (68 km), Balykchy the nearest Kyrgyz one (75 km).
    private val cholponAta = 42.648 to 77.071

    @Test
    fun aFixStoredWithTheNeighboursCountryIsResolvedAgainUnderItsZoneWithoutMoving() = runTest {
        val settings = settings("recheck-country")
        settings.setLocation(GeoLocation(cholponAta.first, cholponAta.second, "Asia/Bishkek", "Almaty", "KZ", 1526384, "Almaty"))
        settings.setLocationSource(LocationSource.GPS)
        val refreshed = borderRefresher(settings, cholponAta, "Asia/Bishkek").refreshFor(RescheduleTrigger.APP_FOREGROUND)

        // Still named after Almaty, the nearest city, in Kazakhstan, and now held to Kyrgyzstan too (ruling R259).
        assertEquals("KZ", refreshed?.countryCode)
        assertEquals("Almaty", refreshed?.cityName)
        assertEquals("KG", refreshed?.alsoCountryCode)
        assertEquals("Issyk-Kul", refreshed?.alsoRegion)
        val stored = settings.location.first()
        assertEquals("KG", stored?.alsoCountryCode)
        assertEquals("Issyk-Kul", stored?.alsoRegion)
        // The point and the zone are the fix's, untouched.
        assertEquals(cholponAta.first, stored?.latitude)
        assertEquals("Asia/Bishkek", stored?.timeZoneId)
        assertEquals(LocationSource.GPS, settings.locationSource.first())
    }

    @Test
    fun aMoveResolvesTheFixUnderTheZoneNotByTheNearestCityAlone() = runTest {
        val settings = settings("move-country")
        settings.setLocation(capeTown)
        settings.setLocationSource(LocationSource.GPS)
        val refreshed = borderRefresher(settings, cholponAta, "Asia/Bishkek").refreshFor(RescheduleTrigger.APP_FOREGROUND)

        assertEquals("KZ", refreshed?.countryCode)
        assertEquals("Almaty", refreshed?.cityName)
        assertEquals("KG", refreshed?.alsoCountryCode)
        // A fix whose zone agrees with its nearest city clears the second country again.
        val home = borderRefresher(settings, 43.25 to 76.917, "Asia/Almaty").refreshFor(RescheduleTrigger.APP_FOREGROUND)
        assertEquals("KZ", home?.countryCode)
        assertEquals(null, home?.alsoCountryCode)
        assertEquals(null, settings.location.first()?.alsoCountryCode)
    }

    @Test
    fun aCityPickedByHandIsNeverResolvedAgainWhateverTheZone() = runTest {
        val settings = settings("manual-country")
        val almaty = GeoLocation(43.25, 76.917, "Asia/Almaty", "Almaty", "KZ", 1526384, "Almaty")
        settings.setLocation(almaty)
        settings.setLocationSource(LocationSource.MANUAL)
        val refreshed = borderRefresher(settings, cholponAta, "Asia/Bishkek").refreshFor(RescheduleTrigger.APP_FOREGROUND)

        assertEquals("KZ", refreshed?.countryCode)
        assertEquals(null, refreshed?.alsoCountryCode)
        assertEquals("KZ", settings.location.first()?.countryCode)
    }
}

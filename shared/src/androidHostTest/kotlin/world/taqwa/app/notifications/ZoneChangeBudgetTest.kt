package world.taqwa.app.notifications

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okio.Path.Companion.toPath
import world.taqwa.app.city.CityRepository
import world.taqwa.app.domain.GeoLocation
import world.taqwa.app.domain.LocationSource
import world.taqwa.app.location.LocationPermission
import world.taqwa.app.location.LocationProvider
import world.taqwa.app.location.LocationRefresher
import world.taqwa.app.location.LocationRepository
import world.taqwa.app.settings.SettingsRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.TimeSource

/**
 * A zone change with Taqwa open and no provider answering (indoors, Wi-Fi off) must leave the receiver's later steps
 * their turn. The receiver's 8 s budget covers [afterSystemEvent] whole, and the first step, the reschedule, asks
 * [LocationRefresher] for a fix: if that waits the full 8 s, the widget mirror, the ayah widget's midnight alarm and
 * the watch never run. Real time, not virtual: the settings store does real I/O, which a test scheduler would skip
 * past, firing the 8 s before the refresher had even started its own wait. The receiver itself needs a Context; its body is [afterSystemEvent], run here under the same
 * `withTimeout(8_000)` with the real refresher behind the reschedule.
 */
class ZoneChangeBudgetTest {

    private class NeverAnswering(private val lastKnown: Pair<Double, Double>) : LocationProvider {
        override suspend fun permission() = LocationPermission.GRANTED
        override suspend fun requestPermission() = LocationPermission.GRANTED
        override suspend fun currentCoordinates(): Pair<Double, Double>? {
            delay(30_000)
            return null
        }

        override suspend fun lastKnownCoordinates() = lastKnown
    }

    @Test
    fun theLaterStepsRunWhenTheFixNeverComes() = runBlocking {
        val settings = SettingsRepository(
            PreferenceDataStoreFactory.createWithPath { "/tmp/taqwa-zone-budget.preferences_pb".toPath() },
        )
        settings.setLocation(GeoLocation(-33.9258, 18.4232, "Africa/Johannesburg", "Cape Town", "ZA"))
        settings.setLocationSource(LocationSource.GPS)
        val refresher = LocationRefresher(
            locationRepository = LocationRepository(NeverAnswering(-33.9258 to 18.4232)),
            cityRepository = CityRepository(loadCsv = { "id,name,region,country,countryCode,lat,lon,tz" }),
            settings = settings,
            currentZoneId = { "Africa/Maputo" },
        )
        val ran = mutableListOf<String>()
        val started = TimeSource.Monotonic.markNow()

        withTimeout(8_000) {
            afterSystemEvent(
                reschedule = {
                    refresher.refreshFor(RescheduleTrigger.TIMEZONE_CHANGED)
                    ran += "reschedule"
                },
                refreshMirror = { ran += "mirror" },
                redrawWidgets = { ran += "widgets" },
                redrawAyah = { ran += "ayah" },
                settleWatch = { ran += "watch" },
            )
        }

        assertEquals(listOf("reschedule", "mirror", "widgets", "ayah", "watch"), ran)
        val tookMillis = started.elapsedNow().inWholeMilliseconds
        assertTrue(tookMillis < 5_000, "the reschedule took $tookMillis ms")
        assertEquals("Africa/Johannesburg", settings.location.first()?.timeZoneId)
    }
}

package world.taqwa.app.widget

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlin.random.Random
import kotlin.random.nextULong
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.test.runTest
import okio.Path.Companion.toPath
import world.taqwa.app.city.WithdrawnCities
import world.taqwa.app.domain.GeoLocation
import world.taqwa.app.i18n.ClockFormat
import world.taqwa.app.i18n.EnglishPlatformFormat
import world.taqwa.app.prayer.PrayerTimesEngine
import world.taqwa.app.settings.SettingsRepository

private class MemoryMirrorStore : KeyValueStore {
    private val map = mutableMapOf<String, String>()
    override fun putString(key: String, value: String) { map[key] = value }
    override fun getString(key: String): String? = map[key]
}

// What the platforms put between the digits and the day-period marker (spec §1.2); built from its
// code point so no invisible character sits in this source.
private val NBSP = Char(0x00A0).toString()

/**
 * `format = null` is what the alarm and boot receivers and iOS's background refresh pass: nobody
 * holds a composition's format there, so the refresher builds one from the stored clock format.
 * These pin that wiring - without it a 12-hour reader's widgets would be rewritten in 24-hour by
 * the next prayer alarm, with the app closed.
 */
class WidgetMirrorRefresherTest {

    private val engine = PrayerTimesEngine()
    private val london = GeoLocation(51.5074, -0.1278, "Europe/London", "London", "GB")
    private val now = Instant.parse("2026-09-06T12:00:00Z")

    // An empty store of its own, as the other repository tests in this module do (a fixed name
    // would carry what an earlier run wrote into the next); DataStore wants an absolute path.
    private fun settings(name: String) = SettingsRepository(
        PreferenceDataStoreFactory.createWithPath {
            "/tmp/taqwa-test-refresher-$name-${Random.nextULong()}.preferences_pb".toPath()
        },
    )

    @Test
    fun aNullFormatIsBuiltFromTheStoredTwelveHourSetting() = runTest {
        val settings = settings("twelve-hour")
        settings.setLocation(london)
        settings.setClockFormat(ClockFormat.TWELVE_HOUR)
        val store = MemoryMirrorStore()

        assertTrue(WidgetMirrorRefresher.refresh(settings, engine, store = store, format = null, now = now))

        val snapshot = assertNotNull(WidgetMirrorWriter.read(store))
        assertTrue(snapshot.nextClockTime.contains(NBSP), snapshot.nextClockTime)
        assertEquals(5, snapshot.allClockTimes.size)
        snapshot.allClockTimes.forEach { (prayer, time) -> assertTrue(time.contains(NBSP), "$prayer $time") }
        assertTrue(snapshot.schedule.isNotEmpty())
        snapshot.schedule.forEach { assertTrue(it.clockTime.contains(NBSP), it.toString()) }
    }

    @Test
    fun aNullFormatWithTheDefaultSettingWritesTwentyFourHourTimes() = runTest {
        val settings = settings("default")
        settings.setLocation(london)
        val store = MemoryMirrorStore()

        assertTrue(WidgetMirrorRefresher.refresh(settings, engine, store = store, format = null, now = now))

        val snapshot = assertNotNull(WidgetMirrorWriter.read(store))
        assertFalse(snapshot.nextClockTime.contains(NBSP), snapshot.nextClockTime)
        assertFalse(clockTimesCarryMarker(snapshot.allClockTimes.values.toList() + snapshot.nextClockTime))
    }

    @Test
    fun aFormatTheCallerHoldsIsUsedAsIsWhateverIsStored() = runTest {
        val settings = settings("explicit")
        settings.setLocation(london)
        settings.setClockFormat(ClockFormat.TWELVE_HOUR)
        val store = MemoryMirrorStore()

        WidgetMirrorRefresher.refresh(settings, engine, store = store, format = EnglishPlatformFormat, now = now)

        val snapshot = assertNotNull(WidgetMirrorWriter.read(store))
        assertFalse(snapshot.nextClockTime.contains(NBSP), snapshot.nextClockTime)
    }

    /**
     * Show sunrise turned on writes each list day's sunrise beside the rest (widget sunrise, D4);
     * turned off again, the mirror is the one written before it was ever on, to the byte (D1).
     */
    @Test
    fun turningShowSunriseOnWritesTheSunrisesAndOffWritesTheMirrorAsBefore() = runTest {
        val settings = settings("show-sunrise")
        settings.setLocation(london)
        val store = MemoryMirrorStore()
        WidgetMirrorRefresher.refresh(settings, engine, store = store, format = EnglishPlatformFormat, now = now)
        val before = assertNotNull(store.getString(WidgetInputsMirror.KEY))
        assertTrue(WidgetInputsMirror.deserialize(before)!!.sunriseClockTimes.isEmpty())

        settings.setShowSunrise(true)
        WidgetMirrorRefresher.refresh(settings, engine, store = store, format = EnglishPlatformFormat, now = now)
        val on = assertNotNull(WidgetMirrorWriter.read(store))
        assertEquals(setOf(0, 1), on.sunriseClockTimes.keys)
        assertEquals(WidgetInputsMirror.deserialize(before)!!.schedule, on.schedule)

        settings.setShowSunrise(false)
        WidgetMirrorRefresher.refresh(settings, engine, store = store, format = EnglishPlatformFormat, now = now)
        assertEquals(before, store.getString(WidgetInputsMirror.KEY))
    }

    /**
     * What turning Show sunrise on or off does to the widgets (D8): Settings › Prayer times writes
     * the setting and runs `refreshForNewTimes`, whose widget half is [WidgetMirrorRefresher.refreshThenRedraw]:
     * the mirror rewritten from the stored settings, then the platform asked to redraw, once, with
     * the new mirror already in the store.
     */
    @Test
    fun aSettingsChangeRewritesTheMirrorThenAsksForOneRedraw() = runTest {
        val settings = settings("redraw")
        settings.setLocation(london)
        val store = MemoryMirrorStore()
        val redrawn = mutableListOf<Map<Int, String>>()
        val redraw = { redrawn += WidgetMirrorWriter.read(store)!!.sunriseClockTimes }

        settings.setShowSunrise(true)
        WidgetMirrorRefresher.refreshThenRedraw(settings, engine, store = { store }, redraw = redraw)
        assertEquals(1, redrawn.size)
        assertEquals(setOf(0, 1), redrawn.single().keys)

        settings.setShowSunrise(false)
        WidgetMirrorRefresher.refreshThenRedraw(settings, engine, store = { store }, redraw = redraw)
        assertEquals(2, redrawn.size)
        assertTrue(redrawn.last().isEmpty())
    }

    /** With no location there is nothing to write, and the redraw is asked for all the same, as before. */
    @Test
    fun aSettingsChangeWithNoLocationStillAsksForTheRedraw() = runTest {
        val store = MemoryMirrorStore()
        var redraws = 0
        WidgetMirrorRefresher.refreshThenRedraw(settings("redraw-no-location"), engine, store = { store }, redraw = { redraws++ })
        assertEquals(1, redraws)
        assertEquals(null, store.getString(WidgetInputsMirror.KEY))
    }

    /** A place picked from a row the city list has withdrawn is no place: its times go, once, and the widgets are redrawn. */
    @Test
    fun aWithdrawnPlaceTakesItsTimesOffTheWidgets() = runTest {
        val settings = settings("withdrawn")
        settings.setLocation(london)
        val store = MemoryMirrorStore()
        assertTrue(WidgetMirrorRefresher.refresh(settings, engine, store = store, now = now))
        assertNotNull(WidgetMirrorWriter.read(store))

        val row = WithdrawnCities.rows.last()
        settings.setLocation(GeoLocation(row.latitude, row.longitude, "Asia/Karachi", row.name, "PK", cityId = row.id))
        var redraws = 0
        WidgetMirrorRefresher.refreshThenRedraw(settings, engine, store = { store }, redraw = { redraws++ })
        assertEquals(null, WidgetMirrorWriter.read(store))
        assertEquals(1, redraws)
        assertFalse(WidgetMirrorRefresher.refresh(settings, engine, store = store, now = now), "nothing left to take down")

        settings.setLocation(london)
        assertTrue(WidgetMirrorRefresher.refresh(settings, engine, store = store, now = now))
        assertNotNull(WidgetMirrorWriter.read(store))
    }

    @Test
    fun withNoLocationNothingIsWritten() = runTest {
        val store = MemoryMirrorStore()
        assertFalse(WidgetMirrorRefresher.refresh(settings("no-location"), engine, store = store, now = now))
        assertEquals(null, store.getString(WidgetInputsMirror.KEY))
    }
}

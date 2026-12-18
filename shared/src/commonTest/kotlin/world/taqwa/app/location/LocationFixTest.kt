package world.taqwa.app.location

import kotlinx.coroutines.test.runTest
import world.taqwa.app.domain.GeoLocation
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * H6-3 (with H3-2): a cached position of any age stood for where the phone was, so after a journey with Taqwa closed
 * the place stayed where the cache was. [FixAge] says when a cache is young enough to use, and [foregroundFix] asks
 * for a new fix otherwise, keeping the old cache only when none came, marked stale.
 */
class LocationFixTest {

    // ── FixAge, the pure rule ───────────────────────────────────────────────────────────

    @Test
    fun anAgeAtTheLimitIsFresh() {
        assertTrue(FixAge.isFresh(FixAge.FRESH_MILLIS))
        assertTrue(FixAge.isFresh(0))
        assertTrue(FixAge.isFresh(30_000))
    }

    @Test
    fun anAgeJustOverTheLimitIsStale() {
        assertFalse(FixAge.isFresh(FixAge.FRESH_MILLIS + 1))
    }

    @Test
    fun anAgeFarOverTheLimitIsStale() {
        // A cache from the morning, read after a day's drive.
        assertFalse(FixAge.isFresh(6 * 60 * 60 * 1000L))
    }

    @Test
    fun aMissingTimestampIsStale() {
        assertFalse(FixAge.isFresh(null))
    }

    @Test
    fun aTimeAheadOfTheClockIsStale() {
        // A cache stamped after "now": the clock moved back since, or the fix is from before a restart. Its real age
        // is unknown, so it is not trusted.
        assertFalse(FixAge.isFresh(-1))
    }

    @Test
    fun theLimitKeepsAMotorwayDriveUnderTheDistanceThatMovesThePlace() {
        // Why two minutes: at 130 km/h a phone covers 4.3 km in that time, under the 5 km after which the stored
        // place moves (LocationRepository.shouldRecompute), so a fresh cache cannot hide a move the refresh would
        // have acted on. Five minutes would be 10.8 km.
        val home = GeoLocation(0.0, 0.0, "UTC", null, null)
        val kmTravelled = 130.0 * FixAge.FRESH_MILLIS / 3_600_000.0
        val degreesNorth = kmTravelled / 111.195
        assertFalse(LocationRepository.shouldRecompute(home, degreesNorth to 0.0))
    }

    // ── foregroundFix, the choice between the cache and a new fix ───────────────────────

    private val home = 51.5074 to -0.1278
    private val away = 53.4808 to -2.2426

    private class NewFix(private val answer: Pair<Double, Double>?) {
        var asked = 0
            private set

        suspend fun ask(): Pair<Double, Double>? {
            asked++
            return answer
        }
    }

    @Test
    fun aFreshCacheIsUsedAndNoFixIsAskedFor() = runTest {
        val newFix = NewFix(away)
        val fix = foregroundFix(CachedPosition(home.first, home.second, ageMillis = 30_000), newFix::ask)

        assertEquals(LocationFix(home.first, home.second, fresh = true), fix)
        assertEquals(0, newFix.asked)
    }

    @Test
    fun aStaleCacheGivesWayToANewFix() = runTest {
        val newFix = NewFix(away)
        val fix = foregroundFix(CachedPosition(home.first, home.second, ageMillis = 3 * 60 * 60 * 1000L), newFix::ask)

        assertEquals(LocationFix(away.first, away.second, fresh = true), fix)
        assertEquals(1, newFix.asked)
    }

    @Test
    fun whenNoNewFixComesTheStaleCacheIsKeptAndMarkedStale() = runTest {
        val newFix = NewFix(null)
        val fix = foregroundFix(CachedPosition(home.first, home.second, ageMillis = 3 * 60 * 60 * 1000L), newFix::ask)

        assertEquals(LocationFix(home.first, home.second, fresh = false), fix)
        assertEquals(1, newFix.asked)
    }

    @Test
    fun aCacheWithNoTimeGivesWayToANewFix() = runTest {
        val newFix = NewFix(away)
        val fix = foregroundFix(CachedPosition(home.first, home.second, ageMillis = null), newFix::ask)

        assertEquals(LocationFix(away.first, away.second, fresh = true), fix)
        assertEquals(1, newFix.asked)
    }

    @Test
    fun withNoCacheANewFixIsAskedFor() = runTest {
        val newFix = NewFix(away)

        assertEquals(LocationFix(away.first, away.second, fresh = true), foregroundFix(null, newFix::ask))
        assertEquals(1, newFix.asked)
    }

    @Test
    fun withNeitherThereIsNoFix() = runTest {
        assertNull(foregroundFix(null, NewFix(null)::ask))
    }
}

package world.taqwa.app.location

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import world.taqwa.app.city.CityRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * What the app knows of its own looks for the phone's position (WP75), which Settings › Location says:
 * [LocationRepository.look] around [LocationRepository.resolveGpsLocation], whose answer stays as it was.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LocationLookTest {

    /** Each look waits for the next answer the test gives: a position, none, or a failure. */
    private class Phone : LocationProvider {
        val answers = Channel<() -> Pair<Double, Double>?>()
        override suspend fun permission() = LocationPermission.GRANTED
        override suspend fun requestPermission() = LocationPermission.GRANTED
        override suspend fun currentCoordinates(): Pair<Double, Double>? = answers.receive()()
        override suspend fun lastKnownCoordinates(): Pair<Double, Double>? = null
    }

    private val phone = Phone()
    private val repository = LocationRepository(phone)
    private val look get() = repository.look.value

    private val cities = CityRepository(
        loadCsv = {
            """
            id,name,region,country,countryCode,lat,lon,tz
            2643743,London,England,United Kingdom,GB,51.50853,-0.12574,Europe/London
            """.trimIndent()
        },
    )

    private val london = { 51.5 to -0.12 }
    private val none = { null }

    @Test
    fun itLooksUntilThePositionComes() = runTest {
        assertEquals(LocationLook(), look)
        val place = async { repository.resolveGpsLocation(cities) }
        runCurrent()
        assertTrue(look.looking)
        phone.answers.send(london)
        assertEquals("London", place.await()?.cityName)
        assertFalse(look.looking)
        assertTrue(look.found)
        assertEquals(0, look.misses)
    }

    @Test
    fun aLookThatFindsNothingIsOverAndCounted() = runTest {
        for (time in 1..2) {
            val place = async { repository.resolveGpsLocation(cities) }
            runCurrent()
            assertTrue(look.looking, "$time")
            phone.answers.send(none)
            assertEquals(null, place.await(), "$time")
            assertFalse(look.looking, "$time")
            assertFalse(look.found, "$time")
            assertEquals(time, look.misses)
        }
    }

    @Test
    fun looksThatOverlapAreOneToThePerson() = runTest {
        // The Prayer screen asks for a fix of its own while there is no place yet: with Settings' look they are one,
        // over with the last of them, and it found the place if either did.
        val ends = listOf(Triple(none, london, 0), Triple(london, none, 0), Triple(none, none, 1))
        for ((first, second, misses) in ends) {
            // The first to ask is the first to be answered.
            val looks = List(2) { async { repository.resolveGpsLocation(cities) } }
            runCurrent()
            phone.answers.send(first)
            looks[0].await()
            assertTrue(look.looking)
            assertFalse(look.found)
            assertEquals(0, look.misses)
            phone.answers.send(second)
            looks[1].await()
            assertFalse(look.looking)
            assertEquals(misses == 0, look.found)
            assertEquals(misses, look.misses)
        }
    }

    @Test
    fun aLookThatIsCancelledOrFailsIsOverToo() = runTest {
        // Never a ring that turns for ever.
        val cancelled = launch { repository.resolveGpsLocation(cities) }
        runCurrent()
        assertTrue(look.looking)
        cancelled.cancel()
        runCurrent()
        assertFalse(look.looking)

        val failed = async { runCatching { repository.resolveGpsLocation(cities) } }
        runCurrent()
        assertTrue(look.looking)
        phone.answers.send { error("no location manager") }
        assertFailsWith<IllegalStateException> { failed.await().getOrThrow() }
        assertFalse(look.looking)
    }

    @Test
    fun theSilentReadAtTheAppsReturnIsNoLook() = runTest {
        // LocationRefresher follows the phone with currentFix, which nobody asked for and nobody waits for.
        val fix = async { repository.currentFix() }
        runCurrent()
        assertEquals(LocationLook(), look)
        phone.answers.send(none)
        assertEquals(null, fix.await())
        assertEquals(LocationLook(), look)
    }
}

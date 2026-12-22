package world.taqwa.app.feature.settings

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import world.taqwa.app.domain.LocationSource
import world.taqwa.app.domain.LocationSource.GPS
import world.taqwa.app.domain.LocationSource.MANUAL
import world.taqwa.app.location.LocationLook
import world.taqwa.app.location.LocationPermission
import world.taqwa.app.location.LocationPermission.DENIED
import world.taqwa.app.location.LocationPermission.GRANTED
import world.taqwa.app.location.LocationPermission.NOT_REQUESTED
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Settings › Location's "Use my location" switch, its tap and its note, decided as the pure function it is (H6-2).
 *
 * A grant that lapsed ("Only this time", Allow Once, Android's auto-revoke of an unused app) left the source at GPS
 * and the place frozen while the switch said it was live, with no note, and a tap on it opened the city search, so
 * nothing offered to ask again.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class UseMyLocationTest {

    private fun state(source: LocationSource, permission: LocationPermission?) = useMyLocation(source, permission)

    @Test
    fun withTheGrantHeldTheSwitchIsOnAndATapChoosesACity() {
        assertEquals(UseMyLocation(on = true, tap = UseMyLocationTap.CHOOSE_CITY, note = LocationNote.NONE), state(GPS, GRANTED))
    }

    @Test
    fun aLapsedGrantTurnsTheSwitchOffShowsTheNoteAndATapAsksForLocation() {
        assertEquals(UseMyLocation(on = false, tap = UseMyLocationTap.ASK_FOR_LOCATION, note = LocationNote.DENIED), state(GPS, NOT_REQUESTED))
    }

    @Test
    fun aRefusalUnderUseMyLocationShowsTheNoteAndATapAsksAgain() {
        assertEquals(UseMyLocation(on = false, tap = UseMyLocationTap.ASK_FOR_LOCATION, note = LocationNote.DENIED), state(GPS, DENIED))
    }

    @Test
    fun beforeTheFirstReadTheSwitchShowsTheStoredChoiceAloneAsItAlwaysDid() {
        // No flicker at default settings: nothing changes until a read has answered.
        assertEquals(UseMyLocation(on = true, tap = UseMyLocationTap.CHOOSE_CITY, note = LocationNote.NONE), state(GPS, null))
        assertEquals(UseMyLocation(on = false, tap = UseMyLocationTap.ASK_FOR_LOCATION, note = LocationNote.NONE), state(MANUAL, null))
    }

    @Test
    fun aChosenCityShowsNoNoteAndATapAsksForLocation() {
        for (permission in listOf(GRANTED, NOT_REQUESTED)) {
            assertEquals(
                UseMyLocation(on = false, tap = UseMyLocationTap.ASK_FOR_LOCATION, note = LocationNote.NONE),
                state(MANUAL, permission),
                "$permission",
            )
        }
    }

    @Test
    fun aRefusalShowsTheNoteUnderAChosenCityToo() {
        assertEquals(UseMyLocation(on = false, tap = UseMyLocationTap.ASK_FOR_LOCATION, note = LocationNote.DENIED), state(MANUAL, DENIED))
    }

    // ── The read on every resume ────────────────────────────────────────────────────────

    @Test
    fun aRefusalTheDialogJustReportedSurvivesTheReadOnResume() {
        // Android's read cannot tell a refusal from a question never asked, and its resume comes right after the
        // dialog's answer: a plain read would put the note away the moment it appeared.
        assertEquals(DENIED, rereadPermission(held = DENIED, read = NOT_REQUESTED))
    }

    @Test
    fun aGrantReadOnResumeReplacesARefusal() {
        // Granted in the system's settings, then back.
        assertEquals(GRANTED, rereadPermission(held = DENIED, read = GRANTED))
    }

    @Test
    fun aLapseReadOnResumeReplacesAGrant() {
        assertEquals(NOT_REQUESTED, rereadPermission(held = GRANTED, read = NOT_REQUESTED))
        assertEquals(DENIED, rereadPermission(held = GRANTED, read = DENIED))
    }

    @Test
    fun theFirstReadIsTakenAsItIs() {
        for (read in LocationPermission.entries) assertEquals(read, rereadPermission(held = null, read = read))
    }

    // ── With the phone's Location turned off (WP30, settings-misc-3) ─────────────────────
    //
    // Android only: there Location off left the grant as it was, so a tap asked nothing, found no fix and changed
    // nothing, and nothing said why. The iPhone reports Location Services off as a refusal (servicesOn stays true).

    private fun locationOff(source: LocationSource, permission: LocationPermission?) =
        useMyLocation(source, permission, servicesOn = false)

    @Test
    fun withLocationOffATapThatWantsGpsOpensTheLocationPage() {
        for (permission in listOf(GRANTED, NOT_REQUESTED, DENIED, null)) {
            assertEquals(UseMyLocationTap.OPEN_LOCATION_SETTINGS, locationOff(MANUAL, permission).tap, "$permission")
        }
        // A lapsed grant under Use my location: Location first, the permission on the next tap.
        assertEquals(UseMyLocationTap.OPEN_LOCATION_SETTINGS, locationOff(GPS, NOT_REQUESTED).tap)
    }

    @Test
    fun withLocationOnATapAsksForThePermissionAsToday() {
        for (permission in listOf(GRANTED, NOT_REQUESTED, DENIED, null)) {
            assertEquals(UseMyLocationTap.ASK_FOR_LOCATION, useMyLocation(MANUAL, permission, servicesOn = true).tap, "$permission")
        }
    }

    @Test
    fun useMyLocationOnWithLocationOffShowsTheLink() {
        assertEquals(UseMyLocation(on = true, tap = UseMyLocationTap.CHOOSE_CITY, note = LocationNote.LOCATION_OFF), locationOff(GPS, GRANTED))
    }

    @Test
    fun aLapsedGrantWithLocationOffShowsTheLinkFirst() {
        // The note says what the tap does: the Location page now, then, Location on, the denied note and the prompt.
        assertEquals(UseMyLocation(on = false, tap = UseMyLocationTap.OPEN_LOCATION_SETTINGS, note = LocationNote.LOCATION_OFF), locationOff(GPS, NOT_REQUESTED))
    }

    @Test
    fun aRefusalShowsTheDeniedNoteNotTheLink() {
        assertEquals(LocationNote.DENIED, locationOff(GPS, DENIED).note)
        assertEquals(LocationNote.DENIED, locationOff(MANUAL, DENIED).note)
    }

    @Test
    fun aChosenCityWithLocationOffShowsNothing() {
        for (permission in listOf(GRANTED, NOT_REQUESTED, null)) {
            assertEquals(LocationNote.NONE, locationOff(MANUAL, permission).note, "$permission")
            assertEquals(false, locationOff(MANUAL, permission).on, "$permission")
        }
    }

    @Test
    fun withLocationOnNeitherTheLinkNorTheLocationPageEverComes() {
        for (source in LocationSource.entries) {
            for (permission in listOf(GRANTED, NOT_REQUESTED, DENIED, null)) {
                val state = useMyLocation(source, permission, servicesOn = true)
                assertEquals(false, state.note == LocationNote.LOCATION_OFF, "$source $permission")
                assertEquals(false, state.tap == UseMyLocationTap.OPEN_LOCATION_SETTINGS, "$source $permission")
                assertEquals(useMyLocation(source, permission), state, "$source $permission")
            }
        }
    }

    // ── Taqwa's page in the phone's settings (WP36) ──

    @Test
    fun aLapsedOrRefusedGrantUnderUseMyLocationOffersTheSettingsPage() {
        // S6 and S10: the grant lapsed, or the refusal became permanent.
        assertEquals(true, state(GPS, NOT_REQUESTED).appSettingsLink, "GPS NOT_REQUESTED")
        assertEquals(true, state(GPS, DENIED).appSettingsLink, "GPS DENIED")
    }

    @Test
    fun aRefusalUnderAChosenCityOffersTheSettingsPage() {
        // S2, and the iPhone after any refusal.
        assertEquals(true, state(MANUAL, DENIED).appSettingsLink, "MANUAL DENIED")
    }

    @Test
    fun aRefusalWithLocationOffKeepsTheNoteAndOffersTheSettingsPage() {
        for (source in LocationSource.entries) {
            assertEquals(LocationNote.DENIED, locationOff(source, DENIED).note, "$source DENIED")
            assertEquals(true, locationOff(source, DENIED).appSettingsLink, "$source DENIED")
        }
    }

    @Test
    fun noSettingsPageLinkWhereNothingIsRefused() {
        val none = listOf(GPS to GRANTED, GPS to null, MANUAL to GRANTED, MANUAL to NOT_REQUESTED, MANUAL to null)
        for ((source, permission) in none) {
            assertEquals(false, state(source, permission).appSettingsLink, "$source $permission")
        }
    }

    @Test
    fun withLocationOffTheLocationPageLinkStaysAlone() {
        for (permission in listOf(GRANTED, NOT_REQUESTED)) {
            assertEquals(LocationNote.LOCATION_OFF, locationOff(GPS, permission).note, "GPS $permission")
            assertEquals(false, locationOff(GPS, permission).appSettingsLink, "GPS $permission")
        }
        for (permission in listOf(GRANTED, NOT_REQUESTED, null)) {
            assertEquals(false, locationOff(MANUAL, permission).appSettingsLink, "MANUAL $permission")
        }
    }

    // ── What the app is doing about the position (WP75) ──
    //
    // With the grant held, a tap showed nothing for up to 8 s (15 s on the iPhone) while the app looked, and nothing
    // again where it found none.

    private val looking = LocationLook().begun()
    private val missed = looking.ended(withPlace = false)

    @Test
    fun whileItLooksTheLineSaysSo() {
        assertEquals(
            UseMyLocation(on = false, tap = UseMyLocationTap.NOTHING, note = LocationNote.NONE, line = LookLine.LOOKING),
            useMyLocation(MANUAL, GRANTED, look = looking),
        )
    }

    @Test
    fun aSecondTapWhileItLooksDoesNothing() {
        for (source in LocationSource.entries) {
            for (permission in LocationPermission.entries + null) {
                for (servicesOn in listOf(true, false)) {
                    val state = useMyLocation(source, permission, servicesOn, looking)
                    assertEquals(UseMyLocationTap.NOTHING, state.tap, "$source $permission $servicesOn")
                }
            }
        }
    }

    @Test
    fun whenItIsFoundEverythingIsAsItWas() {
        val found = looking.ended(withPlace = true)
        assertEquals(
            UseMyLocation(on = true, tap = UseMyLocationTap.CHOOSE_CITY, note = LocationNote.NONE, line = LookLine.NONE),
            useMyLocation(GPS, GRANTED, look = found, missesSeen = 0),
        )
    }

    @Test
    fun whenNoneIsFoundTheLineSaysSoAndATapTriesAgain() {
        assertEquals(
            UseMyLocation(on = false, tap = UseMyLocationTap.ASK_FOR_LOCATION, note = LocationNote.NONE, line = LookLine.NOT_FOUND),
            useMyLocation(MANUAL, GRANTED, look = missed, missesSeen = 0),
        )
    }

    @Test
    fun theNextTapPutsTheLineAway() {
        // The tap takes every miss so far as seen, so only the look it asks for speaks from then on.
        val seen = missed.misses
        assertEquals(LookLine.NONE, useMyLocation(MANUAL, GRANTED, look = missed, missesSeen = seen).line)
        val again = missed.begun()
        assertEquals(LookLine.LOOKING, useMyLocation(MANUAL, GRANTED, look = again, missesSeen = seen).line)
        assertEquals(LookLine.NONE, useMyLocation(GPS, GRANTED, look = again.ended(withPlace = true), missesSeen = seen).line)
        assertEquals(LookLine.NOT_FOUND, useMyLocation(MANUAL, GRANTED, look = again.ended(withPlace = false), missesSeen = seen).line)
    }

    @Test
    fun leftAndReturnedTheScreenSaysWhatIsTrueThen() {
        // Opened again while the app still looks, it says so, and then what came of it.
        val seen = looking.misses
        assertEquals(LookLine.LOOKING, useMyLocation(MANUAL, GRANTED, look = looking, missesSeen = seen).line)
        assertEquals(LookLine.NOT_FOUND, useMyLocation(MANUAL, GRANTED, look = missed, missesSeen = seen).line)
        // Opened again after the look has failed, it tells of none: the misses so far are taken as seen.
        assertEquals(useMyLocation(MANUAL, GRANTED), useMyLocation(MANUAL, GRANTED, look = missed))
    }

    @Test
    fun aPermissionLostMeanwhileKeepsItsOwnNoteAndNoSecondLine() {
        for ((source, permission) in listOf(GPS to NOT_REQUESTED, GPS to DENIED, MANUAL to DENIED)) {
            // "Try again" would be untrue, and the note says what to do.
            assertEquals(state(source, permission), useMyLocation(source, permission, look = missed, missesSeen = 0), "$source $permission")
            assertEquals(LocationNote.DENIED, useMyLocation(source, permission, look = looking).note, "$source $permission")
        }
    }

    @Test
    fun locationTurnedOffMeanwhileEndsInTheLineAndATapOpensTheLocationPage() {
        assertEquals(
            UseMyLocation(on = false, tap = UseMyLocationTap.OPEN_LOCATION_SETTINGS, note = LocationNote.NONE, line = LookLine.NOT_FOUND),
            useMyLocation(MANUAL, GRANTED, servicesOn = false, look = missed, missesSeen = 0),
        )
    }

    @Test
    fun aGrantGivenAgainUnderUseMyLocationCanBeTriedAgainToo() {
        // The grant had lapsed, so the choice is still GPS and the switch is on; "Try again" is what a tap then does,
        // where at rest it opens the city search.
        assertEquals(
            UseMyLocation(on = true, tap = UseMyLocationTap.ASK_FOR_LOCATION, note = LocationNote.NONE, line = LookLine.NOT_FOUND),
            useMyLocation(GPS, GRANTED, look = missed, missesSeen = 0),
        )
        assertEquals(UseMyLocationTap.CHOOSE_CITY, useMyLocation(GPS, GRANTED, look = missed).tap)
    }

    /** What the screen shows of [looks], in order, as true while it looks and false once it is over. */
    private fun TestScope.shown(looks: MutableStateFlow<LocationLook>, inUse: MutableStateFlow<Boolean>): List<Boolean> {
        val shown = mutableListOf<Boolean>()
        backgroundScope.launch { shownLooks(looks, inUse).collect { shown += it.looking } }
        runCurrent()
        return shown
    }

    @Test
    fun aPlaceFoundKeepsTheRingUntilTheSwitchCanSayOn() = runTest {
        // App.kt stores the place and then the choice, a moment after the look is over, and a switch that said off in
        // that moment read as a failure.
        val looks = MutableStateFlow(looking)
        val inUse = MutableStateFlow(false)
        val shown = shown(looks, inUse)
        looks.value = looking.ended(withPlace = true)
        advanceTimeBy(1_000)
        assertEquals(listOf(true), shown)
        inUse.value = true
        runCurrent()
        assertEquals(listOf(true, false), shown)
    }

    @Test
    fun aPlaceFoundButNeverStoredLeavesNoRingTurning() = runTest {
        val looks = MutableStateFlow(looking)
        val shown = shown(looks, inUse = MutableStateFlow(false))
        looks.value = looking.ended(withPlace = true)
        advanceTimeBy(5_000)
        assertEquals(listOf(true, false), shown)
    }

    @Test
    fun aMissIsToldAtOnceAndSoIsTheNextLook() = runTest {
        val looks = MutableStateFlow(looking)
        val shown = shown(looks, inUse = MutableStateFlow(false))
        looks.value = missed
        runCurrent()
        assertEquals(listOf(true, false), shown)
        looks.value = missed.begun()
        runCurrent()
        assertEquals(listOf(true, false, true), shown)
    }
}

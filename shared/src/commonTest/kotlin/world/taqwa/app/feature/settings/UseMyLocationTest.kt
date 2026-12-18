package world.taqwa.app.feature.settings

import world.taqwa.app.domain.LocationSource
import world.taqwa.app.domain.LocationSource.GPS
import world.taqwa.app.domain.LocationSource.MANUAL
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
}

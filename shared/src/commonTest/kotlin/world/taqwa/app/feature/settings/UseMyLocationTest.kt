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
}

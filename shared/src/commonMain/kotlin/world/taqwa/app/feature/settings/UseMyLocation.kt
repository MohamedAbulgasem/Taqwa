package world.taqwa.app.feature.settings

import world.taqwa.app.domain.LocationSource
import world.taqwa.app.location.LocationPermission

/** What a tap on Settings › Location's "Use my location" switch does. */
internal enum class UseMyLocationTap {
    /** The permission, then a fix: the system's prompt where it can still show, the answer as it stands otherwise. */
    ASK_FOR_LOCATION,

    /** Off means "a city I pick myself": the city search, as the row below the switch. */
    CHOOSE_CITY,
}

/** The note under Settings › Location's privacy line. */
internal enum class LocationNote {
    NONE,

    /** location_denied_note, or location_denied_note_ios on the iPhone. */
    DENIED,
}

/**
 * Settings › Location's "Use my location": the switch, what a tap on it does, and the note (H6-2).
 *
 * The switch is on only while the place can follow the phone: Use my location chosen, with the grant held. A grant
 * that lapsed (Android's "Only this time" and its auto-revoke of an unused app, the iPhone's Allow Once) leaves the
 * source at GPS and the place frozen where it was, so there the switch reads off, the existing note says why, and a
 * tap asks for location again instead of opening the city search.
 */
internal data class UseMyLocation(val on: Boolean, val tap: UseMyLocationTap, val note: LocationNote)

/**
 * [source] is the stored choice; [permission] the screen's last read, null until one has answered. Before then the
 * switch shows the stored choice alone, as it always did, so nothing flickers at default settings.
 */
internal fun useMyLocation(source: LocationSource, permission: LocationPermission?): UseMyLocation {
    val granted = permission == null || permission == LocationPermission.GRANTED
    val on = source == LocationSource.GPS && granted
    val note = if (permission == LocationPermission.DENIED || (source == LocationSource.GPS && !granted)) {
        LocationNote.DENIED
    } else {
        LocationNote.NONE
    }
    return UseMyLocation(on = on, tap = if (on) UseMyLocationTap.CHOOSE_CITY else UseMyLocationTap.ASK_FOR_LOCATION, note = note)
}

/**
 * The permission the screen holds after its read on resume: the read, except that a refusal the system's dialog has
 * just reported stays while the read says only "not asked". Android's read cannot tell a refusal from a question
 * never put (it never answers DENIED), and the screen resumes right after the dialog's answer, so a plain read would
 * put the note away the moment it appeared. A grant read later replaces the refusal.
 */
internal fun rereadPermission(held: LocationPermission?, read: LocationPermission): LocationPermission =
    if (held == LocationPermission.DENIED && read == LocationPermission.NOT_REQUESTED) held else read

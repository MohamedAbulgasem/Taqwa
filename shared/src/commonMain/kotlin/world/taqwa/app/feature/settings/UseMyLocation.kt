package world.taqwa.app.feature.settings

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeoutOrNull
import world.taqwa.app.domain.LocationSource
import world.taqwa.app.location.LocationLook
import world.taqwa.app.location.LocationPermission
import kotlin.time.Duration.Companion.seconds

/** What a tap on Settings › Location's "Use my location" switch does. */
internal enum class UseMyLocationTap {
    /** The permission, then a fix: the system's prompt where it can still show, the answer as it stands otherwise. */
    ASK_FOR_LOCATION,

    /** Off means "a city I pick myself": the city search, as the row below the switch. */
    CHOOSE_CITY,

    /** The phone's own Location page, while Location is turned off; the permission is asked on the next tap. */
    OPEN_LOCATION_SETTINGS,

    /** Nothing, while the app looks for the phone's position: the last tap's answer is on its way (WP75). */
    NOTHING,
}

/** The line under the switch's card, about the look a tap asked for (WP75). */
internal enum class LookLine {
    NONE,

    /** location_looking, with a ring turning where the switch is, until the answer. */
    LOOKING,

    /** location_not_found, until the next tap or until the person leaves the screen. */
    NOT_FOUND,
}

/** The note under Settings › Location's privacy line. */
internal enum class LocationNote {
    NONE,

    /** location_denied_note, or location_denied_note_ios on the iPhone, with a link to Taqwa's page in the phone's settings under it ([UseMyLocation.appSettingsLink]). */
    DENIED,

    /** prayer_location_settings ("Turn on location in Settings"), a link to the phone's Location page. */
    LOCATION_OFF,
}

/**
 * Settings › Location's "Use my location": the switch, what a tap on it does, and the note (H6-2).
 *
 * The switch is on only while the place can follow the phone: Use my location chosen, with the grant held. A grant
 * that lapsed (Android's "Only this time" and its auto-revoke of an unused app, the iPhone's Allow Once) leaves the
 * source at GPS and the place frozen where it was, so there the switch reads off, the existing note says why, and a
 * tap asks for location again instead of opening the city search.
 *
 * With the phone's Location turned off (Android; WP30) no fix comes whatever the grant, so a tap that wants Use my
 * location opens the Location page instead, and under Use my location a link to that page says why the place stays
 * where it is. The note says what the tap does: the link while the tap opens the Location page, the denied note once
 * it asks for the permission. A refusal keeps the denied note.
 */
internal data class UseMyLocation(
    val on: Boolean,
    val tap: UseMyLocationTap,
    val note: LocationNote,
    val line: LookLine = LookLine.NONE,
) {
    /**
     * Under the denied note, a link to Taqwa's own page in the phone's settings (WP36). It goes where the denied note
     * is. On Android, after a permanent refusal (the system answers the switch's tap without a dialog), that page is
     * the only way back; on the iPhone, which never shows its prompt twice, it is the only way back after any refusal.
     * The link opens the phone's settings, never the system prompt (App Review 5.1.1(iv)). Not part of equality: it
     * follows [note].
     */
    val appSettingsLink: Boolean get() = note == LocationNote.DENIED
}

/**
 * [source] is the stored choice; [permission] the screen's last read, null until one has answered. Before then the
 * switch shows the stored choice alone, as it always did, so nothing flickers at default settings. [servicesOn] is
 * the phone's Location switch, always on for the iPhone, which reports Location Services off as a refusal.
 *
 * [look] is what the app is doing about the position, and [missesSeen] how many of its misses the person has been
 * told of or never waited for: those before the screen opened, and those before the last tap (WP75).
 */
internal fun useMyLocation(
    source: LocationSource,
    permission: LocationPermission?,
    servicesOn: Boolean = true,
    look: LocationLook = LocationLook(),
    missesSeen: Int = look.misses,
): UseMyLocation {
    val granted = permission == null || permission == LocationPermission.GRANTED
    val on = source == LocationSource.GPS && granted
    val missed = !look.looking && look.misses > missesSeen
    val tap = when {
        look.looking -> UseMyLocationTap.NOTHING
        // Where the line says "Try again", a tap does, under a switch that is already on too.
        on && !missed -> UseMyLocationTap.CHOOSE_CITY
        !servicesOn -> UseMyLocationTap.OPEN_LOCATION_SETTINGS
        else -> UseMyLocationTap.ASK_FOR_LOCATION
    }
    val note = when {
        permission == LocationPermission.DENIED -> LocationNote.DENIED
        source != LocationSource.GPS -> LocationNote.NONE
        !servicesOn -> LocationNote.LOCATION_OFF
        !granted -> LocationNote.DENIED
        else -> LocationNote.NONE
    }
    val line = when {
        look.looking -> LookLine.LOOKING
        // A refusal has its own note, which says what to do; trying again would not help.
        missed && note != LocationNote.DENIED -> LookLine.NOT_FOUND
        else -> LookLine.NONE
    }
    return UseMyLocation(on = on, tap = tap, note = note, line = line)
}

/** How long [shownLooks] waits for a place found to be in use: a store that fails leaves no ring turning. */
private val STORED_WITHIN = 2.seconds

/**
 * The app's [looks] as the screen shows them (WP75). One that found the place goes on until the place is [inUse], the
 * stored choice being the phone's position: App.kt stores it a moment after the look is over, and a switch that said
 * off between the ring and on would read as a failure.
 */
internal fun shownLooks(looks: StateFlow<LocationLook>, inUse: Flow<Boolean>): Flow<LocationLook> = flow {
    var shown = looks.value
    looks.collect { look ->
        if (shown.looking && look.found) withTimeoutOrNull(STORED_WITHIN) { inUse.first { it } }
        shown = look
        emit(look)
    }
}

/**
 * The permission the screen holds after its read on resume: the read, except that a refusal the system's dialog has
 * just reported stays while the read says only "not asked". Android's read cannot tell a refusal from a question
 * never put (it never answers DENIED), and the screen resumes right after the dialog's answer, so a plain read would
 * put the note away the moment it appeared. A grant read later replaces the refusal.
 */
internal fun rereadPermission(held: LocationPermission?, read: LocationPermission): LocationPermission =
    if (held == LocationPermission.DENIED && read == LocationPermission.NOT_REQUESTED) held else read

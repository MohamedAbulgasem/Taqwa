package world.taqwa.app.feature.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import org.jetbrains.compose.resources.stringResource
import world.taqwa.app.design.components.CardDivider
import world.taqwa.app.design.components.LocalReduceMotion
import world.taqwa.app.design.components.RowToggle
import world.taqwa.app.design.components.SettingsReveal
import world.taqwa.app.design.components.TaqwaRow
import world.taqwa.app.design.components.TaqwaTextLink
import world.taqwa.app.design.reduceMotion
import world.taqwa.app.domain.GeoLocation
import world.taqwa.app.domain.LocationSource
import world.taqwa.app.location.LocationPermission
import world.taqwa.app.location.LocationRepository
import world.taqwa.app.location.locationServicesOn
import world.taqwa.app.location.openLocationServicesSettings
import world.taqwa.app.location.rememberLocationPermissionRequester
import world.taqwa.app.notifications.openAppSettings
import world.taqwa.app.resources.Res
import world.taqwa.app.resources.location_choose_city_instead
import world.taqwa.app.resources.location_city
import world.taqwa.app.resources.location_country
import world.taqwa.app.resources.location_denied_note
import world.taqwa.app.resources.location_denied_note_ios
import world.taqwa.app.resources.location_in_use
import world.taqwa.app.resources.location_looking
import world.taqwa.app.resources.location_not_found
import world.taqwa.app.resources.location_privacy_note
import world.taqwa.app.resources.location_timezone
import world.taqwa.app.resources.location_use_my_location
import world.taqwa.app.resources.settings_location
import world.taqwa.app.resources.prayer_current_location
import world.taqwa.app.resources.prayer_location_settings
import world.taqwa.app.resources.prayer_location_settings_ios
import world.taqwa.app.settings.ZoneIds
import world.taqwa.app.widget.isIosPlatform

/**
 * The timezone is on screen deliberately: when prayer times look wrong by a whole hour, a city
 * whose IANA zone does not match where the user actually is, is almost always the reason, and it
 * is invisible everywhere else in the app.
 */
@Composable
fun LocationSettingsScreen(
    location: GeoLocation?,
    /**
     * The city's name in the interface language, resolved once in `App.kt` and passed down so
     * this screen and the Settings row it is reached from can never disagree. Null when there is
     * no location, or none whose city the bundle knows a name for.
     */
    cityName: String?,
    locationSource: LocationSource,
    locationRepository: LocationRepository,
    onLocationPermission: (LocationPermission) -> Unit,
    onChooseCity: () -> Unit,
    onBack: () -> Unit,
    onOpenAppSettings: () -> Unit = ::openAppSettings,
) {
    // Read on every return to the screen, not only when the place changes (H6-2): a grant lapses while Taqwa is
    // away and comes back from the system's settings, and the switch and the note follow it. Null until the first
    // read has answered. The phone's Location switch with it (WP30), taken as on until then.
    var permission by remember { mutableStateOf<LocationPermission?>(null) }
    var servicesOn by remember { mutableStateOf(true) }
    // What the app is doing about the position (WP75), held by the app and not by this screen, so a look still under
    // way is told on return. Its misses are told as this visit sees them, until the next tap.
    val followsThePhone by rememberUpdatedState(locationSource == LocationSource.GPS)
    val look by remember(locationRepository) { shownLooks(locationRepository.look, inUse = snapshotFlow { followsThePhone }) }
        .collectAsState(locationRepository.look.value)
    var missesSeen by remember { mutableIntStateOf(look.misses) }
    val lifecycleOwner = LocalLifecycleOwner.current
    // And as a look ends: Location may have been turned off while the app looked.
    LaunchedEffect(location, look, lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val read = locationRepository.permission()
            servicesOn = locationServicesOn()
            permission = rereadPermission(permission, read)
        }
    }

    val requestLocation = rememberLocationPermissionRequester(locationRepository) { granted ->
        // The tap puts the last miss away: as it is answered, so the two lines change places in one frame.
        missesSeen = look.misses
        permission = granted
        onLocationPermission(granted)
    }
    val useMyLocation = useMyLocation(locationSource, permission, servicesOn, look, missesSeen)

    SettingsScaffold(stringResource(Res.string.settings_location), onBack) {
        CompositionLocalProvider(LocalReduceMotion provides remember { reduceMotion() }) {
            val looking = stringResource(Res.string.location_looking)
            SettingsCard {
                TaqwaRow(
                    stringResource(Res.string.location_use_my_location),
                    // Read from the stored preference, not guessed from the location: a fix taken
                    // near a bundled city carries that city's name too, which is why the old
                    // guess ("no city name means GPS") read OFF for almost everyone who had it on.
                    // And on only while the grant is held ([useMyLocation]).
                    toggle = RowToggle(useMyLocation.on, busy = looking.takeIf { useMyLocation.line == LookLine.LOOKING }) {
                        // There is always a location in force, so switching off is not "no
                        // location" — it is "a city I pick myself", which is the same
                        // destination as the row below. The source flips to MANUAL only when a
                        // city is actually picked, so backing out of the search leaves this on.
                        when (useMyLocation.tap) {
                            UseMyLocationTap.ASK_FOR_LOCATION -> requestLocation()
                            UseMyLocationTap.OPEN_LOCATION_SETTINGS -> {
                                missesSeen = look.misses
                                openLocationServicesSettings()
                            }
                            UseMyLocationTap.CHOOSE_CITY -> onChooseCity()
                            UseMyLocationTap.NOTHING -> Unit
                        }
                    },
                )
            }
            LookNote(looking, visible = useMyLocation.line == LookLine.LOOKING)
            LookNote(stringResource(Res.string.location_not_found), visible = useMyLocation.line == LookLine.NOT_FOUND)
        }

        Spacer(Modifier.height(28.dp))
        SectionLabel(stringResource(Res.string.location_in_use))
        SettingsCard {
            // An em dash for "nothing yet" rather than a translated word: it reads the same in
            // both languages, and a country code or an IANA id is never translated either.
            TaqwaRow(
                stringResource(Res.string.location_city),
                value = cityName ?: stringResource(Res.string.prayer_current_location),
            )
            CardDivider()
            TaqwaRow(stringResource(Res.string.location_country), value = location?.countryCode ?: "-")
            CardDivider()
            // The zone the times are on, under the name it was picked by: Kyiv is named
            // Europe/Kyiv where an old phone draws it in Europe/Kiev, but a zone the phone has no
            // name for at all is named as the phone's own, the clock its times are actually on.
            TaqwaRow(
                stringResource(Res.string.location_timezone),
                value = location?.let { ZoneIds.named(inUse = it.timeZoneId, picked = it.pickedTimeZoneId) } ?: "-",
            )
        }

        Spacer(Modifier.height(16.dp))
        SettingsCard {
            TaqwaRow(stringResource(Res.string.location_choose_city_instead), onClick = onChooseCity)
        }

        Spacer(Modifier.height(16.dp))
        SettingsNote(stringResource(Res.string.location_privacy_note))

        when (useMyLocation.note) {
            LocationNote.DENIED -> {
                Spacer(Modifier.height(12.dp))
                // Each phone's own word for the setting it sends the reader to (see the _ios strings).
                SettingsNote(stringResource(if (isIosPlatform) Res.string.location_denied_note_ios else Res.string.location_denied_note))
            }
            LocationNote.LOCATION_OFF -> {
                Spacer(Modifier.height(12.dp))
                // The Prayer screen's link, to the page where Location is turned on (Android only, see useMyLocation).
                TaqwaTextLink(
                    stringResource(if (isIosPlatform) Res.string.prayer_location_settings_ios else Res.string.prayer_location_settings),
                    ::openLocationServicesSettings,
                )
            }
            LocationNote.NONE -> Unit
        }
        if (useMyLocation.appSettingsLink) {
            Spacer(Modifier.height(4.dp))
            // The Prayer screen's link and destination: to the settings, never to the prompt (5.1.1(iv)).
            TaqwaTextLink(
                stringResource(if (isIosPlatform) Res.string.prayer_location_settings_ios else Res.string.prayer_location_settings),
                onOpenAppSettings,
            )
        }
    }
}

/**
 * One of the two lines about a look, under the switch's card while [visible] (WP75). Each sentence is a node of its own
 * that comes and goes, polite and holding its words, so a screen reader says it once, as it comes: TalkBack passes over
 * words that change inside a live node, and CMP's iOS mediator announces a live region from the node's own label.
 */
@Composable
private fun LookNote(text: String, visible: Boolean) {
    SettingsReveal(visible) {
        Column(Modifier.padding(top = 10.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
            SettingsNote(text)
        }
    }
}

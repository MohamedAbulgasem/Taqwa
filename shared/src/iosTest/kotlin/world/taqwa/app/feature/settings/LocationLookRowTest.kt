package world.taqwa.app.feature.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import world.taqwa.app.city.CityRepository
import world.taqwa.app.design.LightColors
import world.taqwa.app.design.LocalTaqwaColors
import world.taqwa.app.domain.GeoLocation
import world.taqwa.app.domain.LocationSource
import world.taqwa.app.location.LocationPermission
import world.taqwa.app.location.LocationProvider
import world.taqwa.app.location.LocationRepository
import world.taqwa.app.resources.Res
import world.taqwa.app.resources.location_denied_note_ios
import world.taqwa.app.resources.location_looking
import world.taqwa.app.resources.location_not_found
import world.taqwa.app.resources.location_use_my_location
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Settings › Location says what "Use my location" is doing (WP75): from the tap until the answer the row is busy and
 * one line under the card says the app is looking; where no position came, the line says so until the next tap or
 * until the screen is left. [UseMyLocationTest] holds the rules; this holds what the screen does with them.
 */
@OptIn(ExperimentalTestApi::class)
class LocationLookRowTest {

    /** A phone whose position comes when the test says, or never does. */
    private class Phone(var permission: LocationPermission = LocationPermission.GRANTED) : LocationProvider {
        var asked = 0
        var looks = 0
        private var fix = CompletableDeferred<Pair<Double, Double>?>()
        override suspend fun permission() = permission
        override suspend fun requestPermission(): LocationPermission {
            asked += 1
            return permission
        }
        override suspend fun currentCoordinates(): Pair<Double, Double>? {
            looks += 1
            return fix.await()
        }
        override suspend fun lastKnownCoordinates(): Pair<Double, Double>? = null
        fun answers(position: Pair<Double, Double>?) {
            val waiting = fix
            fix = CompletableDeferred()
            waiting.complete(position)
        }
    }

    /** In front, so the screen's read on resume runs. */
    private class InFront : LifecycleOwner {
        private val registry = LifecycleRegistry.createUnsafe(this)
        init { registry.currentState = Lifecycle.State.RESUMED }
        override val lifecycle: Lifecycle get() = registry
    }

    private val london = 51.5 to -0.12
    private val cities = CityRepository(
        loadCsv = {
            """
            id,name,region,country,countryCode,lat,lon,tz
            2643743,London,England,United Kingdom,GB,51.50853,-0.12574,Europe/London
            """.trimIndent()
        },
    )

    private val phone = Phone()
    private val repository = LocationRepository(phone)
    private var shown by mutableStateOf(true)

    /** The choice, being written to disk: complete, unless a test holds it back. */
    private var stored = CompletableDeferred(Unit)

    /**
     * The screen as App.kt and SettingsRoutes.kt wire it: a grant starts a look in the app's own scope, which outlives
     * the screen, and a place found is stored, then the choice. Not TaqwaTheme: its system-bar effects crash the
     * simulator test process.
     */
    @Composable
    private fun App(chosen: LocationSource = LocationSource.MANUAL) {
        val scope = rememberCoroutineScope()
        val inFront = remember { InFront() }
        var source by remember { mutableStateOf(chosen) }
        var place by remember { mutableStateOf<GeoLocation?>(null) }
        CompositionLocalProvider(LocalTaqwaColors provides LightColors, LocalLifecycleOwner provides inFront) {
            if (shown) {
                LocationSettingsScreen(
                    location = place,
                    cityName = place?.cityName,
                    locationSource = source,
                    locationRepository = repository,
                    onLocationPermission = { answer ->
                        if (answer == LocationPermission.GRANTED) {
                            scope.launch {
                                repository.resolveGpsLocation(cities)?.let {
                                    place = it
                                    stored.await()
                                    source = LocationSource.GPS
                                }
                            }
                        }
                    },
                    onChooseCity = {},
                    onBack = {},
                    onOpenAppSettings = {},
                )
            }
        }
    }

    private suspend fun ComposeUiTest.row() = onNodeWithText(getString(Res.string.location_use_my_location))

    /** A finger on the drawn switch, or on the ring where it was: the middle of the 48 dp at the row's end. */
    private suspend fun ComposeUiTest.tapTheSwitch() {
        row().performTouchInput { click(Offset(width - (16 + 24).dp.toPx(), centerY)) }
        waitForIdle()
    }

    private suspend fun ComposeUiTest.waitForLine(line: StringResource) {
        val words = getString(line)
        waitUntil(words, timeoutMillis = 5_000) { onAllNodesWithText(words).fetchSemanticsNodes().size == 1 }
    }

    private suspend fun ComposeUiTest.waitForNoLine() {
        val lines = listOf(getString(Res.string.location_looking), getString(Res.string.location_not_found))
        waitUntil("no line", timeoutMillis = 5_000) {
            lines.all { onAllNodesWithText(it).fetchSemanticsNodes().isEmpty() }
        }
    }

    private val busy =
        SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo, ProgressBarRangeInfo.Indeterminate)
    private val live = SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite)

    @Test
    fun fromTheTapUntilTheAnswerTheRowIsBusyAndOneLineSaysSo() = runComposeUiTest {
        setContent { App() }
        waitForIdle()
        row().assertIsOff()
        onAllNodes(busy).assertCountEquals(0)
        onAllNodes(live).assertCountEquals(0)
        tapTheSwitch()
        waitForLine(Res.string.location_looking)
        assertEquals(1, phone.looks)
        onAllNodes(busy and hasText(getString(Res.string.location_use_my_location))).assertCountEquals(1)
        // One polite live region that holds the words, so a screen reader says them once as they come.
        onAllNodes(live).assertCountEquals(1)
        onAllNodes(live and hasText(getString(Res.string.location_looking))).assertCountEquals(1)
    }

    @Test
    fun aSecondTapWhileItLooksAsksNothing() = runComposeUiTest {
        setContent { App() }
        waitForIdle()
        tapTheSwitch()
        waitForLine(Res.string.location_looking)
        tapTheSwitch()
        tapTheSwitch()
        assertEquals(1, phone.asked)
        assertEquals(1, phone.looks)
        waitForLine(Res.string.location_looking)
    }

    @Test
    fun aPositionFoundTurnsTheSwitchOnAndPutsTheLineAway() = runComposeUiTest {
        setContent { App() }
        waitForIdle()
        tapTheSwitch()
        waitForLine(Res.string.location_looking)
        phone.answers(london)
        waitForNoLine()
        row().assertIsOn()
        onAllNodes(busy).assertCountEquals(0)
        onNodeWithText("London", substring = true).assertExists()
    }

    @Test
    fun theRingGivesWayToASwitchThatIsOnAndNeverSaysOffBetween() = runComposeUiTest {
        stored = CompletableDeferred()
        setContent { App() }
        waitForIdle()
        tapTheSwitch()
        waitForLine(Res.string.location_looking)
        phone.answers(london)
        // Found, and shown below, but App.kt is still storing the choice.
        waitUntil("the city", timeoutMillis = 5_000) { onAllNodesWithText("London", substring = true).fetchSemanticsNodes().isNotEmpty() }
        onAllNodes(busy).assertCountEquals(1)
        waitForLine(Res.string.location_looking)
        stored.complete(Unit)
        waitForNoLine()
        onAllNodes(busy).assertCountEquals(0)
        row().assertIsOn()
    }

    @Test
    fun noPositionSaysSoUntilTheNextTap() = runComposeUiTest {
        setContent { App() }
        waitForIdle()
        tapTheSwitch()
        waitForLine(Res.string.location_looking)
        phone.answers(null)
        waitForLine(Res.string.location_not_found)
        waitUntil("the first line is gone", timeoutMillis = 5_000) { onAllNodes(live).fetchSemanticsNodes().size == 1 }
        onAllNodes(live and hasText(getString(Res.string.location_not_found))).assertCountEquals(1)
        onAllNodes(busy).assertCountEquals(0)
        row().assertIsOff()
        // "Try again": the switch looks once more, and only that look speaks.
        tapTheSwitch()
        waitForLine(Res.string.location_looking)
        waitUntil("the old line is gone", timeoutMillis = 5_000) { onAllNodes(live).fetchSemanticsNodes().size == 1 }
        assertEquals(2, phone.looks)
        phone.answers(london)
        waitForNoLine()
        row().assertIsOn()
    }

    @Test
    fun leftAndOpenedAgainWhileItStillLooksTheScreenSaysSo() = runComposeUiTest {
        setContent { App() }
        waitForIdle()
        tapTheSwitch()
        waitForLine(Res.string.location_looking)
        shown = false
        waitForNoLine()
        shown = true
        waitForLine(Res.string.location_looking)
        onAllNodes(busy).assertCountEquals(1)
        tapTheSwitch()
        assertEquals(1, phone.looks)
        phone.answers(null)
        waitForLine(Res.string.location_not_found)
    }

    @Test
    fun aMissIsNotToldAgainOnTheNextVisit() = runComposeUiTest {
        setContent { App() }
        waitForIdle()
        tapTheSwitch()
        waitForLine(Res.string.location_looking)
        phone.answers(null)
        waitForLine(Res.string.location_not_found)
        shown = false
        waitForNoLine()
        shown = true
        waitForIdle()
        waitForNoLine()
        row().assertIsOff()
    }

    @Test
    fun aRefusalKeepsItsNoteAndNoLineComes() = runComposeUiTest {
        phone.permission = LocationPermission.DENIED
        setContent { App() }
        val note = getString(Res.string.location_denied_note_ios)
        waitUntil("the denied note", timeoutMillis = 5_000) { onAllNodesWithText(note).fetchSemanticsNodes().size == 1 }
        tapTheSwitch()
        assertEquals(1, phone.asked)
        assertEquals(0, phone.looks)
        onAllNodesWithText(note).assertCountEquals(1)
        waitForNoLine()
        // Refused while the app looked, in the phone's settings: the note comes, and "Try again" does not.
        phone.permission = LocationPermission.GRANTED
        tapTheSwitch()
        waitForLine(Res.string.location_looking)
        onAllNodesWithText(note).assertCountEquals(0)
        phone.permission = LocationPermission.DENIED
        phone.answers(null)
        waitUntil("the denied note", timeoutMillis = 5_000) { onAllNodesWithText(note).fetchSemanticsNodes().size == 1 }
        waitForNoLine()
    }
}

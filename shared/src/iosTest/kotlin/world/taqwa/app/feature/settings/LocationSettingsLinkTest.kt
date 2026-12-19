package world.taqwa.app.feature.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import org.jetbrains.compose.resources.getString
import world.taqwa.app.design.LightColors
import world.taqwa.app.design.LocalTaqwaColors
import world.taqwa.app.domain.LocationSource
import world.taqwa.app.location.LocationPermission
import world.taqwa.app.location.LocationProvider
import world.taqwa.app.location.LocationRepository
import world.taqwa.app.resources.Res
import world.taqwa.app.resources.location_denied_note_ios
import world.taqwa.app.resources.prayer_location_settings_ios
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Settings › Location after a refusal (WP36): the denied note, and under it a link to Taqwa's own page in the
 * phone's settings, since the iPhone never shows its prompt twice. It runs on the iOS simulator, where Location
 * Services is always taken as on, so the link's text is the one link and WP30's is never there.
 */
@OptIn(ExperimentalTestApi::class)
class LocationSettingsLinkTest {

    private class Answering(private val answer: LocationPermission) : LocationProvider {
        override suspend fun permission() = answer
        override suspend fun requestPermission() = answer
        override suspend fun currentCoordinates(): Pair<Double, Double>? = null
        override suspend fun lastKnownCoordinates(): Pair<Double, Double>? = null
    }

    /** In front, so the screen's read on resume runs. */
    private class InFront : LifecycleOwner {
        private val registry = LifecycleRegistry.createUnsafe(this)
        init { registry.currentState = Lifecycle.State.RESUMED }
        override val lifecycle: Lifecycle get() = registry
    }

    /** Not TaqwaTheme: its system-bar effects crash the simulator test process. */
    @Composable
    private fun Screen(source: LocationSource, answer: LocationPermission, onOpenAppSettings: () -> Unit) {
        val inFront = remember { InFront() }
        CompositionLocalProvider(LocalTaqwaColors provides LightColors, LocalLifecycleOwner provides inFront) {
            LocationSettingsScreen(
                location = null,
                cityName = null,
                locationSource = source,
                locationRepository = LocationRepository(Answering(answer)),
                onLocationPermission = {},
                onChooseCity = {},
                onBack = {},
                onOpenAppSettings = onOpenAppSettings,
            )
        }
    }

    @Test
    fun aRefusalUnderAChosenCityShowsTheLinkUnderTheNote() = runComposeUiTest {
        var opened = 0
        setContent { Screen(LocationSource.MANUAL, LocationPermission.DENIED) { opened++ } }
        val note = getString(Res.string.location_denied_note_ios)
        val link = getString(Res.string.prayer_location_settings_ios)
        waitUntil("the denied note", timeoutMillis = 5_000) {
            onAllNodesWithText(note).fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithText(link).performScrollTo().assertIsDisplayed()
        val noteBottom = onNodeWithText(note).getUnclippedBoundsInRoot().bottom
        val linkTop = onNodeWithText(link).getUnclippedBoundsInRoot().top
        assertTrue(linkTop >= noteBottom, "the link ($linkTop) sits at or below the note's bottom ($noteBottom)")
        onNodeWithText(link).performClick()
        waitForIdle()
        assertEquals(1, opened)
    }

    @Test
    fun aRefusalUnderUseMyLocationShowsTheLinkToo() = runComposeUiTest {
        setContent { Screen(LocationSource.GPS, LocationPermission.DENIED) {} }
        val note = getString(Res.string.location_denied_note_ios)
        val link = getString(Res.string.prayer_location_settings_ios)
        waitUntil("the denied note", timeoutMillis = 5_000) {
            onAllNodesWithText(note).fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithText(link).performScrollTo().assertIsDisplayed()
        val noteBottom = onNodeWithText(note).getUnclippedBoundsInRoot().bottom
        val linkTop = onNodeWithText(link).getUnclippedBoundsInRoot().top
        assertTrue(linkTop >= noteBottom, "the link ($linkTop) sits at or below the note's bottom ($noteBottom)")
    }

    @Test
    fun withTheGrantHeldThereIsNoLink() = runComposeUiTest {
        setContent { Screen(LocationSource.GPS, LocationPermission.GRANTED) {} }
        waitForIdle()
        onAllNodesWithText(getString(Res.string.prayer_location_settings_ios)).assertCountEquals(0)
        onAllNodesWithText(getString(Res.string.location_denied_note_ios)).assertCountEquals(0)
    }

    @Test
    fun aChosenCityNeverRefusedHasNoLink() = runComposeUiTest {
        setContent { Screen(LocationSource.MANUAL, LocationPermission.NOT_REQUESTED) {} }
        waitForIdle()
        onAllNodesWithText(getString(Res.string.prayer_location_settings_ios)).assertCountEquals(0)
        onAllNodesWithText(getString(Res.string.location_denied_note_ios)).assertCountEquals(0)
    }
}

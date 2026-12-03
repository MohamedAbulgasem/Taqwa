package world.taqwa.app.crash

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import world.taqwa.app.widget.iosWidgetPlacementHook

/**
 * The iPhone's widget line, from the same hook the Widgets screen asks (`iOSApp.swift`'s
 * WidgetCenter.getCurrentConfigurations): each widget by its name and its family. The iPhone has
 * no home screen app to name and no Glance, so no error.
 */
class WidgetStateIosTest {
    private val now = Instant.parse("2026-11-29T18:00:00Z")

    @AfterTest
    fun clearHook() {
        iosWidgetPlacementHook = null
    }

    private fun answering(widgets: List<String>?) {
        iosWidgetPlacementHook = { completion -> completion(widgets) }
    }

    @Test
    fun `each placed widget is its name and its family in a fixed order`() = runTest {
        answering(
            listOf(
                "TaqwaLockScreenWidget accessoryRectangular",
                "TaqwaAyahWidget systemLarge",
                "TaqwaHomeWidget systemMedium",
                "TaqwaHomeWidget systemSmall",
                "TaqwaLockScreenWidget accessoryCircular",
            ),
        )
        val state = widgetState()
        assertEquals(
            WidgetState(
                listOf(
                    PlacedWidget("prayer", family = "small"),
                    PlacedWidget("prayer", family = "medium"),
                    PlacedWidget("ayah", family = "large"),
                    PlacedWidget("lock", family = "circular"),
                    PlacedWidget("lock", family = "rectangular"),
                ),
            ),
            state,
        )
        assertEquals(
            listOf("widgets: prayer small, prayer medium, ayah large, lock circular, lock rectangular"),
            widgetDiagnosticsOrNone(now) { widgetState() },
        )
    }

    @Test
    fun `no widget placed is none`() = runTest {
        answering(emptyList())
        assertEquals(WidgetState(emptyList()), widgetState())
        assertEquals(listOf("widgets: none"), widgetDiagnosticsOrNone(now) { widgetState() })
    }

    @Test
    fun `a kind or family this build does not know is printed as WidgetKit names it`() = runTest {
        answering(listOf("TaqwaFutureWidget systemExtraLargePortrait", "TaqwaHomeWidget", "TaqwaAyahWidget WidgetFamily.systemMedium"))
        assertEquals(
            WidgetState(
                listOf(
                    PlacedWidget("prayer"),
                    PlacedWidget("ayah", family = "medium"),
                    PlacedWidget("TaqwaFutureWidget", family = "extraLargePortrait"),
                ),
            ),
            widgetState(),
        )
    }

    @Test
    fun `a WidgetKit failure prints nothing`() = runTest {
        answering(null)
        assertNull(widgetState())
        assertEquals(emptyList(), widgetDiagnosticsOrNone(now) { widgetState() })
    }

    @Test
    fun `no hook installed prints nothing`() = runTest {
        iosWidgetPlacementHook = null
        assertNull(widgetState())
        assertEquals(emptyList(), widgetDiagnosticsOrNone(now) { widgetState() })
    }

    @Test
    fun `a hook that throws prints nothing`() = runTest {
        iosWidgetPlacementHook = { error("WidgetCenter unavailable") }
        assertEquals(emptyList(), widgetDiagnosticsOrNone(now) { widgetState() })
    }

    /** On the test's virtual clock, so the waits cost nothing. */
    @Test
    fun `an answer slower than a second prints nothing and one inside it is printed`() = runTest {
        iosWidgetPlacementHook = { completion ->
            backgroundScope.launch {
                delay(1_500)
                completion(listOf("TaqwaHomeWidget systemSmall"))
            }
        }
        assertEquals(emptyList(), widgetDiagnosticsOrNone(now) { widgetState() })
        iosWidgetPlacementHook = { completion ->
            backgroundScope.launch {
                delay(800)
                completion(listOf("TaqwaHomeWidget systemSmall"))
            }
        }
        assertEquals(listOf("widgets: prayer small"), widgetDiagnosticsOrNone(now) { widgetState() })
    }

    @Test
    fun `a second answer from WidgetKit is ignored`() = runTest {
        iosWidgetPlacementHook = { completion ->
            completion(listOf("TaqwaAyahWidget systemMedium"))
            completion(null)
        }
        assertEquals(WidgetState(listOf(PlacedWidget("ayah", family = "medium"))), widgetState())
    }
}

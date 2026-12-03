package world.taqwa.app.feature.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jetbrains.compose.resources.getString
import world.taqwa.app.design.LocalTaqwaColors
import world.taqwa.app.design.TaqwaText
import world.taqwa.app.design.TaqwaThemeBody
import world.taqwa.app.design.components.TaqwaPrimaryButton
import world.taqwa.app.design.components.TaqwaTextLink
import world.taqwa.app.design.contentWidth
import world.taqwa.app.resources.Res
import world.taqwa.app.resources.onboarding_widget_cta_add
import world.taqwa.app.resources.onboarding_widget_secondary
import world.taqwa.app.widget.PinnableWidget
import world.taqwa.app.widget.WidgetAddPath
import world.taqwa.app.widget.WidgetPinRequester
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Onboarding's scroll (accessibility round 2, the owner's answer 7: a scroll that moves only where
 * the content overflows, with no overscroll, that acts only where the buttons are cut today).
 *
 * Wherever a page's buttons fit, the page is today's, pixel for pixel against [TodaysPage], a copy of
 * the page as it was, given the same copy and buttons in a composition of its own: upright and
 * sideways, at 100 % and above, with the copy that fits and the copy that scrolls on its own above
 * buttons that stay. Where the buttons alone are taller than the screen they were cut, and there the
 * whole page scrolls to them.
 */
@OptIn(ExperimentalTestApi::class)
class OnboardingPageScrollTest {

    /**
     * The page as it was before the round, copied whole: the copy and the dots scroll on their own
     * when they overflow, with the platform's overscroll, and the buttons sit under them, cut when
     * they are taller than the screen.
     */
    @Composable
    private fun TodaysPage(
        dots: @Composable () -> Unit,
        copy: @Composable ColumnScope.() -> Unit,
        belowDots: @Composable ColumnScope.() -> Unit = {},
        actions: @Composable ColumnScope.() -> Unit,
    ) {
        val colors = LocalTaqwaColors.current
        Box(
            Modifier
                .fillMaxSize()
                .background(colors.background)
                .windowInsetsPadding(WindowInsets.safeDrawing),
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .contentWidth()
                    .padding(horizontal = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                    val scroll = rememberScrollState()
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .verticalScroll(scroll, enabled = scroll.canScrollForward || scroll.canScrollBackward)
                            .heightIn(min = maxHeight),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Spacer(Modifier.weight(1f))
                        copy()
                        Spacer(Modifier.weight(1f))
                        Spacer(Modifier.height(24.dp))
                        dots()
                        Spacer(Modifier.height(20.dp))
                        belowDots()
                    }
                }
                actions()
                Spacer(Modifier.height(12.dp))
            }
        }
    }

    /** A page's parts as onboarding draws them: a mark, a headline and a sentence; dots; buttons. */
    private class Parts(val link: Boolean, val steps: Boolean)

    private val copy: @Composable ColumnScope.() -> Unit = {
        MihrabMark()
        Spacer(Modifier.height(28.dp))
        Text(
            HEADLINE,
            style = TaqwaText.screenTitle.copy(fontSize = 30.sp),
            color = LocalTaqwaColors.current.textPrimary,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            BODY,
            style = TaqwaText.caption.copy(fontSize = 16.sp),
            color = LocalTaqwaColors.current.textSecondary,
            textAlign = TextAlign.Center,
        )
    }

    private val dots: @Composable () -> Unit = {
        Box(Modifier.size(width = 52.dp, height = 6.dp).background(LocalTaqwaColors.current.accent))
    }

    private fun below(parts: Parts): @Composable ColumnScope.() -> Unit = {
        if (parts.steps) {
            Text(STEPS, style = TaqwaText.caption.copy(fontSize = 16.sp), textAlign = TextAlign.Center)
            Spacer(Modifier.height(20.dp))
        }
    }

    /** The buttons as a page gave them before: a lone button carried the room for a link itself. */
    private fun todaysActions(parts: Parts): @Composable ColumnScope.() -> Unit = {
        TaqwaPrimaryButton(BUTTON, onClick = {})
        if (parts.link) TaqwaTextLink(LINK, onClick = {}) else Spacer(Modifier.height(44.dp))
    }

    private fun actions(parts: Parts): @Composable ColumnScope.() -> Unit = {
        TaqwaPrimaryButton(BUTTON, onClick = {})
        if (parts.link) TaqwaTextLink(LINK, onClick = {})
    }

    @Composable
    private fun Now(parts: Parts) =
        OnboardingPage(dots, copy, below(parts), roomForLink = if (parts.link) 0.dp else 44.dp, actions = actions(parts))

    @Composable
    private fun Before(parts: Parts) = TodaysPage(dots, copy, below(parts), todaysActions(parts))

    private fun ComposeUiTest.scene(width: Float, height: Float, fontScale: Float, page: @Composable () -> Unit) {
        setContent {
            val window = LocalDensity.current
            // Not TaqwaTheme: its system-bar effect crashes the simulator test process.
            TaqwaThemeBody(dark = false) {
                CompositionLocalProvider(LocalDensity provides Density(window.density, fontScale)) {
                    Box(Modifier.size(width.dp, height.dp).testTag(SCREEN)) { page() }
                }
            }
        }
        waitForIdle()
    }

    private fun picture(width: Float, height: Float, fontScale: Float, page: @Composable () -> Unit): ImageBitmap {
        lateinit var image: ImageBitmap
        runComposeUiTest {
            scene(width, height, fontScale, page)
            image = onNodeWithTag(SCREEN).captureToImage()
        }
        return image
    }

    private fun differences(a: ImageBitmap, b: ImageBitmap): String? {
        if (a.width != b.width || a.height != b.height) return "${a.width} x ${a.height} against ${b.width} x ${b.height}"
        val pa = a.toPixelMap()
        val pb = b.toPixelMap()
        var count = 0
        for (y in 0 until a.height) for (x in 0 until a.width) if (pa[x, y] != pb[x, y]) count++
        return if (count == 0) null else "$count pixels differ"
    }

    private fun ComposeUiTest.box(text: String): DpRect = onNodeWithText(text).getUnclippedBoundsInRoot()

    private fun ComposeUiTest.screen(): DpRect = onNodeWithTag(SCREEN).getUnclippedBoundsInRoot()

    private fun ComposeUiTest.scrollsThatMove() =
        onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange), useUnmergedTree = true)
            .fetchSemanticsNodes()
            .filter { (it.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)?.maxValue?.invoke() ?: 0f) > 0f }

    /** The least height of each control: a button's, a link's. */
    private fun least(control: String) = if (control == LINK) 44.dp else 48.dp

    /** Page sizes where the buttons fit with room for the copy: upright phones and short phones sideways, 100 % to 200 %. */
    private val fitting = listOf(
        Triple(400f, 800f, 1f), Triple(400f, 800f, 2f), Triple(360f, 640f, 1f), Triple(360f, 640f, 2f),
        Triple(760f, 408f, 1f), Triple(760f, 360f, 1f), Triple(760f, 300f, 1f), Triple(760f, 360f, 1.3f),
        Triple(640f, 320f, 2f),
    )

    private val kinds = listOf(Parts(link = false, steps = false), Parts(link = true, steps = false), Parts(link = false, steps = true))

    /**
     * The page is today's wherever its buttons fit: with room for the copy, and where the buttons
     * fit and only the empty room under them is squeezed (a lone button in 70 dp, two in 100 dp),
     * where the page as it was showed the buttons whole and no copy.
     */
    @Test
    fun whereTheButtonsFitThePageIsTodaysPixelForPixel() {
        val failures = mutableListOf<String>()
        val squeezed = listOf(
            Triple(760f, 70f, 1f) to Parts(link = false, steps = false),
            Triple(760f, 100f, 1f) to Parts(link = true, steps = false),
        )
        val cases = fitting.flatMap { size -> kinds.map { size to it } } + squeezed
        for ((size, parts) in cases) {
            val (width, height, fontScale) = size
            val now = picture(width, height, fontScale) { Now(parts) }
            val before = picture(width, height, fontScale) { Before(parts) }
            differences(now, before)?.let { failures += "$width x $height at ${fontScale}x, link ${parts.link}, steps ${parts.steps}: $it" }
        }
        assertTrue(failures.isEmpty(), failures.joinToString("\n"))
    }

    /** Where they fit, the buttons are whole and on screen without a scroll, and nothing but the copy can scroll. */
    @Test
    fun whereTheButtonsFitTheyStayWholeAtTheFootAndOnlyTheCopyScrolls() {
        for ((width, height, fontScale) in fitting) for (parts in kinds) runComposeUiTest {
            scene(width, height, fontScale) { Now(parts) }
            val what = "$width x $height at ${fontScale}x, link ${parts.link}, steps ${parts.steps}"
            val screen = screen()
            for (control in listOfNotNull(BUTTON, LINK.takeIf { parts.link })) {
                val box = box(control)
                assertTrue(box.top >= screen.top && box.bottom <= screen.bottom, "$what: $control at $box, screen $screen")
                assertTrue(box.bottom - box.top >= least(control), "$what: $control squeezed to $box")
            }
            val scrolls = scrollsThatMove().size
            assertTrue(scrolls <= 1, "$what: more than the copy scrolls")
            // The copy can be read: on screen, or scrolled to where it overflows.
            if (scrolls == 1) onNodeWithText(HEADLINE).performScrollTo()
            onNodeWithText(HEADLINE).assertIsDisplayed()
        }
    }

    /** A drag on a page that fits moves nothing: there is nothing to scroll and no overscroll. */
    @Test
    fun aDragOnAPageThatFitsMovesNothing() {
        val parts = Parts(link = true, steps = false)
        for ((width, height) in listOf(400f to 800f, 360f to 640f)) runComposeUiTest {
            scene(width, height, 1f) { Now(parts) }
            assertEquals(0, scrollsThatMove().size, "$width x $height: something can scroll")
            val before = listOf(box(HEADLINE), box(BODY), box(BUTTON), box(LINK))
            onNodeWithTag(SCREEN).performTouchInput { swipeUp() }
            waitForIdle()
            assertEquals(before, listOf(box(HEADLINE), box(BODY), box(BUTTON), box(LINK)), "$width x $height: a drag up moved the page")
            onNodeWithTag(SCREEN).performTouchInput { swipeDown() }
            waitForIdle()
            assertEquals(before, listOf(box(HEADLINE), box(BODY), box(BUTTON), box(LINK)), "$width x $height: a drag down moved the page")
        }
    }

    /**
     * Whether the page as it was cut one of its buttons at this size: drew it shorter than it asks
     * to be (its height in a page tall enough for everything), or past the screen's foot.
     */
    private fun cutToday(width: Float, height: Float, fontScale: Float, parts: Parts): Boolean {
        val controls = listOfNotNull(BUTTON, LINK.takeIf { parts.link })
        val asked = mutableMapOf<String, Float>()
        runComposeUiTest {
            scene(width, 700f, fontScale) { Before(parts) }
            for (control in controls) asked[control] = (box(control).bottom - box(control).top).value
        }
        var cut = false
        runComposeUiTest {
            scene(width, height, fontScale) { Before(parts) }
            val screen = screen()
            cut = controls.any { control ->
                val box = box(control)
                box.bottom > screen.bottom + 0.5.dp || (box.bottom - box.top).value < asked.getValue(control) - 0.5f
            }
        }
        return cut
    }

    /**
     * Where the buttons alone are taller than the screen, the page as it was cut one, and its copy
     * had no room; now the whole page scrolls, opening at its foot, and each button can be scrolled
     * to, whole wherever the screen can hold it.
     */
    @Test
    fun whereTheButtonsAreTallerThanTheScreenThePageScrollsToThem() {
        val link = Parts(link = true, steps = false)
        val cases = kinds.flatMap { parts -> listOf(Triple(760f, 40f, 1f), Triple(640f, 60f, 2f), Triple(400f, 45f, 1.3f)).map { it to parts } } +
            listOf(Triple(760f, 80f, 1f) to link, Triple(760f, 80f, 1f) to Parts(link = true, steps = true))
        for ((size, parts) in cases) {
            val (width, height, fontScale) = size
            val what = "$width x $height at ${fontScale}x, link ${parts.link}, steps ${parts.steps}"
            assertTrue(cutToday(width, height, fontScale, parts), "$what: the page as it was did not cut a button")
            runComposeUiTest {
                scene(width, height, fontScale) { Now(parts) }
                assertEquals(1, scrollsThatMove().size, "$what: the page does not scroll")
                val last = box(if (parts.link) LINK else BUTTON)
                val screen = screen()
                assertTrue(last.bottom <= screen.bottom + 0.5.dp && last.bottom > screen.top, "$what: the page does not open at its foot: $last, screen $screen")
                onNodeWithText(HEADLINE).performScrollTo().assertIsDisplayed()
                for (control in listOfNotNull(BUTTON, LINK.takeIf { parts.link })) {
                    onNodeWithText(control).performScrollTo().assertIsDisplayed()
                    val box = box(control)
                    assertTrue(box.bottom - box.top >= least(control), "$what: $control squeezed to $box")
                    if (box.bottom - box.top <= screen.bottom - screen.top) {
                        assertTrue(box.top >= screen.top - 0.5.dp && box.bottom <= screen.bottom + 0.5.dp, "$what: $control at $box, screen $screen")
                    }
                }
            }
        }
    }

    private class Launcher : WidgetPinRequester {
        override fun isSupported(widget: PinnableWidget) = true
        override fun requestPin(widget: PinnableWidget) = false
    }

    /**
     * The real widget page on a short phone sideways (the project's 408 x 760 dp phone): its two
     * controls whole on screen at 100 % and at twice the size, with no scroll of the page; and in a
     * window shorter than the two of them (80 dp), each scrolled to, whole.
     */
    @Test
    fun theWidgetPageSidewaysKeepsItsButtonsInReach() {
        for (fontScale in listOf(1f, 2f)) runComposeUiTest {
            scene(760f, 408f, fontScale) { OnboardingWidgetPage(Launcher(), WidgetAddPath.ANDROID_PIN, onComplete = {}) }
            val screen = screen()
            for (control in listOf(getString(Res.string.onboarding_widget_cta_add), getString(Res.string.onboarding_widget_secondary))) {
                val box = box(control)
                assertTrue(box.top >= screen.top && box.bottom <= screen.bottom, "${fontScale}x: $control at $box, screen $screen")
            }
            assertTrue(scrollsThatMove().size <= 1, "${fontScale}x: more than the copy scrolls")
        }
        runComposeUiTest {
            scene(760f, 80f, 1f) { OnboardingWidgetPage(Launcher(), WidgetAddPath.ANDROID_PIN, onComplete = {}) }
            for (control in listOf(getString(Res.string.onboarding_widget_cta_add), getString(Res.string.onboarding_widget_secondary))) {
                onNodeWithText(control).performScrollTo().assertIsDisplayed()
                val box = box(control)
                val screen = screen()
                assertTrue(box.top >= screen.top - 0.5.dp && box.bottom <= screen.bottom + 0.5.dp, "an 80 dp window: $control at $box, screen $screen")
            }
        }
    }

    private companion object {
        const val SCREEN = "screen"
        const val HEADLINE = "Prayer times that are never early"
        const val BODY = "Taqwa takes the latest of the published times, so a prayer is never called before its time."
        const val STEPS = "Touch and hold an empty part of your home screen, tap Widgets, then find Taqwa and drag one onto the screen."
        const val BUTTON = "Continue"
        const val LINK = "Not now"
    }
}

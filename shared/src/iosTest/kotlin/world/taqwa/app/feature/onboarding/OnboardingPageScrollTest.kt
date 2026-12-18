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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jetbrains.compose.resources.getString
import world.taqwa.app.design.LocalTaqwaColors
import world.taqwa.app.design.TaqwaText
import world.taqwa.app.design.TaqwaThemeBody
import world.taqwa.app.design.components.TaqwaPrimaryButton
import world.taqwa.app.design.components.TaqwaTextLink
import world.taqwa.app.design.contentWidth
import world.taqwa.app.feature.prayer.inLanguage
import world.taqwa.app.resources.Res
import world.taqwa.app.resources.onboarding_widget_cta_add
import world.taqwa.app.resources.onboarding_widget_cta_done
import world.taqwa.app.resources.onboarding_widget_secondary
import world.taqwa.app.resources.onboarding_widget_steps_android
import world.taqwa.app.widget.PinnableWidget
import world.taqwa.app.widget.WidgetAddPath
import world.taqwa.app.widget.WidgetPinRequester
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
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
 *
 * Above 100 %, where the copy is taller than its room, a cue over its foot says there is more
 * (accessibility round 3, item 8.2): the one change from today's page, and only there.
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
        Box(Modifier.size(width = 52.dp, height = 6.dp).testTag(DOTS).background(LocalTaqwaColors.current.accent))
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

    /** A page's picture, and the pixels its scroll cue covers in it (null where it draws none). */
    private class Shot(val image: ImageBitmap, val cue: IntRect?)

    private fun shot(width: Float, height: Float, fontScale: Float, page: @Composable () -> Unit): Shot {
        lateinit var shot: Shot
        runComposeUiTest {
            scene(width, height, fontScale, page)
            val screen = onNodeWithTag(SCREEN).fetchSemanticsNode().boundsInRoot
            // Every pixel the cue's box touches, rounded outwards.
            val cue = cues().singleOrNull()?.boundsInRoot?.let { r ->
                IntRect(
                    floor(r.left - screen.left).toInt(),
                    floor(r.top - screen.top).toInt(),
                    ceil(r.right - screen.left).toInt(),
                    ceil(r.bottom - screen.top).toInt(),
                )
            }
            shot = Shot(onNodeWithTag(SCREEN).captureToImage(), cue)
        }
        return shot
    }

    /** How the two pictures differ, but for the pixels inside [setAside]; null where they do not. */
    private fun differences(a: ImageBitmap, b: ImageBitmap, setAside: IntRect? = null): String? {
        if (a.width != b.width || a.height != b.height) return "${a.width} x ${a.height} against ${b.width} x ${b.height}"
        val pa = a.toPixelMap()
        val pb = b.toPixelMap()
        var count = 0
        for (y in 0 until a.height) for (x in 0 until a.width) {
            if (setAside?.contains(IntOffset(x, y)) == true) continue
            if (pa[x, y] != pb[x, y]) count++
        }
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

    /** A launcher that cannot be asked, as on every iPhone and on some Android home screens. */
    private class NoPin : WidgetPinRequester {
        override fun isSupported(widget: PinnableWidget) = false
        override fun requestPin(widget: PinnableWidget) = false
    }

    /** A page the scroll cue is tried on: its button, and the words under its dots where it has any. */
    private class Page(
        val name: String,
        val button: suspend () -> String,
        val belowDots: suspend () -> String?,
        val content: @Composable () -> Unit,
    )

    /**
     * Each kind of page's parts, and the real widget page on a phone that cannot pin: the iPhone's,
     * with nothing under the dots and Done alone below, and Android's, with its steps under the dots.
     */
    private val pages: List<Page> = kinds.map { parts ->
        Page("link ${parts.link}, steps ${parts.steps}", { BUTTON }, { STEPS.takeIf { parts.steps } }) { Now(parts) }
    } + listOf(
        Page("the iPhone's widget page", { getString(Res.string.onboarding_widget_cta_done) }, { null }) {
            OnboardingWidgetPage(NoPin(), WidgetAddPath.IOS_HOLD_ICON, onComplete = {}, dots = dots)
        },
        Page(
            "the widget page with Android's steps",
            { getString(Res.string.onboarding_widget_cta_done) },
            { getString(Res.string.onboarding_widget_steps_android) },
        ) {
            OnboardingWidgetPage(NoPin(), WidgetAddPath.ANDROID_PIN, onComplete = {}, dots = dots)
        },
    )

    /** The scroll cue's nodes: one where it is drawn, none where it is not. */
    private fun ComposeUiTest.cues(useUnmergedTree: Boolean = true) =
        onAllNodesWithTag(ONBOARDING_SCROLL_CUE, useUnmergedTree = useUnmergedTree).fetchSemanticsNodes()

    /** The one scroll on the page that can move: the copy's, on a page whose buttons fit. */
    private val scrollThatMoves = SemanticsMatcher("a scroll that can move") {
        (it.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)?.maxValue?.invoke() ?: 0f) > 0f
    }

    /** How far the copy is scrolled, and how far it can be. */
    private fun ComposeUiTest.scrolled(): Pair<Float, Float> {
        val range = onNode(scrollThatMoves, useUnmergedTree = true).fetchSemanticsNode()
            .config[SemanticsProperties.VerticalScrollAxisRange]
        return range.value() to range.maxValue()
    }

    /** The copy scrolled by [by] px, as a screen reader's scroll moves it. */
    private fun ComposeUiTest.scrollCopy(by: Float) {
        onNode(scrollThatMoves, useUnmergedTree = true).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, by) }
        waitForIdle()
    }

    /** Upright phones, for a text size past any phone's largest ([LARGEST]). */
    private val upright = listOf(390f to 844f, 360f to 640f)

    /**
     * The page is today's wherever its buttons fit: with room for the copy, and where the buttons
     * fit and only the empty room under them is squeezed (a lone button in 70 dp, two in 100 dp),
     * where the page as it was showed the buttons whole and no copy. At 100 % that is the whole
     * page, pixel for pixel. Above it, where the copy overflows, the scroll cue over the copy's foot
     * is new (8.2), so the pixels it covers are set aside, and every other pixel is today's.
     */
    @Test
    fun whereTheButtonsFitThePageIsTodaysPixelForPixel() {
        val failures = mutableListOf<String>()
        val squeezed = listOf(
            Triple(760f, 70f, 1f) to Parts(link = false, steps = false),
            Triple(760f, 100f, 1f) to Parts(link = true, steps = false),
        )
        val cases = fitting.flatMap { size -> kinds.map { size to it } } + squeezed
        var cued = 0
        for ((size, parts) in cases) {
            val (width, height, fontScale) = size
            val what = "$width x $height at ${fontScale}x, link ${parts.link}, steps ${parts.steps}"
            val now = shot(width, height, fontScale) { Now(parts) }
            val before = shot(width, height, fontScale) { Before(parts) }.image
            if (now.cue != null) {
                cued++
                if (fontScale <= 1f) failures += "$what: a scroll cue at the default size"
            }
            differences(now.image, before, setAside = now.cue)?.let { failures += "$what: $it" }
        }
        assertTrue(failures.isEmpty(), failures.joinToString("\n"))
        // The copies that overflow above 100 % (400 x 800 and 360 x 640 at 2x among them) draw the cue,
        // so the comparison above did set its pixels aside somewhere.
        assertTrue(cued > 0, "no page drew a scroll cue")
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

    // The scroll cue (accessibility round 3, item 8.2) ---------------------------------------------

    /**
     * At the largest text on an upright phone every page's copy overflows its room, and a cue lies
     * over the foot of that room: across it, 32 dp tall, down to the button. At a larger text size
     * where the copy fits, there is none.
     */
    @Test
    fun aCueShowsOnlyWhereTheCopyOverflowsAtLargeText() {
        val failures = mutableListOf<String>()
        for ((width, height) in upright) for (page in pages) runComposeUiTest {
            scene(width, height, LARGEST, page.content)
            val what = "$width x $height at ${LARGEST}x, ${page.name}"
            val scrolls = scrollsThatMove()
            val cue = cues().singleOrNull()
            if (scrolls.size != 1 || cue == null) {
                failures += "$what: ${scrolls.size} scrolls that move, ${cues().size} cues"
                return@runComposeUiTest
            }
            val room = scrolls.single().boundsInRoot
            val button = onNodeWithText(page.button()).fetchSemanticsNode().boundsInRoot
            val px = density.density
            fun near(a: Float, b: Float) = abs(a - b) <= 0.5f * px
            val box = cue.boundsInRoot
            if (!near(box.left, room.left) || !near(box.right, room.right) || !near(box.bottom, button.top) || !near(box.height, 32f * px)) {
                failures += "$what: the cue at $box, the copy's room $room, the button at $button"
            }
        }
        for (parts in kinds) runComposeUiTest {
            scene(400f, 800f, 1.3f) { Now(parts) }
            val what = "400 x 800 at 1.3x, link ${parts.link}, steps ${parts.steps}"
            assertEquals(0, scrollsThatMove().size, "$what: the copy overflows, so this case proves nothing")
            if (cues().isNotEmpty()) failures += "$what: a cue where the copy fits"
        }
        assertTrue(failures.isEmpty(), failures.joinToString("\n"))
    }

    /**
     * At the default text size no page draws the cue, upright or sideways, even where the copy
     * overflows its room (sideways it does), so each stays today's to the pixel.
     */
    @Test
    fun noCueAtDefaultSize() {
        val failures = mutableListOf<String>()
        var overflowing = 0
        for ((width, height) in listOf(400f to 800f, 360f to 640f, 760f to 360f, 760f to 300f)) for (page in pages) runComposeUiTest {
            scene(width, height, 1f, page.content)
            if (scrollsThatMove().isNotEmpty()) overflowing++
            if (cues().isNotEmpty()) failures += "$width x $height at 1x, ${page.name}: a scroll cue"
        }
        assertTrue(failures.isEmpty(), failures.joinToString("\n"))
        assertTrue(overflowing > 0, "no page overflows at 100 %, so the size is never what keeps the cue away")
    }

    /**
     * The dots can be scrolled to. Scrolled to the end of the copy the cue goes, and the copy's last
     * words are whole above the button: the dots, or the steps under them, which at this size can be
     * taller than the room and take the dots up out of sight with them. The button is whole on
     * screen throughout. A little way back up, the cue is there again.
     */
    @Test
    fun theCueGoesWhenScrolledToTheEnd() {
        for ((width, height) in upright) for (page in pages) runComposeUiTest {
            scene(width, height, LARGEST, page.content)
            val what = "$width x $height at ${LARGEST}x, ${page.name}"
            assertEquals(1, cues().size, "$what: no cue before the scroll")
            onNodeWithTag(DOTS).performScrollTo().assertIsDisplayed()
            scrollCopy(by = 100_000f)
            val (value, end) = scrolled()
            assertEquals(end, value, "$what: not scrolled to the end")
            assertEquals(0, cues().size, "$what: the cue is still there at the end")
            val screen = screen()
            val button = box(page.button())
            assertTrue(
                button.top >= screen.top && button.bottom <= screen.bottom && button.bottom - button.top >= 48.dp,
                "$what: the button at $button, screen $screen",
            )
            val last = page.belowDots()?.let { box(it) } ?: onNodeWithTag(DOTS).getUnclippedBoundsInRoot()
            assertTrue(last.bottom <= button.top + 0.5.dp && last.bottom > screen.top, "$what: the copy's last words end at ${last.bottom}, the button at ${button.top}")
            if (page.belowDots() == null) onNodeWithTag(DOTS).assertIsDisplayed()
            scrollCopy(by = -100f)
            assertEquals(1, cues().size, "$what: no cue once scrolled back up")
        }
    }

    /**
     * The cue is no stop for a screen reader, in either tree: no words, no role, no action and no
     * focus, and nothing under it. And it takes no touch: a drag that starts on it moves the copy.
     */
    @Test
    fun theCueIsNoStopAndTakesNoTouch() {
        val stop = setOf<SemanticsPropertyKey<*>>(
            SemanticsProperties.Text, SemanticsProperties.EditableText, SemanticsProperties.ContentDescription,
            SemanticsProperties.StateDescription, SemanticsProperties.Role, SemanticsProperties.Focused,
            SemanticsActions.OnClick, SemanticsActions.OnLongClick, SemanticsActions.RequestFocus,
        )
        for (page in pages) runComposeUiTest {
            scene(390f, 844f, LARGEST, page.content)
            for (unmerged in listOf(true, false)) {
                val what = "${page.name}, the ${if (unmerged) "unmerged" else "merged"} tree"
                val cue = cues(useUnmergedTree = unmerged).single()
                val keys = cue.config.map { it.key }.toSet()
                assertTrue((keys intersect stop).isEmpty(), "$what: the cue carries ${keys.map { it.name }}")
                assertTrue(cue.children.isEmpty(), "$what: the cue has ${cue.children.size} nodes under it")
            }
            val (before, _) = scrolled()
            onNodeWithTag(ONBOARDING_SCROLL_CUE, useUnmergedTree = true).performTouchInput {
                swipe(start = center, end = Offset(center.x, center.y - 200.dp.toPx()), durationMillis = 300)
            }
            waitForIdle()
            val (after, _) = scrolled()
            assertTrue(after > before, "${page.name}: a drag that starts on the cue did not move the copy ($before, then $after)")
        }
    }

    /**
     * At the iPhone's own largest text size ([IPHONE_LARGEST]), on the iPhone SE's window under its
     * status bar and an iPhone 13's inside its safe area, in the four languages the board card saw
     * the widget page cut in: wherever the page's words run on below their room the cue shows, and
     * it goes at their end. They do run on somewhere, or the case proves nothing.
     */
    @Test
    fun atTheIPhonesOwnLargestSizeTheWidgetPageShowsTheCueWhereItsWordsRunOn() {
        val failures = mutableListOf<String>()
        var runOn = 0
        for (tag in listOf("en", "ms", "bn", "ur")) inLanguage(tag) {
            for ((width, height) in listOf(375f to 647f, 390f to 763f)) runComposeUiTest {
                scene(width, height, IPHONE_LARGEST) {
                    OnboardingWidgetPage(NoPin(), WidgetAddPath.IOS_HOLD_ICON, onComplete = {}, dots = dots)
                }
                val what = "$tag, $width x $height at ${IPHONE_LARGEST}x"
                val scrolls = scrollsThatMove().size
                println("iPhone's largest size, the widget page: $what: ${if (scrolls > 0) "runs on" else "fits"}")
                if (cues().size != scrolls) {
                    failures += "$what: $scrolls scrolls that move, ${cues().size} cues"
                    return@runComposeUiTest
                }
                if (scrolls == 0) return@runComposeUiTest
                runOn++
                scrollCopy(by = 100_000f)
                if (cues().isNotEmpty()) failures += "$what: the cue is still there at the end"
            }
        }
        assertTrue(failures.isEmpty(), failures.joinToString("\n"))
        assertTrue(runOn > 0, "the widget page fits everywhere at the iPhone's largest size, so this proves nothing")
    }

    private companion object {
        const val SCREEN = "screen"
        const val DOTS = "dots"

        /** Past any phone's largest text: CMP's iPhone scale stops at 1.8, Android's at 2. */
        const val LARGEST = 3.1f

        /** The iPhone's largest text size as Compose draws it: Apple's largest accessibility size, 310 %, is 1.8 here. */
        const val IPHONE_LARGEST = 1.8f
        const val HEADLINE = "Prayer times that are never early"
        const val BODY = "Taqwa takes the latest of the published times, so a prayer is never called before its time."
        const val STEPS = "Touch and hold an empty part of your home screen, tap Widgets, then find Taqwa and drag one onto the screen."
        const val BUTTON = "Continue"
        const val LINK = "Not now"
    }
}

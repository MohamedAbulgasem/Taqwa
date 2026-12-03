package world.taqwa.app.feature.quran

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString
import world.taqwa.app.design.TaqwaThemeBody
import world.taqwa.app.design.contentWidth
import world.taqwa.app.feature.prayer.inLanguage
import world.taqwa.app.feature.recitation.BarState
import world.taqwa.app.feature.recitation.HeaderState
import world.taqwa.app.feature.recitation.PlayerBar
import world.taqwa.app.feature.recitation.ReciterMonogram
import world.taqwa.app.feature.settings.SettingsGutter
import world.taqwa.app.i18n.LocalPlatformFormat
import world.taqwa.app.i18n.UiLanguage
import world.taqwa.app.i18n.createPlatformFormat
import world.taqwa.app.quran.ReadingMode
import world.taqwa.app.quran.ReadingSettings
import world.taqwa.app.quran.Revelation
import world.taqwa.app.quran.SearchHit
import world.taqwa.app.quran.Surah
import world.taqwa.app.recitation.Reciter
import world.taqwa.app.resources.Res
import world.taqwa.app.resources.quran_a11y_ayah_count
import world.taqwa.app.resources.quran_ayah_n
import world.taqwa.app.resources.quran_reader_aa
import world.taqwa.app.resources.quran_reader_mushaf
import world.taqwa.app.resources.quran_search_empty
import world.taqwa.app.resources.quran_search_hint
import world.taqwa.app.resources.quran_sheet_size
import world.taqwa.app.resources.recitation_a11y_downloading
import world.taqwa.app.resources.recitation_a11y_recitation
import world.taqwa.app.resources.recitation_play
import world.taqwa.app.resources.ui_language
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * What a screen reader hears on the Quran screens and the reader (accessibility round 2, spec §5):
 * the reader's mode button is a switch that says which mode is on, and every header button is a
 * button with no semantics children, so that Android names its role; the search field has a name,
 * and a childless node of its own beside it says how many ayahs a search found, a live region once
 * the field has been typed into there and a silent stop for a kept search (the owner's answer to
 * A20); a hit's reference says the surah and the ayah in words; the Arabic size slider says what it
 * sizes and to what; a reciter's monogram is decoration.
 *
 * Expected words come from the resources and digits from the scene's own format: the simulator's
 * language decides them. Nothing here draws anything differently: QuranLabelsLayoutTest holds the
 * boxes and the placeholder's ink at the default text size.
 */
@OptIn(ExperimentalTestApi::class)
class QuranLabelsTest {

    private val format = createPlatformFormat()

    private val baqarah = Surah(2, "البقرة", "Al-Baqarah", "The Cow", Revelation.MADANI, 286, 2, 1)

    private val reciter = Reciter(
        id = "ar.alafasy",
        nameEn = "Mishary Rashid Alafasy",
        nameAr = "مشاري راشد العفاسي",
        style = "murattal",
        kbps = 64,
        gapMs = 300,
        hue = "amber",
        release = "audio-ar.alafasy-v1",
        totalBytes = 1L,
    )

    /** Al-Baqarah 255 found by its translation. */
    private val hit255 = SearchHit(
        2,
        255,
        "ٱللَّهُ لَآ إِلَٰهَ إِلَّا هُوَ",
        "Allah - there is no deity except Him, the Ever-Living, the Sustainer of existence.",
    )

    /** U+2066 and U+2069, around the count as the Ayahs section's label puts them. */
    private val lri = Char(0x2066).toString()
    private val pdi = Char(0x2069).toString()

    private val live = SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion)

    /** Al-Baqarah 255 playing, as the bar shows a recitation under way. */
    private val playing = BarState(
        reciter = reciter,
        surah = 2,
        ayah = 255,
        ayahCount = 286,
        fraction = 0.1f,
        playing = true,
        buffering = false,
        positionMs = 725_000L,
        durationMs = 7_530_000L,
    )

    private fun hits(n: Int) = (1..n).map { SearchHit(2, it, "ٱللَّهُ", "Living $it") }

    /**
     * The filter's summary node: the childless 1 × 1 dp box beside the field, which is there whether
     * or not it says a count and whether or not it is live, so it is found by its size.
     */
    private fun ComposeUiTest.summaryNode(): SemanticsNode {
        val px = with(density) { 1.dp.roundToPx() }
        val matcher = SemanticsMatcher("the filter's 1 × 1 dp summary node") { it.size == IntSize(px, px) && it.children.isEmpty() }
        onAllNodes(matcher, useUnmergedTree = true).assertCountEquals(1)
        return onNode(matcher, useUnmergedTree = true).fetchSemanticsNode()
    }

    @Composable
    private fun Scene(content: @Composable () -> Unit) {
        // Not TaqwaTheme: its system-bar effect crashes the simulator test process.
        TaqwaThemeBody(dark = false) {
            CompositionLocalProvider(LocalPlatformFormat provides format, content = content)
        }
    }

    /**
     * What Android reads before it names a role (`…DelegateCompat.android.kt:631`): the node's
     * `replacedChildren`, which leave out everything under a `clearAndSetSemantics`, are empty. The
     * test framework's unmerged tree keeps those children, so on a node from it the condition is
     * that the node clears its children or has none (Task 2's ruling).
     */
    private fun SemanticsNode.androidHasNoSemanticsChildren(): Boolean = config.isClearingSemantics || children.isEmpty()

    private fun SemanticsNode.isInside(ancestor: SemanticsNode): Boolean {
        var at: SemanticsNode? = parent
        while (at != null) {
            if (at.id == ancestor.id) return true
            at = at.parent
        }
        return false
    }

    private class HeaderCalls {
        var toggles = 0
        var sheets = 0
    }

    private fun ComposeUiTest.header(mushaf: Boolean, recitation: HeaderState = HeaderState.Idle, calls: HeaderCalls = HeaderCalls()) {
        setContent {
            Scene {
                Box(Modifier.width(360.dp)) {
                    ReaderHeader(
                        title = "Al-Fatihah",
                        caption = "Juz 1",
                        mushafSelected = mushaf,
                        onBack = {},
                        onToggleMode = { calls.toggles++ },
                        onOpenSheet = { calls.sheets++ },
                        recitation = recitation,
                    )
                }
            }
        }
        waitForIdle()
    }

    @Test
    fun theModeButtonIsASwitchThatSaysWhichModeIsOn() {
        for (mushaf in listOf(true, false)) runComposeUiTest {
            val calls = HeaderCalls()
            header(mushaf, calls = calls)
            val book = onNode(hasContentDescription(getString(Res.string.quran_reader_mushaf)))
            val config = book.fetchSemanticsNode().config
            assertEquals(Role.Switch, config.getOrNull(SemanticsProperties.Role), "Mushaf $mushaf: the mode button is a switch")
            assertEquals(ToggleableState(mushaf), config.getOrNull(SemanticsProperties.ToggleableState), "Mushaf $mushaf: it says which mode is on")
            // A switch keeps its click on Android: a double-tap changes the mode, as a tap does.
            book.performSemanticsAction(SemanticsActions.OnClick)
            assertEquals(1, calls.toggles, "Mushaf $mushaf")
        }
    }

    /**
     * "Aa" draws its glyph as a Text, which kept Android from naming the button's role and made a
     * screen reader read "Aa" after its name. Every header button also clips its disc to a circle,
     * and a clip is a graphics layer that gives its node a Shape (ui 1.12.1 Clip.kt,
     * GraphicsLayerModifier.kt), so each one has that node as a semantics child in either mode (the
     * book's Mushaf halo, a background with a shape, sets its Shape on the same node); cleared, none
     * has one.
     */
    @Test
    fun theHeaderButtonsAreButtonsWithNoSemanticsChildren() = runComposeUiTest {
        val calls = HeaderCalls()
        header(mushaf = true, calls = calls)
        val aa = getString(Res.string.quran_reader_aa)
        val aaButton = onNode(hasContentDescription(aa))
        val merged = aaButton.fetchSemanticsNode().config
        assertEquals(Role.Button, merged.getOrNull(SemanticsProperties.Role), "\"$aa\" is a button")
        assertEquals(listOf(aa), merged.getOrNull(SemanticsProperties.ContentDescription))
        assertNull(merged.getOrNull(SemanticsProperties.Text), "the glyph \"Aa\" is not read after the button's name")
        onAllNodesWithText("Aa").assertCountEquals(0)
        aaButton.performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(1, calls.sheets)

        val recitation = getString(Res.string.recitation_a11y_recitation)
        assertEquals(Role.Button, onNode(hasContentDescription(recitation)).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Role))
        for (label in listOf(aa, getString(Res.string.quran_reader_mushaf), recitation)) {
            val node = onNode(hasContentDescription(label), useUnmergedTree = true).fetchSemanticsNode()
            assertTrue(
                node.androidHasNoSemanticsChildren(),
                "$label has no semantics children, so Android names its role: ${node.children.map { it.config }}",
            )
        }
    }

    /** The book button with Mushaf off, no halo: its clip alone makes the disc's node a child, and it is cleared. */
    @Test
    fun theBookButtonHasNoSemanticsChildrenWithMushafOff() = runComposeUiTest {
        header(mushaf = false)
        val node = onNode(hasContentDescription(getString(Res.string.quran_reader_mushaf)), useUnmergedTree = true).fetchSemanticsNode()
        assertTrue(node.androidHasNoSemanticsChildren(), "the book button's semantics children: ${node.children.map { it.config }}")
    }

    /** The recitation button is a button in each of its faces, the download ring's among them. */
    @Test
    fun theRecitationButtonIsAButtonWhileItDownloadsAndWhilePaused() {
        val faces = listOf(
            HeaderState.Downloading(0.4f) to Res.string.recitation_a11y_downloading,
            HeaderState.Paused to Res.string.recitation_play,
        )
        for ((state, words) in faces) runComposeUiTest {
            header(mushaf = false, recitation = state)
            val label = getString(words)
            assertEquals(Role.Button, onNode(hasContentDescription(label)).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Role), "$state")
            assertTrue(onNode(hasContentDescription(label), useUnmergedTree = true).fetchSemanticsNode().androidHasNoSemanticsChildren(), "$state")
        }
    }

    /**
     * The field is named by the placeholder's words while it is empty, and the drawn placeholder is
     * no second stop that says them again. Once something is typed the field is read by what is
     * typed, as it is once a placeholder has gone.
     */
    @Test
    fun theSearchFieldIsNamedByItsPlaceholdersWords() = runComposeUiTest {
        var value by mutableStateOf(TextFieldValue(""))
        setContent { Scene { Box(Modifier.width(360.dp)) { QuranSearchField(value) { value = it } } } }
        waitForIdle()
        val hint = getString(Res.string.quran_search_hint)
        val field = onNode(hasSetTextAction())
        assertEquals(listOf(hint), field.fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription), "the empty field's name")
        onAllNodesWithContentDescription(hint).assertCountEquals(1)
        onAllNodesWithText(hint).assertCountEquals(0)

        value = TextFieldValue("mercy", TextRange(5))
        waitForIdle()
        assertNull(field.fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription), "a field with text in it is read by its text")
        onAllNodesWithContentDescription(hint).assertCountEquals(0)
    }

    /**
     * The summary node is composed once with the filter and only its description comes and goes, so
     * a count is a change to a node Android already has (spec §5). It is a live region from the
     * first change typed into the field, before the typed query's count can arrive, and not before
     * (the owner's answer to A20). It is a childless 1 dp box at the field's bottom-end corner, and
     * nothing above the field carries the count: on iOS the field is still an element of its own.
     */
    @Test
    fun typedResultsAreSummarisedInALiveRegionBesideTheField() = runComposeUiTest {
        var value by mutableStateOf(TextFieldValue(""))
        var summary by mutableStateOf<String?>(null)
        setContent {
            Scene {
                Box(Modifier.width(360.dp).testTag(FILTER)) {
                    // As the route has it: a changed query sends the search out, and the count goes.
                    QuranSearchFilter(value, { value = it; summary = null }, summary)
                }
            }
        }
        waitForIdle()
        onAllNodes(live, useUnmergedTree = true).assertCountEquals(0)
        val id = summaryNode().id
        assertNull(summaryNode().config.getOrNull(SemanticsProperties.ContentDescription))

        onNode(hasSetTextAction()).performTextInput("mercy")
        waitForIdle()
        assertEquals("mercy", value.text)
        onAllNodes(live, useUnmergedTree = true).assertCountEquals(1)
        val typed = onNode(live, useUnmergedTree = true).fetchSemanticsNode()
        assertEquals(id, typed.id, "the summary node itself turns live, never a node that appears")
        assertEquals(LiveRegionMode.Polite, typed.config.getOrNull(SemanticsProperties.LiveRegion))
        assertNull(typed.config.getOrNull(SemanticsProperties.ContentDescription), "live before the typed query's count arrives")

        val twelve = getPluralString(Res.plurals.quran_a11y_ayah_count, 12, format.localizedDigits(12))
        val none = getString(Res.string.quran_search_empty)
        for (said in listOf(twelve, none, null, twelve)) {
            summary = said
            waitForIdle()
            onAllNodes(live, useUnmergedTree = true).assertCountEquals(1)
            val node = onNode(live, useUnmergedTree = true).fetchSemanticsNode()
            assertEquals(id, node.id, "\"$said\" is a change to the same live node, never a node that appears")
            assertEquals(said?.let { listOf(it) }, node.config.getOrNull(SemanticsProperties.ContentDescription))
        }

        val node = onNode(live, useUnmergedTree = true).fetchSemanticsNode()
        assertTrue(node.children.isEmpty(), "the live node has no children")
        val bounds = onNode(live, useUnmergedTree = true).getUnclippedBoundsInRoot()
        val filter = onNodeWithTag(FILTER).getUnclippedBoundsInRoot()
        assertTrue(abs((bounds.right - bounds.left).value - 1f) < 0.01f && abs((bounds.bottom - bounds.top).value - 1f) < 0.01f, "1 × 1 dp: $bounds")
        assertTrue(abs((filter.right - SettingsGutter - bounds.right).value) < 0.01f, "at the field's end: $bounds in $filter")
        assertTrue(abs((filter.bottom - bounds.bottom).value) < 0.01f, "at the field's bottom: $bounds in $filter")

        val field = onNode(hasSetTextAction(), useUnmergedTree = true).fetchSemanticsNode()
        assertTrue(!field.isInside(node), "the field is not inside the live node")
        var at: SemanticsNode? = field
        while (at != null) {
            assertNull(at.config.getOrNull(SemanticsProperties.LiveRegion), "the field and its ancestors are not live")
            assertTrue(at.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(twelve) != true, "the field and its ancestors do not carry the count")
            at = at.parent
        }
    }

    /** The filter is the size of the field's item as it was before it had a live node beside it. */
    @Test
    fun theFilterIsTheSizeOfTheFieldsItem() {
        val value = TextFieldValue("mercy", TextRange(5))
        val sizes = listOf<@Composable () -> Unit>(
            { QuranSearchFilter(value, {}, "12") },
            { Box(Modifier.contentWidth().padding(horizontal = SettingsGutter)) { QuranSearchField(value, {}) } },
        ).map { item ->
            var size = 0f to 0f
            runComposeUiTest {
                setContent { Scene { Box(Modifier.width(360.dp)) { Box(Modifier.testTag(FILTER)) { item() } } } }
                waitForIdle()
                val bounds = onNodeWithTag(FILTER).getUnclippedBoundsInRoot()
                size = (bounds.right - bounds.left).value to (bounds.bottom - bounds.top).value
            }
            size
        }
        assertEquals(sizes[1], sizes[0], "the filter with its live node, then the field's item alone")
    }

    /** The Quran root with [query] in its field ("living", kept, unless the test types) and [search] under it. */
    @Composable
    private fun Root(
        search: SearchState,
        query: TextFieldValue = TextFieldValue("living", TextRange(6)),
        onQueryChange: (TextFieldValue) -> Unit = {},
    ) {
        Scene {
            Box(Modifier.size(400.dp, 760.dp)) {
                RootScreen(search, query, onQueryChange)
            }
        }
    }

    /** The root screen itself, in the state its view model would hold for [query] and [search]. */
    @Composable
    private fun RootScreen(search: SearchState, query: TextFieldValue, onQueryChange: (TextFieldValue) -> Unit, barSpace: Dp = 0.dp) {
        QuranRootScreen(
            state = QuranRootUiState.Ready(
                surahs = listOf(baqarah), juzs = emptyList(), continueCard = null, filter = query.text,
                tab = RootTab.SURAH, mode = ReadingMode.TRANSLATION, search = search, translationId = "en.sahih",
            ),
            query = query,
            onQueryChange = onQueryChange, onTabChange = {}, pageFor = { _, _ -> 1 },
            onOpenReader = { _, _ -> }, onOpenMushaf = {}, onRemoveBookmark = { _, _ -> },
            barSpace = barSpace,
        )
    }

    /**
     * The Quran tab as App lays it out while a recitation plays: the root, or the screen a hit opened
     * in its place, with the player bar over the foot of either.
     */
    @Composable
    private fun TabUnderTheBar(
        onRoot: Boolean,
        bar: BarState,
        search: SearchState,
        query: TextFieldValue,
        onQueryChange: (TextFieldValue) -> Unit,
    ) {
        Scene {
            Box(Modifier.size(400.dp, 760.dp)) {
                if (onRoot) RootScreen(search, query, onQueryChange, barSpace = 120.dp) else Box(Modifier.fillMaxSize())
                PlayerBar(
                    bar = bar,
                    surahName = baqarah.nameLatin,
                    onToggle = {},
                    onNext = {},
                    onPrevious = {},
                    onOpenPicker = {},
                    onDismiss = {},
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
        }
    }

    /** What the route does with a changed query: under two letters no ayah search runs, else it goes out. */
    private fun searchFor(text: String): SearchState = if (text.length < 2) SearchState.Idle else SearchState.Searching

    /**
     * The Quran root gives the summary node what the search found: "12 ayahs" (the count isolated as
     * the Ayahs section's label isolates it), "100+ ayahs" when the list was cut at its cap, "No
     * ayahs match", and nothing while the search is out or there is no query. The node stays the same
     * node whatever the list under the field becomes.
     */
    @Test
    fun theRootSaysWhatTheSearchFound() = runComposeUiTest {
        var search by mutableStateOf<SearchState>(SearchState.Idle)
        setContent { Root(search) }
        waitForIdle()
        val id = summaryNode().id
        val twelve = getPluralString(Res.plurals.quran_a11y_ayah_count, 12, lri + format.localizedDigits(12) + pdi)
        val capped = getPluralString(Res.plurals.quran_a11y_ayah_count, 100, lri + format.localizedDigits(100) + "+" + pdi)
        val cases = listOf(
            SearchState.Idle to null,
            SearchState.Searching to null,
            SearchState.Results(hits(12), capped = false, query = "living") to twelve,
            SearchState.Results(emptyList(), capped = false, query = "living") to getString(Res.string.quran_search_empty),
            SearchState.Results(hits(100), capped = true, query = "living") to capped,
            SearchState.Searching to null,
        )
        for ((state, said) in cases) {
            search = state
            waitForIdle()
            val node = summaryNode()
            assertEquals(id, node.id, "$state: the same summary node")
            assertEquals(said?.let { listOf(it) }, node.config.getOrNull(SemanticsProperties.ContentDescription), "$state")
        }
    }

    /**
     * A search kept in the field fills in again when the root comes back (on the way back from a hit
     * the route searches the restored query again), and fills in silently: the count is the summary
     * node's, a stop to swipe to, but the node is no live region, since nothing was typed into this
     * field (the owner's answer to A20). Typing into it after the return makes it live again, before
     * the new count arrives.
     */
    @Test
    fun aKeptSearchFillsInSilentlyAndTypingMakesItLiveAgain() = runComposeUiTest {
        var query by mutableStateOf(TextFieldValue("living", TextRange(6)))
        var search by mutableStateOf<SearchState>(SearchState.Idle)
        setContent { Root(search, query) { query = it; search = searchFor(it.text) } }
        waitForIdle()
        onAllNodes(live, useUnmergedTree = true).assertCountEquals(0)
        val id = summaryNode().id
        val twelve = getPluralString(Res.plurals.quran_a11y_ayah_count, 12, lri + format.localizedDigits(12) + pdi)
        // QuranRootRoute on the way back: the restored query's search goes out, then its results arrive.
        val back = listOf(SearchState.Searching to null, SearchState.Results(hits(12), capped = false, query = "living") to twelve)
        for ((state, said) in back) {
            search = state
            waitForIdle()
            onAllNodes(live, useUnmergedTree = true).assertCountEquals(0)
            val node = summaryNode()
            assertEquals(id, node.id, "$state: the same summary node")
            assertEquals(said?.let { listOf(it) }, node.config.getOrNull(SemanticsProperties.ContentDescription), "$state: the count is still a stop")
        }

        onNode(hasSetTextAction()).performTextInput("s")
        waitForIdle()
        assertEquals("livings", query.text)
        onAllNodes(live, useUnmergedTree = true).assertCountEquals(1)
        val typed = onNode(live, useUnmergedTree = true).fetchSemanticsNode()
        assertEquals(id, typed.id, "the summary node itself turns live")
        assertEquals(LiveRegionMode.Polite, typed.config.getOrNull(SemanticsProperties.LiveRegion))
        assertNull(typed.config.getOrNull(SemanticsProperties.ContentDescription), "live before the typed query's count arrives")

        search = SearchState.Results(hits(3), capped = false, query = "livings")
        waitForIdle()
        val three = getPluralString(Res.plurals.quran_a11y_ayah_count, 3, lri + format.localizedDigits(3) + pdi)
        val node = onNode(live, useUnmergedTree = true).fetchSemanticsNode()
        assertEquals(id, node.id)
        assertEquals(listOf(three), node.config.getOrNull(SemanticsProperties.ContentDescription), "the typed query's count, live")
    }

    /**
     * Back from a hit while a recitation plays, the kept search fills in under the reciter and nothing
     * is announced (the spec's owner's rules: "Nothing new is announced while a reciter is
     * reciting"). The first visit's typed count is live; once a hit has opened and the root comes
     * back, no node in the tab is live, the bar's included, while the count is still there to swipe to.
     */
    @Test
    fun aReturnWhileARecitationPlaysStaysSilent() = runComposeUiTest {
        var onRoot by mutableStateOf(true)
        var bar by mutableStateOf(playing)
        var query by mutableStateOf(TextFieldValue(""))
        var search by mutableStateOf<SearchState>(SearchState.Idle)
        setContent { TabUnderTheBar(onRoot, bar, search, query) { query = it; search = searchFor(it.text) } }
        waitForIdle()
        onAllNodes(live, useUnmergedTree = true).assertCountEquals(0)
        val twelve = getPluralString(Res.plurals.quran_a11y_ayah_count, 12, lri + format.localizedDigits(12) + pdi)

        // The first visit: typed, so its count is said.
        onNode(hasSetTextAction()).performTextInput("living")
        waitForIdle()
        search = SearchState.Results(hits(12), capped = false, query = "living")
        waitForIdle()
        onAllNodes(live, useUnmergedTree = true).assertCountEquals(1)
        assertEquals(listOf(twelve), onNode(live, useUnmergedTree = true).fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription))

        // A hit opens the reader in the root's place, and the reciter recites on.
        onRoot = false
        bar = playing.copy(ayah = 256, positionMs = playing.positionMs + 20_000, fraction = 0.11f)
        waitForIdle()
        onAllNodes(hasSetTextAction()).assertCountEquals(0)

        // Back: the new view model holds no search yet, and the route searches the kept query again.
        search = SearchState.Idle
        onRoot = true
        waitForIdle()
        onAllNodes(live, useUnmergedTree = true).assertCountEquals(0)
        for (state in listOf(SearchState.Searching, SearchState.Results(hits(12), capped = false, query = "living"))) {
            search = state
            waitForIdle()
            onAllNodes(live, useUnmergedTree = true).assertCountEquals(0)
        }
        bar = bar.copy(ayah = 257, positionMs = bar.positionMs + 20_000, fraction = 0.12f)
        waitForIdle()
        onAllNodes(live, useUnmergedTree = true).assertCountEquals(0)
        assertEquals("living", query.text)
        assertEquals(listOf(twelve), summaryNode().config.getOrNull(SemanticsProperties.ContentDescription), "the count is still a stop")
    }

    /**
     * The first letter typed into a kept search's field turns the node live only at the frame that
     * also takes the kept count away, never while the kept count is still its description. A state
     * read inside a semantics block reaches the node as soon as it changes (ui 1.12.1
     * OwnerSnapshotObserver.kt:44-48, LayoutNode.kt:430-446), and Android's delegate posts its check
     * at once (…DelegateCompat.android.kt:2295-2305), before the frame recomposes the filter with the
     * typed query's search: with the flag read there, the node was live with the kept count, and
     * TalkBack 16 said that count before the letter's own echo (the A20 review). Read in composition,
     * the flag and the count change at the same recomposition.
     */
    @Test
    fun theFirstLetterTypedIntoAKeptSearchNeverMakesTheKeptCountLive() = runComposeUiTest {
        var query by mutableStateOf(TextFieldValue("living", TextRange(6)))
        var search by mutableStateOf<SearchState>(SearchState.Results(hits(12), capped = false, query = "living"))
        setContent { Root(search, query) { val changed = it.text != query.text; query = it; if (changed) search = searchFor(it.text) } }
        waitForIdle()
        val twelve = getPluralString(Res.plurals.quran_a11y_ayah_count, 12, lri + format.localizedDigits(12) + pdi)
        onAllNodes(live, useUnmergedTree = true).assertCountEquals(0)
        onNode(hasSetTextAction()).performClick()
        waitForIdle()
        onAllNodes(live, useUnmergedTree = true).assertCountEquals(0)

        mainClock.autoAdvance = false
        onNode(hasSetTextAction()).performTextInput("s")
        assertEquals("livings", query.text)
        assertEquals(SearchState.Searching, search, "the typed change sent the search out")
        val before = summaryNode().config
        assertEquals(
            listOf(twelve),
            before.getOrNull(SemanticsProperties.ContentDescription),
            "before the frame the filter still holds the kept count: the moment this test looks at",
        )
        assertNull(before.getOrNull(SemanticsProperties.LiveRegion), "not live while the kept count is still its description")

        mainClock.advanceTimeByFrame()
        val after = summaryNode().config
        assertEquals(LiveRegionMode.Polite, after.getOrNull(SemanticsProperties.LiveRegion), "live from the frame that takes the kept count away")
        assertNull(after.getOrNull(SemanticsProperties.ContentDescription), "live before the typed query's count arrives")
        mainClock.autoAdvance = true
        waitForIdle()

        search = SearchState.Results(hits(3), capped = false, query = "livings")
        waitForIdle()
        val three = getPluralString(Res.plurals.quran_a11y_ayah_count, 3, lri + format.localizedDigits(3) + pdi)
        assertEquals(listOf(three), onNode(live, useUnmergedTree = true).fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription))
    }

    /**
     * A tap and a selection in a kept search's field are no typing: the field hands the route the new
     * caret or selection through its onValueChange with the text unchanged, and the node stays a
     * silent stop. Counted as typing, a double-tap to edit or a selection would make the node live
     * with the kept count still its description.
     */
    @Test
    fun aTapOrASelectionInAKeptSearchIsNoTyping() = runComposeUiTest {
        var query by mutableStateOf(TextFieldValue("living", TextRange(6)))
        var search by mutableStateOf<SearchState>(SearchState.Results(hits(12), capped = false, query = "living"))
        setContent { Root(search, query) { val changed = it.text != query.text; query = it; if (changed) search = searchFor(it.text) } }
        waitForIdle()
        onAllNodes(live, useUnmergedTree = true).assertCountEquals(0)
        onNode(hasSetTextAction()).performClick()
        waitForIdle()
        onAllNodes(live, useUnmergedTree = true).assertCountEquals(0)
        onNode(hasSetTextAction()).performTextInputSelection(TextRange(0, 3))
        waitForIdle()
        assertEquals("living", query.text)
        assertEquals(TextRange(0, 3), query.selection, "the selection reached the route through the field")
        onAllNodes(live, useUnmergedTree = true).assertCountEquals(0)
        val twelve = getPluralString(Res.plurals.quran_a11y_ayah_count, 12, lri + format.localizedDigits(12) + pdi)
        assertEquals(listOf(twelve), summaryNode().config.getOrNull(SemanticsProperties.ContentDescription), "the count is still a stop")
    }

    /**
     * Typed, the focus let go, and the list scrolls the filter item away and back: the item is
     * disposed while it is away, so it comes back untyped and its node silent, the count still a
     * stop. CMP drops the element of a node that leaves the tree (Accessibility.ios.kt:1676-1683), and
     * a live node that came back with its count was announced again as a new label, each time the
     * list brought the field back. A flag kept with rememberSaveable would outlive the scroll in the
     * list's saveable state and bring that repeat back.
     */
    @Test
    fun aFilterScrolledAwayAndBackComesBackUntyped() = runComposeUiTest {
        var focus: FocusManager? = null
        var query by mutableStateOf(TextFieldValue(""))
        var search by mutableStateOf<SearchState>(SearchState.Idle)
        setContent {
            focus = LocalFocusManager.current
            Root(search, query) { query = it; search = searchFor(it.text) }
        }
        waitForIdle()
        onNode(hasSetTextAction()).performTextInput("living")
        waitForIdle()
        search = SearchState.Results(hits(60), capped = false, query = "living")
        waitForIdle()
        onAllNodes(live, useUnmergedTree = true).assertCountEquals(1)
        runOnIdle { focus?.clearFocus(force = true) }
        waitForIdle()

        val list = onNode(hasScrollToIndexAction())
        list.performScrollToIndex(50)
        waitForIdle()
        onAllNodes(hasSetTextAction(), useUnmergedTree = true).assertCountEquals(0)
        list.performScrollToIndex(0)
        waitForIdle()
        onAllNodes(live, useUnmergedTree = true).assertCountEquals(0)
        val sixty = getPluralString(Res.plurals.quran_a11y_ayah_count, 60, lri + format.localizedDigits(60) + pdi)
        assertEquals(listOf(sixty), summaryNode().config.getOrNull(SemanticsProperties.ContentDescription), "the count is still a stop")
    }

    /**
     * Typed with the focus kept in the field, the list scrolled away and back: the list keeps the
     * focused item composed while it is away, so the node stays live and keeps its count and its
     * semantics id throughout. CMP keys its elements by that id (Accessibility.ios.kt:1967) and
     * announces a live element only when its label changed (:1590-1601), so the count is not said
     * again, even right after typing.
     */
    @Test
    fun aFocusedFilterScrolledAwayStaysTheSameLiveNode() = runComposeUiTest {
        var query by mutableStateOf(TextFieldValue(""))
        var search by mutableStateOf<SearchState>(SearchState.Idle)
        setContent { Root(search, query) { query = it; search = searchFor(it.text) } }
        waitForIdle()
        onNode(hasSetTextAction()).performTextInput("living")
        waitForIdle()
        search = SearchState.Results(hits(60), capped = false, query = "living")
        waitForIdle()
        val sixty = getPluralString(Res.plurals.quran_a11y_ayah_count, 60, lri + format.localizedDigits(60) + pdi)
        val id = onNode(live, useUnmergedTree = true).fetchSemanticsNode().id

        val list = onNode(hasScrollToIndexAction())
        list.performScrollToIndex(50)
        waitForIdle()
        onAllNodes(hasSetTextAction(), useUnmergedTree = true).assertCountEquals(1)
        val away = onNode(live, useUnmergedTree = true).fetchSemanticsNode()
        assertEquals(id, away.id, "the focused filter's node while the list is scrolled away")
        assertEquals(listOf(sixty), away.config.getOrNull(SemanticsProperties.ContentDescription))
        list.performScrollToIndex(0)
        waitForIdle()
        val back = onNode(live, useUnmergedTree = true).fetchSemanticsNode()
        assertEquals(id, back.id, "the same node back in view")
        assertEquals(listOf(sixty), back.config.getOrNull(SemanticsProperties.ContentDescription))
    }

    /** One look at the root at font scale 1: whether anything is live, where the field and the summary node are, and the pixels. */
    private class Look(val live: Boolean, val boxes: List<DpRect>, val pixels: PixelMap)

    /**
     * The root at font scale 1 with "living" found 12 times: [typed] into an empty field and the
     * focus then let go, so the caret is not drawn, or kept in the field from the start.
     */
    private fun look(typed: Boolean): Look {
        var look: Look? = null
        runComposeUiTest {
            var focus: FocusManager? = null
            var query by mutableStateOf(if (typed) TextFieldValue("") else TextFieldValue("living", TextRange(6)))
            var search by mutableStateOf<SearchState>(if (typed) SearchState.Idle else SearchState.Results(hits(12), capped = false, query = "living"))
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1f)) {
                    focus = LocalFocusManager.current
                    Root(search, query) { query = it; search = searchFor(it.text) }
                }
            }
            waitForIdle()
            if (typed) {
                onNode(hasSetTextAction()).performTextInput("living")
                waitForIdle()
                search = SearchState.Results(hits(12), capped = false, query = "living")
                waitForIdle()
                runOnIdle { focus?.clearFocus(force = true) }
                waitForIdle()
            }
            assertEquals(TextFieldValue("living", TextRange(6)), query, "typed $typed")
            val boxes = listOf(
                onNode(hasSetTextAction(), useUnmergedTree = true).getUnclippedBoundsInRoot(),
                summaryNode().let { node -> with(density) { node.boundsInRoot.let { DpRect(it.left.toDp(), it.top.toDp(), it.right.toDp(), it.bottom.toDp()) } } },
            )
            look = Look(onAllNodes(live, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty(), boxes, onRoot().captureToImage().toPixelMap())
        }
        return look!!
    }

    /**
     * Owner's rule 1: a live count draws nothing at the default text size. The root with a typed
     * search's count, live, and the same search kept, silent, put the field and the summary node in
     * the same places and are the same pixels. QuranLabelsLayoutTest holds those places against the
     * code before round 2.
     */
    @Test
    fun aLiveCountDrawsNothingAtTheDefaultTextSize() {
        val kept = look(typed = false)
        val typed = look(typed = true)
        assertTrue(!kept.live, "the kept search's count is not live")
        assertTrue(typed.live, "the typed search's count is live")
        assertEquals(kept.boxes, typed.boxes, "the field and the summary node")
        assertEquals(kept.pixels.width to kept.pixels.height, typed.pixels.width to typed.pixels.height)
        var differ = 0
        for (y in 0 until kept.pixels.height) {
            for (x in 0 until kept.pixels.width) {
                if (kept.pixels[x, y] != typed.pixels[x, y]) differ++
            }
        }
        assertEquals(0, differ, "pixels that differ between the kept and the typed search")
    }

    /** "Al-Baqarah · 2:255" spoke the dot as a word and the reference as a clock time. */
    @Test
    fun aHitsReferenceSaysSurahAndAyah() {
        for (tag in listOf("en", "ar")) inLanguage(tag) {
            runComposeUiTest {
                setContent { Root(SearchState.Results(listOf(hit255), capped = false, query = "living")) }
                waitForIdle()
                val rtl = UiLanguage.of(getString(Res.string.ui_language)).rtl
                val spoken = (if (rtl) baqarah.nameArabic else baqarah.nameLatin) + (if (rtl) "، " else ", ") +
                    getString(Res.string.quran_ayah_n, format.localizedDigits(255))
                onNode(hasContentDescription(spoken)).assertHasClickAction()
                val nodes = onAllNodes(SemanticsMatcher("every node") { true }).fetchSemanticsNodes()
                for (node in nodes) {
                    val words = node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
                        node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
                    for (said in words) assertTrue(!said.hasDigitColonDigit(), "$tag: \"$said\" reads a reference as a clock time")
                }
            }
        }
    }

    private fun String.hasDigitColonDigit(): Boolean =
        (1 until length - 1).any { this[it] == ':' && this[it - 1].isDigit() && this[it + 1].isDigit() }

    @Test
    fun theSizeSliderIsNamedAndSaysItsSize() {
        for (enabled in listOf(true, false)) runComposeUiTest {
            setContent { Scene { Box(Modifier.width(360.dp)) { ReadingSizeSlider(ReadingSettings(arabicSizeSp = 28), enabled = enabled, onChange = {}) } } }
            waitForIdle()
            val size = getString(Res.string.quran_sheet_size)
            val slider = onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress)).fetchSemanticsNode().config
            assertEquals(listOf(size), slider.getOrNull(SemanticsProperties.ContentDescription), "enabled $enabled")
            assertEquals(format.localizedDigits(28), slider.getOrNull(SemanticsProperties.StateDescription), "enabled $enabled")
            // The caption row above it said the same, and is no stop of its own.
            onAllNodesWithText(size).assertCountEquals(0)
            onAllNodesWithText(format.localizedDigits(28)).assertCountEquals(0)
        }
    }

    /**
     * Android names the slider only if it has no semantics children: a merging node that has them
     * gets no description of its own (`…DelegateCompat.android.kt:729-739`), and TalkBack said "28,
     * Slider" with "Arabic size" heard nowhere while the slider could be moved. material3's thumb was
     * such a child, through `background`; the drawn thumb is none, enabled or not.
     */
    @Test
    fun theSizeSliderHasNoSemanticsChildrenSoAndroidSaysItsName() {
        for (enabled in listOf(true, false)) runComposeUiTest {
            setContent { Scene { Box(Modifier.width(360.dp)) { ReadingSizeSlider(ReadingSettings(arabicSizeSp = 28), enabled = enabled, onChange = {}) } } }
            waitForIdle()
            val slider = onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress), useUnmergedTree = true).fetchSemanticsNode()
            assertTrue(slider.children.isEmpty(), "enabled $enabled: the slider's semantics children ${slider.children.map { it.config }}")
            assertEquals(listOf(getString(Res.string.quran_sheet_size)), slider.config.getOrNull(SemanticsProperties.ContentDescription), "enabled $enabled")
        }
    }

    @Test
    fun aMonogramIsDecoration() = runComposeUiTest {
        setContent { Scene { ReciterMonogram(reciter, 40.dp) } }
        waitForIdle()
        onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true).assertCountEquals(0)
    }

    private companion object {
        const val FILTER = "filter"
    }
}

package world.taqwa.app.feature.tasbeeh

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import world.taqwa.app.design.TaqwaThemeBody
import world.taqwa.app.feature.prayer.inLanguage
import world.taqwa.app.i18n.LocalPlatformFormat
import world.taqwa.app.i18n.createPlatformFormat
import world.taqwa.app.resources.Res
import world.taqwa.app.resources.tasbeeh_a11y_count
import world.taqwa.app.resources.tasbeeh_a11y_count_action
import world.taqwa.app.resources.tasbeeh_a11y_name_round
import world.taqwa.app.resources.tasbeeh_a11y_next
import world.taqwa.app.resources.tasbeeh_a11y_round
import world.taqwa.app.resources.tasbeeh_a11y_set_complete
import world.taqwa.app.resources.tasbeeh_add_custom
import world.taqwa.app.resources.tasbeeh_custom_edit_title
import world.taqwa.app.resources.tasbeeh_hint
import world.taqwa.app.resources.tasbeeh_preset_subhanallah
import world.taqwa.app.resources.tasbeeh_title
import world.taqwa.app.tasbeeh.Dhikr
import world.taqwa.app.tasbeeh.DhikrPart
import world.taqwa.app.tasbeeh.TasbeehPreset
import world.taqwa.app.tasbeeh.TasbeehPresets
import world.taqwa.app.tasbeeh.TasbeehState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * What a screen reader hears on the tasbeeh (accessibility round 2, spec §1): the counting surface
 * is one node, the dhikr as its name (with the round from round 2) and the count sentence as its
 * state, with a "Count" action that is the tap's own; on iOS a live node of its own says the count;
 * the chips are radio buttons that say which is chosen, each one childless node, and a custom one
 * offers Edit dhikr; the plus is a button and the name a heading; sideways, the two panes are read
 * one at a time.
 *
 * A phrase of the reader's own is the dhikr here, so its spoken name is the phrase as typed in
 * every interface language. Expected words come from the resources and digits from the scene's own
 * format: the simulator's language decides them.
 */
@OptIn(ExperimentalTestApi::class)
class TasbeehSemanticsTest {

    private val format = createPlatformFormat()

    private val phrase = "My phrase"
    private val custom = TasbeehPreset("custom-1", listOf(DhikrPart(Dhikr("custom-1", phrase), 33)), custom = true)

    private fun customAt(count: Int, round: Int = 1) =
        TasbeehUiState(preset = custom, state = TasbeehState("custom-1", count, round), custom = listOf(custom))

    private fun digits(value: Int) = format.localizedDigits(value)

    private suspend fun countOf(count: Int, total: Int) = getString(Res.string.tasbeeh_a11y_count, digits(count), digits(total))

    @Composable
    private fun Scene(state: TasbeehUiState, width: Dp = 400.dp, height: Dp = 800.dp, onTap: () -> Unit = {}) {
        // Not TaqwaTheme: it installs the system bars' effect, which the simulator test process
        // cannot compose. The body provides everything the screen reads from the theme.
        TaqwaThemeBody(dark = false) {
            CompositionLocalProvider(LocalPlatformFormat provides format) {
                Box(Modifier.size(width, height)) {
                    TasbeehContent(
                        state = state,
                        onBack = {},
                        onTap = onTap,
                        onSelect = {},
                        onReset = {},
                        onAddCustom = { _, _ -> },
                        onUpdateCustom = { _, _, _ -> },
                        onRemoveCustom = {},
                        onLeave = {},
                    )
                }
            }
        }
    }

    /** The counting surface: the one node with a click action and a state. */
    private fun ComposeUiTest.surface(): SemanticsNodeInteraction =
        onNode(hasClickAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.StateDescription))

    private fun SemanticsNodeInteraction.state(): String? =
        fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription)

    private fun SemanticsNodeInteraction.description(): List<String>? =
        fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription)

    private val chip = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)

    /**
     * What Android reads before it names a role (`…DelegateCompat.android.kt:631`): the node's
     * `replacedChildren`, which leave out everything under a `clearAndSetSemantics`, are empty. The
     * test framework's unmerged tree keeps those children (`SemanticsNode.getChildren` includes
     * replaced semantics when merging is off), so on a node from it the condition is that the node
     * clears its children or has none.
     */
    private fun SemanticsNode.androidHasNoSemanticsChildren(): Boolean = config.isClearingSemantics || children.isEmpty()

    @Test
    fun theCountingSurfaceIsOneNodeWithTheDhikrItsCountAndACountAction() = runComposeUiTest {
        var taps = 0
        var state by mutableStateOf(customAt(12))
        setContent { Scene(state, onTap = { taps++ }) }

        val surface = onNode(hasContentDescription(phrase) and hasClickAction())
        assertEquals(listOf(phrase), surface.description(), "round 1 is the start and is not said")
        assertEquals(countOf(12, 33), surface.state())
        assertEquals(
            getString(Res.string.tasbeeh_a11y_count_action),
            surface.fetchSemanticsNode().config[SemanticsActions.OnClick].label,
            "the action's label is the clickable's own onClickLabel",
        )
        surface.performSemanticsAction(SemanticsActions.OnClick)
        waitForIdle()
        assertEquals(1, taps, "a double-tap runs what a tap runs")

        // At 0 of round 1 the hint is drawn, inside the cleared surface: the state and the action's
        // label say what it says, and no screen reader reaches it.
        state = customAt(0)
        waitForIdle()
        onAllNodesWithText(getString(Res.string.tasbeeh_hint)).assertCountEquals(0)
        assertTrue(surface().fetchSemanticsNode().config.isClearingSemantics, "the surface clears what it holds")
        assertEquals(countOf(0, 33), surface().state())
    }

    @Test
    fun aPartsEndNamesTheDhikrThatComesNext() = runComposeUiTest {
        val afterPrayer = TasbeehPresets.byId("after_prayer", emptyList())!!
        lateinit var next: String
        setContent {
            next = spokenDhikr(afterPrayer.parts[1].dhikr)
            Scene(TasbeehUiState(preset = afterPrayer, state = TasbeehState("after_prayer", 33, 1)))
        }
        assertEquals(getString(Res.string.tasbeeh_a11y_next, countOf(33, 100), next), surface().state())
    }

    /**
     * The dhikr's spoken form follows the interface (spec §1): the transliteration drawn under it in
     * a Latin-script interface (Malay's among them), the Arabic in an Arabic-script one (Persian's
     * among them), the chip's own words in Bengali and Hindi, and a phrase of the reader's own as
     * typed in all of them.
     */
    @Test
    fun theDhikrIsSaidInTheInterfacesOwnForm() {
        val subhanAllah = TasbeehPresets.byId("subhanallah", emptyList())!!.parts.single().dhikr
        for (tag in listOf("en", "fr", "tr", "id", "ms", "ar", "ur", "fa", "bn", "hi")) inLanguage(tag) {
            runComposeUiTest {
                lateinit var spoken: String
                lateinit var own: String
                lateinit var chipWords: String
                setContent {
                    spoken = spokenDhikr(subhanAllah)
                    own = spokenDhikr(custom.parts.single().dhikr)
                    chipWords = stringResource(Res.string.tasbeeh_preset_subhanallah)
                }
                waitForIdle()
                val expected = when (tag) {
                    "ar", "ur", "fa" -> subhanAllah.arabic
                    "bn", "hi" -> chipWords
                    else -> subhanAllah.transliteration
                }
                assertEquals(expected, spoken, tag)
                assertEquals(phrase, own, tag)
            }
        }
    }

    @Test
    fun theLastCountEndsTheRound() = runComposeUiTest {
        setContent { Scene(customAt(33)) }
        assertEquals(getString(Res.string.tasbeeh_a11y_set_complete, countOf(33, 33)), surface().state())
    }

    @Test
    fun aChipSaysWhetherItIsTheOneBeingCounted() = runComposeUiTest {
        setContent { Scene(customAt(12)) }
        onNode(hasText(phrase) and chip)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Selected, true))
        val chips = onAllNodes(chip, useUnmergedTree = true)
        val nodes = chips.fetchSemanticsNodes()
        assertTrue(nodes.size >= 2, "the custom chip and at least one built-in are on the row: ${nodes.size}")
        assertEquals(1, nodes.count { it.config.getOrNull(SemanticsProperties.Selected) == true }, "one chip is chosen")
        assertTrue(nodes.all { it.config.getOrNull(SemanticsProperties.Selected) != null }, "every chip says whether it is chosen")
        // Android names a role only on a node with no semantics children: each chip carries its
        // words itself, and the label Text that was its child is cleared. The dhikr block, which
        // shows the phrase too, is inside the cleared counting surface, so one node says it.
        for (node in nodes) assertTrue(node.androidHasNoSemanticsChildren(), "chip ${node.config.getOrNull(SemanticsProperties.Text)} has semantics children")
        onAllNodesWithText(phrase).assertCountEquals(1)
    }

    @Test
    fun aCustomChipOffersEditDhikr() = runComposeUiTest {
        setContent { Scene(customAt(12)) }
        val edit = getString(Res.string.tasbeeh_custom_edit_title)
        val actions = onNode(hasText(phrase) and chip).fetchSemanticsNode().config[SemanticsActions.CustomActions]
        assertEquals(listOf(edit), actions.map { it.label })
        onAllNodesWithText(edit).assertCountEquals(0)
        actions.single().action()
        waitForIdle()
        onNodeWithText(edit).assertExists("the action opens the sheet a long press opens")
    }

    /**
     * The plus is a button upright and sideways, and Android hears the role: the node has no
     * semantics children. That holds while the glyph is a bare Canvas; a Text, or a background
     * with a shape, inside the plus would become a child and silence the role.
     */
    @Test
    fun thePlusIsAButton() {
        for ((width, height) in listOf(400.dp to 800.dp, 800.dp to 400.dp)) runComposeUiTest {
            setContent { Scene(customAt(12), width = width, height = height) }
            val add = getString(Res.string.tasbeeh_add_custom)
            onNodeWithContentDescription(add)
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            val node = onNodeWithContentDescription(add, useUnmergedTree = true).fetchSemanticsNode()
            assertTrue(
                node.androidHasNoSemanticsChildren(),
                "$width x $height: the plus has semantics children ${node.children.map { it.config }}",
            )
        }
    }

    /**
     * Each chip says its own place among all the presets, upright in its row and sideways in its
     * column, wherever the list is scrolled: the list's own collection info says how many there are
     * (one row of them all upright, one column sideways), and each chip its index among
     * [TasbeehUiState.presets]. No chip's semantics parent is a selectable group: under one, Android
     * counts a chip's place among the chips composed in the list (ui 1.12.1 `CollectionInfo.android.kt`,
     * `setCollectionItemInfo`) over the chip's own, and on the emulator the reader's own phrase, the
     * eighth of eight, scrolled into view, was said to be "3 of 8" (the device step's D3). The phrase
     * here is the last of the presets and selected, so the list is scrolled to it.
     */
    @Test
    fun eachChipSaysItsPlaceAmongAllThePresets() {
        for ((width, height) in listOf(400.dp to 800.dp, 800.dp to 400.dp)) runComposeUiTest {
            val state = customAt(12)
            setContent { Scene(state, width = width, height = height) }
            waitForIdle()
            // Upright the chips run across in a row, sideways down a column.
            val across = width < height
            val what = "$width x $height"
            val count = state.presets.size
            val chips = onAllNodes(chip, useUnmergedTree = true).fetchSemanticsNodes()
            assertTrue(chips.size >= 2, "$what: ${chips.size} chips")
            for (each in chips) {
                val text = each.config.getOrNull(SemanticsProperties.Text)?.joinToString()
                val parent = each.parent
                assertTrue(
                    parent != null && SemanticsProperties.SelectableGroup !in parent.config,
                    "$what: chip $text's semantics parent is a selectable group",
                )
                val list = parent!!.config.getOrNull(SemanticsProperties.CollectionInfo)
                assertEquals(
                    if (across) 1 to count else count to 1,
                    list?.let { it.rowCount to it.columnCount },
                    "$what: the chips' list says it holds",
                )
                assertTrue(SemanticsProperties.CollectionItemInfo in each.config, "$what: chip $text says no place")
            }
            // In the order they are drawn, the chips composed are consecutive presets, the reader's own
            // phrase among them at the end.
            val places = chips
                .sortedBy { if (across) it.boundsInRoot.left else it.boundsInRoot.top }
                .map { each ->
                    val place = each.config[SemanticsProperties.CollectionItemInfo]
                    val index = if (across) place.columnIndex else place.rowIndex
                    assertEquals(0, if (across) place.rowIndex else place.columnIndex, "$what: chip $index's other axis")
                    assertEquals(1 to 1, place.rowSpan to place.columnSpan, "$what: chip $index's spans")
                    each.config.getOrNull(SemanticsProperties.Text)?.joinToString() to index
                }
            val indices = places.map { it.second }
            val ordered = if (indices.first() <= indices.last()) indices else indices.reversed()
            assertEquals((ordered.first()..ordered.last()).toList(), ordered, "$what: the chips' places in drawing order")
            assertEquals(count - 1, places.single { it.first == phrase }.second, "$what: the reader's own phrase's place")
        }
    }

    @Test
    fun theScreensNameIsAHeading() = runComposeUiTest {
        setContent { Scene(customAt(12)) }
        onNodeWithText(getString(Res.string.tasbeeh_title)).assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
    }

    @Test
    fun onIosALiveNodeSaysTheCount() = runComposeUiTest {
        var state by mutableStateOf(customAt(12))
        setContent { Scene(state) }
        val live = onNode(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
        val id = live.fetchSemanticsNode().id
        assertEquals(listOf(surface().state()!!), live.description())
        assertTrue(live.fetchSemanticsNode().children.isEmpty(), "the announcer has no children")

        state = customAt(13)
        waitForIdle()
        assertEquals(listOf(countOf(13, 33)), live.description())
        assertEquals(id, live.fetchSemanticsNode().id, "the announcer is kept, never composed anew")
    }

    @Test
    fun sidewaysTheTwoPanesAreTraversalGroups() = runComposeUiTest {
        setContent { Scene(customAt(12), width = 800.dp, height = 400.dp) }
        fun groupsAbove(node: SemanticsNode): Map<Int, SemanticsNode> {
            val groups = mutableMapOf<Int, SemanticsNode>()
            var parent = node.parent
            while (parent != null) {
                if (parent.config.getOrNull(SemanticsProperties.IsTraversalGroup) == true) groups[parent.id] = parent
                parent = parent.parent
            }
            return groups
        }
        // Sideways the surface's action says "Count" as upright, the clickable's own onClickLabel.
        assertEquals(
            getString(Res.string.tasbeeh_a11y_count_action),
            surface().fetchSemanticsNode().config[SemanticsActions.OnClick].label,
            "sideways, the action's label",
        )
        val surface = groupsAbove(
            onNode(
                hasClickAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.StateDescription),
                useUnmergedTree = true,
            ).fetchSemanticsNode(),
        )
        val chipColumn = groupsAbove(onNode(hasText(phrase) and chip, useUnmergedTree = true).fetchSemanticsNode())
        // A group holds the counting surface and no chip: the counting pane.
        assertTrue((surface.keys - chipColumn.keys).isNotEmpty(), "the counting pane is a traversal group of its own")
        // A group holds a chip and not the surface, and is not the chips' scrolling list (a lazy
        // list is a group of its own): the pane around the list, with the plus and Reset.
        val panes = (chipColumn.keys - surface.keys).map { chipColumn.getValue(it) }
            .filter { it.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) == null }
        assertEquals(1, panes.size, "the chip column is a traversal group around its list")
    }

    @Test
    fun aLaterRoundsZeroSaysTheLastRoundEnded() = runComposeUiTest {
        var state by mutableStateOf(customAt(33))
        setContent { Scene(state) }
        val id = surface().fetchSemanticsNode().id
        assertEquals(getString(Res.string.tasbeeh_a11y_set_complete, countOf(33, 33)), surface().state())
        assertEquals(listOf(phrase), surface().description())

        // The rollover: the hold takes the completed set to 0 of the next round.
        state = customAt(0, round = 2)
        waitForIdle()
        assertEquals(getString(Res.string.tasbeeh_a11y_round, countOf(0, 33), digits(2)), surface().state())
        assertEquals(listOf(getString(Res.string.tasbeeh_a11y_name_round, phrase, digits(2))), surface().description())
        assertEquals(id, surface().fetchSemanticsNode().id, "the same node, its state and name changed")
    }

    @Test
    fun theRoundIsInTheNameFromRoundTwo() = runComposeUiTest {
        setContent { Scene(customAt(12, round = 3)) }
        assertEquals(listOf(getString(Res.string.tasbeeh_a11y_name_round, phrase, digits(3))), surface().description())
        assertEquals(countOf(12, 33), surface().state(), "the count is still three words")
    }
}

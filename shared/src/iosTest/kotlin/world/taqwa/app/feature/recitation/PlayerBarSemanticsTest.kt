package world.taqwa.app.feature.recitation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString
import world.taqwa.app.design.TaqwaThemeBody
import world.taqwa.app.feature.prayer.inLanguage
import world.taqwa.app.i18n.LocalPlatformFormat
import world.taqwa.app.i18n.UiLanguage
import world.taqwa.app.i18n.createPlatformFormat
import world.taqwa.app.quran.TextKind
import world.taqwa.app.recitation.Reciter
import world.taqwa.app.resources.Res
import world.taqwa.app.resources.a11y_hours
import world.taqwa.app.resources.a11y_minutes
import world.taqwa.app.resources.duration_hours_minutes
import world.taqwa.app.resources.quran_ayah_n
import world.taqwa.app.resources.recitation_a11y_close
import world.taqwa.app.resources.recitation_a11y_go_to_playing
import world.taqwa.app.resources.recitation_a11y_next
import world.taqwa.app.resources.recitation_a11y_pause
import world.taqwa.app.resources.recitation_a11y_position
import world.taqwa.app.resources.recitation_a11y_position_state
import world.taqwa.app.resources.recitation_a11y_previous
import world.taqwa.app.resources.recitation_bar_translation
import world.taqwa.app.resources.ui_language
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * What a screen reader hears on the player bar (accessibility round 2, spec §3): the place says
 * what is playing, the surah alone while it plays and "Al-Baqarah, Ayah 255" while it is paused,
 * with "Go to the ayah being recited" as its action's label, the clickable's own; the seek line is "Position", its state in whole minutes, and a swipe
 * on it asks for the next minute rather than a fraction; the bar is one traversal group and its
 * buttons are buttons, each a node with no semantics children so that Android names the role.
 *
 * Expected words come from the resources and digits from the scene's own format: the simulator's
 * language decides them.
 */
@OptIn(ExperimentalTestApi::class)
class PlayerBarSemanticsTest {

    private val format = createPlatformFormat()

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

    private val minute = 60_000L

    /** Al-Baqarah 255 at 12:05 of 2:05:30. */
    private val bar = BarState(
        reciter = reciter,
        surah = 2,
        ayah = 255,
        ayahCount = 286,
        fraction = 0.1f,
        playing = true,
        buffering = false,
        positionMs = 12 * minute + 5_000,
        durationMs = 125 * minute + 30_000,
    )

    private class Calls {
        var opened = 0
        val seeks = mutableListOf<Float>()
        val minuteSeeks = mutableListOf<Pair<Int, Boolean>>()
    }

    @Composable
    private fun Scene(state: BarState, calls: Calls = Calls(), surahName: String = "Al-Baqarah") {
        // Not TaqwaTheme: it installs the system bars' effect, which the simulator test process
        // cannot compose. The body provides everything the bar reads from the theme.
        TaqwaThemeBody(dark = false) {
            CompositionLocalProvider(LocalPlatformFormat provides format) {
                Box(Modifier.size(400.dp, 200.dp)) {
                    PlayerBar(
                        bar = state,
                        surahName = surahName,
                        onToggle = {},
                        onNext = {},
                        onPrevious = {},
                        onOpenPicker = {},
                        onDismiss = {},
                        onOpenPlaying = { calls.opened++ },
                        onSeek = { calls.seeks += it },
                        onSeekMinute = { asked, forward -> calls.minuteSeeks += asked to forward },
                    )
                }
            }
        }
    }

    private fun digits(value: Int) = format.localizedDigits(value)

    /** The interface's list comma, as the bar joins its place: "، " under Arabic and Urdu. */
    private suspend fun comma() = if (UiLanguage.of(getString(Res.string.ui_language)).rtl) "، " else ", "

    private suspend fun ayah255() = getString(Res.string.quran_ayah_n, digits(255))

    private suspend fun minutes(n: Int) = getPluralString(Res.plurals.a11y_minutes, n, digits(n))

    private suspend fun hoursAndMinutes(h: Int, m: Int) =
        getString(Res.string.duration_hours_minutes, getPluralString(Res.plurals.a11y_hours, h, digits(h)), minutes(m))

    private fun ComposeUiTest.seekLine(): SemanticsNodeInteraction =
        onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress))

    /**
     * What Android reads before it names a role (`…DelegateCompat.android.kt:631`): the node's
     * `replacedChildren`, which leave out everything under a `clearAndSetSemantics`, are empty. The
     * test framework's unmerged tree keeps those children, so on a node from it the condition is
     * that the node clears its children or has none (Task 2's ruling).
     */
    private fun SemanticsNode.androidHasNoSemanticsChildren(): Boolean = config.isClearingSemantics || children.isEmpty()

    @Test
    fun pausedThePlaceSaysTheSurahAndTheAyah() = runComposeUiTest {
        val calls = Calls()
        setContent { Scene(bar.copy(playing = false), calls) }
        val goTo = getString(Res.string.recitation_a11y_go_to_playing)

        val place = onNode(hasContentDescription("Al-Baqarah" + comma() + ayah255()))
        val node = place.fetchSemanticsNode()
        assertEquals(listOf("Al-Baqarah" + comma() + ayah255()), node.config.getOrNull(SemanticsProperties.ContentDescription))
        assertEquals(goTo, node.config[SemanticsActions.OnClick].label, "the action's label is the clickable's own")
        assertNull(node.config.getOrNull(SemanticsProperties.Text), "the drawn name and caption are not read again after the description")
        place.performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(1, calls.opened)
        onAllNodesWithContentDescription(goTo).assertCountEquals(0)
    }

    @Test
    fun pausedWhileTheVoiceReadsThePlaceSaysSo() = runComposeUiTest {
        setContent { Scene(bar.copy(playing = false, readingAloud = TextKind.TRANSLATION)) }
        val spoken = listOf("Al-Baqarah", ayah255(), getString(Res.string.recitation_bar_translation)).joinToString(comma())
        onAllNodesWithContentDescription(spoken).assertCountEquals(1)
    }

    @Test
    fun anArabicPlaceIsJoinedByTheArabicComma() = inLanguage("ar") {
        runComposeUiTest {
            setContent { Scene(bar.copy(playing = false), surahName = "البقرة") }
            waitForIdle()
            onAllNodesWithContentDescription("البقرة، " + ayah255()).assertCountEquals(1)
        }
    }

    /** The place's node, found by its action's label, which never changes. */
    private suspend fun ComposeUiTest.placeNode(): SemanticsNode {
        val goTo = getString(Res.string.recitation_a11y_go_to_playing)
        return onNode(SemanticsMatcher("the place") { it.config.getOrNull(SemanticsActions.OnClick)?.label == goTo })
            .fetchSemanticsNode()
    }

    @Test
    fun whileItPlaysThePlaceSaysTheSurahAlone() = runComposeUiTest {
        val calls = Calls()
        setContent { Scene(bar, calls) }
        val node = placeNode()
        assertEquals(listOf("Al-Baqarah"), node.config.getOrNull(SemanticsProperties.ContentDescription))
        assertEquals(getString(Res.string.recitation_a11y_go_to_playing), node.config[SemanticsActions.OnClick].label)
        assertNull(node.config.getOrNull(SemanticsProperties.Text), "the drawn name and caption are not read again after the description")
        onAllNodesWithContentDescription("Al-Baqarah" + comma() + ayah255()).assertCountEquals(0)
        onNode(hasContentDescription("Al-Baqarah")).performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(1, calls.opened)
    }

    /**
     * TalkBack speaks a focused node's new description, so while the reciter recites the place must
     * not change as the ayah, the read-aloud word or the buffering moves (Task 11 heard "Al-Mulk,
     * Ayah 2" and then "Ayah 3" twelve seconds later over the reciter, with nothing touched). It
     * changes when the bar is paused, the listener's own act, and stays one node throughout.
     */
    @Test
    fun whileItPlaysTheAyahAndTheReadAloudWordLeaveThePlaceAsItWas() = runComposeUiTest {
        var state by mutableStateOf(bar)
        setContent { Scene(state) }
        val first = placeNode()
        val said = mutableListOf(first.config.getOrNull(SemanticsProperties.ContentDescription))
        val ids = mutableListOf(first.id)
        val moves = listOf(
            bar.copy(ayah = 256, positionMs = bar.positionMs + 20_000, fraction = 0.102f),
            bar.copy(ayah = 256, positionMs = bar.positionMs + 30_000, readingAloud = TextKind.TRANSLATION),
            bar.copy(ayah = 257, positionMs = bar.positionMs + 50_000),
            bar.copy(ayah = 257, positionMs = bar.positionMs + 60_000, readingAloud = TextKind.TAFSIR),
            bar.copy(ayah = 258, positionMs = bar.positionMs + 70_000, buffering = true),
            bar.copy(ayah = 258, positionMs = 14 * minute, buffering = false),
        )
        for (next in moves) {
            state = next
            waitForIdle()
            val node = placeNode()
            said += node.config.getOrNull(SemanticsProperties.ContentDescription)
            ids += node.id
        }
        assertEquals(listOf(listOf("Al-Baqarah")), said.distinct(), "the place changed while the reciter recited: $said")
        assertEquals(1, ids.distinct().size, "the place is a new node: $ids")

        // Paused, it says where the recitation stands: once, at the listener's own act.
        state = moves.last().copy(playing = false)
        waitForIdle()
        assertEquals(
            listOf("Al-Baqarah" + comma() + getString(Res.string.quran_ayah_n, digits(258))),
            placeNode().config.getOrNull(SemanticsProperties.ContentDescription),
        )
    }

    @Test
    fun theSeekLineIsAPositionInWholeMinutes() = runComposeUiTest {
        setContent { Scene(bar) }
        val node = seekLine().fetchSemanticsNode()
        assertEquals(listOf(getString(Res.string.recitation_a11y_position)), node.config.getOrNull(SemanticsProperties.ContentDescription))
        assertEquals(
            getString(Res.string.recitation_a11y_position_state, minutes(12), hoursAndMinutes(2, 6)),
            node.config.getOrNull(SemanticsProperties.StateDescription),
        )
        assertEquals(ProgressBarRangeInfo(12f, 0f..126f, steps = 125), node.config.getOrNull(SemanticsProperties.ProgressBarRangeInfo))
    }

    @Test
    fun aSwipeAsksForTheNextMinuteNotAFraction() = runComposeUiTest {
        val calls = Calls()
        setContent { Scene(bar, calls) }
        // Android's swipe up, range / (steps + 1) = 126 / 126.
        seekLine().performSemanticsAction(SemanticsActions.SetProgress) { assertTrue(it(13f)) }
        // CMP's iOS swipe at steps = 0 divides by zero.
        seekLine().performSemanticsAction(SemanticsActions.SetProgress) { assertTrue(it(Float.POSITIVE_INFINITY)) }
        // iOS's swipe down, range / steps = 126 / 125.
        seekLine().performSemanticsAction(SemanticsActions.SetProgress) { assertTrue(it(12f - 126f / 125f)) }
        seekLine().performSemanticsAction(SemanticsActions.SetProgress) { assertFalse(it(Float.NaN)) }
        assertEquals(listOf(13 to true, 13 to true, 11 to false), calls.minuteSeeks)
        assertTrue(calls.seeks.isEmpty(), "a swipe never goes through the tap's seek")
    }

    @Test
    fun aSecondInsideTheSameMinuteChangesNothing() = runComposeUiTest {
        var state by mutableStateOf(bar)
        setContent { Scene(state) }
        val before = seekLine().fetchSemanticsNode().config
        val stateBefore = before.getOrNull(SemanticsProperties.StateDescription)
        val rangeBefore = before.getOrNull(SemanticsProperties.ProgressBarRangeInfo)

        state = bar.copy(positionMs = 12 * minute + 50_000, fraction = 0.105f)
        waitForIdle()

        val after = seekLine().fetchSemanticsNode().config
        assertEquals(stateBefore, after.getOrNull(SemanticsProperties.StateDescription))
        assertEquals(rangeBefore, after.getOrNull(SemanticsProperties.ProgressBarRangeInfo))
    }

    @Test
    fun theBarIsOneTraversalGroup() = runComposeUiTest {
        setContent { Scene(bar) }
        val groups = onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.IsTraversalGroup, true), useUnmergedTree = true)
            .fetchSemanticsNodes()
        assertEquals(1, groups.size, "the bar is one traversal group, and nothing inside it is another")
        val group = groups.single()
        fun SemanticsNode.isInside(ancestor: SemanticsNode): Boolean {
            var at: SemanticsNode? = parent
            while (at != null) {
                if (at.id == ancestor.id) return true
                at = at.parent
            }
            return false
        }
        val close = getString(Res.string.recitation_a11y_close)
        assertTrue(onNode(hasContentDescription(close), useUnmergedTree = true).fetchSemanticsNode().isInside(group))
        assertTrue(onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress), useUnmergedTree = true).fetchSemanticsNode().isInside(group))
    }

    @Test
    fun theTransportAreButtons() = runComposeUiTest {
        setContent { Scene(bar) }
        val labels = listOf(
            getString(Res.string.recitation_a11y_previous),
            getString(Res.string.recitation_a11y_next),
            getString(Res.string.recitation_a11y_close),
            getString(Res.string.recitation_a11y_pause),
        )
        for (label in labels) {
            val node = onNode(hasContentDescription(label), useUnmergedTree = true).fetchSemanticsNode()
            assertEquals(Role.Button, node.config.getOrNull(SemanticsProperties.Role), "$label is a button")
            assertTrue(
                node.androidHasNoSemanticsChildren(),
                "$label has no semantics children, so Android names the role: ${node.children.map { it.config }}",
            )
        }
    }
}

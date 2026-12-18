package world.taqwa.app.feature.adhkar

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import org.jetbrains.compose.resources.getString
import world.taqwa.app.adhkar.AdhkarItem
import world.taqwa.app.adhkar.AdhkarKind
import world.taqwa.app.adhkar.AdhkarPhase
import world.taqwa.app.adhkar.AdhkarSet
import world.taqwa.app.adhkar.Source
import world.taqwa.app.design.LightColors
import world.taqwa.app.design.LocalTaqwaColors
import world.taqwa.app.i18n.EnglishPlatformFormat
import world.taqwa.app.i18n.LocalPlatformFormat
import world.taqwa.app.resources.Res
import world.taqwa.app.resources.adhkar_back
import world.taqwa.app.resources.adhkar_done_evening
import world.taqwa.app.resources.adhkar_done_morning
import world.taqwa.app.resources.adhkar_next_evening
import world.taqwa.app.resources.adhkar_next_morning
import world.taqwa.app.resources.adhkar_opens_at
import world.taqwa.app.resources.adhkar_progress
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The page after the last item (B31): the check and "done" belong to a set whose every item is
 * counted. A reader who swipes to the end of a set they have not finished gets the count and the
 * way back, nothing that says the set is done. The fixture is its own, two pages, so these tests
 * stay out of [AdhkarScreenTest].
 */
@OptIn(ExperimentalTestApi::class)
class AdhkarUnfinishedPageTest {

    private class Calls {
        var taps = 0
        var backs = 0
    }

    private fun item(id: String, count: Int) = AdhkarItem(
        id = id,
        hisn = 86,
        kind = AdhkarKind.DUA,
        sets = setOf(AdhkarSet.MORNING, AdhkarSet.EVENING),
        count = count,
        countDaily = false,
        quran = null,
        arabic = mapOf("both" to "x"),
        transliteration = mapOf("both" to "x"),
        sources = listOf(Source("abu_dawud", "5088")),
    )

    private fun page(id: String, target: Int, count: Int) =
        AdhkarPageUi(item(id, target), "x", "x", "x", null, count = count, target = target, done = count >= target)

    /** Two pages, the reader past the last of them: [counted] pages said in full. */
    private fun atTheEnd(counted: Int, set: AdhkarSet = AdhkarSet.MORNING): AdhkarUiState {
        val pages = listOf(page("a", 1, if (counted >= 1) 1 else 0), page("b", 1, if (counted >= 2) 1 else 0))
        return AdhkarUiState(
            set = set,
            phase = AdhkarPhase.BEST,
            until = "6:12",
            pages = pages,
            currentPage = pages.size,
            completed = counted,
            showTranslation = false,
            arabicSizeSp = 28,
            transliteration = false,
            loaded = true,
        )
    }

    @Composable
    private fun Screen(calls: Calls, shown: AdhkarUiState) {
        CompositionLocalProvider(
            LocalTaqwaColors provides LightColors,
            LocalPlatformFormat provides EnglishPlatformFormat,
        ) {
            AdhkarScreen(
                state = shown,
                onBack = { calls.backs++ },
                onSelectSet = {},
                onGoTo = {},
                onTap = { calls.taps++ },
                onPlay = null,
                playing = false,
                onOpenReading = {},
            )
        }
    }

    @Test
    fun swipingPastTheLastPageOfAnUnfinishedSetShowsNoCheckAndNoDone() = runComposeUiTest {
        val calls = Calls()
        setContent { Screen(calls, atTheEnd(counted = 0)) }
        onAllNodesWithText(getString(Res.string.adhkar_done_morning)).assertCountEquals(0)
        onAllNodesWithText(getString(Res.string.adhkar_done_evening)).assertCountEquals(0)
        onAllNodesWithText(getString(Res.string.adhkar_next_evening)).assertCountEquals(0)
        onAllNodesWithText(getString(Res.string.adhkar_next_morning)).assertCountEquals(0)
        // Once in the header and once on the page.
        onAllNodesWithText(getString(Res.string.adhkar_progress, "0", "2")).assertCountEquals(2)
        onNodeWithText(getString(Res.string.adhkar_back)).assertIsDisplayed().performClick()
        assertEquals(1, calls.backs)
        assertEquals(0, calls.taps)
    }

    @Test
    fun theUnfinishedPageShowsTheCountedNotTheVisited() = runComposeUiTest {
        setContent { Screen(Calls(), atTheEnd(counted = 1)) }
        onAllNodesWithText(getString(Res.string.adhkar_progress, "1", "2")).assertCountEquals(2)
        onAllNodesWithText(getString(Res.string.adhkar_done_morning)).assertCountEquals(0)
    }

    @Test
    fun anUnfinishedEveningFreeReadSaysNothingOfWhenItOpensOnThePage() = runComposeUiTest {
        val early = atTheEnd(counted = 0, set = AdhkarSet.EVENING).copy(phase = AdhkarPhase.NONE, until = null, opensAt = "16:55")
        setContent { Screen(Calls(), early) }
        // The header's caption only, never the page.
        onAllNodesWithText(getString(Res.string.adhkar_opens_at, "16:55")).assertCountEquals(1)
        onAllNodesWithText(getString(Res.string.adhkar_done_evening)).assertCountEquals(0)
    }

    @Test
    fun theDonePageStillShowsWhenEveryItemIsCounted() = runComposeUiTest {
        val calls = Calls()
        setContent { Screen(calls, atTheEnd(counted = 2)) }
        onNodeWithText(getString(Res.string.adhkar_done_morning)).assertIsDisplayed()
        onNodeWithText(getString(Res.string.adhkar_next_evening)).assertIsDisplayed()
        onAllNodesWithText(getString(Res.string.adhkar_back)).assertCountEquals(1)
    }
}

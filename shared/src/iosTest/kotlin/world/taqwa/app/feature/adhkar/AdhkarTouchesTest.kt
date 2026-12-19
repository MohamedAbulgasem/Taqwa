package world.taqwa.app.feature.adhkar

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.getPluralString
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
import world.taqwa.app.i18n.UiLanguage
import world.taqwa.app.i18n.uppercaseIn
import world.taqwa.app.resources.Res
import world.taqwa.app.resources.adhkar_times
import world.taqwa.app.resources.ui_language
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The Adhkar tell the display's hold (keepScreenOnUntilIdle, WP50) of every touch on the screen and
 * of every count, through onTouched: the 30 minutes start again at each. A touch is read on its way
 * down and taken from nothing, so a tap still counts and a swipe still turns the page; and a screen
 * reader's count, which comes as the page's action and never as a touch on the window, is told all
 * the same. The two-page fixture of AdhkarScreenTest: page one said three times and counted once.
 */
@OptIn(ExperimentalTestApi::class)
class AdhkarTouchesTest {

    private class Calls {
        var taps = 0
        var touches = 0
        val goTo = mutableListOf<Int>()
    }

    private fun item(id: String, count: Int) = AdhkarItem(
        id = id,
        hisn = 86,
        kind = AdhkarKind.DUA,
        sets = setOf(AdhkarSet.MORNING, AdhkarSet.EVENING),
        count = count,
        countDaily = false,
        quran = null,
        arabic = mapOf("both" to "بِسْمِ اللَّهِ"),
        transliteration = mapOf("both" to "Bismillah"),
        sources = listOf(Source("abu_dawud", "5088")),
    )

    private val state = AdhkarUiState(
        set = AdhkarSet.MORNING,
        phase = AdhkarPhase.BEST,
        until = "6:12",
        pages = listOf(
            AdhkarPageUi(item("hisn-086", 3), "بِسْمِ اللَّهِ", "Bismillah", "In the name of Allah", null, count = 1, target = 3, done = false),
            AdhkarPageUi(item("hisn-088", 1), "يَا حَيُّ يَا قَيُّومُ", "Ya Hayyu ya Qayyum", "O Ever-Living", null, count = 0, target = 1, done = false),
        ),
        currentPage = 0,
        completed = 0,
        showTranslation = true,
        arabicSizeSp = 28,
        transliteration = true,
        loaded = true,
    )

    /**
     * Not TaqwaTheme: it also installs the system-bar and keep-screen-on effects, which crash the
     * simulator test process. The colours are all the screen reads from it. Left to right whatever
     * the simulator's language, so a swipe to the left is the next page.
     */
    @Composable
    private fun Screen(calls: Calls) {
        CompositionLocalProvider(
            LocalTaqwaColors provides LightColors,
            LocalPlatformFormat provides EnglishPlatformFormat,
            LocalLayoutDirection provides LayoutDirection.Ltr,
        ) {
            Box(Modifier.size(400.dp, 800.dp)) {
                AdhkarScreen(
                    state = state,
                    onBack = {},
                    onSelectSet = {},
                    onGoTo = { calls.goTo += it },
                    onTap = { calls.taps++ },
                    onPlay = null,
                    playing = false,
                    onOpenReading = {},
                    onTouched = { calls.touches++ },
                )
            }
        }
    }

    private suspend fun ComposeUiTest.page(): SemanticsNodeInteraction {
        val label = getPluralString(Res.plurals.adhkar_times, 3, "3").uppercaseIn(UiLanguage.of(getString(Res.string.ui_language)))
        return onNode(hasText(label) and hasClickAction())
    }

    @Test
    fun aTapOnThePageCountsAndIsATouch() = runComposeUiTest {
        val calls = Calls()
        setContent { Screen(calls) }
        page().performClick()
        assertEquals(1, calls.taps, "counts")
        assertTrue(calls.touches > 0, "not a touch")
    }

    /** VoiceOver's double tap, or TalkBack's, runs the page's action: no finger reaches the window. */
    @Test
    fun aScreenReadersCountIsATouch() = runComposeUiTest {
        val calls = Calls()
        setContent { Screen(calls) }
        page().performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(1, calls.taps, "counts")
        assertEquals(1, calls.touches, "touches")
    }

    @Test
    fun aSwipeTurnsThePageAndIsATouch() = runComposeUiTest {
        val calls = Calls()
        setContent { Screen(calls) }
        page().performTouchInput { swipeLeft() }
        waitForIdle()
        assertTrue(1 in calls.goTo, "the swipe did not turn the page: ${calls.goTo}")
        assertEquals(0, calls.taps, "counts")
        assertTrue(calls.touches > 0, "not a touch")
    }
}

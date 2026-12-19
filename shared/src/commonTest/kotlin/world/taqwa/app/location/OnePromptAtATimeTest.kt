package world.taqwa.app.location

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * One permission prompt at a time (hunt-onboarding-1): a second tap on Continue while the prompt shows raises
 * nothing, the answer reaches everyone waiting for it once, and only then does a tap ask again.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class OnePromptAtATimeTest {

    @Test
    fun aSecondAskWhileOneIsPendingAsksNothingMore() {
        val prompt = OnePromptAtATime<Boolean>()
        var raised = 0
        prompt.ask { raised++ }
        prompt.ask { raised++ }
        assertEquals(1, raised)
    }

    @Test
    fun theAnswerSettlesEveryWaitingCallerOnce() = runTest {
        val prompt = OnePromptAtATime<LocationPermission>()
        var raised = 0
        val answers = mutableListOf<LocationPermission>()
        val first = async { answers += prompt.askAndWait { raised++ } }
        val second = async { answers += prompt.askAndWait { raised++ } }
        runCurrent()
        prompt.settle(LocationPermission.GRANTED)
        prompt.settle(LocationPermission.DENIED)
        runCurrent()
        assertTrue(first.isCompleted, "the first caller has its answer")
        assertTrue(second.isCompleted, "the second caller has its answer")
        assertEquals(listOf(LocationPermission.GRANTED, LocationPermission.GRANTED), answers)
        assertEquals(1, raised)
    }

    @Test
    fun afterAnAnswerANewAskAsksAgain() {
        val prompt = OnePromptAtATime<Boolean>()
        var raised = 0
        prompt.ask { raised++ }
        prompt.settle(false)
        prompt.ask { raised++ }
        assertEquals(2, raised)
    }

    @Test
    fun aCallerThatStopsWaitingLeavesTheOthersTheirAnswer() = runTest {
        val prompt = OnePromptAtATime<LocationPermission>()
        val first = async { prompt.askAndWait {} }
        val second = async { prompt.askAndWait {} }
        runCurrent()
        first.cancel()
        runCurrent()
        prompt.settle(LocationPermission.DENIED)
        runCurrent()
        assertTrue(second.isCompleted, "the second caller has its answer")
        assertEquals(LocationPermission.DENIED, second.await())
    }

    @Test
    fun anAnswerWithNothingAskedIsNotKeptForTheNextAsk() = runTest {
        val prompt = OnePromptAtATime<LocationPermission>()
        prompt.settle(LocationPermission.DENIED)
        var raised = 0
        val next = async { prompt.askAndWait { raised++ } }
        runCurrent()
        assertEquals(1, raised)
        assertFalse(next.isCompleted, "the next ask waits for its own answer")
        prompt.settle(LocationPermission.GRANTED)
        assertEquals(LocationPermission.GRANTED, next.await())
    }

    @Test
    fun aPromptThatCouldNotBeRaisedLeavesTheNextTapFreeToAsk() {
        val prompt = OnePromptAtATime<Boolean>()
        assertFailsWith<IllegalStateException> { prompt.ask { error("no prompt to raise") } }
        var raised = 0
        prompt.ask { raised++ }
        assertEquals(1, raised)
    }
}

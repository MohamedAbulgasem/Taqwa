package world.taqwa.app.location

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CompletableDeferred
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Onboarding's Continue on the iPhone (hunt-onboarding-1): a second tap while the location dialog shows asks for
 * nothing, so its answer moves the flow once, and after the answer a tap asks again.
 */
@OptIn(ExperimentalTestApi::class)
class LocationPermissionRequesterTest {

    /** A dialog that stays up until the test answers it. */
    private class Dialog : LocationProvider {
        var asked = 0
        var answer = CompletableDeferred<LocationPermission>()
        override suspend fun permission() = LocationPermission.NOT_REQUESTED
        override suspend fun requestPermission(): LocationPermission {
            asked++
            return answer.await()
        }
        override suspend fun currentCoordinates(): Pair<Double, Double>? = null
        override suspend fun lastKnownCoordinates(): Pair<Double, Double>? = null
    }

    @Test
    fun aSecondTapWhileTheDialogShowsAsksNothing() = runComposeUiTest {
        val dialog = Dialog()
        val answers = mutableListOf<LocationPermission>()
        setContent {
            val repository = remember { LocationRepository(dialog) }
            val ask = rememberLocationPermissionRequester(repository) { answers += it }
            Box(Modifier.size(48.dp).testTag("continue").clickable(onClick = ask))
        }
        onNodeWithTag("continue").performClick()
        onNodeWithTag("continue").performClick()
        waitForIdle()
        assertEquals(1, dialog.asked, "dialogs asked for")
        dialog.answer.complete(LocationPermission.GRANTED)
        waitUntil("the answer", timeoutMillis = 5_000) { answers.isNotEmpty() }
        waitForIdle()
        assertEquals(listOf(LocationPermission.GRANTED), answers)
    }

    @Test
    fun afterTheAnswerATapAsksAgain() = runComposeUiTest {
        val dialog = Dialog()
        val answers = mutableListOf<LocationPermission>()
        setContent {
            val repository = remember { LocationRepository(dialog) }
            val ask = rememberLocationPermissionRequester(repository) { answers += it }
            Box(Modifier.size(48.dp).testTag("continue").clickable(onClick = ask))
        }
        onNodeWithTag("continue").performClick()
        waitForIdle()
        dialog.answer.complete(LocationPermission.DENIED)
        waitUntil("the answer", timeoutMillis = 5_000) { answers.isNotEmpty() }
        dialog.answer = CompletableDeferred()
        onNodeWithTag("continue").performClick()
        waitForIdle()
        assertEquals(2, dialog.asked, "dialogs asked for")
    }
}

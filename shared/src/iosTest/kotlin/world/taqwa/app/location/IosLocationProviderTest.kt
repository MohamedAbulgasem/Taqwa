package world.taqwa.app.location

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import platform.CoreLocation.CLAuthorizationStatus
import platform.CoreLocation.CLLocationManager
import platform.CoreLocation.kCLAuthorizationStatusAuthorizedWhenInUse
import platform.CoreLocation.kCLAuthorizationStatusDenied
import platform.CoreLocation.kCLAuthorizationStatusNotDetermined
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The iPhone's location dialog, asked for again while it shows (hunt-onboarding-1). requestPermission joins the ask
 * already waiting instead of replacing it: one dialog, and its answer, or the minute, settles every caller at once.
 * Before, the latest caller took the answer and the first waited out its minute, then moved onboarding again.
 *
 * The provider's two parameters play iOS and the person: the grant iOS holds, and the dialogs raised. An answer
 * reaches the provider the way iOS sends it, through the manager's delegate.
 */
@OptIn(ExperimentalCoroutinesApi::class, ExperimentalForeignApi::class)
class IosLocationProviderTest {

    @BeforeTest
    fun mainDispatcher() = Dispatchers.setMain(StandardTestDispatcher())

    @AfterTest
    fun resetMainDispatcher() = Dispatchers.resetMain()

    private class Phone {
        var status: CLAuthorizationStatus = kCLAuthorizationStatusNotDetermined
        val dialogs = mutableListOf<CLLocationManager>()
        val provider = IosLocationProvider(authorizationStatus = { status }, askWhenInUse = { dialogs += it })

        /** iOS tells the manager's delegate the grant is now [status], as it does when the person answers. */
        fun tell(status: CLAuthorizationStatus) {
            this.status = status
            val manager = dialogs.last()
            manager.delegate?.locationManagerDidChangeAuthorization(manager)
        }
    }

    @Test
    fun aSecondAskWhileTheDialogShowsJoinsIt() = runTest {
        val phone = Phone()
        val first = async { phone.provider.requestPermission() }
        val second = async { phone.provider.requestPermission() }
        runCurrent()
        assertEquals(1, phone.dialogs.size, "dialogs raised")
        phone.tell(kCLAuthorizationStatusAuthorizedWhenInUse)
        runCurrent()
        assertTrue(first.isCompleted, "the first ask is answered with the dialog, not a minute later")
        assertTrue(second.isCompleted, "the second ask is answered with the dialog")
        assertEquals(LocationPermission.GRANTED, first.await())
        assertEquals(LocationPermission.GRANTED, second.await())
    }

    @Test
    fun anAskThatStopsWaitingLeavesTheOtherItsAnswer() = runTest {
        val phone = Phone()
        val first = async { phone.provider.requestPermission() }
        runCurrent()
        val second = async { phone.provider.requestPermission() }
        runCurrent()
        first.cancel()
        runCurrent()
        phone.tell(kCLAuthorizationStatusDenied)
        runCurrent()
        assertTrue(second.isCompleted, "the second ask is answered with the dialog")
        assertEquals(LocationPermission.DENIED, second.await())
    }

    @Test
    fun theMinuteAnswersEveryAskOnceAndTheNextAskRaisesTheDialogAgain() = runTest {
        val phone = Phone()
        val first = async { phone.provider.requestPermission() }
        advanceTimeBy(30_000)
        runCurrent()
        val second = async { phone.provider.requestPermission() }
        advanceTimeBy(30_001)
        runCurrent()
        assertTrue(first.isCompleted, "the first ask's minute is up")
        assertTrue(second.isCompleted, "the minute answers the ask that joined it too")
        assertEquals(LocationPermission.NOT_REQUESTED, first.await())
        assertEquals(LocationPermission.NOT_REQUESTED, second.await())
        val next = async { phone.provider.requestPermission() }
        runCurrent()
        assertEquals(2, phone.dialogs.size, "dialogs raised")
        phone.tell(kCLAuthorizationStatusAuthorizedWhenInUse)
        runCurrent()
        assertEquals(LocationPermission.GRANTED, next.await())
    }

    @Test
    fun theManagersUndeterminedCallIsNoAnswer() = runTest {
        val phone = Phone()
        val ask = async { phone.provider.requestPermission() }
        runCurrent()
        phone.tell(kCLAuthorizationStatusNotDetermined)
        runCurrent()
        assertFalse(ask.isCompleted, "still waiting for the person")
        phone.tell(kCLAuthorizationStatusDenied)
        runCurrent()
        assertEquals(LocationPermission.DENIED, ask.await())
    }
}

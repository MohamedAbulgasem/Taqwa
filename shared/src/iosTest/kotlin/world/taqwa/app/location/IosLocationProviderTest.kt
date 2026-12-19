package world.taqwa.app.location

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import platform.CoreLocation.CLAuthorizationStatus
import platform.CoreLocation.CLLocation
import platform.CoreLocation.CLLocationCoordinate2DMake
import platform.CoreLocation.CLLocationManager
import platform.CoreLocation.kCLAuthorizationStatusAuthorizedWhenInUse
import platform.CoreLocation.kCLAuthorizationStatusDenied
import platform.CoreLocation.kCLAuthorizationStatusNotDetermined
import platform.Foundation.NSDate
import platform.Foundation.NSError
import platform.Foundation.dateByAddingTimeInterval
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.TimeSource

/**
 * The iPhone's location dialog, asked for again while it shows (hunt-onboarding-1). requestPermission joins the ask
 * already waiting instead of replacing it: one dialog, and its answer, or the minute, settles every caller at once.
 * Before, the latest caller took the answer and the first waited out its minute, then moved onboarding again.
 *
 * And a fix, asked for again while the first is coming (hunt-concurrency-1): every caller shares one fix asked of iOS,
 * and each waits for it within its own 15 s. Before, the latest caller took the only slot, so the first waited out
 * its 15 s and stored the old cache over the new place, and the first caller's limit emptied the slot the second
 * held, so a fix that came after it reached nobody.
 *
 * The provider's parameters play iOS and the person: the grant iOS holds, the dialogs raised, the fixes asked for,
 * iOS's last fix for the app, and the clock. An answer reaches the provider the way iOS sends it, through the
 * manager's delegate.
 */
@OptIn(ExperimentalCoroutinesApi::class, ExperimentalForeignApi::class)
class IosLocationProviderTest {

    @BeforeTest
    fun mainDispatcher() = Dispatchers.setMain(StandardTestDispatcher())

    @AfterTest
    fun resetMainDispatcher() = Dispatchers.resetMain()

    private class Phone(clock: TimeSource = TimeSource.Monotonic) {
        var status: CLAuthorizationStatus = kCLAuthorizationStatusNotDetermined
        val dialogs = mutableListOf<CLLocationManager>()

        /** The fixes asked of iOS, in order: the manager each was asked of. */
        val fixesAsked = mutableListOf<CLLocationManager>()

        /** iOS's last fix for the app, if it holds one. */
        var cache: CLLocation? = null

        val provider = IosLocationProvider(
            authorizationStatus = { status },
            askWhenInUse = { dialogs += it },
            requestLocation = { fixesAsked += it },
            cachedLocation = { cache },
            clock = clock,
        )

        /** iOS tells the manager's delegate the grant is now [status], as it does when the person answers. */
        fun tell(status: CLAuthorizationStatus) {
            this.status = status
            val manager = dialogs.last()
            manager.delegate?.locationManagerDidChangeAuthorization(manager)
        }

        /** iOS gives the manager's delegate a fix at [place], as it does when a fix asked for comes. */
        fun deliver(place: Pair<Double, Double>) {
            val manager = fixesAsked.last()
            val fix = CLLocation(latitude = place.first, longitude = place.second)
            manager.delegate?.locationManager(manager, didUpdateLocations = listOf(fix))
        }

        /** iOS tells the manager's delegate it found no fix (kCLErrorLocationUnknown), as when a fix asked for fails. */
        fun fail() {
            val manager = fixesAsked.last()
            manager.delegate?.locationManager(manager, didFailWithError = NSError.errorWithDomain("kCLErrorDomain", 0, null))
        }
    }

    /**
     * A phone with location allowed While Using, on the test's virtual clock. With [cache], iOS holds [OLD_PLACE] as
     * its last fix for the app, ten minutes old: where the phone was before a journey.
     */
    private fun TestScope.grantedPhone(cache: Boolean = false) = Phone(testScheduler.timeSource).apply {
        status = kCLAuthorizationStatusAuthorizedWhenInUse
        if (cache) {
            this.cache = CLLocation(
                coordinate = CLLocationCoordinate2DMake(OLD_PLACE.first, OLD_PLACE.second),
                altitude = 0.0,
                horizontalAccuracy = 100.0,
                verticalAccuracy = -1.0,
                timestamp = NSDate().dateByAddingTimeInterval(-600.0),
            )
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

    /** The finding's main case: after a journey, two quick taps on Use my location while the first fix is coming. */
    @Test
    fun twoAsksWhileAFixIsComingAskOnceAndBothGetIt() = runTest {
        val phone = grantedPhone(cache = true)
        val first = async { phone.provider.currentFix() }
        val second = async { phone.provider.currentFix() }
        runCurrent()
        assertEquals(1, phone.fixesAsked.size, "fixes asked of iOS")
        advanceTimeBy(2_000)
        phone.deliver(NEW_PLACE)
        runCurrent()
        assertTrue(first.isCompleted, "the first ask has the fix when it comes")
        assertTrue(second.isCompleted, "the second ask has the fix when it comes")
        assertEquals(LocationFix(NEW_PLACE.first, NEW_PLACE.second, fresh = true), first.await())
        assertEquals(LocationFix(NEW_PLACE.first, NEW_PLACE.second, fresh = true), second.await())
    }

    /** The finding's variant: onboarding's ask gives up at its 15 s while the Prayer screen's ask still waits. */
    @Test
    fun anAskThatGivesUpLeavesTheOtherItsLateFix() = runTest {
        val phone = grantedPhone()
        val first = async { phone.provider.currentFix() }
        runCurrent()
        advanceTimeBy(5_000)
        val second = async { phone.provider.currentFix() }
        runCurrent()
        advanceTimeBy(10_000)
        runCurrent()
        assertTrue(first.isCompleted, "the first ask gives up at its own 15 s")
        assertNull(first.await(), "the first ask has no fix")
        advanceTimeBy(1_000)
        phone.deliver(NEW_PLACE)
        runCurrent()
        assertTrue(second.isCompleted, "the second ask has the fix that came after the first gave up")
        assertEquals(LocationFix(NEW_PLACE.first, NEW_PLACE.second, fresh = true), second.await())
    }

    @Test
    fun anAskAfterARequestThatWasNeverAnsweredAsksAgain() = runTest {
        val phone = grantedPhone()
        val first = async { phone.provider.currentFix() }
        advanceTimeBy(15_000)
        runCurrent()
        assertTrue(first.isCompleted, "the first ask gives up at its 15 s")
        assertNull(first.await(), "the first ask has no fix")
        val next = async { phone.provider.currentFix() }
        runCurrent()
        assertEquals(2, phone.fixesAsked.size, "fixes asked of iOS")
        phone.deliver(NEW_PLACE)
        runCurrent()
        assertTrue(next.isCompleted, "the next ask has its fix")
        assertEquals(LocationFix(NEW_PLACE.first, NEW_PLACE.second, fresh = true), next.await())
    }

    /** A screen that asked and was left, while Use my location still waits on the root scope. */
    @Test
    fun anAskThatIsCancelledLeavesTheOtherItsFix() = runTest {
        val phone = grantedPhone(cache = true)
        val first = async { phone.provider.currentFix() }
        runCurrent()
        val second = async { phone.provider.currentFix() }
        runCurrent()
        first.cancel()
        runCurrent()
        phone.deliver(NEW_PLACE)
        runCurrent()
        assertTrue(second.isCompleted, "the second ask has the fix")
        assertEquals(LocationFix(NEW_PLACE.first, NEW_PLACE.second, fresh = true), second.await())
    }

    /**
     * An ask that joined late outlives the first ask's 15 s, by up to 15 s more. A third ask then finds the fix asked
     * for too long ago and asks again; the second, still within its own 15 s, gets that fix too.
     */
    @Test
    fun aJoinerStillWaitingWhenTheFixIsAskedAgainGetsIt() = runTest {
        val phone = grantedPhone()
        val first = async { phone.provider.currentFix() }
        runCurrent()
        advanceTimeBy(10_000)
        val second = async { phone.provider.currentFix() }
        runCurrent()
        advanceTimeBy(5_000)
        runCurrent()
        assertTrue(first.isCompleted, "the first ask gives up at its own 15 s")
        advanceTimeBy(1_000)
        val third = async { phone.provider.currentFix() }
        runCurrent()
        phone.deliver(NEW_PLACE)
        runCurrent()
        assertTrue(second.isCompleted, "the second ask, still within its own 15 s, has the fix")
        assertEquals(LocationFix(NEW_PLACE.first, NEW_PLACE.second, fresh = true), second.await())
        assertEquals(LocationFix(NEW_PLACE.first, NEW_PLACE.second, fresh = true), third.await())
        assertEquals(2, phone.fixesAsked.size, "fixes asked of iOS: the first, and again past its 15 s")
    }

    @Test
    fun aFailureAnswersEveryAskAtOnceAndTheNextAskAsksAgain() = runTest {
        val phone = grantedPhone()
        val first = async { phone.provider.currentFix() }
        val second = async { phone.provider.currentFix() }
        runCurrent()
        advanceTimeBy(2_000)
        phone.fail()
        runCurrent()
        assertTrue(first.isCompleted, "the failure answers the first ask")
        assertTrue(second.isCompleted, "the failure answers the second ask")
        assertNull(first.await(), "the first ask has no fix")
        assertNull(second.await(), "the second ask has no fix")
        val next = async { phone.provider.currentFix() }
        runCurrent()
        assertEquals(2, phone.fixesAsked.size, "fixes asked of iOS: the one that failed, and the next ask's")
        phone.deliver(NEW_PLACE)
        runCurrent()
        assertEquals(LocationFix(NEW_PLACE.first, NEW_PLACE.second, fresh = true), next.await())
    }

    private companion object {
        /** Where iOS last saw the phone, before the journey: Tripoli. */
        val OLD_PLACE = 32.8872 to 13.1913

        /** Where the phone is now: Istanbul. */
        val NEW_PLACE = 41.0082 to 28.9784
    }
}

package world.taqwa.app.wear

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Looper
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import world.taqwa.app.wear.complication.NextPrayerSourceTest

/**
 * The `DEBUG_FEED` broadcast's `iqama` extra, sent as `tools/watchface/lib.sh` sends it: named, and
 * ordered, as `am broadcast` sends every one, so that the receiver's last line can be read. The
 * debug build's own manifest and assets answer it (`SampleFeedTest` holds what is stored for it).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = NextPrayerSourceTest.StoreOnlyApp::class)
class DebugFeedReceiverTest {

    private val app: TaqwaWearApp get() = RuntimeEnvironment.getApplication() as TaqwaWearApp

    /** 14:58 on Thursday 5 November 2026 in Johannesburg. */
    private val epoch = 1_793_883_480L

    /** Sends the broadcast with [extras] beside the epoch: the code and the line `am` prints for it. */
    private fun send(extras: Intent.() -> Unit = {}): Pair<Int, String?> {
        var answer: Pair<Int, String?>? = null
        val last = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                answer = resultCode to resultData
            }
        }
        val intent = Intent(DebugFeedReceiver.ACTION)
            .setClassName(app, "world.taqwa.app.wear.DebugFeedReceiver")
            .putExtra(DebugFeedReceiver.EXTRA_EPOCH, epoch)
            .apply(extras)
        app.sendOrderedBroadcast(intent, null, last, null, Activity.RESULT_FIRST_USER, null, null)
        shadowOf(Looper.getMainLooper()).idle()
        return assertNotNull(answer, "no answer came")
    }

    @Test
    fun withoutTheExtraTheSampleIsStoredAsItAlwaysWasAndTheLineSaysNothingNew() {
        assertEquals(Activity.RESULT_OK to "ACCEPTED for epoch 1793883480", send())
        assertEquals(SampleFeed.redate(TestFeeds.sample, epoch), app.feedStore.read())

        assertEquals(Activity.RESULT_OK to "ACCEPTED for epoch 1793883480, sample ar-sa", send { putExtra("sample", "ar-sa") })
        assertEquals(SampleFeed.redate(TestFeeds.other("ar-sa"), epoch), app.feedStore.read())
    }

    @Test
    fun theExtraGivesTheSampleAnIqamaThatManyMinutesAfterEachAdhan() {
        assertEquals(
            Activity.RESULT_OK to "ACCEPTED for epoch 1793883480, an iqama 10 min after each adhan",
            send { putExtra("iqama", 10) },
        )
        assertEquals(TestFeeds.withIqama(SampleFeed.redate(TestFeeds.sample, epoch), everyPrayer = 10), app.feedStore.read())

        assertEquals(
            Activity.RESULT_OK to "ACCEPTED for epoch 1793883480, sample ar-ly12, an iqama 5 min after each adhan",
            send { putExtra("sample", "ar-ly12").putExtra("iqama", 5) },
        )
        assertEquals(TestFeeds.withIqama(SampleFeed.redate(TestFeeds.other("ar-ly12"), epoch), everyPrayer = 5), app.feedStore.read())
    }

    @Test
    fun aPlainBroadcastAfterwardsTakesTheIqamasAway() {
        send { putExtra("iqama", 10) }
        assertNotNull(assertNotNull(app.feedStore.read()).ui.iqama)

        send()

        assertEquals(SampleFeed.redate(TestFeeds.sample, epoch), app.feedStore.read())
    }

    @Test
    fun anIqamaThatIsNoWholeNumberOfMinutesIsRefusedAndNothingIsStored() {
        val refused = Activity.RESULT_CANCELED to "iqama is not a number of minutes, 1 or more"
        assertEquals(refused, send { putExtra("iqama", 0) }, "--ei iqama 0")
        assertEquals(refused, send { putExtra("iqama", -5) }, "--ei iqama -5")
        assertEquals(refused, send { putExtra("iqama", "ten") }, "--es iqama ten")
        assertNull(app.feedStore.read())
    }
}

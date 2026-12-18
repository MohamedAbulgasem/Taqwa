package world.taqwa.app

import android.content.Intent
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/**
 * [launchDecision]: what `MainActivity.onCreate` does with the intent its window was created for. Each intent is
 * shaped as Android 16 handed it over on the emulator (`dumpsys activity activities`, 18 December 2026): the Pixel
 * launcher's tap on the icon, the ayah widget's tap and an adhkar reminder's.
 */
class LaunchDecisionTest {

    @Test
    fun theIconTappedOverAWidgetStartedTaskClosesTheNewWindow() {
        // The task was started by the ayah widget, so its root intent is OPEN_AYAH with a data URI. The launcher's
        // MAIN and LAUNCHER do not match it, and Android puts a second MainActivity on top of the same task instead of
        // bringing the task forward: Back on its Prayer screen then landed in the first window.
        assertEquals(LaunchDecision.FINISH, decide(isTaskRoot = false, intent = icon))
    }

    @Test
    fun thePrayerTimesWidgetTappedOverARunningTaqwaClosesTheNewWindow() {
        // The Prayer times widget's tap is MAIN and LAUNCHER, but Glance gives its intent a data URI of its own
        // (glance-action:), so it matches no task's root: Android stacked a second MainActivity over any running
        // Taqwa, one the icon started included, and Back on its Prayer screen landed in the first.
        assertEquals(LaunchDecision.FINISH, decide(isTaskRoot = false, intent = prayerWidgetTap))
    }

    @Test
    fun theIconOnAColdStartOpensTheWindowItCreates() {
        assertEquals(LaunchDecision.RECORD, decide(isTaskRoot = true, intent = icon))
    }

    @Test
    fun aWidgetTapThatStartsTaqwaIsRecorded() {
        assertEquals(LaunchDecision.RECORD, decide(isTaskRoot = true, intent = widgetTap))
    }

    @Test
    fun aReminderTapThatStartsTaqwaIsRecorded() {
        // The reminder's tap is the launcher intent itself (getLaunchIntentForPackage) with the adhkar extra, so a
        // window it starts at the bottom of its task is never mistaken for a second one.
        assertEquals(LaunchDecision.RECORD, decide(isTaskRoot = true, intent = reminderTap))
    }

    @Test
    fun aLauncherIntentStartedInsideAnotherAppsTaskIsNotClosed() {
        // No FLAG_ACTIVITY_NEW_TASK: another app started Taqwa inside its own task, so the window under this one is
        // that app's, and closing this one would open nothing.
        val inAnotherTask = icon.copy(flags = 0)
        assertEquals(LaunchDecision.RECORD, decide(isTaskRoot = false, intent = inAnotherTask))
    }

    @Test
    fun onlyTheLaunchersOwnIntentClosesASecondWindow() {
        assertEquals(LaunchDecision.RECORD, decide(isTaskRoot = false, intent = widgetTap))
        assertEquals(LaunchDecision.RECORD, decide(isTaskRoot = false, intent = icon.copy(categories = null)))
        assertEquals(LaunchDecision.RECORD, decide(isTaskRoot = false, intent = icon.copy(action = null)))
    }

    @Test
    fun aWindowCreatedAgainWithItsStateIsNeverClosed() {
        // A second window the person already has, recreated: it is never closed under them.
        assertNotEquals(LaunchDecision.FINISH, decide(isTaskRoot = false, intent = icon, restored = true))
    }

    @Test
    fun aRecentsReturnAfterTheProcessWasKilledRecordsNothing() {
        // Home, the system kills the process, and Recents brings the window back: Android creates it again with
        // its saved state and the intent it was first created for, extras and all. The reminder's session, or the
        // widget's ayah, was pushed again over the screen the person had moved on to.
        assertEquals(LaunchDecision.IGNORE, decide(isTaskRoot = true, intent = reminderTap, restored = true))
        assertEquals(LaunchDecision.IGNORE, decide(isTaskRoot = true, intent = widgetTap, restored = true))
    }

    @Test
    fun aRecentsRelaunchOfATaskWithNoWindowLeftRecordsNothing() {
        // A task in Recents with no window left is started again from its first intent, with
        // FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY added and no saved state: the old tap, not a new one.
        val history = Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY
        val reminderAgain = reminderTap.copy(flags = reminderTap.flags or history)
        val widgetAgain = widgetTap.copy(flags = widgetTap.flags or history)
        assertEquals(LaunchDecision.IGNORE, decide(isTaskRoot = true, intent = reminderAgain))
        assertEquals(LaunchDecision.IGNORE, decide(isTaskRoot = true, intent = widgetAgain))
    }

    @Test
    fun aRotationRecordsNothing() {
        // Taqwa's manifest takes rotation itself, so this stands for any change it does not take: the same window
        // created again with its state, at the bottom of its task or over another.
        assertEquals(LaunchDecision.IGNORE, decide(isTaskRoot = true, intent = widgetTap, restored = true))
        assertEquals(LaunchDecision.IGNORE, decide(isTaskRoot = false, intent = icon, restored = true))
    }

    private data class Shape(val action: String?, val categories: Set<String>?, val flags: Int)

    private fun decide(isTaskRoot: Boolean, intent: Shape, restored: Boolean = false): LaunchDecision =
        launchDecision(
            isTaskRoot = isTaskRoot,
            restored = restored,
            action = intent.action,
            categories = intent.categories,
            flags = intent.flags,
        )

    private val launcher = setOf(Intent.CATEGORY_LAUNCHER)

    /** The Pixel launcher's tap on the icon: flg=0x10600000 over a running task. */
    private val icon = Shape(
        Intent.ACTION_MAIN,
        launcher,
        Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED or
            Intent.FLAG_ACTIVITY_BROUGHT_TO_FRONT,
    )

    /** The Prayer times widget's tap (TaqwaGlanceWidget's launchIntent through Glance): flg=0x10400000. */
    private val prayerWidgetTap = Shape(
        Intent.ACTION_MAIN,
        launcher,
        Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_BROUGHT_TO_FRONT,
    )

    /** The ayah widget's tap (TaqwaAyahGlanceWidget): flg=0x34000000 and no category. */
    private val widgetTap = Shape(
        "world.taqwa.app.OPEN_AYAH",
        null,
        Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP,
    )

    /** An adhkar reminder's tap (PrayerAlarmReceiver): the launcher intent with NOTIFICATION_TAP_FLAGS. */
    private val reminderTap = Shape(
        Intent.ACTION_MAIN,
        launcher,
        Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP,
    )
}

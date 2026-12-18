package world.taqwa.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import world.taqwa.app.di.appContainer
import world.taqwa.app.nav.LaunchRequests

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val decision = launchDecision(
            isTaskRoot = isTaskRoot,
            restored = savedInstanceState != null,
            action = intent?.action,
            categories = intent?.categories,
            flags = intent?.flags ?: 0,
        )
        if (decision == LaunchDecision.FINISH) {
            // A second Taqwa over the first, from the icon: the first keeps the screen the person
            // left, and takes whatever this one carried from LaunchRequests.
            recordAyahRequest(intent)
            finish()
            return
        }
        // appContext is now assigned in TaqwaApplication.onCreate, which runs before this on
        // every launch path, including a cold boot receiver.
        enableEdgeToEdge()
        // Before setContent, so a cold tap has its request pending by the time App composes and
        // starts collecting (design spec §8). Only a tap made now: a window the system creates
        // again is handed its first intent back, whose request was acted on then.
        if (decision == LaunchDecision.RECORD) recordAyahRequest(intent)
        setContent {
            App(appContainer)
        }
    }

    /**
     * The warm half: a tap that lands on an activity instance the platform decided to reuse
     * arrives here instead of in `onCreate`. Both paths have to be covered — which of the two a
     * given tap takes is the platform's decision, not this app's, and `onCreate` alone would
     * leave the widget doing nothing at all on whichever taps went the other way.
     */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        recordAyahRequest(intent)
        // Kept as the activity's current intent so a later getIntent() agrees with what was acted
        // on, matching what the platform does for onCreate's. Only this process's copy: a window
        // the system creates again is handed the intent it was first created for, which onCreate
        // then leaves alone (launchDecision).
        setIntent(intent)
    }

    /**
     * Hands a widget tap's ayah to [LaunchRequests], which `App` collects once onboarding is out
     * of the way.
     *
     * The two extras are plain ints put on the intent by the ayah widget's click action. Both
     * must be present and positive: a launch from the app icon or from a prayer widget carries
     * neither, and a half-filled intent is a bug that should open the Prayer screen rather than a
     * surah zero.
     */
    private fun recordAyahRequest(intent: Intent?) {
        val surah = intent?.getIntExtra(EXTRA_OPEN_SURAH, 0) ?: 0
        val ayah = intent?.getIntExtra(EXTRA_OPEN_AYAH, 0) ?: 0
        // The activity is exported and now carries a filter for this intent, so the extras are
        // untrusted: only a real surah number gets through (iOSApp.swift makes the same check).
        if (surah in 1..LAST_SURAH && ayah > 0) LaunchRequests.openAyah(surah, ayah)
        // The media notification's tap (recitation spec §15.5): not an ayah but "the one being
        // recited", resolved by App once it is in front.
        if (intent?.getBooleanExtra(LaunchRequests.ANDROID_EXTRA_OPEN_PLAYING, false) == true) {
            LaunchRequests.openPlaying()
        }
        // An adhkar reminder's tap (adhkar spec §5): "morning" or "evening", that set's session.
        // Untrusted like the rest, so anything else is dropped inside LaunchRequests.
        LaunchRequests.openAdhkarFromExtra(intent?.getStringExtra(LaunchRequests.ANDROID_EXTRA_OPEN_ADHKAR))
        // Stripped once recorded, from this process's copy only: a window the system creates again
        // is handed its own copy back, extras and all, and onCreate leaves that one alone.
        intent?.removeExtra(EXTRA_OPEN_SURAH)
        intent?.removeExtra(EXTRA_OPEN_AYAH)
        intent?.removeExtra(LaunchRequests.ANDROID_EXTRA_OPEN_PLAYING)
        intent?.removeExtra(LaunchRequests.ANDROID_EXTRA_OPEN_ADHKAR)
    }

    private companion object {
        const val EXTRA_OPEN_SURAH = "open_surah"
        private const val LAST_SURAH = 114
        const val EXTRA_OPEN_AYAH = "open_ayah"
    }
}

/** What [MainActivity.onCreate] does with the intent its window was created for. */
internal enum class LaunchDecision {
    /** A tap made now: its requests are recorded for `App` to act on. */
    RECORD,

    /**
     * A tap the system handed back rather than one made now: nothing is recorded, and the window
     * opens where `App` starts.
     */
    IGNORE,

    /**
     * The launcher's start of a second Taqwa window over the one already in Taqwa's task: its
     * requests are recorded, for that window to take from the process-wide [LaunchRequests], and
     * the new one closes before it draws.
     */
    FINISH,
}

/**
 * What [MainActivity.onCreate] does with the intent its window was created for: [isTaskRoot] is
 * the window's `isTaskRoot`, [restored] whether it was created with a saved instance state, and
 * the rest the intent's own.
 *
 * [LaunchDecision.FINISH] is for the launcher's start of a window that is not the bottom of its
 * task. MainActivity is `standard`, and Android brings an existing task forward for the icon only
 * when the task's root intent is the launcher's too. A task the ayah widget started has the
 * widget's OPEN_AYAH and data URI at its root, so each tap on the icon stacked another Taqwa on
 * it, and Back on its Prayer screen landed in the Taqwa under it instead of leaving (Android 16
 * emulator, 18 December 2026). Closing the new window shows the one under it as the person left
 * it, which is what the icon does for a task the icon started. The Prayer times widget's tap
 * carries the launcher's action and category too, but Glance gives its intent a data URI of its
 * own (glance-action:), so it matches no task's root and stacked a Taqwa over any running one, a
 * task the icon started included (same emulator); it is closed the same way. A launcher always
 * sends FLAG_ACTIVITY_NEW_TASK: without it the window was started inside another app's task, the
 * window under it is that app's, and closing it would open nothing. A window created again with
 * its state is never closed under the person using it.
 *
 * [LaunchDecision.IGNORE] is for an intent the system hands back. A window created again with its
 * saved state (after the process was killed in the background, or for a change the manifest does
 * not take) and a Recents relaunch of a task with no window left
 * (FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) both get the intent the window was first created for,
 * extras and all, and its request was acted on then. Recording it again pushed the reminder's
 * adhkar session or the widget's ayah over the screen the person had moved on to (Android 16
 * emulator, 18 December 2026). `recordAyahRequest` strips the extras from this process's copy of
 * the intent only, so it could not stop that.
 */
internal fun launchDecision(
    isTaskRoot: Boolean,
    restored: Boolean,
    action: String?,
    categories: Set<String>?,
    flags: Int,
): LaunchDecision = when {
    restored || (flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0 -> LaunchDecision.IGNORE
    !isTaskRoot && action == Intent.ACTION_MAIN &&
        categories?.contains(Intent.CATEGORY_LAUNCHER) == true &&
        (flags and Intent.FLAG_ACTIVITY_NEW_TASK) != 0 -> LaunchDecision.FINISH
    else -> LaunchDecision.RECORD
}

package world.taqwa.app.recitation

import androidx.work.NetworkType
import androidx.work.WorkInfo
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * The translation from what WorkManager reports to what the download sheet reads.
 *
 * The rule worth a test of its own is the disappearing act: a surah that committed has no state,
 * because from that moment the library is what says the reader owns it, and a chip left behind in
 * the state map would be a second answer to the same question.
 */
class RecitationWorkTest {

    private val key = DownloadKey("ar.alafasy", 2)
    private val other = DownloadKey("ar.alafasy", 112)

    private fun snapshot(
        key: DownloadKey = this.key,
        state: WorkInfo.State,
        done: Long = 0L,
        total: Long = 0L,
        verifying: Boolean = false,
        reason: DownloadFailure? = null,
        id: UUID? = null,
    ) = RecitationWork.Snapshot(key, state, done, total, verifying, reason, id = id)

    @Test
    fun anEnqueuedWorkIsQueued() {
        val states = RecitationWork.statesOf(listOf(snapshot(state = WorkInfo.State.ENQUEUED)))
        assertEquals(DownloadState.Queued, states[key])
    }

    @Test
    fun aRunningWorkWithProgressIsDownloading() {
        val states = RecitationWork.statesOf(
            listOf(snapshot(state = WorkInfo.State.RUNNING, done = 1_000L, total = 4_000L))
        )
        assertEquals(DownloadState.Downloading(1_000L, 4_000L), states[key])
        assertEquals(0.25f, (states[key] as DownloadState.Downloading).fraction)
    }

    @Test
    fun aRunningWorkWaitingForASlotIsStillQueued() {
        val states = RecitationWork.statesOf(listOf(snapshot(state = WorkInfo.State.RUNNING)))
        assertEquals(DownloadState.Queued, states[key])
    }

    @Test
    fun aRunningWorkThatIsHashingIsVerifying() {
        val states = RecitationWork.statesOf(
            listOf(snapshot(state = WorkInfo.State.RUNNING, done = 4_000L, total = 4_000L, verifying = true))
        )
        assertEquals(DownloadState.Verifying, states[key])
    }

    @Test
    fun theStateMapDropsTheKeyOnceTheDownloadHasCommitted() {
        val states = RecitationWork.statesOf(
            listOf(
                snapshot(state = WorkInfo.State.SUCCEEDED, done = 4_000L, total = 4_000L),
                snapshot(key = other, state = WorkInfo.State.RUNNING, done = 10L, total = 40L),
            )
        )
        assertTrue(key !in states)
        assertEquals(setOf(other), states.keys)
    }

    @Test
    fun aCancelledWorkIsNotAFailure() {
        val states = RecitationWork.statesOf(listOf(snapshot(state = WorkInfo.State.CANCELLED)))
        assertTrue(states.isEmpty())
    }

    @Test
    fun aFailedWorkCarriesTheReasonItReported() {
        val states = RecitationWork.statesOf(
            listOf(snapshot(state = WorkInfo.State.FAILED, reason = DownloadFailure.NEEDS_WIFI))
        )
        assertEquals(DownloadState.Failed(DownloadFailure.NEEDS_WIFI), states[key])
    }

    @Test
    fun aFailedWorkWithNoReasonIsReportedAsAServerFailure() {
        val states = RecitationWork.statesOf(listOf(snapshot(state = WorkInfo.State.FAILED)))
        assertEquals(DownloadState.Failed(DownloadFailure.SERVER), states[key])
    }

    @Test
    fun aLiveAttemptOutranksTheFailedOneItReplaced() {
        val states = RecitationWork.statesOf(
            listOf(
                snapshot(state = WorkInfo.State.FAILED, reason = DownloadFailure.SERVER),
                snapshot(state = WorkInfo.State.RUNNING, done = 5L, total = 50L),
            )
        )
        assertEquals(DownloadState.Downloading(5L, 50L), states[key])
    }

    @Test
    fun theWorkNamesFollowTheSpec() {
        assertEquals("recitation-ar.alafasy-2", RecitationWork.uniqueName(key))
        assertEquals("recitation", RecitationWork.TAG_ALL)
        assertEquals("recitation-ar.alafasy", RecitationWork.reciterTag("ar.alafasy"))
        assertEquals("recitation-key-ar.alafasy/2", RecitationWork.keyTag(key))
        assertEquals(key, DownloadKey.parse(key.wire))
    }

    // ── WP1b: a failed work is numbered from its work id (WP1 q3) ───────────────────────

    private val one = UUID.fromString("6f1c0b2e-8a4d-4c1e-9b7a-2d5e3f4a1b6c")
    private val two = UUID.fromString("0b9e4d7a-3c2f-4e8b-a1d6-5f7c9e2b4a83")

    private fun failedWork(id: UUID) =
        RecitationWork.statesOf(listOf(snapshot(state = WorkInfo.State.FAILED, reason = DownloadFailure.NOT_ENOUGH_SPACE, id = id)))[key]

    /**
     * A worker's refusal is numbered, as every other failure the downloaders report is: negative,
     * so it never equals a refusal numbered at the tap, which counts up from 1.
     */
    @Test
    fun aFailedWorkIsNumberedFromItsWorkId() {
        val failed = assertIs<DownloadState.Failed>(failedWork(one))
        assertEquals(DownloadFailure.NOT_ENOUGH_SPACE, failed.reason)
        assertTrue(failed.attempt < 0L, "attempt ${failed.attempt}")
    }

    /**
     * A surah asked for again makes a new work (KEEP and REPLACE alike replace a finished one), and
     * its refusal the same way is a change the state map shows, so the sheet answers the new ask.
     */
    @Test
    fun aNewWorkFailingTheSameWayIsANewFailure() {
        assertNotEquals(failedWork(one), failedWork(two))
    }

    /** Guard: the same record read again is the same failure, so it is never surfaced twice. */
    @Test
    fun theSameFailedWorkReadAgainIsTheSameFailure() {
        assertEquals(failedWork(one), failedWork(one))
    }

    // ── WP48: a work's network rule, read back when the mobile data switch is turned ────────

    /**
     * The switch is followed by reading each work's rule back from its constraint
     * (settings-data-1), so the rule written and the rule read must be one and the same.
     */
    @Test
    fun aWorkAllowedOntoMobileDataRunsOnAnyConnectionAndReadsBackAsAllowed() {
        assertEquals(NetworkType.CONNECTED, RecitationWork.networkTypeOf(allowsMobile = true))
        assertTrue(RecitationWork.allowsMobile(NetworkType.CONNECTED))
    }

    @Test
    fun aWifiOnlyWorkRunsOnUnmeteredAloneAndReadsBackAsWifiOnly() {
        assertEquals(NetworkType.UNMETERED, RecitationWork.networkTypeOf(allowsMobile = false))
        assertFalse(RecitationWork.allowsMobile(NetworkType.UNMETERED))
    }
}

package world.taqwa.app.recitation

import world.taqwa.app.feature.recitation.WholeQuran
import world.taqwa.app.feature.recitation.wholeQuranOf
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * What a relaunched iPhone app makes of the downloads iOS is still carrying for it (bug hunt B12).
 * Each task the sessions hand back at launch is adopted into the downloader's states, so every rule
 * that reads those states holds across a relaunch: a surah on its way is not started a second
 * time, the room it will still take stays reserved, and two or more of one reciter are a batch.
 */
class DownloadAdoptionTest {

    /** Four surahs, so the row's "of" is readable at a glance. */
    private val reciter = Reciter(
        id = "ar.alafasy",
        nameEn = "Mishary Rashid Alafasy",
        nameAr = "Alafasy",
        style = "murattal",
        kbps = 64,
        gapMs = 300,
        hue = "amber",
        release = "audio-ar.alafasy-v1",
        totalBytes = 10_000_000L,
        surahs = listOf(
            SurahAsset(1, 1_000_000L, "a"),
            SurahAsset(2, 2_000_000L, "b"),
            SurahAsset(3, 3_000_000L, "c"),
            SurahAsset(4, 4_000_000L, "d"),
        ),
    )

    private fun key(surah: Int) = DownloadKey("ar.alafasy", surah)

    /** A task iOS has not started, with no part on disk: nothing of it has arrived, so it waits whole. */
    @Test
    fun aTaskWithNoBytesAndNoPartIsAdoptedAsQueued() {
        assertEquals(DownloadState.Queued, adoptedState(base = 0L, received = 0L, total = 2_000_000L))
    }

    /**
     * A resume iOS has not started yet: its part is already on disk, which Queued would claim is
     * not there, and the room still to come is the rest of the surah, not all of it.
     */
    @Test
    fun aPartAloneIsAdoptedAsDownloadingNotQueued() {
        assertEquals(DownloadState.Downloading(10L, 2_000_000L), adoptedState(base = 10L, received = 0L, total = 2_000_000L))
    }

    /** The part the task's Range continues, plus what the task has received since. */
    @Test
    fun aResumedTaskShowsItsPartPlusWhatItHasReceived() {
        assertEquals(DownloadState.Downloading(15L, 2_000_000L), adoptedState(base = 10L, received = 5L, total = 2_000_000L))
    }

    /**
     * A state this process already holds came from the task itself (a callback that arrived first)
     * or from this process's own start, and is newer than anything read back.
     */
    @Test
    fun aStateThisProcessAlreadyHoldsIsNeverReplacedBySeeds() {
        val current = mapOf(key(1) to DownloadState.Verifying)
        val seeds = mapOf(key(1) to DownloadState.Downloading(5L, 1_000_000L), key(2) to DownloadState.Queued)
        assertEquals(mapOf(key(1) to DownloadState.Verifying, key(2) to DownloadState.Queued), adoptSeeds(current, seeds))
    }

    /**
     * Characterisation (green before the seeding): with nothing declared in this process, two or
     * more surahs of one reciter on their way already read as a whole Quran running, so the
     * Settings row is back as soon as the states hold what iOS handed back.
     */
    @Test
    fun aSeededBatchShowsTheWholeQuranRowAsRunning() {
        val seeds = mapOf(
            key(2) to DownloadState.Downloading(500_000L, 2_000_000L),
            key(3) to DownloadState.Queued,
            key(4) to DownloadState.Queued,
        )
        assertEquals(WholeQuran.Running(done = 1, total = 4), wholeQuranOf(reciter, owned = setOf(1), downloads = seeds, declared = false))
    }
}

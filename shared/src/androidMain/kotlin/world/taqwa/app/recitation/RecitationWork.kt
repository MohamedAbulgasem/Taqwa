package world.taqwa.app.recitation

import androidx.work.Data
import androidx.work.NetworkType
import androidx.work.WorkInfo
import java.util.UUID

/**
 * The names WorkManager knows a surah download by, and the translation back from what WorkManager
 * reports to what the UI reads.
 *
 * Everything a worker needs travels in its input data, baked at enqueue time: the URL, the size,
 * the hash, and the two strings its notification is written from. A worker can be started into a
 * process with no Activity and no composition, so it must never have to look a name up.
 */
internal object RecitationWork {

    /** Every surah download of every reciter — what [SurahDownloader.states] is derived from. */
    const val TAG_ALL = "recitation"

    /** One reciter's downloads, which is what makes "Download the whole Quran" one batch. */
    fun reciterTag(reciterId: String) = "$TAG_ALL-$reciterId"

    /**
     * The key itself, as a tag. It has to be a tag rather than input data because an ENQUEUED
     * work reports neither progress nor output, and the download sheet still has to know which
     * surah is waiting.
     */
    fun keyTag(key: DownloadKey) = "$TAG_ALL-key-${key.wire}"

    /** Spec: unique work name `recitation-<reciter>-<surah>`. */
    fun uniqueName(key: DownloadKey) = "$TAG_ALL-${key.reciterId}-${key.surah}"

    /**
     * The network a work may run on: any connection when it may use mobile data, Wi-Fi alone
     * otherwise. Fixed when the work is enqueued; [allowsMobile] reads it back.
     */
    fun networkTypeOf(allowsMobile: Boolean): NetworkType =
        if (allowsMobile) NetworkType.CONNECTED else NetworkType.UNMETERED

    /**
     * Whether a work may use mobile data, read back from its constraint when the mobile data switch
     * is turned (settings-data-1): only `UNMETERED` keeps it to Wi-Fi.
     */
    fun allowsMobile(network: NetworkType): Boolean = network != NetworkType.UNMETERED

    const val KEY_RECITER = "reciter"
    const val KEY_SURAH = "surah"
    const val KEY_URL = "url"
    const val KEY_BYTES = "bytes"
    const val KEY_SHA = "sha256"
    const val KEY_ALLOW_METERED = "allowMetered"
    const val KEY_SURAH_NAME = "surahName"
    /** The voice's name in the interface's script, and how many surahs the catalogue gives it:
     * the two numbers of the batch line the shade shows while more than one surah is in flight. */
    const val KEY_RECITER_NAME = "reciterName"
    const val KEY_RECITER_TOTAL = "reciterTotal"
    /** The interface language at enqueue time (a BCP-47 tag) and the number style that goes with it. */
    const val KEY_LANGUAGE = "language"
    const val KEY_NUMBER_STYLE = "numberStyle"

    /** Progress and output. */
    const val KEY_DONE = "done"
    const val KEY_TOTAL = "total"
    const val KEY_VERIFYING = "verifying"
    const val KEY_REASON = "reason"

    private const val KEY_TAG_PREFIX = "$TAG_ALL-key-"

    /**
     * The flattened `WorkInfo` the state map is built from. Pulled out as a plain value so the
     * mapping below can be unit-tested without conjuring `WorkInfo` instances, whose constructor
     * changes shape between WorkManager releases.
     */
    data class Snapshot(
        val key: DownloadKey,
        val state: WorkInfo.State,
        val done: Long = 0L,
        val total: Long = 0L,
        val verifying: Boolean = false,
        val reason: DownloadFailure? = null,
        /** The work's id, which numbers its failure ([attemptOf]). */
        val id: UUID? = null,
        /** Whether it may use mobile data ([allowsMobile]): what the mobile data switch changes. */
        val allowsMobile: Boolean = false,
    )

    fun snapshotOf(info: WorkInfo): Snapshot? {
        val key = info.tags.firstOrNull { it.startsWith(KEY_TAG_PREFIX) }
            ?.removePrefix(KEY_TAG_PREFIX)
            ?.let(DownloadKey::parse)
            ?: return null
        return Snapshot(
            key = key,
            state = info.state,
            done = info.progress.getLong(KEY_DONE, 0L),
            total = info.progress.getLong(KEY_TOTAL, 0L),
            verifying = info.progress.getBoolean(KEY_VERIFYING, false),
            reason = reasonOf(info.outputData),
            id = info.id,
            allowsMobile = allowsMobile(info.constraints.requiredNetworkType),
        )
    }

    fun reasonOf(data: Data): DownloadFailure? =
        data.getString(KEY_REASON)?.let { name ->
            DownloadFailure.entries.firstOrNull { it.name == name }
        }

    /**
     * A failed work's [DownloadState.Failed.attempt], from its work id: the same record read again
     * is the same failure, and the work a re-ask enqueues (a new id, under KEEP and REPLACE alike)
     * failing the same way is a new one. Negative for every work, so it never equals a refusal
     * numbered at the tap ([freshFailure] counts up from 1), nor 0, which only a snapshot with no
     * id keeps. Not a number kept in the work's output: [freshFailure]'s count starts again with
     * the process, and a work id never repeats.
     */
    fun attemptOf(id: UUID?): Long =
        if (id == null) 0L else (id.mostSignificantBits xor id.leastSignificantBits) or Long.MIN_VALUE

    /**
     * What the download sheet reads.
     *
     * A **succeeded** download is not in the map: the surah is in the library from the moment it
     * committed, and the library is the one place that answers "the reader owns this". A
     * **cancelled** one is not in it either — the reader asked for it to go away, and a failure
     * chip in its place would be an argument. Everything else is in flight or is a failure with a
     * sentence attached.
     *
     * WorkManager keeps finished work around until it prunes, so this filter is what stops
     * yesterday's downloads from reappearing as state.
     */
    fun statesOf(snapshots: List<Snapshot>): Map<DownloadKey, DownloadState> {
        val states = mutableMapOf<DownloadKey, DownloadState>()
        for (snapshot in snapshots) {
            val state = when (snapshot.state) {
                WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> DownloadState.Queued
                WorkInfo.State.RUNNING -> when {
                    snapshot.verifying -> DownloadState.Verifying
                    snapshot.total > 0L -> DownloadState.Downloading(snapshot.done, snapshot.total)
                    // Running, but not downloading yet: waiting for one of the two slots.
                    else -> DownloadState.Queued
                }
                WorkInfo.State.FAILED ->
                    DownloadState.Failed(snapshot.reason ?: DownloadFailure.SERVER, attemptOf(snapshot.id))
                WorkInfo.State.SUCCEEDED, WorkInfo.State.CANCELLED -> null
            } ?: continue
            // Two works can share a key only while a replacement is starting as its predecessor
            // finishes; the live one wins.
            val existing = states[snapshot.key]
            if (existing == null || existing is DownloadState.Failed) states[snapshot.key] = state
        }
        return states
    }
}

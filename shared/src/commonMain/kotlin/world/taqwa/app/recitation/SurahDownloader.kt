package world.taqwa.app.recitation

import kotlinx.coroutines.flow.StateFlow
import world.taqwa.app.quran.QuranSource
import world.taqwa.app.settings.SettingsRepository

/**
 * Fetching surahs (spec 3a §7, §12.8), on whichever of the two schedulers the platform gives us:
 * WorkManager on Android, a background `NSURLSession` on iOS. Both survive the app being
 * backgrounded, which is the whole reason neither side is a plain coroutine.
 *
 * The policy is identical on both and lives in [DownloadLoop] — Wi-Fi unless the reader has said
 * otherwise, 200 MB of headroom kept free, byte-exact resume, SHA-256 verified before a file may
 * be played. What differs is only who runs the transfer.
 *
 * [states] carries what is **in flight or failed**. A surah that finished is not in it: it is in
 * the library, and the library is what the UI reads for "the reader owns this".
 */
expect class SurahDownloader(
    library: RecitationLibrary,
    manifests: ManifestProvider,
    settings: SettingsRepository,
    quran: QuranSource,
) {

    val states: StateFlow<Map<DownloadKey, DownloadState>>

    /**
     * Accepts one surah. Returns at once — the answer arrives through [states].
     *
     * A refusal of this request is reported numbered afresh ([freshFailure]), so it is a change
     * [states] shows even when it is the very same failure as the one on record: the controller
     * surfaces an automatic download's refusal only on a change (spec §15.3). That covers iOS's
     * refusal for room (bug hunt B2, a whole Quran that fitted only in part, whose refused surahs are
     * refused again the same way) and Android's refusals at the tap (no Wi-Fi, no network).
     *
     * @param allowMobileOnce the download sheet's one-time override (spec §5.4). Not stored:
     * allowing this surah over mobile data is not a decision about the next one.
     */
    fun enqueue(key: DownloadKey, allowMobileOnce: Boolean = false)

    /**
     * "Download the whole Quran for this reciter" (spec §12.8): every surah the reader does not
     * already own, in surah order, as one batch that reports itself as a batch. [firstSurah], the
     * surah whose download sheet asked, goes first; the rest follow in surah order
     * ([wholeQuranOrder]).
     */
    fun enqueueReciter(reciterId: String, allowMobileOnce: Boolean = false, firstSurah: Int? = null)

    fun cancel(key: DownloadKey)

    /** Cancels the batch and every surah of it still outstanding. */
    fun cancelReciter(reciterId: String)

    /** The download sheet's Retry: forgets the failure and starts the surah again. */
    suspend fun retry(key: DownloadKey)

    /**
     * Whether [key]'s surah would fit on the phone now, by the rule the download's own check
     * applies (`DownloadLoop.hasRoom`): asked when its sheet opens over a refusal for room, which
     * stays on record after room has been freed (WP54). Asks no network and changes nothing;
     * anything it cannot read is no.
     */
    suspend fun fits(key: DownloadKey): Boolean
}

/** The downloader the app runs on, built the way the rest of the graph is. */
expect fun createSurahDownloader(
    library: RecitationLibrary,
    manifests: ManifestProvider,
    settings: SettingsRepository,
    quran: QuranSource,
): SurahDownloader

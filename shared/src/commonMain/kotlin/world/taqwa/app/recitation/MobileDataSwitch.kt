package world.taqwa.app.recitation

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop

/**
 * What one download on its way does when Settings › Recitation's mobile data switch is turned
 * ([mobileDataSwitched]).
 */
internal sealed interface SwitchOutcome {

    /** Left as it is: it already follows the switch, it is not on its way, or its bytes are arriving. */
    data object Unchanged : SwitchOutcome

    /** Started again under the new rule, from the part on disk: mobile data allowed, or Wi-Fi only. */
    data class Requeued(val allowsMobile: Boolean) : SwitchOutcome

    /** Stopped with [DownloadFailure.NEEDS_WIFI], the refusal a tap on mobile data gets. */
    data object NeedsWifi : SwitchOutcome
}

/**
 * The switch's changes (settings-data-1): each new value, never the one it holds when a downloader
 * starts watching, which every download already follows, and never the same value twice, as a
 * write to another recitation setting sends it again.
 */
internal fun Flow<Boolean>.switchChanges(): Flow<Boolean> = distinctUntilChanged().drop(1)

/**
 * The mobile data switch, turned while surahs are on their way (settings-data-1, decision 3 of
 * 19 Dec 2026). Both downloaders fix the switch into a download when it is asked for: Android in
 * the work's network constraint, the iPhone in the session it picks. So a change used to reach only
 * the next tap. Turned off, a whole Quran already queued with mobile data allowed, about a gigabyte,
 * went on over mobile data; turned on, surahs waiting for Wi-Fi went on waiting. Each downloader now
 * watches the switch itself and asks this, for every download not yet landed, what the rule a tap
 * gets makes of it:
 * - **turned on:** a Wi-Fi-only download may use mobile data;
 * - **turned off, on Wi-Fi or with no network:** one allowed onto mobile data, by the switch or
 *   "this once", becomes Wi-Fi only;
 * - **turned off, on mobile data:** it stops with Needs Wi-Fi, whose sheet offers "this once".
 *
 * A download already following the new value is left alone, and so is one not on its way: a
 * failure waits for the reader to ask again, and a surah being verified has landed.
 *
 * [received] says that bytes have arrived on a transfer a stop would throw away: an iPhone task,
 * whose part grows only when it lands. While the network can carry them (Wi-Fi for any task,
 * mobile data for one allowed onto it), that surah finishes rather than lose what it has, at most
 * one surah per running task. Android's worker writes its part as the bytes come, so it never
 * passes it: its downloads stop at once and resume from the part.
 *
 * @param allowed the switch's new value.
 * @param network what the phone is on now.
 * @param state the download's state in the downloader's map.
 * @param allowsMobile whether it was asked for with mobile data allowed.
 */
internal fun mobileDataSwitched(
    allowed: Boolean,
    network: NetworkKind,
    state: DownloadState?,
    allowsMobile: Boolean,
    received: Boolean = false,
): SwitchOutcome {
    if (state !is DownloadState.Queued && state !is DownloadState.Downloading) return SwitchOutcome.Unchanged
    if (allowsMobile == allowed) return SwitchOutcome.Unchanged
    val arriving = received && when (network) {
        NetworkKind.NONE -> false
        NetworkKind.METERED -> allowsMobile
        NetworkKind.UNMETERED -> true
    }
    return when {
        arriving -> SwitchOutcome.Unchanged
        allowed -> SwitchOutcome.Requeued(allowsMobile = true)
        network == NetworkKind.METERED -> SwitchOutcome.NeedsWifi
        else -> SwitchOutcome.Requeued(allowsMobile = false)
    }
}

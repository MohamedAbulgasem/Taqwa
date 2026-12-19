package world.taqwa.app.recitation

import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Settings › Recitation's mobile data switch, turned while surahs are on their way (settings-data-1,
 * decision 3 of 19 Dec 2026). It used to reach only the next tap: turned off, a whole Quran already
 * queued with mobile data allowed went on over mobile data; turned on, surahs waiting for Wi-Fi went
 * on waiting. Each platform's downloader now follows the switch itself and asks [mobileDataSwitched]
 * what each download not yet landed does.
 *
 * Android's worker writes its `.part` as the bytes come, so it never says bytes would be lost: its
 * downloads stop at once and resume from the part. An iPhone task appends to the part only when it
 * lands, so one whose bytes are arriving finishes its surah rather than lose them.
 */
class MobileDataSwitchTest {

    private val queued = DownloadState.Queued
    private val downloading = DownloadState.Downloading(4_000L, 10_000L)
    private val onItsWay = listOf(queued, downloading)

    private val wifiOnly = SwitchOutcome.Requeued(allowsMobile = false)
    private val mobileAllowed = SwitchOutcome.Requeued(allowsMobile = true)

    // ── Turned on ───────────────────────────────────────────────────────────────────────────────

    /** Waiting for Wi-Fi, or going over it: either way it may now use mobile data. */
    @Test
    fun turnedOnEveryWifiOnlyDownloadMayUseMobileData() {
        for (network in NetworkKind.entries) for (state in onItsWay) {
            assertEquals(mobileAllowed, mobileDataSwitched(allowed = true, network, state, allowsMobile = false), "$network $state")
        }
    }

    /** Allowed already, by the switch or "this once": nothing to change. */
    @Test
    fun turnedOnADownloadAlreadyAllowedOntoMobileDataIsLeftAlone() {
        for (network in NetworkKind.entries) for (state in onItsWay) for (received in listOf(false, true)) {
            assertEquals(
                SwitchOutcome.Unchanged,
                mobileDataSwitched(allowed = true, network, state, allowsMobile = true, received = received),
                "$network $state $received",
            )
        }
    }

    /** An iPhone surah coming in over Wi-Fi: moving it would throw away what has arrived. */
    @Test
    fun turnedOnAnIphoneSurahArrivingOverWifiFinishesThere() {
        assertEquals(
            SwitchOutcome.Unchanged,
            mobileDataSwitched(allowed = true, NetworkKind.UNMETERED, downloading, allowsMobile = false, received = true),
        )
    }

    /**
     * An iPhone surah that had begun on Wi-Fi and stopped when the phone left it is not arriving:
     * a Wi-Fi-only task cannot use mobile data, and with no network nothing arrives. Left as it is,
     * it would wait for Wi-Fi while the reader has just allowed mobile data.
     */
    @Test
    fun turnedOnAnIphoneSurahStalledForWantOfWifiMovesToMobileData() {
        for (network in listOf(NetworkKind.METERED, NetworkKind.NONE)) {
            assertEquals(
                mobileAllowed,
                mobileDataSwitched(allowed = true, network, downloading, allowsMobile = false, received = true),
                "$network",
            )
        }
    }

    // ── Turned off on Wi-Fi, or with no network ────────────────────────────────────────────────

    /**
     * They go on over Wi-Fi alone, so leaving the house later no longer carries them onto mobile
     * data. A download allowed "this once" follows the switch like the rest (decision 3): the
     * downloader keeps no difference between the two, and this is the same case.
     */
    @Test
    fun turnedOffOnWifiEveryMobileDownloadBecomesWifiOnly() {
        for (state in onItsWay) {
            assertEquals(wifiOnly, mobileDataSwitched(allowed = false, NetworkKind.UNMETERED, state, allowsMobile = true), "$state")
        }
    }

    /**
     * With no network nothing is arriving, not even on an iPhone task with bytes behind it: left as
     * it is, it would carry on over mobile data the moment that came back.
     */
    @Test
    fun turnedOffWithNoNetworkEveryMobileDownloadBecomesWifiOnly() {
        for (state in onItsWay) for (received in listOf(false, true)) {
            assertEquals(
                wifiOnly,
                mobileDataSwitched(allowed = false, NetworkKind.NONE, state, allowsMobile = true, received = received),
                "$state $received",
            )
        }
    }

    /** Already kept to Wi-Fi: the switch turned off changes nothing about it. */
    @Test
    fun turnedOffAWifiOnlyDownloadIsLeftAlone() {
        for (network in NetworkKind.entries) for (state in onItsWay) for (received in listOf(false, true)) {
            assertEquals(
                SwitchOutcome.Unchanged,
                mobileDataSwitched(allowed = false, network, state, allowsMobile = false, received = received),
                "$network $state $received",
            )
        }
    }

    /** Decision 3: an iPhone surah already arriving finishes, at most one surah per running task. */
    @Test
    fun turnedOffOnWifiAnIphoneSurahAlreadyArrivingFinishes() {
        assertEquals(
            SwitchOutcome.Unchanged,
            mobileDataSwitched(allowed = false, NetworkKind.UNMETERED, downloading, allowsMobile = true, received = true),
        )
    }

    // ── Turned off on mobile data ───────────────────────────────────────────────────────────────

    /**
     * The refusal a tap gets on mobile data, with the sheet's sentence and its "this once". Android
     * stops at once whatever it was doing, since every surah resumes from its part (decision 3).
     */
    @Test
    fun turnedOffOnMobileDataEveryMobileDownloadStopsNeedingWifi() {
        for (state in onItsWay) {
            assertEquals(
                SwitchOutcome.NeedsWifi,
                mobileDataSwitched(allowed = false, NetworkKind.METERED, state, allowsMobile = true),
                "$state",
            )
        }
    }

    /** Decision 3: a cancel would lose what an iPhone task has received, so its surah finishes. */
    @Test
    fun turnedOffOnMobileDataAnIphoneSurahAlreadyArrivingFinishes() {
        assertEquals(
            SwitchOutcome.Unchanged,
            mobileDataSwitched(allowed = false, NetworkKind.METERED, downloading, allowsMobile = true, received = true),
        )
    }

    // ── Landed, or not on its way ───────────────────────────────────────────────────────────────

    /** All its bytes are in and it is being hashed: a stop now would only fetch it again. */
    @Test
    fun aSurahBeingVerifiedHasLandedAndIsLeftAlone() {
        for (allowed in listOf(false, true)) for (network in NetworkKind.entries) for (allowsMobile in listOf(false, true)) {
            assertEquals(
                SwitchOutcome.Unchanged,
                mobileDataSwitched(allowed, network, DownloadState.Verifying, allowsMobile),
                "$allowed $network $allowsMobile",
            )
        }
    }

    /** A failure waits for the reader to ask again, and a surah with no state is not downloading. */
    @Test
    fun aFailedOrFinishedDownloadIsNotOnItsWay() {
        val failed = DownloadState.Failed(DownloadFailure.NEEDS_WIFI, attempt = 3L)
        for (state in listOf(failed, null)) for (allowed in listOf(false, true)) for (network in NetworkKind.entries) {
            assertEquals(
                SwitchOutcome.Unchanged,
                mobileDataSwitched(allowed, network, state, allowsMobile = !allowed),
                "$state $allowed $network",
            )
        }
    }

    // ── No change ───────────────────────────────────────────────────────────────────────────────

    /** The switch as it stands when the downloader starts watching is not a change. */
    @Test
    fun theSettingAsItStandsIsNotAChange() = runTest {
        assertEquals(emptyList(), flowOf(true).switchChanges().toList())
        assertEquals(emptyList(), flowOf(false).switchChanges().toList())
    }

    /** A write to another recitation setting re-sends this one unchanged: nothing happens. */
    @Test
    fun theSameValueAgainIsNotAChange() = runTest {
        assertEquals(listOf(true, false), flowOf(false, false, true, true, false, false).switchChanges().toList())
    }
}

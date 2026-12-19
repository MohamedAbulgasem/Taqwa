package world.taqwa.app.recitation

import androidx.core.app.NotificationManagerCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.Operation
import androidx.work.WorkManager
import androidx.work.await
import androidx.work.workDataOf
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import world.taqwa.app.i18n.UiLanguage
import world.taqwa.app.i18n.createPlatformFormat
import world.taqwa.app.quran.QuranSource
import world.taqwa.app.settings.SettingsRepository
import world.taqwa.app.settings.appContext
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException

/**
 * WorkManager (spec 3a §7). One unique work per surah, so a second tap on Download is a no-op
 * rather than a second transfer, and three tags per work: `recitation` for the whole state map,
 * `recitation-<reciter>` for the batch, and the key itself so an enqueued work — which reports no
 * progress and no output — can still say which surah it is.
 *
 * Every string a notification will use is baked here, while the app is running and can tell what
 * language it is being read in. This is `LocalizedNotificationCopy`'s rule applied to downloads:
 * a worker may wake in a process with no Activity and no composition, where a resource lookup
 * would either fail or answer in the system language rather than the app's.
 */
actual class SurahDownloader actual constructor(
    private val library: RecitationLibrary,
    private val manifests: ManifestProvider,
    private val settings: SettingsRepository,
    private val quran: QuranSource,
) {

    private val context = appContext
    private val workManager = WorkManager.getInstance(context)
    // SupervisorJob keeps one failed child from cancelling its siblings; it does nothing about an
    // uncaught throw, which still reaches the thread's default handler and takes the process down.
    // A download surface that failed is a chip with a Retry button, never a crash.
    private val scope =
        CoroutineScope(SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, _ -> })
    private val conditions = AndroidDownloadConditions(context)

    init {
        // Builds up to 0.19.0 posted a separate, non-ongoing batch summary in this id range and
        // cleared it only from the process that posted it; one left standing across the update
        // would otherwise stay in the shade for good. The workers now draw the batch line
        // themselves (spec §16.3), under WorkManager's own foreground notification.
        runCatching {
            val manager = NotificationManagerCompat.from(context)
            manager.activeNotifications
                .map { it.id }
                .filter { it in BATCH_NOTIFICATION_BASE until BATCH_NOTIFICATION_BASE + BATCH_ID_SPAN }
                .forEach { manager.cancel(it) }
        }
    }

    /**
     * The two states WorkManager cannot report. A download the network refuses — mobile data
     * against the reader's wishes, or no connection at all — is never enqueued, so there is no
     * `WorkInfo` to read it from and the reader who tapped Download would otherwise be told
     * nothing. See [submit].
     *
     * Only ever holds [DownloadFailure.NEEDS_WIFI] and [DownloadFailure.NO_NETWORK], and only
     * until the same surah is asked for again on a network that allows it.
     */
    private val refusals = MutableStateFlow<Map<DownloadKey, DownloadState>>(emptyMap())

    /**
     * One change to the works at a time, each held until WorkManager has written it ([written]): a
     * tap's [submit], and a turn of the mobile data switch ([followSwitch]), which reads the works
     * back. An enqueue or a cancel is written after the call has returned, so a switch turned
     * straight back, or turned just after a tap, could read the works before the other change had
     * landed, and the works landing after it would keep the rule the switch had just left. The
     * emulator wrote a whole Quran before a second turn 0.15 s later read it; a slower phone need
     * not be as quick. The iPhone's downloader holds one lock over its taps and its switch too.
     */
    private val changing = Mutex()

    /**
     * Work first, refusals over the top: a refusal is always the freshest thing known about a key,
     * because nothing was enqueued for it and any `WorkInfo` still lying around is an older
     * attempt. [forget] takes the refusal away again the moment the surah is re-enqueued.
     */
    actual val states: StateFlow<Map<DownloadKey, DownloadState>> =
        combine(
            workManager.getWorkInfosByTagFlow(RecitationWork.TAG_ALL)
                .map { infos -> RecitationWork.statesOf(infos.mapNotNull(RecitationWork::snapshotOf)) },
            refusals,
        ) { work, refused -> work + refused }
            // WorkManager's flow is a Room query and can throw; the sheet showing a stale map is
            // better than the collector dying in a scope nothing else is watching.
            .catch { }
            .stateIn(scope, SharingStarted.Eagerly, emptyMap())

    init {
        // The mobile data switch reaches the works already queued or running, not only the next
        // tap (settings-data-1). Here, below [refusals], which [followSwitch] writes.
        scope.launch {
            settings.recitationSettings.map { it.downloadOnMobileData }.switchChanges()
                .collect { allowed -> runCatching { followSwitch(allowed) } }
        }
    }

    actual fun enqueue(key: DownloadKey, allowMobileOnce: Boolean) {
        scope.launch {
            runCatching { submit(key.reciterId, listOf(key.surah), allowMobileOnce, ExistingWorkPolicy.KEEP) }
        }
    }

    actual fun enqueueReciter(reciterId: String, allowMobileOnce: Boolean, firstSurah: Int?) {
        scope.launch {
            runCatching {
                val manifest = manifests.current()
                val reciter = manifest.reciter(reciterId) ?: return@runCatching
                val owned = library.downloaded(reciterId).first()
                val wanted = wholeQuranOrder(reciter.surahs.map { it.n }, owned, firstSurah)
                if (wanted.isEmpty()) return@runCatching
                submit(reciterId, wanted, allowMobileOnce, ExistingWorkPolicy.KEEP)
            }
        }
    }

    actual fun cancel(key: DownloadKey) {
        forget(listOf(key))
        workManager.cancelUniqueWork(RecitationWork.uniqueName(key))
    }

    actual fun cancelReciter(reciterId: String) {
        refusals.value = refusals.value.filterKeys { it.reciterId != reciterId }
        workManager.cancelAllWorkByTag(RecitationWork.reciterTag(reciterId))
    }

    /** Drops a refusal, because the surah is being asked for again or dismissed. */
    private fun forget(keys: List<DownloadKey>) {
        if (refusals.value.keys.none { it in keys }) return
        refusals.value = refusals.value - keys.toSet()
    }

    /**
     * REPLACE rather than KEEP: Retry is pressed on a failure, and a failed unique work is
     * finished work that KEEP would step around anyway — but a retry pressed while a stalled
     * attempt is still running has to displace it, or nothing happens.
     */
    actual suspend fun retry(key: DownloadKey) {
        runCatching { submit(key.reciterId, listOf(key.surah), false, ExistingWorkPolicy.REPLACE) }
    }

    /**
     * The worker's own room rule, with nothing reserved: each worker asks at its own transfer.
     * The loop is used for that rule alone, so its byte source is never opened. WorkManager keeps
     * a refusal for room in its finished work through a restart, long after room has been freed.
     */
    actual suspend fun fits(key: DownloadKey): Boolean = try {
        withContext(Dispatchers.IO) {
            val asset = manifests.current().reciter(key.reciterId)?.surah(key.surah) ?: return@withContext false
            DownloadLoop(library, ByteSource { _, _ -> ByteResponse.Failure(DownloadFailure.SERVER) }, conditions)
                .hasRoom(key, asset)
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (e: Exception) {
        false
    }

    private suspend fun submit(
        reciterId: String,
        surahs: List<Int>,
        allowMobileOnce: Boolean,
        policy: ExistingWorkPolicy,
    ) = changing.withLock {
        val manifest = manifests.current()
        val reciter = manifest.reciter(reciterId) ?: return@withLock
        val allowMetered = allowMobileOnce || settings.recitationSettings.first().downloadOnMobileData
        val keys = surahs.map { DownloadKey(reciterId, it) }
        // Refuse before enqueueing rather than inside the worker. The network constraint below is
        // what actually keeps a transfer off mobile data — including one already running when the
        // reader leaves the house — but a constraint that is not met leaves the work sitting in
        // the queue saying nothing, and two device rounds showed exactly that: on mobile data, and
        // then in flight mode, a download that reads "Queued" for ever. So the network is asked
        // here, where there is still a reader to answer it (spec §5.4), and both of its answers —
        // the Wi-Fi policy and no connection at all — become a sentence in the sheet.
        conditions.refusal(allowMetered)?.let { reason ->
            // Numbered afresh, so a surah refused again the same way is a change the controller sees.
            refusals.value = refusals.value + keys.associateWith { freshFailure(reason) }
            return@withLock
        }
        written(enqueueWorks(manifest, reciter, surahs, allowMetered, policy))
    }

    /**
     * Settings › Recitation's mobile data switch, turned (settings-data-1). [submit] fixes the
     * switch into each work, its network constraint and its input, so a change used to reach only
     * the next tap: turned off, a whole Quran already queued with mobile data allowed went on over
     * mobile data; turned on, surahs waiting for Wi-Fi went on waiting, and asking again changed
     * nothing (KEEP). Now every work not yet landed gets what [mobileDataSwitched] decides, the
     * rule a tap gets:
     * - enqueued again under the new rule with REPLACE, the surahs that were moving first and the
     *   rest in surah order. Each resumes from its `.part`, so Android stops at once rather than
     *   finishing a surah under the old rule (decision 3);
     * - or stopped with the refusal a tap gets on mobile data. The refusals are laid down first, in
     *   one write, so neither the sheet nor the Settings row sees the batch vanish between the
     *   cancel and the sentence. A stop cannot go through [submit]: a refused submit enqueues
     *   nothing, so its REPLACE would never run, and the old work would go on.
     *
     * A download allowed "this once" is a work like the rest here, and follows the switch too.
     * Under [changing], so the next turn reads the works as this one left them.
     */
    private suspend fun followSwitch(allowed: Boolean) = changing.withLock {
        val network = conditions.network()
        val stopped = mutableListOf<RecitationWork.Snapshot>()
        val moved = mutableListOf<Pair<RecitationWork.Snapshot, Boolean>>()
        val works = workManager.getWorkInfosByTagFlow(RecitationWork.TAG_ALL).first()
            .filter { !it.state.isFinished }
            .mapNotNull(RecitationWork::snapshotOf)
        for (work in works) {
            val state = RecitationWork.statesOf(listOf(work))[work.key]
            when (val outcome = mobileDataSwitched(allowed, network, state, work.allowsMobile)) {
                SwitchOutcome.Unchanged -> Unit
                SwitchOutcome.NeedsWifi -> stopped += work
                is SwitchOutcome.Requeued -> moved += work to outcome.allowsMobile
            }
        }
        val operations = mutableListOf<Operation>()
        if (stopped.isNotEmpty()) {
            refusals.update { refused ->
                refused + stopped.associate { it.key to freshFailure(DownloadFailure.NEEDS_WIFI) }
            }
            stopped.forEach { work -> work.id?.let { operations += workManager.cancelWorkById(it) } }
        }
        if (moved.isNotEmpty()) {
            val manifest = manifests.current()
            moved.sortedWith(compareBy({ (work, _) -> work.total <= 0L }, { (work, _) -> work.key.surah }))
                .groupBy({ (work, allowsMobile) -> work.key.reciterId to allowsMobile }, { (work, _) -> work.key.surah })
                .forEach { (rule, surahs) ->
                    val reciter = manifest.reciter(rule.first) ?: return@forEach
                    operations += enqueueWorks(manifest, reciter, surahs, rule.second, ExistingWorkPolicy.REPLACE)
                }
        }
        written(operations)
    }

    /**
     * Returns once WorkManager has written each of [operations] ([changing]). One that failed
     * changed nothing, and there is nobody here to tell.
     */
    private suspend fun written(operations: List<Operation>) {
        for (operation in operations) {
            try {
                operation.await()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
            }
        }
    }

    /**
     * One work per surah of [surahs], under [allowMetered]'s network rule and [policy]: [submit]'s,
     * once the network has allowed it, and [followSwitch]'s, which asks nothing. Any refusal on
     * record for these surahs goes, since each is on its way again. Returns WorkManager's
     * operations, which are written after this returns.
     */
    private suspend fun enqueueWorks(
        manifest: RecitationManifest,
        reciter: Reciter,
        surahs: List<Int>,
        allowMetered: Boolean,
        policy: ExistingWorkPolicy,
    ): List<Operation> {
        val reciterId = reciter.id
        forget(surahs.map { DownloadKey(reciterId, it) })
        val wording = wording()
        val names = runCatching {
            quran.surahs().associate { it.number to if (wording.arabicScript) it.nameArabic else it.nameLatin }
        }.getOrDefault(emptyMap())
        val constraints = Constraints.Builder()
            // This is the rule that holds mid-transfer: a download running when the reader walks
            // out of Wi-Fi is stopped by the constraint and resumes from its `.part` when they
            // come back. The refusal in [submit] is the same rule asked once, at the moment of the tap.
            .setRequiredNetworkType(RecitationWork.networkTypeOf(allowMetered))
            .build()
        val operations = mutableListOf<Operation>()
        for (surah in surahs) {
            val asset = reciter.surah(surah) ?: continue
            val key = DownloadKey(reciterId, surah)
            val request = OneTimeWorkRequestBuilder<SurahDownloadWorker>()
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.LINEAR, BACKOFF_SECONDS, TimeUnit.SECONDS)
                .addTag(RecitationWork.TAG_ALL)
                .addTag(RecitationWork.reciterTag(reciterId))
                .addTag(RecitationWork.keyTag(key))
                .setInputData(
                    workDataOf(
                        RecitationWork.KEY_RECITER to reciterId,
                        RecitationWork.KEY_SURAH to surah,
                        RecitationWork.KEY_URL to manifest.assetUrl(reciter, surah),
                        RecitationWork.KEY_BYTES to asset.bytes,
                        RecitationWork.KEY_SHA to asset.sha256,
                        RecitationWork.KEY_ALLOW_METERED to allowMetered,
                        RecitationWork.KEY_SURAH_NAME to (names[surah] ?: surah.toString()),
                        RecitationWork.KEY_RECITER_NAME to reciter.displayName(UiLanguage.of(wording.languageTag)),
                        RecitationWork.KEY_RECITER_TOTAL to reciter.surahs.size,
                        RecitationWork.KEY_LANGUAGE to wording.languageTag,
                        RecitationWork.KEY_NUMBER_STYLE to wording.style.name,
                    )
                )
                .build()
            operations += workManager.enqueueUniqueWork(RecitationWork.uniqueName(key), policy, request)
        }
        return operations
    }

    /**
     * The language a notification is baked in, decided here while the app is running: the
     * interface's tag, the number style the rest of the app is drawing with, and whether names
     * come in the Arabic script (Arabic and Urdu interfaces) or the Latin one.
     */
    private class Wording(val languageTag: String, val style: NumberStyle, val arabicScript: Boolean)

    private fun wording(): Wording {
        val format = createPlatformFormat()
        val tag = format.languageTag()
        return Wording(tag, NumberStyle.of(tag, format.localizedDigits(0)), UiLanguage.of(tag).arabicScript)
    }

    private companion object {
        const val BACKOFF_SECONDS = 10L

        /** The id range builds up to 0.19.0 posted their batch summary in; see `init`. */
        const val BATCH_NOTIFICATION_BASE = 760_000
        const val BATCH_ID_SPAN = 1_000
    }
}

actual fun createSurahDownloader(
    library: RecitationLibrary,
    manifests: ManifestProvider,
    settings: SettingsRepository,
    quran: QuranSource,
): SurahDownloader = SurahDownloader(library, manifests, settings, quran)

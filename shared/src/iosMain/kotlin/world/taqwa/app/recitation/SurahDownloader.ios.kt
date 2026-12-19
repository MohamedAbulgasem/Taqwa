package world.taqwa.app.recitation

import kotlinx.cinterop.ExperimentalForeignApi
import kotlin.concurrent.AtomicReference
import kotlin.concurrent.Volatile
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.cancellation.CancellationException
import okio.FileSystem
import okio.Path.Companion.toPath
import okio.buffer
import okio.use
import platform.Foundation.NSError
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileSystemFreeSize
import platform.Foundation.NSHTTPURLResponse
import platform.Foundation.NSMutableURLRequest
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSURL
import platform.Foundation.NSURLErrorDomain
import platform.Foundation.NSURLSession
import platform.Foundation.NSURLSessionConfiguration
import platform.Foundation.NSURLSessionDownloadDelegateProtocol
import platform.Foundation.NSURLSessionDownloadTask
import platform.Foundation.NSURLSessionTask
import platform.Foundation.NSURLSessionTaskStateRunning
import platform.Foundation.NSURLSessionTaskStateSuspended
import platform.Foundation.setValue
import platform.darwin.NSObject
import platform.Network.nw_interface_type_cellular
import platform.Network.nw_interface_type_wifi
import platform.Network.nw_interface_type_wired
import platform.Network.nw_path_get_status
import platform.Network.nw_path_monitor_create
import platform.Network.nw_path_monitor_set_queue
import platform.Network.nw_path_monitor_set_update_handler
import platform.Network.nw_path_monitor_start
import platform.Network.nw_path_monitor_t
import platform.Network.nw_path_status_satisfied
import platform.Network.nw_path_uses_interface_type
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import world.taqwa.app.quran.QuranSource
import world.taqwa.app.settings.SettingsRepository

/**
 * The completion handlers `iOSApp.swift`'s app delegate is handed when iOS wakes the app to say a
 * background session has finished its work. Foundation requires each of them to be called once
 * every delegate callback for *that* session has been delivered, and only Swift can hold them.
 *
 * Keyed by identifier because there are two sessions and the app delegate is called once per
 * identifier with a distinct handler each time: a single slot dropped the first handler — which
 * Apple counts against the app's background launches — and then invoked the second one twice.
 * Touched on the main queue only, which is where both the app delegate and the wake-up below run.
 */
private val backgroundCompletions = mutableMapOf<String, () -> Unit>()

/**
 * A background `NSURLSession` (spec 3a §7). One download task per surah, the key as the task's
 * description, and the session identified by the package name so iOS hands the same tasks back
 * after the app has been suspended, killed or relaunched.
 *
 * The Wi-Fi-only rule is asked at the tap, as Android's pre-flight check asks it: on mobile data
 * alone [IosDownloadConditions] answers [NetworkKind.METERED], so a surah the reader has not
 * allowed onto mobile data is refused at once with [DownloadFailure.NEEDS_WIFI] and the sheet's
 * "use mobile data this once" (bug hunt B13). iOS itself does not refuse such a task: it holds it,
 * saying nothing, until Wi-Fi comes back, which the sheet read as waiting for a connection for
 * good. Once a task exists, the configuration's `allowsCellularAccess` keeps it off mobile data,
 * and the `NSURLErrorDataNotAllowed` iOS sometimes reports for that is the same refusal.
 */
@OptIn(ExperimentalForeignApi::class)
actual class SurahDownloader actual constructor(
    private val library: RecitationLibrary,
    private val manifests: ManifestProvider,
    private val settings: SettingsRepository,
    private val quran: QuranSource,
) {

    /**
     * The handler is the backstop, and it is empty on purpose. SupervisorJob does nothing about an
     * uncaught throw. On iOS the crash hook records a report and returns, so the coroutine died,
     * the process carried on, and the next launch offered "closed unexpectedly" for a crash that
     * never happened; in a process iOS woke for the session alone, with no hook installed, the
     * same throw ended the process before the session's completion handler was called. A download
     * that fails is a chip with Retry, never a crash: [commit] and `DownloadLoop.finish` turn real
     * failures into that chip, and this handler, which cannot know the key, only stands behind them.
     */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, _ -> })
    private val fs = FileSystem.SYSTEM
    private val reported = MutableStateFlow<Map<DownloadKey, DownloadState>>(emptyMap())

    /** What each in-flight task started from, so `didWriteData`'s count can be made absolute. */
    private val startedAt = AtomicLongMap()
    private val sizes = AtomicLongMap()

    /**
     * The tasks `didWriteData` cancelled for sending more than their surah, with the count it saw
     * then: their cancellation is the server's failure, not the reader's (security review C2).
     */
    private val overran = AtomicLongMap()

    actual val states: StateFlow<Map<DownloadKey, DownloadState>> = reported.asStateFlow()

    /**
     * One [start] at a time, so a surah asked for twice in quick succession — Next tapped again
     * while the first request is still being answered — sees the first one's report and is skipped,
     * and each surah's room is checked against what the ones before it, in this request or any
     * other, have reported: two requests checking at once would each count without the other.
     */
    private val starting = Mutex()

    /** Held rather than built inline: an append that fails mid-write has to ask it for the space. */
    private val conditions = IosDownloadConditions()

    private val loop = DownloadLoop(
        library = library,
        // The transfer belongs to the session, so the loop is used only for its two ends: the
        // free-space refusal before a task is created, and the verify-and-commit after one lands.
        source = ByteSource { _, _ -> ByteResponse.Failure(DownloadFailure.SERVER) },
        conditions = conditions,
        fs = fs,
    )

    private val delegate = object : NSObject(), NSURLSessionDownloadDelegateProtocol {

        override fun URLSession(
            session: NSURLSession,
            downloadTask: NSURLSessionDownloadTask,
            didWriteData: Long,
            totalBytesWritten: Long,
            totalBytesExpectedToWrite: Long,
        ) {
            val wire = downloadTask.taskDescription ?: return
            val key = DownloadKey.parse(wire) ?: return
            if (overran[wire] != null) return
            val base = startedAt[wire] ?: 0L
            // More than the surah is not the surah, however much more is coming: the session
            // would write it all to its temporary file first, so the task is cancelled here
            // rather than left to fill the phone. This is called only while the app runs: a
            // transfer that goes on while the app is suspended is not watched, and is checked
            // only when it lands (the hand-over below). A relaunched process has lost the sizes
            // and asks the catalogue this process has read, which in a cold background wake
            // (iOS relaunching the app for the session, `attach()`) it may not have done: then
            // nothing caps the task here. The start it has lost counts as zero, which can only
            // let a task run longer.
            val expected = sizes[wire] ?: manifests.reciter(key.reciterId)?.surah(key.surah)?.bytes
            val status = (downloadTask.response as? NSHTTPURLResponse)?.statusCode?.toInt() ?: 0
            if (expected != null && ranPastSurah(status, base, totalBytesWritten, expected)) {
                overran[wire] = totalBytesWritten
                downloadTask.cancel()
                return
            }
            val total = sizes[wire] ?: (base + totalBytesExpectedToWrite)
            report(key, DownloadState.Downloading(base + totalBytesWritten, total))
        }

        /**
         * The temporary file is deleted the moment this returns, so it is appended to the `.part`
         * here and now; verification and the commit — which hash 58 MB — are handed to a coroutine.
         */
        override fun URLSession(
            session: NSURLSession,
            downloadTask: NSURLSessionDownloadTask,
            didFinishDownloadingToURL: NSURL,
        ) {
            val wire = downloadTask.taskDescription ?: return
            val key = DownloadKey.parse(wire) ?: return
            ended += key
            val temporary = didFinishDownloadingToURL.path?.toPath() ?: return
            val status = (downloadTask.response as? NSHTTPURLResponse)?.statusCode?.toInt() ?: 0
            // A 404 or 410 — the normal outcome once a release asset has been retagged — still
            // arrives here, with the server's HTML error page as the body. Appending it would hash
            // 58 MB and surface as CHECKSUM ("the download was corrupted") after a full
            // re-download on Retry, so nothing touches the disk. iOS deletes the temporary itself.
            if (status !in 200..299) {
                startedAt.remove(wire)
                sizes.remove(wire)
                report(key, freshFailure(DownloadFailure.SERVER))
                return
            }
            val part = library.partFor(key.reciterId, key.surah)
            // The same rule as `didWriteData`, for a body that ran past the surah in its last
            // chunk or finished before the cancellation landed, and the first check at all for
            // one that ran while the app was suspended: the part on disk is what a 206
            // continues, the landed file all of a 200. Nothing is appended and the part goes, as
            // Android's loop deletes an oversized part; iOS deletes the temporary itself.
            // In a cold background wake the catalogue may not have been read, so there is no
            // size to hold the file to: one larger than any surah could be is refused all the
            // same (`ranPastAnySurah`), and a smaller one is appended and refused by the hash in
            // [commit]. Until it lands, such a transfer is bounded only by the base pin, to what
            // one GitHub release asset can be.
            val expected = sizes[wire] ?: manifests.reciter(key.reciterId)?.surah(key.surah)?.bytes
            val have = fs.metadataOrNull(part)?.size ?: 0L
            val landed = fs.metadataOrNull(temporary)?.size ?: 0L
            val pastSurah = if (expected != null) {
                ranPastSurah(status, have, landed, expected)
            } else {
                loop.ranPastAnySurah(status, have, landed)
            }
            if (overran[wire] != null || pastSurah) {
                overran.remove(wire)
                startedAt.remove(wire)
                sizes.remove(wire)
                runCatching { fs.delete(part) }
                report(key, freshFailure(DownloadFailure.SERVER))
                return
            }
            val appended = runCatching {
                part.parent?.let { fs.createDirectories(it) }
                // 200 rather than 206 means the server ignored the Range and has sent the whole
                // file; anything already on disk would end up in front of a complete copy.
                if (status != 206) runCatching { fs.delete(part) }
                val sink = if (fs.exists(part)) fs.appendingSink(part) else fs.sink(part)
                sink.buffer().use { out -> fs.source(temporary).use { out.writeAll(it) } }
            }.isSuccess
            startedAt.remove(wire)
            if (!appended) {
                // The half-appended `.part` would be resumed into, so it goes. The usual reason an
                // append of 58 MB fails is the disk filling mid-write, which is not the server's
                // fault and is worth saying; `freeBytes` suspends, so the reason is settled off
                // the delegate queue.
                runCatching { fs.delete(part) }
                sizes.remove(wire)
                scope.launch {
                    // The rule a Retry's precheck applies. Measured after the part and the
                    // temporary file are gone, "free below the surah" read a real full disk as SERVER.
                    val reason = if (expected == null) DownloadFailure.SERVER else loop.reasonForFailedWrite(expected)
                    report(key, freshFailure(reason))
                }
                return
            }
            report(key, DownloadState.Verifying)
            scope.launch { commit(key) }
        }

        override fun URLSession(session: NSURLSession, task: NSURLSessionTask, didCompleteWithError: NSError?) {
            val wire = task.taskDescription ?: return
            val key = DownloadKey.parse(wire) ?: return
            ended += key
            val error = didCompleteWithError ?: return
            val expected = sizes[wire] ?: manifests.reciter(key.reciterId)?.surah(key.surah)?.bytes
            startedAt.remove(wire)
            sizes.remove(wire)
            if (overran[wire] != null) {
                // Cancelled by `didWriteData` for running past the surah, not by the reader: a
                // chip with Retry, and the part it would have continued goes.
                overran.remove(wire)
                runCatching { fs.delete(library.partFor(key.reciterId, key.surah)) }
                report(key, freshFailure(DownloadFailure.SERVER))
                return
            }
            if (error.domain == NSURLErrorDomain && error.code in NSURL_ERROR_FILE) {
                // iOS's own download service could not write the file it was receiving, before
                // any of it reached us; the disk filling is the likely reason, but Apple does not
                // say which of these codes a full disk gives. So the reason is the one a Retry's
                // precheck would give, and a failed append's above: not enough room only when free
                // space really is short, the server otherwise. `freeBytes` suspends.
                scope.launch {
                    val reason = if (expected == null) DownloadFailure.SERVER else loop.reasonForFailedWrite(expected)
                    report(key, freshFailure(reason))
                }
                return
            }
            when (error.code) {
                // The reader cancelled it; the sheet goes back to offering the download.
                NSURL_ERROR_CANCELLED -> clear(key)
                NSURL_ERROR_DATA_NOT_ALLOWED ->
                    report(key, freshFailure(DownloadFailure.NEEDS_WIFI))
                NSURL_ERROR_NOT_CONNECTED, NSURL_ERROR_NETWORK_LOST ->
                    report(key, freshFailure(DownloadFailure.NO_NETWORK))
                else -> report(key, freshFailure(DownloadFailure.SERVER))
            }
        }

        override fun URLSessionDidFinishEventsForBackgroundURLSession(session: NSURLSession) {
            val identifier = session.configuration.identifier ?: return
            // Removed before it is called: iOS hands over a fresh handler on every wake-up, and
            // calling a spent one a second time is undefined.
            dispatch_async(dispatch_get_main_queue()) { backgroundCompletions.remove(identifier)?.invoke() }
        }
    }

    /**
     * **Two** sessions, because `allowsCellularAccess` is fixed for the life of a background
     * session and the Wi-Fi-only rule is per download. A surah the reader has not allowed onto
     * mobile data goes through the Wi-Fi session, which iOS itself refuses to run over cellular
     * (reporting `NSURLErrorDataNotAllowed`, the platform's own [DownloadFailure.NEEDS_WIFI]);
     * one they have allowed goes through the other. Both share this delegate, so nothing else in
     * the class has to know which one a task belongs to.
     *
     * A queue of our own rather than the main queue: appending a finished 58 MB file happens on a
     * delegate callback, and that must not be the main thread.
     */
    private val wifiSession: NSURLSession by lazy { makeSession(SESSION_ID, false) }
    private val mobileSession: NSURLSession by lazy { makeSession(MOBILE_SESSION_ID, true) }

    /**
     * **Serial**, which a freshly built `NSOperationQueue()` is not: Apple's contract for
     * `sessionWithConfiguration:delegate:delegateQueue:` is that the queue be serial "in order to
     * ensure the correct ordering of callbacks". `enqueueReciter` creates a task per remaining
     * surah — up to 114 — so on the default concurrent queue several `didWriteData` callbacks a
     * second were running the delegate in parallel with each other.
     */
    private val delegateQueue = NSOperationQueue().apply { maxConcurrentOperationCount = 1 }

    /** Whether the tasks iOS is still carrying for the app are in [reported] yet ([seedOnce]). Under [starting] only. */
    private var seeded = false

    /**
     * The surahs whose task this process has heard end (landed, failed or cancelled), so a read of
     * the sessions made just before cannot bring one back ([adoptTasksOf]). On the delegate queue only.
     */
    private val ended = mutableSetOf<DownloadKey>()

    init {
        // Both sessions from launch, not from the first tap (bug hunt B12): iOS hands a session's
        // progress, landed files and failures only to a session with its identifier, so a download
        // still running when the app was closed, or one that finished meanwhile, was heard from
        // only once the reader asked for a surah again. After the delegate and its queue, which
        // the sessions are built with: properties are set in the order they are written. Then
        // the tasks the sessions are still carrying are read into the states ([seedOnce]).
        attach()
        scope.launch { starting.withLock { runCatching { seedOnce() } } }
        // The mobile data switch reaches the tasks already on their way, not only the next tap
        // (settings-data-1): see [followSwitch].
        scope.launch {
            settings.recitationSettings.map { it.downloadOnMobileData }.switchChanges()
                .collect { allowed -> runCatching { followSwitch(allowed) } }
        }
    }

    private fun makeSession(identifier: String, allowsCellular: Boolean): NSURLSession =
        NSURLSession.sessionWithConfiguration(backgroundConfiguration(identifier, allowsCellular), delegate, delegateQueue)

    /**
     * Rebuilds both sessions so iOS can deliver the callbacks it has been holding. Called from
     * `iOSApp.swift` when the system relaunches the app for a background session — a session's
     * delegate callbacks only arrive once a session with that identifier exists again — and,
     * since the same is true of every launch, when the downloader is built.
     */
    fun attach() {
        wifiSession
        mobileSession
    }

    actual fun enqueue(key: DownloadKey, allowMobileOnce: Boolean) {
        scope.launch { runCatching { start(listOf(key.surah), key.reciterId, allowMobileOnce) } }
    }

    actual fun enqueueReciter(reciterId: String, allowMobileOnce: Boolean, firstSurah: Int?) {
        scope.launch {
            runCatching {
                val reciter = manifests.current().reciter(reciterId) ?: return@runCatching
                val owned = library.downloaded(reciterId).first()
                start(wholeQuranOrder(reciter.surahs.map { it.n }, owned, firstSurah), reciterId, allowMobileOnce)
            }
        }
    }

    actual fun cancel(key: DownloadKey) {
        clear(key)
        cancelTasks { DownloadKey.parse(it) == key }
    }

    actual fun cancelReciter(reciterId: String) {
        reported.update { states -> states.filterKeys { it.reciterId != reciterId } }
        cancelTasks { DownloadKey.parse(it)?.reciterId == reciterId }
    }

    actual suspend fun retry(key: DownloadKey) {
        cancel(key)
        runCatching { start(listOf(key.surah), key.reciterId, false) }
    }

    /**
     * [start]'s room rule for one surah: against what every other accepted download still has to
     * write, as [DownloadLoop.admit] counts it, with a whole part counted as room because [start]
     * drops it first. Changes nothing, so it needs no turn under [starting]. A refusal for room
     * lives in [reported] for the life of the process; free space comes back without the app.
     */
    actual suspend fun fits(key: DownloadKey): Boolean = try {
        withContext(Dispatchers.Default) {
            val manifest = manifests.current()
            val asset = manifest.reciter(key.reciterId)?.surah(key.surah) ?: return@withContext false
            val reserved = stillToLand(reported.value - key) { other -> manifest.reciter(other.reciterId)?.surah(other.surah)?.bytes }
            loop.hasRoom(key, asset, reserved)
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (e: Exception) {
        false
    }

    /**
     * Reads the downloads iOS is still carrying for the app into [reported], once per process (bug
     * hunt B12). When the reader reopens the app during a whole Quran, its tasks are still in the
     * sessions, most of them not started yet, and none is reported until it calls back: the
     * Settings row offered the download again, a tap started every surah a second time on the
     * same `.part`, and the room they would still take was not reserved (B2). Each one comes back
     * as its surah's state, the part its Range continues and what it has received since
     * ([adoptedState]), with the start and the size its progress is counted from.
     *
     * Under [starting], from the launch and from every [start] until it has worked, so a tap made
     * as the app opens waits for the read instead of racing it. Listing a session's tasks opens no
     * connection. A catalogue that cannot be read, or a read that has not come back within
     * [SEED_WAIT_MS], leaves it to the next start.
     */
    private suspend fun seedOnce() {
        if (seeded) return
        val manifest = try {
            manifests.current()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            return
        }
        val reads = listOf(wifiSession, mobileSession).map { adoptTasksOf(it, manifest) }
        seeded = withTimeoutOrNull(SEED_WAIT_MS) { reads.forEach { it.await() } } != null
    }

    /**
     * Lists [session]'s tasks and adopts the live ones into [reported] ([seedOnce]); completes once
     * they are there. The adoption runs on the delegate queue, one at a time with the delegate's
     * own callbacks: a task listed here that lands, fails or is cancelled before it is adopted has
     * been heard end by then ([ended]), and is left to what its callbacks reported, or a surah
     * already committed and cleared would come back as a download on its way and stay there. A
     * state the process already holds wins ([adoptSeeds]).
     */
    private fun adoptTasksOf(session: NSURLSession, manifest: RecitationManifest): CompletableDeferred<Unit> {
        val adopted = CompletableDeferred<Unit>()
        session.getTasksWithCompletionHandler { _, _, downloads ->
            delegateQueue.addOperationWithBlock {
                val seeds = mutableMapOf<DownloadKey, DownloadState>()
                downloads?.forEach { task ->
                    // A throw here would end the app: this is a block iOS calls.
                    runCatching { adopt(task as? NSURLSessionDownloadTask, manifest) }.getOrNull()?.let { seeds += it }
                }
                reported.update { current -> adoptSeeds(current, seeds) }
                adopted.complete(Unit)
            }
        }
        return adopted
    }

    /**
     * One task's state for [adoptTasksOf], or null when it is not one to adopt: not running (a
     * task being cancelled or completed still has its callbacks to come), heard end already, or
     * a surah the catalogue does not hold. Gives the task the start and the size its progress is
     * counted from, unless this process has already given it one.
     */
    private fun adopt(task: NSURLSessionDownloadTask?, manifest: RecitationManifest): Pair<DownloadKey, DownloadState>? {
        if (task == null || (task.state != NSURLSessionTaskStateRunning && task.state != NSURLSessionTaskStateSuspended)) return null
        val wire = task.taskDescription ?: return null
        val key = DownloadKey.parse(wire) ?: return null
        if (key in ended) return null
        val asset = manifest.reciter(key.reciterId)?.surah(key.surah) ?: return null
        // The part is appended to only when a task lands, so while one is alive it is exactly what
        // the task's Range continues from; a part as large as the surah is fetched afresh (startTask).
        val part = fs.metadataOrNull(library.partFor(key.reciterId, key.surah))?.size ?: 0L
        val base = if (part < asset.bytes) part else 0L
        startedAt.setIfAbsent(wire, base)
        sizes.setIfAbsent(wire, asset.bytes)
        return key to adoptedState(base, task.countOfBytesReceived, asset.bytes)
    }

    private suspend fun start(surahs: List<Int>, reciterId: String, allowMobileOnce: Boolean) = starting.withLock {
        // A tap as the app opens waits for the read of what iOS is still carrying (B12).
        seedOnce()
        if (surahs.isEmpty()) return@withLock
        val manifest = manifests.current()
        val reciter = manifest.reciter(reciterId) ?: return@withLock
        val allowCellular = allowMobileOnce || settings.recitationSettings.first().downloadOnMobileData
        val session = if (allowCellular) mobileSession else wifiSession
        for (surah in surahs) {
            val asset = reciter.surah(surah) ?: continue
            val key = DownloadKey(reciterId, surah)
            // A part as large as the surah is not resumed but fetched again (startTask), so it
            // goes before the check rather than after: left on disk it was counted once as
            // space used and again as space needed, and a Retry after a commit that could not
            // move a verified part was refused for room it would have had. Not while the surah
            // is on its way: a part being verified is that size too.
            if (!reported.value[key].isOnItsWay) dropWholePart(key, asset)
            // Room is checked against what every accepted download, of any request, still has
            // to write (bug hunt B2): a background session starts its tasks when the system
            // chooses, so free space has not moved yet, and a whole Quran used to be accepted
            // surah by surah against the same figure until it filled the phone. A refusal is
            // reported and the loop goes on, so a smaller surah further on can still fit.
            // The tasks iOS was still carrying when the app was opened count too, and a surah
            // among them is on its way: [seedOnce], above, reads them into `reported` first
            // (bug hunt B12).
            val admission = loop.admit(key, asset, allowCellular, reported.value) { other ->
                manifest.reciter(other.reciterId)?.surah(other.surah)?.bytes
            }
            when (admission) {
                // Already on its way: its task answers this request too, as Android's KEEP does. A
                // second task for the same surah used to start on every re-ask (Next, the header,
                // the whole Quran again), and on a slow connection the tasks shared the bandwidth,
                // the bar jumped between their counts, and both appended to the same `.part`.
                // Retry clears the key first.
                Admission.OnItsWay -> continue
                is Admission.Refused -> {
                    report(key, freshFailure(admission.reason))
                    continue
                }
                Admission.Start -> Unit
            }
            startTask(key, asset, reciter, manifest, session)
        }
    }

    /**
     * Settings › Recitation's mobile data switch, turned (settings-data-1). [start] picks a task's
     * session once, by the switch as it stood, and a background session's `allowsCellularAccess`
     * is fixed for its life, so a change used to reach only the next tap: turned off, a whole Quran
     * already in the mobile session went on over mobile data; turned on, surahs in the Wi-Fi
     * session went on waiting for Wi-Fi, and asking again changed nothing, since a surah on its way
     * is left to its task. Now every task not yet landed gets what [mobileDataSwitched] decides:
     * moved to the other session, or stopped with the refusal a tap gets on mobile data. A task
     * whose bytes are arriving finishes its surah (decision 3): the part grows only when a task
     * lands ([adopt]), so a cancel would throw away what it has received.
     *
     * Each task is moved or stopped on the delegate queue, one at a time with its own callbacks,
     * and [disown]ed there first, so nothing it reports afterwards touches its surah. Then each
     * moved surah starts again from its part, in surah order, under [starting] as every start
     * is, so its report keeps its room booked. A download allowed "this once" is in the mobile
     * session like the rest, and follows the switch too.
     */
    private suspend fun followSwitch(allowed: Boolean) = starting.withLock {
        seedOnce()
        val manifest = manifests.current()
        val network = conditions.network()
        val moves = mutableListOf<Move>()
        for ((session, allowsMobile) in listOf(wifiSession to false, mobileSession to true)) {
            val tasks = downloadTasksOf(session)
            moves += onDelegateQueue {
                // A throw here would end the app: this is a block iOS calls.
                tasks.mapNotNull { task ->
                    runCatching { switchTask(task, allowsMobile, allowed, network, manifest) }.getOrNull()
                }
            }
        }
        for (move in moves.sortedBy { it.key.surah }) {
            startTask(move.key, move.asset, move.reciter, manifest, if (move.allowsMobile) mobileSession else wifiSession)
        }
    }

    /** A surah [followSwitch] restarts, in the session [allowsMobile] names. */
    private class Move(val key: DownloadKey, val asset: SurahAsset, val reciter: Reciter, val allowsMobile: Boolean)

    /**
     * [followSwitch]'s answer for one [task] of the session that [allowsMobile] names, on the
     * delegate queue: null when it stays as it is or is stopped here, the move otherwise. A task
     * not running, not one of ours any more, cancelled for running past its surah, or with every
     * byte in (its hand-over is on its way to this queue) is left alone, and so is one whose surah
     * the catalogue no longer holds, which could not be started again.
     */
    private fun switchTask(
        task: NSURLSessionDownloadTask,
        allowsMobile: Boolean,
        allowed: Boolean,
        network: NetworkKind,
        manifest: RecitationManifest,
    ): Move? {
        if (task.state != NSURLSessionTaskStateRunning && task.state != NSURLSessionTaskStateSuspended) return null
        val wire = task.taskDescription ?: return null
        val key = DownloadKey.parse(wire) ?: return null
        if (overran[wire] != null) return null
        val received = task.countOfBytesReceived
        val expected = task.countOfBytesExpectedToReceive
        if (expected > 0L && received >= expected) return null
        val outcome = mobileDataSwitched(allowed, network, reported.value[key], allowsMobile, received = received > 0L)
        return when (outcome) {
            SwitchOutcome.Unchanged -> null
            SwitchOutcome.NeedsWifi -> {
                disown(task, wire)
                report(key, freshFailure(DownloadFailure.NEEDS_WIFI))
                null
            }
            is SwitchOutcome.Requeued -> {
                val reciter = manifest.reciter(key.reciterId) ?: return null
                val asset = reciter.surah(key.surah) ?: return null
                disown(task, wire)
                Move(key, asset, reciter, outcome.allowsMobile)
            }
        }
    }

    /**
     * Cancels a task that is no longer its surah's, on the delegate queue. Its description goes
     * first: every delegate callback reads the key from it, so nothing still to come for this task
     * (its cancellation, a late `didWriteData`) can clear or overwrite its surah's state, drop the
     * start and size the next task records, or append to the part the next task continues.
     */
    private fun disown(task: NSURLSessionDownloadTask, wire: String) {
        task.taskDescription = null
        startedAt.remove(wire)
        sizes.remove(wire)
        task.cancel()
    }

    /** [session]'s download tasks, or none if the list has not come back within [SEED_WAIT_MS]. */
    private suspend fun downloadTasksOf(session: NSURLSession): List<NSURLSessionDownloadTask> {
        val listed = CompletableDeferred<List<NSURLSessionDownloadTask>>()
        session.getTasksWithCompletionHandler { _, _, downloads ->
            listed.complete(downloads?.mapNotNull { it as? NSURLSessionDownloadTask }.orEmpty())
        }
        return withTimeoutOrNull(SEED_WAIT_MS) { listed.await() }.orEmpty()
    }

    /** Runs [block] on the delegate queue, one at a time with the sessions' callbacks, and waits for it. */
    private suspend fun <T> onDelegateQueue(block: () -> T): T {
        val done = CompletableDeferred<T>()
        delegateQueue.addOperationWithBlock {
            runCatching(block).fold(onSuccess = { done.complete(it) }, onFailure = { done.completeExceptionally(it) })
        }
        return done.await()
    }

    /** Deletes [key]'s part when it is as large as the surah or larger (see [start]). */
    private fun dropWholePart(key: DownloadKey, asset: SurahAsset) {
        val part = library.partFor(key.reciterId, key.surah)
        if ((fs.metadataOrNull(part)?.size ?: 0L) >= asset.bytes) runCatching { fs.delete(part) }
    }

    /**
     * Creates and resumes one surah's task, and reports it before returning: that report is what
     * reserves its bytes for the next surah's check, so it happens under [starting].
     */
    private fun startTask(key: DownloadKey, asset: SurahAsset, reciter: Reciter, manifest: RecitationManifest, session: NSURLSession) {
        val reciterId = key.reciterId
        val surah = key.surah
        val part = library.partFor(reciterId, surah)
        var have = fs.metadataOrNull(part)?.size ?: 0L
        if (have >= asset.bytes) {
            runCatching { fs.delete(part) }
            have = 0L
        }
        val url = NSURL.URLWithString(manifest.assetUrl(reciter, surah)) ?: return
        val request = (NSMutableURLRequest.requestWithURL(url) as NSMutableURLRequest).apply {
            // A background session honours the headers a request carries, which is what makes
            // resume possible without the session's own resume-data machinery — that only
            // survives a cancellation we performed, not a process the system reclaimed.
            if (have > 0L) setValue("bytes=$have-", forHTTPHeaderField = "Range")
        }
        val task = session.downloadTaskWithRequest(request)
        task.taskDescription = key.wire
        startedAt[key.wire] = have
        sizes[key.wire] = asset.bytes
        overran.remove(key.wire)
        // stillToLand counts a Queued surah whole: Queued means no part of it is on disk.
        report(key, if (have > 0L) DownloadState.Downloading(have, asset.bytes) else DownloadState.Queued)
        task.resume()
    }

    /**
     * Always ends the Verifying chip, in Done or a failure with Retry: the manifest read that
     * comes before `DownloadLoop.finish` can throw too, and the scope's handler cannot know which
     * surah a throw belonged to.
     */
    private suspend fun commit(key: DownloadKey) {
        sizes.remove(key.wire)
        val outcome = try {
            val asset = manifests.current().reciter(key.reciterId)?.surah(key.surah)
            if (asset == null) DownloadOutcome.Failed(DownloadFailure.SERVER) else loop.finish(key, asset)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            DownloadOutcome.Failed(DownloadFailure.SERVER)
        }
        when (outcome) {
            DownloadOutcome.Done -> clear(key)
            is DownloadOutcome.Failed -> report(key, freshFailure(outcome.reason))
        }
    }

    private fun cancelTasks(matches: (String) -> Boolean) {
        listOf(wifiSession, mobileSession).forEach { session -> cancelTasksIn(session, matches) }
    }

    private fun cancelTasksIn(session: NSURLSession, matches: (String) -> Boolean) {
        session.getTasksWithCompletionHandler { _, _, downloads ->
            downloads?.forEach { task ->
                val download = task as? NSURLSessionDownloadTask ?: return@forEach
                val wire = download.taskDescription ?: return@forEach
                if (matches(wire)) {
                    startedAt.remove(wire)
                    sizes.remove(wire)
                    overran.remove(wire)
                    download.cancel()
                }
            }
        }
    }

    /**
     * `update` rather than `reported.value = reported.value + …`: the delegate reports from its own
     * queue while `start()` reports from `Dispatchers.Default`, and a plain read-modify-write drops
     * whichever of two overlapping updates lost the race — a download row that then never moves.
     */
    private fun report(key: DownloadKey, state: DownloadState) {
        reported.update { it + (key to state) }
    }

    /** A committed surah leaves the map: from here on the library is what reports it. */
    private fun clear(key: DownloadKey) {
        reported.update { it - key }
    }

    private companion object {
        /** Spec: the session identifier is the recitation package. */
        const val SESSION_ID = "world.taqwa.app.recitation"

        /** Its cellular twin; see [wifiSession]. */
        const val MOBILE_SESSION_ID = "world.taqwa.app.recitation.mobile"

        const val NSURL_ERROR_CANCELLED = -999L
        const val NSURL_ERROR_NOT_CONNECTED = -1009L
        const val NSURL_ERROR_NETWORK_LOST = -1005L
        const val NSURL_ERROR_DATA_NOT_ALLOWED = -1020L

        /** NSURLErrorCannotCreateFile (-3000) to NSURLErrorCannotMoveFile (-3005): a file the system could not write. */
        val NSURL_ERROR_FILE = -3005L..-3000L

        /**
         * How long a start waits for the sessions' tasks to be read ([seedOnce]): the read is the
         * phone's own list and comes back in milliseconds, and a bound keeps one that never does
         * from holding up every later download.
         */
        const val SEED_WAIT_MS = 3_000L
    }
}

/**
 * One of the two background sessions' configuration ([SurahDownloader.wifiSession]). The
 * [identifier] is how iOS hands a relaunched app the downloads still in flight, so it goes in
 * exactly as it is given; the cookie rules and the User-Agent are the manifest GET's
 * ([carryingNothingExtra]).
 */
internal fun backgroundConfiguration(identifier: String, allowsCellular: Boolean): NSURLSessionConfiguration =
    NSURLSessionConfiguration.backgroundSessionConfigurationWithIdentifier(identifier).apply {
        setAllowsCellularAccess(allowsCellular)
        setSessionSendsLaunchEvents(true)
        carryingNothingExtra()
    }

/**
 * Free space on the volume Application Support lives on, and what kind of network the phone is on.
 *
 * The network has to be answered before a task is created. With *no connection at all* the reader
 * in a dead spot was shown a progress bar for a transfer that had not begun, the defect the Android
 * side had too; on *mobile data alone* a Wi-Fi-only surah was created all the same and iOS held it
 * without a word (bug hunt B13). So this answers all three, from the interface the system's path
 * uses ([networkKindOf]): [NetworkKind.NONE] when the path is unsatisfied, [NetworkKind.METERED] on
 * cellular alone, and [NetworkKind.UNMETERED] otherwise, a personal hotspot included, since it
 * arrives over Wi-Fi.
 */
@OptIn(ExperimentalForeignApi::class)
class IosDownloadConditions : DownloadConditions {

    init {
        // Started here rather than at the first question, so the monitor has had the whole of the
        // app's life to answer one by the time a reader taps Download.
        IosNetworkPath.start()
    }

    override suspend fun network(): NetworkKind = IosNetworkPath.kind()

    override suspend fun freeBytes(): Long {
        val directory = recitationFilesDirectory().toString()
        val attributes = NSFileManager.defaultManager.attributesOfFileSystemForPath(directory, null)
        return (attributes?.get(NSFileSystemFreeSize) as? NSNumberLike)?.longValue ?: Long.MAX_VALUE
    }
}

private typealias NSNumberLike = platform.Foundation.NSNumber

/**
 * A `Map<String, Long>` that more than one thread may touch.
 *
 * The download delegate reads and removes on the session's delegate queue while `start()` is still
 * inserting from `Dispatchers.Default`, so a plain `mutableMapOf` here is a real data race:
 * concurrent `HashMap.put` corrupts buckets rather than merely losing an entry. An immutable map
 * behind a compare-and-set loop needs no lock and cannot drop a write it raced with.
 */
private class AtomicLongMap {

    private val ref = AtomicReference<Map<String, Long>>(emptyMap())

    operator fun get(key: String): Long? = ref.value[key]

    operator fun set(key: String, value: Long) = mutate { it + (key to value) }

    fun setIfAbsent(key: String, value: Long) = mutate { if (key in it) it else it + (key to value) }

    fun remove(key: String) = mutate { it - key }

    private fun mutate(change: (Map<String, Long>) -> Map<String, Long>) {
        while (true) {
            val current = ref.value
            if (ref.compareAndSet(current, change(current))) return
        }
    }
}

/**
 * `NWPathMonitor`, once for the process: what kind of network the system would let a transfer over.
 *
 * A monitor rather than a one-shot check because Network.framework has no one-shot check — the
 * path arrives on a callback. The first answer takes a few milliseconds, so [kind] waits a
 * moment for it and **defaults to connected, not on mobile data** if it has not come: a downloader
 * that refused because it had not been told yet would refuse the first tap of every launch.
 */
@OptIn(ExperimentalForeignApi::class)
private object IosNetworkPath {

    /** One value rather than a flag per interface, so a change of network is never read half-made. */
    @Volatile
    private var current = NetworkKind.UNMETERED

    private val first = CompletableDeferred<Unit>()

    /** Held for the life of the process; a monitor nobody references stops reporting. */
    private var monitor: nw_path_monitor_t? = null

    fun start() {
        if (monitor != null) return
        val made = nw_path_monitor_create() ?: return
        monitor = made
        nw_path_monitor_set_update_handler(made) { path ->
            current = if (path == null) {
                NetworkKind.NONE
            } else {
                networkKindOf(
                    satisfied = nw_path_get_status(path) == nw_path_status_satisfied,
                    usesCellular = nw_path_uses_interface_type(path, nw_interface_type_cellular),
                    usesWifi = nw_path_uses_interface_type(path, nw_interface_type_wifi),
                    usesWired = nw_path_uses_interface_type(path, nw_interface_type_wired),
                )
            }
            first.complete(Unit)
        }
        nw_path_monitor_set_queue(made, dispatch_get_main_queue())
        nw_path_monitor_start(made)
    }

    suspend fun kind(): NetworkKind {
        start()
        withTimeoutOrNull(FIRST_ANSWER_MS) { first.await() }
        return current
    }

    /** Long enough for a path that is already known, short enough not to be felt under a thumb. */
    private const val FIRST_ANSWER_MS = 400L
}

/**
 * The hook `iOSApp.swift` calls from `application(_:handleEventsForBackgroundURLSession:)`.
 *
 * Two things have to happen there and only there: the completion handler iOS hands over must be
 * remembered under the identifier it belongs to, so it can be called once every delegate callback
 * for that session has been delivered, and the sessions have to be recreated, because a relaunched
 * process has no sessions at all and iOS delivers nothing until one with the right identifier
 * exists.
 *
 * `application(_:handleEventsForBackgroundURLSession:)` is a UIKit app-delegate callback, so this
 * is the main thread — the only thread [backgroundCompletions] is ever touched from.
 */
fun wakeRecitationDownloads(identifier: String, completion: () -> Unit) {
    backgroundCompletions[identifier] = completion
    world.taqwa.app.di.appContainer.surahDownloader.attach()
}

actual fun createSurahDownloader(
    library: RecitationLibrary,
    manifests: ManifestProvider,
    settings: SettingsRepository,
    quran: QuranSource,
): SurahDownloader = SurahDownloader(library, manifests, settings, quran)

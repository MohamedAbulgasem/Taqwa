package world.taqwa.app.feature.recitation

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import world.taqwa.app.feature.quran.FakeQuranSource
import world.taqwa.app.quran.TextKind
import world.taqwa.app.quran.TranslationInfo
import world.taqwa.app.recitation.DownloadFailure
import world.taqwa.app.recitation.DownloadKey
import world.taqwa.app.recitation.DownloadState
import world.taqwa.app.recitation.NowPlayingText
import world.taqwa.app.recitation.PlaybackState
import world.taqwa.app.recitation.RecitationManifest
import world.taqwa.app.recitation.RecitationSettings
import world.taqwa.app.recitation.Reciter
import world.taqwa.app.recitation.SpeechVoice
import world.taqwa.app.recitation.SpokenTranslation
import world.taqwa.app.recitation.SurahAsset
import world.taqwa.app.recitation.SurahSkip
import world.taqwa.app.recitation.SurahTimeline
import world.taqwa.app.recitation.VoiceStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The controller's decisions, with every collaborator replaced. Nothing here touches a file, a
 * DataStore or a platform player — which is the point of the ports in `RecitationPorts.kt`: this
 * class is only judgement, and judgement is what a unit test can hold to account.
 *
 * The scope is `runTest`'s own `backgroundScope` on an unconfined dispatcher, so every flow the
 * controller assembles settles before the next assertion rather than a frame later.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RecitationControllerTest {

    private val alafasy = Reciter(
        id = "ar.alafasy",
        nameEn = "Mishary Rashid Alafasy",
        nameAr = "مشاري راشد العفاسي",
        style = "murattal",
        kbps = 64,
        gapMs = 300,
        hue = "amber",
        release = "audio-ar.alafasy-v1",
        totalBytes = 860_636_852L,
        surahs = listOf(SurahAsset(1, 381_780L, "a"), SurahAsset(2, 58_538_153L, "b"), SurahAsset(112, 112_778L, "c")),
    )

    private val husary = alafasy.copy(
        id = "ar.husary",
        nameEn = "Mahmoud Khalil Al-Husary",
        nameAr = "محمود خليل الحصري",
        hue = "clay",
        release = "audio-ar.husary-v1",
    )

    private val catalogue = RecitationManifest(
        schema = 1,
        generated = "2026-09-12T00:00:00Z",
        base = "https://example.invalid/",
        reciters = listOf(alafasy, husary),
    )

    private class FakePlayer : PlayerPort {
        val loads = mutableListOf<Triple<String, Int, Int>>()
        var plays = 0
        var toggles = 0
        var stops = 0
        private val _state = MutableStateFlow(PlaybackState.EMPTY)
        override val state: StateFlow<PlaybackState> = _state.asStateFlow()
        private val _skips = MutableSharedFlow<SurahSkip>(extraBufferCapacity = 4)
        override val skips: Flow<SurahSkip> = _skips

        /** A lock screen, headset or car pressing previous or next. */
        fun press(skip: SurahSkip) { _skips.tryEmit(skip) }

        /**
         * The iPhone's Play in the hold (WP60): it takes back a pause made there and sounds nothing,
         * so the hold stands for the controller's breath or landing. Off, it is Android's (see [play]).
         */
        var playInHoldSoundsNothing = false

        private val _surahEnds = MutableSharedFlow<Int>(extraBufferCapacity = 4)
        override val surahEnds: Flow<Int> = _surahEnds

        /** The surah reading itself out: the platform holds it, paused at its end, and says so. */
        fun playOut() {
            val surah = _state.value.surah ?: return
            holding = true
            _state.value = _state.value.copy(playing = false)
            _surahEnds.tryEmit(surah)
        }

        private val _sessionEnds = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
        override val sessionEnds: Flow<Unit> = _sessionEnds

        /**
         * Android letting the session go on its own, as it does after a swipe out of Recents with
         * nothing playing (WP60): the player says so, then empties.
         */
        fun endSession() {
            _sessionEnds.tryEmit(Unit)
            holding = false
            _state.value = PlaybackState.EMPTY
        }

        /**
         * True from a play-out until a load puts the next surah in, a play or a stop: the platforms
         * hold the ended surah until then, through the load that answers it (spec §16.1).
         */
        private var holding = false

        /**
         * Per surah: a load of it waits here before it loads anything, as a container still being
         * split or read does, and the wait cannot be cancelled, as the split cannot. A load
         * cancelled meanwhile learns it once the wait is over, and loads nothing.
         */
        val splitGates = mutableMapOf<Int, CompletableDeferred<Unit>>()

        fun emit(value: PlaybackState) {
            // Playing again is the hold left, on both platforms: a seek back into the ended surah.
            if (value.playing) holding = false
            _state.value = value
        }

        /** Closed by a test that wants `load` in flight — the state already updated, as a real
         * player's would be by the time it is worth asking about, but the suspend fun not yet
         * returned — while it drives the controller from the outside. */
        var loadGate: CompletableDeferred<Unit>? = null

        /** Surahs whose container cannot be read: their `load` returns having loaded nothing,
         * and whatever was loaded before is still there, as on the platforms. */
        var unreadable: Set<Int> = emptySet()

        /** One voice's copy of a surah that cannot be read (reciter id, surah), the others' fine. */
        var unreadableCopies: Set<Pair<String, Int>> = emptySet()

        override suspend fun load(
            reciter: Reciter,
            surah: Int,
            startAyah: Int,
            text: NowPlayingText,
            speech: SpokenTranslation?,
            ayahs: List<Int>?,
        ) {
            splitGates[surah]?.let { gate ->
                withContext(NonCancellable) { gate.await() }
                currentCoroutineContext().ensureActive()
            }
            if (surah in unreadable || (reciter.id to surah) in unreadableCopies) return
            loads += Triple(reciter.id, surah, startAyah)
            speeches += speech
            passages += ayahs
            lastText = text
            // Paused on the way here from a surah that played out: put in, and not played.
            val paused = _state.value.pausedAtEnd
            holding = false
            _state.value = PlaybackState(
                reciterId = reciter.id,
                surah = surah,
                ayah = startAyah,
                ayahCount = ayahs?.size ?: 7,
                playing = !paused,
                pausedAtEnd = paused,
            )
            loadGate?.await()
        }

        /** The ayahs each load was limited to, in order: null for a whole surah. */
        val passages = mutableListOf<List<Int>?>()

        val speeches = mutableListOf<SpokenTranslation?>()
        val speechUpdates = mutableListOf<SpokenTranslation?>()
        override fun setSpeech(speech: SpokenTranslation?) { speechUpdates += speech }

        var lastText: NowPlayingText? = null
        var pauses = 0
        override fun play() {
            plays++
            if (playInHoldSoundsNothing && holding) {
                _state.value = _state.value.copy(pausedAtEnd = false)
                return
            }
            // Android's Play in the hold plays the ended surah's last ayah again (Media3 seeks an
            // ended player back first), and the hold is over: a pause after it is an ordinary one.
            holding = false
            _state.value = _state.value.copy(playing = true, pausedAtEnd = false)
        }

        /** A pause, by any route: the headphones pulled out and a call come here too. */
        override fun pause() {
            pauses++
            _state.value = _state.value.copy(playing = false, pausedAtEnd = _state.value.pausedAtEnd || holding)
        }
        override fun toggle() { toggles++ }

        /** How often the controller asked for the ended surah to stand past the platforms' own lapse. */
        var keeps = 0
        override fun keepHolding() { keeps++ }
        override fun seekToAyah(n: Int) = Unit
        val surahSeeks = mutableListOf<Long>()

        /** Set, both seeks land on an ayah's start on this clock, as the players' do (spec §3). */
        var clock: SurahTimeline? = null
        var gaps: (Int) -> Boolean = { false }
        val minuteSeeks = mutableListOf<Pair<Int, Boolean>>()
        override fun seekToSurahTime(positionMs: Long) {
            surahSeeks += positionMs
            clock?.let { land(it.startOf(it.snapToAyah(positionMs, gaps))) }
        }
        override fun seekToMinute(minute: Int, forward: Boolean) {
            minuteSeeks += minute to forward
            val c = clock ?: return
            c.minuteStep(_state.value.surahPositionMs, minute, forward, gaps)?.let { land(c.startOf(it)) }
        }
        private fun land(ms: Long) { _state.value = _state.value.copy(surahPositionMs = ms) }
        override fun next() = Unit
        override fun previous() = Unit
        override fun stop() {
            stops++
            holding = false
            _state.value = PlaybackState.EMPTY
        }
    }

    private class FakeDownloader : DownloaderPort {
        val enqueued = mutableListOf<Pair<DownloadKey, Boolean>>()
        val cancelled = mutableListOf<DownloadKey>()
        private val _states = MutableStateFlow<Map<DownloadKey, DownloadState>>(emptyMap())
        override val states: StateFlow<Map<DownloadKey, DownloadState>> = _states.asStateFlow()

        fun emit(value: Map<DownloadKey, DownloadState>) {
            _states.value = value
        }

        override fun enqueue(key: DownloadKey, allowMobileOnce: Boolean) {
            enqueued += key to allowMobileOnce
        }

        override fun cancel(key: DownloadKey) {
            cancelled += key
        }

        override suspend fun retry(key: DownloadKey) {
            enqueued += key to false
        }

        /** What [fits] answers (WP54), and every surah it was asked about, in order. */
        var fitsNow = false
        val askedToFit = mutableListOf<DownloadKey>()

        override suspend fun fits(key: DownloadKey): Boolean {
            askedToFit += key
            return fitsNow
        }

        val batches = mutableListOf<Pair<String, Boolean>>()
        val batchesCancelled = mutableListOf<String>()

        /** The surah each whole-Quran request named to go first, in order (Q5): null from Settings. */
        val firstSurahs = mutableListOf<Int?>()

        override fun enqueueReciter(reciterId: String, allowMobileOnce: Boolean, firstSurah: Int?) {
            batches += reciterId to allowMobileOnce
            firstSurahs += firstSurah
        }

        override fun cancelReciter(reciterId: String) {
            batchesCancelled += reciterId
        }
    }

    private class FakeLibrary : LibraryPort {
        val owned = MutableStateFlow<Map<String, Set<Int>>>(emptyMap())
        override fun downloaded(reciterId: String): Flow<Set<Int>> = owned.map { it[reciterId].orEmpty() }

        private class Hold(var after: Int, val answerLate: Boolean, val gate: CompletableDeferred<Unit>)

        private var hold: Hold? = null

        /**
         * Holds a read of the library in flight (R1-2), as a real read's caller resumes a moment
         * after the read: the read [after] reads from now waits for the gate returned. It answers
         * as the library was when it was asked, so a surah that commits meanwhile finds the answer
         * already given; with [answerLate], as the library is when the gate opens. One read.
         */
        fun holdRead(after: Int = 0, answerLate: Boolean = false): CompletableDeferred<Unit> =
            CompletableDeferred<Unit>().also { hold = Hold(after, answerLate, it) }

        override suspend fun isDownloaded(reciterId: String, surah: Int): Boolean {
            val asked = surah in owned.value[reciterId].orEmpty()
            val held = hold ?: return asked
            if (held.after > 0) {
                held.after--
                return asked
            }
            hold = null
            held.gate.await()
            return if (held.answerLate) surah in owned.value[reciterId].orEmpty() else asked
        }

        fun put(reciterId: String, surahs: Set<Int>) {
            owned.value = owned.value + (reciterId to surahs)
        }

        val bytes = mutableMapOf<String, Long>()
        val deleted = mutableListOf<Pair<String, Int>>()
        val wiped = mutableListOf<String>()

        override suspend fun bytesUsed(reciterId: String): Long = bytes[reciterId] ?: 0L
        override suspend fun bytesUsedTotal(): Long = bytes.values.sum()

        override suspend fun delete(reciterId: String, surah: Int) {
            deleted += reciterId to surah
            owned.value = owned.value + (reciterId to (owned.value[reciterId].orEmpty() - surah))
        }

        override suspend fun deleteReciter(reciterId: String) {
            wiped += reciterId
            owned.value = owned.value - reciterId
        }
    }

    private class FakeSettings : RecitationSettingsPort {
        val stored = MutableStateFlow(RecitationSettings())

        /**
         * Set by a test that wants a read of the settings in flight (R1-2): a read begun while it
         * is set waits for it, as a DataStore read suspends. Collections the controller began
         * before it was set carry on as they were.
         */
        var readGate: CompletableDeferred<Unit>? = null
        override val settings: Flow<RecitationSettings>
            get() = readGate?.let { gate -> flow { gate.await(); emitAll(stored) } } ?: stored
        override suspend fun setReciter(id: String) {
            stored.value = stored.value.copy(reciterId = id)
        }

        override suspend fun setDownloadOnMobileData(value: Boolean) {
            stored.value = stored.value.copy(downloadOnMobileData = value)
        }

        override suspend fun setAutoDownload(value: Boolean) {
            stored.value = stored.value.copy(autoDownload = value, autoDownloadAsked = true)
        }

        override suspend fun setReadAloud(value: Boolean) {
            stored.value = stored.value.copy(readAloud = value)
        }
    }

    private class FakeClips : ClipPort {
        var played = 0
        var stopped = 0

        /** The bytes each play was asked for, in order. */
        val heard = mutableListOf<ByteArray>()

        /**
         * Every end callback ever handed in, in order, and **kept after the clip is stopped or
         * replaced**: a real player's completion can already be posted to the main thread when
         * the stop arrives, so the end of a dead clip may reach the controller late. [finish]
         * honours a stop; [deliver] does not, to put exactly that end in front of the controller.
         */
        val ends = mutableListOf<() -> Unit>()

        /** The interruption callback of each clip played, beside its end in [ends]. */
        private val interrupts = mutableListOf<() -> Unit>()
        private var live: Int? = null

        /** A clip that cannot be played: the platform players call the end before `play` returns. */
        var endsAtOnce = false

        /**
         * The phone refusing the clip the audio at the start, as Android refuses the focus during a
         * call: nothing sounds, and the player says so through the interruption before `play`
         * returns.
         */
        var refuses = false

        /** The old form, as the platform players keep it: whatever cuts the clip short ends it. */
        override fun play(bytes: ByteArray, onEnd: () -> Unit) = play(bytes, onEnd, onEnd)

        override fun play(bytes: ByteArray, onInterrupted: () -> Unit, onEnd: () -> Unit) {
            played++
            heard += bytes
            ends += onEnd
            interrupts += onInterrupted
            when {
                endsAtOnce -> onEnd()
                refuses -> onInterrupted()
                else -> live = ends.lastIndex
            }
        }
        override fun stop() {
            stopped++
            live = null
        }

        /** The clip playing out by itself; a stopped clip has nobody left to tell. */
        fun finish() {
            val index = live ?: return
            live = null
            ends[index]()
        }

        /**
         * The phone taking the audio from the clip: another app's sound, the headphones pulled out,
         * a call, or the recitation itself starting to sound. The platform stops it and says so,
         * which is not an end.
         */
        fun interrupt() {
            val index = live ?: return
            live = null
            interrupts[index]()
        }

        /** The end of the [index]th clip played, whether or not it was stopped or replaced since. */
        fun deliver(index: Int) = ends[index]()
    }

    /**
     * The bundled adhkar clips (adhkar spec §3.5): [bundled] is what the build carries, keyed as
     * the loader is asked - reciter, surah, ayah or null for a whole surah - and [asked] is every
     * question the controller put to it. A closed [gate] holds a read in flight.
     */
    private class FakeAdhkarClips {
        val bundled = mutableMapOf<Triple<String, Int, Int?>, ByteArray>()
        val asked = mutableListOf<Triple<String, Int, Int?>>()
        var gate: CompletableDeferred<Unit>? = null

        suspend fun load(reciterId: String, surah: Int, ayah: Int?): ByteArray? {
            asked += Triple(reciterId, surah, ayah)
            gate?.await()
            return bundled[Triple(reciterId, surah, ayah)]
        }
    }

    private class Harness(
        val player: FakePlayer = FakePlayer(),
        val downloader: FakeDownloader = FakeDownloader(),
        val library: FakeLibrary = FakeLibrary(),
        val settings: FakeSettings = FakeSettings(),
        val clips: FakeClips = FakeClips(),
        val adhkarClips: FakeAdhkarClips = FakeAdhkarClips(),
    )

    /** What the controller told the outside world about engagement, in order (privacy spec
     * §2.2, §2.4): "mark" and "refresh". */
    private class Engagement {
        val events = mutableListOf<String>()
    }

    private fun controller(
        harness: Harness,
        scope: kotlinx.coroutines.CoroutineScope,
        previews: Set<String> = setOf("ar.alafasy"),
        engagement: Engagement = Engagement(),
        readAloud: ReadAloudPort = NoReadAloud,
        quran: world.taqwa.app.quran.QuranSource = FakeQuranSource(),
        /** The provider's answer, asked at start-up and after each refresh (spec 3a §4). */
        manifests: suspend () -> RecitationManifest? = { catalogue },
        /** What the daily check did, besides being recorded: a newer catalogue stored, say. */
        onRefresh: suspend () -> Unit = {},
    ) = RecitationController(
        manifests = manifests,
        library = harness.library,
        downloader = harness.downloader,
        player = harness.player,
        settings = harness.settings,
        quran = quran,
        clips = harness.clips,
        previewBytes = { id -> if (id in previews) ByteArray(8) else null },
        adhkarClipBytes = harness.adhkarClips::load,
        scope = scope,
        markEngaged = { engagement.events += "mark" },
        refreshCatalogue = {
            engagement.events += "refresh"
            onRefresh()
        },
        readAloud = readAloud,
    )

    @Test
    fun `a downloaded surah plays from the ayah that was asked for`() = runTest(UnconfinedTestDispatcher()) {
        val harness = Harness()
        harness.library.put("ar.alafasy", setOf(1, 112))
        val controller = controller(harness, backgroundScope)

        controller.requestPlay(112, 3)

        assertEquals(listOf(Triple("ar.alafasy", 112, 3)), harness.player.loads)
        assertEquals(1, harness.player.plays)
        assertNull(controller.state.value.sheet)
    }

    @Test
    fun `a tap on the line seeks to that share of the surah's clock`() = runTest(UnconfinedTestDispatcher()) {
        val harness = Harness()
        val controller = controller(harness, backgroundScope)
        harness.player.emit(PlaybackState(reciterId = "ar.alafasy", surah = 2, ayah = 1, surahDurationMs = 7_200_000L))

        controller.seekToFraction(0.25f)
        controller.seekToFraction(1.4f)
        controller.seekToFraction(-0.2f)

        assertEquals(listOf(1_800_000L, 7_200_000L, 0L), harness.player.surahSeeks)
    }

    @Test
    fun `a tap before the surah has a clock seeks nowhere`() = runTest(UnconfinedTestDispatcher()) {
        val harness = Harness()
        val controller = controller(harness, backgroundScope)
        harness.player.emit(PlaybackState(reciterId = "ar.alafasy", surah = 2, ayah = 1))

        controller.seekToFraction(0.5f)
        controller.seekToFraction(Float.NaN)

        assertTrue(harness.player.surahSeeks.isEmpty())
    }

    @Test
    fun `a screen reader's swipe on the line moves the spoken minute by one each way`() = runTest(UnconfinedTestDispatcher()) {
        val harness = Harness()
        val controller = controller(harness, backgroundScope)
        // Ayahs of 41 s a second apart: one starts every 42 s, across every minute's edge.
        val clock = SurahTimeline(List(199) { if (it % 2 == 0) 41_000L else 1_000L })
        harness.player.clock = clock
        harness.player.gaps = { it % 2 == 1 }
        harness.player.emit(PlaybackState(reciterId = "ar.alafasy", surah = 2, ayah = 18, surahPositionMs = 725_000L, surahDurationMs = clock.totalMs))
        fun spoken() = SeekSpeech.minutes(harness.player.state.value.surahPositionMs, clock.totalMs)
        // Android's swipe, range / (steps + 1), then iOS's, range / steps.
        val sizes = listOf<(SeekMinutes) -> Float>({ it.total.toFloat() / (it.steps + 1) }, { it.total.toFloat() / it.steps })
        for (size in sizes) {
            repeat(10) {
                val at = spoken()
                SeekSpeech.step(at.elapsed + size(at), at)!!.let { controller.seekToMinute(it.minute, it.forward) }
                assertEquals(at.elapsed + 1, spoken().elapsed)
            }
            repeat(10) {
                val at = spoken()
                SeekSpeech.step(at.elapsed - size(at), at)!!.let { controller.seekToMinute(it.minute, it.forward) }
                assertEquals(at.elapsed - 1, spoken().elapsed)
            }
        }
        assertTrue(harness.player.surahSeeks.isEmpty(), "a swipe never goes through the tap's seek")
    }

    @Test
    fun `the tap's seek given the next minute stays in this one`() = runTest(UnconfinedTestDispatcher()) {
        // Why the swipe has a seek of its own: from 12:05, the tap's route to 13:00 lands on the
        // ayah that began at 12:36, so the spoken minute would stay 12 and every swipe would restart it.
        val harness = Harness()
        val controller = controller(harness, backgroundScope)
        val clock = SurahTimeline(List(199) { if (it % 2 == 0) 41_000L else 1_000L })
        harness.player.clock = clock
        harness.player.gaps = { it % 2 == 1 }
        harness.player.emit(PlaybackState(reciterId = "ar.alafasy", surah = 2, ayah = 18, surahPositionMs = 725_000L, surahDurationMs = clock.totalMs))

        controller.seekToFraction(13 * 60_000f / clock.totalMs)

        assertEquals(756_000L, harness.player.state.value.surahPositionMs)
        assertEquals(12, SeekSpeech.minutes(756_000L, clock.totalMs).elapsed)
    }

    @Test
    fun `a swipe before the surah has a clock seeks nowhere`() = runTest(UnconfinedTestDispatcher()) {
        val harness = Harness()
        val controller = controller(harness, backgroundScope)
        harness.player.emit(PlaybackState(reciterId = "ar.alafasy", surah = 2, ayah = 1))

        controller.seekToMinute(1, forward = true)

        assertTrue(harness.player.minuteSeeks.isEmpty())
    }

    @Test
    fun `a surah that is not on the phone opens the download sheet instead`() = runTest(UnconfinedTestDispatcher()) {
        val harness = Harness()
        val controller = controller(harness, backgroundScope)

        controller.requestPlay(2, 255)

        assertTrue(harness.player.loads.isEmpty())
        val sheet = assertNotNull(controller.state.value.sheet)
        assertEquals(2, sheet.surah)
        assertEquals("ar.alafasy", sheet.reciter.id)
        assertEquals(58_538_153L, sheet.bytes)
        assertEquals(SheetPhase.Ready(needsWifiNote = true), sheet.phase)
    }

    @Test
    fun `confirming the sheet enqueues the surah with the override flag`() = runTest(UnconfinedTestDispatcher()) {
        val harness = Harness()
        val controller = controller(harness, backgroundScope)

        controller.requestPlay(2, 255)
        controller.confirmDownload(allowMobileOnce = true)

        assertEquals(listOf(DownloadKey("ar.alafasy", 2) to true), harness.downloader.enqueued)
    }

    @Test
    fun `the download committing plays the ayah the reader originally asked for`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            val controller = controller(harness, backgroundScope)

            controller.requestPlay(2, 255)
            controller.confirmDownload(allowMobileOnce = false)
            assertTrue(harness.player.loads.isEmpty())

            // What the downloader does when a surah commits: it enters the library.
            harness.library.put("ar.alafasy", setOf(2))

            assertEquals(listOf(Triple("ar.alafasy", 2, 255)), harness.player.loads)
            assertNull(controller.state.value.sheet)
        }

    @Test
    fun `a surah committing for a reciter nobody is waiting on plays nothing`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(2, 255)
            controller.confirmDownload(allowMobileOnce = false)

            harness.library.put("ar.husary", setOf(2))

            assertTrue(harness.player.loads.isEmpty())
        }

    @Test
    fun `a failed download shows its reason on the sheet`() = runTest(UnconfinedTestDispatcher()) {
        val harness = Harness()
        val controller = controller(harness, backgroundScope)
        controller.requestPlay(2, 255)

        harness.downloader.emit(
            mapOf(DownloadKey("ar.alafasy", 2) to DownloadState.Failed(DownloadFailure.NEEDS_WIFI)),
        )

        assertEquals(SheetPhase.Failed(DownloadFailure.NEEDS_WIFI), controller.state.value.sheet?.phase)
    }

    @Test
    fun `a running download becomes the sheet's progress bar and the header's ring`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(2, 255)

            harness.downloader.emit(
                mapOf(DownloadKey("ar.alafasy", 2) to DownloadState.Downloading(29_269_076L, 58_538_153L)),
            )

            assertEquals(
                SheetPhase.Downloading(29_269_076L, 58_538_153L),
                controller.state.value.sheet?.phase,
            )
            val header = controller.state.value.header(2)
            assertTrue(header is HeaderState.Downloading)
            assertEquals(0.5f, header.fraction, 0.01f)
        }

    @Test
    fun `a new surah starts the progress line at nothing rather than where the last one ended`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(1, 2))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(1, 1)
            harness.player.emit(
                PlaybackState(
                    reciterId = "ar.alafasy",
                    surah = 1,
                    ayah = 7,
                    ayahCount = 7,
                    positionMs = 4_000L,
                    durationMs = 4_000L,
                    playing = true,
                ),
            )
            assertEquals(1f, controller.state.value.bar?.fraction ?: -1f, 0.01f)

            // The first item of a surah reports no duration yet, which is when `barFraction`
            // answers with the fraction it was last given.
            harness.player.emit(
                PlaybackState(
                    reciterId = "ar.alafasy",
                    surah = 2,
                    ayah = 1,
                    ayahCount = 286,
                    playing = true,
                ),
            )

            assertEquals(0f, controller.state.value.bar?.fraction ?: -1f, 0.001f)
        }

    @Test
    fun `cancelling the download cancels the key and forgets the waiting play`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(2, 255)
            controller.confirmDownload(allowMobileOnce = false)

            controller.cancelDownload()
            harness.library.put("ar.alafasy", setOf(2))

            assertEquals(listOf(DownloadKey("ar.alafasy", 2)), harness.downloader.cancelled)
            assertTrue(harness.player.loads.isEmpty())
        }

    @Test
    fun `picking a reciter that has this surah swaps the voice at the current ayah`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(112))
            harness.library.put("ar.husary", setOf(112))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(112, 1)
            harness.player.emit(
                PlaybackState(reciterId = "ar.alafasy", surah = 112, ayah = 3, ayahCount = 4, playing = true),
            )

            controller.pickReciter("ar.husary")

            assertEquals(Triple("ar.husary", 112, 3), harness.player.loads.last())
            assertEquals("ar.husary", controller.state.value.reciter?.id)
        }

    @Test
    fun `picking a reciter without this surah offers the download and leaves the old voice playing`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(112))
            val controller = controller(harness, backgroundScope)
            controller.openPicker()
            controller.requestPlay(112, 1)
            val loadsBefore = harness.player.loads.size

            controller.pickReciter("ar.husary")

            assertEquals(loadsBefore, harness.player.loads.size)
            val sheet = assertNotNull(controller.state.value.sheet)
            assertEquals(112, sheet.surah)
            assertEquals("ar.husary", sheet.reciter.id)
            assertEquals("ar.alafasy", sheet.playingMeanwhile?.id)
            assertFalse(controller.state.value.pickerOpen)
            assertEquals("ar.husary", controller.state.value.reciter?.id)
            assertEquals("ar.alafasy", controller.state.value.bar?.reciter?.id)
            assertTrue(controller.state.value.bar?.playing == true)
        }

    @Test
    fun `confirming the switch changes the voice at the ayah being heard when it lands`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(112))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(112, 1)
            controller.pickReciter("ar.husary")

            controller.confirmDownload(allowMobileOnce = false)
            assertEquals(listOf(DownloadKey("ar.husary", 112) to false), harness.downloader.enqueued)
            // The old voice has moved on by the time the new one's copy lands.
            harness.player.emit(
                PlaybackState(reciterId = "ar.alafasy", surah = 112, ayah = 3, ayahCount = 4, playing = true),
            )
            harness.library.put("ar.husary", setOf(112))

            assertEquals(Triple("ar.husary", 112, 3), harness.player.loads.last())
            assertNull(controller.state.value.sheet)
            assertEquals("ar.husary", controller.state.value.bar?.reciter?.id)
            assertEquals(0, harness.player.pauses)
        }

    @Test
    fun `a switch that lands on a paused recitation stays paused`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(112))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(112, 1)
            controller.pickReciter("ar.husary")
            controller.confirmDownload(allowMobileOnce = false)
            harness.player.emit(
                PlaybackState(reciterId = "ar.alafasy", surah = 112, ayah = 3, ayahCount = 4, playing = false),
            )

            harness.library.put("ar.husary", setOf(112))

            assertEquals(Triple("ar.husary", 112, 3), harness.player.loads.last())
            assertEquals(1, harness.player.pauses)
            assertFalse(harness.player.state.value.playing)
        }

    @Test
    fun `the bar shows how far the incoming voice's copy has got`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(112))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(112, 1)
            assertNull(controller.state.value.bar?.incoming)
            controller.pickReciter("ar.husary")
            controller.confirmDownload(allowMobileOnce = false)

            harness.downloader.emit(mapOf(DownloadKey("ar.husary", 112) to DownloadState.Downloading(50L, 100L)))

            val incoming = assertNotNull(controller.state.value.bar?.incoming)
            assertEquals(0.5f, incoming.fraction, 0.001f)
            assertEquals(112, incoming.surah)
            assertEquals("ar.husary", incoming.reciter.id)
            // Playing still beats the download on the header: a tap there is still pause.
            assertEquals(HeaderState.Playing, controller.state.value.header(112))
        }

    @Test
    fun `re-picking the voice a switch is waiting on keeps the switch`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(112))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(112, 1)
            controller.pickReciter("ar.husary")
            controller.confirmDownload(allowMobileOnce = false)
            controller.dismissSheet()
            harness.downloader.emit(mapOf(DownloadKey("ar.husary", 112) to DownloadState.Downloading(1L, 10L)))

            // The row is already selected; tapping it again is an easy thing to do.
            controller.openPicker()
            controller.pickReciter("ar.husary")
            assertNotNull(controller.state.value.sheet)
            harness.player.emit(
                PlaybackState(reciterId = "ar.alafasy", surah = 112, ayah = 4, ayahCount = 4, playing = true),
            )
            harness.library.put("ar.husary", setOf(112))

            assertEquals(Triple("ar.husary", 112, 4), harness.player.loads.last())
        }

    @Test
    fun `picking a voice whose copy is already arriving arms the switch without a confirm`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(112))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(112, 1)
            // A whole-Quran batch for Al-Husary is already fetching this surah.
            harness.downloader.emit(mapOf(DownloadKey("ar.husary", 112) to DownloadState.Downloading(1L, 10L)))

            controller.pickReciter("ar.husary")
            harness.library.put("ar.husary", setOf(112))

            assertEquals("ar.husary", harness.player.loads.last().first)
        }

    @Test
    fun `a switch whose recitation has since ended starts nothing`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(112))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(112, 1)
            controller.pickReciter("ar.husary")
            controller.confirmDownload(allowMobileOnce = false)
            // The surah read itself out: the player tore itself down, not through the controller.
            harness.player.emit(PlaybackState.EMPTY)

            harness.library.put("ar.husary", setOf(112))

            assertEquals(1, harness.player.loads.size)
            assertNull(controller.state.value.bar)
            assertNull(controller.state.value.sheet)
        }

    @Test
    fun `a plain download play still starts with nothing playing`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(112, 2)
            controller.confirmDownload(allowMobileOnce = false)

            harness.library.put("ar.alafasy", setOf(112))

            assertEquals(Triple("ar.alafasy", 112, 2), harness.player.loads.last())
        }

    @Test
    fun `switching previews keeps the recitation paused until the second clip ends`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(112))
            val controller = controller(harness, backgroundScope, previews = setOf("ar.alafasy", "ar.husary"))
            controller.requestPlay(112, 1)
            controller.previewReciter("ar.alafasy")
            assertEquals(1, harness.player.pauses)

            controller.previewReciter("ar.husary")
            assertEquals("ar.husary", controller.state.value.previewing)
            assertEquals(1, harness.player.plays)
            assertFalse(harness.player.state.value.playing)

            harness.clips.finish()
            assertEquals(2, harness.player.plays)
            assertNull(controller.state.value.previewing)
        }

    @Test
    fun `picking another voice supersedes a switch still waiting`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(112))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(112, 1)
            controller.pickReciter("ar.husary")
            controller.confirmDownload(allowMobileOnce = false)

            controller.pickReciter("ar.alafasy")
            harness.library.put("ar.husary", setOf(112))

            assertEquals(1, harness.player.loads.size)
            assertEquals("ar.alafasy", controller.state.value.bar?.reciter?.id)
        }

    @Test
    fun `picking the voice already loaded while paused leaves it paused`() =
        runTest(UnconfinedTestDispatcher()) {
            // Spec §16.4: a pick never starts or resumes a recitation by itself.
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(112))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(112, 1)
            harness.player.pause()

            controller.pickReciter("ar.alafasy")

            assertEquals(1, harness.player.plays)
            assertEquals(1, harness.player.loads.size)
            assertFalse(harness.player.state.value.playing)
        }

    @Test
    fun `picking another voice while paused changes the voice and stays paused`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(112))
            harness.library.put("ar.husary", setOf(112))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(112, 3)
            harness.player.pause()

            controller.pickReciter("ar.husary")

            assertEquals(Triple("ar.husary", 112, 3), harness.player.loads.last())
            assertEquals("ar.husary", controller.state.value.bar?.reciter?.id)
            assertFalse(harness.player.state.value.playing)
        }

    @Test
    fun `picking another voice while playing goes on playing in it`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(112))
            harness.library.put("ar.husary", setOf(112))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(112, 3)

            controller.pickReciter("ar.husary")

            assertEquals(Triple("ar.husary", 112, 3), harness.player.loads.last())
            assertTrue(harness.player.state.value.playing)
            assertEquals(0, harness.player.pauses)
        }

    @Test
    fun `picking the voice already playing while playing leaves it alone`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(112))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(112, 1)

            controller.pickReciter("ar.alafasy")

            assertEquals(1, harness.player.plays)
            assertEquals(1, harness.player.loads.size)
            assertNull(controller.state.value.sheet)
        }

    // ── Surah skips (spec §15.1) ────────────────────────────────────────────────────────

    @Test
    fun `next and previous move to the neighbouring surah from its first ayah`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(1, 2, 112))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(1, 3)

            controller.nextSurah()
            assertEquals(Triple("ar.alafasy", 2, 1), harness.player.loads.last())

            controller.previousSurah()
            assertEquals(Triple("ar.alafasy", 1, 1), harness.player.loads.last())
        }

    @Test
    fun `the ends of the Quran have no neighbour`() = runTest(UnconfinedTestDispatcher()) {
        val harness = Harness()
        harness.library.put("ar.alafasy", setOf(1))
        val controller = controller(harness, backgroundScope)
        controller.requestPlay(1, 1)

        controller.previousSurah()

        assertEquals(1, harness.player.loads.size)
        assertNull(controller.state.value.sheet)
    }

    @Test
    fun `a next surah not on the phone is offered like any other`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(1))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(1, 1)

            controller.nextSurah()

            assertEquals(1, harness.player.loads.size)
            assertEquals(2, controller.state.value.sheet?.surah)
        }

    @Test
    fun `the lock screen's previous and next are surah moves too`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(1, 2))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(1, 5)

            harness.player.press(SurahSkip.NEXT)
            assertEquals(Triple("ar.alafasy", 2, 1), harness.player.loads.last())

            harness.player.press(SurahSkip.PREVIOUS)
            assertEquals(Triple("ar.alafasy", 1, 1), harness.player.loads.last())
        }

    @Test
    fun `a skip with nothing playing does nothing`() = runTest(UnconfinedTestDispatcher()) {
        val harness = Harness()
        harness.library.put("ar.alafasy", setOf(1, 2))
        val controller = controller(harness, backgroundScope)

        harness.player.press(SurahSkip.NEXT)

        assertTrue(harness.player.loads.isEmpty())
    }

    // ── Downloading without asking (spec §15.3) ─────────────────────────────────────────

    @Test
    fun `the sheet offers auto-download ticked until the reader has answered once`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(2, 1)
            assertTrue(controller.state.value.sheet?.autoDownloadDefault == true)

            controller.confirmDownload(allowMobileOnce = false, autoDownload = false)
            controller.dismissSheet()
            controller.requestPlay(112, 1)

            assertTrue(controller.state.value.sheet?.autoDownloadDefault == false)
            assertFalse(controller.state.value.autoDownload)
        }

    @Test
    fun `confirming with the switch on fetches the next surah without a sheet`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(2, 1)
            controller.confirmDownload(allowMobileOnce = false, autoDownload = true)
            assertTrue(controller.state.value.autoDownload)
            controller.dismissSheet()

            controller.requestPlay(112, 3)

            assertNull(controller.state.value.sheet)
            assertEquals(DownloadKey("ar.alafasy", 112) to false, harness.downloader.enqueued.last())
            harness.library.put("ar.alafasy", setOf(112))
            assertEquals(Triple("ar.alafasy", 112, 3), harness.player.loads.last())
        }

    @Test
    fun `a refused automatic download opens the sheet on its reason once`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.settings.stored.value = RecitationSettings(autoDownload = true, autoDownloadAsked = true)
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(112, 1)
            assertNull(controller.state.value.sheet)

            harness.downloader.emit(mapOf(DownloadKey("ar.alafasy", 112) to DownloadState.Failed(DownloadFailure.NEEDS_WIFI)))
            assertEquals(SheetPhase.Failed(DownloadFailure.NEEDS_WIFI), controller.state.value.sheet?.phase)

            controller.dismissSheet()
            harness.downloader.emit(mapOf(DownloadKey("ar.alafasy", 112) to DownloadState.Failed(DownloadFailure.NEEDS_WIFI)))
            assertNull(controller.state.value.sheet)
        }

    private fun noRoom(attempt: Long) = DownloadState.Failed(DownloadFailure.NOT_ENOUGH_SPACE, attempt)

    /**
     * A surah refused for room, asked for again with nothing freed, is refused again the same
     * way. Each refusal the downloader reports is numbered afresh (DownloadState.Failed.attempt),
     * so the second one is a change, and the sheet opens on it again rather than the play ending
     * silently.
     */
    @Test
    fun `a surah refused for room and asked for again opens the sheet again`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.settings.stored.value = RecitationSettings(autoDownload = true, autoDownloadAsked = true)
            val controller = controller(harness, backgroundScope)
            val key = DownloadKey("ar.alafasy", 112)
            controller.requestPlay(112, 1)
            harness.downloader.emit(mapOf(key to noRoom(1)))
            assertEquals(SheetPhase.Failed(DownloadFailure.NOT_ENOUGH_SPACE), controller.state.value.sheet?.phase)
            controller.dismissSheet()

            controller.requestPlay(112, 1)
            harness.downloader.emit(mapOf(key to noRoom(2)))

            assertEquals(SheetPhase.Failed(DownloadFailure.NOT_ENOUGH_SPACE), controller.state.value.sheet?.phase)
        }

    /**
     * The reader saw the refusal and closed the sheet: a later request that refuses the same
     * surah again (a whole Quran asked for from Settings) does not bring the sheet back over
     * whatever they are doing, whether or not the downloader passes through no state on the way.
     */
    @Test
    fun `a refusal sheet the reader closed does not come back when the surah is refused again`() =
        runTest(UnconfinedTestDispatcher()) {
            for (momentWithNoState in listOf(false, true)) {
                val harness = Harness()
                harness.settings.stored.value = RecitationSettings(autoDownload = true, autoDownloadAsked = true)
                val controller = controller(harness, backgroundScope)
                val key = DownloadKey("ar.alafasy", 112)
                controller.requestPlay(112, 1)
                harness.downloader.emit(mapOf(key to noRoom(1)))
                controller.dismissSheet()

                controller.downloadWholeQuran()
                if (momentWithNoState) harness.downloader.emit(emptyMap())
                harness.downloader.emit(mapOf(key to noRoom(2)))

                assertNull(controller.state.value.sheet, "moment with no state: $momentWithNoState")
            }
        }

    /**
     * A whole Quran that fitted only in part ends on the room sentence, and asking for it again
     * keeps the sentence: a moment with no state on the way (a Retry clears its surah first) is not
     * the batch being over.
     */
    @Test
    fun `a whole Quran asked for again after it fitted only in part keeps its room sentence`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            val controller = controller(harness, backgroundScope)
            val one = DownloadKey("ar.alafasy", 1)
            val two = DownloadKey("ar.alafasy", 2)
            val last = DownloadKey("ar.alafasy", 112)
            controller.downloadWholeQuran()
            harness.downloader.emit(mapOf(one to DownloadState.Queued, two to DownloadState.Queued, last to noRoom(1)))
            harness.library.put("ar.alafasy", setOf(1, 2))
            harness.downloader.emit(mapOf(last to noRoom(1)))
            val sentence = WholeQuran.Failed(DownloadFailure.NOT_ENOUGH_SPACE, bytes = 112_778L)
            assertEquals(sentence, controller.state.value.wholeQuran)

            controller.downloadWholeQuran()
            harness.downloader.emit(emptyMap())
            harness.downloader.emit(mapOf(last to noRoom(2)))

            assertEquals(sentence, controller.state.value.wholeQuran)
        }

    /** A voice whose copy of the surah was refused for room is asked for again when it is picked. */
    @Test
    fun `picking a voice whose copy was refused asks for it again`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.settings.stored.value = RecitationSettings(autoDownload = true, autoDownloadAsked = true)
            harness.library.put("ar.alafasy", setOf(112))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(112, 1)
            val husary = DownloadKey("ar.husary", 112)
            harness.downloader.emit(mapOf(husary to noRoom(1)))

            controller.pickReciter("ar.husary")

            assertEquals(husary to false, harness.downloader.enqueued.last())
            harness.downloader.emit(mapOf(husary to noRoom(2)))
            assertEquals(SheetPhase.Failed(DownloadFailure.NOT_ENOUGH_SPACE), controller.state.value.sheet?.phase)
        }

    /**
     * A refusal for room answered a request made while the phone was full, and stays on record
     * after room has been freed: on Android in WorkManager's finished work, through a restart
     * (numbered from its work id, so negative here). The surah's sheet opened on "There is not
     * enough room on this phone." with only its Retry (WP54, surah-sheet-stale-room-refusal). Now
     * the sheet asks the downloader whether the surah would fit, and opens on its Download button
     * when it would. Asking is all it does: nothing is fetched until the reader taps.
     */
    @Test
    fun `a sheet opened over a room refusal that now fits opens on its Download button`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            val key = DownloadKey("ar.alafasy", 112)
            harness.downloader.emit(mapOf(key to noRoom(-42)))
            harness.downloader.fitsNow = true
            val controller = controller(harness, backgroundScope)

            controller.requestPlay(112, 1)

            assertEquals(SheetPhase.Ready(needsWifiNote = true), controller.state.value.sheet?.phase)
            assertTrue(harness.downloader.enqueued.isEmpty())
            assertEquals(listOf(key), harness.downloader.askedToFit)
        }

    /** Guard: while room is still short, the sheet keeps the room sentence and its Retry. */
    @Test
    fun `a sheet opened over a room refusal that still does not fit keeps its sentence`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.downloader.emit(mapOf(DownloadKey("ar.alafasy", 112) to noRoom(-42)))
            val controller = controller(harness, backgroundScope)

            controller.requestPlay(112, 1)

            assertEquals(SheetPhase.Failed(DownloadFailure.NOT_ENOUGH_SPACE), controller.state.value.sheet?.phase)
            assertTrue(harness.downloader.enqueued.isEmpty())
        }

    /** Guard: a refusal for anything but room keeps its own sentence, and room is not asked about. */
    @Test
    fun `a sheet opened over a refusal for another reason asks nothing about room`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.downloader.emit(mapOf(DownloadKey("ar.alafasy", 112) to DownloadState.Failed(DownloadFailure.SERVER, -42)))
            harness.downloader.fitsNow = true
            val controller = controller(harness, backgroundScope)

            controller.requestPlay(112, 1)

            assertEquals(SheetPhase.Failed(DownloadFailure.SERVER), controller.state.value.sheet?.phase)
            assertTrue(harness.downloader.askedToFit.isEmpty())
        }

    /** Guard: the Download button drawn over the old refusal asks for the surah once, and it plays when it lands. */
    @Test
    fun `the Download button over a room refusal that now fits fetches the surah and plays it`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            val key = DownloadKey("ar.alafasy", 112)
            harness.downloader.emit(mapOf(key to noRoom(-42)))
            harness.downloader.fitsNow = true
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(112, 3)

            controller.confirmDownload(allowMobileOnce = false)
            harness.downloader.emit(mapOf(key to DownloadState.Queued))
            assertEquals(SheetPhase.Downloading(0L, 112_778L, queued = true), controller.state.value.sheet?.phase)
            harness.library.put("ar.alafasy", setOf(112))

            assertEquals(listOf(key to false), harness.downloader.enqueued)
            assertEquals(listOf(Triple("ar.alafasy", 112, 3)), harness.player.loads)
            assertNull(controller.state.value.sheet)
        }

    /**
     * Guard: the Download button is for the refusal it was found over. A new refusal for room,
     * answering the reader's tap, is asked about in turn, and with room short again the sentence
     * is back.
     */
    @Test
    fun `a new room refusal after the Download button shows the room sentence again`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            val key = DownloadKey("ar.alafasy", 112)
            harness.downloader.emit(mapOf(key to noRoom(-42)))
            harness.downloader.fitsNow = true
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(112, 1)
            assertEquals(SheetPhase.Ready(needsWifiNote = true), controller.state.value.sheet?.phase)

            harness.downloader.fitsNow = false
            controller.confirmDownload(allowMobileOnce = false)
            harness.downloader.emit(mapOf(key to noRoom(-43)))

            assertEquals(SheetPhase.Failed(DownloadFailure.NOT_ENOUGH_SPACE), controller.state.value.sheet?.phase)
            assertEquals(listOf(key, key), harness.downloader.askedToFit)
        }

    @Test
    fun `picking a voice without the surah fetches it quietly when asking is off`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.settings.stored.value = RecitationSettings(autoDownload = true, autoDownloadAsked = true)
            harness.library.put("ar.alafasy", setOf(112))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(112, 1)

            controller.pickReciter("ar.husary")

            assertNull(controller.state.value.sheet)
            assertEquals(DownloadKey("ar.husary", 112) to false, harness.downloader.enqueued.last())
            harness.player.emit(PlaybackState(reciterId = "ar.alafasy", surah = 112, ayah = 2, ayahCount = 4, playing = true))
            harness.library.put("ar.husary", setOf(112))
            assertEquals(Triple("ar.husary", 112, 2), harness.player.loads.last())
        }

    @Test
    fun `the bar's ring shows the next surah arriving`() = runTest(UnconfinedTestDispatcher()) {
        val harness = Harness()
        harness.settings.stored.value = RecitationSettings(autoDownload = true, autoDownloadAsked = true)
        harness.library.put("ar.alafasy", setOf(1))
        val controller = controller(harness, backgroundScope)
        controller.requestPlay(1, 1)

        controller.nextSurah()
        harness.downloader.emit(mapOf(DownloadKey("ar.alafasy", 2) to DownloadState.Downloading(25L, 100L)))

        val incoming = assertNotNull(controller.state.value.bar?.incoming)
        assertEquals(0.25f, incoming.fraction, 0.001f)
        assertEquals(2, incoming.surah)
        assertEquals("ar.alafasy", incoming.reciter.id)
        assertEquals(1, controller.state.value.bar?.surah)
    }

    @Test
    fun `the settings switch is written straight through`() = runTest(UnconfinedTestDispatcher()) {
        val harness = Harness()
        val controller = controller(harness, backgroundScope)

        controller.setAutoDownload(true)

        assertTrue(harness.settings.stored.value.autoDownload)
        assertTrue(controller.state.value.autoDownload)
    }

    // ── Previews over a recitation (spec §14.5) ─────────────────────────────────────────

    @Test
    fun `a preview pauses the recitation and the end of the clip gives it back`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(112))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(112, 1)

            controller.previewReciter("ar.alafasy")
            assertEquals(1, harness.player.pauses)
            assertEquals("ar.alafasy", controller.state.value.previewing)

            harness.clips.finish()
            assertEquals(2, harness.player.plays)
            assertNull(controller.state.value.previewing)
        }

    @Test
    fun `closing the picker mid-preview gives the recitation back`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(112))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(112, 1)
            controller.openPicker()
            controller.previewReciter("ar.alafasy")

            controller.closePicker()

            assertTrue(harness.clips.stopped > 0)
            assertEquals(2, harness.player.plays)
            assertTrue(harness.player.state.value.playing)
        }

    @Test
    fun `a preview over a paused recitation resumes nothing`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(112))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(112, 1)
            harness.player.pause()

            controller.previewReciter("ar.alafasy")
            harness.clips.finish()

            assertEquals(1, harness.player.pauses)
            assertEquals(1, harness.player.plays)
        }

    @Test
    fun `pressing play on the bar during a preview ends it and is the only resume`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(112))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(112, 1)
            controller.previewReciter("ar.alafasy")

            controller.toggle()
            harness.clips.finish()

            assertEquals(1, harness.player.toggles)
            assertNull(controller.state.value.previewing)
            assertTrue(harness.clips.stopped > 0)
            assertEquals(1, harness.player.plays)
        }

    @Test
    fun `picking a voice that has the surah mid-preview starts it with no second resume`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(112))
            harness.library.put("ar.husary", setOf(112))
            val controller = controller(harness, backgroundScope, previews = setOf("ar.alafasy", "ar.husary"))
            controller.requestPlay(112, 1)
            controller.previewReciter("ar.husary")
            assertEquals(1, harness.player.pauses)

            controller.pickReciter("ar.husary")

            assertEquals(Triple("ar.husary", 112, 1), harness.player.loads.last())
            assertEquals(2, harness.player.plays)
            assertNull(controller.state.value.previewing)
        }

    @Test
    fun `picking a voice without the surah mid-preview gives the old voice back`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(112))
            val controller = controller(harness, backgroundScope, previews = setOf("ar.alafasy", "ar.husary"))
            controller.requestPlay(112, 1)
            controller.previewReciter("ar.husary")

            controller.pickReciter("ar.husary")

            assertNotNull(controller.state.value.sheet)
            assertEquals(1, harness.player.loads.size)
            assertEquals(2, harness.player.plays)
            assertTrue(harness.player.state.value.playing)
        }

    @Test
    fun `an unknown stored reciter falls back to the catalogue's first voice`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.settings.stored.value = RecitationSettings(reciterId = "ar.withdrawn")
            val controller = controller(harness, backgroundScope)

            assertEquals("ar.alafasy", controller.state.value.reciter?.id)
        }

    // ── The catalogue changing while the app runs (spec 3a §4) ──────────────────────────

    private val minshawi = alafasy.copy(
        id = "ar.minshawi",
        nameEn = "Mohamed Siddiq Al-Minshawi",
        release = "audio-ar.minshawi-v1",
    )

    @Test
    fun `a reciter added by a refresh reaches the picker without a restart`() =
        runTest(UnconfinedTestDispatcher()) {
            var current: RecitationManifest? = catalogue
            val controller = controller(
                Harness(),
                backgroundScope,
                manifests = { current },
                onRefresh = {
                    current = catalogue.copy(generated = "2026-12-18T00:00:00Z", reciters = catalogue.reciters + minshawi)
                },
            )
            assertEquals(listOf("ar.alafasy", "ar.husary"), controller.state.value.reciters.map { it.id })

            controller.openPicker()

            assertEquals(listOf("ar.alafasy", "ar.husary", "ar.minshawi"), controller.state.value.reciters.map { it.id })
        }

    @Test
    fun `a reciter withdrawn by a refresh leaves the picker`() = runTest(UnconfinedTestDispatcher()) {
        val harness = Harness()
        harness.settings.stored.value = RecitationSettings(reciterId = "ar.husary")
        var current: RecitationManifest? = catalogue
        val controller = controller(
            harness,
            backgroundScope,
            manifests = { current },
            onRefresh = { current = catalogue.copy(reciters = listOf(alafasy)) },
        )
        assertEquals("ar.husary", controller.state.value.reciter?.id)

        controller.onSettingsOpened()

        assertEquals(listOf("ar.alafasy"), controller.state.value.reciters.map { it.id })
        // The chosen voice gone, the catalogue's first stands in, as it would after a restart.
        assertEquals("ar.alafasy", controller.state.value.reciter?.id)
    }

    @Test
    fun `a reciter withdrawn while it is playing keeps its bar`() = runTest(UnconfinedTestDispatcher()) {
        val harness = Harness()
        harness.settings.stored.value = RecitationSettings(reciterId = "ar.husary")
        harness.library.put("ar.husary", setOf(112))
        var current: RecitationManifest? = catalogue
        val controller = controller(
            harness,
            backgroundScope,
            manifests = { current },
            onRefresh = { current = catalogue.copy(reciters = listOf(alafasy)) },
        )
        controller.requestPlay(112, 1)

        controller.openPicker()
        harness.player.emit(harness.player.state.value.copy(ayah = 2))

        // The sound goes on in the withdrawn voice until the surah ends or is dismissed, and the
        // bar that names it and stops it goes on with it.
        val bar = assertNotNull(controller.state.value.bar)
        assertEquals("ar.husary", bar.reciter.id)
        assertEquals(2, bar.ayah)
        assertEquals(0, harness.player.stops)
    }

    @Test
    fun `a refresh that leaves the catalogue unreadable keeps the one in force`() =
        runTest(UnconfinedTestDispatcher()) {
            var current: RecitationManifest? = catalogue
            var throwing = false
            val controller = controller(
                Harness(),
                backgroundScope,
                manifests = { if (throwing) error("unreadable") else current },
                onRefresh = { current = null },
            )

            controller.openPicker()
            assertEquals(listOf("ar.alafasy", "ar.husary"), controller.state.value.reciters.map { it.id })

            throwing = true
            controller.closePicker()
            controller.openPicker()
            assertEquals(listOf("ar.alafasy", "ar.husary"), controller.state.value.reciters.map { it.id })
            assertEquals("ar.alafasy", controller.state.value.reciter?.id)
        }

    @Test
    fun `only the picker and Settings read the catalogue again`() = runTest(UnconfinedTestDispatcher()) {
        val harness = Harness()
        harness.library.put("ar.alafasy", setOf(1))
        var reads = 0
        val controller = controller(harness, backgroundScope, manifests = { reads++; catalogue })
        assertEquals(1, reads)

        // A tap to play is no reason to look at the catalogue again, let alone fetch it.
        controller.onHeaderTap(1, 1)
        controller.requestPlay(1, 2)
        controller.downloadWholeQuran()
        assertEquals(1, reads)

        controller.openPicker()
        controller.onSettingsOpened()
        assertEquals(3, reads)
    }

    @Test
    fun `the header button pauses what is already playing on that surah`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(112))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(112, 1)

            controller.onHeaderTap(112, 1)

            assertEquals(1, harness.player.toggles)
            assertEquals(1, harness.player.loads.size)
        }

    @Test
    fun `the header button on another surah starts that one instead`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(1, 112))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(112, 1)

            controller.onHeaderTap(1, 4)

            assertEquals(0, harness.player.toggles)
            assertEquals(Triple("ar.alafasy", 1, 4), harness.player.loads.last())
        }

    @Test
    fun `dismissing the bar stops the player`() = runTest(UnconfinedTestDispatcher()) {
        val harness = Harness()
        harness.library.put("ar.alafasy", setOf(112))
        val controller = controller(harness, backgroundScope)
        controller.requestPlay(112, 1)

        controller.dismissBar()

        assertEquals(1, harness.player.stops)
        assertNull(controller.state.value.bar)
    }

    @Test
    fun `the picker only offers a preview for a reciter this build carries a clip for`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            val controller = controller(harness, backgroundScope)

            controller.openPicker()

            assertEquals(setOf("ar.alafasy"), controller.state.value.previewable)
            assertTrue(controller.state.value.pickerOpen)
        }

    @Test
    fun `a second tap on the same preview stops it`() = runTest(UnconfinedTestDispatcher()) {
        val harness = Harness()
        val controller = controller(harness, backgroundScope)

        controller.previewReciter("ar.alafasy")
        assertEquals(1, harness.clips.played)
        assertEquals("ar.alafasy", controller.state.value.previewing)

        controller.previewReciter("ar.alafasy")
        assertEquals(1, harness.clips.played)
        assertTrue(harness.clips.stopped > 0)
        assertNull(controller.state.value.previewing)
    }

    @Test
    fun `a reciter with no bundled clip plays nothing`() = runTest(UnconfinedTestDispatcher()) {
        val harness = Harness()
        val controller = controller(harness, backgroundScope)

        controller.previewReciter("ar.husary")

        assertEquals(0, harness.clips.played)
        assertNull(controller.state.value.previewing)
    }

    @Test
    fun `the lock screen is given the surah and the reciter and not the ayah`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(1))
            val controller = controller(harness, backgroundScope)

            controller.requestPlay(1, 3)

            assertEquals(
                NowPlayingText("Al-Fatihah", "Mishary Rashid Alafasy"),
                harness.player.lastText,
            )
        }

    @Test
    fun `an Arabic interface names the surah and the reciter in Arabic`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(1))
            val controller = controller(harness, backgroundScope)
            controller.setArabicUi(true)

            controller.requestPlay(1, 3)

            assertEquals(
                NowPlayingText("الفاتحة", "مشاري راشد العفاسي"),
                harness.player.lastText,
            )
        }

    // ── The whole Quran and the Downloads screen (spec §5.6, §12.8) ─────────────────────

    @Test
    fun `the whole Quran is asked for by reciter and priced at what is missing`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(1))
            val controller = controller(harness, backgroundScope)

            assertEquals(
                WholeQuran.Offer(bytes = 58_538_153L + 112_778L, missing = 2),
                controller.state.value.wholeQuran,
            )

            controller.downloadWholeQuran(allowMobileOnce = true)

            assertEquals(listOf("ar.alafasy" to true), harness.downloader.batches)
        }

    @Test
    fun `a batch this app started reports itself even when one surah is left in it`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(1, 2))
            val controller = controller(harness, backgroundScope)
            controller.downloadWholeQuran()
            harness.downloader.emit(mapOf(DownloadKey("ar.alafasy", 112) to DownloadState.Queued))

            assertEquals(WholeQuran.Running(done = 2, total = 3), controller.state.value.wholeQuran)
        }

    @Test
    fun `a batch that has finished stops claiming to be running`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            val controller = controller(harness, backgroundScope)
            controller.downloadWholeQuran()
            harness.downloader.emit(mapOf(DownloadKey("ar.alafasy", 1) to DownloadState.Queued))
            assertTrue(controller.state.value.wholeQuran is WholeQuran.Running)

            harness.library.put("ar.alafasy", setOf(1, 2, 112))
            harness.downloader.emit(emptyMap())

            assertNull(controller.state.value.wholeQuran)
        }

    @Test
    fun `cancelling the batch cancels the reciter and leaves what landed alone`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(1))
            val controller = controller(harness, backgroundScope)
            controller.downloadWholeQuran()

            controller.cancelWholeQuran()

            assertEquals(listOf("ar.alafasy"), harness.downloader.batchesCancelled)
            assertEquals(setOf(1), controller.state.value.downloaded)
        }

    @Test
    fun `deleting the surah that is playing stops the player first`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(1, 2))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(1, 1)

            controller.deleteSurah("ar.alafasy", 1)

            assertEquals(1, harness.player.stops)
            assertEquals(listOf("ar.alafasy" to 1), harness.library.deleted)
        }

    @Test
    fun `deleting a surah nobody is listening to leaves the playback alone`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(1, 2))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(1, 1)

            controller.deleteSurah("ar.alafasy", 2)

            assertEquals(0, harness.player.stops)
            assertEquals(listOf("ar.alafasy" to 2), harness.library.deleted)
        }

    @Test
    fun `deleting a whole reciter cancels its batch and stops its voice`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(1, 2))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(2, 1)

            controller.deleteReciter("ar.alafasy")

            assertEquals(listOf("ar.alafasy"), harness.downloader.batchesCancelled)
            assertEquals(1, harness.player.stops)
            assertEquals(listOf("ar.alafasy"), harness.library.wiped)
        }

    @Test
    fun `storage reports each reciter off the disk and skips the empty ones`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(1))
            harness.library.bytes["ar.alafasy"] = 381_780L
            val controller = controller(harness, backgroundScope)

            val storage = controller.storage()

            assertEquals(381_780L, storage.total)
            assertEquals(mapOf("ar.alafasy" to 381_780L), storage.byReciter)
            assertEquals(0L, storage.of("ar.husary"))
        }

    @Test
    fun `the mobile data switch is written straight through`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            val controller = controller(harness, backgroundScope)

            controller.setDownloadOnMobileData(true)

            assertTrue(harness.settings.stored.value.downloadOnMobileData)
            assertTrue(controller.state.value.downloadOnMobileData)
        }

    // ── Engagement (privacy spec §2.2, §2.4) ─────────────────────────────────────────────

    @Test
    fun `opening the picker marks engagement and asks for a catalogue refresh`() =
        runTest(UnconfinedTestDispatcher()) {
            val engagement = Engagement()
            val controller = controller(Harness(), backgroundScope, engagement = engagement)

            controller.openPicker()

            // Marked first, so the refresher's own gate sees the flag when it asks.
            assertEquals(listOf("mark", "refresh"), engagement.events)
        }

    @Test
    fun `the header button marks engagement without a refresh`() = runTest(UnconfinedTestDispatcher()) {
        val engagement = Engagement()
        val harness = Harness()
        harness.library.put("ar.alafasy", setOf(1))
        val controller = controller(harness, backgroundScope, engagement = engagement)

        controller.onHeaderTap(1, 1)

        assertEquals(listOf("mark"), engagement.events, "a tap to play is not a reason to fetch the catalogue")
    }

    @Test
    fun `play on an ayah row marks engagement`() = runTest(UnconfinedTestDispatcher()) {
        val engagement = Engagement()
        val controller = controller(Harness(), backgroundScope, engagement = engagement)

        controller.requestPlay(112, 1)

        assertEquals(listOf("mark"), engagement.events)
    }

    @Test
    fun `the recitation settings screen marks engagement and refreshes`() = runTest(UnconfinedTestDispatcher()) {
        val engagement = Engagement()
        val controller = controller(Harness(), backgroundScope, engagement = engagement)

        controller.onSettingsOpened()

        assertEquals(listOf("mark", "refresh"), engagement.events)
    }

    @Test
    fun `download the whole Quran marks engagement`() = runTest(UnconfinedTestDispatcher()) {
        val engagement = Engagement()
        val controller = controller(Harness(), backgroundScope, engagement = engagement)

        controller.downloadWholeQuran()

        assertEquals(listOf("mark"), engagement.events)
    }

    // ── Playing on into the next surah (spec §16.1) ─────────────────────────────────────

    @Test
    fun `a surah that plays out is followed by the next one after a breath`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(1, 2))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(1, 3)

            harness.player.playOut()
            // The breath first: nothing loaded yet, and the player left holding the ended surah.
            assertEquals(1, harness.player.loads.size)
            assertEquals(0, harness.player.stops)

            advanceTimeBy(SURAH_BREATH_MS + 1)

            assertEquals(Triple("ar.alafasy", 2, 1), harness.player.loads.last())
            assertEquals(2, harness.player.plays)
            assertEquals(0, harness.player.stops)
        }

    @Test
    fun `the last surah of the Quran ends the recitation`() = runTest(UnconfinedTestDispatcher()) {
        val harness = Harness()
        harness.library.put("ar.alafasy", setOf(114))
        val controller = controller(harness, backgroundScope)
        controller.requestPlay(114, 1)

        harness.player.playOut()
        advanceTimeBy(SURAH_BREATH_MS + 1)

        assertEquals(1, harness.player.loads.size)
        assertEquals(1, harness.player.stops)
        assertNull(controller.state.value.bar)
    }

    @Test
    fun `a next surah not on the phone is fetched without asking and played when it lands`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.settings.stored.value = RecitationSettings(autoDownload = true, autoDownloadAsked = true)
            harness.library.put("ar.alafasy", setOf(1))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(1, 1)

            harness.player.playOut()
            advanceTimeBy(SURAH_BREATH_MS + 1)

            assertEquals(listOf(DownloadKey("ar.alafasy", 2) to false), harness.downloader.enqueued)
            assertEquals(0, harness.player.stops)
            assertNull(controller.state.value.sheet)

            harness.library.put("ar.alafasy", setOf(1, 2))

            assertEquals(Triple("ar.alafasy", 2, 1), harness.player.loads.last())
        }

    @Test
    fun `an onward fetch keeps the ended surah until the next one lands`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.settings.stored.value = RecitationSettings(autoDownload = true, autoDownloadAsked = true)
            harness.library.put("ar.alafasy", setOf(1))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(1, 1)

            harness.player.playOut()
            // Long past the platforms' own few seconds: the hold was asked to stand.
            advanceTimeBy(ONWARD_HOLD_MS / 2)

            assertEquals(listOf(DownloadKey("ar.alafasy", 2) to false), harness.downloader.enqueued)
            assertEquals(1, harness.player.keeps)
            assertEquals(0, harness.player.stops)
            assertEquals(1, controller.state.value.bar?.surah)

            harness.library.put("ar.alafasy", setOf(1, 2))

            // Into the session the ended surah held, never let go on the way.
            assertEquals(Triple("ar.alafasy", 2, 1), harness.player.loads.last())
            assertTrue(harness.player.state.value.playing)
            assertEquals(0, harness.player.stops)
            // The hold is over with it: its lapse stops nothing that came after.
            advanceTimeBy(ONWARD_HOLD_MS)
            assertEquals(0, harness.player.stops)
        }

    @Test
    fun `an onward fetch that fails lets the ended surah go`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.settings.stored.value = RecitationSettings(autoDownload = true, autoDownloadAsked = true)
            harness.library.put("ar.alafasy", setOf(1))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(1, 1)
            harness.player.playOut()
            advanceTimeBy(SURAH_BREATH_MS + 1)
            assertEquals(0, harness.player.stops)

            harness.downloader.emit(
                mapOf(DownloadKey("ar.alafasy", 2) to DownloadState.Failed(DownloadFailure.NO_NETWORK)),
            )

            assertEquals(1, harness.player.stops)
            assertNull(controller.state.value.bar)
            // The refusal itself reaches the reader as it always has: the sheet, on its sentence.
            assertEquals(SheetPhase.Failed(DownloadFailure.NO_NETWORK), controller.state.value.sheet?.phase)
        }

    @Test
    fun `an onward fetch that outlasts the hold lets the ended surah go`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.settings.stored.value = RecitationSettings(autoDownload = true, autoDownloadAsked = true)
            harness.library.put("ar.alafasy", setOf(1))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(1, 1)
            harness.player.playOut()

            advanceTimeBy(ONWARD_HOLD_MS - 1)
            assertEquals(0, harness.player.stops)
            assertEquals(1, controller.state.value.bar?.surah)

            advanceTimeBy(2)

            assertEquals(1, harness.player.stops)
            assertNull(controller.state.value.bar)
            // Only the hold has lapsed: the wait goes on, as it did when the ended surah went at
            // once, and the surah plays when it lands.
            harness.library.put("ar.alafasy", setOf(1, 2))
            assertEquals(Triple("ar.alafasy", 2, 1), harness.player.loads.last())
        }

    @Test
    fun `a recitation that moves during an onward fetch is left alone`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.settings.stored.value = RecitationSettings(autoDownload = true, autoDownloadAsked = true)
            harness.library.put("ar.alafasy", setOf(1))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(1, 7)
            harness.player.playOut()
            advanceTimeBy(SURAH_BREATH_MS + 1)
            // The lock screen's Play while the next surah is fetched: the last ayah again.
            harness.player.emit(harness.player.state.value.copy(playing = true))

            harness.library.put("ar.alafasy", setOf(1, 2))

            assertEquals(1, harness.player.loads.size)
            assertEquals(0, harness.player.stops)

            // Its end brings the next surah, on the phone by now.
            harness.player.playOut()
            advanceTimeBy(SURAH_BREATH_MS + 1)
            assertEquals(Triple("ar.alafasy", 2, 1), harness.player.loads.last())
        }

    /**
     * The same move, paused since: the bar's Play and then its Pause, or the headphones pulled out
     * in the middle of that last ayah. It is the reader's recitation now, paused where they left
     * it: the next surah, landing, does not start over it (on the loudspeaker, after an unplug).
     */
    @Test
    fun `a recitation played again and paused during an onward fetch stays paused when the next surah lands`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.settings.stored.value = RecitationSettings(autoDownload = true, autoDownloadAsked = true)
            harness.library.put("ar.alafasy", setOf(1))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(1, 7)
            harness.player.playOut()
            advanceTimeBy(SURAH_BREATH_MS + 1)
            harness.player.play()
            harness.player.pause()

            harness.library.put("ar.alafasy", setOf(1, 2))

            assertEquals(1, harness.player.loads.size)
            assertFalse(harness.player.state.value.playing)
            assertEquals(1, controller.state.value.bar?.surah)
            assertEquals(0, harness.player.stops)
            // Play again, and its end brings the next surah, on the phone by now.
            harness.player.play()
            harness.player.playOut()
            advanceTimeBy(SURAH_BREATH_MS + 1)
            assertEquals(Triple("ar.alafasy", 2, 1), harness.player.loads.last())
            assertTrue(harness.player.state.value.playing)
        }

    /** Nor does the hold's lapse stop it, or the next surah landing after that start over it. */
    @Test
    fun `a recitation played again and paused during an onward fetch outlasts the hold's lapse`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.settings.stored.value = RecitationSettings(autoDownload = true, autoDownloadAsked = true)
            harness.library.put("ar.alafasy", setOf(1))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(1, 7)
            harness.player.playOut()
            advanceTimeBy(SURAH_BREATH_MS + 1)
            harness.player.play()
            harness.player.pause()

            advanceTimeBy(ONWARD_HOLD_MS + 1)

            assertEquals(0, harness.player.stops)
            assertEquals(1, controller.state.value.bar?.surah)
            harness.library.put("ar.alafasy", setOf(1, 2))
            assertEquals(1, harness.player.loads.size)
            assertFalse(harness.player.state.value.playing)
        }

    /** Nor does a refusal of the fetch, which still reaches the reader as it always has. */
    @Test
    fun `a recitation played again and paused during an onward fetch outlasts its refusal`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.settings.stored.value = RecitationSettings(autoDownload = true, autoDownloadAsked = true)
            harness.library.put("ar.alafasy", setOf(1))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(1, 7)
            harness.player.playOut()
            advanceTimeBy(SURAH_BREATH_MS + 1)
            harness.player.play()
            harness.player.pause()

            harness.downloader.emit(
                mapOf(DownloadKey("ar.alafasy", 2) to DownloadState.Failed(DownloadFailure.NO_NETWORK)),
            )

            assertEquals(0, harness.player.stops)
            assertEquals(1, controller.state.value.bar?.surah)
            assertEquals(SheetPhase.Failed(DownloadFailure.NO_NETWORK), controller.state.value.sheet?.phase)
        }

    /**
     * Played again in the moment between its end and the fetch, while the setting was read: the
     * same move, and the same pause after it, stay the reader's.
     */
    @Test
    fun `a recitation played again before its onward fetch began stays paused when the next surah lands`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.settings.stored.value = RecitationSettings(autoDownload = true, autoDownloadAsked = true)
            harness.library.put("ar.alafasy", setOf(1))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(1, 7)
            val read = CompletableDeferred<Unit>()
            harness.settings.readGate = read
            harness.player.playOut()
            advanceTimeBy(SURAH_BREATH_MS + 1)
            harness.player.play()
            read.complete(Unit)
            assertEquals(listOf(DownloadKey("ar.alafasy", 2) to false), harness.downloader.enqueued)
            harness.player.pause()

            harness.library.put("ar.alafasy", setOf(1, 2))

            assertEquals(1, harness.player.loads.size)
            assertFalse(harness.player.state.value.playing)
            assertEquals(0, harness.player.stops)
        }

    /**
     * Guard: a surah played again that the player itself has let go since — the iPhone keeps an
     * ended surah only its own few seconds, and a Play there does not take it up again — leaves
     * nothing to wait for, and the next surah plays when it lands, as it did when the ended surah
     * went at once.
     */
    @Test
    fun `an ended surah played again and then let go by the player leaves the next surah to play`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.settings.stored.value = RecitationSettings(autoDownload = true, autoDownloadAsked = true)
            harness.library.put("ar.alafasy", setOf(1))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(1, 7)
            harness.player.playOut()
            advanceTimeBy(SURAH_BREATH_MS + 1)
            harness.player.emit(harness.player.state.value.copy(playing = true))
            harness.player.emit(PlaybackState.EMPTY)

            harness.library.put("ar.alafasy", setOf(1, 2))

            assertEquals(Triple("ar.alafasy", 2, 1), harness.player.loads.last())
            assertTrue(harness.player.state.value.playing)
            assertEquals(2, controller.state.value.bar?.surah)
        }

    /** The headphones pulled out, a headset's pause, a call: as in the breath, nothing sounds. */
    @Test
    fun `a pause during an onward fetch leaves the next surah paused when it lands`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.settings.stored.value = RecitationSettings(autoDownload = true, autoDownloadAsked = true)
            harness.library.put("ar.alafasy", setOf(1))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(1, 1)
            harness.player.playOut()
            advanceTimeBy(SURAH_BREATH_MS + 1)
            harness.player.pause()

            harness.library.put("ar.alafasy", setOf(1, 2))

            assertEquals(Triple("ar.alafasy", 2, 1), harness.player.loads.last())
            assertEquals(1, harness.player.plays)
            assertFalse(harness.player.state.value.playing)
            val bar = assertNotNull(controller.state.value.bar)
            assertEquals(2, bar.surah)
            assertFalse(bar.playing)
            assertEquals(0, harness.player.stops)
        }

    /**
     * Taqwa swiped out of Recents while the ended surah is held for the onward fetch (WP60): nothing
     * is playing, so Android lets the session go. The reader is done, as a swipe in the breath
     * already says, and the next surah plays nothing when it lands. Its download is left to finish.
     */
    @Test
    fun `an ended surah whose session Android ends during an onward fetch leaves the next surah unplayed`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.settings.stored.value = RecitationSettings(autoDownload = true, autoDownloadAsked = true)
            harness.library.put("ar.alafasy", setOf(1))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(1, 7)
            harness.player.playOut()
            advanceTimeBy(SURAH_BREATH_MS + 1)
            assertEquals(1, harness.player.keeps)

            harness.player.endSession()
            harness.library.put("ar.alafasy", setOf(1, 2))
            advanceTimeBy(ONWARD_HOLD_MS + 1)

            assertEquals(1, harness.player.loads.size)
            assertEquals(1, harness.player.plays)
            assertFalse(harness.player.state.value.playing)
            assertNull(controller.state.value.bar)
            // Nothing to stop, and the download is not cancelled: the surah stays on the phone.
            assertEquals(0, harness.player.stops)
            assertTrue(harness.downloader.cancelled.isEmpty())
        }

    /** The same swipe after a pause in the hold (the headphones pulled out at the end): the pause is not lost. */
    @Test
    fun `a paused ended surah whose session Android ends during an onward fetch stays unplayed`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.settings.stored.value = RecitationSettings(autoDownload = true, autoDownloadAsked = true)
            harness.library.put("ar.alafasy", setOf(1))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(1, 7)
            harness.player.playOut()
            advanceTimeBy(SURAH_BREATH_MS + 1)
            harness.player.pause()
            assertTrue(harness.player.state.value.pausedAtEnd)

            harness.player.endSession()
            harness.library.put("ar.alafasy", setOf(1, 2))
            advanceTimeBy(ONWARD_HOLD_MS + 1)

            assertEquals(1, harness.player.loads.size)
            assertEquals(1, harness.player.plays)
            assertFalse(harness.player.state.value.playing)
            assertNull(controller.state.value.bar)
        }

    /** Guard: a session that ends with no onward fetch waiting changes nothing the controller does. */
    @Test
    fun `a session that ends with no onward fetch waiting changes nothing`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.settings.stored.value = RecitationSettings(autoDownload = true, autoDownloadAsked = true)
            harness.library.put("ar.alafasy", setOf(1, 2))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(1, 7)
            assertTrue(harness.player.state.value.playing)

            harness.player.endSession()
            advanceTimeBy(ONWARD_HOLD_MS + 1)

            assertEquals(1, harness.player.loads.size)
            assertEquals(1, harness.player.plays)
            assertEquals(0, harness.player.stops)
            assertTrue(harness.downloader.enqueued.isEmpty())
            assertNull(controller.state.value.bar)
        }

    /**
     * Guard: only the onward wait ends with the session. A surah the reader asked for on its sheet
     * keeps the sheet's promise and plays when it lands, as before WP60 (an open question for
     * Mohamed in WP60's report).
     */
    @Test
    fun `a session that ends while the reader's own download waits still plays it when it lands`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(1))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(1, 7)
            controller.requestPlay(2, 1)
            controller.confirmDownload(allowMobileOnce = false)
            harness.player.pause()

            harness.player.endSession()
            harness.library.put("ar.alafasy", setOf(1, 2))

            assertEquals(Triple("ar.alafasy", 2, 1), harness.player.loads.last())
            assertTrue(harness.player.state.value.playing)
            assertEquals(2, controller.state.value.bar?.surah)
        }

    /** The lock screen's next asks for the very surah the fetch is bringing: the same wait. */
    @Test
    fun `the next surah asked for during its onward fetch keeps the hold`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.settings.stored.value = RecitationSettings(autoDownload = true, autoDownloadAsked = true)
            harness.library.put("ar.alafasy", setOf(1))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(1, 1)
            harness.player.playOut()
            advanceTimeBy(SURAH_BREATH_MS + 1)

            harness.player.press(SurahSkip.NEXT)

            assertEquals(0, harness.player.stops)
            assertEquals(1, controller.state.value.bar?.surah)
            harness.library.put("ar.alafasy", setOf(1, 2))
            assertEquals(Triple("ar.alafasy", 2, 1), harness.player.loads.last())
            assertEquals(0, harness.player.stops)
        }

    /**
     * The iPhone's Play in the onward hold (WP60): it takes back the pause and sounds nothing, so the
     * hold is not taken for a move and the next surah plays when it lands. The iPhone player has no
     * seam of its own, so this pins what its fix relies on.
     */
    @Test
    fun `a play in the onward hold that sounds nothing lets the next surah play when it lands`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.settings.stored.value = RecitationSettings(autoDownload = true, autoDownloadAsked = true)
            harness.library.put("ar.alafasy", setOf(1))
            harness.player.playInHoldSoundsNothing = true
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(1, 7)
            harness.player.playOut()
            advanceTimeBy(SURAH_BREATH_MS + 1)
            assertEquals(1, harness.player.keeps)
            harness.player.pause()
            assertTrue(harness.player.state.value.pausedAtEnd)

            harness.player.play()
            assertFalse(harness.player.state.value.pausedAtEnd)
            assertFalse(harness.player.state.value.playing)
            harness.library.put("ar.alafasy", setOf(1, 2))

            assertEquals(Triple("ar.alafasy", 2, 1), harness.player.loads.last())
            assertTrue(harness.player.state.value.playing)
            assertEquals(2, controller.state.value.bar?.surah)
        }

    /** The same Play in the breath (WP38's card ios-play-in-end-hold): the next surah starts after it. */
    @Test
    fun `a play in the breath that sounds nothing lets the next surah start after it`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(1, 2))
            harness.player.playInHoldSoundsNothing = true
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(1, 7)
            harness.player.playOut()

            harness.player.play()
            assertFalse(harness.player.state.value.playing)
            advanceTimeBy(SURAH_BREATH_MS + 1)

            assertEquals(Triple("ar.alafasy", 2, 1), harness.player.loads.last())
            assertTrue(harness.player.state.value.playing)
            assertEquals(2, controller.state.value.bar?.surah)
        }

    /**
     * That Next is the reader's own ask, not the move on nobody asked for: after a pause on the way
     * (the headphones pulled out at the end), the surah it asked for plays when it lands.
     */
    @Test
    fun `the next surah asked for after a pause during its onward fetch plays when it lands`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.settings.stored.value = RecitationSettings(autoDownload = true, autoDownloadAsked = true)
            harness.library.put("ar.alafasy", setOf(1))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(1, 1)
            harness.player.playOut()
            advanceTimeBy(SURAH_BREATH_MS + 1)
            harness.player.pause()

            harness.player.press(SurahSkip.NEXT)
            assertEquals(0, harness.player.stops)
            harness.library.put("ar.alafasy", setOf(1, 2))

            assertEquals(Triple("ar.alafasy", 2, 1), harness.player.loads.last())
            assertTrue(harness.player.state.value.playing)
            assertEquals(2, controller.state.value.bar?.surah)
            assertEquals(0, harness.player.stops)
        }

    /** The same Next while the ended surah plays again: the reader asked, and it does not wait for that end. */
    @Test
    fun `the next surah asked for while the ended surah plays again plays when it lands`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.settings.stored.value = RecitationSettings(autoDownload = true, autoDownloadAsked = true)
            harness.library.put("ar.alafasy", setOf(1))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(1, 7)
            harness.player.playOut()
            advanceTimeBy(SURAH_BREATH_MS + 1)
            // The lock screen's Play: the last ayah again. Then its Next.
            harness.player.emit(harness.player.state.value.copy(playing = true))

            harness.player.press(SurahSkip.NEXT)
            harness.library.put("ar.alafasy", setOf(1, 2))

            assertEquals(2, harness.player.loads.size)
            assertEquals(Triple("ar.alafasy", 2, 1), harness.player.loads.last())
            assertTrue(harness.player.state.value.playing)
            assertEquals(0, harness.player.stops)
        }

    @Test
    fun `another surah asked for during an onward fetch lets the ended surah go`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.settings.stored.value = RecitationSettings(autoDownload = true, autoDownloadAsked = true)
            harness.library.put("ar.alafasy", setOf(1))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(1, 1)
            harness.player.playOut()
            advanceTimeBy(SURAH_BREATH_MS + 1)

            controller.requestPlay(50, 1)

            assertEquals(1, harness.player.stops)
            assertNull(controller.state.value.bar)
            // The newest ask is the one waiting, as it always was.
            harness.library.put("ar.alafasy", setOf(1, 2))
            assertEquals(1, harness.player.loads.size)
            harness.library.put("ar.alafasy", setOf(1, 2, 50))
            assertEquals(Triple("ar.alafasy", 50, 1), harness.player.loads.last())
        }

    @Test
    fun `with downloads on request the recitation simply ends and nothing is offered`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(1))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(1, 1)

            harness.player.playOut()
            advanceTimeBy(SURAH_BREATH_MS + 1)

            assertTrue(harness.downloader.enqueued.isEmpty())
            assertEquals(1, harness.player.stops)
            assertNull(controller.state.value.sheet)
        }

    @Test
    fun `a recitation that moves during the breath is left alone`() = runTest(UnconfinedTestDispatcher()) {
        val harness = Harness()
        harness.library.put("ar.alafasy", setOf(1, 2))
        val controller = controller(harness, backgroundScope)
        controller.requestPlay(1, 7)

        harness.player.playOut()
        // The lock screen's "previous ayah" during the breath: the surah is playing again.
        harness.player.emit(harness.player.state.value.copy(ayah = 6, playing = true))
        advanceTimeBy(SURAH_BREATH_MS + 1)

        assertEquals(1, harness.player.loads.size)
        assertEquals(0, harness.player.stops)
    }

    @Test
    fun `a tap during the breath wins over the advance`() = runTest(UnconfinedTestDispatcher()) {
        val harness = Harness()
        harness.library.put("ar.alafasy", setOf(1, 2, 112))
        val controller = controller(harness, backgroundScope)
        controller.requestPlay(1, 1)

        harness.player.playOut()
        controller.requestPlay(112, 1)
        advanceTimeBy(SURAH_BREATH_MS + 1)

        assertEquals(Triple("ar.alafasy", 112, 1), harness.player.loads.last())
        assertEquals(2, harness.player.loads.size)
    }

    @Test
    fun `dismissing the bar during the breath stops for good`() = runTest(UnconfinedTestDispatcher()) {
        val harness = Harness()
        harness.library.put("ar.alafasy", setOf(1, 2))
        val controller = controller(harness, backgroundScope)
        controller.requestPlay(1, 1)

        harness.player.playOut()
        controller.dismissBar()
        advanceTimeBy(SURAH_BREATH_MS + 1)

        assertEquals(1, harness.player.loads.size)
        assertEquals(1, harness.player.stops)
    }

    /**
     * The headphones pulled out, a call, or pause pressed on a headset in the breath after a surah
     * (H5-1). The ended surah has already stopped, so the pause shows nowhere but in the player's
     * word for it: the next surah is put in and left paused, and Play starts it.
     */
    @Test
    fun `a pause in the breath between surahs leaves the next one paused`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(1, 2))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(1, 1)

            harness.player.playOut()
            harness.player.pause()
            advanceTimeBy(SURAH_BREATH_MS + 1)

            assertEquals(Triple("ar.alafasy", 2, 1), harness.player.loads.last())
            assertEquals(1, harness.player.plays)
            assertFalse(harness.player.state.value.playing)
            val bar = assertNotNull(controller.state.value.bar)
            assertEquals(2, bar.surah)
            assertFalse(bar.playing)
            assertEquals(0, harness.player.stops)
        }

    /** The same pause made while the next surah is still loading: on the iPhone, Al-Baqarah's split. */
    @Test
    fun `a pause while the next surah is still loading leaves it paused`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(1, 2))
            val split = CompletableDeferred<Unit>()
            harness.player.splitGates[2] = split
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(1, 1)

            harness.player.playOut()
            advanceTimeBy(SURAH_BREATH_MS + 1)
            harness.player.pause()
            split.complete(Unit)

            assertEquals(Triple("ar.alafasy", 2, 1), harness.player.loads.last())
            assertEquals(1, harness.player.plays)
            assertFalse(harness.player.state.value.playing)
            assertEquals(2, controller.state.value.bar?.surah)
        }

    /** A tap after such a pause is a new play: it plays, wherever it lands. */
    @Test
    fun `a tap after a pause in the breath still plays`() = runTest(UnconfinedTestDispatcher()) {
        val harness = Harness()
        harness.library.put("ar.alafasy", setOf(1, 2, 112))
        val controller = controller(harness, backgroundScope)
        controller.requestPlay(1, 1)

        harness.player.playOut()
        harness.player.pause()
        controller.requestPlay(112, 1)
        advanceTimeBy(SURAH_BREATH_MS + 1)

        assertEquals(Triple("ar.alafasy", 112, 1), harness.player.loads.last())
        assertEquals(2, harness.player.loads.size)
        assertTrue(harness.player.state.value.playing)
        assertFalse(harness.player.state.value.pausedAtEnd)
    }

    /**
     * A surah that is not on the phone tapped just as the one playing ended (R1-3): the tap
     * cancels the move on while the next surah is still loading, on the iPhone in Al-Baqarah's
     * split, and that load has taken the hold's lapse away. The ended surah goes from the bar and
     * the lock screen with it.
     */
    @Test
    fun `a move on cancelled while it loads takes the ended surah away`() = runTest(UnconfinedTestDispatcher()) {
        val harness = Harness()
        harness.library.put("ar.alafasy", setOf(1, 2))
        val split = CompletableDeferred<Unit>()
        harness.player.splitGates[2] = split
        val controller = controller(harness, backgroundScope)
        controller.requestPlay(1, 1)

        harness.player.playOut()
        advanceTimeBy(SURAH_BREATH_MS + 1)
        controller.requestPlay(112, 1)
        split.complete(Unit)
        assertEquals(112, controller.state.value.sheet?.surah)
        controller.dismissSheet()

        assertEquals(1, harness.player.loads.size)
        assertEquals(1, harness.player.stops)
        assertNull(controller.state.value.bar)
    }

    /**
     * The same cancel by a tap on a surah that is on the phone, its load begun before the cancel
     * lands: that load is the reader's, and nothing stops it.
     */
    @Test
    fun `a move on cancelled by a tap leaves the tapped surah to play`() = runTest(UnconfinedTestDispatcher()) {
        val harness = Harness()
        harness.library.put("ar.alafasy", setOf(1, 2, 112))
        val onward = CompletableDeferred<Unit>()
        val tapped = CompletableDeferred<Unit>()
        harness.player.splitGates[2] = onward
        harness.player.splitGates[112] = tapped
        val controller = controller(harness, backgroundScope)
        controller.requestPlay(1, 1)

        harness.player.playOut()
        advanceTimeBy(SURAH_BREATH_MS + 1)
        controller.requestPlay(112, 1)
        onward.complete(Unit)
        tapped.complete(Unit)

        assertEquals(0, harness.player.stops)
        assertEquals(Triple("ar.alafasy", 112, 1), harness.player.loads.last())
        assertEquals(2, harness.player.loads.size)
        assertTrue(harness.player.state.value.playing)
        assertEquals(112, controller.state.value.bar?.surah)
    }

    /** An ended surah played again while the next one loaded is the reader's too: the cancel leaves it. */
    @Test
    fun `a move on cancelled after the ended surah was played again leaves it`() = runTest(UnconfinedTestDispatcher()) {
        val harness = Harness()
        harness.library.put("ar.alafasy", setOf(1, 2))
        val split = CompletableDeferred<Unit>()
        harness.player.splitGates[2] = split
        val controller = controller(harness, backgroundScope)
        controller.requestPlay(1, 1)

        harness.player.playOut()
        advanceTimeBy(SURAH_BREATH_MS + 1)
        harness.player.play()
        controller.requestPlay(112, 1)
        split.complete(Unit)

        assertEquals(0, harness.player.stops)
        assertEquals(1, controller.state.value.bar?.surah)
        assertTrue(harness.player.state.value.playing)
    }

    // ── Read-aloud (read-aloud spec §4, §5.4, §6) ───────────────────────────────────────

    private class FakeReadAloud(
        val translation: MutableStateFlow<String> = MutableStateFlow("en.sahih"),
        val statuses: MutableMap<String, VoiceStatus> = mutableMapOf(
            "en" to VoiceStatus.Ready(SpeechVoice("com.google.android.tts", "en-us-x-sfg-local")),
        ),
        /** Closed by a test that wants a question in flight: the phone still binding its engines. */
        val gate: CompletableDeferred<Unit>? = null,
    ) : ReadAloudPort {
        val asked = mutableListOf<String>()
        val installs = mutableListOf<String>()
        override fun translationId(languageTag: String): Flow<String> = translation
        override suspend fun status(language: String): VoiceStatus {
            asked += language
            gate?.await()
            return statuses[language] ?: VoiceStatus.Unsupported
        }
        override fun installVoice(engine: String) {
            installs += engine
        }
    }

    private val readingQuran = FakeQuranSource(
        translationsList = listOf(
            TranslationInfo("en.sahih", "en", "Saheeh International", "Saheeh International", "licence", "url", TextKind.TRANSLATION),
            TranslationInfo("ar.muyassar", "ar", "التفسير الميسر", "مجمع الملك فهد", "licence", "url", TextKind.TAFSIR),
            TranslationInfo("ur.junagarhi", "ur", "ترجمہ محمد جوناگڑھی", "محمد جوناگڑھی", "licence", "url", TextKind.TRANSLATION),
        ),
        translationTextsById = mapOf(
            "en.sahih" to mapOf(
                1 to mapOf(
                    1 to "In the name of Allah, the Entirely Merciful, the Especially Merciful.",
                    2 to "[All] praise is [due] to Allah, Lord of the worlds -",
                ),
            ),
        ),
    )

    @Test
    fun `read aloud off loads no speech`() = runTest(UnconfinedTestDispatcher()) {
        val harness = Harness()
        harness.library.put("ar.alafasy", setOf(1))
        val c = controller(harness, backgroundScope, readAloud = FakeReadAloud(), quran = readingQuran)
        c.setLanguageTag("en")
        c.requestPlay(1, 1)
        assertEquals(listOf<SpokenTranslation?>(null), harness.player.speeches)
    }

    @Test
    fun `read aloud on with a ready voice loads the surah's prepared translation`() = runTest(UnconfinedTestDispatcher()) {
        val harness = Harness()
        harness.library.put("ar.alafasy", setOf(1))
        harness.settings.stored.value = harness.settings.stored.value.copy(readAloud = true)
        val c = controller(harness, backgroundScope, readAloud = FakeReadAloud(), quran = readingQuran)
        c.setLanguageTag("en")
        c.requestPlay(1, 1)
        val speech = assertNotNull(harness.player.speeches.single())
        assertEquals("en.sahih", speech.translationId)
        assertEquals(TextKind.TRANSLATION, speech.kind)
        assertEquals("All praise is due to Allah, Lord of the worlds", speech.texts[2])
        assertEquals(SpeechVoice("com.google.android.tts", "en-us-x-sfg-local"), speech.voice)
        // start() re-checks after the load finishes (so a change during it is not lost, see the
        // "still loading" test below); the key guard must make that a no-op right after a load.
        assertTrue(harness.player.speechUpdates.isEmpty())
    }

    @Test
    fun `the switch shows only where the phone can read the language`() = runTest(UnconfinedTestDispatcher()) {
        val readAloud = FakeReadAloud()
        val c = controller(Harness(), backgroundScope, readAloud = readAloud, quran = readingQuran)
        assertNull(c.state.value.readAloud)
        c.setLanguageTag("en")
        c.refreshVoices()
        val shown = assertNotNull(c.state.value.readAloud)
        assertFalse(shown.enabled)
        assertEquals("Saheeh International", shown.translationName)
        assertEquals("en", shown.language)
        readAloud.translation.value = "ur.junagarhi"
        c.refreshVoices()
        assertNull(c.state.value.readAloud)
    }

    @Test
    fun `translation off hides the switch`() = runTest(UnconfinedTestDispatcher()) {
        val readAloud = FakeReadAloud()
        val c = controller(Harness(), backgroundScope, readAloud = readAloud, quran = readingQuran)
        c.setLanguageTag("en")
        c.refreshVoices()
        assertNotNull(c.state.value.readAloud)
        readAloud.translation.value = world.taqwa.app.quran.ReadingSettings.NO_TRANSLATION
        assertNull(c.state.value.readAloud)
    }

    @Test
    fun `a missing voice shows the switch with its installer and loads nothing`() = runTest(UnconfinedTestDispatcher()) {
        val harness = Harness()
        harness.library.put("ar.alafasy", setOf(1))
        harness.settings.stored.value = harness.settings.stored.value.copy(readAloud = true)
        val readAloud = FakeReadAloud(statuses = mutableMapOf("en" to VoiceStatus.Missing("com.google.android.tts")))
        val c = controller(harness, backgroundScope, readAloud = readAloud, quran = readingQuran)
        c.setLanguageTag("en")
        c.refreshVoices()
        assertEquals("com.google.android.tts", c.state.value.readAloud?.missingEngine)
        c.getVoice()
        assertEquals(listOf("com.google.android.tts"), readAloud.installs)
        c.requestPlay(1, 1)
        assertEquals(listOf<SpokenTranslation?>(null), harness.player.speeches)
    }

    @Test
    fun `turning read aloud on while a surah plays rebuilds it with speech and off again without`() = runTest(UnconfinedTestDispatcher()) {
        val harness = Harness()
        harness.library.put("ar.alafasy", setOf(1))
        val c = controller(harness, backgroundScope, readAloud = FakeReadAloud(), quran = readingQuran)
        c.setLanguageTag("en")
        c.requestPlay(1, 1)
        c.setReadAloud(true)
        assertEquals("en.sahih", harness.player.speechUpdates.single()?.translationId)
        c.setReadAloud(false)
        assertEquals(2, harness.player.speechUpdates.size)
        assertNull(harness.player.speechUpdates.last())
    }

    @Test
    fun `the bar says the translation is being read while the voice speaks`() = runTest(UnconfinedTestDispatcher()) {
        val harness = Harness()
        harness.library.put("ar.alafasy", setOf(1))
        harness.settings.stored.value = harness.settings.stored.value.copy(readAloud = true)
        val c = controller(harness, backgroundScope, readAloud = FakeReadAloud(), quran = readingQuran)
        c.setLanguageTag("en")
        c.requestPlay(1, 1)
        assertNull(c.state.value.bar?.readingAloud)
        harness.player.emit(harness.player.state.value.copy(speaking = true))
        assertEquals(TextKind.TRANSLATION, c.state.value.bar?.readingAloud)
    }

    @Test
    fun `a switch turned on while the surah is still loading is not lost`() = runTest(UnconfinedTestDispatcher()) {
        val harness = Harness()
        harness.library.put("ar.alafasy", setOf(1))
        val gate = CompletableDeferred<Unit>()
        harness.player.loadGate = gate
        val c = controller(harness, backgroundScope, readAloud = FakeReadAloud(), quran = readingQuran)
        c.setLanguageTag("en")
        c.requestPlay(1, 1)
        // The switch changes while `load` is still in flight (the gate is closed): the read-aloud
        // collector finds `loading` true and does nothing, rather than building a speech for a
        // load that has not landed yet.
        c.setReadAloud(true)
        assertTrue(harness.player.speechUpdates.isEmpty())
        // `start()` catches this up itself once the load has actually finished.
        gate.complete(Unit)
        val speech = assertNotNull(harness.player.speechUpdates.single())
        assertEquals("en.sahih", speech.translationId)
    }

    @Test
    fun `onForeground re-asks only a voice that was missing`() = runTest(UnconfinedTestDispatcher()) {
        val readAloud = FakeReadAloud(statuses = mutableMapOf("en" to VoiceStatus.Missing("com.google.android.tts")))
        val c = controller(Harness(), backgroundScope, readAloud = readAloud, quran = readingQuran)
        c.setLanguageTag("en")
        // Nothing asked yet: a return to the app binds no engine.
        c.onForeground()
        assertTrue(readAloud.asked.isEmpty())
        c.refreshVoices()
        // Missing: back from the installer, perhaps, so asked again — and again while it stays so.
        c.onForeground()
        assertEquals(2, readAloud.asked.size)
        readAloud.statuses["en"] = VoiceStatus.Ready(SpeechVoice("com.google.android.tts", "en-us-x-sfg-local"))
        c.onForeground()
        assertEquals(3, readAloud.asked.size)
        assertNull(assertNotNull(c.state.value.readAloud).missingEngine)
        // Ready now: a return to the app asks nothing more.
        c.onForeground()
        assertEquals(3, readAloud.asked.size)
    }

    @Test
    fun `onForeground does not re-ask a ready voice`() = runTest(UnconfinedTestDispatcher()) {
        val readAloud = FakeReadAloud()
        val c = controller(Harness(), backgroundScope, readAloud = readAloud, quran = readingQuran)
        c.setLanguageTag("en")
        c.refreshVoices()
        c.onForeground()
        assertEquals(listOf("en"), readAloud.asked)
    }

    @Test
    fun `opening Settings asks the phone so its card shows after a cold start`() = runTest(UnconfinedTestDispatcher()) {
        val readAloud = FakeReadAloud()
        val c = controller(Harness(), backgroundScope, readAloud = readAloud, quran = readingQuran)
        c.setLanguageTag("en")
        assertNull(c.state.value.readAloud)
        c.onSettingsOpened()
        assertNotNull(c.state.value.readAloud)
        assertEquals(listOf("en"), readAloud.asked)
    }

    @Test
    fun `the reader asks only about a language the phone has not answered for`() = runTest(UnconfinedTestDispatcher()) {
        val readAloud = FakeReadAloud()
        val c = controller(Harness(), backgroundScope, readAloud = readAloud, quran = readingQuran)
        c.setLanguageTag("en")
        c.onReaderOpened()
        assertEquals(listOf("en"), readAloud.asked)
        assertNotNull(c.state.value.readAloud)
        c.onReaderOpened()
        assertEquals(listOf("en"), readAloud.asked)
        // The sheet opening always asks again.
        c.refreshVoices()
        assertEquals(listOf("en", "en"), readAloud.asked)
    }

    @Test
    fun `asks for one language at once reach the phone once`() = runTest(UnconfinedTestDispatcher()) {
        val gate = CompletableDeferred<Unit>()
        val readAloud = FakeReadAloud(gate = gate)
        val c = controller(Harness(), backgroundScope, readAloud = readAloud, quran = readingQuran)
        c.setLanguageTag("en")
        c.refreshVoices()
        c.refreshVoices()
        // No answer cached yet, so the reader would ask too: it joins the question in flight.
        c.onReaderOpened()
        assertEquals(listOf("en"), readAloud.asked)
        assertNull(c.state.value.readAloud)
        gate.complete(Unit)
        assertNotNull(c.state.value.readAloud)
        assertEquals(listOf("en"), readAloud.asked)
        // Answered: the next ask is a new question.
        c.refreshVoices()
        assertEquals(listOf("en", "en"), readAloud.asked)
    }

    @Test
    fun `a load waits for the question already in flight instead of asking again`() = runTest(UnconfinedTestDispatcher()) {
        val harness = Harness()
        harness.library.put("ar.alafasy", setOf(1))
        harness.settings.stored.value = harness.settings.stored.value.copy(readAloud = true)
        val gate = CompletableDeferred<Unit>()
        val readAloud = FakeReadAloud(gate = gate)
        val c = controller(harness, backgroundScope, readAloud = readAloud, quran = readingQuran)
        c.setLanguageTag("en")
        c.refreshVoices()
        c.requestPlay(1, 1)
        assertTrue(harness.player.loads.isEmpty())
        gate.complete(Unit)
        assertEquals("en.sahih", assertNotNull(harness.player.speeches.single()).translationId)
        assertEquals(listOf("en"), readAloud.asked)
    }

    // ── An adhkar page's passage (adhkar spec §3.5) ─────────────────────────────────────

    private val kursiText = NowPlayingText("Morning adhkar", "Ayat al-Kursi · Al-Baqarah 255")

    private fun RecitationController.playKursi() =
        requestPlayAyahs(2, listOf(255), kursiText.title, kursiText.subtitle)

    @Test
    fun `an adhkar passage plays only its ayahs under the page's own lock screen text`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(2))
            val controller = controller(harness, backgroundScope)
            assertFalse(controller.adhkarPlaying.value)

            controller.playKursi()

            assertEquals(listOf(Triple("ar.alafasy", 2, 255)), harness.player.loads)
            assertEquals(listOf<List<Int>?>(listOf(255)), harness.player.passages)
            assertEquals(kursiText, harness.player.lastText)
            assertEquals(listOf<SpokenTranslation?>(null), harness.player.speeches)
            assertEquals(1, harness.player.plays)
            assertTrue(controller.adhkarPlaying.value)
        }

    @Test
    fun `an adhkar passage that plays out stops instead of going on to the next surah`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(2, 3))
            val controller = controller(harness, backgroundScope)
            controller.playKursi()

            harness.player.playOut()
            advanceTimeBy(SURAH_BREATH_MS + 1)

            assertEquals(1, harness.player.loads.size)
            assertEquals(1, harness.player.stops)
            assertFalse(controller.adhkarPlaying.value)
            assertNull(controller.state.value.bar)
        }

    @Test
    fun `a plain play after an adhkar passage goes on to the next surah again`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(1, 2, 3))
            val controller = controller(harness, backgroundScope)
            controller.playKursi()
            harness.player.playOut()

            controller.requestPlay(1, 1)
            assertEquals(null, harness.player.passages.last())
            harness.player.playOut()
            advanceTimeBy(SURAH_BREATH_MS + 1)

            assertEquals(Triple("ar.alafasy", 2, 1), harness.player.loads.last())
            assertEquals(null, harness.player.passages.last())
            assertEquals(1, harness.player.stops)
        }

    @Test
    fun `a plain play over an adhkar passage still playing goes on to the next surah`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(1, 2))
            val controller = controller(harness, backgroundScope)
            controller.playKursi()

            controller.requestPlay(1, 7)
            assertFalse(controller.adhkarPlaying.value)
            harness.player.playOut()
            advanceTimeBy(SURAH_BREATH_MS + 1)

            assertEquals(Triple("ar.alafasy", 2, 1), harness.player.loads.last())
            assertEquals(0, harness.player.stops)
        }

    @Test
    fun `stopAdhkar stops an adhkar passage`() = runTest(UnconfinedTestDispatcher()) {
        val harness = Harness()
        harness.library.put("ar.alafasy", setOf(2))
        val controller = controller(harness, backgroundScope)
        controller.playKursi()

        controller.stopAdhkar()

        assertEquals(1, harness.player.stops)
        assertFalse(controller.adhkarPlaying.value)
    }

    @Test
    fun `stopAdhkar leaves an ordinary recitation playing`() = runTest(UnconfinedTestDispatcher()) {
        val harness = Harness()
        harness.library.put("ar.alafasy", setOf(36))
        val controller = controller(harness, backgroundScope)
        controller.requestPlay(36, 1)

        controller.stopAdhkar()

        assertEquals(0, harness.player.stops)
        assertTrue(harness.player.state.value.playing)
        assertFalse(controller.adhkarPlaying.value)
    }

    @Test
    fun `a passage stopped while it is still loading is stopped again once it lands`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(2, 3))
            val gate = CompletableDeferred<Unit>()
            harness.player.loadGate = gate
            val controller = controller(harness, backgroundScope)
            controller.playKursi()

            // The page turns before the service has bound: the stop finds nothing loaded yet.
            controller.stopAdhkar()
            gate.complete(Unit)

            assertEquals(0, harness.player.plays)
            assertEquals(2, harness.player.stops)
            assertFalse(controller.adhkarPlaying.value)
        }

    @Test
    fun `a surah stopped while it is still loading is stopped again once it lands`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(1, 2))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(1, 1)
            val split = CompletableDeferred<Unit>()
            harness.player.splitGates[2] = split
            controller.requestPlay(2, 1)

            // The bar's × while Al-Baqarah is still being split (iPhone) or the service bound
            // (Android): the stop finds Al-Fatihah, and Al-Baqarah lands after it.
            controller.dismissBar()
            split.complete(Unit)

            assertFalse(harness.player.state.value.playing)
            assertNull(harness.player.state.value.surah)
            assertNull(controller.state.value.bar)
            assertEquals(1, harness.player.plays)
            assertEquals(2, harness.player.stops)
        }

    @Test
    fun `a surah stopped while its read-aloud is still being prepared is never loaded`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(1, 2))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(1, 1)
            val reading = CompletableDeferred<Unit>()
            harness.settings.readGate = reading
            controller.requestPlay(2, 1)

            // The × while the settings are still being read, before the load has begun.
            controller.dismissBar()
            reading.complete(Unit)

            assertEquals(listOf(Triple("ar.alafasy", 1, 1)), harness.player.loads)
            assertFalse(harness.player.state.value.playing)
            assertNull(controller.state.value.bar)
            assertEquals(1, harness.player.plays)
            assertEquals(1, harness.player.stops)
        }

    @Test
    fun `an adhkar passage not on the phone is offered and the confirm plays only the passage`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(3))
            val controller = controller(harness, backgroundScope)

            controller.playKursi()
            assertTrue(harness.player.loads.isEmpty())
            assertEquals(2, controller.state.value.sheet?.surah)

            controller.confirmDownload(allowMobileOnce = false)
            harness.library.put("ar.alafasy", setOf(2, 3))

            assertEquals(listOf(Triple("ar.alafasy", 2, 255)), harness.player.loads)
            assertEquals(listOf<List<Int>?>(listOf(255)), harness.player.passages)
            assertEquals(kursiText, harness.player.lastText)
            assertNull(controller.state.value.sheet)

            harness.player.playOut()
            advanceTimeBy(SURAH_BREATH_MS + 1)
            assertEquals(1, harness.player.loads.size)
            assertEquals(1, harness.player.stops)
        }

    @Test
    fun `an adhkar passage asks before downloading even when downloads go without asking`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.settings.stored.value = RecitationSettings(autoDownload = true, autoDownloadAsked = true)
            val controller = controller(harness, backgroundScope)

            controller.playKursi()

            assertTrue(harness.downloader.enqueued.isEmpty())
            assertEquals(2, controller.state.value.sheet?.surah)
        }

    @Test
    fun `leaving the page forgets an adhkar passage still waiting on its download`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            val controller = controller(harness, backgroundScope)
            controller.playKursi()
            controller.confirmDownload(allowMobileOnce = false)

            controller.stopAdhkar()
            harness.library.put("ar.alafasy", setOf(2))

            assertTrue(harness.player.loads.isEmpty())
            assertNull(controller.state.value.sheet)
            // The download the reader asked for goes on; only the play waiting on it is dropped.
            assertTrue(harness.downloader.cancelled.isEmpty())
            assertEquals(0, harness.player.stops)
        }

    @Test
    fun `read aloud never reads over an adhkar passage`() = runTest(UnconfinedTestDispatcher()) {
        val harness = Harness()
        harness.library.put("ar.alafasy", setOf(1))
        harness.settings.stored.value = harness.settings.stored.value.copy(readAloud = true)
        val c = controller(harness, backgroundScope, readAloud = FakeReadAloud(), quran = readingQuran)
        c.setLanguageTag("en")

        c.requestPlayAyahs(1, listOf(2), "Morning adhkar", "Al-Fatiha 2")
        c.setReadAloud(false)
        c.setReadAloud(true)

        assertEquals(listOf<SpokenTranslation?>(null), harness.player.speeches)
        assertTrue(harness.player.speechUpdates.isEmpty())
    }

    @Test
    fun `a lock screen skip during a passage stops the passage and starts nothing`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(1, 2, 3))
            val controller = controller(harness, backgroundScope)

            controller.playKursi()
            harness.player.press(SurahSkip.NEXT)

            assertEquals(1, harness.player.loads.size)
            assertEquals(1, harness.player.stops)
            assertFalse(controller.adhkarPlaying.value)
            assertNull(controller.state.value.bar)

            controller.playKursi()
            harness.player.press(SurahSkip.PREVIOUS)

            assertEquals(2, harness.player.loads.size)
            assertEquals(2, harness.player.stops)
            assertNull(controller.state.value.sheet)
        }

    @Test
    fun `a passage that cannot be loaded leaves the recitation before it as it was`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(1, 2))
            harness.settings.stored.value = harness.settings.stored.value.copy(readAloud = true)
            harness.player.unreadable = setOf(2)
            val c = controller(harness, backgroundScope, readAloud = FakeReadAloud(), quran = readingQuran)
            c.setLanguageTag("en")
            c.requestPlay(1, 1)
            harness.player.emit(harness.player.state.value.copy(speaking = true))
            assertEquals(TextKind.TRANSLATION, c.state.value.bar?.readingAloud)

            c.playKursi()
            // The surah being heard goes on to its next ayah, and the bar is drawn again.
            harness.player.emit(harness.player.state.value.copy(ayah = 2))

            assertEquals(listOf(Triple("ar.alafasy", 1, 1)), harness.player.loads)
            assertFalse(c.adhkarPlaying.value)
            // It is still being read aloud, and the bar still says so.
            assertEquals(1, c.state.value.bar?.surah)
            assertEquals(TextKind.TRANSLATION, c.state.value.bar?.readingAloud)
            assertEquals(0, harness.player.stops)
        }

    // ── A surah that cannot be loaded ───────────────────────────────────────────────────

    @Test
    fun `a surah that cannot be loaded does not resume the paused recitation before it`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(1, 2))
            harness.player.unreadable = setOf(2)
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(1, 1)
            harness.player.pause()

            controller.requestPlay(2, 1)

            // Nothing was loaded, and the play meant for Al-Baqarah did not resume Al-Fatiha.
            assertEquals(listOf(Triple("ar.alafasy", 1, 1)), harness.player.loads)
            assertEquals(1, harness.player.plays)
            assertFalse(harness.player.state.value.playing)
            val bar = assertNotNull(controller.state.value.bar)
            assertEquals(1, bar.surah)
            assertFalse(bar.playing)
            assertFalse(bar.buffering)
        }

    @Test
    fun `a failed load does not rebuild the loaded surah's speech`() = runTest(UnconfinedTestDispatcher()) {
        val harness = Harness()
        harness.library.put("ar.alafasy", setOf(1, 2))
        harness.settings.stored.value = harness.settings.stored.value.copy(readAloud = true)
        harness.player.unreadable = setOf(2)
        val c = controller(harness, backgroundScope, readAloud = FakeReadAloud(), quran = readingQuran)
        c.setLanguageTag("en")
        c.requestPlay(1, 1)

        c.requestPlay(2, 1)

        // Al-Fatiha is still what is loaded, built with the speech it was loaded with. A rebuild
        // would move a paused iOS recitation on to its next ayah.
        assertEquals("en.sahih", assertNotNull(harness.player.speeches.single()).translationId)
        assertTrue(harness.player.speechUpdates.isEmpty())
    }

    @Test
    fun `a voice switch whose load fails leaves the old voice paused as it was`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(112))
            harness.library.put("ar.husary", setOf(112))
            harness.player.unreadableCopies = setOf("ar.husary" to 112)
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(112, 3)
            harness.player.pause()

            controller.pickReciter("ar.husary")

            // Neither resumed by the play meant for the new voice nor paused again after it.
            assertEquals(1, harness.player.loads.size)
            assertEquals(1, harness.player.plays)
            assertEquals(1, harness.player.pauses)
            assertFalse(harness.player.state.value.playing)
            assertEquals("ar.alafasy", controller.state.value.bar?.reciter?.id)
        }

    @Test
    fun `a switch whose copy lands unreadable leaves the old voice paused as it was`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(112))
            harness.player.unreadableCopies = setOf("ar.husary" to 112)
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(112, 1)
            controller.pickReciter("ar.husary")
            controller.confirmDownload(allowMobileOnce = false)
            harness.player.pause()

            harness.library.put("ar.husary", setOf(112))

            assertEquals(1, harness.player.loads.size)
            assertEquals(1, harness.player.plays)
            assertEquals(1, harness.player.pauses)
            assertEquals("ar.alafasy", controller.state.value.bar?.reciter?.id)
        }

    @Test
    fun `a surah that plays out into one that cannot be loaded ends the recitation`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(112, 113))
            harness.player.unreadable = setOf(113)
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(112, 1)

            harness.player.playOut()
            advanceTimeBy(SURAH_BREATH_MS + 1)

            // Not a silent bar on the ended surah, resumed as if Al-Falaq were playing: the end.
            assertEquals(1, harness.player.loads.size)
            assertEquals(1, harness.player.plays)
            assertEquals(1, harness.player.stops)
            assertNull(controller.state.value.bar)
        }

    @Test
    fun `a surah that cannot be loaded during an adhkar passage leaves the passage ending the player`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(2, 3, 113))
            harness.player.unreadable = setOf(113)
            val controller = controller(harness, backgroundScope)
            controller.playKursi()

            controller.requestPlay(113, 1)
            assertTrue(controller.adhkarPlaying.value)
            harness.player.playOut()
            advanceTimeBy(SURAH_BREATH_MS + 1)

            // The passage is still what was loaded, and its end is still the end: no Al-Imran.
            assertEquals(1, harness.player.loads.size)
            assertEquals(1, harness.player.stops)
            assertNull(controller.state.value.bar)
        }

    @Test
    fun `a passage whose download fails plays only the passage once the retry lands`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(3))
            val controller = controller(harness, backgroundScope)
            controller.playKursi()
            controller.confirmDownload(allowMobileOnce = false)
            // The reader puts the sheet away while it downloads; the failure brings it back.
            controller.dismissSheet()
            harness.downloader.emit(
                mapOf(DownloadKey("ar.alafasy", 2) to DownloadState.Failed(DownloadFailure.NO_NETWORK)),
            )
            assertEquals(SheetPhase.Failed(DownloadFailure.NO_NETWORK), controller.state.value.sheet?.phase)

            controller.retryDownload()
            assertEquals(DownloadKey("ar.alafasy", 2) to false, harness.downloader.enqueued.last())
            harness.downloader.emit(mapOf(DownloadKey("ar.alafasy", 2) to DownloadState.Queued))
            harness.library.put("ar.alafasy", setOf(2, 3))

            assertEquals(listOf(Triple("ar.alafasy", 2, 255)), harness.player.loads)
            assertEquals(listOf<List<Int>?>(listOf(255)), harness.player.passages)
            assertEquals(kursiText, harness.player.lastText)
            assertNull(controller.state.value.sheet)
            assertTrue(controller.adhkarPlaying.value)

            harness.player.playOut()
            advanceTimeBy(SURAH_BREATH_MS + 1)
            assertEquals(1, harness.player.loads.size)
            assertEquals(1, harness.player.stops)
        }

    // ── The first run: Alafasy's bundled clips (adhkar spec §3.5) ──────────────────────

    private val kursiClip = byteArrayOf(2, 5, 5)
    private val ikhlasClip = byteArrayOf(1, 1, 2)

    private fun Harness.bundleKursi() {
        adhkarClips.bundled[Triple("ar.alafasy", 2, 255)] = kursiClip
    }

    @Test
    fun `an adhkar passage not on the phone plays Alafasy's bundled clip and never loads the player`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(3))
            harness.bundleKursi()
            val controller = controller(harness, backgroundScope)
            assertFalse(controller.adhkarPlaying.value)

            controller.playKursi()

            assertEquals(listOf(Triple("ar.alafasy", 2, 255 as Int?)), harness.adhkarClips.asked)
            assertEquals(1, harness.clips.played)
            assertTrue(harness.clips.heard.single().contentEquals(kursiClip))
            assertTrue(harness.player.loads.isEmpty())
            assertEquals(0, harness.player.plays)
            assertNull(controller.state.value.sheet)
            assertTrue(harness.downloader.enqueued.isEmpty())
            assertTrue(controller.adhkarPlaying.value)

            harness.clips.finish()

            assertFalse(controller.adhkarPlaying.value)
        }

    @Test
    fun `a whole short surah asks for the clip of the whole surah`() = runTest(UnconfinedTestDispatcher()) {
        val harness = Harness()
        harness.adhkarClips.bundled[Triple("ar.alafasy", 112, null)] = ikhlasClip
        val controller = controller(harness, backgroundScope)

        controller.requestPlayAyahs(112, listOf(1, 2, 3, 4), "Morning adhkar", "Al-Ikhlas · 112")

        assertEquals(listOf(Triple("ar.alafasy", 112, null as Int?)), harness.adhkarClips.asked)
        assertTrue(harness.clips.heard.single().contentEquals(ikhlasClip))
        assertTrue(controller.adhkarPlaying.value)
    }

    @Test
    fun `a passage that is not a whole surah from its first ayah never asks for a whole surah's clip`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.adhkarClips.bundled[Triple("ar.alafasy", 2, null)] = ikhlasClip
            val controller = controller(harness, backgroundScope)

            controller.requestPlayAyahs(2, listOf(285, 286), "Evening adhkar", "Al-Baqarah 2:285-286")

            assertTrue(harness.adhkarClips.asked.isEmpty())
            assertEquals(0, harness.clips.played)
            assertEquals(2, controller.state.value.sheet?.surah)
        }

    @Test
    fun `a surah on the phone plays through the player and the clip is not asked for`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(2))
            harness.bundleKursi()
            val controller = controller(harness, backgroundScope)

            controller.playKursi()

            assertTrue(harness.adhkarClips.asked.isEmpty())
            assertEquals(0, harness.clips.played)
            assertEquals(listOf(Triple("ar.alafasy", 2, 255)), harness.player.loads)
            assertTrue(controller.adhkarPlaying.value)
        }

    @Test
    fun `another reciter's reader is offered the download and never hears Alafasy`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.settings.stored.value = harness.settings.stored.value.copy(reciterId = "ar.husary")
            harness.bundleKursi()
            harness.adhkarClips.bundled[Triple("ar.husary", 2, 255)] = byteArrayOf(9)
            val controller = controller(harness, backgroundScope)

            controller.playKursi()

            assertTrue(harness.adhkarClips.asked.isEmpty())
            assertEquals(0, harness.clips.played)
            assertTrue(harness.player.loads.isEmpty())
            assertEquals(2, controller.state.value.sheet?.surah)
            assertEquals("ar.husary", controller.state.value.sheet?.reciter?.id)
            assertFalse(controller.adhkarPlaying.value)
        }

    @Test
    fun `an Alafasy passage whose clip is not in the build is offered the download`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            val controller = controller(harness, backgroundScope)

            controller.playKursi()

            assertEquals(listOf(Triple("ar.alafasy", 2, 255 as Int?)), harness.adhkarClips.asked)
            assertEquals(0, harness.clips.played)
            assertEquals(2, controller.state.value.sheet?.surah)
            assertFalse(controller.adhkarPlaying.value)
        }

    @Test
    fun `stopAdhkar during a clip stops the clip and clears adhkarPlaying`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.bundleKursi()
            val controller = controller(harness, backgroundScope)
            controller.playKursi()
            assertTrue(controller.adhkarPlaying.value)
            val stoppedBefore = harness.clips.stopped

            controller.stopAdhkar()

            assertEquals(stoppedBefore + 1, harness.clips.stopped)
            assertFalse(controller.adhkarPlaying.value)
            // The end of the clip it cut, arriving late, changes nothing.
            harness.clips.deliver(0)
            assertFalse(controller.adhkarPlaying.value)
            assertEquals(0, harness.player.stops)
        }

    @Test
    fun `a page turned while its clip is still being read plays no clip at all`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.bundleKursi()
            val gate = CompletableDeferred<Unit>()
            harness.adhkarClips.gate = gate
            val controller = controller(harness, backgroundScope)
            controller.playKursi()

            controller.stopAdhkar()
            gate.complete(Unit)

            assertEquals(0, harness.clips.played)
            assertFalse(controller.adhkarPlaying.value)
            // Nor does it fall through to the download sheet the reader never asked for.
            assertNull(controller.state.value.sheet)
            assertTrue(harness.player.loads.isEmpty())
        }

    @Test
    fun `a clip plays out and stops instead of going on to anything`() = runTest(UnconfinedTestDispatcher()) {
        val harness = Harness()
        harness.library.put("ar.alafasy", setOf(3))
        harness.bundleKursi()
        val controller = controller(harness, backgroundScope)
        controller.playKursi()

        harness.clips.finish()
        advanceTimeBy(SURAH_BREATH_MS + 1)

        assertEquals(1, harness.clips.played)
        assertTrue(harness.player.loads.isEmpty())
        assertEquals(0, harness.player.plays)
        assertEquals(0, harness.player.stops)
        assertTrue(harness.downloader.enqueued.isEmpty())
        assertNull(controller.state.value.sheet)
        assertNull(controller.state.value.bar)
        assertFalse(controller.adhkarPlaying.value)
    }

    @Test
    fun `a recitation playing is paused for the clip and given back when the clip plays out`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(36))
            harness.bundleKursi()
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(36, 1)
            assertTrue(harness.player.state.value.playing)

            controller.playKursi()

            assertEquals(1, harness.player.pauses)
            assertFalse(harness.player.state.value.playing)
            assertTrue(controller.adhkarPlaying.value)

            harness.clips.finish()

            assertEquals(2, harness.player.plays)
            assertTrue(harness.player.state.value.playing)
            assertEquals(36, harness.player.state.value.surah)
            assertFalse(controller.adhkarPlaying.value)
        }

    @Test
    fun `a recitation the clip paused is given back when the page turns too`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(36))
            harness.bundleKursi()
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(36, 1)
            controller.playKursi()

            controller.stopAdhkar()

            assertTrue(harness.player.state.value.playing)
            assertEquals(2, harness.player.plays)
            // Once: a second stop, as the screen's own dispose makes, gives nothing back twice.
            controller.stopAdhkar()
            assertEquals(2, harness.player.plays)
            // And the end of the clip it cut, arriving late, does not resume what the reader has
            // paused since.
            harness.player.pause()
            harness.clips.deliver(0)
            assertEquals(2, harness.player.plays)
            assertFalse(harness.player.state.value.playing)
        }

    @Test
    fun `a recitation that was already paused is left paused by the clip`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(36))
            harness.bundleKursi()
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(36, 1)
            harness.player.pause()
            val pausesBefore = harness.player.pauses
            val playsBefore = harness.player.plays

            controller.playKursi()
            harness.clips.finish()

            assertEquals(pausesBefore, harness.player.pauses)
            assertEquals(playsBefore, harness.player.plays)
            assertFalse(harness.player.state.value.playing)
        }

    @Test
    fun `a recitation dismissed during the clip is not started again by the clip's end`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(36))
            harness.bundleKursi()
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(36, 1)
            controller.playKursi()
            controller.dismissBar()
            val playsBefore = harness.player.plays

            harness.clips.finish()

            assertEquals(playsBefore, harness.player.plays)
            assertNull(controller.state.value.bar)
        }

    @Test
    fun `a second tap on the speaker while the clip plays restarts the clip and pauses the recitation once`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(36))
            harness.bundleKursi()
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(36, 1)

            controller.playKursi()
            controller.playKursi()
            // The end of the first clip, which the second replaced, reaches the controller late: it
            // is not the end of the clip now playing.
            harness.clips.deliver(0)

            assertTrue(controller.adhkarPlaying.value)
            assertEquals(1, harness.player.plays)

            harness.clips.finish()

            // The recitation was paused by the first tap and is given back by the last end.
            assertEquals(1, harness.player.pauses)
            assertEquals(2, harness.player.plays)
            assertFalse(controller.adhkarPlaying.value)
        }

    @Test
    fun `an ordinary play over a live clip ends the clip and owns the player`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(36, 37))
            harness.bundleKursi()
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(36, 1)
            controller.playKursi()
            assertTrue(controller.adhkarPlaying.value)
            assertFalse(harness.player.state.value.playing)
            val stoppedBefore = harness.clips.stopped

            // The lock screen's Next, arriving through the player's skips while the clip sounds.
            controller.requestPlay(37, 1)

            assertEquals(stoppedBefore + 1, harness.clips.stopped)
            assertFalse(controller.adhkarPlaying.value)
            assertEquals(Triple("ar.alafasy", 37, 1), harness.player.loads.last())
            assertTrue(harness.player.state.value.playing)

            // The reader pauses 37; the clip's end, reaching the controller late, resumes nothing.
            harness.player.pause()
            val playsBefore = harness.player.plays
            harness.clips.deliver(0)

            assertEquals(playsBefore, harness.player.plays)
            assertFalse(harness.player.state.value.playing)
            assertEquals(37, harness.player.state.value.surah)
            assertFalse(controller.adhkarPlaying.value)
        }

    @Test
    fun `a passage played through the player over a live clip ends the clip too`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(36, 112))
            harness.bundleKursi()
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(36, 1)
            controller.playKursi()
            val stoppedBefore = harness.clips.stopped

            controller.requestPlayAyahs(112, listOf(1, 2, 3, 4), "Morning adhkar", "Al-Ikhlas 112")

            assertEquals(stoppedBefore + 1, harness.clips.stopped)
            assertEquals(Triple("ar.alafasy", 112, 1), harness.player.loads.last())
            // The passage in the player is what adhkarPlaying reports now, and the clip's end
            // reaching the controller late neither ends it nor resumes the surah before it.
            val playsBefore = harness.player.plays
            harness.clips.deliver(0)

            assertTrue(controller.adhkarPlaying.value)
            assertEquals(playsBefore, harness.player.plays)
            assertEquals(112, harness.player.state.value.surah)
        }

    @Test
    fun `a clip that cannot start ends at once and gives the recitation back`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(36))
            harness.bundleKursi()
            harness.clips.endsAtOnce = true
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(36, 1)

            controller.playKursi()

            assertEquals(1, harness.clips.played)
            assertFalse(controller.adhkarPlaying.value)
            assertTrue(harness.player.state.value.playing)
            assertEquals(1, harness.player.pauses)
            assertEquals(2, harness.player.plays)
        }

    @Test
    fun `an ordinary play while the clip is still being read abandons the clip before it sounds`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(37))
            harness.bundleKursi()
            val gate = CompletableDeferred<Unit>()
            harness.adhkarClips.gate = gate
            val controller = controller(harness, backgroundScope)
            controller.playKursi()

            // An ordinary play arrives while the clip's bytes are still being read: there is no
            // clip playing yet for it to end, but the clip is over all the same.
            controller.requestPlay(37, 1)
            gate.complete(Unit)

            assertEquals(0, harness.clips.played)
            assertEquals(0, harness.player.pauses)
            assertTrue(harness.player.state.value.playing)
            assertEquals(37, harness.player.state.value.surah)
            assertFalse(controller.adhkarPlaying.value)
            assertNull(controller.state.value.sheet)
        }

    @Test
    fun `a clip after an abandoned one does not resume the surah the reader paused`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(36, 37))
            harness.bundleKursi()
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(36, 1)
            // The clip pauses 36, then an ordinary play abandons the clip, and what it paused is
            // not to be given back.
            controller.playKursi()
            controller.requestPlay(37, 1)
            // The reader pauses 37 and plays the clip again.
            harness.player.pause()
            val playsBefore = harness.player.plays
            controller.playKursi()

            harness.clips.finish()

            // The second clip paused nothing, so its end gives nothing back.
            assertEquals(playsBefore, harness.player.plays)
            assertFalse(harness.player.state.value.playing)
            assertEquals(37, harness.player.state.value.surah)
        }

    // ── WP39: a clip the phone cuts short gives nothing back (WP24's controller half) ──────

    @Test
    fun `an adhkar clip cut short by the phone leaves the recitation paused`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(36))
            harness.bundleKursi()
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(36, 1)
            controller.playKursi()
            assertTrue(controller.adhkarPlaying.value)

            harness.clips.interrupt()

            assertFalse(controller.adhkarPlaying.value)
            assertEquals(1, harness.player.pauses)
            assertEquals(1, harness.player.plays)
            assertFalse(harness.player.state.value.playing)
            // The end of that clip, arriving late, gives nothing back either.
            harness.clips.deliver(0)
            assertEquals(1, harness.player.plays)
        }

    @Test
    fun `an adhkar clip cut short is not given back by the page turning afterwards`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(36))
            harness.bundleKursi()
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(36, 1)
            controller.playKursi()
            harness.clips.interrupt()

            controller.stopAdhkar()

            assertEquals(1, harness.player.plays)
            assertFalse(harness.player.state.value.playing)
        }

    @Test
    fun `a clip refused the focus leaves the recitation paused`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(36))
            harness.bundleKursi()
            harness.clips.refuses = true
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(36, 1)

            controller.playKursi()

            assertEquals(1, harness.clips.played)
            assertFalse(controller.adhkarPlaying.value)
            assertEquals(1, harness.player.pauses)
            assertEquals(1, harness.player.plays)
            assertFalse(harness.player.state.value.playing)
        }

    @Test
    fun `a preview cut short by the phone leaves the recitation paused and clears the row`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(112))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(112, 1)
            controller.previewReciter("ar.alafasy")
            assertEquals("ar.alafasy", controller.state.value.previewing)

            harness.clips.interrupt()

            assertNull(controller.state.value.previewing)
            assertEquals(1, harness.player.pauses)
            assertEquals(1, harness.player.plays)
            assertFalse(harness.player.state.value.playing)
        }

    @Test
    fun `a preview cut short does not let its timeout resume the recitation`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(112))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(112, 1)
            controller.previewReciter("ar.alafasy")
            harness.clips.interrupt()

            testScheduler.advanceTimeBy(60_000)
            testScheduler.runCurrent()

            assertEquals(1, harness.player.plays)
        }

    @Test
    fun `a preview refused the focus leaves the recitation paused`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(112))
            harness.clips.refuses = true
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(112, 1)

            controller.previewReciter("ar.alafasy")
            testScheduler.advanceTimeBy(60_000)
            testScheduler.runCurrent()

            assertEquals(1, harness.clips.played)
            assertNull(controller.state.value.previewing)
            assertEquals(1, harness.player.pauses)
            assertEquals(1, harness.player.plays)
            assertFalse(harness.player.state.value.playing)
        }

    @Test
    fun `a preview the recitation itself interrupts does not play it a second time`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(112))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(112, 1)
            controller.previewReciter("ar.alafasy")

            // The lock screen's Play, or an AirPod squeezed: on the iPhone it goes straight to the
            // player, which stops the clip as it starts to sound, and the clip reports itself cut
            // short. The surah is already playing again; the preview's end must not play it twice.
            harness.player.play()
            harness.clips.interrupt()

            assertNull(controller.state.value.previewing)
            assertEquals(2, harness.player.plays)
            assertTrue(harness.player.state.value.playing)
        }

    // ── The speaker tapped while its passage loads ─────────────────────────────────────

    @Test
    fun `a second tap on the speaker while its passage is still loading stops it`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(2))
            val gate = CompletableDeferred<Unit>()
            harness.player.loadGate = gate
            val controller = controller(harness, backgroundScope)
            controller.playKursi()

            // On a device the speaker still shows Play while the passage loads, so the second tap
            // asks for the same passage again: it means stop, not a second load.
            controller.playKursi()
            gate.complete(Unit)

            assertEquals(1, harness.player.loads.size)
            assertEquals(0, harness.player.plays)
            assertFalse(controller.adhkarPlaying.value)
            assertNull(controller.state.value.bar)
        }

    @Test
    fun `a tap on a passage paused by a call plays it again rather than stopping it`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(2))
            val controller = controller(harness, backgroundScope)
            controller.playKursi()
            // A phone call pauses the passage; the speaker shows Play again.
            harness.player.pause()
            assertFalse(controller.adhkarPlaying.value)

            controller.playKursi()

            assertEquals(2, harness.player.loads.size)
            assertEquals(2, harness.player.plays)
            assertEquals(0, harness.player.stops)
            assertTrue(controller.adhkarPlaying.value)
        }

    // ── A voice picked from the sheet's own row (spec §5.4) ─────────────────────────────

    /**
     * The sheet's row chooses the voice for the surah the sheet is offering, not for the one being
     * heard: the sheet stays on its own surah, now in the new voice, and the recitation going on
     * underneath is left as it is.
     */
    @Test
    fun `a voice picked from the sheet's row keeps the sheet on its own surah`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(112))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(112, 1)
            controller.requestPlay(2, 255)
            controller.openPicker()

            controller.pickReciter("ar.husary")

            val sheet = assertNotNull(controller.state.value.sheet)
            assertEquals(2, sheet.surah)
            assertEquals("ar.husary", sheet.reciter.id)
            assertFalse(controller.state.value.pickerOpen)
            assertTrue(harness.downloader.enqueued.isEmpty())
            assertEquals(listOf(Triple("ar.alafasy", 112, 1)), harness.player.loads)
            assertEquals("ar.alafasy", controller.state.value.bar?.reciter?.id)
        }

    /** "Without asking" fetches what a play asks for; a voice picked on a refusal's sheet asks
     * for nothing, and least of all for the surah being heard. */
    @Test
    fun `a voice picked from a refusal sheet's row fetches nothing by itself`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(112))
            harness.settings.stored.value = RecitationSettings(autoDownload = true, autoDownloadAsked = true)
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(112, 1)
            controller.requestPlay(2, 255)
            harness.downloader.emit(
                mapOf(DownloadKey("ar.alafasy", 2) to DownloadState.Failed(DownloadFailure.NOT_ENOUGH_SPACE)),
            )
            assertEquals(2, controller.state.value.sheet?.surah)
            controller.openPicker()

            controller.pickReciter("ar.husary")

            assertEquals(listOf(DownloadKey("ar.alafasy", 2) to false), harness.downloader.enqueued)
            assertEquals(2, controller.state.value.sheet?.surah)
            assertEquals("ar.husary", controller.state.value.sheet?.reciter?.id)
        }

    @Test
    fun `a voice picked from the sheet's row that has the sheet's surah plays it`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(112))
            harness.library.put("ar.husary", setOf(2))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(112, 1)
            controller.requestPlay(2, 255)
            controller.openPicker()

            controller.pickReciter("ar.husary")

            assertEquals(Triple("ar.husary", 2, 255), harness.player.loads.last())
            assertNull(controller.state.value.sheet)
            assertFalse(controller.state.value.pickerOpen)
        }

    @Test
    fun `a voice picked from the sheet's row whose copy is arriving plays it when it lands`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(112))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(112, 1)
            controller.requestPlay(2, 255)
            harness.downloader.emit(
                mapOf(DownloadKey("ar.husary", 2) to DownloadState.Downloading(1L, 58_538_153L)),
            )
            controller.openPicker()

            controller.pickReciter("ar.husary")
            assertEquals(SheetPhase.Downloading(1L, 58_538_153L), controller.state.value.sheet?.phase)
            harness.library.put("ar.husary", setOf(2))

            assertEquals(Triple("ar.husary", 2, 255), harness.player.loads.last())
            assertNull(controller.state.value.sheet)
        }

    @Test
    fun `a voice picked from the sheet's row mid-preview gives the recitation back`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(112))
            val controller = controller(harness, backgroundScope, previews = setOf("ar.alafasy", "ar.husary"))
            controller.requestPlay(112, 1)
            controller.requestPlay(2, 255)
            controller.openPicker()
            controller.previewReciter("ar.husary")
            assertEquals(1, harness.player.pauses)

            controller.pickReciter("ar.husary")

            assertEquals(2, harness.player.plays)
            assertTrue(harness.player.state.value.playing)
            assertEquals(2, controller.state.value.sheet?.surah)
        }

    /** Back to the voice being heard, from a switch's sheet: it has nothing left to offer. */
    @Test
    fun `picking the voice being heard from a switch's sheet closes the sheet`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(112))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(112, 1)
            controller.pickReciter("ar.husary")
            assertEquals(112, controller.state.value.sheet?.surah)
            controller.openPicker()

            controller.pickReciter("ar.alafasy")

            assertNull(controller.state.value.sheet)
            assertFalse(controller.state.value.pickerOpen)
            assertEquals(1, harness.player.loads.size)
        }

    @Test
    fun `a voice picked from a switch's sheet that has the surah takes it over and closes the sheet`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(112))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(112, 1)
            harness.player.emit(
                PlaybackState(reciterId = "ar.alafasy", surah = 112, ayah = 3, ayahCount = 4, playing = true),
            )
            controller.pickReciter("ar.husary")
            controller.confirmDownload(allowMobileOnce = false)
            controller.cancelDownload()
            // The cancel came too late: the new voice's copy had committed.
            harness.library.put("ar.husary", setOf(112))
            controller.openPicker()

            controller.pickReciter("ar.husary")

            assertEquals(Triple("ar.husary", 112, 3), harness.player.loads.last())
            assertNull(controller.state.value.sheet)
            assertFalse(controller.state.value.pickerOpen)
        }

    // ── The sheet's promise (spec §5.4) ─────────────────────────────────────────────────

    /**
     * A sheet opened on a copy already on its way (a whole-Quran batch's surah, or one confirmed
     * before the app was closed) shows the progress bar and its promise at once, with no button
     * left to arm anything with: the promise is armed as it opens.
     */
    @Test
    fun `a sheet opened on a surah already arriving plays it when it lands`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            val controller = controller(harness, backgroundScope)
            harness.downloader.emit(
                mapOf(DownloadKey("ar.alafasy", 2) to DownloadState.Downloading(1L, 58_538_153L)),
            )

            controller.requestPlay(2, 255)
            assertEquals(SheetPhase.Downloading(1L, 58_538_153L), controller.state.value.sheet?.phase)
            harness.library.put("ar.alafasy", setOf(2))

            assertEquals(listOf(Triple("ar.alafasy", 2, 255)), harness.player.loads)
            assertNull(controller.state.value.sheet)
            assertTrue(harness.downloader.enqueued.isEmpty())
        }

    @Test
    fun `the whole Quran asked for from the sheet plays the sheet's surah when it lands`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(2, 255)

            controller.downloadWholeQuran()
            // Before the batch has reported anything, another of its surahs commits.
            harness.library.put("ar.alafasy", setOf(1))
            assertTrue(harness.player.loads.isEmpty())
            assertEquals(2, controller.state.value.sheet?.surah)
            harness.library.put("ar.alafasy", setOf(1, 2))

            assertEquals(listOf("ar.alafasy" to false), harness.downloader.batches)
            assertEquals(listOf(Triple("ar.alafasy", 2, 255)), harness.player.loads)
            assertNull(controller.state.value.sheet)
        }

    /**
     * A sheet opened on a refusal has asked for nothing yet: its Retry is the ask. A copy that
     * lands by some other route while it is up is not a play the reader asked for.
     */
    @Test
    fun `a sheet opened on a refusal arms nothing`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            val controller = controller(harness, backgroundScope)
            val key = DownloadKey("ar.alafasy", 2)
            harness.downloader.emit(mapOf(key to DownloadState.Failed(DownloadFailure.NO_NETWORK)))
            controller.requestPlay(2, 255)
            assertEquals(SheetPhase.Failed(DownloadFailure.NO_NETWORK), controller.state.value.sheet?.phase)

            harness.downloader.emit(emptyMap())
            harness.library.put("ar.alafasy", setOf(2))

            assertTrue(harness.player.loads.isEmpty())
        }

    /** A sheet opened on a refusal arms nothing; its Retry is the ask, as a confirm is. */
    @Test
    fun `a retry from a sheet opened on a refusal plays the surah when it lands`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            val controller = controller(harness, backgroundScope)
            val key = DownloadKey("ar.alafasy", 2)
            harness.downloader.emit(mapOf(key to DownloadState.Failed(DownloadFailure.NO_NETWORK)))
            controller.requestPlay(2, 255)
            assertEquals(SheetPhase.Failed(DownloadFailure.NO_NETWORK), controller.state.value.sheet?.phase)

            controller.retryDownload()
            harness.downloader.emit(mapOf(key to DownloadState.Queued))
            harness.library.put("ar.alafasy", setOf(2))

            assertEquals(listOf(Triple("ar.alafasy", 2, 255)), harness.player.loads)
            assertNull(controller.state.value.sheet)
        }

    /** The newest ask is the one waiting: a play still waiting on an earlier surah neither closes
     * the sheet the reader has opened since nor starts under it. */
    @Test
    fun `a play still waiting on another surah neither closes a newer sheet nor plays under it`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(2, 255)
            controller.confirmDownload(allowMobileOnce = false)
            controller.dismissSheet()

            controller.requestPlay(1, 3)
            harness.library.put("ar.alafasy", setOf(2))

            assertTrue(harness.player.loads.isEmpty())
            assertEquals(1, controller.state.value.sheet?.surah)
        }

    /** A copy that committed after its download was cancelled: the sheet's button plays it rather
     * than fetching it again. */
    @Test
    fun `confirming a surah already on the phone plays it instead of fetching it again`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(2, 255)
            controller.confirmDownload(allowMobileOnce = false)
            controller.cancelDownload()
            // The cancel came too late: the surah had committed.
            harness.library.put("ar.alafasy", setOf(2))

            controller.confirmDownload(allowMobileOnce = false)

            assertEquals(1, harness.downloader.enqueued.size)
            assertEquals(listOf(Triple("ar.alafasy", 2, 255)), harness.player.loads)
            assertNull(controller.state.value.sheet)
        }

    /**
     * A surah queued behind downloads that are moving is waiting its turn, not a connection: the
     * app has two download slots in all, and a surah moving in either says there is a network.
     */
    @Test
    fun `a surah waiting its turn behind moving downloads is not said to wait for a connection`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(2, 255)
            val waiting = DownloadKey("ar.alafasy", 2) to DownloadState.Queued

            harness.downloader.emit(
                mapOf(waiting, DownloadKey("ar.alafasy", 1) to DownloadState.Downloading(1L, 381_780L)),
            )
            assertEquals(SheetPhase.Downloading(0L, 58_538_153L, queued = false), controller.state.value.sheet?.phase)
            harness.downloader.emit(mapOf(waiting, DownloadKey("ar.husary", 112) to DownloadState.Verifying))
            assertEquals(SheetPhase.Downloading(0L, 58_538_153L, queued = false), controller.state.value.sheet?.phase)

            // Nothing moving anywhere: the connection sentence is the honest one again.
            harness.downloader.emit(
                mapOf(
                    waiting,
                    DownloadKey("ar.alafasy", 1) to DownloadState.Queued,
                    DownloadKey("ar.husary", 112) to DownloadState.Failed(DownloadFailure.NO_NETWORK),
                ),
            )
            assertEquals(SheetPhase.Downloading(0L, 58_538_153L, queued = true), controller.state.value.sheet?.phase)
        }

    /**
     * A refusal seen and its sheet closed, then the surah asked for again: the sheet reopens on
     * the refusal, and its Retry arms the play as a confirm would, however the sheet came to open.
     */
    @Test
    fun `a retry on a reopened refusal sheet plays the surah when it lands`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            val controller = controller(harness, backgroundScope)
            val key = DownloadKey("ar.alafasy", 112)
            controller.requestPlay(112, 3)
            controller.confirmDownload(allowMobileOnce = false)
            harness.downloader.emit(mapOf(key to DownloadState.Failed(DownloadFailure.NO_NETWORK, 1)))
            controller.dismissSheet()

            controller.requestPlay(112, 3)
            assertEquals(SheetPhase.Failed(DownloadFailure.NO_NETWORK), controller.state.value.sheet?.phase)
            controller.retryDownload()
            harness.downloader.emit(mapOf(key to DownloadState.Queued))
            harness.library.put("ar.alafasy", setOf(112))

            assertEquals(listOf(Triple("ar.alafasy", 112, 3)), harness.player.loads)
            assertNull(controller.state.value.sheet)
        }

    /**
     * A voice switch waiting on its copy of the surah being heard (spec §14.3) is not a play the
     * reader asked for by name: a sheet opened meanwhile on another surah leaves it waiting, and
     * it lands under that sheet, which stays.
     */
    @Test
    fun `a voice switch still waiting lands under a sheet opened since on another surah`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(112))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(112, 1)
            harness.player.emit(
                PlaybackState(reciterId = "ar.alafasy", surah = 112, ayah = 3, ayahCount = 4, playing = true),
            )
            controller.pickReciter("ar.husary")
            controller.confirmDownload(allowMobileOnce = false)
            controller.dismissSheet()

            controller.requestPlay(2, 255)
            harness.library.put("ar.husary", setOf(112))

            assertEquals(Triple("ar.husary", 112, 3), harness.player.loads.last())
            assertEquals(2, controller.state.value.sheet?.surah)
        }

    /** A refusal still on record for a copy the phone has come to hold since: Retry plays it, as a
     * confirm does, rather than fetching it again. */
    @Test
    fun `a retry for a surah already on the phone plays it instead of fetching it again`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            val controller = controller(harness, backgroundScope)
            harness.downloader.emit(mapOf(DownloadKey("ar.alafasy", 2) to DownloadState.Failed(DownloadFailure.SERVER)))
            controller.requestPlay(2, 255)
            harness.library.put("ar.alafasy", setOf(2))

            controller.retryDownload()

            assertTrue(harness.downloader.enqueued.isEmpty())
            assertEquals(listOf(Triple("ar.alafasy", 2, 255)), harness.player.loads)
            assertNull(controller.state.value.sheet)
        }

    /**
     * A Retry on the sheet of a surah a whole Quran could not fit is that batch asked for again, as
     * its button is: the moment with no state on the way (a Retry clears its surah first) is not
     * the batch being over, and the room sentence stays.
     */
    @Test
    fun `a retry on a surah a whole Quran could not fit keeps the batch's room sentence`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            val controller = controller(harness, backgroundScope)
            val one = DownloadKey("ar.alafasy", 1)
            val two = DownloadKey("ar.alafasy", 2)
            val last = DownloadKey("ar.alafasy", 112)
            controller.downloadWholeQuran()
            harness.downloader.emit(mapOf(one to DownloadState.Queued, two to DownloadState.Queued, last to noRoom(1)))
            harness.library.put("ar.alafasy", setOf(1, 2))
            harness.downloader.emit(mapOf(last to noRoom(1)))
            val sentence = WholeQuran.Failed(DownloadFailure.NOT_ENOUGH_SPACE, bytes = 112_778L)
            assertEquals(sentence, controller.state.value.wholeQuran)

            controller.requestPlay(112, 1)
            controller.retryDownload()
            harness.downloader.emit(emptyMap())
            harness.downloader.emit(mapOf(last to noRoom(2)))

            assertEquals(sentence, controller.state.value.wholeQuran)
        }

    /**
     * "Use mobile data this once" on a refusal, and the sheet closed at once: the downloader still
     * shows the old refusal until it answers, and that refusal is not this ask's. The play waits.
     */
    @Test
    fun `a sheet closed straight after use mobile data this once still plays the surah when it lands`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            val controller = controller(harness, backgroundScope)
            val key = DownloadKey("ar.alafasy", 2)
            harness.downloader.emit(mapOf(key to DownloadState.Failed(DownloadFailure.NEEDS_WIFI, 1)))
            controller.requestPlay(2, 255)

            controller.confirmDownload(allowMobileOnce = true)
            controller.dismissSheet()
            harness.downloader.emit(mapOf(key to DownloadState.Queued))
            harness.library.put("ar.alafasy", setOf(2))

            assertEquals(listOf(Triple("ar.alafasy", 2, 255)), harness.player.loads)
        }

    /** The same for a Retry: the refusal still on record when the sheet closes is the old one. */
    @Test
    fun `a sheet closed straight after its retry still plays the surah when it lands`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            val controller = controller(harness, backgroundScope)
            val key = DownloadKey("ar.alafasy", 2)
            harness.downloader.emit(mapOf(key to DownloadState.Failed(DownloadFailure.SERVER)))
            controller.requestPlay(2, 255)

            controller.retryDownload()
            controller.dismissSheet()
            harness.downloader.emit(mapOf(key to DownloadState.Queued))
            harness.library.put("ar.alafasy", setOf(2))

            assertEquals(listOf(Triple("ar.alafasy", 2, 255)), harness.player.loads)
        }

    /**
     * The next surah fetched without asking is refused while an adhkar page's sheet is up on
     * another surah: the refusal has nowhere to show, and closing that sheet is the reader walking
     * away. The play no longer waits, so the surah landing later by another route (a whole Quran
     * asked for from Settings) starts nothing.
     */
    @Test
    fun `a refusal recorded under another surah's sheet ends the waiting play when that sheet closes`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.settings.stored.value = RecitationSettings(autoDownload = true, autoDownloadAsked = true)
            harness.library.put("ar.alafasy", setOf(1))
            val controller = controller(harness, backgroundScope)
            val next = DownloadKey("ar.alafasy", 2)
            controller.requestPlay(1, 1)
            controller.requestPlayAyahs(112, listOf(1, 2, 3, 4), "Evening adhkar", "Al-Ikhlas")
            assertEquals(112, controller.state.value.sheet?.surah)

            harness.player.playOut()
            harness.downloader.emit(mapOf(next to DownloadState.Failed(DownloadFailure.NEEDS_WIFI, 1)))
            assertEquals(112, controller.state.value.sheet?.surah)
            controller.dismissSheet()

            controller.downloadWholeQuran()
            harness.downloader.emit(mapOf(next to DownloadState.Queued))
            harness.library.put("ar.alafasy", setOf(1, 2))

            assertEquals(listOf(Triple("ar.alafasy", 1, 1)), harness.player.loads)
        }

    /**
     * Asked for again without asking (spec §15.3) while an earlier refusal of the surah is still
     * on record (refused in a batch, never shown): that refusal is about the earlier ask, so it
     * opens no sheet before the downloader has answered this one, and a new refusal does.
     */
    @Test
    fun `a refusal still on record opens no sheet before the new ask is answered`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.settings.stored.value = RecitationSettings(autoDownload = true, autoDownloadAsked = true)
            val controller = controller(harness, backgroundScope)
            val key = DownloadKey("ar.alafasy", 112)
            val earlier = DownloadState.Failed(DownloadFailure.NEEDS_WIFI, 1)
            harness.downloader.emit(mapOf(key to earlier))

            controller.requestPlay(112, 1)
            harness.downloader.emit(mapOf(key to earlier, DownloadKey("ar.husary", 1) to DownloadState.Queued))
            assertNull(controller.state.value.sheet)

            harness.downloader.emit(mapOf(key to DownloadState.Failed(DownloadFailure.NEEDS_WIFI, 2)))
            assertEquals(SheetPhase.Failed(DownloadFailure.NEEDS_WIFI), controller.state.value.sheet?.phase)
        }

    /** A voice picked whose copy of the surah being heard was refused: its sheet opens on the
     * refusal and arms no switch until its Retry, as any sheet opened on a refusal. */
    @Test
    fun `a voice picked on its refusal arms no switch until the sheet's retry`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(112))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(112, 1)
            harness.downloader.emit(mapOf(DownloadKey("ar.husary", 112) to DownloadState.Failed(DownloadFailure.NO_NETWORK)))

            controller.pickReciter("ar.husary")
            assertEquals(SheetPhase.Failed(DownloadFailure.NO_NETWORK), controller.state.value.sheet?.phase)
            harness.downloader.emit(emptyMap())
            harness.library.put("ar.husary", setOf(112))

            assertEquals(listOf(Triple("ar.alafasy", 112, 1)), harness.player.loads)
        }

    /**
     * A failure with no number (attempt 0): a new attempt that fails the same way is an equal
     * state, and when the Queued between them is not seen, only taking it as news keeps the reader
     * from waiting on nothing. No downloader reports one since Android's finished work is numbered
     * from its work id (WP1b); this is the test of the guard that stays for one that might.
     */
    @Test
    fun `an unnumbered failure on record still opens the sheet when the new attempt fails the same way`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.settings.stored.value = RecitationSettings(autoDownload = true, autoDownloadAsked = true)
            val controller = controller(harness, backgroundScope)
            val key = DownloadKey("ar.alafasy", 112)
            val record = DownloadState.Failed(DownloadFailure.NOT_ENOUGH_SPACE)
            harness.downloader.emit(mapOf(key to record))

            controller.requestPlay(112, 1)
            harness.downloader.emit(mapOf(key to record, DownloadKey("ar.husary", 1) to DownloadState.Queued))

            assertEquals(SheetPhase.Failed(DownloadFailure.NOT_ENOUGH_SPACE), controller.state.value.sheet?.phase)
        }

    /**
     * A refusal the waiting play's surah had, and the copy on its way again after it (here the new
     * attempt behind an unnumbered record shown early): its sheet now shows the bar and its
     * promise, so closing it keeps the play.
     */
    @Test
    fun `a sheet closed once its refused surah is on its way again still plays it when it lands`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.settings.stored.value = RecitationSettings(autoDownload = true, autoDownloadAsked = true)
            val controller = controller(harness, backgroundScope)
            val key = DownloadKey("ar.alafasy", 112)
            val record = DownloadState.Failed(DownloadFailure.NOT_ENOUGH_SPACE)
            harness.downloader.emit(mapOf(key to record))
            controller.requestPlay(112, 1)
            harness.downloader.emit(mapOf(key to record, DownloadKey("ar.husary", 1) to DownloadState.Queued))
            assertEquals(112, controller.state.value.sheet?.surah)

            harness.downloader.emit(mapOf(key to DownloadState.Queued))
            controller.dismissSheet()
            harness.library.put("ar.alafasy", setOf(112))

            assertEquals(listOf(Triple("ar.alafasy", 112, 1)), harness.player.loads)
        }

    // ── WP35: a failure a refusal had hidden ────────────────────────────────────────────

    /**
     * Android lays a refusal at the tap over the failed work an earlier attempt left on record
     * (WP35), and a surah asked for again drops the refusal before its new work shows: the old
     * failure is uncovered for a moment. It answered an earlier ask, so it opens no sheet, and
     * the surah plays when it lands.
     */
    @Test
    fun `an old failure a dropped refusal uncovers opens no sheet`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.settings.stored.value = RecitationSettings(autoDownload = true, autoDownloadAsked = true)
            val controller = controller(harness, backgroundScope)
            val key = DownloadKey("ar.alafasy", 112)
            harness.downloader.emit(mapOf(key to noRoom(-7)))
            controller.requestPlay(112, 1)
            harness.downloader.emit(mapOf(key to DownloadState.Failed(DownloadFailure.NEEDS_WIFI, 3)))
            assertEquals(SheetPhase.Failed(DownloadFailure.NEEDS_WIFI), controller.state.value.sheet?.phase)
            controller.dismissSheet()

            controller.requestPlay(112, 1)
            harness.downloader.emit(mapOf(key to noRoom(-7)))
            assertNull(controller.state.value.sheet)

            harness.downloader.emit(mapOf(key to DownloadState.Queued))
            assertNull(controller.state.value.sheet)
            harness.library.put("ar.alafasy", setOf(112))
            assertEquals(listOf(Triple("ar.alafasy", 112, 1)), harness.player.loads)
        }

    /**
     * The same uncovering (WP35), the old failure and the refusal over it both met with nothing
     * waiting: a whole Quran that ran out of room, then asked for again from Settings in flight
     * mode. The first ask for the surah comes after both, and the old failure showing again as
     * that ask drops the refusal opens no sheet.
     */
    @Test
    fun `a failure seen before any ask and then hidden by a refusal opens no sheet when it shows again`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.settings.stored.value = RecitationSettings(autoDownload = true, autoDownloadAsked = true)
            val controller = controller(harness, backgroundScope)
            val key = DownloadKey("ar.alafasy", 112)
            harness.downloader.emit(mapOf(key to noRoom(-7)))
            harness.downloader.emit(mapOf(key to DownloadState.Failed(DownloadFailure.NEEDS_WIFI, 3)))

            controller.requestPlay(112, 1)
            harness.downloader.emit(mapOf(key to noRoom(-7)))
            assertNull(controller.state.value.sheet)

            harness.downloader.emit(mapOf(key to DownloadState.Queued))
            assertNull(controller.state.value.sheet)
            harness.library.put("ar.alafasy", setOf(112))
            assertEquals(listOf(Triple("ar.alafasy", 112, 1)), harness.player.loads)
        }

    /**
     * Guard (WP35): the old failure passed over, the new attempt failing the same way is news and
     * opens the sheet on it, whether or not its Queued was seen on the way.
     */
    @Test
    fun `a new attempt that fails after the re-ask still opens the sheet`() =
        runTest(UnconfinedTestDispatcher()) {
            for (queuedSeen in listOf(true, false)) {
                val harness = Harness()
                harness.settings.stored.value = RecitationSettings(autoDownload = true, autoDownloadAsked = true)
                val controller = controller(harness, backgroundScope)
                val key = DownloadKey("ar.alafasy", 112)
                harness.downloader.emit(mapOf(key to noRoom(-7)))
                controller.requestPlay(112, 1)
                harness.downloader.emit(mapOf(key to DownloadState.Failed(DownloadFailure.NEEDS_WIFI, 3)))
                controller.dismissSheet()
                controller.requestPlay(112, 1)
                harness.downloader.emit(mapOf(key to noRoom(-7)))

                if (queuedSeen) harness.downloader.emit(mapOf(key to DownloadState.Queued))
                harness.downloader.emit(mapOf(key to noRoom(-9)))

                assertEquals(
                    SheetPhase.Failed(DownloadFailure.NOT_ENOUGH_SPACE),
                    controller.state.value.sheet?.phase,
                    "Queued seen: $queuedSeen",
                )
            }
        }

    // ── WP1b: the sheet's surah first (Q5) ──────────────────────────────────────────────

    /**
     * The whole Quran asked for from a surah's sheet (Q5, 18 Dec 2026): the downloader is told
     * which surah the sheet's play waits for, and fetches it ahead of the rest, so the play waits
     * for one surah rather than for every surah before it.
     */
    @Test
    fun `the whole Quran asked for from a sheet names the sheet's surah first`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(2, 255)

            controller.downloadWholeQuran()

            assertEquals(listOf<Int?>(2), harness.downloader.firstSurahs)
        }

    /** Characterisation: from Settings no sheet is up, and the batch keeps surah order. */
    @Test
    fun `the whole Quran asked for from settings names no surah first`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            val controller = controller(harness, backgroundScope)

            controller.downloadWholeQuran()

            assertEquals(listOf<Int?>(null), harness.downloader.firstSurahs)
        }

    // ── WP1b: a voice picked again while another surah's play waits (WP1 q2) ─────────────

    /**
     * Without asking: Al-Ikhlas heard in Alafasy, Al-Husary picked (its copy on its way), play
     * tapped on Al-Baqarah (the newest ask, which ends the switch), then Al-Husary picked again.
     * That pick is the newest ask now: the switch it asks for is armed again, and Al-Ikhlas
     * changes voice at the ayah being heard when its copy lands.
     */
    @Test
    fun `a voice picked again while a play of another surah waits moves the heard surah when its copy lands`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.settings.stored.value = RecitationSettings(autoDownload = true, autoDownloadAsked = true)
            harness.library.put("ar.alafasy", setOf(112))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(112, 1)
            harness.player.emit(PlaybackState(reciterId = "ar.alafasy", surah = 112, ayah = 3, ayahCount = 4, playing = true))
            controller.pickReciter("ar.husary")
            controller.requestPlay(2, 255)

            controller.pickReciter("ar.husary")
            harness.library.put("ar.husary", setOf(112))

            assertEquals(Triple("ar.husary", 112, 3), harness.player.loads.last())
        }

    /**
     * The trade-off: the play of the other surah gives way to the pick. Its download goes on, but
     * it no longer starts by itself when it lands.
     */
    @Test
    fun `that play of another surah gives way and does not start when its surah lands`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.settings.stored.value = RecitationSettings(autoDownload = true, autoDownloadAsked = true)
            harness.library.put("ar.alafasy", setOf(112))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(112, 1)
            harness.player.emit(PlaybackState(reciterId = "ar.alafasy", surah = 112, ayah = 3, ayahCount = 4, playing = true))
            controller.pickReciter("ar.husary")
            controller.requestPlay(2, 255)

            controller.pickReciter("ar.husary")
            harness.library.put("ar.husary", setOf(2, 112))

            assertTrue(harness.player.loads.none { it.first == "ar.husary" && it.second == 2 }, "${harness.player.loads}")
        }

    /**
     * Asking first: the switch to Al-Husary confirmed on Al-Ikhlas's sheet and the sheet closed,
     * then Al-Baqarah confirmed and closed (which ends the switch), then Al-Husary picked again
     * while its Al-Ikhlas is arriving. The sheet opens on the progress bar saying Alafasy keeps
     * playing until the copy lands, and that promise is armed.
     */
    @Test
    fun `a voice picked again while another surah's play waits arms the switch its running sheet promises`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(112))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(112, 1)
            harness.player.emit(PlaybackState(reciterId = "ar.alafasy", surah = 112, ayah = 3, ayahCount = 4, playing = true))
            controller.pickReciter("ar.husary")
            controller.confirmDownload(allowMobileOnce = false)
            controller.dismissSheet()
            controller.requestPlay(2, 255)
            controller.confirmDownload(allowMobileOnce = false)
            controller.dismissSheet()
            harness.downloader.emit(mapOf(DownloadKey("ar.husary", 112) to DownloadState.Downloading(1L, 10L)))

            controller.openPicker()
            controller.pickReciter("ar.husary")
            val sheet = assertNotNull(controller.state.value.sheet)
            assertEquals(112, sheet.surah)
            assertEquals("ar.alafasy", sheet.playingMeanwhile?.id)
            harness.library.put("ar.husary", setOf(112))

            assertEquals(Triple("ar.husary", 112, 3), harness.player.loads.last())
        }

    /**
     * Guard: a play of the heard surah itself, asked for in the new voice, is no other surah's
     * play. Picked again, it is kept, from the ayah it asked for rather than the one being heard.
     */
    @Test
    fun `a voice picked again keeps a play of the heard surah from the ayah it asked for`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.settings.stored.value = RecitationSettings(autoDownload = true, autoDownloadAsked = true)
            harness.library.put("ar.alafasy", setOf(112))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(112, 1)
            harness.player.emit(PlaybackState(reciterId = "ar.alafasy", surah = 112, ayah = 3, ayahCount = 4, playing = true))
            controller.pickReciter("ar.husary")
            controller.requestPlay(112, 4)

            controller.pickReciter("ar.husary")
            harness.library.put("ar.husary", setOf(112))

            assertEquals(Triple("ar.husary", 112, 4), harness.player.loads.last())
        }

    // ── WP22: a download whose bytes stand still is not moving (R1-1) ───────────────────

    /**
     * An iPhone's background download that loses its network does not fail: it waits, still
     * Downloading at the bytes it had. Counted as moving, it kept a surah queued behind it saying
     * "playback starts as soon as it lands" for the whole outage (R1-1, B24 on the iPhone). Once
     * its bytes have stood still for [WAITING_MS] it no longer counts, and when they move again
     * it does.
     */
    @Test
    fun `a surah queued behind a download whose bytes stand still is said to wait for a connection`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(2, 255)
            val waiting = DownloadKey("ar.alafasy", 2) to DownloadState.Queued
            val frozen = DownloadKey("ar.alafasy", 1)
            val inTurn = SheetPhase.Downloading(0L, 58_538_153L, queued = false)
            val forConnection = SheetPhase.Downloading(0L, 58_538_153L, queued = true)

            harness.downloader.emit(mapOf(waiting, frozen to DownloadState.Downloading(1L, 381_780L)))
            assertEquals(inTurn, controller.state.value.sheet?.phase)
            advanceTimeBy(WAITING_MS - 1)
            assertEquals(inTurn, controller.state.value.sheet?.phase)
            advanceTimeBy(2)
            assertEquals(forConnection, controller.state.value.sheet?.phase)

            // The connection back: the bytes move, and the surah is waiting its turn again.
            harness.downloader.emit(mapOf(waiting, frozen to DownloadState.Downloading(2L, 381_780L)))
            assertEquals(inTurn, controller.state.value.sheet?.phase)
        }

    /**
     * Guard: a slow download is not a stalled one. Bytes that move a little within every
     * [WAITING_MS] keep it moving however long it takes, so the surah behind it never tells the
     * reader to wait for a connection they have.
     */
    @Test
    fun `a download whose bytes keep moving slowly still counts as moving`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(2, 255)
            val waiting = DownloadKey("ar.alafasy", 2) to DownloadState.Queued
            val slow = DownloadKey("ar.alafasy", 1)
            val inTurn = SheetPhase.Downloading(0L, 58_538_153L, queued = false)

            harness.downloader.emit(mapOf(waiting, slow to DownloadState.Downloading(1L, 381_780L)))
            for (bytes in 2L..5L) {
                advanceTimeBy(WAITING_MS - 1)
                assertEquals(inTurn, controller.state.value.sheet?.phase, "after ${bytes - 1} slow steps")
                harness.downloader.emit(mapOf(waiting, slow to DownloadState.Downloading(bytes, 381_780L)))
                assertEquals(inTurn, controller.state.value.sheet?.phase)
            }
        }

    /**
     * The sheet's own download, on an iPhone that has lost its network (WP54): the task waits,
     * still Downloading at the bytes it had, and its own sheet went on promising "playback starts
     * as soon as it lands" for the whole outage, under a bar standing still. Once its bytes have
     * stood still for [WAITING_MS], with nothing else moving, it is waiting for a connection too,
     * as a surah queued behind it is (R1-1); when they move again the promise is back at once.
     */
    @Test
    fun `a surah whose own download stands still is said to wait for a connection`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            val controller = controller(harness, backgroundScope)
            val key = DownloadKey("ar.alafasy", 2)
            controller.requestPlay(2, 255)
            controller.confirmDownload(allowMobileOnce = false)

            harness.downloader.emit(mapOf(key to DownloadState.Downloading(1_000L, 58_538_153L)))
            advanceTimeBy(WAITING_MS - 1)
            assertEquals(SheetPhase.Downloading(1_000L, 58_538_153L, queued = false), controller.state.value.sheet?.phase)
            advanceTimeBy(2)
            assertEquals(SheetPhase.Downloading(1_000L, 58_538_153L, queued = true), controller.state.value.sheet?.phase)

            // The connection back: the bytes move.
            harness.downloader.emit(mapOf(key to DownloadState.Downloading(2_000L, 58_538_153L)))
            assertEquals(SheetPhase.Downloading(2_000L, 58_538_153L, queued = false), controller.state.value.sheet?.phase)
        }

    /**
     * Guard: the sheet's own download standing still while another surah moves is waiting its
     * turn, over a connection that plainly works. iOS reports a surah with a part as Downloading
     * from the moment its task is made, before the session has a slot to start it in.
     */
    @Test
    fun `a surah whose own download stands still while another moves is not said to wait`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            val controller = controller(harness, backgroundScope)
            val own = DownloadKey("ar.alafasy", 2) to DownloadState.Downloading(1_000L, 58_538_153L)
            val other = DownloadKey("ar.alafasy", 1)
            val inTurn = SheetPhase.Downloading(1_000L, 58_538_153L, queued = false)
            controller.requestPlay(2, 255)
            controller.confirmDownload(allowMobileOnce = false)

            harness.downloader.emit(mapOf(own, other to DownloadState.Downloading(1L, 381_780L)))
            for (bytes in 2L..5L) {
                advanceTimeBy(WAITING_MS - 1)
                assertEquals(inTurn, controller.state.value.sheet?.phase, "after ${bytes - 1} steps of the other surah")
                harness.downloader.emit(mapOf(own, other to DownloadState.Downloading(bytes, 381_780L)))
                assertEquals(inTurn, controller.state.value.sheet?.phase)
            }
        }

    // ── WP22: a surah that lands while a tap is being answered (R1-2) ──────────────────

    /**
     * Without asking, a surah tapped in the instant its download commits (R1-2): the tap found it
     * not on the phone, and it landed while the setting was being read. The library said so then,
     * with nothing yet waiting to hear it. It plays at once, it is not fetched again, and no
     * promise is left behind to start it when some other surah lands later.
     */
    @Test
    fun `a surah that lands while the setting is read plays and is not fetched again`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.settings.stored.value = RecitationSettings(autoDownload = true, autoDownloadAsked = true)
            val controller = controller(harness, backgroundScope)
            harness.downloader.emit(mapOf(DownloadKey("ar.alafasy", 2) to DownloadState.Verifying))
            val reading = CompletableDeferred<Unit>()
            harness.settings.readGate = reading

            controller.requestPlay(2, 255)
            harness.library.put("ar.alafasy", setOf(2))
            harness.downloader.emit(emptyMap())
            reading.complete(Unit)

            assertEquals(listOf(Triple("ar.alafasy", 2, 255)), harness.player.loads)
            assertTrue(harness.downloader.enqueued.isEmpty())
            harness.library.put("ar.alafasy", setOf(1, 2))
            assertEquals(1, harness.player.loads.size)
        }

    /**
     * Asking first, the same instant (R1-2): the surah lands while the setting is read, its last
     * moment of verifying still on record. The sheet is not opened over a promise armed for an
     * arrival that has already happened: the surah plays.
     */
    @Test
    fun `a surah that lands while the sheet is decided plays instead of being offered`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            val controller = controller(harness, backgroundScope)
            harness.downloader.emit(mapOf(DownloadKey("ar.alafasy", 2) to DownloadState.Verifying))
            val reading = CompletableDeferred<Unit>()
            harness.settings.readGate = reading

            controller.requestPlay(2, 255)
            harness.library.put("ar.alafasy", setOf(2))
            reading.complete(Unit)
            harness.downloader.emit(emptyMap())

            assertEquals(listOf(Triple("ar.alafasy", 2, 255)), harness.player.loads)
            assertNull(controller.state.value.sheet)
        }

    /**
     * A voice picked from the sheet's row (spec §5.4) whose copy of the sheet's surah lands while
     * the library is being asked about it (R1-2): the answer was "not yet", and the arrival came
     * before the sheet's promise was armed. It plays as the pick goes on, as a copy already there
     * does.
     */
    @Test
    fun `a voice picked from the sheet's row whose copy lands as it is asked about plays it`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(112))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(112, 1)
            controller.requestPlay(2, 255)
            harness.downloader.emit(mapOf(DownloadKey("ar.husary", 2) to DownloadState.Verifying))
            controller.openPicker()
            val answering = harness.library.holdRead()

            controller.pickReciter("ar.husary")
            harness.library.put("ar.husary", setOf(2))
            answering.complete(Unit)
            harness.downloader.emit(emptyMap())

            assertEquals(Triple("ar.husary", 2, 255), harness.player.loads.last())
            assertNull(controller.state.value.sheet)
        }

    /**
     * Without asking, a voice picked for the surah being heard whose copy lands while the library
     * is being asked about it (R1-2): the answer was "not yet", and by the time the pick went on
     * the copy was on the phone and gone from the downloader. The switch is made at once, at the
     * ayah being heard, and the copy is not fetched again.
     */
    @Test
    fun `a voice switch whose copy lands as it is asked about is made at once and not fetched again`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.settings.stored.value = RecitationSettings(autoDownload = true, autoDownloadAsked = true)
            harness.library.put("ar.alafasy", setOf(112))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(112, 1)
            harness.player.emit(PlaybackState(reciterId = "ar.alafasy", surah = 112, ayah = 3, ayahCount = 4, playing = true))
            harness.downloader.emit(mapOf(DownloadKey("ar.husary", 112) to DownloadState.Verifying))
            val answering = harness.library.holdRead()

            controller.pickReciter("ar.husary")
            harness.library.put("ar.husary", setOf(112))
            harness.downloader.emit(emptyMap())
            answering.complete(Unit)

            assertEquals(Triple("ar.husary", 112, 3), harness.player.loads.last())
            assertTrue(harness.downloader.enqueued.isEmpty())
        }

    /**
     * Guard for that second question (R1-2): the switch armed for a copy on its way, and the copy
     * landing while the library is asked again. The library's collector makes the switch, and the
     * pick, answered "not yet", neither arms it again nor fetches the copy a second time.
     */
    @Test
    fun `a voice switch made while the library is asked again is not fetched a second time`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.settings.stored.value = RecitationSettings(autoDownload = true, autoDownloadAsked = true)
            harness.library.put("ar.alafasy", setOf(112))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(112, 1)
            harness.player.emit(PlaybackState(reciterId = "ar.alafasy", surah = 112, ayah = 3, ayahCount = 4, playing = true))
            harness.downloader.emit(mapOf(DownloadKey("ar.husary", 112) to DownloadState.Downloading(1L, 112_778L)))
            val reading = CompletableDeferred<Unit>()
            harness.settings.readGate = reading

            controller.pickReciter("ar.husary")
            val answering = harness.library.holdRead()
            reading.complete(Unit)
            harness.library.put("ar.husary", setOf(112))
            harness.downloader.emit(emptyMap())
            answering.complete(Unit)

            assertEquals(listOf(Triple("ar.husary", 112, 3)), harness.player.loads.filter { it.first == "ar.husary" })
            assertTrue(harness.downloader.enqueued.isEmpty())
        }

    /**
     * Guard (R1-2): the same switch, its copy landing while the library is asked again, and the
     * answer has it. The library's collector has made the switch already, and the pick does not
     * make it a second time.
     */
    @Test
    fun `a voice switch made while the library is asked again is not made a second time`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.settings.stored.value = RecitationSettings(autoDownload = true, autoDownloadAsked = true)
            harness.library.put("ar.alafasy", setOf(112))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(112, 1)
            harness.player.emit(PlaybackState(reciterId = "ar.alafasy", surah = 112, ayah = 3, ayahCount = 4, playing = true))
            harness.downloader.emit(mapOf(DownloadKey("ar.husary", 112) to DownloadState.Downloading(1L, 112_778L)))
            val reading = CompletableDeferred<Unit>()
            harness.settings.readGate = reading

            controller.pickReciter("ar.husary")
            val answering = harness.library.holdRead(answerLate = true)
            reading.complete(Unit)
            harness.library.put("ar.husary", setOf(112))
            harness.downloader.emit(emptyMap())
            answering.complete(Unit)

            assertEquals(listOf(Triple("ar.husary", 112, 3)), harness.player.loads.filter { it.first == "ar.husary" })
            assertTrue(harness.downloader.enqueued.isEmpty())
        }

    /**
     * Guard (R1-2): a voice picked from the sheet's row, the sheet's promise armed for its copy,
     * and the copy landing while the library is asked again, the answer having it. The library's
     * collector has played the surah already, and the pick does not start it a second time.
     */
    @Test
    fun `a sheet's surah played while the library is asked again is not started a second time`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(112))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(112, 1)
            controller.requestPlay(2, 255)
            harness.downloader.emit(mapOf(DownloadKey("ar.husary", 2) to DownloadState.Verifying))
            controller.openPicker()
            val answering = harness.library.holdRead(after = 1, answerLate = true)

            controller.pickReciter("ar.husary")
            harness.library.put("ar.husary", setOf(2))
            harness.downloader.emit(emptyMap())
            answering.complete(Unit)

            assertEquals(listOf(Triple("ar.husary", 2, 255)), harness.player.loads.filter { it.first == "ar.husary" })
            assertNull(controller.state.value.sheet)
        }

    // ── WP35: the next surah landing while the setting is read (WP22's F1) ─────────────

    /**
     * Without asking, the next surah landing in the instant the one before it plays out (R1-2's
     * shape, in the move on): it was not on the phone when the surah ended, and it landed while
     * the setting was being read. It plays on after the breath, as it would have a moment earlier:
     * it is not fetched again, and no promise is left behind to start it when some other surah
     * lands later.
     */
    @Test
    fun `a next surah that lands while the setting is read plays on and is not fetched again`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.settings.stored.value = RecitationSettings(autoDownload = true, autoDownloadAsked = true)
            harness.library.put("ar.alafasy", setOf(1))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(1, 1)
            harness.downloader.emit(mapOf(DownloadKey("ar.alafasy", 2) to DownloadState.Verifying))
            val reading = CompletableDeferred<Unit>()
            harness.settings.readGate = reading

            harness.player.playOut()
            harness.library.put("ar.alafasy", setOf(1, 2))
            harness.downloader.emit(emptyMap())
            reading.complete(Unit)
            advanceTimeBy(SURAH_BREATH_MS + 1)

            assertEquals(listOf(Triple("ar.alafasy", 1, 1), Triple("ar.alafasy", 2, 1)), harness.player.loads)
            assertTrue(harness.downloader.enqueued.isEmpty())
            assertEquals(0, harness.player.stops)
            harness.library.put("ar.alafasy", setOf(1, 2, 112))
            assertEquals(2, harness.player.loads.size)
        }

    /**
     * The same instant with downloads on request: the next surah is on the phone by the time the
     * move on is decided, so it plays on, as a tap on Next would play it, rather than the
     * recitation ending.
     */
    @Test
    fun `with downloads on request a next surah that lands while the setting is read still plays on`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = Harness()
            harness.library.put("ar.alafasy", setOf(1))
            val controller = controller(harness, backgroundScope)
            controller.requestPlay(1, 1)
            val reading = CompletableDeferred<Unit>()
            harness.settings.readGate = reading

            harness.player.playOut()
            harness.library.put("ar.alafasy", setOf(1, 2))
            reading.complete(Unit)
            advanceTimeBy(SURAH_BREATH_MS + 1)

            assertEquals(listOf(Triple("ar.alafasy", 1, 1), Triple("ar.alafasy", 2, 1)), harness.player.loads)
            assertEquals(0, harness.player.stops)
        }
}

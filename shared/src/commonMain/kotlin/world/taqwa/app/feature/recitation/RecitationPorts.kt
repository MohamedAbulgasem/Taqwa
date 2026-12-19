package world.taqwa.app.feature.recitation

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import world.taqwa.app.audio.ClipPlayer
import world.taqwa.app.quran.ReadingSettings
import world.taqwa.app.recitation.RecitationLibrary
import world.taqwa.app.recitation.RecitationSettings
import world.taqwa.app.settings.SettingsRepository
import world.taqwa.app.recitation.DownloadKey
import world.taqwa.app.recitation.DownloadState
import world.taqwa.app.recitation.NowPlayingText
import world.taqwa.app.recitation.PlaybackState
import world.taqwa.app.recitation.Reciter
import world.taqwa.app.recitation.RecitationPlayer
import world.taqwa.app.recitation.SpeechVoices
import world.taqwa.app.recitation.SpokenTranslation
import world.taqwa.app.recitation.SurahDownloader
import world.taqwa.app.recitation.SurahSkip
import world.taqwa.app.recitation.VoiceStatus

/**
 * The two seams [RecitationController] is written against.
 *
 * [RecitationPlayer] and [SurahDownloader] are `expect class`es: they exist only once per target,
 * they cannot be subclassed and their constructors reach for a `MediaSessionService` and for
 * WorkManager. A controller that named them directly could not be driven from
 * `:shared:testAndroidHostTest` at all — and the controller is *only* decisions, which is precisely
 * the layer worth testing. So the decisions are written against these two interfaces and the real
 * classes are adapted into them at the one place the graph is built.
 *
 * They are deliberately the same methods with the same names: this is an adapter, not a
 * redesign, and anything the controller wants that is not here belongs on the class itself.
 */
interface PlayerPort {
    val state: StateFlow<PlaybackState>

    /** The lock screen's previous/next, which move by surah (spec §15.1). */
    val skips: Flow<SurahSkip>

    /** A surah that has played out, held by the player for the decision (spec §16.1). */
    val surahEnds: Flow<Int>

    /**
     * The player's session ended by the system on its own (WP60). See [RecitationPlayer.sessionEnds].
     * Never by default, so a player whose session ends only by the app's own stop (a test's, say)
     * need not say so.
     */
    val sessionEnds: Flow<Unit> get() = emptyFlow()

    /** [ayahs] limits the queue to an adhkar page's passage (adhkar spec §3.5); null is the whole surah. */
    suspend fun load(
        reciter: Reciter,
        surah: Int,
        startAyah: Int,
        text: NowPlayingText,
        speech: SpokenTranslation?,
        ayahs: List<Int>? = null,
    )
    fun setSpeech(speech: SpokenTranslation?)
    fun play()
    fun pause()
    fun toggle()
    fun seekToAyah(n: Int)
    fun seekToSurahTime(positionMs: Long)

    /** A screen reader's swipe on the bar's line (accessibility round 2, spec §3). See [RecitationPlayer.seekToMinute]. */
    fun seekToMinute(minute: Int, forward: Boolean)
    fun next()
    fun previous()

    /**
     * The ended surah ([surahEnds]) held until a [load] or a [stop]. See [RecitationPlayer.keepHolding].
     * Nothing by default, so a player that keeps no hold of its own (a test's, say) need not say so.
     */
    fun keepHolding() {}
    fun stop()
}

/**
 * What the controller asks the library: which surahs of a reciter are on the phone. Two methods
 * of [RecitationLibrary]'s dozen — everything else it does (committing, deleting, reconciling)
 * belongs to the downloader and to app start-up, not to the reader's surface.
 */
interface LibraryPort {
    fun downloaded(reciterId: String): Flow<Set<Int>>
    suspend fun isDownloaded(reciterId: String, surah: Int): Boolean

    /** Counted off the disk, for the Downloads screen (spec §5.6). See [RecitationLibrary.bytesUsed]. */
    suspend fun bytesUsed(reciterId: String): Long
    suspend fun bytesUsedTotal(): Long

    /** The Downloads screen's two deletes. Committing and reconciling stay off this seam: they
     * belong to the downloader and to app start-up, not to anything a reader taps. */
    suspend fun delete(reciterId: String, surah: Int)
    suspend fun deleteReciter(reciterId: String)
}

/** The two settings the surface reads and writes: which voice, and whether mobile data is
 * allowed. Deliberately not the whole [world.taqwa.app.settings.SettingsRepository]. */
interface RecitationSettingsPort {
    val settings: Flow<RecitationSettings>
    suspend fun setReciter(id: String)
    suspend fun setDownloadOnMobileData(value: Boolean)
    suspend fun setAutoDownload(value: Boolean)
    suspend fun setReadAloud(value: Boolean)
}

/** The picker's fifteen-second audition. [onEnd] fires when the clip plays out, not on [stop]. */
interface ClipPort {
    fun play(bytes: ByteArray, onEnd: () -> Unit)

    /**
     * [play], for the adhkar's clips too, with the phone's own cuts told apart (WP39): instead of
     * [onEnd], [onInterrupted] fires when the phone took the audio from the clip (another app's
     * sound, the headphones pulled out, a call) and the clip has already been stopped. Whoever
     * paused a recitation for the clip leaves it paused: the phone, not the reader, has just made
     * the room quiet, or loud, again.
     *
     * By default every end comes through [onEnd], as it always has, so an implementer that cannot
     * tell the two apart need not say anything new.
     */
    fun play(bytes: ByteArray, onInterrupted: () -> Unit, onEnd: () -> Unit) = play(bytes, onEnd)

    fun stop()
}

interface DownloaderPort {
    val states: StateFlow<Map<DownloadKey, DownloadState>>
    fun enqueue(key: DownloadKey, allowMobileOnce: Boolean)
    fun cancel(key: DownloadKey)
    suspend fun retry(key: DownloadKey)

    /**
     * Whether [key]'s surah would fit on the phone now, by the rule a download's own check applies
     * (WP54): asked when a sheet opens over a refusal for room, which stays on record after room
     * has been freed. Asks no network and changes nothing. By default it never would, which keeps
     * the refusal's sentence, so an implementer that cannot tell need not say anything new.
     */
    suspend fun fits(key: DownloadKey): Boolean = false

    /**
     * "Download the whole Quran for this reciter" (spec §12.8) and the Cancel beside it.
     * [firstSurah] is the surah whose sheet asked, fetched ahead of the rest, or null.
     */
    fun enqueueReciter(reciterId: String, allowMobileOnce: Boolean, firstSurah: Int?)
    fun cancelReciter(reciterId: String)
}

fun RecitationLibrary.asPort(): LibraryPort = object : LibraryPort {
    override fun downloaded(reciterId: String): Flow<Set<Int>> = this@asPort.downloaded(reciterId)
    override suspend fun isDownloaded(reciterId: String, surah: Int): Boolean =
        this@asPort.isDownloaded(reciterId, surah)
    override suspend fun bytesUsed(reciterId: String): Long = this@asPort.bytesUsed(reciterId)
    override suspend fun bytesUsedTotal(): Long = this@asPort.bytesUsedTotal()
    override suspend fun delete(reciterId: String, surah: Int) = this@asPort.delete(reciterId, surah)
    override suspend fun deleteReciter(reciterId: String) = this@asPort.deleteReciter(reciterId)
}

fun SettingsRepository.asRecitationPort(): RecitationSettingsPort = object : RecitationSettingsPort {
    override val settings: Flow<RecitationSettings> get() = recitationSettings
    override suspend fun setReciter(id: String) = setRecitationReciter(id)
    override suspend fun setDownloadOnMobileData(value: Boolean) = setRecitationMobileData(value)
    override suspend fun setAutoDownload(value: Boolean) = setRecitationAutoDownload(value)
    override suspend fun setReadAloud(value: Boolean) = setRecitationReadAloud(value)
}

fun ClipPlayer.asPort(): ClipPort = object : ClipPort {
    override fun play(bytes: ByteArray, onEnd: () -> Unit) = this@asPort.play(bytes, onEnd)
    override fun play(bytes: ByteArray, onInterrupted: () -> Unit, onEnd: () -> Unit) =
        this@asPort.play(bytes, onInterrupted, onEnd)
    override fun stop() = this@asPort.stop()
}

fun RecitationPlayer.asPort(): PlayerPort = object : PlayerPort {
    override val state: StateFlow<PlaybackState> get() = this@asPort.state
    override val skips: Flow<SurahSkip> get() = this@asPort.skips
    override val surahEnds: Flow<Int> get() = this@asPort.surahEnds
    override val sessionEnds: Flow<Unit> get() = this@asPort.sessionEnds
    override suspend fun load(
        reciter: Reciter,
        surah: Int,
        startAyah: Int,
        text: NowPlayingText,
        speech: SpokenTranslation?,
        ayahs: List<Int>?,
    ) = this@asPort.load(reciter, surah, startAyah, text, speech, ayahs)
    override fun setSpeech(speech: SpokenTranslation?) = this@asPort.setSpeech(speech)
    override fun play() = this@asPort.play()
    override fun pause() = this@asPort.pause()
    override fun toggle() = this@asPort.toggle()
    override fun seekToAyah(n: Int) = this@asPort.seekToAyah(n)
    override fun seekToSurahTime(positionMs: Long) = this@asPort.seekToSurahTime(positionMs)
    override fun seekToMinute(minute: Int, forward: Boolean) = this@asPort.seekToMinute(minute, forward)
    override fun next() = this@asPort.next()
    override fun previous() = this@asPort.previous()
    override fun keepHolding() = this@asPort.keepHolding()
    override fun stop() = this@asPort.stop()
}

fun SurahDownloader.asPort(): DownloaderPort = object : DownloaderPort {
    override val states: StateFlow<Map<DownloadKey, DownloadState>> get() = this@asPort.states
    override fun enqueue(key: DownloadKey, allowMobileOnce: Boolean) = this@asPort.enqueue(key, allowMobileOnce)
    override fun cancel(key: DownloadKey) = this@asPort.cancel(key)
    override suspend fun retry(key: DownloadKey) = this@asPort.retry(key)
    override suspend fun fits(key: DownloadKey): Boolean = this@asPort.fits(key)
    override fun enqueueReciter(reciterId: String, allowMobileOnce: Boolean, firstSurah: Int?) =
        this@asPort.enqueueReciter(reciterId, allowMobileOnce, firstSurah)
    override fun cancelReciter(reciterId: String) = this@asPort.cancelReciter(reciterId)
}

/**
 * What read-aloud asks outside the recitation: which translation the reader shows, and what the
 * phone's voices can do (read-aloud spec §4, §5.4).
 */
interface ReadAloudPort {
    /** `ReadingSettings.translationId` under UI language [languageTag]. */
    fun translationId(languageTag: String): Flow<String>
    suspend fun status(language: String): VoiceStatus
    fun installVoice(engine: String)
}

/** No voices at all: the switch never shows. The default, so tests and previews need nothing. */
object NoReadAloud : ReadAloudPort {
    override fun translationId(languageTag: String): Flow<String> = flowOf(ReadingSettings.NO_TRANSLATION)
    override suspend fun status(language: String): VoiceStatus = VoiceStatus.Unsupported
    override fun installVoice(engine: String) = Unit
}

fun readAloudPort(settings: SettingsRepository, voices: SpeechVoices): ReadAloudPort = object : ReadAloudPort {
    override fun translationId(languageTag: String): Flow<String> =
        settings.readingSettings(languageTag).map { it.translationId }.distinctUntilChanged()
    override suspend fun status(language: String): VoiceStatus = voices.status(language)
    override fun installVoice(engine: String) = voices.installVoice(engine)
}

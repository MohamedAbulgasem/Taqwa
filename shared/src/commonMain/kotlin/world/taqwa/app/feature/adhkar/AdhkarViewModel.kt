package world.taqwa.app.feature.adhkar

import androidx.compose.ui.text.AnnotatedString
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import world.taqwa.app.adhkar.AdhkarItem
import world.taqwa.app.adhkar.AdhkarKind
import world.taqwa.app.adhkar.AdhkarPhase
import world.taqwa.app.adhkar.AdhkarProgress
import world.taqwa.app.adhkar.AdhkarSet
import world.taqwa.app.adhkar.AdhkarText
import world.taqwa.app.adhkar.AdhkarWindows
import world.taqwa.app.adhkar.QuranPrefix
import world.taqwa.app.adhkar.pagesFor
import world.taqwa.app.domain.DayPrayerTimes
import world.taqwa.app.domain.GeoLocation
import world.taqwa.app.domain.Prayer
import world.taqwa.app.domain.PrayerSettings
import world.taqwa.app.feature.prayer.formatClock
import world.taqwa.app.feature.quran.spokenPassage
import world.taqwa.app.i18n.PlatformFormat
import world.taqwa.app.i18n.UiLanguage
import world.taqwa.app.i18n.lineSeparator
import world.taqwa.app.prayer.PrayerTimesEngine
import world.taqwa.app.qibla.Haptics
import world.taqwa.app.quran.PassageTranslation
import world.taqwa.app.quran.QuranSource
import world.taqwa.app.quran.ReadingSettings
import world.taqwa.app.quran.Surah
import world.taqwa.app.quran.TranslationInfo
import world.taqwa.app.quran.displayName
import world.taqwa.app.quran.textAfter
import world.taqwa.app.settings.AdhkarStore
import world.taqwa.app.settings.SettingsRepository
import world.taqwa.app.tasbeeh.Dhikr
import world.taqwa.app.tasbeeh.DhikrPart
import world.taqwa.app.tasbeeh.TapEvent
import world.taqwa.app.tasbeeh.TasbeehEngine
import world.taqwa.app.tasbeeh.TasbeehPreset
import world.taqwa.app.tasbeeh.TasbeehState
import kotlin.time.Instant

/**
 * A Quran page's text, read from `quran.db` by reference (spec §3.5): the catalogue carries none
 * of it.
 *
 * @property prefix what is recited before the passage — the istiʿadhah before Ayat al-Kursi (the
 * catalogue's own wording, drawn in the OS face), the basmala before each of the Quls (Al-Fatiha's
 * first ayah, drawn in the Hafs face). Which of the two it is, is the item's [QuranPrefix].
 * @property lines each ayah's Uthmani text and its number, for the roundel.
 * @property translation the reader's chosen translation of the passage, its ayahs joined with a
 * space; null when the reader reads without one.
 * @property translationLanguage [translation]'s own language, which decides its direction — not the
 * interface's: an English interface may read the Urdu translation.
 * @property followedBy what is read straight after the passage's last ayah in the Quran — the next
 * ayah, or at a surah's end the next basmala — which that ayah's drawing needs (HafsSpelling R4), so
 * it draws here exactly as in the reader.
 * @property surah the passage's surah, which with each line's number is that ayah's place in the
 * Quran, for its drawing (HafsSpelling's table).
 * @property spokenTranslation what a screen reader is given of [translation], as the reader's cards
 * speak it ([spokenPassage]): without the Quran's own words. Null says nothing, never [translation].
 * @property surahName [surah] as the interface names it, which a screen reader is given for the
 * passage; null leaves it the page's reference line.
 */
data class QuranPageText(
    val prefix: String?,
    val lines: List<Pair<String, Int?>>,
    val translation: String?,
    val translationLanguage: String = "en",
    val followedBy: String? = null,
    val surah: Int,
    val spokenTranslation: AnnotatedString? = null,
    val surahName: String? = null,
)

/**
 * What a Quran page's speaker plays (spec §3.5): [ayahs] of [surah], in reading order — Ayat
 * al-Kursi alone, or a short surah from its first ayah to its last ([wholeSurah]).
 */
data class RecitedPassage(val surah: Int, val ayahs: List<Int>, val wholeSurah: Boolean) {
    /**
     * The lock screen's second line: "Al-Baqarah · 2:255", "Al-Ikhlas · 112" — the surah as the
     * reader names it ([surahName], empty until it has been read, when the reference stands alone)
     * and the numbers in the interface's digits, with the format's separator between them
     * ([lineSeparator]: the bar beside Eastern Arabic digits).
     */
    fun subtitle(surahName: String, format: PlatformFormat): String {
        val number = format.localizedDigits(surah)
        val reference = when {
            wholeSurah -> number
            ayahs.size == 1 -> "$number:${format.localizedDigits(ayahs.single())}"
            else -> "$number:${format.localizedDigits(ayahs.first())}–${format.localizedDigits(ayahs.last())}"
        }
        return if (surahName.isEmpty()) reference else "$surahName${format.lineSeparator()}$reference"
    }
}

/**
 * The passage this page's speaker plays, or null for a page with nothing to play: a du'a, or a
 * whole surah whose ayahs did not load. A single ayah is the item's own reference; a whole surah
 * is the ayahs the page shows, which are the ones `quran.db` has.
 */
val AdhkarPageUi.recited: RecitedPassage?
    get() {
        val ref = item.quran ?: return null
        val ayahs = ref.ayah?.let { listOf(it) } ?: quran?.lines?.mapNotNull { it.second }.orEmpty()
        return if (ayahs.isEmpty()) null else RecitedPassage(ref.surah, ayahs, wholeSurah = ref.ayah == null)
    }

/**
 * One page of the pager: the item and everything the page draws, already chosen for the set and
 * the language. [count] is clamped to [target] — a stored count above it reads as done, never as
 * "5 of 3" ([AdhkarProgress.decode] does not clamp).
 *
 * [arabic] is null for a Quran page, whose text is [quran]'s; [translation] is the du'a's own in
 * the interface language, null where the build has no file for it.
 */
data class AdhkarPageUi(
    val item: AdhkarItem,
    val arabic: String?,
    val transliteration: String?,
    val translation: String?,
    val quran: QuranPageText?,
    val count: Int,
    val target: Int,
    val done: Boolean,
)

/**
 * Everything the adhkar screen draws.
 *
 * @property until when [phase] ends, already a clock time in the location's zone and the clock
 * setting's form ("6:12", "6:12 pm"); null outside the set's window.
 * @property currentPage the page on screen; `pages.size` is the done page after the last one. A
 * set opened with every page counted opens there (spec §3.1).
 * @property completed the pages counted to their target — counted, never visited (spec §3.3).
 * @property loaded false until a location and the set's pages are in; the screen then shows its
 * title and nothing else.
 * @property opensAt while the counts on screen are a free read — the set was opened before its
 * opening prayer (spec §3.3), and no tap since that prayer has made them the day's — the clock time
 * the set opens at, in the same form as [until]; null otherwise. The header says it in place of the
 * phase, and the done page in place of "done".
 * @property transliteration whether the du'a lines show their transliteration (under a Latin
 * interface): the adhkar's own switch, [AdhkarStore.transliteration], never the reader's.
 */
data class AdhkarUiState(
    val set: AdhkarSet = AdhkarSet.MORNING,
    val phase: AdhkarPhase = AdhkarPhase.NONE,
    val until: String? = null,
    val pages: List<AdhkarPageUi> = emptyList(),
    val currentPage: Int = 0,
    val completed: Int = 0,
    val showTranslation: Boolean = true,
    val arabicSizeSp: Int = ReadingSettings().arabicSizeSp,
    val transliteration: Boolean = false,
    val loaded: Boolean = false,
    val opensAt: String? = null,
) {
    /**
     * The reading sheet's preview line (spec §3.6): the first [PREVIEW_WORDS] words of the du'a on
     * screen, all of it when it is shorter, joined by single spaces whatever whitespace separated
     * them. A Quran page and the done page have no du'a of their own — the Quran is drawn in another
     * face, and the preview is the du'a face's — so the set's first du'a stands in. Empty until the
     * pages are in.
     */
    val readingPreview: String
        get() {
            val arabic = pages.getOrNull(currentPage)?.arabic ?: pages.firstNotNullOfOrNull { it.arabic } ?: return ""
            return arabic.split(WHITESPACE).filter { it.isNotEmpty() }.take(PREVIEW_WORDS).joinToString(" ")
        }

    private companion object {
        const val PREVIEW_WORDS = 6
        val WHITESPACE = Regex("""\s+""")
    }
}

/**
 * The adhkar session (spec §3): which set, which page, and what a tap does.
 *
 * **One day, decided once.** Each load asks [AdhkarWindows.dayFor] for the day the adhkar are read
 * against and hands that same [DayPrayerTimes] to [AdhkarWindows.setFor], [AdhkarWindows.windowFor]
 * and [AdhkarWindows.dateKey]. Before Fajr that is yesterday's: the evening set opened at 00:30 is
 * last evening's, keyed by last evening's Asr, still in its make-up window.
 *
 * **Every tap is written at once** (spec §3.3), not debounced as the tasbeeh's is: a set is a few
 * dozen taps spread over minutes, not a hundred in a burst, and a page counted is a page that must
 * still be counted when the app comes back. Each write is a snapshot taken at the tap, started
 * before the tap returns ([CoroutineStart.UNDISPATCHED]) and finished even if the screen leaves
 * ([NonCancellable]), one at a time in tap order behind [writes] — so a later tap's snapshot can
 * never be overtaken by an earlier one, and a load that reads the store waits for the writes ahead
 * of it.
 *
 * **The daily istighfar** is one counter for both sets ([AdhkarStore.istighfar]), kept by the same
 * day as the sets: [AdhkarWindows.dayFor]'s day, the local date of its Fajr. Between midnight and
 * Fajr the evening set and its istighfar page are last evening's together; keyed by the calendar,
 * "14 of 15" at 00:30 would open on an istighfar page back at 0. Its slot in a set's own list is
 * written as 0: the count lives in the one place, and a set read without it would otherwise carry
 * a stale copy.
 *
 * **Haptics.** A count is the light tick; a page said in full is a part of the session, the double
 * pulse; the last undone page completing is the session done, the firm one, once.
 *
 * **A set counts from its opening prayer** (spec §3.3): the morning from Fajr, the evening from
 * Asr ([AdhkarWindows.isOpen]). Opened before that — in practice the evening, between Fajr and Asr
 * — the set is a free read: the pager, the counting, the ring, the advance and the haptics all work,
 * but nothing of the set is written and nothing is reported, so its reminder stands, and the screen
 * says when the set opens ([AdhkarUiState.opensAt]). The free read lives in this load alone:
 * leaving, switching sets or a rebuilt view model starts it again from the first page. The
 * istighfar is the day's count, not the set's, and is written as on any day.
 *
 * **A set said in full** is reported once, by the tap that completes its last undone page, to
 * [onSetCompleted] with the set's own date (that Fajr's, that Asr's; last evening's between
 * midnight and Fajr): the route marks it done and withdraws the day's reminder for it (spec §5).
 * Opening a finished set, the done page, and a free read report nothing. Like a count, the report
 * is started before the tap returns and finished even if the screen leaves.
 *
 * Failures are swallowed rather than allowed to take the process down — a full disk loses a count,
 * not the app — as [world.taqwa.app.feature.tasbeeh.TasbeehViewModel] does. [scope] is the screen's;
 * leaving the screen cancels everything but a write already under way.
 */
class AdhkarViewModel(
    private val catalogue: suspend () -> List<AdhkarItem>,
    private val textFor: suspend (String) -> AdhkarText?,
    private val quran: QuranSource,
    private val store: AdhkarStore,
    private val settings: SettingsRepository,
    private val engine: PrayerTimesEngine,
    private val haptics: Haptics,
    private val now: () -> Instant,
    private val format: PlatformFormat,
    private val language: String,
    scope: CoroutineScope,
    private val onSetCompleted: suspend (AdhkarSet, LocalDate) -> Unit,
) {
    private val _state = MutableStateFlow(AdhkarUiState())
    val state: StateFlow<AdhkarUiState> = _state.asStateFlow()

    /**
     * A child of [scope] whose coroutines fail alone and quietly: a failed write must not cancel
     * the settings watch, and nothing here is worth a crash.
     */
    private val work = CoroutineScope(
        scope.coroutineContext + SupervisorJob(scope.coroutineContext[Job]) + CoroutineExceptionHandler { _, _ -> },
    )

    /**
     * What the pages on screen were loaded against. Null while a load is under way and when there
     * is no location: a tap then does nothing, so a tap can never be counted against a set that is
     * about to be replaced by what the store held a moment before it.
     *
     * [freeRead] is true while the counts on screen are not the day's: the set was loaded before it
     * opened, and no tap since its opening has carried them over. It belongs to the load, so a new
     * load starts it again.
     */
    private class Session(
        val set: AdhkarSet,
        val location: GeoLocation,
        val zone: TimeZone,
        val prayerSettings: PrayerSettings,
        val day: DayPrayerTimes,
        val dateKey: LocalDate,
        val istighfarDate: LocalDate,
        var freeRead: Boolean,
    )

    private var session: Session? = null
    private var openJob: Job? = null
    private var advanceJob: Job? = null
    private var watchJob: Job? = null
    private val writes = Mutex()

    // Read once per screen: the catalogue and the language's translations do not change under it.
    private var items: List<AdhkarItem>? = null
    private var text: AdhkarText? = null
    private var textRead = false
    private var basmala: String? = null
    private var surahs: List<Surah>? = null

    /** Opens [set], or the set the half day is in when it is null (spec §2.3). */
    fun open(set: AdhkarSet?) {
        watchReading()
        advanceJob?.cancel()
        openJob?.cancel()
        session = null
        // A set asked for by name is named in the header from the first frame, not after the load.
        if (set != null && !_state.value.loaded) _state.update { it.copy(set = set) }
        openJob = work.launch { load(set) }
    }

    /** Stops everything but a write already under way; the route calls it when it drops this one. */
    fun close() {
        work.cancel()
    }

    /** The segmented control. Switching never touches progress; each set keeps its own. */
    fun selectSet(set: AdhkarSet) {
        val current = _state.value
        if (current.loaded && current.set == set && session != null) return
        open(set)
    }

    /** The pager settled on [page]. Visiting is not counting: nothing is marked done by this. */
    fun goTo(page: Int) {
        _state.update { s -> if (!s.loaded) s else s.copy(currentPage = page.coerceIn(0, s.pages.size)) }
    }

    /**
     * Counts the page on screen. A page is a one-part [TasbeehPreset]; [TasbeehEngine.tap] decides
     * what the tap meant, and a completed page waits [ADVANCE_DELAY_MS] and moves to the next undone
     * one. A completed page, the done page and a screen still loading do nothing.
     *
     * Whether the set has opened is asked here, at each tap (spec §3.3). Before its opening prayer
     * the tap counts on screen alone; the first tap after it makes the read the day's, writing every
     * count on screen — those made before the opening too — and from then on each tap is the day's
     * as always, whatever the clock says later. A read finished before the opening has no tap left
     * to carry it over, so it stays a free read; opened again, the set starts as the day's from its
     * first page.
     */
    fun tap() {
        val session = session ?: return
        val current = _state.value
        if (!current.loaded || current.set != session.set) return
        val index = current.currentPage
        val page = current.pages.getOrNull(index) ?: return
        if (page.done) return
        val id = page.item.id
        val preset = TasbeehPreset(id, listOf(DhikrPart(Dhikr(id, page.arabic ?: ""), page.target)))
        val (next, event) = TasbeehEngine.tap(TasbeehState(id, page.count, 1), preset)
        val counted = page.copy(count = next.count, done = next.count >= page.target)
        val pages = current.pages.toMutableList().also { it[index] = counted }
        when {
            event != TapEvent.SetComplete -> haptics.count()
            pages.all { it.done } -> haptics.setComplete()
            else -> haptics.partComplete()
        }
        // Latched: once the read is the day's — loaded open, or carried over — it stays the day's,
        // even if the phone's clock is then set back before the opening.
        val open = !session.freeRead || AdhkarWindows.isOpen(session.set, now(), session.day)
        // The tap that carries a free read over writes the set's whole list, even on the istighfar
        // page, whose own taps otherwise write the daily counter alone.
        val carriesOver = open && session.freeRead
        if (open) session.freeRead = false
        _state.value = current.copy(
            pages = pages,
            completed = pages.count { it.done },
            opensAt = if (session.freeRead) current.opensAt else null,
        )
        persist(session, counted, pages, keepSet = open && (carriesOver || !counted.item.countDaily))
        if (open && event == TapEvent.SetComplete && pages.all { it.done }) completed(session)
        if (counted.done) advanceFrom(index, session)
    }

    /** The Adhkar translation switch (spec §3.6); the state follows the store. */
    fun setTranslation(on: Boolean) {
        work.launch { store.setTranslation(on) }
    }

    /**
     * The du'a lines' transliteration switch, the adhkar's own since the Malaysia rule split it from
     * the reader's ([AdhkarStore.transliteration]); the state follows the store.
     */
    fun setTransliteration(on: Boolean) {
        work.launch { store.setTransliteration(on) }
    }

    /**
     * Once a minute while the screen is in front: the phase and its time move with the clock. The
     * set on screen stays the one that was opened. When the day the set is kept under has moved on
     * — the screen left open across Fajr, the one boundary the sets and the istighfar share;
     * midnight is not one — the set is opened afresh, since the counts on screen belong to a date
     * that is over. A free read is left as it is when its set opens: only a tap carries it over
     * (see [tap]), so a read finished before the opening never becomes the day's by the clock.
     */
    fun tick() {
        val session = session ?: return
        val instant = now()
        val day = dayAt(instant, session.location, session.zone, session.prayerSettings)
        val dateKey = AdhkarWindows.dateKey(session.set, day, session.zone)
        val istighfarDate = istighfarDateOf(day, session.zone)
        if (dateKey != session.dateKey || istighfarDate != session.istighfarDate) {
            open(session.set)
            return
        }
        val window = AdhkarWindows.windowFor(session.set, instant, day)
        _state.update { it.copy(phase = window.phase, until = window.until?.let { end -> formatClock(end, session.zone, format) }) }
    }

    private suspend fun load(requested: AdhkarSet?) {
        val location = settings.location.first()
        if (location == null) {
            _state.update {
                it.copy(pages = emptyList(), currentPage = 0, completed = 0, loaded = false, phase = AdhkarPhase.NONE, until = null, opensAt = null)
            }
            return
        }
        val prayerSettings = settings.prayerSettings.first()
        val zone = TimeZone.of(location.timeZoneId)
        val instant = now()
        val day = dayAt(instant, location, zone, prayerSettings)
        val set = requested ?: AdhkarWindows.setFor(instant, day)
        // Named before the heavier reads, so an evening open never shows "Morning adhkar" first.
        // Only on a first open: a set switch keeps the old set's name with the old set's pages
        // until the new ones are in, rather than naming one set over the other's pages.
        if (!_state.value.loaded) _state.update { it.copy(set = set) }
        val window = AdhkarWindows.windowFor(set, instant, day)
        val dateKey = AdhkarWindows.dateKey(set, day, zone)
        val istighfarDate = istighfarDateOf(day, zone)
        // Before its opening prayer the set is a free read (spec §3.3): it starts from its first
        // page whatever the store holds, and says when it opens.
        val open = AdhkarWindows.isOpen(set, instant, day)

        val pages = (items ?: catalogue().also { items = it }).pagesFor(set)
        val text = translations()
        val reading = settings.readingSettings(format.languageTag()).first()
        val quranTranslation = readerTranslation(reading.translationId)
        // Behind the writes, so a count still on its way to disk is read back as counted.
        val (progress, istighfar) = writes.withLock {
            AdhkarProgress.forDate(if (open) store.progress(set).first() else null, dateKey, pages.size) to
                AdhkarProgress.forDate(store.istighfar().first(), istighfarDate, 1).counts.single()
        }
        val ui = pages.mapIndexed { index, item ->
            val stored = if (item.countDaily) istighfar else progress.counts[index]
            val count = stored.coerceAtMost(item.count)
            AdhkarPageUi(
                item = item,
                arabic = if (item.kind == AdhkarKind.QURAN) null else item.arabicFor(set),
                transliteration = item.transliterationFor(set),
                translation = text?.translationFor(item.id, set),
                quran = if (item.kind == AdhkarKind.QURAN) quranText(item, set, quranTranslation) else null,
                count = count,
                target = item.count,
                done = count >= item.count,
            )
        }
        session = Session(set, location, zone, prayerSettings, day, dateKey, istighfarDate, freeRead = !open)
        _state.update {
            it.copy(
                set = set,
                phase = window.phase,
                until = window.until?.let { end -> formatClock(end, zone, format) },
                pages = ui,
                currentPage = ui.indexOfFirst { page -> !page.done }.takeIf { first -> first >= 0 } ?: ui.size,
                completed = ui.count { page -> page.done },
                loaded = true,
                opensAt = if (open) null else formatClock(AdhkarWindows.opensAt(set, day), zone, format),
            )
        }
    }

    /**
     * The date the shared istighfar is kept under: the day's own, the local date of its Fajr — the
     * same day the sets are read against, so the two never disagree between midnight and Fajr.
     */
    private fun istighfarDateOf(day: DayPrayerTimes, zone: TimeZone): LocalDate =
        day.time(Prayer.FAJR).toLocalDateTime(zone).date

    /** The binding rule: one [AdhkarWindows.dayFor] answer per question, never "today's" before Fajr. */
    private fun dayAt(instant: Instant, location: GeoLocation, zone: TimeZone, prayerSettings: PrayerSettings): DayPrayerTimes =
        AdhkarWindows.dayFor(instant, zone) { date -> engine.timesFor(location, date, prayerSettings) }

    /**
     * The interface language's translations, or none: a language whose file is not in the build
     * shows the Arabic (and, under a Latin interface, the transliteration) rather than another
     * language's words (spec §4.2).
     */
    private suspend fun translations(): AdhkarText? {
        if (!textRead) {
            text = textFor(language)
            textRead = true
        }
        return text
    }

    /**
     * The translation the reader reads the Quran in, resolved as the reader resolves it: none when
     * it is switched off, Saheeh International when the stored id is one this build no longer
     * carries.
     */
    private suspend fun readerTranslation(id: String): TranslationInfo? {
        if (id == ReadingSettings.NO_TRANSLATION) return null
        val all = quran.translations()
        return all.firstOrNull { it.id == id } ?: all.firstOrNull { it.id == FALLBACK_TRANSLATION }
    }

    private suspend fun quranText(item: AdhkarItem, set: AdhkarSet, translation: TranslationInfo?): QuranPageText? {
        val ref = item.quran ?: return null
        val ayah = ref.ayah
        val surahAyahs = if (ayah == null) quran.ayahs(ref.surah) else emptyList()
        val lines: List<Pair<String, Int?>> = if (ayah != null) {
            listOfNotNull(quran.ayahText(ref.surah, ayah)?.let { it to ayah })
        } else {
            surahAyahs.map { it.text to it.number }
        }
        val followedBy = if (ayah != null) quran.textAfter(ref.surah, ayah) else surahAyahs.lastOrNull()?.followedBy
        val prefix = when (ref.prefix) {
            QuranPrefix.ISTIADHAH -> item.arabicFor(set)
            QuranPrefix.BASMALA -> basmala ?: quran.ayahText(1, 1).also { basmala = it }
            null -> null
        }
        val translated = translation?.let { info ->
            if (ayah != null) {
                quran.translationText(info.id, ref.surah, ayah)
            } else {
                PassageTranslation.join(quran.translationTexts(info.id, ref.surah))
            }
        }
        // For a screen reader: the passage by name, and its translation without the Quran's own words.
        val spoken = translation?.let { info ->
            spokenPassage(quran.translationTexts(info.id, ref.surah), lines.mapNotNull { it.second }, info.language, info.kind, ref.surah)
        }
        val surah = (surahs ?: quran.surahs().also { surahs = it }).firstOrNull { it.number == ref.surah }
        return QuranPageText(
            prefix, lines, translated, translation?.language ?: "en", followedBy, ref.surah,
            spoken, surah?.displayName(UiLanguage.of(language).rtl),
        )
    }

    /**
     * The reading settings the page is drawn with, followed for as long as the screen lives: the
     * size is the reader's own (one knob for the whole app); the transliteration and translation
     * switches are the adhkar's ([AdhkarStore.transliteration], split from the reader's by the
     * Malaysia rule, and [AdhkarStore.translation]).
     */
    private fun watchReading() {
        if (watchJob != null) return
        watchJob = work.launch {
            combine(
                settings.readingSettings(format.languageTag()),
                store.transliteration,
                store.translation,
            ) { reading, transliteration, translation ->
                Triple(reading.arabicSizeSp, transliteration, translation)
            }.distinctUntilChanged().collect { (size, transliteration, translation) ->
                _state.update { it.copy(arabicSizeSp = size, transliteration = transliteration, showTranslation = translation) }
            }
        }
    }

    /**
     * Writes the page just counted: the daily counter for the istighfar, whenever it is counted —
     * it is the day's count, not the set's — and the set's list, whole, when [keepSet] says so.
     * A tap of a free read writes the istighfar alone, or nothing.
     */
    private fun persist(session: Session, counted: AdhkarPageUi, pages: List<AdhkarPageUi>, keepSet: Boolean) {
        val istighfar = counted.item.countDaily
        val snapshot = if (keepSet) {
            AdhkarProgress(session.dateKey, pages.map { if (it.item.countDaily) 0 else it.count })
        } else {
            null
        }
        if (!istighfar && snapshot == null) return
        work.launch(start = CoroutineStart.UNDISPATCHED) {
            withContext(NonCancellable) {
                writes.withLock {
                    if (istighfar) store.saveIstighfar(session.istighfarDate, counted.count)
                    if (snapshot != null) store.save(session.set, snapshot)
                }
            }
        }
    }

    /** The set said in full: reported once, and seen through even if the screen leaves under it. */
    private fun completed(session: Session) {
        work.launch(start = CoroutineStart.UNDISPATCHED) {
            withContext(NonCancellable) { onSetCompleted(session.set, session.dateKey) }
        }
    }

    /**
     * After [ADVANCE_DELAY_MS], from the completed page at [index] to the next undone page — after
     * it first, then any left behind before it — or to the done page. Only if the reader is still on
     * that page of that load: a swipe or a set switch inside the hold is the reader's own choice.
     */
    private fun advanceFrom(index: Int, session: Session) {
        advanceJob?.cancel()
        advanceJob = work.launch {
            delay(ADVANCE_DELAY_MS)
            _state.update { s ->
                if (this@AdhkarViewModel.session !== session || s.currentPage != index) {
                    s
                } else {
                    val after = (index + 1 until s.pages.size).firstOrNull { !s.pages[it].done }
                    val before = (0 until index).firstOrNull { !s.pages[it].done }
                    s.copy(currentPage = after ?: before ?: s.pages.size)
                }
            }
        }
    }

    companion object {
        /** Spec §3.3: the completed page holds about this long before the pager moves on. */
        const val ADVANCE_DELAY_MS = 400L

        /** What the reader shows when the stored translation is not in this build. */
        private const val FALLBACK_TRANSLATION = "en.sahih"
    }
}

package world.taqwa.app.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.datetime.LocalDate
import world.taqwa.app.adhkar.AdhkarProgress
import world.taqwa.app.adhkar.AdhkarSet

/**
 * Where the Morning & Evening Adhkar keep their place (spec §3.3) and their two switches.
 *
 * The values are handed back **raw**, as the strings [AdhkarProgress.encode] wrote: whether a
 * stored string is still today's, and whether it still fits the set, is decided by
 * [AdhkarProgress.forDate] where the date and the page count are known. Nothing is aggregated and
 * nothing is kept past the day — a new date overwrites, by design.
 *
 * An interface so that the adhkar view model's tests can use a memory fake; the app's is
 * [DataStoreAdhkarStore].
 */
interface AdhkarStore {
    /** [set]'s stored progress, `"<date>|c1,c2,…"`, or null before anything has been counted. */
    fun progress(set: AdhkarSet): Flow<String?>

    /** Writes [progress] as the set's one stored value, replacing whatever date was there. */
    suspend fun save(set: AdhkarSet, progress: AdhkarProgress)

    /**
     * The daily istighfar, `"<date>|n"` — one counter for both sets — or null. The date is the
     * day's own, the local date of its Fajr, as the sets' are: between midnight and Fajr it is
     * still yesterday's.
     */
    fun istighfar(): Flow<String?>

    suspend fun saveIstighfar(date: LocalDate, count: Int)

    /** Whether the translation shows under the Arabic; on until the reader switches it off (spec §3.6). */
    val translation: Flow<Boolean>

    suspend fun setTranslation(on: Boolean)

    /**
     * Whether the du'a lines show their transliteration (under a Latin interface); off until it is
     * switched on. The adhkar's own since the Malaysia rule split it from the Quran reader's
     * transliteration, so that switching one never switches the other: until either is written
     * after that update, both read the one switch they shared ([adhkarTransliteration]).
     */
    val transliteration: Flow<Boolean>

    suspend fun setTransliteration(on: Boolean)

    /**
     * The date [set] was last said in full — its own date, that Fajr's or that Asr's — or null. The
     * notification planner reads it so that a set already said has no reminder armed for it
     * (spec §5); a stored value that is not a date reads as null.
     */
    fun done(set: AdhkarSet): Flow<LocalDate?>

    /** Marks [set] said in full on [date], replacing any earlier date. */
    suspend fun markDone(set: AdhkarSet, date: LocalDate)
}

/**
 * The du'a lines' transliteration as stored: their own key once written, until then the reader's
 * Quran transliteration, which both lines followed until the Malaysia rule (three-languages design,
 * 3 December 2026) split them; off when neither is stored.
 */
internal fun Preferences.adhkarTransliteration(): Boolean =
    this[SettingsKeys.ADHKAR_TRANSLITERATION] ?: this[SettingsKeys.QURAN_TRANSLITERATION] ?: false

/**
 * The split, written once: the du'a lines' switch is frozen where the shared one left it, before the
 * Quran's is first written ([SettingsRepository.setReadingSettings], its one writer, calls this in
 * the same edit). A copy on the first write rather than a migration at start: until then both lines
 * read the shared value anyway, and from then on each keeps its own, so every user keeps both
 * choices. The adhkar's own write ([DataStoreAdhkarStore.setTransliteration]) needs no copy: it sets
 * its key alone, and the Quran's goes on reading its own.
 */
internal fun MutablePreferences.splitTransliterationIfNeeded() {
    if (this[SettingsKeys.ADHKAR_TRANSLITERATION] == null) {
        this[SettingsKeys.ADHKAR_TRANSLITERATION] = adhkarTransliteration()
    }
}

/** The app's [AdhkarStore]: the process-wide DataStore beside [TasbeehStore] and [BookmarkStore]. */
class DataStoreAdhkarStore(private val store: DataStore<Preferences>) : AdhkarStore {
    override fun progress(set: AdhkarSet): Flow<String?> = store.data.map { prefs ->
        when (set) {
            AdhkarSet.MORNING -> prefs[SettingsKeys.ADHKAR_MORNING]
            AdhkarSet.EVENING -> prefs[SettingsKeys.ADHKAR_EVENING]
        }
    }

    override suspend fun save(set: AdhkarSet, progress: AdhkarProgress) {
        val key = when (set) {
            AdhkarSet.MORNING -> SettingsKeys.ADHKAR_MORNING
            AdhkarSet.EVENING -> SettingsKeys.ADHKAR_EVENING
        }
        store.edit { it[key] = progress.encode() }
    }

    override fun istighfar(): Flow<String?> = store.data.map { it[SettingsKeys.ADHKAR_ISTIGHFAR] }

    override suspend fun saveIstighfar(date: LocalDate, count: Int) {
        store.edit { it[SettingsKeys.ADHKAR_ISTIGHFAR] = AdhkarProgress(date, listOf(count)).encode() }
    }

    override val translation: Flow<Boolean> = store.data.map { it[SettingsKeys.ADHKAR_TRANSLATION] ?: true }

    override suspend fun setTranslation(on: Boolean) {
        store.edit { it[SettingsKeys.ADHKAR_TRANSLATION] = on }
    }

    override val transliteration: Flow<Boolean> = store.data.map { it.adhkarTransliteration() }

    override suspend fun setTransliteration(on: Boolean) {
        store.edit { it[SettingsKeys.ADHKAR_TRANSLITERATION] = on }
    }

    override fun done(set: AdhkarSet): Flow<LocalDate?> = store.data.map { prefs ->
        prefs[doneKey(set)]?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    }

    override suspend fun markDone(set: AdhkarSet, date: LocalDate) {
        store.edit { it[doneKey(set)] = date.toString() }
    }

    private fun doneKey(set: AdhkarSet) = when (set) {
        AdhkarSet.MORNING -> SettingsKeys.ADHKAR_DONE_MORNING
        AdhkarSet.EVENING -> SettingsKeys.ADHKAR_DONE_EVENING
    }
}

package world.taqwa.app.feature.quran

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import okio.Path.Companion.toPath
import world.taqwa.app.quran.QuranRepository
import world.taqwa.app.quran.QuranRepositoryDbTest
import world.taqwa.app.quran.ReadingSettings
import world.taqwa.app.quran.TextKind
import world.taqwa.app.quran.TranslationInfo
import world.taqwa.app.settings.BookmarkStore
import world.taqwa.app.settings.SettingsRepository
import kotlin.random.Random
import kotlin.random.nextULong
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A search hit speaks its translation as the reader's card for that ayah does, over the bundled
 * `quran.db` and through the Quran tab's own view model, in each of the ten texts. The cards are held
 * to the whole database by `AyahCardSpeechDbTest`: no quotation of the Quran, none of the letters a
 * surah opens with, and every other word as shown. JVM-only for the same reason as
 * [QuranRepositoryDbTest].
 */
class QuranSearchSpeechDbTest {

    private val repo = QuranRepository(
        driverFactory = { JdbcSqliteDriver("jdbc:sqlite:" + QuranRepositoryDbTest.dbFile().absolutePath) },
        io = Dispatchers.Unconfined,
    )

    /** What anyone may type: a word of the Quran, the letters Al-Baqarah opens with, a word of a translation. */
    private val everyText = listOf("الرحمن", "الم", "mercy")

    /** Ayahs that open with the letters in every translation, by reference. */
    private val opening = listOf("2:1", "10:1", "11:1", "36:1", "42:2", "68:1")

    /** Ayahs that show the letters because their text repeats the one before: Diyanet's five and Muyassar's. */
    private val repeating = mapOf(
        "tr.diyanet" to listOf("11:2", "11:3", "14:2", "38:2", "68:2"),
        "ar.muyassar" to listOf("14:2", "38:2", "68:2", "68:3", "68:4"),
    )

    /** The ayahs whose tafsir quotes the Quran, and one of the quotations' own numbers, which finds 43:57. */
    private val quoting = listOf(
        "1:1", "1:2", "1:3", "2:37", "2:240", "2:275", "9:113", "9:114", "16:4", "33:37", "37:143", "37:144", "43:57", "21:98",
    )

    private fun TestScope.store(name: String) = PreferenceDataStoreFactory.createWithPath(scope = backgroundScope) {
        "/tmp/taqwa-quran-search-speech-db-$name-${Random.nextULong()}.preferences_pb".toPath()
    }

    private suspend fun TestScope.root(translation: TranslationInfo, languageTag: String): QuranRootViewModel {
        val settings = SettingsRepository(store("settings"))
        settings.setReadingSettings(ReadingSettings(translationId = translation.id))
        return QuranRootViewModel(repo, settings, BookmarkStore(store("bookmarks")) { 1L }, languageTag)
            .apply { load(); start(backgroundScope) }
    }

    /** Every hit of [queries] as "id surah:ayah" to what its row speaks for its translation, and to what it shows. */
    private suspend fun TestScope.rows(translation: TranslationInfo, queries: List<String>, languageTag: String): Map<Pair<Int, Int>, Pair<String, String?>> {
        val vm = root(translation, languageTag)
        val rows = LinkedHashMap<Pair<Int, Int>, Pair<String, String?>>()
        for (query in queries) {
            vm.setFilter(query)
            advanceTimeBy(300)
            val ready = vm.state.value as QuranRootUiState.Ready
            val results = ready.search as SearchState.Results
            assertEquals(query, results.query)
            for (hit in results.hits) {
                val spoken = spokenTranslation(hit.translation, ready.translationLanguage, ready.translationKind, hit.surah, hit.translationAyah)
                rows[hit.surah to hit.ayah] = spoken?.text.orEmpty() to hit.translation
            }
        }
        return rows
    }

    /** What the reader's card for [surah]:[ayah] speaks after its number. */
    private suspend fun card(translation: TranslationInfo, surah: Int, ayah: Int): String {
        val texts = repo.translationTexts(translation.id, surah)
        return spokenAyah("", texts[ayah], translation.language, translation.kind, surah, firstAyahSharing(texts, ayah)).text.removePrefix(". ")
    }

    private suspend fun texts() = repo.translations().filter { it.kind != TextKind.TRANSLITERATION }

    @Test
    fun everyHitSpeaksItsTranslationAsItsCardDoes() = runTest {
        val wrong = mutableListOf<String>()
        val unlikeShown = mutableListOf<String>()
        var compared = 0
        for (translation in texts()) {
            val queries = everyText + opening + repeating[translation.id].orEmpty() + if (translation.kind == TextKind.TAFSIR) quoting else emptyList()
            for ((place, row) in rows(translation, queries, languageTag = "en")) {
                val (spoken, shown) = row
                compared++
                val name = "${translation.id} ${place.first}:${place.second}"
                if (spoken != card(translation, place.first, place.second)) wrong += name
                if (spoken != shown.orEmpty()) unlikeShown += name
            }
        }
        assertEquals(emptyList(), wrong, "${wrong.size} of $compared hits speak other than their cards")
        // The rows this is about were among the hits: Diyanet's repeats, and most of the tafsir's quotations.
        assertTrue(listOf("tr.diyanet 11:3", "tr.diyanet 68:2", "ar.muyassar 1:2", "ar.muyassar 43:57", "ar.muyassar 68:4").all { it in unlikeShown }, "$unlikeShown")
        assertTrue(unlikeShown.size > 60, "only ${unlikeShown.size} hits speak other than they show")
        assertTrue(compared > 1_000, "only $compared hits compared")
    }

    @Test
    fun underAnArabicInterfaceAHitTheTafsirsWordsFoundSpeaksAsItsCardDoes() = runTest {
        val muyassar = texts().single { it.kind == TextKind.TAFSIR }
        val rows = rows(muyassar, listOf("21:98"), languageTag = "ar")
        // The typed ayah shows no translation under an Arabic interface; the tafsir that quotes it does.
        assertEquals(setOf(21 to 98, 43 to 57), rows.keys)
        assertEquals("" to null, rows.getValue(21 to 98))
        val (spoken, shown) = rows.getValue(43 to 57)
        assertEquals(card(muyassar, 43, 57), spoken)
        assertTrue('{' in shown.orEmpty() && '{' !in spoken, spoken)
    }
}

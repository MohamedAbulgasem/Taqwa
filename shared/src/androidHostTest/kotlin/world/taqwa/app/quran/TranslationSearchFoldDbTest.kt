package world.taqwa.app.quran

import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import world.taqwa.app.feature.quran.highlightMatches
import world.taqwa.app.i18n.UiLanguage
import world.taqwa.app.i18n.lowercaseIn
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * What a reader types against what the bundled translations write, on the real `quran.db`: the
 * Bengali vowel signs and nukta letters a keyboard spells another way than the translation
 * ([TranslationSearchFold]), and the words a result row lights for each. Membership and "as many as
 * the other spelling" rather than totals, so a rebuilt quran.db cannot break these. JVM-only for the
 * same reason as [QuranRepositoryDbTest]. The words are escapes: the typed ones built from the code
 * points a keyboard gives, the stored ones copied out of the database.
 */
class TranslationSearchFoldDbTest {

    private val repo = QuranRepository(
        driverFactory = { JdbcSqliteDriver("jdbc:sqlite:" + QuranRepositoryDbTest.dbFile().absolutePath) },
        io = Dispatchers.Unconfined,
    )

    private val style = SpanStyle(fontWeight = FontWeight.SemiBold)

    private suspend fun found(id: String, query: String): List<Pair<Int, Int>> =
        repo.searchTranslation(id, query, 7_000).map { it.surah to it.ayah }

    /** Every ayah [query] finds in [id] shows lit words, and each lit word is what was searched. */
    private suspend fun assertEveryHitIsLit(id: String, query: String) {
        val code = id.substringBefore('.')
        val language = UiLanguage.of(code)
        val searched = TranslationSearchFold.fold(code, query.lowercaseIn(language))
        val hits = repo.searchTranslation(id, query, 7_000)
        assertTrue(hits.isNotEmpty(), "$id found nothing for $query")
        hits.forEach { hit ->
            val text = checkNotNull(hit.translation)
            val lit = highlightMatches(text, query, code, style).spanStyles.map { text.substring(it.start, it.end) }
            val where = "$id surah ${hit.surah} ayah ${hit.ayah} for $query"
            assertTrue(lit.isNotEmpty(), "nothing lit in $where")
            lit.forEach { assertEquals(searched, TranslationSearchFold.fold(code, it.lowercaseIn(language)), where) }
        }
    }

    /**
     * In every ayah of [id], the first word the fold changes, typed as the fold reads it, is lit
     * whole, from its first letter to its last mark. At least [atLeast] ayahs hold such a word.
     */
    private suspend fun assertEveryChangedWordIsLitWhole(id: String, atLeast: Int) {
        val code = id.substringBefore('.')
        var checked = 0
        for (surah in 1..114) {
            for ((ayah, text) in repo.translationTexts(id, surah)) {
                var start = 0
                while (start < text.length) {
                    val end = text.indexOf(' ', start).let { if (it < 0) text.length else it }
                    val word = text.substring(start, end)
                    val typed = TranslationSearchFold.fold(code, word)
                    if (typed != word && typed.isNotEmpty()) {
                        // From the word's first character the fold keeps, should a word open with a mark.
                        val first = start + word.indexOfFirst { TranslationSearchFold.fold(code, it.toString()).isNotEmpty() }
                        val lit = highlightMatches(text, typed, code, style).spanStyles
                        assertTrue(
                            lit.any { it.start == first && it.end == end },
                            "$id surah $surah ayah $ayah: $word is not lit whole for $typed",
                        )
                        checked++
                        break
                    }
                    start = end + 1
                }
            }
        }
        assertTrue(checked >= atLeast, "$id: only $checked ayahs checked")
    }

    // The Quran as a keyboard types it in Bengali, its vowel sign o one code point (U+09CB), and as
    // the translation writes it, e then aa (U+09C7 U+09BE). The typed spelling found none of its
    // ayahs before the fold.
    @Test
    fun aBengaliWordTypedWithItsVowelSignAsOneCodePointFindsItsAyahs() = runTest {
        val hits = found("bn.bengali", BN_QURAN_TYPED)
        assertTrue((2 to 185) in hits, hits.toString())
        assertEquals(found("bn.bengali", "\u0995\u09C7\u09BE\u09B0\u0986\u09A8"), hits)
    }

    // Hoy (is) with ya-nukta typed as ya and the nukta (U+09AF U+09BC), as keyboards and the app's own
    // strings write it, and as the translation writes it, one code point (U+09DF).
    @Test
    fun aBengaliWordFindsTheSameAyahsWithItsNuktaLetterTypedEitherWay() = runTest {
        val hits = found("bn.bengali", BN_HOY_TYPED)
        assertTrue(hits.isNotEmpty())
        assertEquals(found("bn.bengali", "\u09B9\u09DF"), hits)
    }

    // Roza, the fast, typed with its vowel sign o as one code point: the ayah of the month of the
    // fast, 2:185, is among its ayahs.
    @Test
    fun theBengaliWordForTheFastFindsTheAyahOfTheMonthOfFasting() = runTest {
        assertTrue((2 to 185) in found("bn.bengali", BN_ROZA_TYPED))
    }

    @Test
    fun everyAyahABengaliSearchFindsHasTheWordsItMatchedLit() = runTest {
        for (query in listOf(BN_QURAN_TYPED, BN_HOY_TYPED, BN_ROZA_TYPED)) assertEveryHitIsLit("bn.bengali", query)
    }

    @Test
    fun aBengaliWordTypedAsTheFoldReadsItIsLitWholeInEveryAyah() = runTest {
        assertEveryChangedWordIsLitWhole("bn.bengali", atLeast = 3_000)
    }

    private companion object {
        const val BN_QURAN_TYPED = "\u0995\u09CB\u09B0\u0986\u09A8"
        const val BN_HOY_TYPED = "\u09B9\u09AF\u09BC"
        const val BN_ROZA_TYPED = "\u09B0\u09CB\u09AF\u09BE"
    }
}

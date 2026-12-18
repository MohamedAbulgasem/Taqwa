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
 * The two search paths the launch sweep found broken, against the real bundled `quran.db`: an
 * Urdu reader's own words reach the Urdu translation, and a Turkish search survives the dotted
 * capital İ. Then the Hindi and Persian letters a keyboard spells another way than the stored text,
 * and the marks a reader leaves out ([TranslationSearchFold]), and the words a result row lights for
 * each of them. JVM-only for the same reason as [QuranRepositoryDbTest].
 */
class TranslationSearchDbTest {

    private val repo = QuranRepository(
        driverFactory = { JdbcSqliteDriver("jdbc:sqlite:" + QuranRepositoryDbTest.dbFile().absolutePath) },
        io = Dispatchers.Unconfined,
    )

    @Test
    fun anUrduWordFindsTheUrduTranslation() = runTest {
        // ہدایت carries the Urdu-only letter ہ, which the Arabic text never has: only the
        // translation search can answer it.
        assertTrue(SearchQuery.searchesTranslationFirst("ہدایت", "ur"))
        val hits = repo.searchTranslation("ur.junagarhi", "ہدایت", 10)
        assertTrue(hits.isNotEmpty(), "no Urdu hits")
        assertTrue(hits.all { it.translation?.contains("ہدایت") == true }, hits.toString())
    }

    @Test
    fun aTurkishSearchMatchesTheDottedCapital() = runTest {
        val hits = repo.searchTranslation("tr.diyanet", "iman", 400)
        assertTrue(hits.isNotEmpty(), "no Turkish hits")
        // Sentence-initial «İman» is in the Diyanet text; before lowercaseIn it never matched.
        assertTrue(hits.any { it.translation?.contains("İman") == true }, "no sentence-initial İman among ${hits.size} hits")
        assertTrue(hits.all { it.translation?.lowercaseIn(UiLanguage.TURKISH)?.contains("iman") == true })
    }

    @Test
    fun aHindiWordFindsTheSameAyahsWithItsNuktaOrWithout() = runTest {
        // क़ुरआन three ways: क़ as the one code point U+0958, as a pasted text gives it; क and the
        // nukta U+093C, as the stored NFC text writes it; and कुरआन with the dot left out, as a reader
        // often types it. The text writes the nukta in 7:204 and leaves it out in 2:185; before the
        // fold dropped the nukta, कुरआन found 2 of these 81 ayahs and क़ुरआन 79.
        val precomposed = "\u0958\u0941\u0930\u0906\u0928"
        val stored = "\u0915\u093C\u0941\u0930\u0906\u0928"
        val bare = "\u0915\u0941\u0930\u0906\u0928"
        val hits = repo.searchTranslation("hi.farooq", bare, 200).map { it.surah to it.ayah }
        assertTrue((7 to 204) in hits && (2 to 185) in hits, hits.toString())
        assertEquals(hits, repo.searchTranslation("hi.farooq", stored, 200).map { it.surah to it.ayah })
        assertEquals(hits, repo.searchTranslation("hi.farooq", precomposed, 200).map { it.surah to it.ayah })
    }

    @Test
    fun aPersianWordTypedOnAnArabicKeyboardFindsThePersianTranslation() = runTest {
        // کتاب typed with the Arabic kaf U+0643, and ایمان with the Arabic yeh U+064A; the text writes
        // the Persian letters throughout.
        val book = repo.searchTranslation("fa.khorramdel", "كتاب", 10)
        assertTrue(book.isNotEmpty() && book.all { it.translation?.contains("کتاب") == true }, book.toString())
        val faith = repo.searchTranslation("fa.khorramdel", "ايمان", 10)
        assertTrue(faith.isNotEmpty() && faith.all { it.translation?.contains("ایمان") == true }, faith.toString())
    }

    @Test
    fun aPersianWordTypedWithoutItsNonJoinerStillMatches() = runTest {
        // می‌گویند (they say) is written with a zero-width non-joiner after می, which many keyboards
        // never type.
        val hits = repo.searchTranslation("fa.khorramdel", "میگویند", 10)
        assertTrue(hits.isNotEmpty(), "no Persian hits")
        assertTrue(hits.all { it.translation?.contains("می‌گویند") == true }, hits.toString())
    }

    @Test
    fun aPersianWordTypedWithoutItsShaddaFindsThePersianTranslation() = runTest {
        // Khorramdel writes محمّد with a shadda on its mim (2:42), which a reader seldom types; before
        // the fold dropped the harakat, محمد found 1 of these 137 ayahs.
        val hits = repo.searchTranslation("fa.khorramdel", "\u0645\u062D\u0645\u062F", 200).map { it.surah to it.ayah }
        assertTrue((2 to 42) in hits, hits.toString())
        assertEquals(hits, repo.searchTranslation("fa.khorramdel", "\u0645\u062D\u0645\u0651\u062F", 200).map { it.surah to it.ayah })
    }

    // Every ayah a search finds shows the words it matched lit, in the search's own terms: a hit
    // found only through the fold (कुरआन for क़ुरआन, محمد for محمّد, an Arabic keyboard's kaf and
    // yeh, a word typed without its non-joiner) is lit too, and what is lit is what was searched.
    @Test
    fun everyAyahASearchFindsHasTheWordsItMatchedLit() = runTest {
        val style = SpanStyle(fontWeight = FontWeight.SemiBold)
        listOf(
            "hi.farooq" to "\u0915\u0941\u0930\u0906\u0928",
            "hi.farooq" to "\u0958\u0941\u0930\u0906\u0928",
            "fa.khorramdel" to "\u0645\u062D\u0645\u062F",
            "fa.khorramdel" to "\u0643\u062A\u0627\u0628",
            "fa.khorramdel" to "\u0627\u064A\u0645\u0627\u0646",
            "fa.khorramdel" to "\u0645\u06CC\u06AF\u0648\u06CC\u0646\u062F",
            "tr.diyanet" to "iman",
            "en.sahih" to "merciful",
            "ur.junagarhi" to "\u06C1\u062F\u0627\u06CC\u062A",
        ).forEach { (id, query) ->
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
    }

    // Every Hindi and Persian ayah, at the first word the fold changes: that word typed as the fold
    // reads it (no nukta, no harakat, no non-joiner, the Persian letters) is lit in its ayah whole,
    // from its first letter to its last mark, short of a closing apostrophe (hi.farooq quotes words
    // between straight ones, which the fold drops, and which end the word).
    @Test
    fun aWordTypedWithoutItsMarksIsLitWholeInEveryAyah() = runTest {
        val style = SpanStyle(fontWeight = FontWeight.SemiBold)
        for (id in listOf("hi.farooq", "fa.khorramdel")) {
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
                            val last = start + word.trimEnd { it in TranslationSearchFold.APOSTROPHES }.length
                            val lit = highlightMatches(text, typed, code, style).spanStyles
                            assertTrue(
                                lit.any { it.start == first && it.end == last },
                                "$id surah $surah ayah $ayah: $word is not lit whole for $typed",
                            )
                            checked++
                            break
                        }
                        start = end + 1
                    }
                }
            }
            assertTrue(checked > 3_000, "$id: only $checked ayahs checked")
        }
    }

    // The ten "Allah 's" rows of Tanzil's English read "Allah's" (user_version 8), so a reader's own
    // spelling finds them: 2:104 "[to Allah's Messenger]".
    @Test
    fun anEnglishSearchForAllahsFindsTheRepairedPossessive() = runTest {
        val hits = repo.searchTranslation("en.sahih", "Allah's", 400).map { it.surah to it.ayah }
        assertTrue((2 to 104) in hits && (11 to 83) in hits, hits.toString())
    }
}

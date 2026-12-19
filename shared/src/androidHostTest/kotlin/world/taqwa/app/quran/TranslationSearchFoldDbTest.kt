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
 * Bengali, Urdu and Hindi letters a keyboard spells another way than the translation, and the
 * apostrophes a reader leaves out ([TranslationSearchFold]), and the words a result row lights for
 * each. Membership and "as many as the other spelling" rather than totals, so a rebuilt quran.db
 * cannot break these. JVM-only for the same reason as [QuranRepositoryDbTest]. The words are
 * escapes: the typed ones built from the code points a keyboard gives, the stored ones copied out
 * of the database.
 */
class TranslationSearchFoldDbTest {

    private val repo = QuranRepository(
        driverFactory = { JdbcSqliteDriver("jdbc:sqlite:" + QuranRepositoryDbTest.dbFile().absolutePath) },
        io = Dispatchers.Unconfined,
    )

    private val style = SpanStyle(fontWeight = FontWeight.SemiBold)

    private suspend fun found(id: String, query: String): List<Pair<Int, Int>> =
        repo.searchTranslation(id, query, 7_000).map { it.surah to it.ayah }

    /** Every ayah [query] finds in [id] shows lit words, and each lit word is what was searched or its alias. */
    private suspend fun assertEveryHitIsLit(id: String, query: String) {
        val code = id.substringBefore('.')
        val language = UiLanguage.of(code)
        val searched = TranslationSearchFold.needles(code, query)
        val hits = repo.searchTranslation(id, query, 7_000)
        assertTrue(hits.isNotEmpty(), "$id found nothing for $query")
        hits.forEach { hit ->
            val text = checkNotNull(hit.translation)
            val lit = highlightMatches(text, query, code, style).spanStyles.map { text.substring(it.start, it.end) }
            val where = "$id surah ${hit.surah} ayah ${hit.ayah} for $query"
            assertTrue(lit.isNotEmpty(), "nothing lit in $where")
            lit.forEach { assertTrue(TranslationSearchFold.fold(code, it.lowercaseIn(language)) in searched, "$where: $it") }
        }
    }

    /**
     * In every ayah of [id], the first word the fold changes, typed as the fold reads it, is lit
     * whole, from its first letter to its last mark, short of a closing apostrophe (which the fold
     * drops and which ends the word). At least [atLeast] ayahs hold such a word.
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

    // Roza (the fast) as an Urdu keyboard types it, with the heh goal U+06C1, where Junagarhi writes
    // the Arabic heh: the ayah of the month of the fast, 2:185, is among its ayahs.
    @Test
    fun theUrduWordForTheFastFindsTheAyahOfTheMonthOfFasting() = runTest {
        assertTrue((2 to 185) in found("ur.junagarhi", UR_ROZA_TYPED))
    }

    // Sajda (prostration) with the heh goal finds as many ayahs as with the Arabic heh the
    // translation writes; before the fold it found none of them.
    @Test
    fun anUrduWordFindsAsManyAyahsWithTheHehGoalAsWithTheArabicHeh() = runTest {
        val hits = found("ur.junagarhi", UR_SAJDA_TYPED)
        assertTrue(hits.isNotEmpty())
        assertEquals(found("ur.junagarhi", "\u0633\u062C\u062F\u0647"), hits)
    }

    // Qul huwa Allahu ahad typed on an Urdu keyboard, its heh the heh goal: the Arabic search finds
    // the ayahs the Arabic heh finds, 112:1 among them, with their words lit.
    @Test
    fun anArabicPhraseTypedOnAnUrduKeyboardFindsItsAyah() = runTest {
        val hits = repo.searchArabic(QUL_TYPED_ON_URDU, 100)
        assertTrue(hits.any { it.surah == 112 && it.ayah == 1 }, hits.map { it.surah to it.ayah }.toString())
        assertEquals(
            repo.searchArabic("\u0642\u0644 \u0647\u0648 \u0627\u0644\u0644\u0647 \u0627\u062D\u062F", 100).map { it.surah to it.ayah },
            hits.map { it.surah to it.ayah },
        )
        assertTrue(hits.all { it.matchedWords.isNotEmpty() })
    }

    @Test
    fun everyAyahAnUrduSearchFindsHasTheWordsItMatchedLit() = runTest {
        for (query in listOf(UR_ROZA_TYPED, UR_SAJDA_TYPED, UR_ILAHI_TYPED, UR_ZAKAT_TYPED, UR_FORGIVING_TYPED, UR_RECORD_HAMZA_HEH, UR_RECORD_BARE, UR_LIFE_MARK)) {
            assertEveryHitIsLit("ur.junagarhi", query)
        }
    }

    @Test
    fun anUrduWordTypedAsTheFoldReadsItIsLitWholeInEveryAyah() = runTest {
        assertEveryChangedWordIsLitWhole("ur.junagarhi", atLeast = 3_000)
    }

    // The record of deeds, typed with the hamza heh (U+06C2), with the heh goal and the hamza mark
    // (U+0654) or without its izafat, finds what the stored spelling (the high hamza U+0674) finds,
    // 17:13 among them; before the fold it found none of them.
    @Test
    fun anUrduPhraseWithAnIzafatFindsWhatItsStoredSpellingFindsHoweverItIsTyped() = runTest {
        val stored = found("ur.junagarhi", UR_RECORD_STORED)
        assertTrue((17 to 13) in stored, stored.toString())
        for (typed in listOf(UR_RECORD_HAMZA_HEH, UR_RECORD_MARK, UR_RECORD_BARE)) assertEquals(stored, found("ur.junagarhi", typed), typed)
    }

    // The life of this world: 28:61 writes the high hamza after its yeh, and was missed by the typed phrase.
    @Test
    fun anUrduPhraseWithAYehIzafatFindsTheAyahsThatWriteItsHighHamza() = runTest {
        val stored = found("ur.junagarhi", UR_LIFE_STORED)
        assertTrue((28 to 61) in stored, stored.toString())
        for (typed in listOf(UR_LIFE_MARK, UR_LIFE_BARE)) assertEquals(stored, found("ur.junagarhi", typed), typed)
    }

    // Saheeh writes Qur'an in 121 ayahs, and a reader types quran, or a phone's curly apostrophe:
    // each finds what the written spelling finds, 2:185 among them.
    @Test
    fun anEnglishWordTypedWithoutItsApostropheFindsWhatTheWrittenOneFinds() = runTest {
        val written = found("en.sahih", "qur'an")
        assertTrue((2 to 185) in written, written.toString())
        assertEquals(written, found("en.sahih", "quran"))
        assertEquals(written, found("en.sahih", "qur\u2019an"))
    }

    // Diyanet writes Allah'(dotless i)n in 693 ayahs, and a reader types it without the apostrophe.
    @Test
    fun aTurkishWordTypedWithoutItsApostropheFindsWhatTheWrittenOneFinds() = runTest {
        val written = found("tr.diyanet", "allah'\u0131n")
        assertTrue(written.isNotEmpty())
        assertEquals(written, found("tr.diyanet", "allah\u0131n"))
    }

    // Hamidullah writes the straight apostrophe, and an iPhone's smart punctuation may type the
    // curly one.
    @Test
    fun aFrenchWordTypedWithACurlyApostropheFindsWhatTheStraightOneFinds() = runTest {
        val written = found("fr.hamidullah", "qu'il")
        assertTrue(written.isNotEmpty())
        assertEquals(written, found("fr.hamidullah", "qu\u2019il"))
    }

    // Hamidullah writes Ramad\u00E2n in 2:185, and a French reader types ramadan: it finds the ayah, the
    // typed accent finds it too, and the word is lit whole.
    @Test
    fun aFrenchReadersRamadanFindsTheAyahOfTheMonthOfFasting() = runTest {
        val hits = found("fr.hamidullah", "ramadan")
        assertTrue((2 to 185) in hits, hits.toString())
        assertEquals(hits, found("fr.hamidullah", "ramad\u00E2n"))
        assertEveryHitIsLit("fr.hamidullah", "ramadan")
    }

    // priere finds every ayah whose text writes pri\u00E8re (and any that writes it without the accent).
    @Test
    fun aFrenchWordTypedWithoutItsAccentsFindsTheAyahsThatWriteThem() = runTest {
        val written = (1..114).flatMap { surah ->
            repo.translationTexts("fr.hamidullah", surah).filter { (_, text) -> "pri\u00E8re" in text.lowercase() }.map { surah to it.key }
        }
        assertTrue(written.isNotEmpty())
        val hits = found("fr.hamidullah", "priere")
        assertTrue(hits.containsAll(written), "missing ${written - hits.toSet()}")
        assertEquals(hits, found("fr.hamidullah", "pri\u00E8re"))
        assertEveryHitIsLit("fr.hamidullah", "priere")
    }

    @Test
    fun everyAyahASearchWithoutItsApostropheFindsHasTheWordsItMatchedLit() = runTest {
        assertEveryHitIsLit("en.sahih", "quran")
        assertEveryHitIsLit("en.sahih", "qur\u2019an")
        assertEveryHitIsLit("tr.diyanet", "allah\u0131n")
        assertEveryHitIsLit("fr.hamidullah", "qu\u2019il")
    }

    // ur.junagarhi writes the lam alef of its word for "the one who does" as one presentation form,
    // where an Urdu keyboard types two letters: the phrase for "forgiving" finds what the written
    // phrase finds (55 ayahs, 2:182 among them), and the one for "merciful" too (13, with 1:3).
    @Test
    fun anUrduPhraseTypedOnAKeyboardFindsTheAyahsThatWriteItsLamAlefAsOneForm() = runTest {
        for ((typed, ayah) in listOf(UR_FORGIVING_TYPED to (2 to 182), UR_MERCIFUL_TYPED to (1 to 3))) {
            val hits = found("ur.junagarhi", typed)
            assertTrue(ayah in hits, "$typed: $hits")
            assertEquals(found("ur.junagarhi", typed.replace(LAM_ALEF_TYPED, Char(0xFEFB).toString())), hits)
        }
    }

    // hi.farooq writes its words for eye, here and mother with the candrabindu, and a Hindi keyboard
    // is often typed with the anusvara in its place: typed so, each finds what the written word
    // finds (70, 173 and 123 ayahs, where they found 0, 0 and 10).
    @Test
    fun aHindiWordTypedWithAnAnusvaraFindsWhatItsCandrabinduSpellingFinds() = runTest {
        for (typed in listOf(HI_EYE_TYPED, HI_HERE_TYPED, HI_MOTHER_TYPED)) {
            val hits = found("hi.farooq", typed)
            assertTrue(hits.isNotEmpty(), "hi.farooq found nothing for $typed")
            assertEquals(found("hi.farooq", typed.replace(Char(0x0902), Char(0x0901))), hits, typed)
        }
    }

    @Test
    fun everyAyahAHindiSearchWithAnAnusvaraFindsHasTheWordsItMatchedLit() = runTest {
        for (query in listOf(HI_EYE_TYPED, HI_HERE_TYPED, HI_MOTHER_TYPED)) assertEveryHitIsLit("hi.farooq", query)
    }

    // Kemenag writes Ramadhan in 2:185, and an Indonesian reader types ramadan: it finds what the
    // written spelling finds, the word lit.
    @Test
    fun anIndonesianReadersRamadanFindsTheAyahOfTheMonthOfFasting() = runTest {
        val written = found("id.indonesian", "ramadhan")
        assertTrue((2 to 185) in written, written.toString())
        assertEquals(written, found("id.indonesian", "ramadan"))
        assertEveryHitIsLit("id.indonesian", "ramadan")
    }

    // Saheeh spells the month of fasting Ramadhan, in 2:185 alone, and an English reader types
    // ramadan: it finds what the written spelling finds, the word lit.
    @Test
    fun anEnglishReadersRamadanFindsTheAyahOfTheMonthOfFasting() = runTest {
        val written = found("en.sahih", "ramadhan")
        assertTrue((2 to 185) in written, written.toString())
        assertEquals(written, found("en.sahih", "ramadan"))
        assertEveryHitIsLit("en.sahih", "ramadan")
    }

    private companion object {
        const val UR_RECORD_STORED = "\u0646\u0627\u0645\u06C1\u0674 \u0627\u0639\u0645\u0627\u0644"
        const val UR_RECORD_HAMZA_HEH = "\u0646\u0627\u0645\u06C2 \u0627\u0639\u0645\u0627\u0644"
        const val UR_RECORD_MARK = "\u0646\u0627\u0645\u06C1\u0654 \u0627\u0639\u0645\u0627\u0644"
        const val UR_RECORD_BARE = "\u0646\u0627\u0645\u06C1 \u0627\u0639\u0645\u0627\u0644"
        const val UR_LIFE_STORED = "\u0632\u0646\u062F\u06AF\u0627\u0646\u06CC\u0674 \u062F\u0646\u06CC\u0627"
        const val UR_LIFE_MARK = "\u0632\u0646\u062F\u06AF\u0627\u0646\u06CC\u0654 \u062F\u0646\u06CC\u0627"
        const val UR_LIFE_BARE = "\u0632\u0646\u062F\u06AF\u0627\u0646\u06CC \u062F\u0646\u06CC\u0627"
        const val HI_EYE_TYPED = "\u0906\u0902\u0916"
        const val HI_HERE_TYPED = "\u092F\u0939\u093E\u0902"
        const val HI_MOTHER_TYPED = "\u092E\u093E\u0902"
        const val UR_FORGIVING_TYPED = "\u0628\u062E\u0634\u0646\u06D2 \u0648\u0627\u0644\u0627"
        const val UR_MERCIFUL_TYPED = "\u0631\u062D\u0645 \u06A9\u0631\u0646\u06D2 \u0648\u0627\u0644\u0627"
        const val LAM_ALEF_TYPED = "\u0644\u0627"
        const val UR_ROZA_TYPED = "\u0631\u0648\u0632\u06C1"
        const val UR_SAJDA_TYPED = "\u0633\u062C\u062F\u06C1"
        const val UR_ILAHI_TYPED = "\u0627\u0644\u06C1\u06CC"
        const val UR_ZAKAT_TYPED = "\u0632\u06A9\u0648\u06C3"
        const val QUL_TYPED_ON_URDU = "\u0642\u0644 \u06C1\u0648 \u0627\u0644\u0644\u06C1 \u0627\u062D\u062F"
        const val BN_QURAN_TYPED = "\u0995\u09CB\u09B0\u0986\u09A8"
        const val BN_HOY_TYPED = "\u09B9\u09AF\u09BC"
        const val BN_ROZA_TYPED = "\u09B0\u09CB\u09AF\u09BE"
    }
}

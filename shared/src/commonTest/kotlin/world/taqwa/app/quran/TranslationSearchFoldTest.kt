package world.taqwa.app.quran

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * [TranslationSearchFold] on its own: what a Hindi or Persian query and row are both turned into.
 * The words are written as escapes, since a precomposed and a decomposed nukta letter look alike.
 */
class TranslationSearchFoldTest {

    // क़ुरआन three ways: क़ as the one code point U+0958, as a pasted text gives it; क and the nukta
    // U+093C, as the stored NFC text writes it; and कुरआन, with the dot left out. ज़कात the same.
    @Test
    fun aHindiWordFoldsToOneSpellingWithItsNuktaOrWithout() {
        val quran = "\u0915\u0941\u0930\u0906\u0928"
        assertEquals(quran, TranslationSearchFold.fold("hi", "\u0958\u0941\u0930\u0906\u0928"))
        assertEquals(quran, TranslationSearchFold.fold("hi", "\u0915\u093C\u0941\u0930\u0906\u0928"))
        assertEquals(quran, TranslationSearchFold.fold("hi", quran))
        val zakat = "\u091C\u0915\u093E\u0924"
        assertEquals(zakat, TranslationSearchFold.fold("hi", "\u095B\u0915\u093E\u0924"))
        assertEquals(zakat, TranslationSearchFold.fold("hi", "\u091C\u093C\u0915\u093E\u0924"))
    }

    // محمّد and سنّت with their shadda, رحمٰن with the superscript alef, a tatweel, an Arabic
    // keyboard's kaf in كتاب, and the non-joiner inside می‌گویند: each as a reader types it.
    @Test
    fun aPersianWordFoldsWithoutItsHarakatOrNonJoinerAndWithPersianLetters() {
        val muhammad = "\u0645\u062D\u0645\u062F"
        assertEquals(muhammad, TranslationSearchFold.fold("fa", "\u0645\u062D\u0645\u0651\u062F"))
        assertEquals(muhammad, TranslationSearchFold.fold("fa", "\u0645\u0640\u062D\u0645\u062F"))
        assertEquals("\u0633\u0646\u062A", TranslationSearchFold.fold("fa", "\u0633\u0646\u0651\u062A"))
        assertEquals("\u0631\u062D\u0645\u0646", TranslationSearchFold.fold("fa", "\u0631\u062D\u0645\u0670\u0646"))
        assertEquals("\u06A9\u062A\u0627\u0628", TranslationSearchFold.fold("fa", "\u0643\u062A\u0627\u0628"))
        assertEquals("\u0645\u06CC\u06AF\u0648\u06CC\u0646\u062F", TranslationSearchFold.fold("fa", "\u0645\u06CC\u200C\u06AF\u0648\u06CC\u0646\u062F"))
    }

    // highlightMatches folds a row a character at a time to know where each match lies, which holds
    // only while every rule takes one character alone: the pieces must join into the row folded whole.
    @Test
    fun aRowFoldedACharacterAtATimeIsTheRowFoldedWhole() {
        listOf(
            "hi" to "\u091C\u092C \u0915\u093C\u0941\u0930\u0906\u0928 \u092A\u0922\u093C\u093E \u091C\u093E\u090F \u095B\u0915\u093E\u0924",
            "fa" to "\u0645\u062D\u0645\u0651\u062F \u0641\u0631\u0633\u062A\u0627\u062F\u0647\u200C\u06CC \u062E\u062F\u0627 \u0627\u0633\u062A\u060C \u0645\u0640\u062D\u0645\u0651\u062F \u0631\u062D\u0645\u0670\u0646 \u0643\u062A\u0627\u0628 \u064A\u0643\u0649",
            "en" to "In the name of Allah",
        ).forEach { (code, row) ->
            assertEquals(TranslationSearchFold.fold(code, row), row.map { TranslationSearchFold.fold(code, it.toString()) }.joinToString(""))
        }
    }

    // Every other translation is compared as it is written, beyond case.
    @Test
    fun aLatinScriptTranslationIsLeftAsTyped() {
        assertEquals("caf\u00E9", TranslationSearchFold.fold("fr", "caf\u00E9"))
        assertEquals("Al-Quran", TranslationSearchFold.fold("ms", "Al-Quran"))
    }
}

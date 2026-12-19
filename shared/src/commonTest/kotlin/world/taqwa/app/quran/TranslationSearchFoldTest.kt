package world.taqwa.app.quran

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * [TranslationSearchFold] on its own: what a query and a row are both turned into, in Hindi,
 * Persian, Bengali and Urdu, and in every language for the apostrophes. The words are written as
 * escapes, since a precomposed and a decomposed letter look alike, and so do a presentation form
 * and its letters.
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
            "fr" to "Ramad\u00E2n pri\u00E8re \u00EAtre \u00C9COLE \u00C7A d\u00E9j\u00E0 o\u00F9 \u0153uvre \u00E6ther na\u00EFf",
            "bn" to "\u0995\u09B0\u09BE \u09B9\u09DF\u09C7\u099B\u09C7 \u0995\u09C7\u09BE\u09B0\u0986\u09A8 \u0995\u09CB\u09B0\u0986\u09A8 \u09B9\u09AF\u09BC \u09A6\u09C3\u09DD \u09AA\u09CC\u099B\u09C7",
            "ur" to "\u0632\u06CC\u0627\u062F\u0647 \u0633\u0648\u0631\u06C2 \u0632\u06A9\u0648\u0670\u0629 \u06CC\u062D\u064A\u0670 \u0645\u0648\u0633\u0649 \u0643\u062A\u0627\u0628 \u0631\u062D\u0645\u0670\u0646",
            "ur" to "\u0646\u0627\u0645\u06C1\u0674 \u0627\u0639\u0645\u0627\u0644 \u0632\u0646\u062F\u06AF\u0627\u0646\u06CC\u0674 \u062F\u0646\u06CC\u0627",
            "tr" to "Hayat\u0131n ilki de sonu da Allah'\u0131nd\u0131r. Qur\u2019an \u02BFAli",
            "ur" to "\u0628\u062E\u0634\u0646\u06D2 \u0648\u0627\uFEFB \uFEC7\uFEC6\uFE9B\uFE9A\uFB57\uFB8A\uFE82\uFEA6\uFECE \uFD3E\uFD3F",
            "hi" to "\u0914\u0930 \u092C\u0921\u093C\u0940 \u0906\u0901\u0916\u094B\u0902\u0935\u093E\u0932\u0940 \u0939\u0942\u0930\u0947\u0902, \u0915\u093C\u0941\u0930\u0906\u0928 \u0958",
        ).forEach { (code, row) ->
            assertEquals(TranslationSearchFold.fold(code, row), row.map { TranslationSearchFold.fold(code, it.toString()) }.joinToString(""))
        }
    }

    // Every other translation is compared as it is written, beyond case and its apostrophes.
    @Test
    fun aLatinScriptTranslationIsLeftAsTyped() {
        assertEquals("caf\u00E9", TranslationSearchFold.fold("ms", "caf\u00E9"))
        assertEquals("caf\u00E9", TranslationSearchFold.fold("tr", "caf\u00E9"))
        assertEquals("caf\u00E9", TranslationSearchFold.fold("en", "caf\u00E9"))
        assertEquals("Al-Quran", TranslationSearchFold.fold("ms", "Al-Quran"))
    }

    // fr.hamidullah writes an accent on 18,872 of its 163,528 words (Ramad\u00E2n in 2:185), and a
    // reader on a phone often types none: each accented letter, either case, folds to its base letter, one
    // character to one, and the ligatures \u0153 and \u00E6 stay as they are.
    @Test
    fun aFrenchWordFoldsWithoutItsAccents() {
        assertEquals("ramadan", TranslationSearchFold.fold("fr", "Ramad\u00E2n".lowercase()))
        assertEquals("priere", TranslationSearchFold.fold("fr", "pri\u00E8re"))
        assertEquals("etre", TranslationSearchFold.fold("fr", "\u00EAtre"))
        assertEquals("ETRE", TranslationSearchFold.fold("fr", "\u00CATRE"))
        assertEquals(
            "aaaeeeeiioouuuyc",
            TranslationSearchFold.fold("fr", "\u00E0\u00E2\u00E4\u00E9\u00E8\u00EA\u00EB\u00EE\u00EF\u00F4\u00F6\u00F9\u00FB\u00FC\u00FF\u00E7"),
        )
        assertEquals(
            "AAAEEEEIIOOUUUYC",
            TranslationSearchFold.fold("fr", "\u00C0\u00C2\u00C4\u00C9\u00C8\u00CA\u00CB\u00CE\u00CF\u00D4\u00D6\u00D9\u00DB\u00DC\u0178\u00C7"),
        )
        assertEquals("\u0153uvre \u00E6ther", TranslationSearchFold.fold("fr", "\u0153uvre \u00E6ther"))
        // Only French reads the accents away.
        for (code in listOf("en", "tr", "ms", "id")) assertEquals("pri\u00E8re", TranslationSearchFold.fold(code, "pri\u00E8re"), code)
    }

    // Bengali as a keyboard types it and as bn.bengali writes it. A keyboard types the vowel signs
    // o and au as one code point each (U+09CB, U+09CC), where the translation mostly writes the two
    // Unicode decomposes them into; and it types ya, rra and rha with a nukta as the letter and the
    // nukta U+09BC, where the translation writes one code point (U+09DF, U+09DC, U+09DD). Each pair,
    // words of the translation, folds alike.
    @Test
    fun aBengaliWordFoldsAlikeAsTypedAndAsTheTranslationWritesIt() {
        listOf(
            "\u09B0\u09CB\u09AF\u09BE" to "\u09B0\u09C7\u09BE\u09AF\u09BE",
            "\u09AA\u09CC\u099B\u09C7" to "\u09AA\u09C7\u09D7\u099B\u09C7",
            "\u09B9\u09AF\u09BC" to "\u09B9\u09DF",
            "\u099B\u09BE\u09A1\u09BC\u09BE" to "\u099B\u09BE\u09DC\u09BE",
            "\u09A6\u09C3\u09A2\u09BC" to "\u09A6\u09C3\u09DD",
        ).forEach { (typed, written) ->
            assertEquals(TranslationSearchFold.fold("bn", written), TranslationSearchFold.fold("bn", typed), typed)
        }
    }

    // Urdu as a keyboard types it and as ur.junagarhi writes it: the heh goal U+06C1 where the
    // translation writes the Arabic heh U+0647 (its more) and a reader may type the hamza form U+06C2
    // (surah-e), the round taa U+06C3 where it writes the taa marbuta U+0629 with a superscript alef
    // (zakat), an Arabic keyboard's yeh U+064A, alef maksura U+0649 and kaf U+0643 against the Urdu
    // yeh and keheh (Yahya, Musa, kitab), and a word without its superscript alef (Rahman). Each
    // pair folds alike.
    @Test
    fun anUrduWordFoldsAlikeAsTypedAndAsTheTranslationWritesIt() {
        listOf(
            "\u0632\u06CC\u0627\u062F\u06C1" to "\u0632\u06CC\u0627\u062F\u0647",
            "\u0633\u0648\u0631\u06C1" to "\u0633\u0648\u0631\u06C2",
            "\u0632\u06A9\u0648\u06C3" to "\u0632\u06A9\u0648\u0670\u0629",
            "\u06CC\u062D\u06CC" to "\u06CC\u062D\u064A\u0670",
            "\u0645\u0648\u0633\u0649" to "\u0645\u0648\u0633\u06CC\u0670",
            "\u0643\u062A\u0627\u0628" to "\u06A9\u062A\u0627\u0628",
            "\u0631\u062D\u0645\u0646" to "\u0631\u062D\u0645\u0670\u0646",
        ).forEach { (typed, written) ->
            assertEquals(TranslationSearchFold.fold("ur", written), TranslationSearchFold.fold("ur", typed), typed)
        }
    }

    // ur.junagarhi writes an izafat's hamza as the high hamza U+0674 after the heh goal or the yeh (34
    // times); a keyboard types the heh goal with a hamza U+06C2, or the heh goal and the hamza mark
    // U+0654, or leaves the izafat out. The record of deeds and the life of this world, each four or
    // three ways, fold alike.
    @Test
    fun anUrduIzafatFoldsAlikeWithTheHighHamzaTheHamzaHehOrNone() {
        val record = "\u0646\u0627\u0645\u06C1"
        val stored = TranslationSearchFold.fold("ur", record + "\u0674")
        for (typed in listOf("\u0646\u0627\u0645\u06C2", record + "\u0654", record)) {
            assertEquals(stored, TranslationSearchFold.fold("ur", typed), typed)
        }
        val life = "\u0632\u0646\u062F\u06AF\u0627\u0646\u06CC"
        val storedLife = TranslationSearchFold.fold("ur", life + "\u0674")
        for (typed in listOf(life + "\u0654", life)) {
            assertEquals(storedLife, TranslationSearchFold.fold("ur", typed), typed)
        }
    }

    // A word typed without the apostrophe its translation writes, or with another one: Saheeh's
    // Qur'an typed as quran or with a phone's curly apostrophe, Ka'bah with each mark a keyboard or a
    // transliteration puts there, Diyanet's Allah'(dotless i)n typed without it, and Hamidullah's
    // qu'il with the curly one. Each folds alike, as the search lowers and folds it.
    @Test
    fun aWordFoldsAlikeWithItsApostropheOrWithout() {
        val quran = TranslationSearchFold.searchForm("en", "Qur'an")
        for (typed in listOf("quran", "qur\u2019an", "qur\u2018an")) assertEquals(quran, TranslationSearchFold.searchForm("en", typed), typed)
        val kabah = TranslationSearchFold.searchForm("en", "kabah")
        for (mark in "\u0027\u2018\u2019\u02BC\u02BE\u02BF\u0060\u00B4") {
            assertEquals(kabah, TranslationSearchFold.searchForm("en", "Ka" + mark + "bah"), mark.code.toString(16))
        }
        assertEquals(TranslationSearchFold.searchForm("tr", "Allah'\u0131n"), TranslationSearchFold.searchForm("tr", "allah\u0131n"))
        assertEquals(TranslationSearchFold.searchForm("fr", "qu'il"), TranslationSearchFold.searchForm("fr", "qu\u2019il"))
    }


    // ur.junagarhi writes Arabic presentation forms in 1,707 rows (the lam alef U+FEFB 1,628 times),
    // where an Urdu keyboard types the letters themselves: each form folds to them, and the ornate
    // parentheses (U+FD3E and U+FD3F) stay as they are.
    @Test
    fun anUrduPresentationFormFoldsToTheLettersAKeyboardTypes() {
        listOf(
            0xFEFB to "\u0644\u0627",
            0xFEC7 to "\u0638",
            0xFEC6 to "\u0638",
            0xFE9B to "\u062B",
            0xFE9A to "\u062B",
            0xFB57 to "\u067E",
            0xFB8A to "\u0698",
            0xFE82 to "\u0622",
            0xFEA6 to "\u062E",
            0xFECE to "\u063A",
        ).forEach { (form, letters) ->
            assertEquals(letters, TranslationSearchFold.fold("ur", Char(form).toString()), form.toString(16))
        }
        for (bracket in listOf(0xFD3E, 0xFD3F)) {
            assertEquals(Char(bracket).toString(), TranslationSearchFold.fold("ur", Char(bracket).toString()))
        }
    }


    // hi.farooq writes the candrabindu (U+0901) 2,836 times, in its words for eye, here and mother,
    // where a Hindi keyboard is often typed with the anusvara (U+0902): each folds alike either way.
    @Test
    fun aHindiWordFoldsAlikeWithItsCandrabinduOrAnAnusvara() {
        for (typed in listOf("\u0906\u0902\u0916", "\u092F\u0939\u093E\u0902", "\u092E\u093E\u0902")) {
            val written = typed.replace(Char(0x0902), Char(0x0901))
            assertEquals(TranslationSearchFold.fold("hi", typed), TranslationSearchFold.fold("hi", written), typed)
        }
    }


    // Saheeh spells the month Ramadhan (2:185), and an English reader types ramadan: the search looks
    // for both, in English only, and for what was typed alone when it holds no alias.
    @Test
    fun anEnglishReadersRamadanIsLookedForAsSaheehSpellsItToo() {
        assertEquals(listOf("ramadan", "ramadhan"), TranslationSearchFold.needles("en", "Ramadan"))
        assertEquals(listOf("month of ramadan", "month of ramadhan"), TranslationSearchFold.needles("en", " month of ramadan "))
        assertEquals(listOf("ramadhan"), TranslationSearchFold.needles("en", "ramadhan"))
        assertEquals(listOf("ramadan"), TranslationSearchFold.needles("ms", "ramadan"))
        assertEquals(emptyList(), TranslationSearchFold.needles("en", "  "))
    }

    // Kemenag writes Ramadhan in 2:185 and an Indonesian reader types ramadan: the search looks for
    // both, in Indonesian too. Malay writes Ramadan itself and Turkish Ramazan: neither gets the alias.
    @Test
    fun anIndonesianReadersRamadanIsLookedForAsKemenagSpellsItToo() {
        assertEquals(listOf("ramadan", "ramadhan"), TranslationSearchFold.needles("id", "Ramadan"))
        assertEquals(listOf("bulan ramadan", "bulan ramadhan"), TranslationSearchFold.needles("id", " bulan ramadan "))
        assertEquals(listOf("ramadhan"), TranslationSearchFold.needles("id", "ramadhan"))
        assertEquals(listOf("ramadan"), TranslationSearchFold.needles("ms", "ramadan"))
        assertEquals(listOf("ramazan"), TranslationSearchFold.needles("tr", "ramazan"))
    }
}

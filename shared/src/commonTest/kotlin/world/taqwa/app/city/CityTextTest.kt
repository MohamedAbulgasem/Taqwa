package world.taqwa.app.city

import world.taqwa.app.quran.TranslationSearchFold
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Every folding rule of design spec §4, in the words of the examples that motivated it. */
class CityTextTest {

    @Test
    fun turkishDottedCapitalFoldsToPlainI() {
        // `İ`.lowercase() is locale-invariant in Kotlin: "i" plus U+0307, which the
        // combining-mark strip then removes. Typing "istanbul" has to find İstanbul.
        assertEquals("istanbul", CityText.fold("İstanbul"))
        assertEquals(CityText.fold("Istanbul"), CityText.fold("İstanbul"))
    }

    @Test
    fun turkishDotlessIFoldsToPlainI() {
        assertEquals("izmir", CityText.fold("Izmır"))
    }

    @Test
    fun umlautsAndTheRestOfTheLatinMarksFoldToTheirBareLetters() {
        assertEquals(CityText.fold("Zurich"), CityText.fold("Zürich"))
        assertEquals("zurich", CityText.fold("Zürich"))
        assertEquals("malaga", CityText.fold("Málaga"))
        assertEquals("goteborg", CityText.fold("Göteborg"))
        assertEquals("sao paulo", CityText.fold("São Paulo"))
        assertEquals("nimes", CityText.fold("Nîmes"))
        assertEquals("arhus", CityText.fold("Århus"))
        assertEquals("besancon", CityText.fold("Besançon"))
        assertEquals("gaziantep", CityText.fold("Gaziantep"))
        assertEquals("sanliurfa", CityText.fold("Şanlıurfa"))
        assertEquals("nurnberg", CityText.fold("Nürnberg"))
        assertEquals("brondby", CityText.fold("Brøndby"))
        assertEquals("lod", CityText.fold("Łód"))
        assertEquals("cacak", CityText.fold("Čačak"))
        assertEquals("zilina", CityText.fold("Žilina"))
        assertEquals("dakovo", CityText.fold("Đakovo"))
    }

    @Test
    fun theLettersThatExpandToTwoDoSo() {
        assertEquals("grossenhain", CityText.fold("Großenhain"))
        assertEquals("aeroskobing", CityText.fold("Ærøskøbing"))
        assertEquals("oeuf", CityText.fold("Œuf"))
    }

    @Test
    fun combiningMarksAreStrippedEvenWhenTheyAreNotPrecomposed() {
        // "Zürich" typed as u + U+0308 rather than as ü.
        assertEquals("zurich", CityText.fold("Zürich"))
    }

    @Test
    fun arabicHarakatAreInvisibleToSearch() {
        assertEquals("مكه", CityText.fold("مَكَّة"))
        assertEquals(CityText.fold("مكة"), CityText.fold("مكه"))
    }

    @Test
    fun arabicAlefVariantsAndAlefMaksuraFold() {
        assertEquals(CityText.fold("الاسكندريه"), CityText.fold("الإسكندرية"))
        assertEquals(CityText.fold("عيسي"), CityText.fold("عيسى"))
        assertEquals("ا", CityText.fold("ٱ"))
        assertEquals("ا", CityText.fold("آ"))
    }

    @Test
    fun aPersianOrUrduKeyboardsYehAndKehehFoldToTheArabicLetters() {
        // «م\u06A9ه», as a Persian keyboard types Makkah, finds the Arabic «مكة».
        assertEquals(CityText.fold("مكة"), CityText.fold("م\u06A9ه"))
        assertEquals("ي", CityText.fold("\u06CC"))
        assertEquals("ك", CityText.fold("\u06A9"))
    }

    @Test
    fun devanagariNuktaIsInvisibleToSearch() {
        // फ़ precomposed (\u095E), as the bare letter and the nukta (NFC's form), and bare.
        val bare = CityText.fold("\u092B\u0948\u0938\u0932\u093E\u092C\u093E\u0926")
        assertEquals(bare, CityText.fold("\u095E\u0948\u0938\u0932\u093E\u092C\u093E\u0926"))
        assertEquals(bare, CityText.fold("\u092B\u093C\u0948\u0938\u0932\u093E\u092C\u093E\u0926"))
        for ((composed, letter) in listOf("\u0958" to "\u0915", "\u095B" to "\u091C", "\u095F" to "\u092F")) {
            assertEquals(letter, CityText.fold(composed))
        }
    }

    @Test
    fun tatweelIsRemoved() {
        assertEquals("طرابلس", CityText.fold("طـــرابلس"))
        assertEquals(CityText.fold("طرابلس"), CityText.fold("طـرابـلس"))
    }

    @Test
    fun superscriptAlefIsRemoved() {
        assertEquals("الرحمن", CityText.fold("الرحمٰن"))
    }

    @Test
    fun whitespaceIsCollapsedAndTrimmed() {
        assertEquals("cape town", CityText.fold("  Cape   Town \n"))
        assertEquals("new york city", CityText.fold("New\tYork  City"))
    }

    @Test
    fun emptyAndBlankFoldToNothing() {
        assertEquals("", CityText.fold(""))
        assertEquals("", CityText.fold("   "))
        assertEquals("", CityText.fold("ًْ"))
    }

    @Test
    fun punctuationOtherThanApostrophesAndHyphensSurvives() {
        // Nothing else in the rules removes punctuation, so a punctuation-only query stays
        // non-empty and simply matches no city — it must not fold to "" and be read as blank.
        assertEquals("...", CityText.fold("..."))
        assertTrue(CityText.fold("...").isNotEmpty())
        // A full stop after a letter reads as a space (spec §4, amendment 4): "st johns" below.
        assertEquals("st johns", CityText.fold("St. John's"))
    }

    // Amended 10 September 2026 (spec §4). The bundle spells the apostrophe four different ways
    // and nobody types any of them, and a hyphen is a word break to a searcher.

    @Test
    fun apostrophesAreDroppedInAllFourSpellingsTheBundleUses() {
        assertEquals("xian", CityText.fold("Xi\u2019an"))
        assertEquals("xian", CityText.fold("Xi'an"))
        assertEquals("xian", CityText.fold("Xi\u2018an"))
        assertEquals("xian", CityText.fold("Xi\u02BBan"))
        assertEquals("xian", CityText.fold("Xi\u02BCan"))
    }

    @Test
    fun hyphensBecomeSpacesSoATwoWordQueryFindsAHyphenatedName() {
        assertEquals("saint denis", CityText.fold("Saint-Denis"))
        assertEquals(CityText.fold("Saint Denis"), CityText.fold("Saint-Denis"))
        // The en dash the data also uses.
        assertEquals("saint denis", CityText.fold("Saint\u2013Denis"))
        // And a trailing hyphen collapses with the whitespace rather than leaving a space behind.
        assertEquals("denis", CityText.fold("-Denis-"))
    }

    // The generated table (spec §4): every Latin letter whose NFD decomposition is one ASCII
    // letter plus combining marks, not the 28 that were curated by hand.

    @Test
    fun theGeneratedTableCoversTheMarkedLettersTheBundleActuallyUses() {
        assertEquals("thane", CityText.fold("Th\u0101ne"))
        assertEquals("ota", CityText.fold("\u014Cta"))
        assertEquals("nis", CityText.fold("Ni\u0161"))
        assertEquals("ha noi", CityText.fold("H\u00E0 N\u1ED9i"))
        assertEquals("wroclaw", CityText.fold("Wroc\u0142aw"))
        assertEquals("krakow", CityText.fold("Krak\u00F3w"))
        assertEquals("saidpur", CityText.fold("Sa\u00EFdpur"))
        assertEquals("bac giang", CityText.fold("B\u1EAFc Giang"))
    }

    @Test
    fun theStrokeLettersNoDecompositionCanReachAreStillFolded() {
        assertEquals("dakovo", CityText.fold("\u0110akovo"))
        assertEquals("hal", CityText.fold("\u0126al"))
        assertEquals("torshavn", CityText.fold("T\u00F3rshavn"))
        assertEquals("dd", CityText.fold("\u00D0\u00F0"))
        assertEquals("e", CityText.fold("\u018F"))
        assertEquals("t", CityText.fold("\u0166"))
        assertEquals("n", CityText.fold("\u014A"))
    }

    @Test
    fun foldingIsIdempotent() {
        val once = CityText.fold("İstanbul  Zürich مَكَّة")
        assertEquals(once, CityText.fold(once))
    }

    @Test
    fun bengaliNuktaLettersFoldTheSameWhicheverWayTheyAreWritten() {
        // Cairo as GeoNames wrote it, its ya-nukta precomposed, and in Unicode's composed form (NFC).
        assertEquals(CityText.fold("\u0995\u09BE\u09DF\u09B0\u09CB"), CityText.fold("\u0995\u09BE\u09AF\u09BC\u09B0\u09CB"))
        assertEquals(CityText.fold("\u09A1\u09BC"), CityText.fold("\u09DC"))
        assertEquals(CityText.fold("\u09A2\u09BC"), CityText.fold("\u09DD"))
    }

    // Persian, Hindi and Urdu (CityText.fold with the language): the city search folds a name in one of them as the Quran
    // translation search does (TranslationSearchFold), Urdu's he's as one besides, and every other language exactly as before.

    @Test
    fun persianFoldReadsAnArabicKeyboardsYehAndKafAsPersians() {
        assertEquals(CityText.fold("\u06A9\u0631\u062C", "fa"), CityText.fold("\u0643\u0631\u062C", "fa"))
        assertEquals(CityText.fold("\u0634\u06CC\u0631\u0627\u0632", "fa"), CityText.fold("\u0634\u064A\u0631\u0627\u0632", "fa"))
    }

    @Test
    fun persianFoldDropsTheNonJoinerAndTheHarakat() {
        // A name written with the zero-width non-joiner is found typed without it, and the other way round.
        assertEquals(CityText.fold("\u0631\u06CC\u0634\u0647\u0631", "fa"), CityText.fold("\u0631\u06CC\u200C\u0634\u0647\u0631", "fa"))
        assertEquals(CityText.fold("\u062A\u0647\u0631\u0627\u0646", "fa"), CityText.fold("\u062A\u0650\u0647\u0652\u0631\u0627\u0646", "fa"))
        // Without the language the non-joiner stays, as it always has.
        assertTrue(CityText.fold("\u0631\u06CC\u200C\u0634\u0647\u0631") != CityText.fold("\u0631\u06CC\u0634\u0647\u0631"))
    }

    @Test
    fun hindiFoldFindsANameWithOrWithoutItsNukta() {
        val bare = CityText.fold("\u0917\u093E\u091C\u093F\u092F\u093E\u092C\u093E\u0926", "hi")
        assertEquals(bare, CityText.fold("\u0917\u093C\u093E\u091C\u093C\u093F\u092F\u093E\u092C\u093E\u0926", "hi"))
        assertEquals(bare, CityText.fold("\u095A\u093E\u095B\u093F\u092F\u093E\u092C\u093E\u0926", "hi"))
    }

    @Test
    fun everyOtherLanguageFoldsAsBefore() {
        val names = listOf("İstanbul", "\u0634\u064A\u0631\u0627\u0632", "\u0631\u06CC\u200C\u0634\u0647\u0631", "\u09B0\u200C\u09CD\u09AF", "\u0917\u093C\u093E\u091C\u093C\u093F\u092F\u093E\u092C\u093E\u0926", "Zürich")
        for (language in listOf("", "en", "ar", "fr", "tr", "id", "bn", "ms")) {
            for (name in names) assertEquals(CityText.fold(name), CityText.fold(name, language), "$language $name")
        }
    }

    // WP31 (city search punctuation), a delimited block.

    @Test
    fun theBacktickAndTheOtherModifierApostrophesAreDroppedLikeTheOtherApostrophes() {
        // Two bundled names carry a backtick: Al-`Ula and Giv`at H̱ananya. Nobody types it.
        assertEquals("al ula", CityText.fold("Al-\u0060Ula"))
        assertEquals("givat hananya", CityText.fold("Giv\u0060at H\u0331ananya"))
        for (mark in listOf('\u0060', '\u00B4', '\u02BE', '\u02BF')) {
            assertEquals("alula", CityText.fold("Al${mark}Ula"), "U+${mark.code.toString(16)}")
        }
    }

    @Test
    fun everyApostropheTheTranslationSearchDropsIsDroppedHereToo() {
        for (mark in TranslationSearchFold.APOSTROPHES) {
            assertEquals("alula", CityText.fold("Al${mark}Ula"), "U+${mark.code.toString(16)}")
            for (language in listOf("", "en", "ar", "ur", "bn", "fa", "hi")) {
                assertEquals("alula", CityText.fold("Al${mark}Ula", language), "$language U+${mark.code.toString(16)}")
            }
        }
    }

    @Test
    fun aBacktickQueryAndAPlainNameFoldAlikeUnderPersianAndHindi() {
        // The name is folded without a language when the list is parsed, the query with one.
        for (language in listOf("fa", "hi")) {
            assertEquals(CityText.fold("Al-\u0060Ula"), CityText.fold("Al-\u0060Ula", language), language)
            assertEquals(CityText.fold("Al-\u0060Ula"), CityText.fold("al ula", language), language)
        }
    }

    @Test
    fun aFullStopAfterALetterOrDigitReadsAsASpace() {
        assertEquals(CityText.fold("St Louis"), CityText.fold("St. Louis"))
        assertEquals("st louis", CityText.fold("St. Louis"))
        assertEquals("st james", CityText.fold("St.James"))
        assertEquals("sault ste marie", CityText.fold("Sault Ste. Marie"))
        assertEquals("jose c paz", CityText.fold("Jos\u00E9 C. Paz"))
        assertEquals("route 66 city", CityText.fold("Route 66. City"))
    }

    @Test
    fun aFullStopAfterAMarkedLetterOrAVowelSignReadsAsASpaceToo() {
        // A Devanagari vowel sign is a mark, not a letter, and ends many Hindi abbreviations.
        assertEquals("\u0938\u0947 \u092C\u0940", CityText.fold("\u0938\u0947.\u092C\u0940"))
        assertEquals("zurich a", CityText.fold("Z\u00FCrich. A"))
    }

    @Test
    fun aFullStopWithNoLetterBeforeItSurvives() {
        assertEquals("...", CityText.fold("..."))
        assertEquals(".5", CityText.fold(".5"))
        assertEquals("st", CityText.fold("St."))
    }

    @Test
    fun bracketsAndSlashesReadAsSpaces() {
        assertEquals("frankfurt oder", CityText.fold("Frankfurt (Oder)"))
        assertEquals(CityText.fold("Frankfurt (Oder)"), CityText.fold("frankfurt oder"))
        assertEquals("biel bienne", CityText.fold("Biel/Bienne"))
        assertEquals("gasteiz vitoria", CityText.fold("Gasteiz / Vitoria"))
        assertEquals("halle saale", CityText.fold("Halle (Saale)"))
    }

    @Test
    fun aQueryOfNothingButBracketsAndSlashesFoldsToNothing() {
        assertEquals("", CityText.fold("()/"))
        assertEquals("", CityText.fold(" ( ) "))
    }

    // WP70 (Urdu city names), a delimited block. Escapes, as the he's look alike: U+06C1 is Urdu's plain he, U+06BE its
    // do-chashmi he, U+0647 the Arabic one, U+06C2 the plain he with a hamza, U+06C3 the round taa, U+0629 Arabic's.

    @Test
    fun urduFoldReadsWhicheverHeIsTypedAsOne() {
        val lahore = CityText.fold("\u0644\u0627\u06C1\u0648\u0631", "ur")
        assertEquals(lahore, CityText.fold("\u0644\u0627\u06BE\u0648\u0631", "ur"))
        assertEquals(lahore, CityText.fold("\u0644\u0627\u0647\u0648\u0631", "ur"))
        // Bhopal, its breathed b typed with any of the three.
        val bhopal = CityText.fold("\u0628\u06BE\u0648\u067E\u0627\u0644", "ur")
        assertEquals(bhopal, CityText.fold("\u0628\u06C1\u0648\u067E\u0627\u0644", "ur"))
        assertEquals(bhopal, CityText.fold("\u0628\u0647\u0648\u067E\u0627\u0644", "ur"))
    }

    @Test
    fun urduFoldReadsAWordsLastHeWithAHamzaOrAsARoundTaaToo() {
        // Quetta, whose last he a keyboard's own suggestions may write as U+06C2 or U+06C3, or as a he and a hamza mark.
        val quetta = CityText.fold("\u06A9\u0648\u0626\u0679\u06C1", "ur")
        for (end in listOf("\u06C2", "\u06C3", "\u0629", "\u06C1\u0654")) {
            assertEquals(quetta, CityText.fold("\u06A9\u0648\u0626\u0679$end", "ur"), "U+${end.first().code.toString(16)}")
        }
    }

    @Test
    fun urduFoldReadsAnArabicKeyboardsYehAndKafAndDropsTheHarakat() {
        assertEquals(CityText.fold("\u06A9\u0631\u0627\u0686\u06CC", "ur"), CityText.fold("\u0643\u0631\u0627\u0686\u064A", "ur"))
        assertEquals(CityText.fold("\u06A9\u0631\u0627\u0686\u06CC", "ur"), CityText.fold("\u0643\u0631\u0627\u0686\u0649", "ur"))
        assertEquals(CityText.fold("\u0645\u0644\u062A\u0627\u0646", "ur"), CityText.fold("\u0645\u064F\u0644\u062A\u0627\u0646", "ur"))
    }

    @Test
    fun urduFoldDropsTheNonJoinerAsPersiansDoes() {
        // Juneau as GeoNames had it, with a zero-width non-joiner that nobody types, and as the list writes it.
        assertEquals(CityText.fold("\u062C\u0648\u0646\u06CC\u0627\u0624", "ur"), CityText.fold("\u062C\u0648\u0646\u06CC\u0627\u200C\u0624", "ur"))
    }

    @Test
    fun urduFoldLeavesTheOtherLettersApart() {
        // Only the he's are one: a dental and a retroflex t, a plain and a nasal n, and the two yehs stay two letters.
        for ((a, b) in listOf("\u062A" to "\u0679", "\u0646" to "\u06BA", "\u06CC" to "\u06D2", "\u062F" to "\u0688")) {
            assertTrue(CityText.fold(a, "ur") != CityText.fold(b, "ur"), "$a $b")
        }
    }

    @Test
    fun onlyUrduReadsTheHesAsOne() {
        for (language in listOf("", "en", "ar", "fr", "tr", "id", "bn", "ms", "fa", "hi")) {
            for (he in listOf("\u06C1", "\u06BE", "\u06C3")) {
                assertEquals(he, CityText.fold(he, language), "$language U+${he.first().code.toString(16)}")
            }
        }
    }

    @Test
    fun aLatinQueryFoldsUnderUrduAsTheEnglishNamesDo() {
        // The English names are folded without a language when the list is parsed, the query with one.
        for (name in listOf("Zürich", "St. John's", "Al-\u0060Ula", "İstanbul", "Frankfurt (Oder)", "Lahore")) {
            assertEquals(CityText.fold(name), CityText.fold(name, "ur"), name)
        }
    }
}

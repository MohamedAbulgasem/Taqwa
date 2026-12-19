package world.taqwa.app.feature.quran

import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The translation snippet's highlight, which lights what the translation search matched, in the
 * search's own terms: case as the translation's language lowers it, and the letters, marks and
 * apostrophes [world.taqwa.app.quran.TranslationSearchFold] folds, each match lit with every mark it
 * carries. The Hindi, Persian, Bengali and Urdu words are written as escapes, since a precomposed
 * and a decomposed letter look alike, and so do the Arabic and the Persian or Urdu yeh and kaf.
 */
class SearchHighlightTest {
    private val style = SpanStyle(fontWeight = FontWeight.SemiBold)

    /** The styled ranges as the substrings they cover, which is what the row actually shows. */
    private fun highlighted(text: String, query: String, language: String = "en"): List<String> =
        highlightMatches(text, query, language, style).spanStyles.map { text.substring(it.start, it.end) }

    // The opening of hi.farooq's ayah 204 of al-A'raf. Its क़ुरआन is written as the stored NFC text
    // writes it, क and the nukta U+093C; a reader often types कुरआन, the dot left out, and a pasted
    // text or some keyboards give क़ as the one code point U+0958.
    private val hindi = "\u091C\u092C \u0915\u093C\u0941\u0930\u0906\u0928 \u092A\u0922\u093C\u093E \u091C\u093E\u090F"
    private val quranWritten = "\u0915\u093C\u0941\u0930\u0906\u0928"
    private val quranTyped = "\u0915\u0941\u0930\u0906\u0928"
    private val quranPrecomposed = "\u0958\u0941\u0930\u0906\u0928"

    // The opening of Khorramdel's ayah 29 of al-Fath: محمّد with a shadda on its mim, which a reader
    // seldom types, فرستاده‌ی with a non-joiner after its heh, which many keyboards never type, and
    // the Persian keheh and yeh.
    private val persian = "\u0645\u062D\u0645\u0651\u062F \u0641\u0631\u0633\u062A\u0627\u062F\u0647\u200C\u06CC \u062E\u062F\u0627 \u0627\u0633\u062A\u060C \u0648 \u06A9\u0633\u0627\u0646\u06CC \u06A9\u0647 \u0628\u0627 \u0627\u0648 \u0647\u0633\u062A\u0646\u062F"
    private val muhammadWritten = "\u0645\u062D\u0645\u0651\u062F"
    private val muhammadTyped = "\u0645\u062D\u0645\u062F"

    @Test
    fun everyOccurrenceIsStyled() {
        val text = "The Entirely Merciful, the Especially Merciful"
        val result = highlightMatches(text, "Merciful", "en", style)
        assertEquals(text, result.text)
        assertEquals(listOf("Merciful", "Merciful"), highlighted(text, "Merciful"))
        assertTrue(result.spanStyles.all { it.item == style })
    }

    @Test
    fun matchingIgnoresCaseAndKeepsTheTextsOwn() {
        val text = "In the name of Allah, the Entirely Merciful"
        assertEquals(listOf("Merciful"), highlighted(text, "merciful"))
        assertEquals(text, highlightMatches(text, "MERCIFUL", "en", style).text)
    }

    @Test
    fun surroundingSpaceIsIgnoredLikeTheSearchItself() {
        assertEquals(listOf("praise"), highlighted("All praise is due to Allah", "  praise "))
    }

    @Test
    fun emptyOrBlankQueryLeavesThePlainText() {
        val text = "All praise is due to Allah"
        assertEquals(emptyList(), highlightMatches(text, "", "en", style).spanStyles)
        assertEquals(emptyList(), highlightMatches(text, "   ", "en", style).spanStyles)
        assertEquals(text, highlightMatches(text, "", "en", style).text)
    }

    @Test
    fun aQueryThatIsNotThereChangesNothing() {
        val text = "All praise is due to Allah"
        val result = highlightMatches(text, "merciful", "en", style)
        assertEquals(text, result.text)
        assertEquals(emptyList(), result.spanStyles)
    }

    // Diyanet's sentence-initial İman, which the search finds for iman by lowering the Turkish way,
    // and which the highlight already lit before it folded as the search does.
    @Test
    fun aTurkishQueryLightsTheDottedCapital() {
        assertEquals(listOf("\u0130man"), highlighted("\u0130man eden sihirbazlar:", "iman", "tr"))
    }

    // Words of the Urdu translation's third ayah of al-Fatihah, which the Urdu fold leaves as they
    // are: an Urdu query lights its words as it always did.
    @Test
    fun anUrduQueryLightsItsWordsAsWritten() {
        val text = "\u0628\u0691\u0627 \u0645\u06C1\u0631\u0628\u0627\u0646 \u0646\u06C1\u0627\u06CC\u062A \u0631\u062D\u0645 \u06A9\u0631\u0646\u06D2"
        assertEquals(listOf("\u0646\u06C1\u0627\u06CC\u062A"), highlighted(text, "\u0646\u06C1\u0627\u06CC\u062A", "ur"))
        assertEquals(listOf("\u0631\u062D\u0645"), highlighted(text, "\u0631\u062D\u0645", "ur"))
    }

    // A reader's कुरआन finds the ayah, and the written word is lit whole, its nukta too.
    @Test
    fun aHindiQueryWithoutTheNuktaLightsTheWordWithIt() {
        assertEquals(hindi, highlightMatches(hindi, quranTyped, "hi", style).text)
        assertEquals(listOf(quranWritten), highlighted(hindi, quranTyped, "hi"))
    }

    // The precomposed क़ against क and the nukta sign, both ways round.
    @Test
    fun aPrecomposedAndADecomposedNuktaLetterLightEachOther() {
        assertEquals(listOf(quranWritten), highlighted(hindi, quranPrecomposed, "hi"))
        assertEquals(listOf(quranPrecomposed), highlighted(hindi.replace(quranWritten, quranPrecomposed), quranWritten, "hi"))
    }

    // The fold drops the shadda, a tatweel and a superscript alef, so each word is lit whole with
    // them, and a query that carries the shadda lights a word written without it.
    @Test
    fun aPersianQueryWithoutItsMarksLightsTheWordWithThem() {
        assertEquals(persian, highlightMatches(persian, muhammadTyped, "fa", style).text)
        assertEquals(listOf(muhammadWritten), highlighted(persian, muhammadTyped, "fa"))
        val stretched = "\u0645\u0640\u062D\u0645\u0651\u062F"
        assertEquals(listOf(stretched), highlighted(persian.replace(muhammadWritten, stretched), muhammadTyped, "fa"))
        assertEquals(listOf("\u0631\u062D\u0645\u0670\u0646"), highlighted("\u062E\u062F\u0627\u0648\u0646\u062F \u0631\u062D\u0645\u0670\u0646", "\u0631\u062D\u0645\u0646", "fa"))
        assertEquals(listOf(muhammadTyped), highlighted(persian.replace(muhammadWritten, muhammadTyped), muhammadWritten, "fa"))
    }

    // An Arabic keyboard's kaf, and its alef maksura or yeh, where Khorramdel writes the Persian
    // keheh and yeh: کسانی typed as كسانى or as كساني.
    @Test
    fun aPersianQueryTypedOnAnArabicKeyboardLightsThePersianLetters() {
        assertEquals(listOf("\u06A9\u0633\u0627\u0646\u06CC"), highlighted(persian, "\u0643\u0633\u0627\u0646\u0649", "fa"))
        assertEquals(listOf("\u06A9\u0633\u0627\u0646\u06CC"), highlighted(persian, "\u0643\u0633\u0627\u0646\u064A", "fa"))
    }

    // A query without the non-joiner lights the written word, the non-joiner inside, and a query
    // with it lights a text that leaves it out.
    @Test
    fun aPersianQueryAcrossANonJoinerLightsTheWholeWord() {
        val written = "\u0641\u0631\u0633\u062A\u0627\u062F\u0647\u200C\u06CC"
        val typed = "\u0641\u0631\u0633\u062A\u0627\u062F\u0647\u06CC"
        assertEquals(listOf(written), highlighted(persian, typed, "fa"))
        assertEquals(listOf(typed), highlighted(persian.replace(written, typed), written, "fa"))
    }

    // A folded match found twice in one row is lit both times, each whole: words of Khorramdel's
    // ayah 76 of al-Baqarah, which names him twice.
    @Test
    fun aRepeatedFoldedMatchIsLitEachTime() {
        assertEquals(listOf(muhammadWritten, muhammadWritten), highlighted("\u0645\u062D\u0645\u0651\u062F \u067E\u06CC\u063A\u0645\u0628\u0631\u06CC \u0627\u0633\u062A \u0648 \u0635\u0641\u0627\u062A \u0645\u062D\u0645\u0651\u062F", muhammadTyped, "fa"))
    }

    // Matches that touch, written for the edge rather than taken from a translation: a mark the
    // fold dropped between them stays with the letter it sits on, and the next match starts at its
    // own letter.
    @Test
    fun adjacentMatchesSplitAtTheLetterNotTheMark() {
        assertEquals(listOf("\u0915\u093C", "\u0915\u093C"), highlighted("\u0915\u093C\u0915\u093C", "\u0915", "hi"))
        assertEquals(listOf(muhammadWritten, muhammadWritten), highlighted(muhammadWritten + muhammadWritten, muhammadTyped, "fa"))
        assertEquals(listOf("aa", "aa"), highlighted("aaaa", "aa"))
    }

    // जहाज़ closes hi.farooq's ayah 24 of ar-Rahman, and حجّ closes a Persian phrase: the match runs
    // to the text's last character, the mark on its last letter.
    @Test
    fun aMatchAtTheVeryEndOfTheTextIsLitWithItsLastMark() {
        assertEquals(listOf("\u091C\u0939\u093E\u091C\u093C"), highlighted("\u0924\u0930\u0939 \u0909\u0920\u0947 \u0939\u0941\u090F \u091C\u0939\u093E\u091C\u093C", "\u091C\u0939\u093E\u091C", "hi"))
        assertEquals(listOf("\u062D\u062C\u0651"), highlighted("\u0645\u0646\u0627\u0633\u06A9 \u062D\u062C\u0651", "\u062D\u062C", "fa"))
    }

    // The opening of bn.bengali's ayah 185 of al-Baqarah, as stored: its Quran with the vowel sign o
    // written as e then aa (U+09C7 U+09BE), and its hoyeche with ya-nukta as one code point
    // (U+09DF). A keyboard's Quran, its o one code point (U+09CB), lights the stored word whole, and
    // its hoy, the ya typed as ya and the nukta, lights the stored hoy.
    @Test
    fun aBengaliQueryTypedOnAKeyboardLightsTheStoredWordWhole() {
        val bengali = "\u09B0\u09AE\u09AF\u09BE\u09A8 \u09AE\u09BE\u09B8\u0987 \u09B9\u09B2 \u09B8\u09C7 \u09AE\u09BE\u09B8, \u09AF\u09BE\u09A4\u09C7 \u09A8\u09BE\u09AF\u09BF\u09B2 \u0995\u09B0\u09BE \u09B9\u09DF\u09C7\u099B\u09C7 \u0995\u09C7\u09BE\u09B0\u0986\u09A8,"
        assertEquals(listOf("\u0995\u09C7\u09BE\u09B0\u0986\u09A8"), highlighted(bengali, "\u0995\u09CB\u09B0\u0986\u09A8", "bn"))
        assertEquals(listOf("\u09B9\u09DF"), highlighted(bengali, "\u09B9\u09AF\u09BC", "bn"))
    }

    // The opening of the Urdu translation's ayah 51 of al-Baqarah: its Musa with the superscript alef
    // (U+0670), and its promise written with the Arabic heh (U+0647), where an Urdu keyboard types the
    // heh goal (U+06C1). Each typed word lights the written one whole, its mark too.
    @Test
    fun anUrduQueryLightsTheWrittenWordWithItsArabicHehOrSuperscriptAlef() {
        val urdu = "\u0627\u0648\u0631 \u06C1\u0645 \u0646\u06D2 (\u062D\u0636\u0631\u062A) \u0645\u0648\u0633\u06CC\u0670 \uFD3F\u0639\u0644\u06CC\u06C1 \u0627\u0644\u0633\u0644\u0627\u0645\uFD3E \u0633\u06D2 \u0686\u0627\u0644\u06CC\u0633 \u0631\u0627\u062A\u0648\u06BA \u06A9\u0627 \u0648\u0639\u062F\u0647"
        assertEquals(listOf("\u0645\u0648\u0633\u06CC\u0670"), highlighted(urdu, "\u0645\u0648\u0633\u06CC", "ur"))
        assertEquals(listOf("\u0648\u0639\u062F\u0647"), highlighted(urdu, "\u0648\u0639\u062F\u06C1", "ur"))
    }

    // The opening of Saheeh's 2:185: a reader's quran, or a phone's curly qur’an, lights the written
    // Qur'an whole, the apostrophe inside it too.
    @Test
    fun aWordTypedWithoutItsApostropheLightsTheWrittenWordWhole() {
        val saheeh = "The month of Ramadhan [is that] in which was revealed the Qur'an, a guidance for the people"
        assertEquals(listOf("Qur'an"), highlighted(saheeh, "quran"))
        assertEquals(listOf("Qur'an"), highlighted(saheeh, "qur\u2019an"))
    }

    // Diyanet's 53:25: an apostrophe ends the word before it, so allah lights Allah and not the
    // apostrophe after it, while allah(dotless i)n lights the written Allah'(dotless i)n.
    @Test
    fun aMatchEndingAtAnApostropheLightsTheWordWithoutIt() {
        val diyanet = "Hayat\u0131n ilki de sonu da Allah'\u0131nd\u0131r."
        assertEquals(listOf("Allah"), highlighted(diyanet, "allah", "tr"))
        assertEquals(listOf("Allah'\u0131n"), highlighted(diyanet, "allah\u0131n", "tr"))
    }


    // Hamidullah's 2:185 writes Ramad\u00E2n; a French reader types ramadan, or priere for pri\u00E8re, and the
    // lit span covers the written word exactly, accent included.
    @Test
    fun aFrenchQueryTypedWithoutAccentsLightsTheAccentedWordWhole() {
        val hamidullah = "(Ces jours sont) le mois de Ramad\u00E2n au cours duquel le Coran a \u00E9t\u00E9 descendu"
        assertEquals(listOf("Ramad\u00E2n"), highlighted(hamidullah, "ramadan", "fr"))
        assertEquals(listOf("Ramad\u00E2n"), highlighted(hamidullah, "RAMADAN", "fr"))
        assertEquals(listOf("\u00E9t\u00E9"), highlighted(hamidullah, "ete", "fr"))
        assertEquals(listOf("mois de Ramad\u00E2n"), highlighted(hamidullah, "mois de ramadan", "fr"))
        assertEquals(listOf("Ramad\u00E2n"), highlighted(hamidullah, "ramad\u00E2n", "fr"))
    }


    // ur.junagarhi's 1:3 ends with its words for "merciful", their lam alef one presentation form
    // (U+FEFB): the phrase typed on an Urdu keyboard lights them whole, that last character too.
    @Test
    fun anUrduPhraseLightsAWordWrittenWithALamAlefFormWhole() {
        val ayah = "\u0628\u0691\u0627 \u0645\u06C1\u0631\u0628\u0627\u0646 \u0646\u06C1\u0627\u06CC\u062A \u0631\u062D\u0645 \u06A9\u0631\u0646\u06D2 \u0648\u0627\uFEFB"
        assertEquals(listOf("\u0631\u062D\u0645 \u06A9\u0631\u0646\u06D2 \u0648\u0627\uFEFB"), highlighted(ayah, "\u0631\u062D\u0645 \u06A9\u0631\u0646\u06D2 \u0648\u0627\u0644\u0627", "ur"))
    }


    // ur.junagarhi's 17:13: the record of deeds, its izafat a high hamza (U+0674) after the heh goal.
    // The phrase typed with the hamza heh (U+06C2) lights it whole, the high hamza included.
    @Test
    fun anUrduPhraseTypedWithAHamzaHehLightsTheWrittenIzafatWhole() {
        val ayah = "\u0627\u0633 \u06A9\u0627 \u0646\u0627\u0645\u06C1\u0674 \u0627\u0639\u0645\u0627\u0644 \u0646\u06A9\u0627\u0644\u06CC\u06BA \u06AF\u06D2"
        val written = "\u0646\u0627\u0645\u06C1\u0674 \u0627\u0639\u0645\u0627\u0644"
        assertEquals(listOf(written), highlighted(ayah, "\u0646\u0627\u0645\u06C2 \u0627\u0639\u0645\u0627\u0644", "ur"))
        assertEquals(listOf(written), highlighted(ayah, "\u0646\u0627\u0645\u06C1 \u0627\u0639\u0645\u0627\u0644", "ur"))
    }


    // hi.farooq's 56:22 writes its word for "wide-eyed" with the candrabindu: the word for eye typed
    // with the anusvara lights its written spelling.
    @Test
    fun aHindiWordTypedWithAnAnusvaraLightsItsCandrabinduSpelling() {
        val ayah = "\u0914\u0930 \u092C\u0921\u093C\u0940 \u0906\u0901\u0916\u094B\u0902\u0935\u093E\u0932\u0940 \u0939\u0942\u0930\u0947\u0902,"
        assertEquals(listOf("\u0906\u0901\u0916"), highlighted(ayah, "\u0906\u0902\u0916", "hi"))
    }


    // An Indonesian reader's ramadan lights Kemenag's Ramadhan in 2:185.
    @Test
    fun anIndonesianReadersRamadanLightsKemenagsRamadhan() {
        val kemenag = "(Beberapa hari yang ditentukan itu ialah) bulan Ramadhan, bulan yang di dalamnya diturunkan (permulaan) Al Quran"
        assertEquals(listOf("Ramadhan"), highlighted(kemenag, "ramadan", "id"))
        assertEquals(listOf("bulan Ramadhan"), highlighted(kemenag, "bulan ramadan", "id"))
    }


    // An English reader's ramadan lights Saheeh's Ramadhan in 2:185, and the phrase around it too.
    @Test
    fun anEnglishReadersRamadanLightsSaheehsRamadhan() {
        val saheeh = "The month of Ramadhan [is that] in which was revealed the Qur'an, a guidance for the people"
        assertEquals(listOf("Ramadhan"), highlighted(saheeh, "ramadan"))
        assertEquals(listOf("month of Ramadhan"), highlighted(saheeh, "month of ramadan"))
    }
}

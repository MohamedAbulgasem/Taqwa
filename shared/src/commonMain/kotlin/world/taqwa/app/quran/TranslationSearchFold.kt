package world.taqwa.app.quran

import world.taqwa.app.i18n.UiLanguage
import world.taqwa.app.i18n.lowercaseIn

/**
 * What a typed query and a stored row are both turned into, beyond case, before
 * [QuranRepository.searchTranslation] compares them: the keyboard's spelling of a letter that the
 * translation spells another way, and the marks a reader leaves out.
 *
 * - Hindi: `hi.farooq` writes the nukta in 6,353 words (क़ुरआन, फ़रिश्ते, ज़कात) and more than a
 *   hundred words both ways (आख़िरत and आखिरत), and a searcher often leaves the dot out, as
 *   `CityText.fold` holds for city names. The nukta U+093C is dropped on both sides, and a
 *   precomposed nukta letter (क़ U+0958 to य़ U+095F, which a pasted text or some keyboards give)
 *   becomes its bare letter, so कुरआन finds every ayah क़ुरआन does. The text is stored in NFC
 *   (`tools/build-quran-db.py`), which writes each nukta letter as the letter and U+093C. It also
 *   writes the candrabindu U+0901 2,836 times (आँख, यहाँ, माँ), where a keyboard is often typed with the
 *   anusvara U+0902: it is read as the anusvara, so आंख finds the 70 ayahs आँख does.
 * - Persian: `fa.khorramdel` writes the Persian ی and ک throughout. An Arabic keyboard's ي, ى and ك
 *   become those letters, and the zero-width non-joiner inside a word (می‌گویند), which many
 *   keyboards never type, is dropped on both sides. So are the harakat, the superscript alef and the
 *   tatweel ([QuranText.HARAKAT]): 4,978 of Khorramdel's words carry a haraka or the superscript
 *   alef, 3,842 shaddas among them (محمّد, سنّت), which a reader seldom types.
 * - Bengali: `bn.bengali` mostly writes the vowel signs o and au (কো, কৌ) as the two
 *   characters Unicode decomposes them into (e then aa, 8,701 times), and ya, rra and rha with a
 *   nukta (য় ড় ঢ়) as one code point each (10,957 times). A keyboard, like the app's own
 *   strings, types the vowel signs as one code point and those letters as the letter and the nukta
 *   U+09BC. Each of the five is read as its two characters on both sides, so রোযা (the
 *   fast) finds 2:185 however it is typed. The text stays as Tanzil publishes it.
 * - Urdu: an Urdu keyboard types the heh goal ہ where `ur.junagarhi` ends 4,188 words with the
 *   Arabic heh ه (never a word's start, where it could stand for the do-chashmi heh), the round
 *   taa ۃ where it writes the taa marbuta ة, and the Urdu yeh and keheh where an Arabic
 *   keyboard gives ي, ى and ك. Those are read as the Urdu letters, a heh goal with a hamza ۂ
 *   as a plain one, the high hamza of an izafat dropped (Junagarhi writes it 34 times, after the heh
 *   goal or the yeh, where a keyboard types the hamza heh, the hamza mark or nothing: نامۂ اعمال
 *   finds 17:13), and the harakat and the superscript alef (1,925 of them) are dropped, as in
 *   Persian: روزہ (the fast) finds 2:185, and موسی finds موسیٰ. 1,707 rows also write Arabic
 *   presentation forms, which no keyboard types (the lam alef ﻻ 1,628 times): each is read as its
 *   letters, so بخشنے والا (forgiving) finds 2:182. The ornate parentheses ﴾ ﴿ stay.
 * - French: `fr.hamidullah` writes an accent on 18,872 of its 163,528 words (Ramadân in 2:185,
 *   prière, être), and a reader on a phone often types none. Each accented letter, in either case,
 *   is read as its base letter (à â ä é è ê ë î ï ô ö ù û ü ÿ ç), so ramadan finds 2:185. The ligatures œ and
 *   æ stay.
 * - Every language: the [APOSTROPHES] are dropped before the language's own rules, so quran finds
 *   Saheeh's Qur'an (121 ayahs, none before), allahın Diyanet's Allah'ın (693), and a phone's
 *   curly qu’il Hamidullah's straight qu'il.
 *
 * Every rule takes one character at a time: a character is dropped, or read as another or as two
 * (a Bengali vowel sign), and never read with its neighbours. So a row folded a character at a time
 * is the row folded whole, which is how [matchedRanges] knows where in the written row each match
 * lies. A rule that read a character with its neighbours would need that function rethought.
 */
internal object TranslationSearchFold {

    private const val NUKTA = '\u093C'

    // The candrabindu the Hindi translation writes, searched as the anusvara a keyboard is often
    // typed with in its place.
    private const val CANDRABINDU = '\u0901'
    private const val ANUSVARA = '\u0902'

    // Each precomposed nukta letter and the bare letter it is searched as.
    private val NUKTA_LETTERS = mapOf(
        '\u0958' to '\u0915', // क़
        '\u0959' to '\u0916', // ख़
        '\u095A' to '\u0917', // ग़
        '\u095B' to '\u091C', // ज़
        '\u095C' to '\u0921', // ड़
        '\u095D' to '\u0922', // ढ़
        '\u095E' to '\u092B', // फ़
        '\u095F' to '\u092F', // य़
    )

    // Each Bengali vowel sign and nukta letter a keyboard types as one code point, and the two
    // characters it is searched as: its canonical decomposition, which the translation mostly writes.
    private val BENGALI_PAIRS = mapOf(
        '\u09CB' to "\u09C7\u09BE", // the vowel sign o
        '\u09CC' to "\u09C7\u09D7", // the vowel sign au
        '\u09DC' to "\u09A1\u09BC", // rra
        '\u09DD' to "\u09A2\u09BC", // rha
        '\u09DF' to "\u09AF\u09BC", // ya with its nukta
    )

    // Each letter the Urdu translation or an Arabic keyboard writes where an Urdu keyboard types
    // another, and the Urdu letter, or letters, it is searched as.
    private val URDU_LETTERS = mapOf(
        '\u0647' to "\u06C1", // the Arabic heh, read as the heh goal
        '\u06C2' to "\u06C1", // the heh goal with a hamza
        '\u0629' to "\u06C3", // the taa marbuta, read as the round taa
        '\u064A' to "\u06CC", // the Arabic yeh
        '\u0649' to "\u06CC", // the alef maksura
        '\u0643' to "\u06A9", // the Arabic kaf, read as the keheh
        '\u0674' to "", // the high hamza of an izafat (ہٴ, یٴ), dropped
        // The Arabic presentation forms the translation writes and no keyboard types, read as their
        // letters: the lam alef as its two.
        '\uFEFB' to "\u0644\u0627", // lam alef
        '\uFEC7' to "\u0638", // zah, its initial form
        '\uFEC6' to "\u0638", // zah, its final form
        '\uFE9B' to "\u062B", // theh, its initial form
        '\uFE9A' to "\u062B", // theh, its final form
        '\uFB57' to "\u067E", // peh, its final form
        '\uFB8A' to "\u0698", // jeh
        '\uFE82' to "\u0622", // alef with madda, its final form
        '\uFEA6' to "\u062E", // khah, its final form
        '\uFECE' to "\u063A", // ghain, its final form
    )

    // Each accented letter the French translation writes, both cases, and the base letter a reader
    // often types in its place. One character to one, so a match's offsets stay exact.
    private val FRENCH_LETTERS = buildMap {
        for ((accented, base) in listOf(
            "\u00E0\u00E2\u00E4" to 'a', "\u00E9\u00E8\u00EA\u00EB" to 'e', "\u00EE\u00EF" to 'i',
            "\u00F4\u00F6" to 'o', "\u00F9\u00FB\u00FC" to 'u', "\u00FF" to 'y', "\u00E7" to 'c',
        )) {
            for (c in accented) put(c, base.toString())
        }
        for ((accented, base) in listOf(
            "\u00C0\u00C2\u00C4" to 'A', "\u00C9\u00C8\u00CA\u00CB" to 'E', "\u00CE\u00CF" to 'I',
            "\u00D4\u00D6" to 'O', "\u00D9\u00DB\u00DC" to 'U', "\u0178" to 'Y', "\u00C7" to 'C',
        )) {
            for (c in accented) put(c, base.toString())
        }
    }

    /**
     * The apostrophes every language's search drops, before its own rules: the straight one and
     * the curly ones (a phone's smart punctuation types those), the modifier letter apostrophe, the
     * half rings a transliteration writes for ayn and hamza, and the grave and acute accents typed
     * in their place. Saheeh writes Qur'an (121 ayahs), Diyanet Allah'ın (693) and Hamidullah
     * qu'il, where a reader types quran, allahın or a curly qu’il. Internal for the tests,
     * which place a word's lit end before its closing apostrophe.
     */
    internal const val APOSTROPHES = "\u0027\u2018\u2019\u02BC\u02BE\u02BF\u0060\u00B4"

    /**
     * [text] folded for a search in the translation whose language code is [languageCode]: its
     * [APOSTROPHES] dropped, then the language's own rules.
     */
    fun fold(languageCode: String, text: String): String = foldLetters(languageCode, text.withoutApostrophes())

    private fun String.withoutApostrophes(): String =
        if (none { it in APOSTROPHES }) this else filterNot { it in APOSTROPHES }

    private fun foldLetters(languageCode: String, text: String): String = when (languageCode) {
        "hi" -> if (text.none { it == NUKTA || it == CANDRABINDU || it in NUKTA_LETTERS }) text else buildString(text.length) {
            for (c in text) if (c != NUKTA) append(if (c == CANDRABINDU) ANUSVARA else NUKTA_LETTERS[c] ?: c)
        }
        "fa" -> QuranText.HARAKAT.replace(text, "")
            .replace('\u064A', '\u06CC').replace('\u0649', '\u06CC').replace('\u0643', '\u06A9').replace("\u200C", "")
        "bn" -> text.spelled(BENGALI_PAIRS)
        "ur" -> QuranText.HARAKAT.replace(text, "").spelled(URDU_LETTERS)
        "fr" -> text.spelled(FRENCH_LETTERS)
        else -> text
    }

    /** This text with each character [table] holds written as its entry, every other one as it is. */
    private fun String.spelled(table: Map<Char, String>): String =
        if (none { it in table }) this else buildString(length + 8) {
            for (c in this@spelled) {
                val entry = table[c]
                if (entry == null) append(c) else append(entry)
            }
        }

    /**
     * What the search compares, of a query and of a row alike: [text] lowered as the translation's
     * language lowers it ([lowercaseIn], so Diyanet's sentence-initial İman is found by iman), then
     * [fold]ed. [QuranRepository.searchTranslation] finds its rows by it, and [matchedRanges] finds
     * the same matches again in a result row.
     */
    fun searchForm(languageCode: String, text: String): String =
        fold(languageCode, text.lowercaseIn(UiLanguage.of(languageCode)))

    /**
     * Another spelling of a word, by language, that the search looks for beside the one typed:
     * Saheeh and Kemenag spell the month of fasting Ramadhan (2:185),
     * where an English or Indonesian reader types ramadan.
     * Each pair is in search form, the typed spelling first. Neither spelling holds the other, so
     * their matches never share a letter.
     */
    private val ALIASES = mapOf(
        "en" to listOf("ramadan" to "ramadhan"),
        // Malay writes Ramadan and Turkish Ramazan, as typed: no alias.
        "id" to listOf("ramadan" to "ramadhan"),
    )

    /**
     * What the search looks for when [query] is typed into the translation whose language code is
     * [languageCode]: its [searchForm], then that form with each [ALIASES] spelling it holds written
     * the translation's way. Empty for a query that folds to nothing.
     */
    fun needles(languageCode: String, query: String): List<String> {
        val needle = searchForm(languageCode, query.trim())
        if (needle.isEmpty()) return emptyList()
        return listOf(needle) + ALIASES[languageCode].orEmpty()
            .filter { (typed, _) -> typed in needle }
            .map { (typed, written) -> needle.replace(typed, written) }
    }

    /**
     * Where the search finds [query] in [text], as ranges of [text] as it is written, for the result
     * row's highlight (`highlightMatches`). Both are compared in their [searchForm], so a Hindi
     * कुरआन is found in क़ुरआन and a Persian محمد in محمّد, and each match is carried back to the
     * characters it was folded from. A match runs on over what the fold dropped after its last
     * letter (the nukta under it, its harakat, a tatweel, a non-joiner), so no mark is lit apart from
     * its letter; what was dropped inside a match is inside its range anyway. An apostrophe stops
     * it, since it ends the word: allah lights Allah in Allah'ın, not the apostrophe. Matches never
     * overlap: the scan resumes after each one. An alias ([needles]) is lit as the query is, its
     * matches in reading order among the query's. None for a [query] that folds to nothing.
     */
    fun matchedRanges(languageCode: String, text: String, query: String): List<IntRange> {
        val needles = needles(languageCode, query)
        if (needles.isEmpty()) return emptyList()
        // The row's search form built a character at a time (a surrogate pair as one), each folded
        // character remembering where the character of [text] it came from starts and ends. A
        // character can fold to nothing (a nukta, a haraka) or, lowered, to two (a dotted capital İ
        // outside Turkish lowers to i and a combining dot; a Bengali vowel sign o folds to e and aa).
        // A row repeats its letters, so each distinct one is folded once.
        val folded = StringBuilder(text.length)
        val starts = ArrayList<Int>(text.length)
        val ends = ArrayList<Int>(text.length)
        val pieces = HashMap<String, String>()
        var i = 0
        while (i < text.length) {
            val pair = text[i].isHighSurrogate() && i + 1 < text.length && text[i + 1].isLowSurrogate()
            val next = if (pair) i + 2 else i + 1
            val character = text.substring(i, next)
            val piece = pieces.getOrPut(character) { searchForm(languageCode, character) }
            folded.append(piece)
            repeat(piece.length) {
                starts += i
                ends += next
            }
            i = next
        }
        val form = folded.toString()
        val ranges = mutableListOf<IntRange>()
        for (needle in needles) {
            var litTo = 0
            var at = form.indexOf(needle)
            while (at >= 0) {
                val after = at + needle.length
                val start = maxOf(starts[at], litTo)
                // On to the next character the fold kept, or to the row's end when none follows, but
                // never over an apostrophe: the fold drops it too, and it ends the word.
                val runOn = if (after < form.length) maxOf(ends[after - 1], starts[after]) else text.length
                var end = ends[after - 1]
                while (end < runOn && text[end] !in APOSTROPHES) end++
                if (end > start) {
                    ranges += start until end
                    litTo = end
                }
                at = form.indexOf(needle, after)
            }
        }
        return if (needles.size == 1) ranges else ranges.sortedBy { it.first }
    }
}

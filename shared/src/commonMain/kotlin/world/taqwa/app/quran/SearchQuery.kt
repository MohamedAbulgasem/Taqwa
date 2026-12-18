package world.taqwa.app.quran

/**
 * Turns what the reader typed into what the two searches need (spec 2b §2.1). Pure, so the
 * token rule and the script decision are tested without a database.
 */
object SearchQuery {
    private val ARABIC_LETTER = Regex("[\\u0600-\\u06FF\\u0750-\\u077F]")

    fun isArabic(raw: String): Boolean = ARABIC_LETTER.containsMatchIn(raw)

    /**
     * Urdu and Farsi are written in the Arabic script, so [isArabic] is true for every word an
     * Urdu reader types — including the Urdu-only letters (ٹ ڈ ڑ ں ھ ہ ی ے) the Quran's Arabic
     * never contains. A reader whose active translation is in one of those languages is
     * therefore searching their own translation first; the Arabic text is still searched after
     * it, so a shared word (رحمت) finds both.
     */
    fun searchesTranslationFirst(raw: String, translationLanguage: String): Boolean =
        isArabic(raw) && translationLanguage in ARABIC_SCRIPT_TRANSLATION_LANGUAGES

    fun isLongEnough(raw: String): Boolean = raw.count { it.isLetterOrDigit() } >= 2

    /**
     * The surah and the ayah of a reference typed as 2:255, spaces allowed around the colon, in
     * any script's digits (an Arabic keyboard types them as Arabic-Indic, a Persian one as Persian).
     * Null for anything else: a surah number alone (18 stays the surah list's), a surah outside 1
     * to 114, an ayah 0, or anything beside the numbers. Whether the surah has that ayah is the
     * caller's to check.
     */
    fun reference(raw: String): Pair<Int, Int>? {
        val parts = raw.split(':')
        if (parts.size != 2) return null
        val (surah, ayah) = parts.map { it.trim().decimal() ?: return null }
        return (surah to ayah).takeIf { surah in 1..114 && ayah >= 1 }
    }

    /** One to three decimal digits, of any script, read as their number; null for anything else. */
    private fun String.decimal(): Int? {
        if (length !in 1..3) return null
        return fold(0) { number, digit -> number * 10 + (digit.digitToIntOrNull() ?: return null) }
    }

    /**
     * The folded tokens of an Arabic query, in typing order; empty when nothing searchable
     * survives, so the caller runs no search at all. Every token is matched as a plain substring
     * of `ayah.text_search`, so no character needs escaping: there is no query syntax left to
     * break (search stopped going through FTS5, see [QuranRepository.searchArabic]).
     *
     * Anything that is neither a letter, a digit nor whitespace becomes a separator — quotation
     * marks, the Arabic comma and full stop, brackets, the parentheses a quoted ayah is usually
     * pasted inside. `ayah.text_search` holds bare words, so a token that kept its quote would be
     * searched as `"رب"` and match nothing at all; a separator rather than nothing keeps
     * «رب،العالمين» two words instead of welding them into one. The fold runs first, so the
     * harakat this would otherwise split a word on are already gone by the time it does.
     */
    fun arabicTokens(raw: String): List<String> =
        QuranText.normaliseForSearch(raw)
            .map { if (it.isLetterOrDigit() || it.isWhitespace()) it else ' ' }
            .joinToString("")
            .split(' ')
            .filter { it.isNotBlank() }
}

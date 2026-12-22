package world.taqwa.app.city

import world.taqwa.app.quran.TranslationSearchFold

/**
 * The folding applied to both a search query and every candidate city name (design spec §4), so
 * that a name typed without its marks still finds the city: "zurich" finds Zürich, "istanbul"
 * finds İstanbul, "thane" finds Thāne, «مكه» finds «مكة».
 *
 * Pure Kotlin with no platform APIs — it has to fold identically on Android and iOS, and a
 * platform collator would not. It deliberately does not reuse `QuranText.normaliseForSearch`:
 * that one answers to the Mushaf's own annotation marks, this one to place names in the app's
 * languages, and the two rulesets have no reason to move together.
 */
object CityText {

    /**
     * [fold] for a search under the interface language [language], the bare code the city list is loaded in
     * ("fa", "hi", "ur", "" for English). Persian, Hindi and Urdu names go first through the Quran translation search's
     * own fold ([TranslationSearchFold]), so the city search reads what a Persian, Hindi or Urdu reader types as that
     * search does: under Persian an Arabic keyboard's ي and ك are the Persian ی and ک, and the
     * harakat and the zero-width non-joiner inside a name (which many keyboards never type) are dropped, so a
     * name is found with or without them; under Hindi the nukta is dropped, as [fold] already does; under Urdu
     * [foldUrdu] then reads every he as one. Every other language is [fold] alone, so its search is what it was: a Bengali
     * name keeps its non-joiner.
     */
    fun fold(s: String, language: String): String = when (language) {
        "fa", "hi" -> fold(TranslationSearchFold.fold(language, s))
        "ur" -> fold(foldUrdu(TranslationSearchFold.fold(language, s)))
        else -> fold(s)
    }

    /**
     * Urdu's own step, on text the translation search has folded. Its three remaining he's are read as one, the Arabic ه
     * that [fold] reads ة as too: the plain he ہ (U+06C1), the do-chashmi he ھ (U+06BE), which breathes on the consonant
     * before it, and the round taa ۃ (U+06C3), which ends a word where many people write a he. An Arabic keyboard has only
     * its own he, and people mix the other two up, so a city is found whichever is typed: «لاہور», «لاھور» and «لاهور» are
     * all Lahore. The Quran search keeps them apart, since its text spells each word one way; no two Urdu city names differ
     * by a he alone. The zero-width non-joiner goes too, as under Persian.
     */
    private fun foldUrdu(s: String): String =
        s.replace('\u06C1', '\u0647').replace('\u06BE', '\u0647').replace('\u06C3', '\u0647').replace("\u200C", "")

    /**
     * Lowercases (locale-invariantly, which is what turns Turkish `İ` into `i` plus a combining
     * dot), drops the combining marks that lowercasing leaves behind, maps the marked Latin
     * letters, the Arabic letter variants (Persian's and Urdu's yeh and keheh among them) and
     * Bengali's and Devanagari's nukta letters to their bare forms, drops apostrophes, turns
     * hyphens, brackets, slashes and the full stop after a letter into spaces and collapses whitespace.
     */
    fun fold(s: String): String {
        val out = StringBuilder(s.length)
        var pendingSpace = false
        for (raw in s.lowercase()) {
            // Combining diacritics, including the U+0307 that `İ`.lowercase() produces.
            if (raw in '\u0300'..'\u036F') continue
            // Harakat, the superscript alef, and tatweel — invisible to a searcher.
            if (raw in '\u064B'..'\u0652' || raw == '\u0670' || raw == '\u0640') continue
            // Bengali's nukta: ya, rra and rha with it come both precomposed and as the bare letter plus the
            // nukta, the form Unicode's NFC keeps. Dropped here, and the three precomposed letters folded to
            // their bare letters below, so a name written either way finds the other.
            if (raw == '\u09BC') continue
            // Devanagari's nukta, the same way: Hindi writes ज़ and फ़ both as the bare letter plus
            // U+093C (NFC's form) and precomposed (U+0958 to U+095F), and a searcher often leaves
            // the dot out. Dropped here, and the precomposed letters folded to their bare ones below.
            if (raw == '\u093C') continue
            // Nobody types the apostrophe in Xi'an, and the bundle spells it with four different
            // characters. Dropped rather than spaced, so "xian" finds «Xi’an».
            if (APOSTROPHES.indexOf(raw) >= 0) continue
            // A hyphen is a word break to a searcher: "saint denis" has to find Saint-Denis.
            // So are brackets and a slash: "frankfurt oder" finds Frankfurt (Oder), "bienne" Biel/Bienne.
            // So is a full stop after a letter, a digit or a mark: "st louis" has to find St. Louis, and "st.james" is
            // two words. A full stop with nothing of the kind before it (a query of dots) still survives.
            val ch = if (raw == '-' || raw == '\u2013' || raw == '(' || raw == ')' || raw == '/' || (raw == '.' && out.isNotEmpty() && out.last().endsAWord())) ' ' else raw
            if (ch.isWhitespace()) {
                if (out.isNotEmpty()) pendingSpace = true
                continue
            }
            if (pendingSpace) {
                out.append(' ')
                pendingSpace = false
            }
            // The overwhelming majority of a Latin name is already bare ASCII, and nothing below
            // this line can match one — so a 34k-name parse never walks the table for them.
            if (ch.code < 0x80) {
                out.append(ch)
                continue
            }
            val marked = MARKED.indexOf(ch)
            if (marked >= 0) {
                out.append(BARE[marked])
                continue
            }
            when (ch) {
                // Letters formed by a stroke, a bar or a shape of their own rather than by a mark:
                // NFD leaves them undecomposed, so no generated table can hold them.
                'ø' -> out.append('o')
                'ı' -> out.append('i')
                'ł' -> out.append('l')
                'đ', 'ð' -> out.append('d')
                'ħ' -> out.append('h')
                'ə' -> out.append('e')
                'ŧ' -> out.append('t')
                'ŋ' -> out.append('n')
                'ß' -> out.append("ss")
                'æ' -> out.append("ae")
                'œ' -> out.append("oe")
                'ٱ', 'أ', 'إ', 'آ' -> out.append('ا')
                'ى' -> out.append('ي')
                // A Persian or Urdu keyboard's own yeh and keheh, where an Arabic name has ي and ك:
                // «مکه» finds «مكة», and an Urdu name's ی and ک fold alike on both sides.
                '\u06CC' -> out.append('ي')
                '\u06A9' -> out.append('ك')
                'ة' -> out.append('ه')
                '\u09DC' -> out.append('\u09A1')
                '\u09DD' -> out.append('\u09A2')
                '\u09DF' -> out.append('\u09AF')
                in '\u0958'..'\u095F' -> out.append(DEVANAGARI_NUKTA_BARE[ch - '\u0958'])
                else -> out.append(ch)
            }
        }
        return out.toString()
    }

    /** True for a letter, a digit or a combining mark: what a full stop reads as a word's end after. */
    private fun Char.endsAWord(): Boolean = isLetterOrDigit() || when (category) {
        CharCategory.NON_SPACING_MARK, CharCategory.COMBINING_SPACING_MARK -> true
        else -> false
    }

    /**
     * Every lowercase Latin letter in U+00C0–U+024F and U+1E00–U+1EFF whose Unicode NFD
     * decomposition is one bare ASCII letter plus combining marks, and — at the same index in
     * [BARE] — that bare letter. Generated from the Unicode data rather than curated by hand:
     * the curated list this replaced covered 28 of the 111 marked letters that actually occur in
     * the bundled city names, so "thane" did not find Thāne, "ota" did not find Ōta and "nis" did
     * not find Niš. Grouped one bare letter per line, which is what makes 246 pairs reviewable.
     */
    private const val MARKED =
        "àáâãäåāăąǎǟǡǻȁȃȧḁạảấầẩẫậắằẳẵặ" +
        "çćĉċčḉ" +
        "èéêëēĕėęěȅȇȩḕḗḙḛḝẹẻẽếềểễệ" +
        "ìíîïĩīĭįǐȉȋḭḯỉị" +
        "ñńņňǹṅṇṉṋ" +
        "òóôõöōŏőơǒǫǭȍȏȫȭȯȱṍṏṑṓọỏốồổỗộớờởỡợ" +
        "ùúûüũūŭůűųưǔǖǘǚǜȕȗṳṵṷṹṻụủứừửữự" +
        "ýÿŷȳẏẙỳỵỷỹ" +
        "ďḋḍḏḑḓ" +
        "ĝğġģǧǵḡ" +
        "ĥȟḣḥḧḩḫẖ" +
        "ĵǰ" +
        "ķǩḱḳḵ" +
        "ĺļľḷḹḻḽ" +
        "ŕŗřȑȓṙṛṝṟ" +
        "śŝşšșṡṣṥṧṩ" +
        "ţťțṫṭṯṱẗ" +
        "ŵẁẃẅẇẉẘ" +
        "źżžẑẓẕ" +
        "ḃḅḇ" +
        "ḟ" +
        "ḿṁṃ" +
        "ṕṗ" +
        "ṽṿ" +
        "ẋẍ"

    /** [MARKED]'s bare letters, one per index. Same length, same order, by construction. */
    private const val BARE =
        "aaaaaaaaaaaaaaaaaaaaaaaaaaaaa" +
        "cccccc" +
        "eeeeeeeeeeeeeeeeeeeeeeeee" +
        "iiiiiiiiiiiiiii" +
        "nnnnnnnnn" +
        "oooooooooooooooooooooooooooooooooo" +
        "uuuuuuuuuuuuuuuuuuuuuuuuuuuuuu" +
        "yyyyyyyyyy" +
        "dddddd" +
        "ggggggg" +
        "hhhhhhhh" +
        "jj" +
        "kkkkk" +
        "lllllll" +
        "rrrrrrrrr" +
        "ssssssssss" +
        "tttttttt" +
        "wwwwwww" +
        "zzzzzz" +
        "bbb" +
        "f" +
        "mmm" +
        "pp" +
        "vv" +
        "xx"

    /**
     * The bare letters of Devanagari's eight precomposed nukta letters, U+0958 to U+095F in order:
     * क़ ख़ ग़ ज़ ड़ ढ़ फ़ य़ to क ख ग ज ड ढ फ य.
     */
    private const val DEVANAGARI_NUKTA_BARE = "\u0915\u0916\u0917\u091C\u0921\u0922\u092B\u092F"

    /**
     * ASCII, right single quote, left single quote, ʻokina, modifier apostrophe, then the four the Quran translation
     * search drops as well ([TranslationSearchFold.APOSTROPHES]): the modifier letters right and left half ring, the
     * backtick (Al-`Ula, Giv`at H̱ananya) and the acute accent. Kept as a literal here, which a test holds to that set.
     */
    private const val APOSTROPHES = "'\u2019\u2018\u02BB\u02BC\u02BE\u02BF\u0060\u00B4"
}

package world.taqwa.app.recitation

import world.taqwa.app.quran.TextKind

/**
 * What a phone voice reads after an ayah (read-aloud spec §3): the text the reader shows under
 * it, cleaned of what a voice should not say, and — for Tafsir al-Muyassar — without the Quran
 * words it quotes, because a phone voice never recites the Quran. Pure, so every rule is held to
 * the whole bundled database by `SpeechTextDbTest`.
 */
object SpeechText {

    /** Android's input limit is 4,000 characters; the longest bundled text is about 1,700. */
    const val MAX_CHARS = 3_900

    /** The shortest slot a translation is given on the surah's clock. */
    const val MIN_SPEECH_MS = 1_000L

    /**
     * What to read after which ayah of [surah], keyed by that ayah. Consecutive ayahs that carry
     * the same text — Diyanet and Muyassar give one text to a run of up to fourteen — are read
     * once, after the run's last ayah. An ayah whose text prepares to nothing gets no entry.
     */
    fun prepare(kind: TextKind, language: String, surah: Int, texts: Map<Int, String>): Map<Int, String> {
        if (kind == TextKind.TRANSLITERATION) return emptyMap()
        val ordered = texts.entries.sortedBy { it.key }
        val prepared = LinkedHashMap<Int, String>()
        var start = 0
        while (start < ordered.size) {
            var end = start
            while (
                end + 1 < ordered.size &&
                ordered[end + 1].key == ordered[end].key + 1 &&
                ordered[end + 1].value == ordered[start].value
            ) {
                end++
            }
            val spoken = speakable(kind, language, surah, ordered[start].key, ordered[start].value)
            if (spoken.isNotEmpty()) prepared[ordered[end].key] = spoken
            start = end + 1
        }
        return prepared
    }

    /** One ayah's text as a voice should read it; empty when nothing is left to read. */
    fun speakable(kind: TextKind, language: String, surah: Int, ayah: Int, text: String): String {
        if (kind == TextKind.TRANSLITERATION) return ""
        var s = text
        if (kind == TextKind.TAFSIR) s = dropQuotations(surah, ayah, s)
        if (kind == TextKind.TRANSLATION) s = dropOpeningLetters(language, surah, ayah, s)
        if (language == "bn") s = repairBengali(s)
        s = STRIPPED.replace(s, "")
        return clip(tidy(s))
    }

    /**
     * One ayah's text as a screen reader may read it with the ayah's card: what the card shows,
     * without the Quran's own words, by [speakable]'s two rules (a tafsir's quotations of the
     * ayah, a translation's opening letters). Unlike [speakable], the rest stays exactly as the
     * card shows it: no clip, no Bengali repair, no brackets dropped, and a tafsir row is tidied
     * only when a quotation was taken out of it. A transliteration is the Quran itself, so none of
     * it is left. Empty when nothing is left. [surah]:[ayah] is the place the text belongs to: for
     * a text given to a run of ayahs, the run's first, as in [prepare].
     */
    fun withoutQuranText(kind: TextKind, language: String, surah: Int, ayah: Int, text: String): String = when (kind) {
        TextKind.TRANSLATION -> dropOpeningLetters(language, surah, ayah, text)
        TextKind.TAFSIR -> dropQuotations(surah, ayah, text).let { if (it == text) text else tidy(it) }
        TextKind.TRANSLITERATION -> ""
    }

    /**
     * How long [text] takes to read at a phone's default rate, for the surah's clock (read-aloud
     * spec §5.2). An estimate: the player scales the real reading into this slot.
     */
    fun estimateMs(text: String, language: String): Long {
        val perSecond = when (language) {
            "en" -> 16
            "fr" -> 15
            "tr", "id", "ms" -> 14
            "ar", "ur", "fa" -> 13
            "bn", "hi" -> 12
            else -> 14
        }
        return (text.length * 1_000L / perSecond).coerceAtLeast(MIN_SPEECH_MS)
    }

    // ── Tafsir al-Muyassar's quotations (spec §3.2) ──────────────────────────────────────

    private fun dropQuotations(surah: Int, ayah: Int, text: String): String {
        val opening = OPENING_LETTERS[surah]?.takeIf { ayah <= 2 }
        var s = INTRODUCED_QUOTE.replace(text) { match -> match.groupValues[1] + " " }
        s = QUOTED_VERSES.replace(s, " ")
        s = PARENTHESES.replace(s) { match ->
            val inside = match.groupValues[1]
            if (isVoweled(inside) || (opening != null && isOpening(inside, opening))) " " else match.value
        }
        if (opening != null) {
            s = LEADING_LETTERS.replace(s) { match ->
                if (isOpening(match.groupValues[1], opening)) "" else match.value
            }
        }
        return s
    }

    /** A quotation of the ayah: at least one vowel mark for every two Arabic letters. */
    private fun isVoweled(inside: String): Boolean {
        val letters = inside.count { it in 'ء'..'ي' }
        if (letters == 0) return false
        val marks = inside.count { it in 'ً'..'ْ' || it == 'ٰ' }
        return marks * 2 >= letters
    }

    /** Only the letters a surah opens with (spaces and Muyassar's `*` between them allowed). */
    private fun isOpening(inside: String, accepted: Set<String>): Boolean {
        if (inside.any { !it.isWhitespace() && it != '*' && it !in 'ء'..'ي' }) return false
        return inside.filter { it in 'ء'..'ي' } in accepted
    }

    // ── A translation's opening letters (spec §3.1) ──────────────────────────────────────

    /**
     * The Quran's own disjoined letters, as a translation writes them («الم», "Alif, Lam, Meem"),
     * are Quran text, and a phone voice never recites the Quran. At the 30 ayahs that open with
     * them, the leading run of letter names and the marks between them is dropped; whatever
     * follows (the translation's own words, as in 10:1) is kept. Anywhere else the same letters
     * are read as the words they may be.
     */
    private fun dropOpeningLetters(language: String, surah: Int, ayah: Int, text: String): String {
        if (surah * 1_000 + ayah !in OPENING_AYAHS) return text
        val names = LETTER_NAMES[language] ?: return text
        var at = 0
        var after = 0
        while (true) {
            while (at < text.length && text[at] in LETTER_SEPARATORS) at++
            val name = names.firstOrNull { isNameAt(text, at, it) } ?: break
            at += name.length
            after = at
        }
        if (after == 0) return text
        while (after < text.length && text[after] in LETTER_SEPARATORS) after++
        return text.substring(after)
    }

    /** [name] stands at [at] as a whole word: whatever follows is not a letter, digit or mark. */
    private fun isNameAt(text: String, at: Int, name: String): Boolean {
        if (!text.regionMatches(at, name, 0, name.length, ignoreCase = true)) return false
        val next = text.getOrNull(at + name.length) ?: return true
        return !(next.isLetterOrDigit() || next.category in MARKS)
    }

    // ── Bengali's mangled character references (spec §3.1) ──────────────────────────────

    private fun repairBengali(text: String): String = MANGLED_REFERENCE.replace(text) { match ->
        val code = match.groupValues[1].toInt()
        if (code in 0x0980..0x09FF) code.toChar().toString() else ""
    }

    // ── Tidying ──────────────────────────────────────────────────────────────────────────

    private fun tidy(text: String): String {
        var s = WHITESPACE.replace(text, " ")
        s = SPACE_BEFORE_MARK.replace(s, "$1")
        s = STACKED_MARKS.replace(s, "$1")
        s = LEADING_MARKS.replace(s, "")
        s = TRAILING_DASH.replace(s, "")
        return s.trim()
    }

    private fun clip(text: String): String {
        if (text.length <= MAX_CHARS) return text
        val cut = text.substring(0, MAX_CHARS)
        val end = cut.indexOfLast { it in ".!?؟۔।" }
        return if (end > MAX_CHARS / 2) cut.substring(0, end + 1) else cut
    }

    /** The 29 surahs that open with disjoined letters, as Muyassar writes them. */
    private val OPENING_LETTERS: Map<Int, Set<String>> = buildMap {
        listOf(2, 3, 29, 30, 31, 32).forEach { put(it, setOf("الم")) }
        put(7, setOf("المص"))
        listOf(10, 11, 12, 14, 15).forEach { put(it, setOf("الر")) }
        put(13, setOf("المر"))
        put(19, setOf("كهيعص"))
        put(20, setOf("طه"))
        listOf(26, 28).forEach { put(it, setOf("طسم")) }
        put(27, setOf("طس"))
        put(36, setOf("يس"))
        put(38, setOf("ص"))
        listOf(40, 41, 43, 44, 45, 46).forEach { put(it, setOf("حم")) }
        put(42, setOf("حمعسق", "حم", "عسق"))
        put(50, setOf("ق"))
        put(68, setOf("ن"))
    }

    /** Every ayah that opens with disjoined letters: surah * 1000 + ayah (42 has them twice). */
    private val OPENING_AYAHS: Set<Int> = setOf(
        2_001, 3_001, 7_001, 10_001, 11_001, 12_001, 13_001, 14_001, 15_001, 19_001, 20_001,
        26_001, 27_001, 28_001, 29_001, 30_001, 31_001, 32_001, 36_001, 38_001, 40_001, 41_001,
        42_001, 42_002, 43_001, 44_001, 45_001, 46_001, 50_001, 68_001,
    )

    /** What separates the letter names: spaces, commas, full stops, dashes, ellipses, danda, ॰. */
    private const val LETTER_SEPARATORS = " \t\n,;:.!?-\u2013\u2014\u2026\u00B7\u060C\u061B\u06D4\u0964\u0970"

    private val MARKS = setOf(CharCategory.NON_SPACING_MARK, CharCategory.COMBINING_SPACING_MARK, CharCategory.ENCLOSING_MARK)

    /**
     * The letter names each translation writes at those ayahs, longest first so that "Alif"
     * is not cut short. Read out of quran.db, not typed. A language missing here reads as before.
     */
    private val LETTER_NAMES: Map<String, List<String>> = mapOf(
        "en" to listOf(
            "'Ayn", "Alif", "Meem", "Seen", "Kaf", "Lam",
            "Nun", "Qaf", "Sad", "Ha", "Ra", "Ta",
            "Ya",
        ),
        "fr" to listOf(
            "'Aîn", "Alif", "Aîn", "H'â", "Hâ'", "Kâf",
            "Lâm", "Mim", "Mîm", "Nûn", "Qâf", "Sâd",
            "Sîn", "T'â", "Yâ'", "Hâ", "Râ", "Tâ",
            "Yâ",
        ),
        "tr" to listOf(
            "Elif", "Ayn", "Kaf", "Lam", "Mim", "Nun",
            "Sad", "Sin", "Ha", "Ra", "Ta", "Ya",
        ),
        "id" to listOf(
            "Thaahaa", "Shaad", "shaad", "'Ain", "Alif", "Kaaf",
            "Laam", "Miim", "Qaaf", "Siim", "Siin", "Thaa",
            "laam", "miim", "siin", "Haa", "Nun", "Raa",
            "Yaa", "mim",
        ),
        "bn" to listOf(
            "ছোয়াদ", "ক্বাফ", "তোয়া", "আলিফ", "ক্বা", "ত্বা",
            "আইন", "ইয়া", "কাফ", "নূন", "মীম", "লাম",
            "সাদ", "সীন", "রা", "লা", "হা", "ফ",
            "ম", "র",
        ),
        "fa" to listOf(
            "الف", "سین", "صاد", "عین", "قاف", "لام",
            "میم", "نون", "کاف", "حا", "را", "طا",
            "ها", "یا",
        ),
        "ms" to listOf(
            "Alif", "Kaaf", "Laam", "Miim", "Nuun", "Qaaf",
            "Raa'", "Saad", "Siin", "Taa'", "Ain", "Haa",
            "Taa", "Yaa",
        ),
        "hi" to listOf(
            "अलिफ़", "अलीफ़", "क़ाफ़", "काफ", "नून", "मीम",
            "लाम", "साद", "सीन", "ऐन", "ता", "या",
            "रा", "हा",
        ),
        "ur" to listOf(
            "کہیعص", "الرٰ", "المص", "طٰسم", "طٰہٰ", "الم",
            "حٰم", "طٰس", "عسق", "یٰس", "رٰ", "ا",
            "ص", "ق", "ل", "م", "ن",
        ),
    )

    private val QUOTED_VERSES = Regex("\\{[^{}]*\\}|\\uFD3F[^\\uFD3E]*\\uFD3E")
    /** An opener that brings in another ayah's words («بقوله تعالى:», «كقوله:», «قال تعالى:»), then those words in parentheses or double quotes. */
    private val INTRODUCED_QUOTE = Regex("((?:قوله تعالى|قال تعالى|كقوله)\\s*:)\\s*(?:\\([^()]*\\)|\"[^\"]*\")")
    private val PARENTHESES = Regex("\\(([^()]*)\\)")
    private val LEADING_LETTERS = Regex("^\\s*([\\u0621-\\u064A\\s*]{1,12}?)\\s*:")
    private val MANGLED_REFERENCE = Regex("[^\\s\\u0980-\\u09FF]?#?(\\d{3,4});")
    private val STRIPPED = Regex("[\\[\\]{}\\uFD3E\\uFD3F`*]")
    private val WHITESPACE = Regex("\\s+")
    private val SPACE_BEFORE_MARK = Regex(" ([\\u060C,\\u061B;:.!?\\u061F])")
    private val STACKED_MARKS = Regex("([\\u060C,\\u061B;:.!?\\u061F])(?: ?[\\u060C,\\u061B;])+")
    private val LEADING_MARKS = Regex("^[\\s\\u060C,\\u061B;:.!?\\u061F\\-\\u2013\\u2014]+")
    private val TRAILING_DASH = Regex("\\s*[\\-\\u2013\\u2014]+\\s*$")
}

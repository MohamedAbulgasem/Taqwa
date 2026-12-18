package world.taqwa.app.quran

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import java.text.Normalizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Tanzil's own files for four bundled translations carry corruption a reader would see under the
 * ayah, which `tools/build-quran-db.py` repairs from a reviewed table, and the Persian carries its
 * translator's notes, which it cuts. These pin the bundled result, reading every row the way the
 * reader does. JVM-only for the same reason as [QuranRepositoryDbTest].
 */
class TranslationTextDbTest {

    private val repo = QuranRepository(
        driverFactory = { JdbcSqliteDriver("jdbc:sqlite:" + QuranRepositoryDbTest.dbFile().absolutePath) },
        io = Dispatchers.Unconfined,
    )

    private suspend fun rows(translationId: String): List<Pair<String, String>> =
        (1..114).flatMap { surah -> repo.translationTexts(translationId, surah).map { (ayah, text) -> "$surah:$ayah" to text } }

    // A Bengali letter the source's conversion lost survives as the tail of an HTML numeric
    // character reference: a stray character, sometimes '#', three or four ASCII digits and ';'
    // (3:125 read "চিহিߦ#2468; ঘোড়ার" for "চিহ্নিত ঘোড়ার").
    @Test fun bengaliTranslationCarriesNoMangledCharacterReference() = runTest {
        val mangled = Regex("#?[0-9]{3,4};")
        assertEquals(emptyList(), rows("bn.bengali").filter { (_, text) -> mangled.containsMatchIn(text) }.map { it.first })
    }

    // The same corruption where the stray character swallowed a space instead of the reference
    // (20:59 "পূর্বাহেߠলোকজন"). The translation's own text is Bengali script, ASCII punctuation, the
    // danda and curly quotes; every stray character falls outside that.
    @Test fun bengaliTranslationCarriesOnlyItsOwnScriptAndPunctuation() = runTest {
        fun own(c: Char) = c in 'ঀ'..'৿' || c in ' '..'~' || c == '।' || c == '‘' || c == '’'
        val strays = rows("bn.bengali").filter { (_, text) -> !text.all(::own) }
            .map { (ref, text) -> ref + " " + text.filterNot(::own).map { "U+%04X".format(it.code) } }
        assertEquals(emptyList(), strays)
    }

    // OCR slips in Tanzil's Indonesian file: ']' for 'l' (7:192 "berha]a"), '}' for ')' (12:58
    // "(ke Mesir}"), and a footnote's leftover ']' (3:130 "berlipat ganda]"). The translation opens
    // no square bracket or brace of its own, so a closing one without its pair is a slip.
    @Test fun indonesianTranslationClosesNoBracketItNeverOpened() = runTest {
        fun closesUnopened(text: String): Boolean {
            var square = 0
            var curly = 0
            for (c in text) when (c) {
                '[' -> square++
                ']' -> if (square == 0) return true else square--
                '{' -> curly++
                '}' -> if (curly == 0) return true else curly--
            }
            return false
        }
        assertEquals(emptyList(), rows("id.indonesian").filter { (_, text) -> closesUnopened(text) }.map { it.first })
    }

    // 5:73 read "orang0orang" for "orang-orang"; a number in the text stands apart ("12 orang").
    @Test fun indonesianTranslationHasNoDigitInsideAWord() = runTest {
        val glued = Regex("\\p{L}[0-9]+\\p{L}")
        assertEquals(emptyList(), rows("id.indonesian").filter { (_, text) -> glued.containsMatchIn(text) }.map { it.first })
    }

    // Tanzil's transliteration marks letters with <u>, <b>, <i> and once <strong>, and the reader
    // draws the line as plain text, so a tag left in shows as written: until user_version 7, 746 rows
    // did, 2:7's "AAa<i>th</i>eemun" among them. No text keeps a tag, and the letters inside one stay.
    @Test fun noTextCarriesMarkup() = runTest {
        val tag = Regex("<[^<>]*>")
        val tagged = repo.translations().flatMap { text -> rows(text.id).filter { (_, row) -> tag.containsMatchIn(row) }.map { "${text.id} ${it.first}" } }
        assertEquals(emptyList(), tagged)
        val transliteration = rows("en.transliteration").toMap()
        assertTrue("AAatheemun" in transliteration.getValue("2:7"))
        assertTrue("biAllahi" in transliteration.getValue("2:28"))
    }

    // Khorramdel's notes on the words close 6,087 rows of Tanzil's fa.khorramdel in a [[...]] block,
    // half the file's text; the build keeps the translation before it. The translation itself uses
    // round brackets only, so a square one is a note left behind.
    @Test fun persianTranslationCarriesNoFootnote() = runTest {
        val text = rows("fa.khorramdel")
        assertEquals(emptyList(), text.filter { (_, row) -> '[' in row || ']' in row }.map { it.first })
        assertTrue(text.first().second.endsWith("مهربان."), text.first().second)
    }

    // Tanzil's ms.basmeih lost words that QuranEnc's copy of the same translation keeps: the
    // basmala of Sulaiman's letter (27:30), the "not" of 53:23, the "six" days of 11:7 and "Allah"
    // in 3:173. The build restores them from that copy. 3:183 lost "katakan, maka" (that of which
    // you speak; so) and "apa" in every copy; Tanzil's 3:180 carried them after its own words, and
    // the build puts them back.
    @Test fun malayTranslationKeepsTheWordsTanzilLost() = runTest {
        val text = rows("ms.basmeih").toMap()
        assertTrue(text.getValue("27:30").endsWith("`Dengan nama Allah, Yang Maha Pemurah, lagi Maha Mengasihani."), text.getValue("27:30"))
        assertTrue("Allah tidak sekali-kali menurunkan" in text.getValue("53:23"))
        assertTrue("dalam enam masa" in text.getValue("11:7"))
        assertTrue("Cukuplah Allah untuk" in text.getValue("3:173"))
        assertTrue("dengan (korban) yang kamu katakan, maka membunuh mereka" in text.getValue("3:183"), text.getValue("3:183"))
        assertTrue(text.getValue("3:183").endsWith("(dalam apa yang kamu dakwakan itu)?"), text.getValue("3:183"))
    }

    // It also carried what the translation does not say there: the print's heading for the fourth
    // juz at the end of 3:91, and the words 3:183 lost after 3:180.
    @Test fun malayTranslationCarriesNoHeadingOrAnotherAyahsWords() = runTest {
        val text = rows("ms.basmeih").toMap()
        assertEquals(emptyList(), text.filterValues { "JUZUK" in it }.keys.toList())
        assertTrue(text.getValue("3:91").endsWith("seorang penolong pun."), text.getValue("3:91"))
        assertTrue(text.getValue("3:180").endsWith("akan segala yang kamu kerjakan."), text.getValue("3:180"))
    }

    // Typing slips the build puts right, none of them a Malay word ("folalu" for "lalu" in 2:60,
    // "tldak" for "tidak" in 35:18, "lblis" with an l for the I of Iblis in 38:75), a capital the
    // name of the Quran never lacks elsewhere, and 16:120's "takat" (a level) for "taat" (obedient).
    @Test fun malayTranslationCarriesNoneOfTheSlipsRepaired() = runTest {
        val slip = listOf(
            "folalu", "wahyupunr", "menunju", "terentu", "kepuyaan", "mengertikan", "memjadi", "Al-Qufsran", "tatkata",
            "kemaraun", "apabiha", "Al-quran", "mengalahkah", "sepatunya", "lsrail", "barpaling", "lsmail", "berceri",
            "mendaapat", "behagiannya", "lbu", "Harba", "hendakah", "Sekirany", "sesugguhnya", "nengenai", "akibatya",
            "merela", "itibar", "turukan", "mukjzat", "dibangitkan", "bahkah", "oIeh", "takat", "ddia", "memgembara",
            "halya", "lsa", "meyempurnakan", "membukitkan", "Firan", "dikekhendaki", "bertindas", "seoleh", "nimatNya",
            "tldak", "kapada", "mandapat", "lblis", "kabenaran", "terdahuhu", "menyelematkan", "sepunuh", "feadah",
            "berlakunnya", "makluk", "mangerjakan", "Seungguhnya", "Sesungguhnnya",
        ).joinToString("|", prefix = "\\b(", postfix = ")\\b").toRegex()
        assertEquals(emptyList(), rows("ms.basmeih").filter { (_, row) -> slip.containsMatchIn(row) }.map { it.first })
    }

    // hi.farooq writes a nukta letter two ways (क़ as one code point, or क and the sign) and puts
    // the nukta after the virama in seven words; the build stores it in NFC, so one spelling reads
    // one way.
    @Test fun hindiTranslationIsNfc() = runTest {
        assertEquals(emptyList(), rows("hi.farooq").filter { (_, row) -> !Normalizer.isNormalized(row, Normalizer.Form.NFC) }.map { it.first })
    }

    // Characters Hindi never writes, left where a typist or the file's font conversion slipped: र
    // and न with a nukta (औऱ for और 79 times, पत्ऩी), the short e and o signs (9:12's तुम्हारॆ), the
    // candra e alone, a zero-width joiner, a double danda inside a sentence, a digit (26:216's मं1),
    // a tab and a backslash.
    @Test fun hindiTranslationCarriesNoCharacterHindiNeverWrites() = runTest {
        val never = setOf(0x0929, 0x0931, 0x0945, 0x0946, 0x094A, 0x0965, 0x200D, '\t'.code, '\\'.code) + ('0'.code..'9'.code)
        val strays = rows("hi.farooq").filter { (_, row) -> row.any { it.code in never } }
            .map { (ref, row) -> ref + " " + row.filter { it.code in never }.map { "U+%04X".format(it.code) } }
        assertEquals(emptyList(), strays)
    }

    // A nukta belongs on क ख ग ज ड ढ or फ; on any other letter, after a vowel sign or twice over it is
    // a slip, and after a vowel sign it draws as a dotted circle (2:142's ची़ज़).
    @Test fun hindiTranslationPutsEveryNuktaOnItsLetter() = runTest {
        val nukta = Char(0x093C)
        val letters = "कखगजडढफ"
        val misplaced = rows("hi.farooq").filter { (_, row) -> row.indices.any { i -> row[i] == nukta && (i == 0 || row[i - 1] !in letters) } }
        assertEquals(emptyList(), misplaced.map { it.first })
    }

    // The conversion wrote स्पष्ट (clear) for दृष्टि (sight) in 33 rows: "अल्लाह की स्पष्ट में" for "in
    // the sight of Allah", with a word between in 36:75 ("की अपनी स्पष्ट में"), and 29:38's "तीक्ष्ण
    // स्पष्ट वाले" for sharp-sighted; and it left a vowel sign or letter after स्पष्ट in eleven more
    // (स्पष्टा कर दे, स्पष्टि प्रमाण). The one row the pattern still finds is 4:69's "अल्लाह की कृपा स्पष्ट
    // रही", which reads as Hindi (the grace was evident) though 9:102 and 9:118 write कृपा-दृष्टि: the
    // build leaves it for a Hindi reader (HINDI_SPASHT_LEFT).
    @Test fun hindiTranslationWritesDrishtiWhereTheConversionWroteSpasht() = runTest {
        val slip = Regex("""की (?:\S+ )?स्पष्ट (से|में|हर)|कृपा[- ]स्पष्ट|स्पष्ट वाले|स्पष्ट[ापि] """)
        assertEquals(listOf("4:69"), rows("hi.farooq").filter { (_, row) -> slip.containsMatchIn(row) }.map { it.first })
    }

    // After ष्ट, ष्टि, प्त, ह्य and ह्र the conversion left marks and letters that make no Hindi word:
    // पथभ्रष्टि for पथभ्रष्ट, सामर्थ्य प्राप्ती है for प्राप्त है, वह्यक for वह्य (wahy), मह्रा for मह्र
    // (mahr), यह्यार for the name Yahya, a punctuation mark between such a word and its postposition
    // or verb (प्राप्त। करो), and a hyphen and a space after it whatever follows (विनष्ट- कर, प्राप्त-
    // नहीं). It split words after ष्ट (निकृष्ट तम, पथभ्रष्ट ता, स्पष्ट तः) and wrote "." for य (अत्.न्त,
    // .दि), and a typist left a dot before याद in 26:227. The same pattern as the build's HINDI_CONVERSION.
    @Test fun hindiTranslationCarriesNoStrayMarkTheConversionLeft() = runTest {
        val stray = Regex(
            """(?<![\u0900-\u097F])(?:पथभ्रष्ट(?:ि|ो|का)|विनष्ट(?:ि|म)|प्राप्त(?:ि|ी)|सृष्टल|प्रविष्ट(?:ि|ी)|इष्टि""" +
                """|स्पट्|अनिष्ट्|उत्कृष्ट्|जन्न्तों|याह्या)(?![\u0900-\u097F])""" +
                """|ष्ट (?:ता|तः|तम)(?![\u0900-\u097F])|(?:^|[\s\u0900-\u097F])\.[\u0900-\u097F]""" +
                """|वह्य(?![\s)]|$)|मह्र(?![\s)ो]|$)|यह्या(?![\s,!?।)]|$)""" +
                """|(?:ष्ट|ष्टि|ष्टा|प्त|ह्य|ह्र)[,;!।\-"\\]\s(?:को|की|के|का|से|में|पर|कर|हो|है|लोग|किताब|प्रमाण|फल|अशोभनीय|निश्चित)""" +
                """|(?:ष्ट|प्त|ह्य|ह्र)-\s""",
        )
        val found = rows("hi.farooq").mapNotNull { (ref, row) -> stray.find(row)?.let { "$ref ${it.value}" } }
        assertEquals(emptyList(), found)
    }

    // A vowel sign or virama belongs on a consonant (or its nukta), and a candrabindu, anusvara or
    // visarga on a letter or a vowel sign; anywhere else it draws as a dotted circle (किेए, तु्म्हें,
    // याह्या्, निस्ंसदेह). A virama comes before a consonant, a vowel letter (2:85's फिद्ए breaks the
    // syllable on purpose), a non-joiner or a hyphen, never at a word's end (39:61's अनिष्ट्).
    @Test fun hindiTranslationDrawsNoDottedCircle() = runTest {
        val consonants = '\u0915'..'\u0939'
        val vowelSigns = ('\u093E'..'\u094C').toSet() + '\u0962' + '\u0963'
        val vowelLetters = ('\u0904'..'\u0914').toSet() + '\u0960' + '\u0961'
        val signs = setOf('\u0901', '\u0902', '\u0903')
        val virama = '\u094D'
        val nukta = '\u093C'
        fun misplaced(row: String): Boolean = row.indices.any { i ->
            val c = row[i]
            val before = if (i == 0) ' ' else row[i - 1]
            val after = row.getOrNull(i + 1)
            when {
                (c in vowelSigns || c == virama) && before !in consonants && before != nukta -> true
                c in signs && before !in consonants && before !in vowelSigns && before !in vowelLetters && before != nukta -> true
                c == virama -> after == null || (after !in consonants && after !in vowelLetters && after != '\u200C' && after != '-')
                else -> false
            }
        }
        assertEquals(emptyList(), rows("hi.farooq").filter { (_, row) -> misplaced(row) }.map { it.first })
    }

    // Every bracket closes, or opens before it closes: 44:58 opened one at its end, 53:37 closed one
    // it never opened, 2:133 and 4:46 left the words they add open. 2:167's stays open, because where
    // it closes is a Hindi reader's call.
    @Test fun hindiTranslationBalancesEveryBracketButOne() = runTest {
        fun balanced(row: String): Boolean {
            var depth = 0
            for (c in row) when (c) {
                '(' -> depth++
                ')' -> if (depth == 0) return false else depth--
            }
            return depth == 0
        }
        assertEquals(listOf("2:167"), rows("hi.farooq").filter { (_, row) -> !balanced(row) }.map { it.first })
    }

    // Every entry of the build's TRANSLATION_REPAIRS, from its copy in TranslationRepairTable.kt: the
    // repaired text is in its row, and the damaged text is not, unless the repair itself writes it
    // (27:30's basmala follows the words it is put after). An entry dropped from the script leaves its
    // damage in the rebuilt file, and this names it.
    @Test fun everyRepairTheBuildListsIsInTheBundledText() = runTest {
        fun String.occurrences(part: String): Int {
            var count = 0
            var from = indexOf(part)
            while (from >= 0) {
                count++
                from = indexOf(part, from + part.length)
            }
            return count
        }
        assertEquals(setOf("en.sahih", "bn.bengali", "id.indonesian", "ms.basmeih", "hi.farooq"), TRANSLATION_REPAIR_TABLE.map { it.translationId }.toSet())
        val texts = TRANSLATION_REPAIR_TABLE.map { it.translationId }.distinct().associateWith { rows(it).toMap() }
        val unrepaired = TRANSLATION_REPAIR_TABLE.filter { repair ->
            val row = texts.getValue(repair.translationId).getValue("${repair.surah}:${repair.ayah}")
            repair.repaired !in row || row.occurrences(repair.damaged) != repair.repaired.occurrences(repair.damaged)
        }
        assertEquals(emptyList(), unrepaired.map { "${it.translationId} ${it.surah}:${it.ayah} ${it.damaged}" })
    }

    // 18 Dec 2026: ten rows of Tanzil's en.sahih write "Allah 's" with a space before the apostrophe, a
    // conversion artefact: Saheeh International's own text (Quran.com's copy, the print) writes
    // "Allah's", as the text does for every other possessive.
    @Test fun englishTranslationHasNoSpaceBeforeAnApostropheInAllahs() = runTest {
        val text = rows("en.sahih")
        assertEquals(emptyList(), text.filter { (_, row) -> "Allah 's" in row }.map { it.first })
        val byRef = text.toMap()
        assertTrue("[to Allah's Messenger]" in byRef.getValue("2:104"), byRef.getValue("2:104"))
        assertTrue("And Allah's punishment" in byRef.getValue("11:83"), byRef.getValue("11:83"))
    }

    // Tanzil's Bengali puts a vowel sign after a space (11:79 "বলল ু তুমি", 37:35 "উপাস্য েনই": a
    // visual-order slip of the conversion). A dependent vowel sign or virama follows a letter.
    @Test fun bengaliTranslationHasNoVowelSignAfterASpace() = runTest {
        val stray = Regex("(?<=\\s)[\\u09BE-\\u09CD]")
        assertEquals(emptyList(), rows("bn.bengali").filter { (_, row) -> stray.containsMatchIn(row) }.map { it.first })
    }

    // A "?" between two Bengali letters is a lost glyph (4:11 "দু?জন", 2:138 "পারে?আমরা"); a question
    // mark ends a sentence and a space follows it.
    @Test fun bengaliTranslationHasNoQuestionMarkInsideAWord() = runTest {
        val inside = Regex("[\\u0980-\\u09FF]\\?[\\u0980-\\u09FF]")
        assertEquals(emptyList(), rows("bn.bengali").filter { (_, row) -> inside.containsMatchIn(row) }.map { it.first })
    }

    // 66:3 "নবী বললেন,ঃ যিনি": a comma glued to the visarga that the print writes alone (as in "স্ত্রী বললেনঃ").
    @Test fun bengaliTranslationHasNoCommaBeforeAVisarga() = runTest {
        assertEquals(emptyList(), rows("bn.bengali").filter { (_, row) -> ",\u0983" in row }.map { it.first })
    }

    // The five rows read as the 1992 King Fahd print does (pp. 236, 638, 1145, 1386, 69). Tanzil stores
    // ো decomposed (ে + া), so 37:35 is matched from "উপাস্য" on.
    @Test fun bengaliFiveRepairedRowsReadAsThePrintDoes() = runTest {
        val text = rows("bn.bengali").toMap()
        assertTrue("দু জন নারীর" in text.getValue("4:11"), text.getValue("4:11"))
        assertTrue("আল্লাহ কর্তৃক নির্ধারিত" in text.getValue("4:11"), text.getValue("4:11"))
        assertTrue(text.getValue("11:79").startsWith("তারা বলল, তুমি"), text.getValue("11:79"))
        assertTrue("উপাস্য নেই, তখন" in text.getValue("37:35"), text.getValue("37:35"))
        assertTrue("নবী বললেনঃ যিনি" in text.getValue("66:3"), text.getValue("66:3"))
        assertTrue("পারে? আমরা" in text.getValue("2:138"), text.getValue("2:138"))
    }
}

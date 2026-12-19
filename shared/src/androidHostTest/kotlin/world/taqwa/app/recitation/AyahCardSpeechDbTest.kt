package world.taqwa.app.recitation

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import world.taqwa.app.feature.quran.firstAyahSharing
import world.taqwa.app.feature.quran.spokenAyah
import world.taqwa.app.quran.QuranRepository
import world.taqwa.app.quran.QuranRepositoryDbTest
import world.taqwa.app.quran.TextKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * What a screen reader hears for each ayah card in the reader, held to every row of the bundled
 * `quran.db`: the tafsir and all nine translations, all 6,236 ayahs. A phone voice never reads the
 * Quran, so the card leaves out what read-aloud leaves out ([SpeechText]): the tafsir's quotations
 * of the ayah, and a translation's opening letters, under every card that shows them, those of a
 * run of ayahs given one text included. Every other card speaks its text as it shows it.
 * JVM-only for the same reason as [QuranRepositoryDbTest].
 */
class AyahCardSpeechDbTest {

    private val repo = QuranRepository(
        driverFactory = { JdbcSqliteDriver("jdbc:sqlite:" + QuranRepositoryDbTest.dbFile().absolutePath) },
        io = Dispatchers.Unconfined,
    )

    private val translations = listOf(
        "en.sahih" to "en", "fr.hamidullah" to "fr", "tr.diyanet" to "tr", "id.indonesian" to "id", "bn.bengali" to "bn",
        "ur.junagarhi" to "ur", "fa.khorramdel" to "fa", "ms.basmeih" to "ms", "hi.farooq" to "hi",
    )

    /** The 29 surahs that open with disjoined letters. */
    private val openingSurahs = listOf(
        2, 3, 7, 10, 11, 12, 13, 14, 15, 19, 20, 26, 27, 28, 29, 30, 31, 32, 36, 38, 40, 41, 42, 43, 44, 45, 46, 50, 68,
    )

    /** The 30 ayahs that open with them: each surah's first, and 42:2. */
    private val openingAyahs = openingSurahs.map { it to 1 } + (42 to 2)

    /** The 27 of them whose tafsir names the letters (in parentheses, or before a colon at 29:1)
     * before it says, as it does at each, that they were spoken of at the start of Al-Baqarah. */
    private val tafsirNamesTheLetters = openingAyahs - listOf(2 to 1, 3 to 1, 7 to 1)

    /** «سبق», the word each of those explanations begins with. From quran.db (Muyassar's 3:1). */
    private val explanationStart = "سبق"

    private fun label(ayah: Int) = "Ayah $ayah"

    /** The card's whole text for the screen reader, its number first, as the reader builds it from
     * the surah's [texts]: a text given to a run of ayahs is spoken by the run's first. */
    private fun card(kind: TextKind, language: String, surah: Int, ayah: Int, texts: Map<Int, String>): String =
        spokenAyah(label(ayah), texts[ayah], language, kind, surah, firstAyahSharing(texts, ayah)).text

    /** What the card speaks after its number: empty when it speaks the number alone. */
    private fun afterTheNumber(kind: TextKind, language: String, surah: Int, ayah: Int, texts: Map<Int, String>): String =
        card(kind, language, surah, ayah, texts).removePrefix(label(ayah)).removePrefix(". ")

    /**
     * The cards of [id] that show the letters of one of [openings], each with the opening ayah it
     * shows them for: that ayah's own card, and every card after it whose row repeats its row.
     * Diyanet and Muyassar give one text to a run of ayahs and store it under each, so a run that
     * starts at an opening ayah shows its letters again under the run's later cards. Walked
     * forward from the opening ayah, as read-aloud groups a run, not by the reader's own helper.
     */
    private suspend fun showingTheLetters(id: String, openings: List<Pair<Int, Int>>): Map<Pair<Int, Int>, Int> {
        val cards = LinkedHashMap<Pair<Int, Int>, Int>()
        openings.forEach { (surah, ayah) -> cards[surah to ayah] = ayah }
        openings.forEach { (surah, opening) ->
            val texts = repo.translationTexts(id, surah)
            var ayah = opening + 1
            while (texts[ayah] == texts.getValue(opening)) {
                if ((surah to ayah) !in cards) cards[surah to ayah] = opening
                ayah++
            }
        }
        return cards
    }

    /** The cards in [cards] that are not opening ayahs themselves, as "surah:ayah". */
    private fun repeating(cards: Map<Pair<Int, Int>, Int>): List<String> =
        cards.filter { (card, opening) -> card.second != opening }.keys.map { (surah, ayah) -> "$surah:$ayah" }

    /** A quotation of the Quran, by read-aloud's measure: braces or ornate brackets, parentheses
     * around Arabic with at least one vowel mark for every two letters, or a parenthesis or double-quoted
     * segment straight after «قوله تعالى:», «قال تعالى:» or «كقوله:». */
    private fun quotesTheQuran(text: String): Boolean {
        if (text.any { it == '{' || it == '}' || it.code == 0xFD3E || it.code == 0xFD3F }) return true
        if (Regex("(?:قوله تعالى|قال تعالى|كقوله)\\s*:\\s*(?:\\(|\")").containsMatchIn(text)) return true
        return Regex("\\(([^()]*)\\)").findAll(text).any { match ->
            val inside = match.groupValues[1]
            val letters = inside.count { it.code in 0x0621..0x064A }
            val marks = inside.count { it.code in 0x064B..0x0652 || it.code == 0x0670 }
            letters > 0 && marks * 2 >= letters
        }
    }

    @Test
    fun noTafsirCardSpeaksAQuotationOfTheQuran() = runTest {
        val quoting = mutableListOf<String>()
        val stillQuoting = mutableListOf<String>()
        (1..114).forEach { surah ->
            val texts = repo.translationTexts("ar.muyassar", surah)
            texts.forEach { (ayah, text) ->
                if (quotesTheQuran(text)) quoting += "$surah:$ayah"
                if (quotesTheQuran(card(TextKind.TAFSIR, "ar", surah, ayah, texts))) stillQuoting += "$surah:$ayah"
            }
        }
        assertEquals(emptyList(), stillQuoting, "${stillQuoting.size} tafsir cards still quote the Quran")
        // The rows this test is about are still in the database.
        assertEquals(13, quoting.size, "$quoting")
    }

    @Test
    fun noTafsirCardSpeaksASurahsOpeningLetters() = runTest {
        val cards = showingTheLetters("ar.muyassar", tafsirNamesTheLetters)
        val wrong = cards.keys.mapNotNull { (surah, ayah) ->
            val texts = repo.translationTexts("ar.muyassar", surah)
            val spoken = afterTheNumber(TextKind.TAFSIR, "ar", surah, ayah, texts)
            // From the explanation on, and nothing after the letters lost.
            val failed = listOfNotNull(
                "letters spoken".takeUnless { spoken.startsWith(explanationStart) },
                "words lost".takeUnless { texts.getValue(ayah).endsWith(spoken) },
            )
            if (failed.isEmpty()) null else "$surah:$ayah (${failed.joinToString()})"
        }
        assertEquals(emptyList(), wrong, "${wrong.size} of ${cards.size} tafsir cards that show the letters are wrong")
        // The rows this test is about are still in the database: the 27 opening ayahs, and the five
        // cards whose row repeats one of theirs (42:2 repeats 42:1 too, and is one of the 27).
        assertEquals(listOf("14:2", "38:2", "68:2", "68:3", "68:4"), repeating(cards))
        assertEquals(32, cards.size)
    }

    @Test
    fun noTranslationCardSpeaksTheOpeningLetters() = runTest {
        val wrong = mutableListOf<String>()
        val repeatingRows = mutableListOf<String>()
        var compared = 0
        translations.forEach { (id, language) ->
            val cards = showingTheLetters(id, openingAyahs)
            repeatingRows += repeating(cards).map { "$id $it" }
            cards.forEach { (card, opening) ->
                val (surah, ayah) = card
                val texts = repo.translationTexts(id, surah)
                val text = texts.getValue(ayah)
                val spoken = afterTheNumber(TextKind.TRANSLATION, language, surah, ayah, texts)
                val voice = SpeechText.speakable(TextKind.TRANSLATION, language, surah, opening, text)
                // Read-aloud's voice on what the card speaks, with the letters rule off (no surah
                // 999 opens with letters), is its voice on the opening ayah's text: the card leaves
                // out exactly the letters the voice leaves out. It keeps every word after them as
                // the card shows them, and where there were only the letters it speaks its number alone.
                val failed = listOfNotNull(
                    "letters spoken".takeUnless { SpeechText.speakable(TextKind.TRANSLATION, language, 999, 1, spoken) == voice },
                    "words lost".takeUnless { text.endsWith(spoken) },
                    "not the number alone".takeUnless { voice.isNotEmpty() || card(TextKind.TRANSLATION, language, surah, ayah, texts) == label(ayah) },
                )
                if (failed.isNotEmpty()) wrong += "$id $surah:$ayah (${failed.joinToString()})"
                compared++
            }
        }
        assertEquals(emptyList(), wrong, "${wrong.size} of $compared translation cards that show the letters are wrong")
        // The rows this test is about are still in the database: the 30 opening ayahs of all nine
        // translations, and the five Diyanet cards whose row repeats one of theirs.
        assertEquals(listOf("tr.diyanet 11:2", "tr.diyanet 11:3", "tr.diyanet 14:2", "tr.diyanet 38:2", "tr.diyanet 68:2"), repeatingRows)
        assertEquals(275, compared)
    }

    @Test
    fun everyOtherCardSpeaksItsTextAsItShowsIt() = runTest {
        val texts = translations.map { (id, language) -> Triple(id, language, TextKind.TRANSLATION) } +
            Triple("ar.muyassar", "ar", TextKind.TAFSIR)
        var compared = 0
        val changed = mutableListOf<String>()
        texts.forEach { (id, language, kind) ->
            // The cards the two letters tests hold, and no more: what the rules may reach but
            // finds no Quran words in (Muyassar's 2:1, 30:3 and the rest) speaks as it shows.
            val showingTheLetters = showingTheLetters(id, if (kind == TextKind.TAFSIR) tafsirNamesTheLetters else openingAyahs).keys
            (1..114).forEach { surah ->
                val rows = repo.translationTexts(id, surah)
                rows.forEach { (ayah, text) ->
                    val untouched = (surah to ayah) !in showingTheLetters && !(kind == TextKind.TAFSIR && quotesTheQuran(text))
                    if (untouched && text.isNotBlank()) {
                        if (card(kind, language, surah, ayah, rows) != "${label(ayah)}. $text") changed += "$id $surah:$ayah"
                        compared++
                    }
                }
            }
        }
        assertTrue(changed.isEmpty(), "${changed.size} cards speak other than they show, first: ${changed.take(40)}")
        assertTrue(compared > 60_000, "only $compared cards compared")
    }
}

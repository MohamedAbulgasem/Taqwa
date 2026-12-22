package world.taqwa.app.feature.quran

import androidx.compose.ui.text.intl.LocaleList
import world.taqwa.app.quran.TextKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AyahSpeechTest {

    @Test
    fun anAyahIsItsNumberThenItsTranslation() {
        val spoken = spokenAyah("Ayah 255", "Allah — there is no deity except Him.", "en", TextKind.TRANSLATION, surah = 2, ayah = 255)
        assertEquals("Ayah 255. Allah — there is no deity except Him.", spoken.text)
    }

    @Test
    fun theTranslationRunCarriesItsOwnLanguage() {
        val spoken = spokenAyah("Verset 255", "Allah ! Point de divinité à part Lui.", "fr", TextKind.TRANSLATION, surah = 2, ayah = 255)
        val runs = spoken.spanStyles.filter { it.item.localeList != null }
        assertEquals(1, runs.size)
        assertEquals(LocaleList("fr"), runs.single().item.localeList)
        assertEquals("Verset 255. ".length, runs.single().start)
        assertEquals(spoken.text.length, runs.single().end)
    }

    @Test
    fun withoutATranslationOnlyTheNumberIsSpoken() {
        val spoken = spokenAyah("Ayah 1", null, "en", TextKind.TRANSLATION, surah = 1, ayah = 1)
        assertEquals("Ayah 1", spoken.text)
        assertTrue(spoken.spanStyles.isEmpty())
        assertEquals("Ayah 1", spokenAyah("Ayah 1", "  ", "en", TextKind.TRANSLATION, surah = 1, ayah = 1).text)
    }

    // ── The Quran's own words in the translation's place: a phone voice never reads them ─────

    /** Junagarhi's Urdu at 2:1: the disjoined letters, in the Quran's own script. From quran.db. */
    private val urduAlifLamMeem = "الم"

    /** Saheeh International at 2:1 and at 10:1, where the translation's words follow the letters. */
    private val englishAlifLamMeem = "Alif, Lam, Meem."
    private val englishAlifLamRa = "Alif, Lam, Ra. These are the verses of the wise Book"

    /** Tafsir al-Muyassar at 1:2, up to its first comma: the ayah, quoted fully voweled in
     * parentheses, then the tafsir's own words. From quran.db. */
    private val muyassarOneTwo = "(الحَمْدُ للهِ رَبِّ العَالَمِينَ) الثناء على الله بصفاته التي كلُّها أوصاف كمال"

    /** Tanzil's transliteration of 1:2, the ayah itself in Latin letters. From quran.db. */
    private val transliteratedOneTwo = "Alhamdu lillahi rabbi alAAalameena"

    @Test
    fun aTranslationThatIsOnlyTheOpeningLettersLeavesTheNumberAlone() {
        val spoken = spokenAyah("Ayah 1", urduAlifLamMeem, "ur", TextKind.TRANSLATION, surah = 2, ayah = 1)
        assertEquals("Ayah 1", spoken.text)
        assertTrue(spoken.spanStyles.isEmpty())
    }

    @Test
    fun theWordsAfterTheOpeningLettersAreSpokenInTheirOwnLanguage() {
        val spoken = spokenAyah("Ayah 1", englishAlifLamRa, "en", TextKind.TRANSLATION, surah = 10, ayah = 1)
        assertEquals("Ayah 1. " + englishAlifLamRa.substringAfter(". "), spoken.text)
        val run = spoken.spanStyles.single { it.item.localeList != null }
        assertEquals(LocaleList("en"), run.item.localeList)
        assertEquals("Ayah 1. ".length, run.start)
        assertEquals(spoken.text.length, run.end)
    }

    @Test
    fun aTafsirsQuotationOfTheAyahIsNotSpoken() {
        val spoken = spokenAyah("Ayah 2", muyassarOneTwo, "ar", TextKind.TAFSIR, surah = 1, ayah = 2)
        val quotation = muyassarOneTwo.substringAfter('(').substringBefore(')')
        assertFalse(quotation in spoken.text, spoken.text)
        assertEquals("Ayah 2. " + muyassarOneTwo.substringAfter(") "), spoken.text)
    }

    @Test
    fun theSameLettersOutsideAnOpeningAyahAreStillSpoken() {
        // Only the 30 ayahs that open with the letters lose them: 2:2 is not one of them.
        assertEquals(
            "Ayah 2. $englishAlifLamMeem",
            spokenAyah("Ayah 2", englishAlifLamMeem, "en", TextKind.TRANSLATION, surah = 2, ayah = 2).text,
        )
        assertEquals(
            "Ayah 2. $urduAlifLamMeem",
            spokenAyah("Ayah 2", urduAlifLamMeem, "ur", TextKind.TRANSLATION, surah = 2, ayah = 2).text,
        )
    }

    @Test
    fun aTransliterationInTheTranslationsPlaceIsNeverSpoken() {
        assertEquals("Ayah 2", spokenAyah("Ayah 2", transliteratedOneTwo, "en", TextKind.TRANSLITERATION, surah = 1, ayah = 2).text)
    }

    // ── One text given to a run of ayahs: every card of the run speaks it as its first ayah does ──

    /** Diyanet's Turkish at Hud 11:1, up to its second full stop. Diyanet gives the one text to
     * 11:1, 11:2 and 11:3, and quran.db stores it under each. From quran.db. */
    private val turkishElifLamRa = "Elif, Lam, Ra. Bu Kitap, hakim ve haberdar olan Allah tarafından, Allah'tan başkasına kulluk etmeyesiniz diye ayetleri kesin kılınmış, sonra da uzun uzadıya açıklanmış bir Kitap'dır."

    /** Diyanet's Turkish at Hud 11:4, the ayah after that run. From quran.db. */
    private val turkishHudFour = "Dönüşünüz ancak Allah'adır. O her şeye Kadir'dir."

    private val hud = mapOf(1 to turkishElifLamRa, 2 to turkishElifLamRa, 3 to turkishElifLamRa, 4 to turkishHudFour)

    @Test
    fun everyCardOfARunThatOpensWithTheLettersSpeaksWithoutThem() {
        (1..3).forEach { ayah ->
            val spoken = spokenAyah("$ayah. ayet", hud[ayah], "tr", TextKind.TRANSLATION, surah = 11, ayah = firstAyahSharing(hud, ayah))
            assertEquals("$ayah. ayet. " + turkishElifLamRa.substringAfter(". "), spoken.text)
        }
        val after = spokenAyah("4. ayet", hud[4], "tr", TextKind.TRANSLATION, surah = 11, ayah = firstAyahSharing(hud, 4))
        assertEquals("4. ayet. $turkishHudFour", after.text)
    }

    @Test
    fun aRunIsTheConsecutiveAyahsThatCarryTheSameText() {
        assertEquals(listOf(1, 1, 1, 4), (1..4).map { firstAyahSharing(hud, it) })
        // As read-aloud groups a run: a missing ayah ends it, and an ayah with no text is its own.
        assertEquals(3, firstAyahSharing(mapOf(1 to turkishElifLamRa, 3 to turkishElifLamRa), 3))
        assertEquals(5, firstAyahSharing(hud, 5))
    }

    // ── The translation away from its ayah's card: under a search hit, and on an Adhkar page ─────

    @Test
    fun aTranslationByItselfIsSpokenAsItsCardSpeaksIt() {
        val spoken = assertNotNull(spokenTranslation(englishAlifLamRa, "en", TextKind.TRANSLATION, surah = 10, ayah = 1))
        assertEquals(englishAlifLamRa.substringAfter(". "), spoken.text)
        val run = spoken.spanStyles.single()
        assertEquals(LocaleList("en"), run.item.localeList)
        assertEquals(0 to spoken.text.length, run.start to run.end)
    }

    @Test
    fun aTranslationWithNothingButTheQuransWordsIsNotSpokenAtAll() {
        assertNull(spokenTranslation(urduAlifLamMeem, "ur", TextKind.TRANSLATION, surah = 2, ayah = 1))
        assertNull(spokenTranslation(transliteratedOneTwo, "en", TextKind.TRANSLITERATION, surah = 1, ayah = 2))
        assertNull(spokenTranslation(null, "en", TextKind.TRANSLATION, surah = 2, ayah = 255))
    }

    @Test
    fun aPassageSpeaksARunsTextOnceAndWithoutTheLetters() {
        val words = turkishElifLamRa.substringAfter(". ")
        val spoken = assertNotNull(spokenPassage(hud, 1..4, "tr", TextKind.TRANSLATION, surah = 11))
        assertEquals("$words $turkishHudFour", spoken.text)
        assertEquals(LocaleList("tr"), spoken.spanStyles.single().item.localeList)
        // A passage that begins inside the run shows the run's text with its letters, and speaks it without.
        assertEquals(words, spokenPassage(hud, listOf(2), "tr", TextKind.TRANSLATION, surah = 11)?.text)
    }

    @Test
    fun aPassageLeavesOutTheAyahATafsirQuotes() {
        val before = "words of the ayah before"
        val spoken = spokenPassage(mapOf(1 to before, 2 to muyassarOneTwo), 1..2, "ar", TextKind.TAFSIR, surah = 1)
        assertEquals("$before " + muyassarOneTwo.substringAfter(") "), spoken?.text)
    }

    @Test
    fun aPassageOfNothingButTheLettersIsNotSpoken() {
        assertNull(spokenPassage(mapOf(1 to urduAlifLamMeem), listOf(1), "ur", TextKind.TRANSLATION, surah = 2))
        // Nor an ayah the translation has no text for.
        assertNull(spokenPassage(emptyMap(), listOf(255), "en", TextKind.TRANSLATION, surah = 2))
        // The words that follow the letters' ayah are spoken without a gap where the letters were.
        val spoken = spokenPassage(mapOf(1 to urduAlifLamMeem, 2 to "words"), 1..2, "ur", TextKind.TRANSLATION, surah = 2)
        assertEquals("words", spoken?.text)
    }
}

package world.taqwa.app.feature.quran

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import okio.Path.Companion.toPath
import world.taqwa.app.quran.Ayah
import world.taqwa.app.quran.ReadingSettings
import world.taqwa.app.quran.TextKind
import world.taqwa.app.quran.TranslationInfo
import world.taqwa.app.settings.BookmarkStore
import world.taqwa.app.settings.SettingsRepository
import kotlin.random.Random
import kotlin.random.nextULong
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

/**
 * What a search hands a screen reader for each hit. A phone voice never reads the Quran, and a
 * translation can hold its words: the letters a surah opens with, the ayahs a tafsir quotes. As the
 * reader tells its cards, the search tells its rows what kind of text they show and which ayah each
 * text belongs to, and the row speaks by the two ([spokenTranslation]). Every way a hit gets its
 * translation is here: found by it, filled in under an Arabic hit, and a typed reference's.
 * Its own file beside [QuranRootViewModelTest], on the same [FakeQuranSource].
 */
class QuranSearchSpeechTest {

    /** Tafsir al-Muyassar at 1:2, up to its first comma: the ayah, quoted fully voweled in
     * parentheses, then the tafsir's own words. From quran.db. */
    private val muyassarOneTwo = "(الحَمْدُ للهِ رَبِّ العَالَمِينَ) الثناء على الله بصفاته التي كلُّها أوصاف كمال"

    /** A clause of Muyassar's 43:57, which quotes 21:98 with its number. From quran.db. */
    private val muyassarQuotingAnbiya = "وذلك عندما نزل قوله تعالى {إِنَّكُمْ وَمَا تَعْبُدُونَ مِنْ دُونِ اللَّهِ حَصَبُ جَهَنَّمَ أَنْتُمْ لَهَا وَارِدُونَ (21:98)}"

    /** Diyanet's Turkish at Hud 11:1, up to its second full stop: one text given to 11:1, 11:2 and
     * 11:3, and stored under each. Then Hud 11:4. From quran.db. */
    private val turkishElifLamRa = "Elif, Lam, Ra. Bu Kitap, hakim ve haberdar olan Allah tarafından, Allah'tan başkasına kulluk etmeyesiniz diye ayetleri kesin kılınmış, sonra da uzun uzadıya açıklanmış bir Kitap'dır."
    private val turkishHudFour = "Dönüşünüz ancak Allah'adır. O her şeye Kadir'dir."

    /** Junagarhi's Urdu at 2:1, nothing but the letters. From quran.db. */
    private val urduAlifLamMeem = "الم"

    private val muyassar = TranslationInfo("ar.muyassar", "ar", "Muyassar", "Muyassar", "licence", "url", TextKind.TAFSIR)
    private val diyanet = TranslationInfo("tr.diyanet", "tr", "Diyanet", "Diyanet", "licence", "url", TextKind.TRANSLATION)
    private val junagarhi = TranslationInfo("ur.junagarhi", "ur", "Junagarhi", "Junagarhi", "licence", "url", TextKind.TRANSLATION)

    private val hud = mapOf(1 to turkishElifLamRa, 2 to turkishElifLamRa, 3 to turkishElifLamRa, 4 to turkishHudFour)

    /** An ayah whose Arabic is a stand-in: one word of its own, so that an Arabic query finds it alone. */
    private fun ayah(surah: Int, number: Int, text: String) =
        Ayah(surah, number, text, page = 1, juz = 1, hizbQuarter = 1, sajdah = 0)

    private fun TestScope.store(name: String) = PreferenceDataStoreFactory.createWithPath(scope = backgroundScope) {
        "/tmp/taqwa-quran-search-speech-$name-${Random.nextULong()}.preferences_pb".toPath()
    }

    /** The root after [query], read in [translation], whose rows are [texts] by surah. */
    private suspend fun TestScope.searched(
        translation: TranslationInfo,
        texts: Map<Int, Map<Int, String>>,
        query: String,
        ayahs: Map<Int, List<Ayah>>,
        languageTag: String = "en",
    ): QuranRootUiState.Ready {
        val settings = SettingsRepository(store("settings"))
        settings.setReadingSettings(ReadingSettings(translationId = translation.id))
        val source = FakeQuranSource(
            ayahsBySurah = ayahs,
            translationsList = listOf(translation),
            translationTextsById = mapOf(translation.id to texts),
        )
        val vm = QuranRootViewModel(source, settings, BookmarkStore(store("bookmarks")) { 1L }, languageTag)
        vm.load(); vm.start(backgroundScope)
        vm.setFilter(query)
        advanceTimeBy(300)
        return vm.state.value as QuranRootUiState.Ready
    }

    private val QuranRootUiState.Ready.hits get() = (search as SearchState.Results).hits

    /** What each hit's row gives a screen reader for its translation, as the row asks for it. */
    private fun QuranRootUiState.Ready.spoken(): Map<String, String?> = hits.associate { hit ->
        "${hit.surah}:${hit.ayah}" to
            spokenTranslation(hit.translation, translationLanguage, translationKind, hit.surah, hit.translationAyah)?.text
    }

    @Test
    fun anArabicHitNeverSpeaksTheAyahItsTafsirQuotes() = runTest {
        val ready = searched(
            muyassar,
            texts = mapOf(1 to mapOf(2 to muyassarOneTwo)),
            query = "الحمد",
            ayahs = mapOf(1 to listOf(ayah(1, 2, "الحمد"))),
        )
        assertEquals(TextKind.TAFSIR, ready.translationKind)
        // The row still shows the tafsir whole; the voice is given it without the quotation.
        assertEquals(muyassarOneTwo, ready.hits.single().translation)
        assertEquals(mapOf<String, String?>("1:2" to muyassarOneTwo.substringAfter(") ")), ready.spoken())
    }

    @Test
    fun aHitTheTafsirsOwnWordsFoundNeverSpeaksWhatItQuotes() = runTest {
        // Under an Arabic interface too, where an Arabic hit shows no translation but this one does.
        for (languageTag in listOf("en", "ar")) {
            val ready = searched(
                muyassar,
                texts = mapOf(43 to mapOf(57 to muyassarQuotingAnbiya)),
                query = "21:98",
                ayahs = mapOf(21 to listOf(ayah(21, 1, "a")), 43 to listOf(ayah(43, 57, "b"))),
                languageTag = languageTag,
            )
            assertEquals(muyassarQuotingAnbiya, ready.hits.single().translation, languageTag)
            assertEquals(mapOf<String, String?>("43:57" to muyassarQuotingAnbiya.substringBefore(" {")), ready.spoken(), languageTag)
        }
    }

    @Test
    fun everyHitOfARunSpeaksItsTextByTheRunsFirstAyah() = runTest {
        val ready = searched(diyanet, texts = mapOf(11 to hud), query = "Allah", ayahs = mapOf(11 to (1..4).map { ayah(11, it, "a$it") }))
        assertEquals(listOf(1, 1, 1, 4), ready.hits.map { it.translationAyah })
        val words = turkishElifLamRa.substringAfter(". ")
        assertEquals(mapOf<String, String?>("11:1" to words, "11:2" to words, "11:3" to words, "11:4" to turkishHudFour), ready.spoken())
    }

    @Test
    fun anArabicHitInsideARunSpeaksItsTextByTheRunsFirstAyah() = runTest {
        // Only 11:3 is found: the run's first ayah is not among the hits.
        val ayahs = listOf("الر", "الله", "الحمد", "ملك")
        val ready = searched(
            diyanet,
            texts = mapOf(11 to hud),
            query = ayahs[2],
            ayahs = mapOf(11 to ayahs.mapIndexed { i, text -> ayah(11, i + 1, text) }),
        )
        assertEquals(listOf(11 to 3), ready.hits.map { it.surah to it.ayah })
        assertEquals(turkishElifLamRa, ready.hits.single().translation)
        assertEquals(mapOf<String, String?>("11:3" to turkishElifLamRa.substringAfter(". ")), ready.spoken())
    }

    @Test
    fun aTypedReferenceSpeaksItsTextByTheRunsFirstAyah() = runTest {
        val ready = searched(diyanet, texts = mapOf(11 to hud), query = "11:2", ayahs = mapOf(11 to (1..4).map { ayah(11, it, "a$it") }))
        assertEquals(listOf(11 to 2), ready.hits.map { it.surah to it.ayah })
        assertEquals(mapOf<String, String?>("11:2" to turkishElifLamRa.substringAfter(". ")), ready.spoken())
    }

    @Test
    fun aReferenceTakenOutOfARunLeavesTheRestOfItNamedByItsFirstAyah() = runTest {
        // The run's own text names 11:2, so 11:1 and 11:3 follow the typed ayah, without 11:2 between
        // them; under an Arabic interface nothing but the hits says that 11:3 is of the same run.
        val naming = "$turkishElifLamRa (11:2)"
        for (languageTag in listOf("en", "ar")) {
            val ready = searched(
                diyanet,
                texts = mapOf(11 to mapOf(1 to naming, 2 to naming, 3 to naming)),
                query = "11:2",
                ayahs = mapOf(11 to (1..3).map { ayah(11, it, "a$it") }),
                languageTag = languageTag,
            )
            assertEquals(listOf(2, 1, 3), ready.hits.map { it.ayah }, languageTag)
            ready.spoken().forEach { (hit, said) -> assertFalse(said.orEmpty().startsWith("Elif"), "$languageTag $hit: $said") }
        }
    }

    @Test
    fun aHitWithNothingButTheLettersSpeaksNoTranslation() = runTest {
        val ready = searched(
            junagarhi,
            texts = mapOf(2 to mapOf(1 to urduAlifLamMeem)),
            query = urduAlifLamMeem,
            ayahs = mapOf(2 to listOf(ayah(2, 1, urduAlifLamMeem))),
        )
        assertEquals(urduAlifLamMeem, ready.hits.single().translation)
        assertNull(ready.spoken().getValue("2:1"))
    }
}

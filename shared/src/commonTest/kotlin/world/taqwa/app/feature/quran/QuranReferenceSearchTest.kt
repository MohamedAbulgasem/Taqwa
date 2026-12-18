package world.taqwa.app.feature.quran

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import okio.Path.Companion.toPath
import world.taqwa.app.quran.Ayah
import world.taqwa.app.settings.BookmarkStore
import world.taqwa.app.settings.SettingsRepository
import kotlin.random.Random
import kotlin.random.nextULong
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * A reference typed into the Quran search (2:255, in any script's digits) puts that ayah first,
 * as an ordinary result row that opens the ayah like any other: no jump, and the usual results
 * after it. Its own file, beside [QuranRootViewModelTest], on the same [FakeQuranSource].
 */
class QuranReferenceSearchTest {

    private fun TestScope.settings(name: String) = SettingsRepository(
        PreferenceDataStoreFactory.createWithPath(scope = backgroundScope) { "/tmp/taqwa-quran-reference-test-$name.preferences_pb".toPath() },
    )

    private fun TestScope.bookmarkStore(name: String) = BookmarkStore(
        PreferenceDataStoreFactory.createWithPath(scope = backgroundScope) {
            "/tmp/taqwa-quran-reference-bm-$name-${Random.nextULong()}.preferences_pb".toPath()
        },
    ) { 1L }

    /** Al-Baqarah 254 to 256, all three on page 42 as in the Mushaf. The Arabic is a stand-in: these
     * tests follow the rows, not the text. */
    private fun ayah(number: Int) = Ayah(
        surah = 2, number = number, text = "arabic 2:$number", page = 42, juz = 3, hizbQuarter = 1, sajdah = 0,
        followedBy = "arabic 2:${number + 1}",
    )

    /** Saheeh's openings of 2:254 to 2:256, or [texts] in their place. */
    private fun source(texts: Map<Int, Map<Int, String>> = SAHEEH) = FakeQuranSource(
        ayahsBySurah = mapOf(2 to listOf(ayah(254), ayah(255), ayah(256))),
        translationTextsById = mapOf("en.sahih" to texts),
    )

    private fun TestScope.viewModel(name: String, source: FakeQuranSource, languageTag: String = "en") =
        QuranRootViewModel(source, settings(name), bookmarkStore(name), languageTag)

    private fun QuranRootViewModel.results() = (state.value as QuranRootUiState.Ready).search as SearchState.Results

    /** [ascii]'s digits written with the digits whose zero is [zero], made by code, never typed. */
    private fun native(zero: Int, ascii: String) =
        ascii.map { if (it in '0'..'9') Char(zero + (it - '0')) else it }.joinToString("")

    @Test
    fun aReferenceComesFirstAsAnOrdinaryRowThatOpensItsAyah() = runTest {
        val vm = viewModel("first", source())
        vm.load(); vm.start(backgroundScope)
        vm.setFilter("2:255")
        advanceTimeBy(300)
        val hit = vm.results().hits.first()
        assertEquals(2 to 255, hit.surah to hit.ayah)
        assertEquals("arabic 2:255", hit.arabic)
        assertEquals("arabic 2:256", hit.followedBy)
        assertEquals(SAHEEH.getValue(2).getValue(255), hit.translation)
        // Nothing in the ayah is lit: the reference names the ayah and matches none of its words.
        assertTrue(hit.matchedWords.isEmpty())
        // A tap opens the hit's own surah and ayah, in the Mushaf at its page.
        assertEquals(42, vm.pageFor(hit.surah, hit.ayah))
    }

    @Test
    fun aReferenceInArabicIndicOrPersianDigitsComesFirstToo() = runTest {
        for ((name, zero) in listOf("arabic-indic" to 0x0660, "persian" to 0x06F0)) {
            val vm = viewModel(name, source())
            vm.load(); vm.start(backgroundScope)
            vm.setFilter(native(zero, "2:255"))
            advanceTimeBy(300)
            assertEquals(listOf(2 to 255), vm.results().hits.map { it.surah to it.ayah }, name)
        }
    }

    // Under an Arabic interface the row is as an Arabic hit's: the ayah alone, no translation.
    @Test
    fun underAnArabicInterfaceTheReferencedAyahComesWithoutATranslation() = runTest {
        val vm = viewModel("arabic-ui", source(), languageTag = "ar")
        vm.load(); vm.start(backgroundScope)
        vm.setFilter("2:255")
        advanceTimeBy(300)
        val hit = vm.results().hits.single()
        assertEquals(2 to 255, hit.surah to hit.ayah)
        assertNull(hit.translation)
    }

    // A translation that writes a reference is still searched for it, as Muyassar quotes (21:98)
    // in 43:57: those rows follow the referenced ayah, which is not repeated among them.
    @Test
    fun theUsualResultsFollowTheReferencedAyahWithoutIt() = runTest {
        val quoting = mapOf(
            1 to mapOf(1 to "as said in (2:255)"),
            2 to mapOf(255 to "the Throne Verse (2:255)", 256 to "after (2:255)"),
        )
        val vm = viewModel("follow", source(quoting))
        vm.load(); vm.start(backgroundScope)
        vm.setFilter("2:255")
        advanceTimeBy(300)
        assertEquals(listOf(2 to 255, 1 to 1, 2 to 256), vm.results().hits.map { it.surah to it.ayah })
    }

    // Al-Baqarah has 286 ayahs and the Quran 114 surahs: these give the usual results, which hold
    // nothing here, as they did before.
    @Test
    fun aReferenceToNoAyahGivesTheUsualResults() = runTest {
        for (query in listOf("2:300", "115:1")) {
            val vm = viewModel("none-" + query.replace(':', '-'), source())
            vm.load(); vm.start(backgroundScope)
            vm.setFilter(query)
            advanceTimeBy(300)
            assertEquals(emptyList(), vm.results().hits, query)
            assertEquals(query, vm.results().query)
        }
    }

    // A surah's number alone is the surah list's, as before: Al-Kahf is listed, and no ayah is read.
    @Test
    fun aSurahNumberAloneIsAsBefore() = runTest {
        val source = source()
        val vm = viewModel("surah-number", source)
        vm.load(); vm.start(backgroundScope)
        vm.setFilter("18")
        advanceTimeBy(300)
        assertEquals(listOf(18), (vm.state.value as QuranRootUiState.Ready).filteredSurahs.map { it.number })
        assertEquals(emptyList(), vm.results().hits)
        assertEquals(emptyList(), source.ayahLoads)
    }

    private companion object {
        val SAHEEH = mapOf(
            2 to mapOf(
                254 to "O you who have believed, spend from that which We have provided for you",
                255 to "Allah - there is no deity except Him, the Ever-Living, the Sustainer of [all] existence.",
                256 to "There shall be no compulsion in [acceptance of] the religion.",
            ),
        )
    }
}

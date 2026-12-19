package world.taqwa.app.feature.quran

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import okio.Path.Companion.toPath
import world.taqwa.app.domain.GeoLocation
import world.taqwa.app.quran.Ayah
import world.taqwa.app.quran.Juz
import world.taqwa.app.quran.QuranText
import world.taqwa.app.quran.QuranTransliteration
import world.taqwa.app.quran.ReadingPosition
import world.taqwa.app.quran.ReadingSettings
import world.taqwa.app.quran.Revelation
import world.taqwa.app.quran.Surah
import world.taqwa.app.quran.TextKind
import world.taqwa.app.quran.TranslationInfo
import world.taqwa.app.settings.BookmarkStore
import world.taqwa.app.settings.SettingsRepository
import kotlin.random.Random
import kotlin.random.nextULong
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.assertNull

/**
 * [FakeQuranSource] (shared with [QuranRootViewModelTest]) fed a small surah list — 1, 2, 3, 9 and
 * 114 — that is just enough to exercise every rule [ReaderViewModel] applies: the basmala's two
 * exceptions (1 has none of its own, since it is ayah 1; 9 has none at all), a "next surah" that
 * exists (2 -> 3) and one that does not (114 -> null), and a translation/transliteration id that
 * may or may not be bundled.
 *
 * [ReaderViewModel.start] launches a settings-observing collector that runs for as long as its
 * scope lives — exactly like [world.taqwa.app.feature.qibla.QiblaViewModel.start] — so every test
 * here hands it `backgroundScope` (auto-cancelled when the test body finishes) rather than `this`,
 * and waits for the first `Ready` state through a genuine suspending [kotlinx.coroutines.flow.first]
 * rather than reading `.value` immediately: [SettingsRepository] is real, disk-backed DataStore
 * even in tests, so its first read is real (non-virtual) I/O that a bare `.value` check would race.
 */
class ReaderViewModelTest {

    // The store's writes run on the test's own scheduler (`scope = backgroundScope`), as Android's
    // DataStore testing guidance has it. On its default IO scope a write raced the virtual clock,
    // and a test waiting for the stored value could hang until runTest gave up (seen in CI).
    /** A fresh file per store, for [bookmarks]' reason and one of its own: a settings file left
     * behind by an earlier run would hand the next one whatever that run last wrote, so a test
     * that says nothing about the translation id would silently inherit one. */
    private fun TestScope.settingsRepo(name: String) = SettingsRepository(
        PreferenceDataStoreFactory.createWithPath(scope = backgroundScope) {
            "/tmp/taqwa-reader-test-$name-${Random.nextULong()}.preferences_pb".toPath()
        },
    )

    /** A fresh file per store, as in [QuranRootViewModelTest]: [BookmarkStore.toggle] is a toggle,
     * so a store that outlived an earlier run would start with the bookmark already set and the
     * toggle would remove it instead of adding it. */
    private fun TestScope.bookmarks(name: String) = BookmarkStore(
        PreferenceDataStoreFactory.createWithPath(scope = backgroundScope) {
            "/tmp/taqwa-reader-bm-$name-${Random.nextULong()}.preferences_pb".toPath()
        },
    ) { 1L }

    private fun ayahsFor(surah: Int, count: Int, page: Int = 2, juz: Int = 1): List<Ayah> =
        (1..count).map { n -> Ayah(surah, n, "$surah:$n uthmani text", page, juz, 1, 0) }

    private val surahs = listOf(
        Surah(1, "الفاتحة", "Al-Faatiha", "The Opening", Revelation.MAKKI, 7, 1, 1),
        Surah(2, "البقرة", "Al-Baqara", "The Cow", Revelation.MADANI, 286, 2, 1),
        Surah(3, "آل عمران", "Aal-i-Imraan", "The Family of Imraan", Revelation.MADANI, 200, 50, 3),
        Surah(9, "التوبة", "At-Tawbah", "The Repentance", Revelation.MADANI, 129, 187, 10),
        // Surah 9's own next-surah lookup needs this to exist even though no test asserts on it.
        Surah(10, "يونس", "Yunus", "Jonah", Revelation.MAKKI, 109, 208, 11),
        Surah(114, "الناس", "An-Naas", "Mankind", Revelation.MAKKI, 6, 604, 30),
    )

    private val sahih = TranslationInfo("en.sahih", "en", "Saheeh International", "Saheeh International", "licence", "url", TextKind.TRANSLATION)
    private val tafsir = TranslationInfo("ar.muyassar", "ar", "Tafsir al-Muyassar", "King Fahd Complex", "licence", "url", TextKind.TAFSIR)
    private val french = TranslationInfo("fr.hamidullah", "fr", "Hamidullah", "Hamidullah", "licence", "url", TextKind.TRANSLATION)
    private val transliterationInfo = TranslationInfo("en.transliteration", "en", "Transliteration", "-", "licence", "url", TextKind.TRANSLITERATION)

    private fun source(
        ayahsBySurah: Map<Int, List<Ayah>> = mapOf(
            1 to ayahsFor(1, 7),
            2 to ayahsFor(2, 286),
            3 to ayahsFor(3, 200),
            9 to ayahsFor(9, 129),
            114 to ayahsFor(114, 6),
        ),
        translationsList: List<TranslationInfo> = listOf(sahih),
        translationTextsById: Map<String, Map<Int, Map<Int, String>>> = mapOf(
            "en.sahih" to ayahsBySurah.mapValues { (_, ayahs) -> ayahs.associate { it.number to "en ${it.surah}:${it.number}" } },
            "en.transliteration" to ayahsBySurah.mapValues { (_, ayahs) -> ayahs.associate { it.number to "tl ${it.surah}:${it.number}" } },
        ),
    ) = FakeQuranSource(
        surahList = surahs,
        juzList = listOf(Juz(1, 1, 1)),
        ayahsBySurah = ayahsBySurah,
        translationsList = translationsList,
        translationTextsById = translationTextsById,
    )

    private suspend fun ReaderViewModel.awaitReady(): ReaderUiState.Ready =
        state.first { it is ReaderUiState.Ready } as ReaderUiState.Ready

    /** [BookmarkStore] is real, disk-backed DataStore even in tests, so its emissions arrive on a
     * dispatcher virtual time cannot advance: every bookmark assertion waits for the state itself
     * to carry the expected set rather than draining the scheduler. */
    private suspend fun ReaderViewModel.awaitBookmarked(predicate: (Set<Int>) -> Boolean): Set<Int> =
        (state.first { it is ReaderUiState.Ready && predicate(it.bookmarked) } as ReaderUiState.Ready).bookmarked

    /**
     * The reader on an English phone under [uiLanguage] (English unless a test says otherwise), with
     * the phone's zone London's: with no location stored, as in most tests here, the transliteration
     * is offered unless the test moves the place, the interface or the zone to Malaysia.
     */
    private fun reader(
        source: FakeQuranSource,
        settings: SettingsRepository,
        bookmarks: BookmarkStore,
        surah: Int,
        uiLanguage: String = "en",
        deviceZone: String = "Europe/London",
        initialAyah: Int = 1,
    ) = ReaderViewModel(source, settings, bookmarks, "en", uiLanguage, { deviceZone }, surah = surah, initialAyah = initialAyah)

    private val kualaLumpur = GeoLocation(3.139, 101.687, "Asia/Kuala_Lumpur", "Kuala Lumpur", "MY")
    private val london = GeoLocation(51.507, -0.128, "Europe/London", "London", "GB")

    @Test
    fun basmalaIsAbsentForAlFaatihaWhichIsAyahOneItself() = runTest {
        val vm = reader(source(), settingsRepo("basmala-1"), bookmarks("basmala-1"), surah = 1)
        vm.start(backgroundScope)
        assertNull(vm.awaitReady().basmala)
    }

    @Test
    fun basmalaIsShownForOrdinarySurahsReadFromAyahOneOfSurahOne() = runTest {
        val src = source()
        val vm = reader(src, settingsRepo("basmala-2"), bookmarks("basmala-2"), surah = 2)
        vm.start(backgroundScope)
        // Never a literal: it must be exactly the database's own 1:1 text.
        assertEquals(src.ayahs(1).first().text, vm.awaitReady().basmala)
    }

    @Test
    fun basmalaIsAbsentForAtTawbahWhichHasNoneAtAll() = runTest {
        val vm = reader(source(), settingsRepo("basmala-9"), bookmarks("basmala-9"), surah = 9)
        vm.start(backgroundScope)
        assertNull(vm.awaitReady().basmala)
    }

    @Test
    fun translationLoadsForTheStoredId() = runTest {
        val repo = settingsRepo("translation-ok")
        repo.setReadingSettings(ReadingSettings(translationId = "en.sahih"))
        val vm = reader(source(), repo, bookmarks("translation-ok"), surah = 2)
        vm.start(backgroundScope)
        val ready = vm.awaitReady()
        assertEquals("en 2:1", ready.translation[1])
        // The exposed translations list carries the same id's own name (spec §2.5's sheet reads
        // this rather than a literal), not just whatever text was fetched for the cards.
        assertEquals("Saheeh International", ready.translations.first { it.id == ready.settings.translationId }.name)
    }

    @Test
    fun anUnknownTranslationIdFallsBackToSaheehInternational() = runTest {
        val repo = settingsRepo("translation-fallback")
        repo.setReadingSettings(ReadingSettings(translationId = "xx.unbundled"))
        val vm = reader(source(), repo, bookmarks("translation-fallback"), surah = 2)
        vm.start(backgroundScope)
        // The bundled en.sahih text, not an empty map from a translation id nothing provides.
        assertEquals("en 2:1", vm.awaitReady().translation[1])
    }

    @Test
    fun theCardsAreToldWhetherTheirTextIsTheTafsirOrATranslation() = runTest {
        val repo = settingsRepo("translation-kind")
        repo.setReadingSettings(ReadingSettings(translationId = "ar.muyassar"))
        val vm = reader(source(translationsList = listOf(sahih, tafsir)), repo, bookmarks("translation-kind"), surah = 2)
        vm.start(backgroundScope)
        // The card speaks a tafsir without the ayah it quotes, and a translation without its letters.
        assertEquals(TextKind.TAFSIR, vm.awaitReady().translationKind)

        repo.setReadingSettings(ReadingSettings(translationId = "en.sahih"))
        val switched = vm.state.first { (it as? ReaderUiState.Ready)?.settings?.translationId == "en.sahih" } as ReaderUiState.Ready
        assertEquals(TextKind.TRANSLATION, switched.translationKind)
    }

    @Test
    fun translationOffLeavesTheCardsArabicOnlyAndLoadsNoText() = runTest {
        val repo = settingsRepo("translation-off")
        repo.setReadingSettings(ReadingSettings(translationId = ReadingSettings.NO_TRANSLATION))
        val src = source()
        val vm = reader(src, repo, bookmarks("translation-off"), surah = 2)
        vm.start(backgroundScope)
        val ready = vm.awaitReady()
        // Not the Saheeh fallback: "none" is the one unbundled id that means exactly what it says.
        assertEquals(emptyMap(), ready.translation)
        assertEquals(ReadingSettings.NO_TRANSLATION, ready.settings.translationId)
        assertTrue(src.translationLoads.none { (id, _) -> id != "en.transliteration" })
    }

    @Test
    fun transliterationIsNullWhenTheSettingIsOff() = runTest {
        val repo = settingsRepo("translit-off")
        repo.setReadingSettings(ReadingSettings(transliteration = false))
        val vm = reader(source(), repo, bookmarks("translit-off"), surah = 2)
        vm.start(backgroundScope)
        assertNull(vm.awaitReady().transliteration)
    }

    @Test
    fun transliterationLoadsWhenTheSettingIsOn() = runTest {
        val repo = settingsRepo("translit-on")
        repo.setReadingSettings(ReadingSettings(transliteration = true))
        val vm = reader(source(), repo, bookmarks("translit-on"), surah = 2)
        vm.start(backgroundScope)
        val ready = vm.awaitReady()
        assertEquals("tl 2:1", ready.transliteration?.get(1))
        assertTrue(ready.transliterationOffered)
    }

    // -- the Malaysia rule (QuranTransliteration): hidden, never switched off ------------------

    @Test
    fun transliterationIsNeitherLoadedNorOfferedUnderAMalayInterface() = runTest {
        val repo = settingsRepo("translit-malay")
        repo.setReadingSettings(ReadingSettings(transliteration = true))
        repo.setLocation(london)
        val src = source()
        val vm = reader(src, repo, bookmarks("translit-malay"), surah = 2, uiLanguage = "ms")
        vm.start(backgroundScope)
        val ready = vm.awaitReady()
        assertNull(ready.transliteration)
        assertFalse(ready.transliterationOffered)
        // The stored choice is kept, for the day the interface is another language.
        assertTrue(ready.settings.transliteration)
        assertTrue(src.translationLoads.none { (id, _) -> id == QuranTransliteration.ID })
    }

    @Test
    fun transliterationIsNeitherLoadedNorOfferedAtAPlaceInMalaysia() = runTest {
        val repo = settingsRepo("translit-kl")
        repo.setReadingSettings(ReadingSettings(transliteration = true))
        repo.setLocation(kualaLumpur)
        val src = source()
        val vm = reader(src, repo, bookmarks("translit-kl"), surah = 2)
        vm.start(backgroundScope)
        val ready = vm.awaitReady()
        assertNull(ready.transliteration)
        assertFalse(ready.transliterationOffered)
        assertTrue(ready.settings.transliteration)
        assertTrue(src.translationLoads.none { (id, _) -> id == QuranTransliteration.ID })
    }

    @Test
    fun withNoLocationAMalaysianZoneHidesTheTransliteration() = runTest {
        val repo = settingsRepo("translit-zone")
        repo.setReadingSettings(ReadingSettings(transliteration = true))
        val src = source()
        val vm = reader(src, repo, bookmarks("translit-zone"), surah = 2, deviceZone = "Asia/Kuching")
        vm.start(backgroundScope)
        val ready = vm.awaitReady()
        assertNull(ready.transliteration)
        assertFalse(ready.transliterationOffered)
        assertTrue(src.translationLoads.none { (id, _) -> id == QuranTransliteration.ID })
    }

    @Test
    fun leavingMalaysiaBringsTheStoredTransliterationBack() = runTest {
        val repo = settingsRepo("translit-leave")
        repo.setReadingSettings(ReadingSettings(transliteration = true))
        repo.setLocation(kualaLumpur)
        val vm = reader(source(), repo, bookmarks("translit-leave"), surah = 2)
        vm.start(backgroundScope)
        assertNull(vm.awaitReady().transliteration)

        repo.setLocation(london)
        val back = vm.state.first { (it as? ReaderUiState.Ready)?.transliteration != null } as ReaderUiState.Ready
        assertEquals("tl 2:1", back.transliteration?.get(1))
        assertTrue(back.transliterationOffered)
    }

    @Test
    fun arrivingInMalaysiaHidesItWithoutRewritingTheSetting() = runTest {
        val repo = settingsRepo("translit-arrive")
        repo.setReadingSettings(ReadingSettings(transliteration = true))
        repo.setLocation(london)
        val vm = reader(source(), repo, bookmarks("translit-arrive"), surah = 2)
        vm.start(backgroundScope)
        assertEquals("tl 2:1", vm.awaitReady().transliteration?.get(1))

        repo.setLocation(kualaLumpur)
        val hidden = vm.state.first { (it as? ReaderUiState.Ready)?.transliterationOffered == false } as ReaderUiState.Ready
        assertNull(hidden.transliteration)
        assertTrue(hidden.settings.transliteration)
        assertTrue(repo.readingSettings("en").first().transliteration)
    }

    @Test
    fun nextSurahIsTheFollowingSurahWhenOneExists() = runTest {
        val vm = reader(source(), settingsRepo("next-exists"), bookmarks("next-exists"), surah = 2)
        vm.start(backgroundScope)
        assertEquals(3, vm.awaitReady().nextSurah?.number)
    }

    @Test
    fun nextSurahIsNullAfterAnNas() = runTest {
        val vm = reader(source(), settingsRepo("next-114"), bookmarks("next-114"), surah = 114)
        vm.start(backgroundScope)
        assertNull(vm.awaitReady().nextSurah)
    }

    @Test
    fun theFirstVisibleAyahIsNotWrittenBeforeTheDebounceElapses() = runTest {
        val repo = settingsRepo("debounce-early")
        val vm = reader(source(), repo, bookmarks("debounce-early"), surah = 2)
        vm.start(backgroundScope)
        vm.awaitReady()

        vm.onFirstVisibleAyah(5)
        advanceTimeBy(300)
        // The debounce job is still parked in its `delay(500)` at 300 ms of virtual time — this
        // has nothing to do with real I/O timing, so a plain (non-waiting) read is deterministic.
        assertNull(repo.readingPosition.first())
    }

    @Test
    fun theFirstVisibleAyahIsWrittenOnceAfterTheDebounceElapses() = runTest {
        val repo = settingsRepo("debounce-late")
        val src = source()
        val vm = reader(src, repo, bookmarks("debounce-late"), surah = 2)
        vm.start(backgroundScope)
        vm.awaitReady()

        vm.onFirstVisibleAyah(5)
        advanceTimeBy(600)
        val expectedPage = src.ayahs(2).first { it.number == 5 }.page
        // A predicate wait, not `.first()`: advancing virtual time only unparks the debounce
        // job's `delay`; the write after it is real disk I/O the test must still wait out.
        assertEquals(ReadingPosition(2, 5, expectedPage), repo.readingPosition.first { it != null })
    }

    @Test
    fun rapidScrollingCollapsesIntoASingleWriteForTheLatestAyah() = runTest {
        val repo = settingsRepo("debounce-collapse")
        val vm = reader(source(), repo, bookmarks("debounce-collapse"), surah = 2)
        vm.start(backgroundScope)
        vm.awaitReady()

        vm.onFirstVisibleAyah(5)
        advanceTimeBy(200)
        vm.onFirstVisibleAyah(6)
        advanceTimeBy(200)
        vm.onFirstVisibleAyah(7)
        advanceTimeBy(600)
        assertEquals(7, repo.readingPosition.first { it != null }?.ayah)
    }

    @Test
    fun theCaptionFollowsTheFirstVisibleAyahAfterTheDebounce() = runTest {
        val repo = settingsRepo("caption")
        val src = source()
        val vm = reader(src, repo, bookmarks("caption"), surah = 2)
        vm.start(backgroundScope)
        vm.awaitReady()

        vm.onFirstVisibleAyah(5)
        advanceTimeBy(600)
        val ready = vm.state.first { (it as? ReaderUiState.Ready)?.currentAyah == 5 } as ReaderUiState.Ready
        val ayah5 = src.ayahs(2).first { it.number == 5 }
        assertEquals(ayah5.juz to ayah5.page, ready.caption)
    }

    // -- the ayah the reader was opened at (Screen.Reader.ayah) ------------------------------------

    /**
     * Al-Baqarah with Juz 2 opening where the Mushaf opens it: 2:141 ends Juz 1 on page 21, and
     * 2:142 opens Juz 2 on page 22. The tests below read the numbers back from this fake; what they
     * need is an opened ayah whose juz and page are not ayah 1's.
     */
    private val baqarahToJuz2 = (1..286).map { n ->
        val page = if (n < 142) 2 + (n - 1) * 20 / 141 else 22 + (n - 142) / 6
        val juz = when {
            n < 142 -> 1
            n < 253 -> 2
            else -> 3
        }
        Ayah(2, n, "2:$n uthmani text", page, juz, hizbQuarter = 1, sajdah = 0)
    }

    /** [source] with [baqarahToJuz2], and At-Tawbah on a page and juz of its own. The database has
     * no page for an ayah a surah lacks (`pageOfAyah` is read with `executeAsOne`), and this fake's
     * [FakeQuranSource.pageOf] throws for one in At-Tawbah as the database does. */
    private fun openedSource() = source(
        ayahsBySurah = mapOf(
            1 to ayahsFor(1, 7, page = 1),
            2 to baqarahToJuz2,
            9 to ayahsFor(9, 129, page = 187, juz = 10),
        ),
    )

    /**
     * Opened at an ayah, the reader is at that ayah from its first state: the caption names the
     * opened ayah's juz and page before the list has reported anything, not ayah 1's for the first
     * half second.
     */
    @Test
    fun aReaderOpenedAtAnAyahCaptionsItBeforeTheListReports() = runTest {
        val src = openedSource()
        val vm = reader(src, settingsRepo("opened-caption"), bookmarks("opened-caption"), surah = 2, initialAyah = 142)
        vm.start(backgroundScope)
        val ready = vm.awaitReady()

        val opened = src.ayahs(2).first { it.number == 142 }
        val first = src.ayahs(2).first()
        assertTrue((opened.juz to opened.page) != (first.juz to first.page), "the fake must tell the opened ayah from ayah 1")
        assertEquals(142, ready.currentAyah)
        assertEquals(opened.juz to opened.page, ready.caption)
    }

    /** The Mushaf toggle in the reader's first half second, before the list has reported the ayah
     * on screen, opens the page of the ayah the reader was opened at, not ayah 1's. */
    @Test
    fun switchToMushafBeforeTheListReportsGoesToTheOpenedAyahsPage() = runTest {
        val src = openedSource()
        val vm = reader(src, settingsRepo("opened-mushaf"), bookmarks("opened-mushaf"), surah = 2, initialAyah = 142)
        vm.start(backgroundScope)
        vm.awaitReady()

        assertEquals(src.ayahs(2).first { it.number == 142 }.page, vm.switchToMushaf())
    }

    /** ...and so does a toggle pressed before the surah has loaded at all. */
    @Test
    fun switchToMushafWhileLoadingGoesToTheOpenedAyahsPage() = runTest {
        val src = openedSource()
        val vm = reader(src, settingsRepo("opened-loading"), bookmarks("opened-loading"), surah = 2, initialAyah = 142)
        // Not started, so nothing has loaded: the moment after the reader is pushed.
        assertEquals(ReaderUiState.Loading, vm.state.value)

        assertEquals(src.ayahs(2).first { it.number == 142 }.page, vm.switchToMushaf())
    }

    /**
     * An opening ayah the surah does not have reads as ayah 1, loaded or not: the caption is ayah
     * 1's, and the toggle goes to ayah 1's page instead of failing on an ayah with no page.
     */
    @Test
    fun anOpeningAyahTheSurahLacksFallsBackToAyahOne() = runTest {
        val src = openedSource()
        val first = src.ayahs(9).first()

        val loading = reader(src, settingsRepo("opened-missing-loading"), bookmarks("opened-missing-loading"), surah = 9, initialAyah = 130)
        assertEquals(first.page, loading.switchToMushaf())

        val vm = reader(src, settingsRepo("opened-missing"), bookmarks("opened-missing"), surah = 9, initialAyah = 130)
        vm.start(backgroundScope)
        val ready = vm.awaitReady()
        assertEquals(1, ready.currentAyah)
        assertEquals(first.juz to first.page, ready.caption)
        assertEquals(first.page, vm.switchToMushaf())
    }

    @Test
    fun orderForSheetPutsTafsirFirstThenSortsTheRestByLanguage() {
        // The pure function directly, per an already-filtered list (no transliteration) — the
        // shape [ReaderViewModel] itself feeds it, and the easiest place to pin the grouping rule.
        val ordered = orderForSheet(listOf(french, sahih, tafsir))
        assertEquals(listOf(tafsir, sahih, french), ordered)
    }

    @Test
    fun previewAyahIsAlFatihaAyahTwoWithTheRoundel() = runTest {
        val src = source()
        val vm = reader(src, settingsRepo("preview-ayah"), bookmarks("preview-ayah"), surah = 2)
        vm.start(backgroundScope)
        val expected = QuranText.withMarker(src.ayahs(1)[1].text, 2)
        assertEquals(expected, vm.awaitReady().previewAyah)
    }

    @Test
    fun previewAyahIsTheSameRegardlessOfWhichSurahIsOpen() = runTest {
        val src = source()
        val vm = reader(src, settingsRepo("preview-ayah-surah1"), bookmarks("preview-ayah-surah1"), surah = 1)
        vm.start(backgroundScope)
        val expected = QuranText.withMarker(src.ayahs(1)[1].text, 2)
        assertEquals(expected, vm.awaitReady().previewAyah)
    }

    @Test
    fun translationsListExcludesTransliterationAndPutsTafsirFirstThenByLanguage() = runTest {
        val src = source(translationsList = listOf(french, transliterationInfo, sahih, tafsir))
        val vm = reader(src, settingsRepo("translations-order"), bookmarks("translations-order"), surah = 2)
        vm.start(backgroundScope)
        val ids = vm.awaitReady().translations.map { it.id }
        assertEquals(listOf("ar.muyassar", "en.sahih", "fr.hamidullah"), ids)
    }

    @Test
    fun writingTheReadingPositionDirectlyDoesNotReloadTheTranslation() = runTest {
        // Regression for the distinctUntilChanged fix in ReaderViewModel.start: readingSettings
        // and readingPosition are both read from the same underlying DataStore file, so a plain
        // position write still makes that file's own Flow re-emit. Without distinctUntilChanged
        // dropping the resulting (unchanged) ReadingSettings object, applySettings re-ran and
        // re-fetched the translation on every scroll-stop, not just on an actual settings change.
        val repo = settingsRepo("translation-loads-position")
        val src = source()
        val vm = reader(src, repo, bookmarks("translation-loads-position"), surah = 2)
        vm.start(backgroundScope)
        vm.awaitReady()

        val loadsBefore = src.translationLoads.size
        repo.setReadingPosition(ReadingPosition(2, 5, 2))
        // No event to await here — asserting an absence of a reload, so a short real-time wait
        // covers the flow's own chance to (wrongly) re-emit before the assertion runs.
        advanceTimeBy(50)
        assertEquals(loadsBefore, src.translationLoads.size)
    }

    @Test
    fun updateSettingsPersistsThroughTheRepositoryAndReEmits() = runTest {
        val repo = settingsRepo("update-settings")
        val vm = reader(source(), repo, bookmarks("update-settings"), surah = 2)
        vm.start(backgroundScope)
        val ready = vm.awaitReady()

        vm.updateSettings(ready.settings.copy(arabicSizeSp = 34))
        val updated = vm.state.first { (it as? ReaderUiState.Ready)?.settings?.arabicSizeSp == 34 } as ReaderUiState.Ready
        assertEquals(34, updated.settings.arabicSizeSp)
        assertEquals(34, repo.readingSettings("en").first().arabicSizeSp)
    }

    @Test
    fun bookmarkedAyahsOfThisSurahArriveInStateAndToggleFlips() = runTest {
        val store = bookmarks("reader-bm")
        store.toggle(2, 3)
        // Another surah's bookmark, which this reader must not show (spec 2b §2.2).
        store.toggle(1, 1)
        val vm = reader(source(), settingsRepo("reader-bm"), store, surah = 2)
        vm.start(backgroundScope)
        assertEquals(setOf(3), vm.awaitBookmarked { it.isNotEmpty() })

        vm.toggleBookmark(3)
        assertEquals(emptySet(), vm.awaitBookmarked { it.isEmpty() })

        vm.toggleBookmark(5)
        assertEquals(setOf(5), vm.awaitBookmarked { it.isNotEmpty() })
    }

    @Test
    fun shareTextCarriesTheTranslationOnlyWhenOneIsShown() = runTest {
        val repo = settingsRepo("share-with")
        // The store is fresh per run and en.sahih is the default anyway, so this write changes
        // nothing — it states the starting point the assertions below read against, since the
        // test's own last act is to turn the translation off.
        repo.setReadingSettings(ReadingSettings(translationId = "en.sahih"))
        val vm = reader(source(), repo, bookmarks("share-with"), surah = 2)
        vm.start(backgroundScope)
        vm.awaitReady()

        val with = vm.shareTextFor(1, "Al-Baqarah") { it.toString() }!!
        assertTrue(with.contains("(Saheeh International)"))
        assertTrue(with.endsWith("Al-Baqarah 2:1"))

        repo.setReadingSettings(ReadingSettings(translationId = ReadingSettings.NO_TRANSLATION))
        // The write is real disk I/O feeding a real Flow, so the re-emission is awaited rather
        // than assumed — the same rule the rest of this file follows.
        vm.state.first { (it as? ReaderUiState.Ready)?.settings?.translationId == ReadingSettings.NO_TRANSLATION }
        val without = vm.shareTextFor(1, "Al-Baqarah") { it.toString() }!!
        assertFalse(without.contains("Saheeh"))
    }
}

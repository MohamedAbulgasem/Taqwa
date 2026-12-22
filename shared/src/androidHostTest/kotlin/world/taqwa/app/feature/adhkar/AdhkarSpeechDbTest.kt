package world.taqwa.app.feature.adhkar

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import okio.Path.Companion.toPath
import world.taqwa.app.adhkar.AdhkarCatalogue
import world.taqwa.app.adhkar.AdhkarItem
import world.taqwa.app.adhkar.AdhkarKind
import world.taqwa.app.adhkar.AdhkarSet
import world.taqwa.app.domain.GeoLocation
import world.taqwa.app.feature.quran.firstAyahSharing
import world.taqwa.app.feature.quran.spokenAyah
import world.taqwa.app.i18n.EnglishPlatformFormat
import world.taqwa.app.prayer.PrayerTimesEngine
import world.taqwa.app.qibla.Haptics
import world.taqwa.app.quran.QuranRepository
import world.taqwa.app.quran.QuranRepositoryDbTest
import world.taqwa.app.quran.QuranText
import world.taqwa.app.quran.ReadingSettings
import world.taqwa.app.quran.TextKind
import world.taqwa.app.quran.TranslationInfo
import world.taqwa.app.settings.DataStoreAdhkarStore
import world.taqwa.app.settings.SettingsRepository
import java.io.File
import kotlin.random.Random
import kotlin.random.nextULong
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * Every page of both adhkar sets as the app builds it — the bundled catalogue, the bundled `quran.db`,
 * the screen's own view model — in each of the ten texts a reader can read the Quran in: what a Quran
 * page gives a screen reader holds none of the Quran's words. It is the passage's name, and its
 * translation as the reader's cards speak it. (`AdhkarQuranSpeechTest` holds the page to saying
 * nothing else.) JVM-only for the same reason as [QuranRepositoryDbTest].
 */
class AdhkarSpeechDbTest {

    private val repo = QuranRepository(
        driverFactory = { JdbcSqliteDriver("jdbc:sqlite:" + QuranRepositoryDbTest.dbFile().absolutePath) },
        io = Dispatchers.Unconfined,
    )

    private fun items(): List<AdhkarItem> {
        val moduleRelative = File("src/commonMain/composeResources/files/adhkar/items.json")
        val file = listOf(moduleRelative, File("shared").resolve(moduleRelative)).firstOrNull { it.exists() }
            ?: error("adhkar/items.json not found at ${moduleRelative.absolutePath}")
        return AdhkarCatalogue.parse(file.readText())
    }

    private object NoHaptics : Haptics {
        override fun tick() = Unit
        override fun count() = Unit
        override fun partComplete() = Unit
        override fun setComplete() = Unit
    }

    private suspend fun TestScope.pages(set: AdhkarSet, translationId: String, language: String): List<AdhkarPageUi> {
        val store = PreferenceDataStoreFactory.createWithPath(scope = backgroundScope) {
            "/tmp/taqwa-adhkar-speech-db-${Random.nextULong()}.preferences_pb".toPath()
        }
        val settings = SettingsRepository(store)
        settings.setLocation(GeoLocation(32.8872, 13.1913, "Africa/Tripoli", "Tripoli", "LY"))
        settings.setReadingSettings(ReadingSettings(translationId = translationId))
        val viewModel = AdhkarViewModel(
            catalogue = ::items,
            textFor = { null },
            quran = repo,
            store = DataStoreAdhkarStore(store),
            settings = settings,
            engine = PrayerTimesEngine(),
            haptics = NoHaptics,
            now = { Instant.parse("2026-12-22T08:00:00Z") },
            format = EnglishPlatformFormat,
            language = language,
            scope = backgroundScope,
            onSetCompleted = { _, _ -> },
        )
        viewModel.open(set)
        runCurrent()
        return viewModel.state.first { it.loaded && it.set == set }.pages
    }

    private suspend fun texts(): List<TranslationInfo> = repo.translations().filter { it.kind != TextKind.TRANSLITERATION }

    /** The words of [text], folded as the Arabic search folds them, so that no vowel mark hides one. */
    private fun words(text: String): List<String> =
        QuranText.normaliseForSearch(text).split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }

    /** The runs of three words of the passage that [said] holds. */
    private fun quoted(passage: List<String>, said: String): List<String> {
        val runs = passage.flatMap { ayah -> words(ayah).windowed(3) }.toSet()
        return words(said).windowed(3).filter { it in runs }.map { it.joinToString(" ") }
    }

    @Test
    fun `no quran page of either set speaks the quran's words`() = runTest {
        var pagesRead = 0
        for (set in AdhkarSet.entries) for (translation in texts()) {
            val pages = pages(set, translation.id, language = "en")
            assertEquals(
                pages.filter { it.item.kind == AdhkarKind.QURAN }.map { it.item.id },
                pages.filter { it.quran != null }.map { it.item.id },
                "$set: a page draws a Quran passage exactly when its item is marked as one",
            )
            for (page in pages) {
                val quran = page.quran ?: continue
                val name = "$set ${page.item.id} ${translation.id}"
                // The page hands the du'a's line, which is read out, nothing of a Quran passage.
                assertNull(page.arabic, name)
                assertNull(page.transliteration, name)
                val passage = quran.lines.map { it.first }
                val said = listOfNotNull(assertNotNull(quran.surahName, name), quran.spokenTranslation?.text)
                assertTrue(passage.isNotEmpty() && said.size == 2, name)
                for (text in said) {
                    assertTrue(passage.none { it in text }, "$name speaks an ayah as the Quran writes it: $text")
                    // A translation shares no three words with the passage. The tafsir explains the ayah in
                    // words of its own, some of them the ayah's; what it marks as the Quran's is left out.
                    if (translation.kind == TextKind.TRANSLATION) assertEquals(emptyList(), quoted(passage, text), name)
                    assertTrue(text.none { it in "{}" || it.code == 0xFD3E || it.code == 0xFD3F }, "$name speaks a quotation: $text")
                }
                pagesRead++
            }
        }
        // Four pages, two sets, ten texts. The measure finds the Quran's words where they are.
        assertEquals(80, pagesRead)
        val kursi = assertNotNull(repo.ayahText(2, 255))
        assertTrue(quoted(listOf(kursi), kursi).size > 40)
    }

    @Test
    fun `a quran page speaks its passage as the reader's cards speak its ayahs`() = runTest {
        for (translation in texts()) {
            for (page in pages(AdhkarSet.MORNING, translation.id, language = "en")) {
                val quran = page.quran ?: continue
                val rows = repo.translationTexts(translation.id, quran.surah)
                val cards = quran.lines.map { (_, ayah) ->
                    spokenAyah("", rows[ayah!!], translation.language, translation.kind, quran.surah, firstAyahSharing(rows, ayah)).text.removePrefix(". ")
                }
                // Diyanet gives one text to the whole of Al-Falaq and of An-Nas: said once, not once an ayah.
                val said = cards.filterIndexed { i, card -> card.isNotEmpty() && (i == 0 || card != cards[i - 1]) }.joinToString(" ")
                assertEquals(said, quran.spokenTranslation?.text.orEmpty(), "${page.item.id} ${translation.id}")
            }
        }
    }

    @Test
    fun `a quran page is named as the interface names its surah`() = runTest {
        for (language in listOf("en", "ar", "ur")) {
            val names = pages(AdhkarSet.EVENING, "en.sahih", language).mapNotNull { it.quran?.surahName }
            val surahs = listOf(2, 112, 113, 114).map { repo.surah(it) }
            assertEquals(surahs.map { if (language == "en") it.nameLatin else it.nameArabic }, names, language)
        }
    }
}

package world.taqwa.app.settings

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import okio.Path.Companion.toPath
import world.taqwa.app.domain.GeoLocation
import world.taqwa.app.quran.QuranTransliteration
import kotlin.random.Random
import kotlin.random.nextULong
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The Malaysia rule's stored side. The du'a line's switch (`adhkar_transliteration`) was the
 * Quran's (`quran_transliteration`) until the rule split them: until either is written after the
 * update both read the shared value, the first write of the Quran's freezes the du'a's where it
 * was, and a write of the du'a's moves its own alone, so every user keeps both choices. Then the
 * offer, which follows the stored location, and a transliteration id stored as the translation,
 * which is never read as one.
 *
 * The reader's settings and the adhkar's switches share one DataStore in the app (AppContainer), so
 * each test puts both over one store, a fresh file of its own (SettingsRepositoryTest's reasons).
 */
class TransliterationSettingsTest {

    private fun store() = PreferenceDataStoreFactory.createWithPath {
        "/tmp/taqwa-test-transliteration-${Random.nextULong()}.preferences_pb".toPath()
    }

    private val kualaLumpur = GeoLocation(3.139, 101.687, "Asia/Kuala_Lumpur", "Kuala Lumpur", "MY")
    private val london = GeoLocation(51.507, -0.128, "Europe/London", "London", "GB")

    @Test fun `both lines start where the shared switch was left`() = runTest {
        for (left in listOf(true, false)) {
            val ds = store()
            // What the update finds: the one switch both lines followed, written by an older build.
            ds.edit { it[SettingsKeys.QURAN_TRANSLITERATION] = left }
            assertEquals(left, DataStoreAdhkarStore(ds).transliteration.first(), "the du'a line after $left")
            assertEquals(left, SettingsRepository(ds).readingSettings("en").first().transliteration, "the Quran line after $left")
        }
    }

    @Test fun `a fresh install has both lines off`() = runTest {
        val ds = store()
        assertFalse(DataStoreAdhkarStore(ds).transliteration.first())
        assertFalse(SettingsRepository(ds).readingSettings("en").first().transliteration)
    }

    @Test fun `turning the Quran line off keeps the du'a line on`() = runTest {
        val ds = store()
        ds.edit { it[SettingsKeys.QURAN_TRANSLITERATION] = true }
        val settings = SettingsRepository(ds)
        val adhkar = DataStoreAdhkarStore(ds)
        settings.setReadingSettings(settings.readingSettings("en").first().copy(transliteration = false))
        assertFalse(settings.readingSettings("en").first().transliteration)
        assertTrue(adhkar.transliteration.first())
        // Frozen in its own key, so a later write of the Quran's can no longer move it.
        assertEquals(true, ds.data.first()[SettingsKeys.ADHKAR_TRANSLITERATION])
    }

    @Test fun `turning the du'a line on leaves the Quran line off`() = runTest {
        val ds = store()
        ds.edit { it[SettingsKeys.QURAN_TRANSLITERATION] = false }
        val settings = SettingsRepository(ds)
        val adhkar = DataStoreAdhkarStore(ds)
        adhkar.setTransliteration(true)
        assertTrue(adhkar.transliteration.first())
        assertFalse(settings.readingSettings("en").first().transliteration)
        assertEquals(false, ds.data.first()[SettingsKeys.QURAN_TRANSLITERATION])
    }

    @Test fun `turning the du'a line off leaves the Quran line on`() = runTest {
        val ds = store()
        ds.edit { it[SettingsKeys.QURAN_TRANSLITERATION] = true }
        val settings = SettingsRepository(ds)
        val adhkar = DataStoreAdhkarStore(ds)
        adhkar.setTransliteration(false)
        assertFalse(adhkar.transliteration.first())
        assertTrue(settings.readingSettings("en").first().transliteration)
    }

    @Test fun `a size change from either sheet moves neither line`() = runTest {
        val ds = store()
        ds.edit { it[SettingsKeys.QURAN_TRANSLITERATION] = true }
        val settings = SettingsRepository(ds)
        val adhkar = DataStoreAdhkarStore(ds)
        adhkar.setTransliteration(false)
        // Both sheets write the size through the reader's settings, whole.
        settings.setReadingSettings(settings.readingSettings("en").first().copy(arabicSizeSp = 32))
        val reading = settings.readingSettings("en").first()
        assertEquals(32, reading.arabicSizeSp)
        assertTrue(reading.transliteration)
        assertFalse(adhkar.transliteration.first())
    }

    @Test fun `a size change before either switch is touched keeps both where they were`() = runTest {
        val ds = store()
        ds.edit { it[SettingsKeys.QURAN_TRANSLITERATION] = true }
        val settings = SettingsRepository(ds)
        val adhkar = DataStoreAdhkarStore(ds)
        settings.setReadingSettings(settings.readingSettings("en").first().copy(arabicSizeSp = 32))
        assertTrue(settings.readingSettings("en").first().transliteration)
        assertTrue(adhkar.transliteration.first())
        // Then the Quran's off: the du'a's was frozen by the size write and stays on.
        settings.setReadingSettings(settings.readingSettings("en").first().copy(transliteration = false))
        assertTrue(adhkar.transliteration.first())
    }

    @Test fun `the split is written once and never again`() = runTest {
        val ds = store()
        ds.edit { it[SettingsKeys.QURAN_TRANSLITERATION] = true }
        val settings = SettingsRepository(ds)
        val adhkar = DataStoreAdhkarStore(ds)
        suspend fun quran(on: Boolean) = settings.setReadingSettings(settings.readingSettings("en").first().copy(transliteration = on))

        assertNull(ds.data.first()[SettingsKeys.ADHKAR_TRANSLITERATION])
        quran(false)
        assertEquals(true, ds.data.first()[SettingsKeys.ADHKAR_TRANSLITERATION])
        quran(true)
        quran(false)
        assertTrue(adhkar.transliteration.first())
        adhkar.setTransliteration(false)
        quran(true)
        assertFalse(adhkar.transliteration.first())
        assertTrue(settings.readingSettings("en").first().transliteration)
    }

    @Test fun `the offer follows the stored location`() = runTest {
        val settings = SettingsRepository(store())
        val offered = settings.quranTransliterationOffered("en") { "Europe/London" }
        assertTrue(offered.first())
        settings.setLocation(kualaLumpur)
        assertFalse(offered.first())
        settings.setLocation(london)
        assertTrue(offered.first())
    }

    @Test fun `with no stored location the phone's zone decides the offer`() = runTest {
        val settings = SettingsRepository(store())
        assertFalse(settings.quranTransliterationOffered("en") { "Asia/Kuching" }.first())
        assertTrue(settings.quranTransliterationOffered("en") { "Asia/Jakarta" }.first())
        // Once a place is stored, the place decides.
        settings.setLocation(london)
        assertTrue(settings.quranTransliterationOffered("en") { "Asia/Kuching" }.first())
    }

    @Test fun `the Malay interface is offered it nowhere`() = runTest {
        val settings = SettingsRepository(store())
        settings.setLocation(london)
        assertFalse(settings.quranTransliterationOffered("ms") { "Europe/London" }.first())
    }

    @Test fun `a transliteration id stored as the translation reads as the language's own translation`() = runTest {
        val ds = store()
        // No picker offers it, but a debug harness's translation command or an edited file could
        // store it, and the reader, search, the adhkar's Quran pages and the widget would show it
        // as a translation.
        ds.edit { it[SettingsKeys.QURAN_TRANSLATION] = QuranTransliteration.ID }
        val settings = SettingsRepository(ds)
        assertEquals("en.sahih", settings.readingSettings("en").first().translationId)
        assertEquals("ar.muyassar", settings.readingSettings("ar-EG").first().translationId)
        assertEquals("fr.hamidullah", settings.readingSettings("fr-FR").first().translationId)
        // Any other id still reads as stored, an unbundled one included (the reader falls back itself).
        ds.edit { it[SettingsKeys.QURAN_TRANSLATION] = "ur.junagarhi" }
        assertEquals("ur.junagarhi", settings.readingSettings("en").first().translationId)
    }
}

package world.taqwa.app.feature.quran

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import org.jetbrains.compose.resources.getString
import world.taqwa.app.design.LightColors
import world.taqwa.app.design.LocalTaqwaColors
import world.taqwa.app.i18n.EnglishPlatformFormat
import world.taqwa.app.i18n.LocalPlatformFormat
import world.taqwa.app.quran.Ayah
import world.taqwa.app.quran.ReadingSettings
import world.taqwa.app.quran.Revelation
import world.taqwa.app.quran.Surah
import world.taqwa.app.quran.TextKind
import world.taqwa.app.resources.Res
import world.taqwa.app.resources.quran_ayah_n
import kotlin.test.Test

/**
 * The reader tells each card what kind of text sits under its ayah, so a tafsir card never speaks
 * the ayah its tafsir quotes, and which ayah that text belongs to, so a card of a run that shares
 * one text never speaks the letters of the run's first ayah. Held at the screen as well as at the
 * card: each is one argument at the reader's AyahCard call, and a call without them still
 * compiles, the card taking its text for a translation of its own ayah.
 */
@OptIn(ExperimentalTestApi::class)
class ReaderCardSpeechTest {

    /** Tafsir al-Muyassar at 1:2, up to its first comma: the ayah, quoted fully voweled in
     * parentheses, then the tafsir's own words. From quran.db. */
    private val muyassarOneTwo = "(الحَمْدُ للهِ رَبِّ العَالَمِينَ) الثناء على الله بصفاته التي كلُّها أوصاف كمال"

    private val surah = Surah(1, "الفاتحة", "Al-Faatiha", "The Opening", Revelation.MAKKI, ayahCount = 7, startPage = 1, startJuz = 1)
    private val ayahs = (1..7).map { Ayah(1, it, "text of ayah $it", page = 1, juz = 1, hizbQuarter = 1, sajdah = 0) }

    /** Diyanet's Turkish at Hud 11:1, up to its second full stop. Diyanet gives the one text to
     * 11:1, 11:2 and 11:3, and quran.db stores it under each. From quran.db. */
    private val turkishElifLamRa = "Elif, Lam, Ra. Bu Kitap, hakim ve haberdar olan Allah tarafından, Allah'tan başkasına kulluk etmeyesiniz diye ayetleri kesin kılınmış, sonra da uzun uzadıya açıklanmış bir Kitap'dır."

    /** Diyanet's Turkish at Hud 11:4, the ayah after that run. From quran.db. */
    private val turkishHudFour = "Dönüşünüz ancak Allah'adır. O her şeye Kadir'dir."

    private val hud = Surah(11, "هود", "Hud", "Hud", Revelation.MAKKI, ayahCount = 123, startPage = 221, startJuz = 11)
    private val hudAyahs = (1..4).map { Ayah(11, it, "text of ayah $it", page = 221, juz = 11, hizbQuarter = 1, sajdah = 0) }

    private fun tafsirShown() = ReaderUiState.Ready(
        surah = surah,
        basmala = null,
        ayahs = ayahs,
        translation = mapOf(2 to muyassarOneTwo),
        transliteration = null,
        settings = ReadingSettings(translationId = "ar.muyassar"),
        nextSurah = null,
        currentAyah = 1,
        caption = 1 to 1,
        translationLanguage = "ar",
        translationKind = TextKind.TAFSIR,
        previewAyah = "preview",
        translations = emptyList(),
        bookmarked = emptySet(),
        translationName = "Tafsir al-Muyassar",
        transliterationOffered = true,
    )

    @Test
    fun aTafsirCardInTheReaderNeverSpeaksTheAyahItQuotes() = runComposeUiTest {
        setContent {
            CompositionLocalProvider(
                LocalTaqwaColors provides LightColors,
                LocalPlatformFormat provides EnglishPlatformFormat,
            ) {
                ReaderScreen(
                    state = tafsirShown(),
                    initialAyah = 1,
                    onBack = {},
                    onToggleMode = {},
                    onChangeSettings = {},
                    onFirstVisibleAyah = {},
                    onOpenNextSurah = {},
                    onToggleBookmark = {},
                    shareTextFor = { null },
                )
            }
        }
        waitForIdle()
        val label = getString(Res.string.quran_ayah_n, "2")
        val quotation = muyassarOneTwo.substringAfter('(').substringBefore(')')
        onNodeWithText("$label. ${muyassarOneTwo.substringAfter(") ")}").assertExists()
        onAllNodesWithText(quotation, substring = true).assertCountEquals(0)
    }

    private fun diyanetShown() = ReaderUiState.Ready(
        surah = hud,
        basmala = "basmala",
        ayahs = hudAyahs,
        translation = mapOf(1 to turkishElifLamRa, 2 to turkishElifLamRa, 3 to turkishElifLamRa, 4 to turkishHudFour),
        transliteration = null,
        settings = ReadingSettings(translationId = "tr.diyanet"),
        nextSurah = null,
        currentAyah = 1,
        caption = 11 to 221,
        translationLanguage = "tr",
        translationKind = TextKind.TRANSLATION,
        previewAyah = "preview",
        translations = emptyList(),
        bookmarked = emptySet(),
        translationName = "Diyanet İşleri",
        transliterationOffered = true,
    )

    @Test
    fun noCardOfARunInTheReaderSpeaksTheLettersOfItsFirstAyah() = runComposeUiTest {
        setContent {
            CompositionLocalProvider(
                LocalTaqwaColors provides LightColors,
                LocalPlatformFormat provides EnglishPlatformFormat,
            ) {
                ReaderScreen(
                    state = diyanetShown(),
                    initialAyah = 1,
                    onBack = {},
                    onToggleMode = {},
                    onChangeSettings = {},
                    onFirstVisibleAyah = {},
                    onOpenNextSurah = {},
                    onToggleBookmark = {},
                    shareTextFor = { null },
                )
            }
        }
        waitForIdle()
        // 11:1 opens with the letters itself; 11:2 and 11:3 show its text again.
        (1..3).forEach { ayah ->
            val label = getString(Res.string.quran_ayah_n, "$ayah")
            onNodeWithText("$label. ${turkishElifLamRa.substringAfter(". ")}").assertExists()
        }
        onAllNodesWithText(turkishElifLamRa.substringBefore("."), substring = true).assertCountEquals(0)
    }
}

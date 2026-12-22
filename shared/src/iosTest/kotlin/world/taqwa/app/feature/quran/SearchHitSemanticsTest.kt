package world.taqwa.app.feature.quran

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsConfiguration
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.getString
import world.taqwa.app.design.TaqwaThemeBody
import world.taqwa.app.feature.prayer.inLanguage
import world.taqwa.app.i18n.LocalPlatformFormat
import world.taqwa.app.i18n.createPlatformFormat
import world.taqwa.app.quran.ReadingMode
import world.taqwa.app.quran.Revelation
import world.taqwa.app.quran.SearchHit
import world.taqwa.app.quran.Surah
import world.taqwa.app.quran.TextKind
import world.taqwa.app.resources.Res
import world.taqwa.app.resources.quran_ayah_n
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * What a screen reader is given for a search result: the surah and the ayah in words, then the
 * translation as the reader's card for that ayah speaks it. A phone voice never reads the Quran, so
 * the row gives it neither the Arabic it draws nor the Quran's words its translation holds: the
 * letters a surah opens with, and the ayahs a tafsir quotes. The row still draws them all.
 *
 * Under an English, an Arabic, a Turkish and an Urdu interface, each with a text it can show there.
 * The rows are quran.db's own.
 */
@OptIn(ExperimentalTestApi::class)
class SearchHitSemanticsTest {

    private val format = createPlatformFormat()

    private val baqarah = Surah(2, "البقرة", "Al-Baqarah", "The Cow", Revelation.MADANI, 286, 2, 1)
    private val yunus = Surah(10, "يونس", "Yunus", "Jonas", Revelation.MAKKI, 109, 208, 11)
    private val hud = Surah(11, "هود", "Hud", "Hud", Revelation.MAKKI, 123, 221, 11)
    private val zukhruf = Surah(43, "الزخرف", "Az-Zukhruf", "Ornaments of gold", Revelation.MAKKI, 89, 489, 25)

    /** Saheeh International at 10:1: the letters, then the translation's words. */
    private val saheehYunus = "Alif, Lam, Ra. These are the verses of the wise Book"

    /** A clause of Tafsir al-Muyassar's 43:57, which quotes 21:98 between braces. */
    private val muyassarQuotingAnbiya = "وذلك عندما نزل قوله تعالى {إِنَّكُمْ وَمَا تَعْبُدُونَ مِنْ دُونِ اللَّهِ حَصَبُ جَهَنَّمَ أَنْتُمْ لَهَا وَارِدُونَ (21:98)}"

    /** Diyanet at 11:1, up to its second full stop, which quran.db stores under 11:2 and 11:3 too. */
    private val diyanetHud = "Elif, Lam, Ra. Bu Kitap, hakim ve haberdar olan Allah tarafından, Allah'tan başkasına kulluk etmeyesiniz diye ayetleri kesin kılınmış, sonra da uzun uzadıya açıklanmış bir Kitap'dır."

    /** Junagarhi at 2:1: the letters alone. */
    private val junagarhiBaqarah = "الم"

    /** The hit on screen. */
    private var shown by mutableStateOf<SearchHit?>(null)

    private fun ComposeUiTest.results(hit: SearchHit, surah: Surah, query: String, language: String, kind: TextKind = TextKind.TRANSLATION) {
        shown = hit
        setContent {
            // Not TaqwaTheme: its system-bar effect crashes the simulator test process.
            TaqwaThemeBody(dark = false) {
                CompositionLocalProvider(LocalPlatformFormat provides format) {
                    Box(Modifier.size(400.dp, 760.dp)) {
                        QuranRootScreen(
                            state = QuranRootUiState.Ready(
                                surahs = listOf(surah), juzs = emptyList(), continueCard = null, filter = query,
                                tab = RootTab.SURAH, mode = ReadingMode.TRANSLATION,
                                search = SearchState.Results(listOfNotNull(shown), capped = false, query = query),
                                translationId = "the reader's", translationLanguage = language, translationKind = kind,
                            ),
                            query = TextFieldValue(query, TextRange(query.length)),
                            onQueryChange = {}, onTabChange = {}, pageFor = { _, _ -> 1 },
                            onOpenReader = { _, _ -> }, onOpenMushaf = {}, onRemoveBookmark = { _, _ -> },
                        )
                    }
                }
            }
        }
        waitForIdle()
    }

    /** The row's one stop, found by the reference it says. */
    private fun ComposeUiTest.row(reference: String): SemanticsConfiguration =
        onNode(hasClickAction() and hasContentDescription(reference)).fetchSemanticsNode().config

    /** The screen as it is drawn with [hit]'s row on it. */
    private fun ComposeUiTest.picture(hit: SearchHit): IntArray {
        shown = hit
        waitForIdle()
        return onRoot().captureToImage().toPixelMap().buffer
    }

    /**
     * The row says [reference], then [translation] in [language]'s voice, and no more; the Arabic
     * [hit] draws is in no node a screen reader reaches; and the row still draws the whole text.
     */
    private fun ComposeUiTest.assertRowSays(hit: SearchHit, reference: String, translation: String?, language: String, tag: String) {
        val row = row(reference)
        assertEquals(listOf(reference), row.getOrNull(SemanticsProperties.ContentDescription), tag)
        val said = row.getOrNull(SemanticsProperties.Text)
        assertEquals(translation?.let(::listOf), said?.map { it.text }, tag)
        said?.single()?.let { assertEquals(LocaleList(language), it.spanStyles.single().item.localeList, tag) }
        for (word in hit.arabic.split(' ').filter { it.length > 2 }) {
            onAllNodesWithText(word, substring = true).assertCountEquals(0)
        }
        // Drawn with no more than it says, if only an empty line, the row would be this other picture.
        val whole = picture(hit)
        assertFalse(whole.contentEquals(picture(hit.copy(translation = translation.orEmpty()))), "$tag: the row draws only what it says")
        assertTrue(whole.contentEquals(picture(hit)), "$tag: the picture changes by itself")
    }

    @Test
    fun underEnglishAHitNeverSaysTheLettersItsTranslationOpensWith() = inLanguage("en") {
        runComposeUiTest {
            val hit = SearchHit(10, 1, "الٓر ۚ تِلْكَ ءَايَـٰتُ ٱلْكِتَـٰبِ ٱلْحَكِيمِ", saheehYunus)
            results(hit, yunus, query = "wise", language = "en")
            assertRowSays(hit, "Yunus, ${getString(Res.string.quran_ayah_n, format.localizedDigits(1))}", saheehYunus.substringAfter("Ra. "), "en", "en")
        }
    }

    @Test
    fun underArabicAHitNeverSaysTheAyahItsTafsirQuotes() = inLanguage("ar") {
        runComposeUiTest {
            val hit = SearchHit(43, 57, "۞ وَلَمَّا ضُرِبَ ٱبْنُ مَرْيَمَ مَثَلًا إِذَا قَوْمُكَ مِنْهُ يَصِدُّونَ", muyassarQuotingAnbiya)
            results(hit, zukhruf, query = "21:98", language = "ar", kind = TextKind.TAFSIR)
            val reference = "${zukhruf.nameArabic}\u060C ${getString(Res.string.quran_ayah_n, format.localizedDigits(57))}"
            assertRowSays(hit, reference, muyassarQuotingAnbiya.substringBefore(" {"), "ar", "ar")
        }
    }

    @Test
    fun underTurkishAHitInsideARunNeverSaysTheLettersOfItsFirstAyah() = inLanguage("tr") {
        runComposeUiTest {
            val hit = SearchHit(11, 2, "أَلَّا تَعْبُدُوٓا۟ إِلَّا ٱللَّهَ ۚ إِنَّنِى لَكُم مِّنْهُ نَذِيرٌ وَبَشِيرٌ", diyanetHud, translationAyah = 1)
            results(hit, hud, query = "Kitap", language = "tr")
            assertRowSays(hit, "Hud, ${getString(Res.string.quran_ayah_n, format.localizedDigits(2))}", diyanetHud.substringAfter("Ra. "), "tr", "tr")
        }
    }

    /** Where the translation is the letters and nothing else, the row says which ayah it is and stops. */
    @Test
    fun underUrduAHitThatIsOnlyTheLettersSaysItsReferenceAlone() = inLanguage("ur") {
        runComposeUiTest {
            val hit = SearchHit(2, 1, "الٓمٓ", junagarhiBaqarah)
            results(hit, baqarah, query = "2:1", language = "ur")
            val reference = "${baqarah.nameArabic}\u060C ${getString(Res.string.quran_ayah_n, format.localizedDigits(1))}"
            assertRowSays(hit, reference, null, "ur", "ur")
            assertNull(row(reference).getOrNull(SemanticsProperties.Text))
        }
    }
}

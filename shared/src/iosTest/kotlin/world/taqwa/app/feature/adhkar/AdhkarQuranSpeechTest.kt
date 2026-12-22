package world.taqwa.app.feature.adhkar

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsConfiguration
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.getString
import world.taqwa.app.adhkar.AdhkarCatalogue
import world.taqwa.app.adhkar.AdhkarItem
import world.taqwa.app.adhkar.AdhkarKind
import world.taqwa.app.adhkar.AdhkarSet
import world.taqwa.app.adhkar.EN_JSON
import world.taqwa.app.adhkar.ITEMS_JSON
import world.taqwa.app.adhkar.QuranPrefix
import world.taqwa.app.adhkar.pagesFor
import world.taqwa.app.design.TaqwaThemeBody
import world.taqwa.app.feature.prayer.inLanguage
import world.taqwa.app.feature.quran.spokenPassage
import world.taqwa.app.i18n.LocalPlatformFormat
import world.taqwa.app.i18n.createPlatformFormat
import world.taqwa.app.quran.Revelation
import world.taqwa.app.quran.Surah
import world.taqwa.app.quran.TextKind
import world.taqwa.app.quran.displayName
import world.taqwa.app.resources.Res
import world.taqwa.app.resources.adhkar_a11y_count
import world.taqwa.app.resources.quran_ayah_n
import world.taqwa.app.resources.source_quran
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * What a screen reader is given for each page of the adhkar. A page of the Quran says how many times
 * it is said, which passage it is by name, its translation as the reader's cards speak it, and the
 * hadiths that give it: never a word of the passage, which a reciter reads and a phone voice does not.
 * A du'a's page is read as it was. The whole catalogue, each set, under an English, an Arabic, a
 * Turkish and an Urdu interface.
 *
 * The translation on every Quran page here is one that holds the Quran's words, so that a page that
 * read it as it is drawn would be found out; the bundled passages' own have none ([AdhkarSpeechDbTest]
 * in the host tests reads those). The rows are quran.db's own.
 */
@OptIn(ExperimentalTestApi::class)
class AdhkarQuranSpeechTest {

    private val format = createPlatformFormat()
    private val items = AdhkarCatalogue.parse(ITEMS_JSON)
    private val english = AdhkarCatalogue.parseText(EN_JSON)

    private val surahs = listOf(
        Surah(2, "البقرة", "Al-Baqarah", "The Cow", Revelation.MADANI, 286, 2, 1),
        Surah(112, "الإخلاص", "Al-Ikhlas", "Sincerity", Revelation.MAKKI, 4, 604, 30),
        Surah(113, "الفلق", "Al-Falaq", "The Dawn", Revelation.MAKKI, 5, 604, 30),
        Surah(114, "الناس", "An-Nas", "Mankind", Revelation.MAKKI, 6, 604, 30),
    ).associateBy { it.number }

    /** The opening of 2:255, which stands for every passage's Arabic, and Al-Fatihah's basmala. */
    private val ayah = "ٱللَّهُ لَآ إِلَـٰهَ إِلَّا هُوَ ٱلْحَىُّ ٱلْقَيُّومُ"
    private val basmala = "بِسْمِ ٱللَّهِ ٱلرَّحْمَـٰنِ ٱلرَّحِيمِ"

    /** Tafsir al-Muyassar at 1:2, up to its first comma: the ayah, quoted fully voweled in parentheses,
     * then the tafsir's own words. */
    private val muyassarOneTwo = "(الحَمْدُ للهِ رَبِّ العَالَمِينَ) الثناء على الله بصفاته التي كلُّها أوصاف كمال"
    private val quotation = muyassarOneTwo.substringAfter('(').substringBefore(')')
    private val explanation = muyassarOneTwo.substringAfter(") ")

    /** [item]'s page in [set] as the view model builds it, a Quran page read in a tafsir that quotes the Quran. */
    private fun page(item: AdhkarItem, set: AdhkarSet, rtl: Boolean): AdhkarPageUi {
        val quran = item.quran?.let { ref ->
            val ayahs = ref.ayah?.let { listOf(it) } ?: listOf(1, 2, 3)
            val texts = ayahs.associateWith { muyassarOneTwo }
            QuranPageText(
                prefix = if (ref.prefix == QuranPrefix.BASMALA) basmala else item.arabicFor(set),
                lines = ayahs.map { ayah to it },
                translation = muyassarOneTwo,
                translationLanguage = "ar",
                surah = ref.surah,
                spokenTranslation = spokenPassage(texts, ayahs, "ar", TextKind.TAFSIR, ref.surah),
                surahName = surahs.getValue(ref.surah).displayName(rtl),
            )
        }
        return AdhkarPageUi(
            item = item,
            arabic = if (quran == null) item.arabicFor(set) else null,
            transliteration = item.transliterationFor(set),
            translation = english.translationFor(item.id, set),
            quran = quran,
            count = 0,
            target = item.count,
            done = false,
        )
    }

    /** The page on screen. */
    private var shown by mutableStateOf<AdhkarPageUi?>(null)

    /** Every page of both sets in turn, on one scene; [each] looks at the page once it is drawn. */
    private fun ComposeUiTest.everyPage(rtl: Boolean, each: ComposeUiTest.(AdhkarPageUi, String) -> Unit) {
        val pages = AdhkarSet.entries.flatMap { set -> items.pagesFor(set).map { page(it, set, rtl) to "$set ${it.id}" } }
        setContent {
            // Not TaqwaTheme: its system-bar effect crashes the simulator test process.
            TaqwaThemeBody(dark = false) {
                CompositionLocalProvider(LocalPlatformFormat provides format) {
                    Box(Modifier.size(400.dp, 1600.dp)) {
                        shown?.let { page ->
                            key(page) { AdhkarPageView(page, arabicSizeSp = 28, showTranslation = true, transliteration = true, onTap = {}) }
                        }
                    }
                }
            }
        }
        for ((page, name) in pages) {
            shown = page
            waitForIdle()
            each(page, name)
        }
        // Eighteen in the morning and fifteen in the evening, the four passages in each.
        assertEquals(33, pages.size)
        assertEquals(8, pages.count { it.first.quran != null })
    }

    /** The screen as it is drawn with [page] on it. */
    private fun ComposeUiTest.picture(page: AdhkarPageUi): IntArray {
        shown = page
        waitForIdle()
        return onRoot().captureToImage().toPixelMap().buffer
    }

    /** Everything in words that the tree a screen reader is given holds, whatever property carries it. */
    private fun ComposeUiTest.said(): List<String> =
        onAllNodes(SemanticsMatcher("any node") { true }).fetchSemanticsNodes().flatMap { node ->
            node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
                node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() +
                listOfNotNull(node.config.getOrNull(SemanticsProperties.StateDescription))
        }

    private fun ComposeUiTest.stop(): SemanticsConfiguration = onNode(hasClickAction()).fetchSemanticsNode().config

    /** The words of the passage a page of the Quran draws, each on its own, and what its translation quotes. */
    private fun quransWords(page: AdhkarPageUi): List<String> {
        val quran = page.quran!!
        return (quran.lines.map { it.first } + listOfNotNull(quran.prefix)).flatMap { it.split(' ') }.filter { it.length > 2 }.distinct() + quotation
    }

    private fun sweep(tag: String, rtl: Boolean, translated: Boolean) = inLanguage(tag) {
        runComposeUiTest {
            val count = getString(Res.string.adhkar_a11y_count)
            val quranSource = getString(Res.string.source_quran)
            val ayahs = items.mapNotNull { it.quran?.ayah }.associateWith { getString(Res.string.quran_ayah_n, format.localizedDigits(it)) }
            everyPage(rtl) { page, name ->
                val said = said()
                val stop = stop()
                val texts = stop.getOrNull(SemanticsProperties.Text).orEmpty()
                assertTrue(stop[SemanticsActions.CustomActions].any { it.label == count }, "$tag $name offers Count")
                val quran = page.quran
                if (quran == null) {
                    // A du'a: its own words as before, in its translation or, under Arabic, in Arabic.
                    val words = if (translated) page.translation else page.arabic
                    assertEquals(1, texts.count { it.text == words }, "$tag $name says its own words")
                    return@everyPage
                }
                for (word in quransWords(page)) assertFalse(said.any { word in it }, "$tag $name says \"$word\" of the Quran: $said")
                val ref = page.item.quran!!
                val passage = surahs.getValue(ref.surah).displayName(rtl)
                val place = ref.ayah?.let { passage + (if (rtl) "\u060C " else ", ") + ayahs.getValue(it) } ?: passage
                assertEquals(listOf(place), stop.getOrNull(SemanticsProperties.ContentDescription), "$tag $name")
                // How many times, the translation where the interface has one, the hadiths: in that order.
                assertEquals(if (translated) 3 else 2, texts.size, "$tag $name: $texts")
                if (translated) {
                    assertEquals(List(1) { explanation }, texts.filter { explanation in it.text }.map { it.text }, "$tag $name")
                    assertEquals(LocaleList("ar"), texts[1].spanStyles.single().item.localeList, "$tag $name")
                }
                assertFalse(quranSource in texts.last().text, "$tag $name names the passage once: ${texts.last().text}")
                assertEquals(page.item.sources.size - 1, texts.last().text.split(" \u00B7 ", "\u00A0| ").size, "$tag $name: ${texts.last().text}")
                // The page still draws all of it. With no more of its translation than it says, or with
                // the hadiths alone at its foot, it would be another picture; Arabic draws no translation.
                val whole = picture(page)
                val asSaid = picture(page.copy(quran = quran.copy(translation = quran.spokenTranslation?.text)))
                assertEquals(translated, !whole.contentEquals(asSaid), "$tag $name draws its translation whole")
                val hadithsAlone = page.item.copy(sources = page.item.sources.filter { it.collection != "quran" })
                assertFalse(whole.contentEquals(picture(page.copy(item = hadithsAlone))), "$tag $name draws where its passage is")
                assertTrue(whole.contentEquals(picture(page)), "$tag $name: the picture changes by itself")
            }
        }
    }

    @Test
    fun underEnglishNoPageSaysAWordOfTheQuran() = sweep("en", rtl = false, translated = true)

    /** The Arabic interface shows no translation: a Quran page says its passage's name and its hadiths. */
    @Test
    fun underArabicNoPageSaysAWordOfTheQuran() = sweep("ar", rtl = true, translated = false)

    @Test
    fun underTurkishNoPageSaysAWordOfTheQuran() = sweep("tr", rtl = false, translated = true)

    @Test
    fun underUrduNoPageSaysAWordOfTheQuran() = sweep("ur", rtl = true, translated = true)
}

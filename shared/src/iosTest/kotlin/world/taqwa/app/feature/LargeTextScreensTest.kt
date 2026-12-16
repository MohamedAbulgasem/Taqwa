package world.taqwa.app.feature

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import world.taqwa.app.design.TaqwaText
import world.taqwa.app.design.TaqwaThemeBody
import world.taqwa.app.design.components.CountdownRingSize
import world.taqwa.app.design.components.TaqwaSegmented
import world.taqwa.app.feature.prayer.Home
import world.taqwa.app.feature.prayer.PrayerUiState
import world.taqwa.app.feature.prayer.WatchCardUi
import world.taqwa.app.feature.prayer.inLanguage
import world.taqwa.app.feature.prayer.readyHome
import world.taqwa.app.feature.quran.ReaderHeader
import world.taqwa.app.feature.quran.SurahRow
import world.taqwa.app.feature.recitation.dataSize
import world.taqwa.app.feature.settings.DownloadedSurah
import world.taqwa.app.feature.settings.RecitationDownloadsScreen
import world.taqwa.app.feature.settings.numberColumnWidth
import world.taqwa.app.feature.tasbeeh.CounterStack
import world.taqwa.app.feature.tasbeeh.PartReminder
import world.taqwa.app.feature.tasbeeh.TasbeehUiState
import world.taqwa.app.i18n.LocalPlatformFormat
import world.taqwa.app.i18n.createPlatformFormat
import world.taqwa.app.quran.Revelation
import world.taqwa.app.quran.Surah
import world.taqwa.app.resources.Res
import world.taqwa.app.resources.prayer_location_settings_ios
import world.taqwa.app.resources.prayer_no_location_title
import world.taqwa.app.resources.quran_juz_page
import world.taqwa.app.resources.quran_tab_bookmarks
import world.taqwa.app.resources.quran_tab_juz
import world.taqwa.app.resources.quran_tab_surah
import world.taqwa.app.resources.recitation_downloads_delete
import world.taqwa.app.resources.tasbeeh_hint
import world.taqwa.app.resources.tasbeeh_of
import world.taqwa.app.resources.tasbeeh_round
import world.taqwa.app.tasbeeh.TasbeehPresets
import world.taqwa.app.tasbeeh.TasbeehState
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Large text on the screens (accessibility round 2, spec §7; plan Task 7): the reader's title and
 * caption, the Quran list's surah number, the downloads list's number column, the tasbeeh's hint and
 * part line, the no-location screen and the sideways Prayer screen's ring pane, and the Quran tab's
 * Surah | Juz | Bookmarks switch.
 *
 * At the default text size each is pinned to where it was, with numbers read from the code before
 * the change in the simulator harness's own window (density 1; task notes,
 * Taqwa-work/a11y-round-2/task7/characterize-before.txt), and no screen has a scroll it did not have.
 * Above it a box grows, a line wraps or a pane scrolls only where today's text is cut, and where it
 * is not, the text is pinned again to where it was at that size.
 */
@OptIn(ExperimentalTestApi::class)
class LargeTextScreensTest {

    private fun ComposeUiTest.scene(fontScale: Float, content: @Composable () -> Unit) {
        val format = createPlatformFormat()
        setContent {
            val window = LocalDensity.current
            // Not TaqwaTheme: its system-bar effect crashes the simulator test process.
            TaqwaThemeBody(dark = false) {
                CompositionLocalProvider(
                    LocalPlatformFormat provides format,
                    LocalDensity provides Density(window.density, fontScale),
                ) { content() }
            }
        }
        waitForIdle()
    }

    /** The drawn `Text` with these words: a cleared parent may carry the same words as its own. */
    private fun drawn(text: String) = hasText(text) and SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult)

    private fun ComposeUiTest.layoutOf(text: String): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        onNode(drawn(text), useUnmergedTree = true).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        return layouts.single()
    }

    private fun ComposeUiTest.textBounds(text: String): DpRect = onNode(drawn(text), useUnmergedTree = true).getUnclippedBoundsInRoot()

    private fun rect(left: Float, top: Float, right: Float, bottom: Float) = DpRect(left.dp, top.dp, right.dp, bottom.dp)

    private fun DpRect.shown() = "rect(${left.value}f, ${top.value}f, ${right.value}f, ${bottom.value}f)"

    /** Compose's own tolerance for a bounds assertion: half a dp, under a pixel at any density. */
    private fun assertAt(expected: DpRect, actual: DpRect, what: String) {
        val same = listOf(expected.left to actual.left, expected.top to actual.top, expected.right to actual.right, expected.bottom to actual.bottom)
            .all { (e, a) -> abs(e.value - a.value) <= 0.5f }
        assertTrue(same, "$what is at ${actual.shown()}, not ${expected.shown()}")
    }

    private fun near(expected: Float, actual: Dp, what: String, tolerance: Float = 0.5f) =
        assertTrue(abs(expected - actual.value) <= tolerance, "$what: expected $expected, was ${actual.value}")

    /** No line of [text] ends inside a word: only after a space or a hyphen, or at its end. */
    private fun TextLayoutResult.breaksOnlyBetweenWords(text: String): Boolean = (0 until lineCount).all { line ->
        val end = getLineEnd(line)
        end >= text.length || text[end - 1].isWhitespace() || text[end - 1] == '-'
    }

    /**
     * A plain `Text` (no auto-size): its words laid out afresh in the width it is drawn in, in its own
     * style, font and density, with as many lines as they need; and the drawn text's box. Not the
     * layout its semantics answer with, which for a plain text is laid out again (foundation 1.12.1,
     * ParagraphLayoutCache.slowCreateTextLayoutResultOrNull) and on the simulator is not always the
     * drawn one: an Arabic caption cut at 115 % in a 120 dp column answers one whole line while its ink
     * stops before its last word (task notes, task7/probe.txt).
     */
    private fun ComposeUiTest.fresh(text: String): Pair<TextLayoutResult, Rect> {
        val box = onNode(drawn(text), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val input = layoutOf(text).layoutInput
        val measurer = TextMeasurer(input.fontFamilyResolver, input.density, input.layoutDirection)
        return measurer.measure(input.text, input.style, softWrap = input.softWrap, constraints = Constraints(maxWidth = box.width.roundToInt())) to box
    }

    /**
     * [text] drawn whole in at most [lines] lines, with no word broken: every character on its lines and
     * none cut at the foot. For an [autoSized] text that is the layout its semantics answer with, the
     * drawn one (TextAnnotatedStringNode's layout cache), whose input style is the text's own and not
     * the size it was drawn at; for a plain one its words laid out afresh in its drawn width ([fresh]),
     * whose height the drawn box must hold.
     */
    private fun ComposeUiTest.assertWholeIn(text: String, lines: Int, what: String, autoSized: Boolean = false, wholeWords: Boolean = true) {
        val (layout, box) = if (autoSized) {
            layoutOf(text) to onNode(drawn(text), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        } else {
            fresh(text)
        }
        assertTrue(layout.lineCount <= lines, "$what: \"$text\" needs ${layout.lineCount} lines in its ${box.width} px")
        assertEquals(text.length, layout.getLineEnd(layout.lineCount - 1), "$what: \"$text\" stops after \"${text.substring(0, layout.getLineEnd(layout.lineCount - 1))}\"")
        assertTrue(!layout.didOverflowHeight && box.height + 0.5f >= layout.size.height, "$what: \"$text\" is drawn ${box.height} px tall and needs ${layout.size.height}: cut at its foot")
        if (wholeWords) assertTrue(layout.breaksOnlyBetweenWords(text), "$what: \"$text\" breaks inside a word")
    }

    private fun ComposeUiTest.scrollNodes() =
        onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange), useUnmergedTree = true).fetchSemanticsNodes()

    // --- The reader's title and caption ----------------------------------------------------------

    private fun ComposeUiTest.header(title: String, fontScale: Float): String {
        val format = createPlatformFormat()
        val caption = runBlocking { getString(Res.string.quran_juz_page, format.localizedDigits(28), format.localizedDigits(549)) }
        scene(fontScale) {
            Box(Modifier.width(360.dp).testTag(HEADER)) {
                ReaderHeader(title, caption, mushafSelected = false, onBack = {}, onToggleMode = {}, onOpenSheet = {})
            }
        }
        return caption
    }

    /**
     * At the default size the title and the caption are one line each, where they were, in every
     * interface, and the header is its 56 dp (owner's answer 6: nothing changes at the default size).
     * The one exception is the 1.8.0 type's answer to A53: the Bengali interface's Al-Mumtahanah, cut
     * at its hyphen there on a 360 dp phone before, now shrinks on its line as in English and is
     * whole, and the caption under it moves up a dp with the shorter line.
     */
    @Test
    fun theReaderTitleIsOneLineAtTheDefault() {
        // (interface, title, the title's box, the caption's box), read on the code before the change.
        val cases = listOf(
            listOf("en", "Al-Mumtahanah", rect(68f, 10f, 187f, 30f), rect(68f, 30f, 163f, 46f)),
            listOf("ar", "المنافقون", rect(68f, 1f, 127f, 41f), rect(68f, 41f, 178f, 56f)),
            listOf("ur", "المنافقون", rect(68f, 1f, 127f, 41f), rect(68f, 41f, 170f, 56f)),
            listOf("bn", "Al-Fatiha", rect(68f, 9f, 150f, 29f), rect(68f, 29f, 166f, 47f)),
        )
        for ((tag, title, titleBox, captionBox) in cases) inLanguage(tag as String) {
            runComposeUiTest {
                val caption = header(title as String, 1f)
                assertAt(rect(0f, 0f, 360f, 56f), onNodeWithTag(HEADER).getUnclippedBoundsInRoot(), "$tag: the header")
                assertAt(titleBox as DpRect, textBounds(title), "$tag: \"$title\"")
                assertAt(captionBox as DpRect, textBounds(caption), "$tag: \"$caption\"")
                // Auto-sized here (the 1.8.0 shrink): the English texts and the Bengali interface's Latin
                // title. Plain: the Arabic and Urdu texts and the Bengali caption.
                assertWholeIn(title, 1, "$tag at 1x", autoSized = tag == "en" || tag == "bn")
                assertWholeIn(caption, 1, "$tag at 1x", autoSized = tag == "en")
            }
        }
        inLanguage("bn") {
            runComposeUiTest {
                val caption = header("Al-Mumtahanah", 1f)
                assertAt(rect(0f, 0f, 360f, 56f), onNodeWithTag(HEADER).getUnclippedBoundsInRoot(), "bn: the header")
                assertAt(rect(68f, 11f, 187f, 28f), textBounds("Al-Mumtahanah"), "bn: \"Al-Mumtahanah\"")
                assertAt(rect(68f, 28f, 166f, 46f), textBounds(caption), "bn: \"$caption\"")
                assertWholeIn("Al-Mumtahanah", 1, "bn at 1x", autoSized = true)
            }
        }
    }

    /**
     * Above it, where the title fits its line, it is where it was at that size: an Arabic title at
     * 115 %, 130 % and 200 %. (Its caption does not fit from 115 %: "549" is cut off its end, though
     * the caption's semantics answer one whole line.)
     */
    @Test
    fun theReaderTitleKeepsItsLineWhereItFits() = inLanguage("ar") {
        val titles = listOf(1.15f to rect(68f, 0f, 115f, 46f), 1.3f to rect(68f, 0f, 122f, 52f), 2f to rect(68f, 0f, 150f, 80f))
        for ((fontScale, box) in titles) runComposeUiTest {
            header("الفاتحة", fontScale)
            assertAt(box, textBounds("الفاتحة"), "ar at ${fontScale}x: \"الفاتحة\"")
            assertWholeIn("الفاتحة", 1, "ar at ${fontScale}x", autoSized = true)
        }
    }

    /**
     * Where large text cuts them, the title and the caption are whole in at most two lines, with no
     * word broken: the longest names of each interface with no shrink of its own (Arabic, Urdu,
     * Persian, Bengali and Hindi; العنكبوت and المرسلات are wider than the header at twice the size,
     * Al-Mumtahanah and Al-Muddaththir have a word wider than it from 115 %), and the Latin-script
     * ones, English and Malay, which the 1.8.0 type holds on one line.
     */
    @Test
    fun andWholeAtTwiceTheSize() {
        val arabic = listOf("العنكبوت", "المرسلات", "المنافقون", "آل عمران")
        val bengali = listOf("Al-Mumtahanah", "Al-Muddaththir", "Al-'Ankabut", "Al-Munafiqun", "Al-Ghashiyah", "Al-Fatihah")
        val cases = listOf(
            "ar" to arabic,
            "ur" to listOf("العنكبوت", "المرسلات"),
            "fa" to arabic,
            "bn" to bengali,
            "hi" to bengali,
            "en" to listOf("Al-Mumtahanah", "Al-Muddaththir"),
            "ms" to listOf("Al-Mumtahanah", "Al-Muddaththir"),
        )
        for ((tag, titles) in cases) inLanguage(tag) {
            for (fontScale in listOf(1.15f, 1.3f, 1.5f, 2f)) for (title in titles) runComposeUiTest {
                val caption = header(title, fontScale)
                val lines = if (tag == "en" || tag == "ms") 1 else 2
                // Auto-sized here in every interface: the 1.8.0 shrink in English, the two-line fit
                // above the default size in the others.
                assertWholeIn(title, lines, "$tag at ${fontScale}x", autoSized = true)
                assertWholeIn(caption, lines, "$tag at ${fontScale}x", autoSized = true)
            }
        }
    }

    /** One place the reader stops at: the title the header shows there, and the juz and page of its caption. */
    private class Shown(val title: String, val juz: Int, val page: Int)

    /** The header in [width] at [fontScale], with the Mushaf's [titles] (none: translation mode), showing each of [shown] in turn. */
    private class Reading(val tag: String, val width: Float, val fontScale: Float, val titles: List<String>, val shown: List<Shown>)

    private fun ComposeUiTest.captionOf(shown: Shown): String {
        val format = createPlatformFormat()
        return runBlocking { getString(Res.string.quran_juz_page, format.localizedDigits(shown.juz), format.localizedDigits(shown.page)) }
    }

    /**
     * Above the default size under Arabic, Urdu and Bengali the header keeps one height while the
     * reader reads. Its caption follows the reading position (the Mushaf's page, the first ayah on
     * screen in translation mode) and the Mushaf's title follows the page's surah; where some of those
     * took a second line and others did not, a page turn or a scroll across a page moved the header and
     * the page under it (the review of Task 7: 63 dp, then 80 at 115 % in Arabic). Composed once, the
     * texts changed in turn from ones that fit their line to ones that take two: the header and its
     * caption stay where they were, and each text is whole in its box. A few names stand here for the
     * Mushaf's 114: آل عمران is the one Arabic name that takes two lines on a 320 dp phone at twice the
     * size; in the Bengali interface Al-Mu'minun, with its apostrophe, is two pixels taller on two
     * lines than Al-Mumtahanah, and Al-'Ankabut takes none (no line ends before its apostrophe), so it
     * steps down on its one line.
     */
    @Test
    fun theReaderHeaderKeepsItsHeightWhileReading() {
        val arTitles = listOf("الفاتحة", "آل عمران", "طه", "العنكبوت", "المنافقون")
        val bnTitles = listOf("Al-Fatihah", "Al-Mu'minun", "Taha", "Al-'Ankabut", "Al-Mumtahanah")
        val cases = listOf(
            Reading("ar", 360f, 1.15f, emptyList(), listOf(Shown("الفاتحة", 1, 1), Shown("الفاتحة", 28, 549), Shown("الفاتحة", 1, 2))),
            Reading("ar", 360f, 1.15f, arTitles, listOf(Shown("الفاتحة", 1, 1), Shown("المنافقون", 28, 553), Shown("طه", 16, 312))),
            Reading("ur", 360f, 1.3f, emptyList(), listOf(Shown("الفاتحة", 1, 1), Shown("الفاتحة", 28, 549))),
            Reading("bn", 360f, 1.3f, emptyList(), listOf(Shown("Al-Fatihah", 1, 1), Shown("Al-Fatihah", 28, 549))),
            Reading(
                "bn", 360f, 1.15f, bnTitles,
                listOf(Shown("Al-Fatihah", 1, 1), Shown("Al-Mu'minun", 18, 342), Shown("Al-'Ankabut", 20, 396), Shown("Al-Mumtahanah", 28, 549), Shown("Taha", 16, 312)),
            ),
            Reading("ar", 320f, 2f, arTitles, listOf(Shown("طه", 16, 312), Shown("آل عمران", 3, 50), Shown("العنكبوت", 20, 396), Shown("الفاتحة", 1, 1))),
        )
        for (case in cases) inLanguage(case.tag) {
            runComposeUiTest {
                val captions = case.shown.map { captionOf(it) }
                var at by mutableStateOf(0)
                scene(case.fontScale) {
                    Box(Modifier.width(case.width.dp).testTag(HEADER)) {
                        ReaderHeader(
                            case.shown[at].title, captions[at], mushafSelected = case.titles.isNotEmpty(),
                            onBack = {}, onToggleMode = {}, onOpenSheet = {}, titles = case.titles,
                        )
                    }
                }
                val header = onNodeWithTag(HEADER).getUnclippedBoundsInRoot()
                val captionTop = textBounds(captions[0]).top
                val lines = mutableListOf<Pair<Int, Int>>()
                for (i in case.shown.indices) {
                    at = i
                    waitForIdle()
                    val title = case.shown[i].title
                    val what = "${case.tag} at ${case.fontScale}x in ${case.width} dp, \"$title\" over \"${captions[i]}\""
                    assertAt(header, onNodeWithTag(HEADER).getUnclippedBoundsInRoot(), "$what: the header")
                    near(captionTop.value, textBounds(captions[i]).top, "$what: the caption's top")
                    assertWholeIn(title, 2, what, autoSized = true)
                    assertWholeIn(captions[i], 2, what, autoSized = true)
                    lines += layoutOf(title).lineCount to layoutOf(captions[i]).lineCount
                }
                // Each case shows a text on one line and another on two, or it tests nothing.
                assertTrue(lines.distinct().size > 1, "${case.tag} at ${case.fontScale}x in ${case.width} dp: every place took the same lines, $lines")
            }
        }
    }

    /**
     * Where every text the header can show fits its line, it holds no second line: the header is where
     * it was (numbers read on the code before Task 7, task7/characterize-before.txt), at the default
     * size in the Mushaf with its titles, and at 115 % in Urdu and Bengali, whose widest caption still
     * fits a 360 dp phone. The Bengali interface's Al-Mumtahanah at the default size, cut there before,
     * is whole since the 1.8.0 type's answer to A53, which shrinks it on its line: its title and
     * caption are read on that code, the header's 56 dp as before.
     */
    @Test
    fun andHoldsNoLineWhereEveryTextFits() {
        val cases = listOf(
            Fits("ar", 1f, listOf("الفاتحة", "آل عمران", "المنافقون"), "المنافقون", 56f, rect(68f, 1f, 127f, 41f), rect(68f, 41f, 178f, 56f)),
            Fits("bn", 1f, listOf("Al-Fatihah", "Ali 'Imran", "Al-Mumtahanah"), "Al-Mumtahanah", 56f, rect(68f, 11f, 187f, 28f), rect(68f, 28f, 166f, 46f)),
            Fits("ur", 1.15f, emptyList(), "الفاتحة", 63f, rect(68f, 0f, 115f, 46f), rect(68f, 46f, 185f, 63f)),
            Fits("bn", 1.15f, emptyList(), "Al-Fatiha", 56f, rect(68f, 6f, 162f, 29f), rect(68f, 29f, 181f, 50f)),
        )
        for (case in cases) inLanguage(case.tag) {
            for (shown in listOf(Shown(case.title, 28, 549), Shown(case.title, 1, 1))) runComposeUiTest {
                val caption = captionOf(shown)
                scene(case.fontScale) {
                    Box(Modifier.width(360.dp).testTag(HEADER)) {
                        ReaderHeader(
                            case.title, caption, mushafSelected = case.titles.isNotEmpty(),
                            onBack = {}, onToggleMode = {}, onOpenSheet = {}, titles = case.titles,
                        )
                    }
                }
                val what = "${case.tag} at ${case.fontScale}x, \"${case.title}\" over \"$caption\""
                assertAt(rect(0f, 0f, 360f, case.height), onNodeWithTag(HEADER).getUnclippedBoundsInRoot(), "$what: the header")
                assertAt(case.titleBox, textBounds(case.title), "$what: the title")
                // The caption's box is pinned for juz 28's, the one read before Task 7.
                if (shown.juz == 28) assertAt(case.captionBox, textBounds(caption), "$what: the caption")
            }
        }
    }

    /** A header whose texts all fit: [height] and the title's and caption's boxes as they were before Task 7. */
    private class Fits(
        val tag: String,
        val fontScale: Float,
        val titles: List<String>,
        val title: String,
        val height: Float,
        val titleBox: DpRect,
        val captionBox: DpRect,
    )

    // --- The Quran list's surah number ----------------------------------------------------------

    private val nas = Surah(114, "الناس", "An-Nas", "Mankind", Revelation.MAKKI, 6, 604, 30)

    /** The row for 114 in [tag]'s interface; the number as it draws it, and the name it shows. */
    private fun ComposeUiTest.surahRow(fontScale: Float, tag: String): Pair<String, String> {
        val number = createPlatformFormat().localizedDigits(114)
        scene(fontScale) { Box(Modifier.width(360.dp).testTag(ROW)) { SurahRow(nas) {} } }
        return number to if (tag == "ar" || tag == "ur") nas.nameArabic else nas.nameLatin
    }

    /**
     * At the default size and wherever "114", on one line, is no wider than the circle's 28 dp inside,
     * the circle is today's 30 dp box: the name starts 14 + 30 + 12 dp in, and the number is where it
     * was (English to 150 %, Arabic and Bengali to 130 %, as measured on the code before the change).
     */
    @Test
    fun theSurahNumberIsAThirtyDpCircleAtTheDefault() {
        // (interface, scale, the row's height, the number's box), read on the code before the change.
        val cases = listOf(
            listOf("en", 1f, 59f, rect(20f, 18f, 38f, 42f)),
            listOf("ar", 1f, 70f, rect(20f, 23f, 39f, 47f)),
            listOf("bn", 1f, 58f, rect(20f, 17f, 39f, 41f)),
        )
        assertCircleCases(cases)
    }

    @Test
    fun andWhileItsNumberFitsTheBorder() {
        val cases = listOf(
            listOf("en", 1.15f, 66f, rect(19f, 19f, 40f, 47f)),
            listOf("en", 1.3f, 71f, rect(17f, 21f, 41f, 51f)),
            listOf("en", 1.5f, 80f, rect(16f, 25f, 43f, 55f)),
            listOf("ar", 1.15f, 77f, rect(18f, 25f, 40f, 53f)),
            listOf("ar", 1.3f, 85f, rect(17f, 28f, 42f, 58f)),
            listOf("bn", 1.15f, 64f, rect(18f, 18f, 40f, 46f)),
            listOf("bn", 1.3f, 70f, rect(17f, 20f, 42f, 50f)),
        )
        assertCircleCases(cases)
    }

    private fun assertCircleCases(cases: List<List<Any>>) {
        for ((tag, fontScale, rowHeight, numberBox) in cases) inLanguage(tag as String) {
            runComposeUiTest {
                val (number, name) = surahRow(fontScale as Float, tag)
                val what = "$tag at ${fontScale}x"
                assertAt(rect(0f, 0f, 360f, rowHeight as Float), onNodeWithTag(ROW).getUnclippedBoundsInRoot(), "$what: the row")
                near(14f + 30f + 12f, textBounds(name).left, "$what: where the name starts")
                assertAt(numberBox as DpRect, textBounds(number), "$what: \"$number\"")
            }
        }
    }

    /**
     * Past that the circle is a square around the number, so still a circle: "114" stays on one line,
     * centred in it, its width inside the border, and the name starts further in. Today "114" wraps
     * onto a second line inside the 30 dp box from 160 % in Arabic and Bengali and 170 % in English.
     */
    @Test
    fun andHoldsItsNumberAtTwice() {
        val cases = listOf("en" to listOf(1.6f, 1.8f, 2f), "ar" to listOf(1.5f, 1.6f, 2f), "bn" to listOf(1.5f, 1.6f, 2f))
        for ((tag, scales) in cases) inLanguage(tag) {
            for (fontScale in scales) runComposeUiTest {
                val (number, name) = surahRow(fontScale, tag)
                val what = "$tag at ${fontScale}x"
                val row = onNodeWithTag(ROW).getUnclippedBoundsInRoot()
                assertWholeIn(number, 1, what)
                val side = textBounds(name).left.value - 14f - 12f
                assertTrue(side > 30f, "$what: the circle is $side dp")
                val box = textBounds(number)
                near(14f + side / 2f, (box.left + box.right) / 2, "$what: the number's centre across", tolerance = 1f)
                near((row.top.value + row.bottom.value) / 2f, (box.top + box.bottom) / 2, "$what: the number's centre down", tolerance = 1f)
                val width = (box.right - box.left).value
                assertTrue(width <= side - 2f, "$what: \"$number\" is $width dp wide in a $side dp circle")
            }
        }
    }

    // --- The downloads list's number column -----------------------------------------------------

    private val downloads = listOf(DownloadedSurah(1, "Al-Fatihah", 1_000_000L), DownloadedSurah(100, "Al-'Adiyat", 2_000_000L), DownloadedSurah(114, "An-Nas", 1_500_000L))

    /** Each row's number region (the number's cleared node) and name, top to bottom; and every number's own one-line width. */
    private fun ComposeUiTest.downloadsScreen(fontScale: Float): Triple<List<DpRect>, List<DpRect>, Map<Int, Int>> {
        val format = createPlatformFormat()
        var widths = mapOf<Int, Int>()
        scene(fontScale) {
            val measurer = rememberTextMeasurer()
            val caption: TextStyle = TaqwaText.caption
            widths = downloads.associate { it.number to measurer.measure(format.localizedDigits(it.number), caption, softWrap = false, maxLines = 1).size.width }
            Box(Modifier.size(360.dp, 800.dp)) {
                RecitationDownloadsScreen("Mishary", downloads, 4_500_000L, onBack = {}, onDelete = {}, onDeleteAll = {})
            }
        }
        val names = downloads.map { textBounds(it.name) }
        // The number and the size are cleared nodes with nothing in them; the number is the one at
        // the row's start, on the name's line.
        val cleared = onAllNodes(SemanticsMatcher("cleared and empty") { it.config.isClearingSemantics && !it.config.contains(SemanticsProperties.ContentDescription) && !it.config.contains(SemanticsProperties.Text) }, useUnmergedTree = true)
            .fetchSemanticsNodes().map { n -> with(density) { DpRect(n.boundsInRoot.left.toDp(), n.boundsInRoot.top.toDp(), n.boundsInRoot.right.toDp(), n.boundsInRoot.bottom.toDp()) } }
        val numbers = names.map { name -> cleared.filter { it.right <= name.left && it.bottom > name.top && it.top < name.bottom }.minBy { it.left } }
        return Triple(numbers, names, widths.mapValues { (_, px) -> (px / density.density).toInt() })
    }

    /**
     * At the default size, and above it while every number fits its 34 dp (40 less the 6 dp gap),
     * the column is today's 40 dp: every name starts 16 + 40 dp in.
     */
    @Test
    fun theDownloadsNumberColumnIsFortyDpAtTheDefault() {
        for ((tag, scales) in listOf("en" to listOf(1f, 1.15f, 1.3f), "ar" to listOf(1f, 1.15f, 1.3f), "bn" to listOf(1f, 1.3f))) inLanguage(tag) {
            for (fontScale in scales) runComposeUiTest {
                val (numbers, names, _) = downloadsScreen(fontScale)
                for (i in names.indices) {
                    near(16f + 40f, names[i].left - numbers[i].left + 16.dp, "$tag at ${fontScale}x: row ${i + 1}'s name, from the row's start")
                    near(34f, numbers[i].right - numbers[i].left, "$tag at ${fontScale}x: row ${i + 1}'s number")
                }
            }
        }
    }

    /**
     * Where the widest number would no longer fit (from 150 % in every interface: "100" is the widest
     * in these faces, not "114"), the column is as wide as the widest of 1 to 114 plus its gap, for
     * every row: each number on one line, every name starting at one edge.
     */
    @Test
    fun andHoldsOneHundredAndFourteenAtTwice() {
        for (tag in listOf("en", "ar", "bn")) inLanguage(tag) {
            for (fontScale in listOf(1.5f, 2f)) runComposeUiTest {
                val (numbers, names, widths) = downloadsScreen(fontScale)
                val what = "$tag at ${fontScale}x"
                assertTrue(names.all { abs((it.left - names[0].left).value) <= 0.5f }, "$what: the names start at ${names.map { it.left }}")
                assertTrue(names[0].left > numbers[0].left + 40.dp, "$what: the column is still 40 dp")
                for (i in downloads.indices) {
                    val room = (numbers[i].right - numbers[i].left).value
                    val own = widths.getValue(downloads[i].number)
                    assertTrue(room >= own, "$what: \"${downloads[i].number}\" needs $own dp on one line and has $room")
                }
            }
        }
    }

    /**
     * The column's width is the widest of the numbers 1 to 114 in the interface's digits, each measured
     * on its own line, plus its gap in whole pixels: in all ten interfaces at every size the column
     * grows at. The widest is found from one layout of them all, not 114 (Task 7 fix 2's widestFirst):
     * this holds that choice to the one-by-one measuring it replaced.
     */
    @Test
    fun theDownloadsNumberColumnIsItsWidestNumberWide() {
        for (tag in listOf("en", "ar", "ur", "bn", "fr", "tr", "id", "fa", "ms", "hi")) inLanguage(tag) {
            for (fontScale in listOf(1.15f, 1.3f, 1.5f, 1.8f, 2f)) runComposeUiTest {
                var column = 0.dp
                var oneByOne = 0.dp
                scene(fontScale) {
                    column = numberColumnWidth()
                    val format = LocalPlatformFormat.current
                    val measurer = rememberTextMeasurer()
                    val caption: TextStyle = TaqwaText.caption
                    val density = LocalDensity.current
                    val widest = (1..114).maxOf { measurer.measure(format.localizedDigits(it), caption, softWrap = false, maxLines = 1).size.width }
                    oneByOne = maxOf(40.dp, with(density) { (widest + 6.dp.roundToPx()).toDp() })
                }
                assertEquals(oneByOne, column, "$tag at ${fontScale}x: the number column")
            }
        }
    }

    /**
     * The column takes its extra width only where the row can spare it (the device step's D2). Wherever
     * the row as it was before round 2, beside the 40 dp column, leaves its name some width and its
     * size and its Delete whole, the row still does; and wherever the column is wider than 40 dp, it
     * leaves them so. On the emulator, in Urdu at 200 % on a 360 dp phone, the wider column gave the name
     * no width: its node, which carries the row's words, left the tree a screen reader is given, and the
     * Delete drew "حذف" with "کریں" cut. From 300 to 420 dp wide, in steps of 4.
     */
    @Test
    fun theNumberColumnWidensOnlyWhereTheRowHasTheRoom() {
        var widened = 0
        var held = 0
        for (tag in listOf("en", "ar", "ur", "bn")) inLanguage(tag) {
            for (fontScale in listOf(1.5f, 2f)) runComposeUiTest {
                var width by mutableStateOf(300f)
                val word = runBlocking { getString(Res.string.recitation_downloads_delete) }
                var sizes = mapOf<Int, Int>()
                var delete = 0
                scene(fontScale) {
                    val measurer = rememberTextMeasurer()
                    val caption: TextStyle = TaqwaText.caption
                    sizes = downloads.associate { it.number to measurer.measure(dataSize(it.bytes), caption, softWrap = false, maxLines = 1).size.width }
                    delete = measurer.measure(word, caption.copy(fontWeight = FontWeight.SemiBold, fontSize = 13.sp), softWrap = false, maxLines = 1).size.width
                    Box(Modifier.size(width.dp, 800.dp)) {
                        RecitationDownloadsScreen("Mishary", downloads, 4_500_000L, onBack = {}, onDelete = {}, onDeleteAll = {})
                    }
                }
                fun px(dp: Float) = with(density) { dp.dp.roundToPx() }
                val emptied = SemanticsMatcher("cleared and empty") {
                    it.config.isClearingSemantics && !it.config.contains(SemanticsProperties.ContentDescription) && !it.config.contains(SemanticsProperties.Text)
                }
                while (width <= 420f) {
                    waitForIdle()
                    val what = "$tag at ${fontScale}x on ${width.toInt()} dp"
                    val cleared = onAllNodes(emptied, useUnmergedTree = true).fetchSemanticsNodes().map { it.boundsInRoot }
                    for (surah in downloads) {
                        val name = onNode(drawn(surah.name), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
                        val box = onNode(
                            SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button) and
                                SemanticsMatcher("deletes ${surah.name}") { n -> n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { surah.name in it } },
                            useUnmergedTree = true,
                        ).fetchSemanticsNode().boundsInRoot
                        // On the Delete's line, the number is the cleared node at the row's start and the size the
                        // one by the Delete (a name with no width has no bounds to find a line by).
                        val line = cleared.filter { it.bottom > box.top && it.top < box.bottom }
                        assertTrue(line.size == 2, "$what, ${surah.name}: its Delete at $box, and on its line the cleared $line of $cleared")
                        val number = line.maxBy { abs(it.center.x - box.center.x) }
                        val size = line.minBy { abs(it.center.x - box.center.x) }
                        val rtl = box.center.x < number.center.x
                        val row = if (rtl) number.right - box.left else box.right - number.left
                        // The number's node is its column less the gap after it.
                        val column = number.width + px(6f)
                        val ownSize = sizes.getValue(surah.number)
                        val ownDelete = maxOf(px(44f), delete + px(12f) * 2)
                        val before = row - px(40f) - (ownSize + px(10f) * 2) - ownDelete
                        val wide = column > px(40f) + 0.5f
                        if (wide) widened++ else held++
                        if (before > 0f || wide) {
                            val shown = "$what, ${surah.name}: the row is $row px, its column $column (${if (wide) "wider" else "40 dp"}), " +
                                "beside the 40 dp column its name would have $before"
                            assertTrue(name.width > 0f, "$shown; its name has ${name.width} px")
                            assertTrue(size.width + 0.5f >= ownSize, "$shown; its size has ${size.width} px of $ownSize")
                            assertTrue(box.width + 0.5f >= ownDelete, "$shown; its Delete has ${box.width} px of $ownDelete")
                        }
                    }
                    width += 4f
                }
            }
        }
        // The sweep reaches both: rows whose column grows, and rows whose column it holds at 40 dp.
        assertTrue(widened > 0 && held > 0, "$widened rows widened, $held held")
    }

    // --- The tasbeeh's hint and part line -------------------------------------------------------

    private fun ComposeUiTest.tasbeeh(width: Float, fontScale: Float): String {
        val hint = runBlocking { getString(Res.string.tasbeeh_hint) }
        val state = TasbeehUiState()
        scene(fontScale) {
            Box(Modifier.size(width.dp, 900.dp)) { CounterStack(state, state.progress, 1f, CountdownRingSize, Modifier.fillMaxSize()) }
        }
        return hint
    }

    private fun ComposeUiTest.parts(width: Float, fontScale: Float): List<String> {
        val state = TasbeehUiState()
        scene(fontScale) {
            Box(Modifier.width(width.dp).testTag(PARTS), contentAlignment = Alignment.Center) { PartReminder(state) }
        }
        return onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true).fetchSemanticsNodes()
            .map { it.config[SemanticsProperties.Text].joinToString() }
            // The separators between the parts, the dot or the bar (LineSeparator), are not labels.
            .filter { it.trim().trim(Char(0x00A0)) !in setOf("·", "|") }
    }

    /**
     * At the default size the hint sits where it was, in its 28 dp, and the part line is one row with
     * every label where it was, on a 320 and a 360 dp phone (the English row's last label is already
     * cut on 320 dp at 100 %, by design, and stays so); and above it, where they fit, the same. (The
     * Bengali row does not fit 320 dp from 130 %: it needs 331, and "আল্লাহু আকবার" lost its second
     * word, though the label's semantics answer one whole line; task notes, task7/probe.txt.)
     */
    @Test
    fun theTasbeehHintAndPartLineKeepTheirPlaceWhereTheyFit() {
        // (interface, width, scale, the hint's box), read on the code before the change.
        val hints = listOf(
            listOf("en", 320f, 1f, rect(97f, 547f, 224f, 563f)),
            listOf("en", 360f, 1f, rect(117f, 547f, 244f, 563f)),
            listOf("ar", 320f, 1f, rect(105f, 530f, 215f, 545f)),
            listOf("bn", 320f, 1f, rect(77f, 529f, 243f, 547f)),
            listOf("en", 360f, 1.15f, rect(108f, 552f, 253f, 571f)),
            listOf("en", 360f, 1.3f, rect(98f, 556f, 262f, 577f)),
        )
        for ((tag, width, fontScale, box) in hints) inLanguage(tag as String) {
            runComposeUiTest {
                val hint = tasbeeh(width as Float, fontScale as Float)
                assertAt(box as DpRect, textBounds(hint), "$tag $width dp at ${fontScale}x: the hint")
            }
        }
        // (interface, width, scale, each label's box, start to end).
        val rows = listOf(
            listOf("en", 320f, 1f, listOf(rect(18f, 0f, 101f, 14f), rect(121f, 0f, 215f, 14f), rect(235f, 0f, 312f, 14f))),
            listOf("en", 360f, 1f, listOf(rect(34f, 0f, 117f, 14f), rect(137f, 0f, 231f, 14f), rect(251f, 0f, 336f, 14f))),
            listOf("ar", 320f, 1f, listOf(rect(87f, 0f, 133f, 12f), rect(152f, 0f, 192f, 12f), rect(211f, 0f, 244f, 12f))),
            listOf("bn", 320f, 1f, listOf(rect(46f, 0f, 98f, 15f), rect(117f, 0f, 192f, 15f), rect(211f, 0f, 285f, 15f))),
            listOf("en", 360f, 1.15f, listOf(rect(18f, 0f, 111f, 15f), rect(132f, 0f, 237f, 15f), rect(258f, 0f, 352f, 15f))),
            listOf("en", 360f, 1.3f, listOf(rect(19f, 0f, 111f, 15f), rect(132f, 0f, 236f, 15f), rect(257f, 0f, 351f, 15f))),
            listOf("ar", 320f, 1.3f, listOf(rect(66f, 0f, 126f, 16f), rect(148f, 0f, 200f, 16f), rect(222f, 0f, 264f, 16f))),
            listOf("ar", 320f, 2f, listOf(rect(19f, 0f, 111f, 25f), rect(139f, 0f, 219f, 25f), rect(247f, 0f, 312f, 25f))),
            listOf("bn", 320f, 1.15f, listOf(rect(30f, 0f, 90f, 18f), rect(110f, 0f, 196f, 18f), rect(216f, 0f, 301f, 18f))),
        )
        for ((tag, width, fontScale, boxes) in rows) inLanguage(tag as String) {
            runComposeUiTest {
                val labels = parts(width as Float, fontScale as Float)
                @Suppress("UNCHECKED_CAST")
                val expected = boxes as List<DpRect>
                assertEquals(3, labels.size, "$tag: the labels $labels")
                for (i in labels.indices) assertAt(expected[i], textBounds(labels[i]), "$tag $width dp at ${fontScale}x: \"${labels[i]}\"")
            }
        }
    }

    /**
     * The interfaces and sizes at which the hint and the part line were cut on a 320 dp phone, and
     * Persian, Malay and Hindi at the same sizes (Hindi's script at Bengali's 130 % too).
     */
    private val tasbeehCuts = listOf("en", "fr", "tr", "id", "ms", "ar", "ur", "fa", "bn", "hi").map { it to 2f } +
        ("bn" to 1.3f) + ("hi" to 1.3f)

    /**
     * At twice the size, on a 320 dp phone, the hint is not cut, in any interface; nor at 130 % in
     * Bengali or Hindi. Its own test, apart from the part line's, so that each is seen to fail on the
     * code before it (one test stopped at the hint's first failure, and the part line's was never run
     * there).
     */
    @Test
    fun theTasbeehHintIsWholeAtTwiceTheSize() {
        for ((tag, fontScale) in tasbeehCuts) inLanguage(tag) {
            val what = "$tag at ${fontScale}x"
            runComposeUiTest {
                val hint = tasbeeh(320f, fontScale)
                assertWholeIn(hint, 3, "$what: the hint")
                val box = textBounds(hint)
                assertTrue(box.left >= 0.dp && box.right <= 320.dp, "$what: the hint is at ${box.shown()}")
            }
        }
    }

    /**
     * At twice the size, on a 320 dp phone, no part of the line is cut, in any interface; nor is the
     * Bengali line at 130 %, where its last word was cut, nor the Hindi. Every interface's failure is
     * collected before the test fails, so a run on the old row shows each one.
     */
    @Test
    fun theTasbeehPartLineIsWholeAtTwiceTheSize() {
        val failures = mutableListOf<String>()
        for ((tag, fontScale) in tasbeehCuts) inLanguage(tag) {
            val what = "$tag at ${fontScale}x"
            runComposeUiTest {
                val labels = parts(320f, fontScale)
                assertEquals(3, labels.size, "$what: the labels $labels")
                for (label in labels) {
                    val box = textBounds(label)
                    runCatching {
                        assertWholeIn(label, 1, "$what: the part line")
                        assertTrue(box.left >= 0.dp && box.right <= 320.dp && box.right > box.left, "$what: \"$label\" is at ${box.shown()}")
                    }.onFailure { failures += it.message.orEmpty() }
                }
            }
        }
        assertTrue(failures.isEmpty(), failures.joinToString("\n"))
    }

    /**
     * The tasbeeh ring's drawn square (its node has no semantics), read as LargeTextComponentsTest
     * reads it: centred across on its target line and down between its round label and its target,
     * as wide as the widest chord within 40 dp of that centre, found in from the surface's end edge.
     */
    private fun ComposeUiTest.ringBetween(round: String, target: String): DpRect {
        val d = density.density
        val label = textBounds(round)
        val foot = textBounds(target)
        val cx = (foot.left + foot.right).value / 2 * d
        val cy = (label.top + foot.bottom).value / 2 * d
        val map = onRoot().captureToImage().toPixelMap()
        val end = minOf(map.width, (onNodeWithTag(SURFACE).getUnclippedBoundsInRoot().right.value * d).toInt()) - 1
        var r = 0f
        for (row in (cy - 40 * d).toInt()..(cy + 40 * d).toInt()) {
            if (row !in 0 until map.height) continue
            val white = map[end, row]
            var x = end
            while (x > cx && distance(map[x, row], white) < 0.02f) x--
            r = maxOf(r, x + 1 - cx)
        }
        return DpRect(((cx - r) / d).dp, ((cy - r) / d).dp, ((cx + r) / d).dp, ((cy + r) / d).dp)
    }

    private fun distance(a: Color, b: Color) = abs(a.red - b.red) + abs(a.green - b.green) + abs(a.blue - b.blue)

    /**
     * The hint leaves at the first count and is back after a reset, and the stack does not move
     * either way (1.7.0: "the ring must not slide up the screen when it does"). Above the default
     * size the hint can be taller than its 28 dp: one 33 dp line at twice the size, two lines in
     * French on a 360 dp phone at twice it and in Turkish on 320 dp at 130 %. Its box keeps the
     * hint's own height after it leaves, so the dhikr, the ring and its lines stay where they were;
     * the hint is then neither read nor drawn. At the default size its box is today's 28 dp, and once
     * it has left it is not composed at all, as before.
     */
    @Test
    fun theTasbeehRingStaysWhereItIsWhenTheHintLeaves() {
        val cases = listOf(Triple("fr", 360f, 2f), Triple("tr", 320f, 1.3f), Triple("en", 360f, 2f), Triple("en", 360f, 1f))
        for ((tag, width, fontScale) in cases) inLanguage(tag) {
            runComposeUiTest {
                val what = "$tag $width dp at ${fontScale}x"
                val start = TasbeehUiState()
                var state by mutableStateOf(start)
                val format = createPlatformFormat()
                val hint = runBlocking { getString(Res.string.tasbeeh_hint) }
                val round = runBlocking { getString(Res.string.tasbeeh_round, format.localizedDigits(1)) }
                val target = runBlocking { getString(Res.string.tasbeeh_of, format.localizedDigits(start.preset.total)) }
                val dhikr = start.preset.parts[start.currentPart].dhikr.arabic
                scene(fontScale) {
                    Box(Modifier.size(width.dp, 800.dp).background(Color.White).testTag(SURFACE)) {
                        CounterStack(state, state.progress, 1f, CountdownRingSize, Modifier.fillMaxSize())
                    }
                }
                fun where() = listOf("the ring" to ringBetween(round, target), "the round label" to textBounds(round), "the target" to textBounds(target), "the dhikr" to textBounds(dhikr))
                val shown = textBounds(hint)
                if (fontScale > 1f) assertTrue(shown.bottom - shown.top > 28.dp, "$what: the hint is ${shown.bottom - shown.top} tall, not taller than its 28 dp")
                val before = where()

                state = start.copy(state = TasbeehState(TasbeehPresets.DEFAULT_ID, 1, 1))
                waitForIdle()
                for ((was, now) in before.zip(where())) assertAt(was.second, now.second, "$what: after the first count ${was.first}")
                onAllNodesWithText(hint).assertCountEquals(0)
                if (fontScale > 1f) {
                    // Still composed, where it was drawn (the test's unmerged tree keeps a cleared node's
                    // children), and not a pixel of it drawn.
                    val held = textBounds(hint)
                    assertAt(shown, held, "$what: the held hint")
                    val d = density.density
                    val map = onRoot().captureToImage().toPixelMap()
                    for (y in (held.top.value * d).toInt() until (held.bottom.value * d).toInt()) {
                        val white = map[(width * d).toInt() - 1, y]
                        for (x in (held.left.value * d).toInt() until (held.right.value * d).toInt()) {
                            assertTrue(distance(map[x, y], white) < 0.02f, "$what: the held hint is drawn at ($x, $y)")
                        }
                    }
                } else {
                    onAllNodes(drawn(hint), useUnmergedTree = true).assertCountEquals(0)
                }

                state = start
                waitForIdle()
                for ((was, now) in before.zip(where())) assertAt(was.second, now.second, "$what: after a reset ${was.first}")
                assertAt(shown, textBounds(hint), "$what: the hint after a reset")
            }
        }
    }

    // --- The no-location screen -----------------------------------------------------------------

    private fun ComposeUiTest.noLocation(width: Float, height: Float, fontScale: Float): Pair<String, String> {
        val title = runBlocking { getString(Res.string.prayer_no_location_title) }
        // The iPhone draws its own twin (PrayerScreen picks by isIosPlatform), which differs from
        // the Android words in Malay and Hindi.
        val link = runBlocking { getString(Res.string.prayer_location_settings_ios) }
        scene(fontScale) { Home(PrayerUiState.NeedsLocation, WatchCardUi.Hidden, width = width.dp, height = height.dp) }
        return title to link
    }

    /**
     * At the default size the screen is centred as before, upright and sideways, and nothing on it
     * scrolls: a scroll whose content fits still takes a drag. Above it, while its content fits (115 %
     * sideways), it is centred where it was at that size.
     */
    @Test
    fun noLocationCentresAsBeforeAtTheDefault() {
        // (interface, width, height, scale, the title's top, the link's bottom), read before the change.
        val cases = listOf(
            listOf("en", 400f, 800f, 1f, 268f, 500f),
            listOf("ar", 400f, 800f, 1f, 280f, 488f),
            listOf("bn", 400f, 800f, 1f, 262f, 506f),
            listOf("fr", 400f, 800f, 1f, 268f, 500f),
            listOf("en", 800f, 360f, 1f, 74f, 287f),
            listOf("en", 800f, 360f, 1.15f, 64f, 296f),
            listOf("ar", 800f, 360f, 1.15f, 67f, 293f),
            listOf("bn", 800f, 360f, 1.15f, 47f, 314f),
        )
        for (case in cases) inLanguage(case[0] as String) {
            val (tag, width, height, fontScale, top) = case
            val bottom = case[5]
            runComposeUiTest {
                val (title, link) = noLocation(width as Float, height as Float, fontScale as Float)
                val what = "$tag ${width}x$height at ${fontScale}x"
                near(top as Float, textBounds(title).top, "$what: the title's top")
                near(bottom as Float, onNode(hasText(link)).getUnclippedBoundsInRoot().bottom, "$what: the link's bottom")
                if (fontScale == 1f) assertEquals(0, scrollNodes().size, "$what: a scroll at the default size")
            }
        }
    }

    /** Sideways at twice the size the link falls off the screen today; now the screen scrolls to it. */
    @Test
    fun noLocationScrollsToItsLinkAtTwiceTheSizeSideways() {
        for (tag in listOf("en", "ar", "bn", "fr")) inLanguage(tag) {
            runComposeUiTest {
                val (title, link) = noLocation(800f, 360f, 2f)
                assertTrue(textBounds(title).top >= 0.dp, "$tag: the title starts above the screen")
                onNode(hasText(link)).performScrollTo().assertIsDisplayed()
                val box = onNode(hasText(link)).getUnclippedBoundsInRoot()
                assertTrue(box.top >= 0.dp && box.bottom <= 360.dp && box.bottom - box.top >= 44.dp, "$tag: the link is at ${box.shown()}")
            }
        }
    }

    // --- Prayer, sideways -----------------------------------------------------------------------

    /** The countdown ring: the left pane's described node with no click (the two glyph buttons have one). */
    private val ring = SemanticsMatcher.keyIsDefined(SemanticsProperties.ContentDescription) and !hasClickAction() and
        SemanticsMatcher("in the ring's pane") { it.boundsInRoot.right <= it.layoutInfo.density.density * 400f }

    /**
     * At the default size the ring is where it was and only the timeline pane scrolls, as today; at
     * 115 % and 130 %, where the ring's pane still fits, the ring is where it was at that size.
     */
    @Test
    fun prayerSidewaysTheRingIsWhereItWasWhereItFits() {
        // (interface, scale, the ring's box), read on the code before the change.
        val cases = listOf(
            listOf("en", 1f, rect(102f, 131f, 298f, 327f)),
            listOf("ar", 1f, rect(102f, 130f, 298f, 326f)),
            listOf("en", 1.15f, rect(102f, 132f, 298f, 328f)),
            listOf("en", 1.3f, rect(102f, 147f, 298f, 343f)),
            listOf("ar", 1.3f, rect(102f, 143f, 298f, 339f)),
        )
        for ((tag, fontScale, box) in cases) inLanguage(tag as String) {
            runComposeUiTest {
                scene(fontScale as Float) { Home(readyHome(), WatchCardUi.Hidden, width = 800.dp, height = 360.dp) }
                assertAt(box as DpRect, onNode(ring, useUnmergedTree = true).getUnclippedBoundsInRoot(), "$tag at ${fontScale}x: the ring")
                if (fontScale == 1f) {
                    val scrolls = scrollNodes()
                    assertEquals(1, scrolls.size, "$tag: the scrolls at the default size")
                    assertTrue(scrolls.single().boundsInRoot.left >= 400f * density.density, "$tag: the one scroll is not the timeline's")
                }
            }
        }
    }

    /** At twice the size the ring is cut at the pane's foot today; now the ring's pane scrolls to it. */
    @Test
    fun prayerSidewaysTheRingPaneScrollsAtTwiceTheSize() {
        for (tag in listOf("en", "ar")) inLanguage(tag) {
            runComposeUiTest {
                scene(2f) { Home(readyHome(), WatchCardUi.Hidden, width = 800.dp, height = 360.dp) }
                assertTrue(textBounds("Cape Town").top >= 0.dp, "$tag: the city starts above the screen")
                onNode(ring, useUnmergedTree = true).performScrollTo()
                val box = onNode(ring, useUnmergedTree = true).getUnclippedBoundsInRoot()
                assertTrue(box.top >= 0.dp && box.bottom <= 360.dp, "$tag: the ring is at ${box.shown()}")
                near(196f, box.bottom - box.top, "$tag: the ring's height")
            }
        }
    }

    // --- Surah | Juz | Bookmarks ----------------------------------------------------------------

    /**
     * The Quran tab's switch in its 328 dp (a 360 dp phone less the gutters) at twice the size, in
     * every interface: no label is cut at its foot or runs past the switch's end. It already holds
     * (d79afde5 and the 1.8.0 type); a regression test.
     */
    @Test
    fun theQuranSwitchKeepsItsThreeLabelsWholeAtTwiceTheSize() {
        for (tag in listOf("en", "fr", "tr", "id", "ms", "ar", "ur", "fa", "bn", "hi")) inLanguage(tag) {
            runComposeUiTest {
                val tabs = runBlocking { listOf(getString(Res.string.quran_tab_surah), getString(Res.string.quran_tab_juz), getString(Res.string.quran_tab_bookmarks)) }
                scene(2f) { Box(Modifier.width(328.dp)) { Box(Modifier.testTag(SWITCH)) { TaqwaSegmented(tabs, 0, {}) } } }
                val switch = onNodeWithTag(SWITCH).getUnclippedBoundsInRoot()
                for (label in tabs) {
                    // Words may break here: Arabic, Urdu and Bengali keep the 1.7.0 size at every
                    // text size, as Persian and Hindi do, and at twice it "المحفوظات" takes two
                    // lines (TaqwaSegmentedTest).
                    assertWholeIn(label, 3, "$tag", wholeWords = false)
                    assertTrue(textBounds(label).right <= switch.right, "$tag: \"$label\" runs past the switch's end")
                }
            }
        }
    }
}

private const val HEADER = "header"
private const val ROW = "row"
private const val PARTS = "parts"
private const val SURFACE = "surface"
private const val SWITCH = "switch"

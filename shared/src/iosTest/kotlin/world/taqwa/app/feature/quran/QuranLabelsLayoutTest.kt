package world.taqwa.app.feature.quran

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.getString
import world.taqwa.app.design.LightColors
import world.taqwa.app.design.TaqwaThemeBody
import world.taqwa.app.design.contentWidth
import world.taqwa.app.feature.prayer.inLanguage
import world.taqwa.app.feature.recitation.HeaderState
import world.taqwa.app.feature.settings.SettingsGutter
import world.taqwa.app.i18n.EnglishPlatformFormat
import world.taqwa.app.i18n.LocalPlatformFormat
import world.taqwa.app.quran.ReadingMode
import world.taqwa.app.quran.ReadingSettings
import world.taqwa.app.quran.Revelation
import world.taqwa.app.quran.SearchHit
import world.taqwa.app.quran.Surah
import world.taqwa.app.resources.Res
import world.taqwa.app.resources.quran_tab_surah
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The Quran screens and the reader at the default text size, laid out and coloured as they were
 * before accessibility round 2 named their controls (spec §5, "Semantics only"): the search field's
 * own box and its placeholder's ink and colour, in a Latin, an Arabic and a Bengali interface and
 * right to left; the filter item and the rows under it on the Quran root; the reader header's four
 * buttons; and the Arabic size slider under its caption row. The numbers were read from the code
 * as it was before the words were added, in the simulator harness's own window.
 */
@OptIn(ExperimentalTestApi::class)
class QuranLabelsLayoutTest {

    private val baqarah = Surah(2, "البقرة", "Al-Baqarah", "The Cow", Revelation.MADANI, 286, 2, 1)
    private val translation = "Allah - there is no deity except Him, the Ever-Living, the Sustainer of existence."

    @Composable
    private fun Scene(direction: LayoutDirection = LayoutDirection.Ltr, content: @Composable () -> Unit) {
        val density = LocalDensity.current
        // Not TaqwaTheme: its system-bar effect crashes the simulator test process.
        TaqwaThemeBody(dark = false) {
            CompositionLocalProvider(
                LocalDensity provides Density(density.density, 1f),
                LocalLayoutDirection provides direction,
                LocalPlatformFormat provides EnglishPlatformFormat,
                content = content,
            )
        }
    }

    private fun rect(left: Float, top: Float, right: Float, bottom: Float) = DpRect(left.dp, top.dp, right.dp, bottom.dp)

    /** Compose's own tolerance for a bounds assertion: half a dp, under a pixel at any density. */
    private fun assertSame(expected: List<DpRect>, actual: List<DpRect>, scene: String) {
        val shown = actual.joinToString(",\n") { "rect(${it.left.value}f, ${it.top.value}f, ${it.right.value}f, ${it.bottom.value}f)" }
        assertEquals(expected.size, actual.size, "$scene: boxes\n$shown")
        for (i in expected.indices) {
            val e = expected[i]
            val a = actual[i]
            val same = listOf(e.left to a.left, e.top to a.top, e.right to a.right, e.bottom to a.bottom)
                .all { (x, y) -> abs(x.value - y.value) <= 0.5f }
            assertTrue(same, "$scene: box $i is at $a, not $e\n$shown")
        }
    }

    /**
     * The search field alone, as the filter item draws it in a 360 dp window, and what it drew: the
     * field's box (the node a screen reader and a finger reach), the item's, and the box around the
     * placeholder's ink inside the field's line (every pixel that is not the field's surface between
     * its magnifier and its far padding, inside its border), with whether the placeholder's own colour
     * is among those pixels.
     */
    private fun ComposeUiTest.field(direction: LayoutDirection): Pair<List<DpRect>, Boolean> {
        setContent {
            Scene(direction) {
                Box(Modifier.width(360.dp)) {
                    Box(Modifier.testTag(ITEM).contentWidth().padding(horizontal = SettingsGutter)) {
                        QuranSearchField(TextFieldValue(""), {})
                    }
                }
            }
        }
        waitForIdle()
        val field = onNode(hasSetTextAction(), useUnmergedTree = true).getUnclippedBoundsInRoot()
        val item = onNodeWithTag(ITEM).getUnclippedBoundsInRoot()
        val px = density.density
        val pixels = onNodeWithTag(ITEM).captureToImage().toPixelMap()
        var left = Int.MAX_VALUE
        var top = Int.MAX_VALUE
        var right = Int.MIN_VALUE
        var bottom = Int.MIN_VALUE
        var tertiary = false
        for (y in ((item.top.value + 2f) * px).toInt() until ((item.bottom.value - 2f) * px).toInt()) {
            for (x in (field.left.value * px).toInt() until (field.right.value * px).toInt()) {
                val colour = pixels[x, y]
                if (colour == LightColors.surface) continue
                if (colour == LightColors.textTertiary) tertiary = true
                left = minOf(left, x)
                top = minOf(top, y)
                right = maxOf(right, x + 1)
                bottom = maxOf(bottom, y + 1)
            }
        }
        val ink = rect(left / px, top / px, right / px, bottom / px)
        return listOf(field, item, ink) to tertiary
    }

    @Test
    fun theSearchFieldAndItsPlaceholderKeepTheirPlaceInEnglish() = inLanguage("en") {
        runComposeUiTest {
            val (boxes, tertiary) = field(LayoutDirection.Ltr)
            assertSame(englishField, boxes, "English")
            assertTrue(tertiary, "the placeholder is drawn in the tertiary text colour")
        }
    }

    @Test
    fun theSearchFieldAndItsPlaceholderKeepTheirPlaceInArabic() = inLanguage("ar") {
        runComposeUiTest {
            val (boxes, tertiary) = field(LayoutDirection.Rtl)
            assertSame(arabicField, boxes, "Arabic, right to left")
            assertTrue(tertiary, "the placeholder is drawn in the tertiary text colour")
        }
    }

    /** Bengali's placeholder is taller than the field's own line (21 dp against 16): the line's box is still the field's. */
    @Test
    fun theSearchFieldAndItsPlaceholderKeepTheirPlaceInBengali() = inLanguage("bn") {
        runComposeUiTest {
            val (boxes, tertiary) = field(LayoutDirection.Ltr)
            assertSame(bengaliField, boxes, "Bengali")
            assertTrue(tertiary, "the placeholder is drawn in the tertiary text colour")
        }
    }

    private fun ComposeUiTest.root(search: SearchState, query: String) {
        setContent {
            Scene {
                Box(Modifier.size(400.dp, 760.dp)) {
                    QuranRootScreen(
                        state = QuranRootUiState.Ready(
                            surahs = listOf(baqarah), juzs = emptyList(), continueCard = null, filter = query,
                            tab = RootTab.SURAH, mode = ReadingMode.TRANSLATION, search = search, translationId = "en.sahih",
                        ),
                        query = TextFieldValue(query, TextRange(query.length)),
                        onQueryChange = {}, onTabChange = {}, pageFor = { _, _ -> 1 },
                        onOpenReader = { _, _ -> }, onOpenMushaf = {}, onRemoveBookmark = { _, _ -> },
                    )
                }
            }
        }
        waitForIdle()
    }

    /** The field, then the item under the filter: the Surah | Juz | Bookmarks switch's first option. */
    @Test
    fun theFilterKeepsItsPlaceAboveTheSwitch() = inLanguage("en") {
        runComposeUiTest {
            root(SearchState.Idle, "")
            val field = onNode(hasSetTextAction(), useUnmergedTree = true).getUnclippedBoundsInRoot()
            val surahTab = onNode(hasText(getString(Res.string.quran_tab_surah))).getUnclippedBoundsInRoot()
            assertSame(rootIdle, listOf(field, surahTab), "the Quran root")
        }
    }

    /** The field, then the first ayah result, whose reference line now speaks in words. */
    @Test
    fun theFilterKeepsItsPlaceAboveTheResults() = inLanguage("en") {
        runComposeUiTest {
            root(SearchState.Results(listOf(SearchHit(2, 255, "ٱللَّهُ لَآ إِلَٰهَ إِلَّا هُوَ", translation)), capped = false, query = "living"), "living")
            val field = onNode(hasSetTextAction(), useUnmergedTree = true).getUnclippedBoundsInRoot()
            val hit = onNode(hasClickAction() and hasText(translation, substring = true)).getUnclippedBoundsInRoot()
            assertSame(rootResults, listOf(field, hit), "the Quran root with a result")
        }
    }

    /** The back chevron, the Mushaf switch, "Aa" and the recitation button, start to end. */
    @Test
    fun theHeaderButtonsKeepTheirBoxes() = inLanguage("en") {
        for (mushaf in listOf(false, true)) for (recitation in listOf(HeaderState.Idle, HeaderState.Downloading(0.4f))) {
            runComposeUiTest {
                setContent {
                    Scene {
                        Box(Modifier.width(360.dp)) {
                            ReaderHeader("Al-Fatihah", "Juz 1 · Page 1", mushaf, {}, {}, {}, recitation, {})
                        }
                    }
                }
                waitForIdle()
                val clickable = onAllNodes(hasClickAction())
                val boxes = clickable.fetchSemanticsNodes().indices.map { clickable[it].getUnclippedBoundsInRoot() }
                    .sortedBy { it.left.value }
                assertSame(header, boxes, "the header, Mushaf $mushaf, $recitation")
            }
        }
    }

    /** The slider under its caption row: the row's height is what puts the slider where it is. */
    @Test
    fun theSizeSliderKeepsItsBoxUnderItsCaption() = inLanguage("en") {
        runComposeUiTest {
            setContent {
                Scene {
                    Box(Modifier.width(360.dp)) {
                        ReadingSizeSlider(ReadingSettings(arabicSizeSp = 28), enabled = true, onChange = {})
                    }
                }
            }
            waitForIdle()
            val slider = onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress)).getUnclippedBoundsInRoot()
            assertSame(sizeSlider, listOf(slider), "the size slider")
        }
    }

    // The field's box, the item's, and the placeholder's ink.
    private val englishField = listOf(
        rect(64f, 13f, 322f, 32f),
        rect(0f, 0f, 360f, 44f),
        rect(64f, 17f, 176f, 29f),
    )
    private val arabicField = listOf(
        rect(38f, 14f, 296f, 30f),
        rect(0f, 0f, 360f, 44f),
        rect(213f, 16f, 295f, 32f),
    )
    private val bengaliField = listOf(
        rect(64f, 12f, 322f, 28f),
        rect(0f, 0f, 360f, 44f),
        rect(64f, 13f, 149f, 31f),
    )

    // The field, then the switch's first option or the first result.
    private val rootIdle = listOf(
        rect(64f, 90f, 362f, 109f),
        rect(24f, 133f, 95f, 177f),
    )
    private val rootResults = listOf(
        rect(64f, 90f, 362f, 109f),
        rect(24f, 174f, 376f, 275f),
    )

    // The back chevron, the Mushaf switch, "Aa" and the recitation button.
    private val header = listOf(
        rect(16f, 10f, 60f, 54f),
        rect(196f, 4f, 244f, 52f),
        rect(250f, 4f, 298f, 52f),
        rect(304f, 4f, 352f, 52f),
    )

    // The slider's node reaches 10 dp past the row on each side: its touch target.
    private val sizeSlider = listOf(rect(-10f, 66f, 370f, 86f))

    private companion object {
        const val ITEM = "item"
    }
}

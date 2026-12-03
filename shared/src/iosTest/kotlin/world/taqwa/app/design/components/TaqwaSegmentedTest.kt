package world.taqwa.app.design.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import world.taqwa.app.design.LightColors
import world.taqwa.app.design.LocalTaqwaColors
import world.taqwa.app.design.TaqwaThemeBody
import world.taqwa.app.feature.prayer.inLanguage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The pill switch the Quran root, the reader's sheet and the adhkar screen share. It is 44 dp at
 * the default text size — the size every screen was drawn at — and grows only when its labels
 * need it, as at a 200 % font, where a fixed 44 dp cut them off at the bottom.
 *
 * Both scenes give it a bounded height with room to spare, as the adhkar column does: the switch
 * must take its labels' height and not the room's.
 */
@OptIn(ExperimentalTestApi::class)
class TaqwaSegmentedTest {

    @Composable
    private fun Scene(fontScale: Float) {
        val density = LocalDensity.current
        CompositionLocalProvider(
            LocalTaqwaColors provides LightColors,
            LocalDensity provides Density(density.density, fontScale),
        ) {
            // Material's own typography, as the app's theme hands it down: its bodyLarge line height
            // (24 sp) is what each label inherits under its 12 sp size.
            MaterialTheme {
                Box(Modifier.height(300.dp)) {
                    Box(Modifier.testTag(SWITCH)) {
                        TaqwaSegmented(listOf("Morning", "Evening"), selectedIndex = 0, onSelect = {})
                    }
                }
            }
        }
    }

    @Test
    fun theSwitchIsFortyFourDpAtTheDefaultTextSizeWhateverRoomItIsGiven() = runComposeUiTest {
        setContent { Scene(fontScale = 1f) }
        onNodeWithTag(SWITCH).assertHeightIsEqualTo(44.dp)
        assertFalse(layoutOf("Morning").didOverflowHeight)
    }

    @Test
    fun theSwitchGrowsToItsLabelsAtTwiceTheTextSize() = runComposeUiTest {
        setContent { Scene(fontScale = 2f) }
        val height = onNodeWithTag(SWITCH).getUnclippedBoundsInRoot().let { it.bottom - it.top }
        assertTrue(height > 44.dp, "the switch is $height tall")
        assertTrue(height < 300.dp, "the switch filled the room it was given")
        assertFalse(layoutOf("Morning").didOverflowHeight)
        assertFalse(layoutOf("Evening").didOverflowHeight)
    }

    /**
     * The Quran tab's Surah · Juz · Bookmarks switch as the tab draws it: a 360 dp phone, the
     * settings gutter each side, under the app's theme (Manrope).
     */
    @Composable
    private fun QuranTabs(fontScale: Float, tabs: List<String> = QURAN_TABS, width: Dp = 360.dp) {
        val density = LocalDensity.current
        TaqwaThemeBody(dark = false) {
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                Box(Modifier.width(width).padding(horizontal = 24.dp)) {
                    TaqwaSegmented(tabs, selectedIndex = 0, onSelect = {})
                }
            }
        }
    }

    /**
     * At twice the text size "Bookmarks" broke inside the word in 1.7.0, whatever the font: the
     * three labels at 24 sp are wider than the phone. A line of a label may end only at a space
     * or at the label's end, at every text size; at the default size the labels are 12 sp, as
     * they always were.
     */
    @Test
    fun segmentLabelsNeverBreakInsideAWord() = inLanguage("en") {
        val broken = mutableListOf<String>()
        for (fontScale in listOf(1f, 1.3f, 2f)) {
            runComposeUiTest {
                setContent { QuranTabs(fontScale) }
                waitForIdle()
                for (label in QURAN_TABS) {
                    val layout = layoutOf(label)
                    if (fontScale == 1f) assertEquals(12.sp, layout.layoutInput.style.fontSize, "\"$label\" at the default size")
                    for (line in 0 until layout.lineCount) {
                        val end = layout.getLineEnd(line)
                        if (end < label.length && !label[end - 1].isWhitespace()) {
                            broken += "at ${fontScale}x \"$label\" breaks after \"${label.substring(0, end)}\""
                        }
                    }
                }
            }
        }
        assertTrue(broken.isEmpty(), broken.joinToString("\n"))
    }

    /**
     * Arabic, Urdu and Bengali interfaces keep the labels at 12 sp at every text size, as 1.7.0
     * drew them (spec rule 2: identical to the pixel), even where a word then breaks: the switch is
     * also drawn 200 dp wide, where at twice the size the Latin-script sizing would shrink them.
     */
    @Test
    fun anArabicUrduOrBengaliInterfaceKeepsTheLabelsAtTwelveSp() {
        val resized = mutableListOf<String>()
        for ((tag, tabs) in NON_LATIN_TABS) inLanguage(tag) {
            for (width in listOf(360.dp, 200.dp)) for (fontScale in listOf(1f, 1.3f, 2f)) {
                runComposeUiTest {
                    setContent { QuranTabs(fontScale, tabs, width) }
                    waitForIdle()
                    for (label in tabs) {
                        val size = layoutOf(label).layoutInput.style.fontSize
                        if (size != 12.sp) resized += "$tag $width at ${fontScale}x: \"$label\" is $size"
                    }
                }
            }
        }
        assertTrue(resized.isEmpty(), resized.joinToString("\n"))
    }

    // The checks read the height overflow, not `hasVisualOverflow`: a centred label's paragraph is
    // laid out across the whole width it may take, so it always "overflows" sideways.
    private fun ComposeUiTest.layoutOf(label: String): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        onNodeWithText(label, useUnmergedTree = true).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        return layouts.single()
    }
}

private const val SWITCH = "switch"

private val QURAN_TABS = listOf("Surah", "Juz", "Bookmarks")

/** The Quran tab's three labels in each interface that keeps the OS face. */
private val NON_LATIN_TABS = listOf(
    "ar" to listOf("السور", "الأجزاء", "المحفوظات"),
    "ur" to listOf("سورتیں", "پارے", "محفوظات"),
    "bn" to listOf("সূরা", "পারা", "বুকমার্ক"),
)

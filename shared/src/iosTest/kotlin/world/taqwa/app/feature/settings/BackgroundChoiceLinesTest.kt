package world.taqwa.app.feature.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import world.taqwa.app.design.TaqwaText
import world.taqwa.app.design.TaqwaThemeBody
import world.taqwa.app.domain.WidgetBackground
import world.taqwa.app.feature.prayer.inLanguage
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The widget background picker on the iPhone's own text engine: in none of the ten languages, on no
 * iPhone's width and at no text size up to past the largest does a label take three lines. On Android
 * at twice the size Urdu's «نظام کے مطابق» took a line for each of its three words in a row of four
 * (WP7-e2, the emulator at 384 dp, 18 Dec 2026), and here it did too at Apple's largest size. The
 * real picker is drawn as Settings › Widgets draws it on a phone that wide. CMP draws Apple's largest
 * accessibility size at 1.8; 2.0, Android's largest, is the same layout's too.
 *
 * And at the default text size the four stay in one row, in every language on every width, as they
 * did before: a first fix that judged a label's lines by its height moved Urdu's into two rows of two
 * on 320 pt there, though no label had taken three lines (on the iPhone a label's lines are not one
 * height each). The run prints the rows and lines in each language at each width and size.
 *
 * A label's lines are counted as the picker's text lays it out, at its width in its option: a
 * [TextMeasurer] in the label's style, as the picker counts them. The text's own semantics are laid
 * out again from its style unresolved, and for Urdu they put a line's end a few pixels from the drawn
 * one, both ways: the three-word label on one line in a cell too narrow for it, «تاریک» on two at
 * exactly its own width (WP7-e2, 402 pt at 1.8).
 */
@OptIn(ExperimentalTestApi::class)
class BackgroundChoiceLinesTest {

    @Test
    fun noBackgroundLabelTakesThreeLinesAndTheDefaultSizeKeepsOneRow() {
        val three = mutableListOf<String>()
        val split = mutableListOf<String>()
        val table = mutableListOf<String>()
        var seen = 0
        for (tag in TAGS) inLanguage(tag) {
            for (width in WIDTHS) for (fontScale in SCALES) {
                runComposeUiTest {
                    lateinit var labels: Labels
                    setContent {
                        val density = LocalDensity.current
                        TaqwaThemeBody(dark = false) {
                            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                                labels = Labels(
                                    texts = WidgetBackground.entries.map { widgetBackgroundTitle(it) },
                                    style = TaqwaText.caption.copy(fontWeight = FontWeight.SemiBold),
                                    measurer = rememberTextMeasurer(),
                                    density = LocalDensity.current,
                                    direction = LocalLayoutDirection.current,
                                )
                                Box(Modifier.width(width.dp)) { BackgroundChoice(WidgetBackground.FOLLOW_THEME, onPick = {}) }
                            }
                        }
                    }
                    waitForIdle()
                    val cells = cellWidths()
                    val lines = labels.texts.indices.map { labels.linesAt(it, cells[it]) }
                    val rows = rows()
                    seen += lines.size
                    labels.texts.zip(lines).filter { (_, n) -> n > 2 }.forEach { (label, n) ->
                        three += "$tag on $width pt at ${fontScale}x: \"$label\" takes $n lines"
                    }
                    if (fontScale == 1f && rows != 1) split += "$tag on $width pt: $rows rows"
                    table += "$tag $width pt at ${fontScale}x: $rows row(s), lines $lines"
                }
            }
        }
        println("The background picker on the iPhone:\n" + table.joinToString("\n"))
        assertEquals(TAGS.size * WIDTHS.size * SCALES.size * WidgetBackground.entries.size, seen, "labels drawn")
        // Both lists at once, so a failure shows each.
        assertEquals(
            emptyList<String>() to emptyList(),
            three.toList() to split.toList(),
            "labels on three lines or more, and the four out of one row at the default text size",
        )
    }

    /** The picker's labels and how its text lays them out. */
    private class Labels(
        val texts: List<String>,
        val style: TextStyle,
        val measurer: TextMeasurer,
        val density: Density,
        val direction: LayoutDirection,
    ) {
        /** Label [i]'s lines in an option [cell] px wide, less the option's 3 dp inset and 8 dp padding each side. */
        fun linesAt(i: Int, cell: Int): Int {
            val beside = with(density) { 2 * (3.dp.roundToPx() + 8.dp.roundToPx()) }
            val room = Constraints(maxWidth = cell - beside)
            return measurer.measure(texts[i], style, constraints = room, density = density, layoutDirection = direction).lineCount
        }
    }

    private fun ComposeUiTest.options() =
        onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)).fetchSemanticsNodes()

    /** Each option's width in px, in the options' order. */
    private fun ComposeUiTest.cellWidths(): List<Int> = options().map { it.size.width }

    /** How many rows the picker's options fill: their tops. */
    private fun ComposeUiTest.rows(): Int = options().map { it.boundsInRoot.top }.distinct().size
}

/** The ten languages (values-in is values-id's twin, for Android). */
private val TAGS = listOf("ar", "en", "fr", "tr", "id", "ur", "bn", "fa", "ms", "hi")

/** iPhones held upright, in points: the SE at Display Zoom, the SE and mini, up to the Pro Max. */
private val WIDTHS = listOf(320, 375, 390, 393, 402, 414, 428, 430, 440)

/** From the default size to past the largest. */
private val SCALES = listOf(1f, 1.2f, 1.4f, 1.6f, 1.8f, 2f)

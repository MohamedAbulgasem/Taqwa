package world.taqwa.app.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import world.taqwa.app.design.LocalTaqwaColors
import world.taqwa.app.i18n.isLatinScriptUi

/**
 * A two-or-more-way pill switch (spec §2.1 point 3, reused by the reading-settings sheet's
 * Translation | Mushaf switch): a hairline pill on the surface colour, the selected option filled
 * with the accent. The selected label uses `colors.background` rather than a literal white — the
 * same choice the prayer-times method switch already makes — so it stays legible against the
 * accent in both themes rather than only in light mode.
 *
 * 44 dp tall, and taller only when a label needs it — a 200 % font, or a label that wraps — so
 * the text is never cut. The height is the tallest label's own (`IntrinsicSize.Min`) with 44 dp as
 * the floor, never "as tall as allowed": the adhkar screen hands the switch a bounded height, and
 * the options' `fillMaxHeight` would stretch a pill sized only by a minimum to fill it.
 *
 * At a larger text size the labels are drawn as large as they can be without a word breaking
 * inside itself, never smaller than the default size draws them ([labelSize]): at twice the size
 * the Quran tab's "Bookmarks" broke after "Bookm" on a 360 dp phone. The width it reads comes from
 * [BoxWithConstraints], so nothing above the switch may ask it for its intrinsic size.
 */
@Composable
fun TaqwaSegmented(options: List<String>, selectedIndex: Int, onSelect: (Int) -> Unit) {
    BoxWithConstraints {
        val labelSize = labelSize(options, if (constraints.hasBoundedWidth) constraints.maxWidth else Constraints.Infinity)
        Options(options, selectedIndex, onSelect, labelSize)
    }
}

@Composable
private fun Options(options: List<String>, selectedIndex: Int, onSelect: (Int) -> Unit, labelSize: TextUnit) {
    val colors = LocalTaqwaColors.current
    Row(
        Modifier
            .heightIn(min = 44.dp)
            .height(IntrinsicSize.Min)
            .clip(RoundedCornerShape(percent = 50))
            .background(colors.surface)
            .border(1.dp, colors.hairline, RoundedCornerShape(percent = 50))
            .selectableGroup(),
    ) {
        options.forEachIndexed { index, label ->
            val selected = index == selectedIndex
            // The selectable takes the full 44 dp; only the drawn pill is inset by 3 dp. Putting
            // the inset on the Row instead would leave each option a 38 dp target.
            Box(
                Modifier
                    .fillMaxHeight()
                    .selectable(
                        selected = selected,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Tab,
                        onClick = { onSelect(index) },
                    )
                    .padding(PillInset)
                    .clip(RoundedCornerShape(percent = 50))
                    .background(if (selected) colors.accent else colors.surface)
                    .padding(horizontal = LabelPadding),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    fontSize = labelSize,
                    fontWeight = FontWeight.SemiBold,
                    color = if (selected) colors.background else colors.textSecondary,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/** The drawn pill's inset inside each option's 44 dp target. */
private val PillInset = 3.dp

/** Room each side of a label inside its pill. */
private val LabelPadding = 14.dp

/** The labels' size at the default text size. */
private val LabelSize = 12.sp

/** How finely [labelSize] looks between the default size and the size asked for. */
private const val SizeSteps = 24

/**
 * The size the labels are drawn at in [maxWidth] px. [LabelSize] at the default text size, which
 * draws them exactly as they always were. At a larger one, the largest size, down to the one the
 * default size draws on screen, at which no line of any label ends inside a word, with the labels
 * measured as the switch's `Row` lays them out: in order, each in the width the ones before it
 * leave. Where even that size breaks a word (a switch narrower than its labels at the default
 * size), it is drawn at that size, as before.
 *
 * Only a Latin-script interface resizes them. Arabic, Urdu and Bengali keep [LabelSize] at every
 * text size, exactly as 1.7.0 drew them (spec rule 2: those screens stay identical to the pixel).
 */
@Composable
private fun labelSize(options: List<String>, maxWidth: Int): TextUnit {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val style = LocalTextStyle.current.copy(fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
    val floor = 1f / density.fontScale
    if (floor >= 1f || maxWidth == Constraints.Infinity || !isLatinScriptUi()) return LabelSize
    return remember(options, maxWidth, density, style, measurer) {
        val padding = with(density) { PillInset.roundToPx() * 2 + LabelPadding.roundToPx() * 2 }
        fun wholeWords(size: TextUnit): Boolean {
            var left = maxWidth
            return options.all { label ->
                val room = left - padding
                if (room <= 0) return@all false
                val layout = measurer.measure(label, style.copy(fontSize = size), constraints = Constraints(maxWidth = room))
                left -= layout.size.width + padding
                (0 until layout.lineCount).all { line ->
                    val end = layout.getLineEnd(line)
                    end >= label.length || label[end - 1].isWhitespace()
                }
            }
        }
        fun size(step: Int) = LabelSize * (1f - (1f - floor) * step / SizeSteps)
        // The fewest steps down from the size asked for at which every word is whole; a larger
        // size only ever needs more room, so the search halves.
        var low = 0
        var high = SizeSteps
        while (low < high) {
            val mid = (low + high) / 2
            if (wholeWords(size(mid))) high = mid else low = mid + 1
        }
        size(low)
    }
}

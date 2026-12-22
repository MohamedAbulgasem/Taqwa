package world.taqwa.app.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import world.taqwa.app.design.LocalTaqwaColors
import world.taqwa.app.design.MixedScriptText
import world.taqwa.app.design.TaqwaText
import world.taqwa.app.design.focusedStateChangesAreSpoken
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
fun TaqwaCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val colors = LocalTaqwaColors.current
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(colors.surface)
            .border(1.dp, colors.hairline, RoundedCornerShape(18.dp)),
        content = content,
    )
}

@Composable
fun CardDivider() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(LocalTaqwaColors.current.hairline))
}

private const val LABEL_ID = "label"
private const val VALUE_ID = "value"
private const val TRAILING_ID = "trailing"

/**
 * One of [TaqwaRow]'s texts: a plain `Text`, exactly as before, or, for a row of [mixedScript]
 * texts, a [MixedScriptText].
 */
@Composable
private fun RowText(
    text: String,
    mixedScript: Boolean,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    textAlign: TextAlign? = null,
) {
    if (mixedScript) {
        MixedScriptText(text, style, modifier, color, textAlign = textAlign, overflow = overflow, maxLines = maxLines)
    } else {
        Text(text, modifier, color, style = style, maxLines = maxLines, overflow = overflow, textAlign = textAlign)
    }
}

/** Space between the label block and whatever sits to its end side. */
private val RowGap = 12.dp

/**
 * Air between a row's label and the line under it. They used to sit on each other's line boxes,
 * which reads as one cramped block at the label's weight; shared with [AudioOptionRow]-style rows
 * so every two-line row in the app breathes the same.
 */
val RowSubtitleGap = 4.dp

/**
 * When the label and the value cannot both fit on one line, the label keeps at least this share of
 * the row and the value ellipsises in what is left. The label is the row's identity; the value is
 * detail the next screen will repeat in full.
 */
private const val LABEL_MIN_SHARE = 0.6f

/**
 * From this text size a value that the old measuring would cut on its label's line goes under it,
 * whole, as a [TaqwaRow]'s `wholeValue` does (accessibility round 2, spec §7): the audit's own
 * threshold, "At 150% and above, put the value on its own line under the label" (owner's answer 10).
 * A value that keeps its whole width beside a label that only wraps stays beside it, as below this
 * size: nothing of it is cut. Not from 101 %: the same trigger is already true at 100 % for a value
 * cut by design ([LABEL_MIN_SHARE], the calculation method's on a narrow phone), and a row cannot tell
 * that cut from one large text makes, so below this the old measuring runs unchanged, ellipsis and all.
 */
private const val VALUE_OWN_LINE_FROM_SCALE = 1.5f

/**
 * [subtitle] is for a caveat the row itself cannot express, a known limitation of the option,
 * not a restatement of it. Left null, the row is exactly as it was.
 *
 * Measured by hand rather than with a weighted `Row` because weights split the width before
 * anyone has asked what the children need. Two `weight(1f)` slots gave the label at most half the
 * row, so "Choose a city instead" wrapped onto two lines beside an empty end slot and "Use the
 * system widget material." broke under a lone check mark. Here the label is measured at its
 * natural width first, the value takes the remainder, and only a genuinely long pair shares the
 * line, with the label winning the larger part.
 */
@Composable
fun TaqwaRow(
    label: String,
    value: String? = null,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null,
    /**
     * True for a row that *is* an option (a check mark moves to it when tapped). Those rows do
     * not ripple: the check arriving is the feedback, and a grey wash sweeping across the row a
     * beat later reads as a second, unrelated event. Navigation rows keep the ripple, because
     * nothing else acknowledges the tap before the next screen arrives.
     */
    selectable: Boolean = false,
    /**
     * False for a row whose tap is acknowledged by something else on the same screen (a list
     * expanding beneath it, a sheet section changing) rather than by a new screen or a check
     * mark. Independent of [selectable], which says what the row *is*; this says only how it
     * responds.
     */
    ripple: Boolean = true,
    trailing: @Composable (() -> Unit)? = null,
    /**
     * A switch at the row's end. Drawn and touched exactly as `trailing = { TaqwaToggle(…) }` was —
     * only the switch itself takes a tap — but *spoken* as one thing: the row is a single switch
     * node carrying the label, the on/off state and a double-tap that flips it, where a screen
     * reader used to meet the label and then a nameless 48 dp button.
     */
    toggle: RowToggle? = null,
    /**
     * An option row's selected state. Set, the row is a radio button in the group its card declares
     * with `Modifier.selectableGroup()`, so a screen reader says which option is chosen and how many
     * there are; the drawn check mark is unchanged. Leave null for navigation rows.
     */
    selected: Boolean? = null,
    /**
     * Given, the [subtitle] sits in a [SettingsReveal] and shows only while this is true (and the
     * subtitle is not null): a line that depends on a switch. Null, the row is as it always was.
     */
    revealSubtitle: Boolean? = null,
    /**
     * True for a [value] that has to be read whole (the Prayer times row's timetable, which the row
     * exists to name): one that cannot sit beside the label on one line goes under it, at the row's
     * full width and on as many lines as it takes, instead of ending in an ellipsis. One that fits
     * is drawn beside the label exactly as it is when this is false. From the audit's 150 % text size
     * every value is whole, and goes under the label where beside it it would be cut
     * ([VALUE_OWN_LINE_FROM_SCALE]).
     */
    wholeValue: Boolean = false,
    /**
     * True for a row whose texts may be in any script whatever the interface's (a Quran
     * translation's name and translator, in their own language): under a Latin-script interface
     * the letters Manrope lacks draw in the system face ([MixedScriptText]). False, the row is
     * drawn exactly as before.
     */
    mixedScript: Boolean = false,
) {
    val colors = LocalTaqwaColors.current
    // The 1.8.0 rule for a value that must be read whole, extended to every value from the audit's
    // 150 % (spec §7, owner's answer 10): below it [wholeValue] alone decides, as before.
    val whole = wholeValue || LocalDensity.current.fontScale >= VALUE_OWN_LINE_FROM_SCALE
    val clickModifier = when {
        selected != null -> Modifier.selectable(
            selected = selected,
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            role = Role.RadioButton,
            onClick = onClick ?: {},
        )
        // A plain information row is one stop, "City, Tripoli", where it was two (audit sr-rows).
        // Semantics only; a clickable in its trailing slot stays a stop of its own, since a merge
        // stops at a descendant that merges itself. A toggle row already merges in toggleSemantics.
        onClick == null -> if (toggle == null) Modifier.semantics(mergeDescendants = true) {} else Modifier
        selectable || !ripple -> Modifier.clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = onClick,
        )
        else -> Modifier.clickable(onClick = onClick)
    }
    // Semantics only: the pointer input stays on the drawn switch, so nothing about touch changes.
    val toggleSemantics = if (toggle == null) {
        Modifier
    } else {
        Modifier.semantics(mergeDescendants = true) {
            role = Role.Switch
            if (toggle.busy != null) {
                // Neither on nor off until the answer, and nothing to double-tap. Android says "In progress" of the
                // range, in the phone's language; the iPhone says nothing of it, so there the words are the value.
                progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
                if (!focusedStateChangesAreSpoken) stateDescription = toggle.busy
                return@semantics
            }
            toggleableState = ToggleableState(toggle.checked)
            onClick {
                toggle.onCheckedChange(!toggle.checked)
                true
            }
        }
    }
    val trailingContent: (@Composable () -> Unit)? = if (toggle == null) {
        trailing
    } else {
        {
            // Hidden from semantics: the row speaks for it, and a second, nameless switch node
            // would put a screen reader's focus on an empty box.
            Box(Modifier.clearAndSetSemantics {}) { TaqwaToggle(toggle.checked, toggle.onCheckedChange, busy = toggle.busy != null) }
        }
    }
    Layout(
        content = {
            if (revealSubtitle != null) {
                Column(Modifier.layoutId(LABEL_ID)) {
                    RowText(label, mixedScript, TaqwaText.rowLabel, colors.textPrimary)
                    SettingsReveal(visible = revealSubtitle && subtitle != null) {
                        Column {
                            Spacer(Modifier.height(RowSubtitleGap))
                            RowText(subtitle.orEmpty(), mixedScript, TaqwaText.caption, colors.textTertiary)
                        }
                    }
                }
            } else if (subtitle == null) {
                RowText(label, mixedScript, TaqwaText.rowLabel, colors.textPrimary, Modifier.layoutId(LABEL_ID))
            } else {
                Column(Modifier.layoutId(LABEL_ID)) {
                    RowText(label, mixedScript, TaqwaText.rowLabel, colors.textPrimary)
                    Spacer(Modifier.height(RowSubtitleGap))
                    RowText(subtitle, mixedScript, TaqwaText.caption, colors.textTertiary)
                }
            }
            if (value != null) {
                RowText(
                    value,
                    mixedScript,
                    style = TaqwaText.caption,
                    color = colors.textSecondary,
                    // Whole, the value is measured beside the label only when it fits there on one
                    // line, where its alignment makes no difference; under the label it starts
                    // where the label does.
                    maxLines = if (whole) Int.MAX_VALUE else 1,
                    overflow = if (whole) TextOverflow.Clip else TextOverflow.Ellipsis,
                    textAlign = if (whole) TextAlign.Start else TextAlign.End,
                    modifier = Modifier.layoutId(VALUE_ID),
                )
            }
            if (trailingContent != null) {
                Box(Modifier.layoutId(TRAILING_ID)) { trailingContent() }
            }
        },
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .then(toggleSemantics)
            .then(clickModifier)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) { measurables, constraints ->
        val width = constraints.maxWidth
        val gap = RowGap.roundToPx()
        val loose = Constraints()

        val trailingPlaceable = measurables.firstOrNull { it.layoutId == TRAILING_ID }?.measure(loose)
        val trailingSpan = trailingPlaceable?.let { it.width + gap } ?: 0
        val available = max(width - trailingSpan, 0)

        val labelMeasurable = measurables.first { it.layoutId == LABEL_ID }
        val valueMeasurable = measurables.firstOrNull { it.layoutId == VALUE_ID }
        val labelWanted = labelMeasurable.maxIntrinsicWidth(Constraints.Infinity)
        val valueWanted = valueMeasurable?.maxIntrinsicWidth(Constraints.Infinity) ?: 0
        val valueGap = if (valueMeasurable != null) gap else 0
        val besideFits = labelWanted + valueGap + valueWanted <= available
        // Under the label: for [wholeValue] wherever the two do not fit one line (the 1.8.0 rule); from
        // [VALUE_OWN_LINE_FROM_SCALE] only where the measuring below would cut the value, which is where
        // what the label keeps (its own width, but at least [LABEL_MIN_SHARE] of the row) leaves the
        // value less than it needs. A value that fits beside a wrapped label stays beside it.
        val cutBeside = available - valueGap - valueWanted < min(labelWanted, (available * LABEL_MIN_SHARE).roundToInt())
        val under = !besideFits && (wholeValue || (whole && cutBeside))

        if (valueMeasurable != null && under) {
            val labelPlaceable = labelMeasurable.measure(Constraints(maxWidth = available))
            val valuePlaceable = valueMeasurable.measure(Constraints(maxWidth = available))
            val gapUnder = RowSubtitleGap.roundToPx()
            val block = labelPlaceable.height + gapUnder + valuePlaceable.height
            val height = max(constraints.minHeight, max(block, trailingPlaceable?.height ?: 0))
            return@Layout layout(width, height) {
                val top = (height - block) / 2
                labelPlaceable.placeRelative(0, top)
                valuePlaceable.placeRelative(0, top + labelPlaceable.height + gapUnder)
                trailingPlaceable?.placeRelative(width - trailingPlaceable.width, (height - trailingPlaceable.height) / 2)
            }
        }

        // A label that fits is measured against everything the value leaves it, not against its
        // own intrinsic width: shaped Arabic can lay out a pixel wider than it measures, and a
        // constraint cut to the exact intrinsic width then wrapped the last letter onto its own line.
        val labelWidth = if (besideFits) {
            available - valueGap - valueWanted
        } else {
            val floor = (available * LABEL_MIN_SHARE).roundToInt()
            min(labelWanted, max(available - valueGap - valueWanted, floor))
        }.coerceIn(0, available)
        val labelPlaceable = labelMeasurable.measure(Constraints(maxWidth = labelWidth))
        val valuePlaceable = valueMeasurable?.measure(
            Constraints(maxWidth = max(available - labelPlaceable.width - valueGap, 0)),
        )

        val height = max(
            constraints.minHeight,
            maxOf(labelPlaceable.height, valuePlaceable?.height ?: 0, trailingPlaceable?.height ?: 0),
        )
        layout(width, height) {
            // placeRelative mirrors every x under RTL, so the label leads and the value and
            // trailing slot trail in both directions without a LayoutDirection check.
            labelPlaceable.placeRelative(0, (height - labelPlaceable.height) / 2)
            trailingPlaceable?.placeRelative(width - trailingPlaceable.width, (height - trailingPlaceable.height) / 2)
            valuePlaceable?.placeRelative(width - trailingSpan - valuePlaceable.width, (height - valuePlaceable.height) / 2)
        }
    }
}

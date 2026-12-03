package world.taqwa.app.design.components

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import world.taqwa.app.i18n.isLatinScriptUi
import world.taqwa.app.i18n.uiLanguage
import world.taqwa.app.i18n.uppercaseIn
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import world.taqwa.app.design.LocalTaqwaColors
import world.taqwa.app.design.TaqwaText
import kotlin.math.hypot
import kotlin.math.max

/** The ring's own diameter on a phone held upright — the size everything below is drawn against. */
val CountdownRingSize = 196.dp

@Composable
fun CountdownRing(
    progress: Float,
    label: String,
    countdown: String,
    clockTime: String,
    modifier: Modifier = Modifier,
    diameter: Dp = CountdownRingSize,
    /** One sentence for a screen reader in place of the three fragments inside; null leaves the texts as they are. */
    description: String? = null,
    /**
     * The most room the caller can give the ring above the default text size, where a line of its
     * text that would cross the stroke grows the ring instead (accessibility round 2, spec §7). The
     * default, [diameter], keeps it at [diameter] at every size: sideways Prayer, whose ring is
     * already shrunk for the pane's height. Upright Prayer, whose page scrolls, passes `Dp.Infinity`:
     * the width of the ring's row.
     */
    room: Dp = diameter,
) {
    val colors = LocalTaqwaColors.current
    // [diameter] is only ever *smaller* than the default, when a sideways screen gives the ring
    // less than its own half-page to sit in; the stroke keeps its share of the diameter, so a
    // shrunken ring reads as the same ring rather than as a thicker one. The track, the arc and
    // its mirrored sweep live in [RingArc], which the tasbeeh's counter draws too.
    val labelText = label.uppercaseIn(uiLanguage())
    val labelStyle = TaqwaText.sectionLabel.copy(fontSize = 11.sp, textAlign = TextAlign.Center)
    // 36sp is the largest size at which the longest string a ring can show, "10:00:00" in
    // tabular Manrope Light, still clears the stroke on both sides (149dp inside 178dp);
    // scaled with the diameter so a landscape-shrunken ring keeps the same proportions. Always
    // [diameter], never the ring a large text size grows: the grown ring makes room for the text,
    // it does not enlarge it.
    val countdownStyle = TaqwaText.countdown.copy(fontSize = 36.sp * (diameter / CountdownRingSize))
    val clockStyle = TaqwaText.caption
    val share = ringTextShare(listOf(labelText to labelStyle, countdown to countdownStyle, clockTime to clockStyle), diameter)
    // At the default text size [RingBox] is the old `size(diameter)` box centring a column of the
    // three texts over the ring. Above it the ring grows only where one of the texts would cross the
    // stroke, which the share above already prevents under a Latin-script interface (spec §7).
    RingBox(
        base = diameter,
        room = room,
        modifier = modifier
            .then(if (description == null) Modifier else Modifier.clearAndSetSemantics { contentDescription = description }),
        ring = { d -> RingArc(progress = progress, diameter = d) },
    ) {
        Text(labelText, style = labelStyle.shrunkTo(share), color = colors.accent)
        Text(countdown, style = countdownStyle.shrunkTo(share), color = colors.textPrimary)
        Text(clockTime, style = clockStyle.shrunkTo(share), color = colors.textSecondary)
    }
}

private fun TextStyle.shrunkTo(share: Float): TextStyle = if (share == 1f) this else copy(fontSize = fontSize * share)

/** How finely [ringTextShare] looks between the default size and the size asked for. */
private const val ShareSteps = 32

/**
 * The share of their own size at which the ring's [texts] are drawn. 1 at the default text size,
 * which draws them exactly as their styles say. At a larger one, the largest share at which the
 * line box of each, stacked and centred as the ring's column draws them, lies inside the stroke's
 * inner edge — and never less than the default size's, so a larger text size never draws them
 * smaller than the default does. In 1.7.0, at twice the size, "MAGHRIB IN" ran into the ring, and
 * Manrope's wider countdown reached the stroke from 1.3 times. Where even the default size cannot
 * fit (a ring under about 112 dp, smaller than a 360 dp phone held sideways gives it), the default
 * size is drawn, as before.
 *
 * Only a Latin-script interface shrinks them. Arabic, Urdu and Bengali draw their texts at their
 * own sizes at every text size, exactly as 1.7.0 did (spec rule 2: those screens stay identical
 * to the pixel). There a large text size carries the countdown into the stroke, and the ring grows
 * around it instead where its caller has room (upright Prayer; [RingBox], accessibility round 2);
 * a ring with no room to grow (sideways) is cut there as before.
 *
 * Each text is measured as its `Text` lays it out: in its own style and the ring's width, so a
 * label that would wrap is measured wrapped (and as wide as the ring, which never fits).
 */
@Composable
private fun ringTextShare(texts: List<Pair<String, TextStyle>>, diameter: Dp): Float {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val floor = 1f / density.fontScale
    if (floor >= 1f || !isLatinScriptUi()) return 1f
    return remember(texts, diameter, density, measurer) {
        val diameterPx = with(density) { diameter.toPx() }
        // The stroke as RingArc draws it, and a pixel spare for the column's rounding.
        val inner = diameterPx / 2f - diameterPx * (9f / 196f) - 1f
        val width = Constraints(maxWidth = diameterPx.toInt())
        fun fits(share: Float): Boolean {
            val sizes = texts.map { (text, style) -> measurer.measure(text, style.shrunkTo(share), constraints = width).size }
            var top = -sizes.sumOf { it.height } / 2f
            return sizes.all { size ->
                val bottom = top + size.height
                val reach = hypot(size.width / 2f, max(-top, bottom))
                top = bottom
                reach <= inner
            }
        }
        fun share(step: Int) = 1f - (1f - floor) * step / ShareSteps
        // The fewest steps down from the size asked for at which everything fits; a larger share
        // only ever needs more room, so the search halves.
        var low = 0
        var high = ShareSteps
        while (low < high) {
            val mid = (low + high) / 2
            if (fits(share(mid))) high = mid else low = mid + 1
        }
        share(low)
    }
}

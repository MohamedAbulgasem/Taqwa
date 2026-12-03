package world.taqwa.app.design.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.hypot

/** The ring's stroke as a share of its diameter: 9 dp at 196 dp ([RingArc]). */
internal const val RING_STROKE_SHARE = 9f / 196f

/**
 * One line of a ring's text as laid out: its width, and its top and bottom measured from the text
 * block's centre (up is negative). The block is centred in the ring and each line on its vertical axis.
 */
internal data class RingLine(val width: Float, val top: Float, val bottom: Float)

/**
 * The diameter a ring needs for the lines inside it (accessibility round 2, spec §7). At the phone's
 * default text size and below it is [base], whatever the text. Above it, still [base] for as long as
 * every line's own box lies inside the stroke at its own height, which is where today's fixed ring
 * cuts nothing; past that, the smallest ring whose inside holds every line's box. Measuring the block
 * as one box would grow the ring before any line reaches the stroke: the block's corners leave the
 * inside long before a line's own ends do. Never below [base], and never above [room], the most the
 * caller's layout can give; a caller whose room is no more than [base] gets [base].
 */
internal fun ringDiameter(base: Float, lines: List<RingLine>, fontScale: Float, room: Float): Float {
    if (fontScale <= 1f) return base
    // A line's farthest point from the centre is a corner of its own box, not of the block's.
    val radius = lines.maxOfOrNull { hypot(it.width / 2f, maxOf(abs(it.top), abs(it.bottom))) } ?: 0f
    val needed = 2f * radius / (1f - 2f * RING_STROKE_SHARE)
    return minOf(maxOf(base, needed), maxOf(base, room))
}

/**
 * A ring sized by [ringDiameter] around [lines], each of them one direct child (one `Text`).
 *
 * At the default text size, and for a caller whose [room] is its [base], this is the old fixed ring
 * itself: a `size(base)` box centring a column of the lines over [ring] at [base], so no pixel and no
 * rounding moves. Above the default size each line is measured on its own, the diameter chosen, and
 * [ring] composed at it, with the lines stacked and centred over it exactly as that box and column
 * centred them (the same alignments, so where the ring keeps its base every line keeps its place).
 * A line is measured in the base ring's width, as the column measured it, or in the widest inside the
 * room allows if that is wider, so a line that today wraps can stay whole on one line in a grown ring.
 * And each in the height the lines above it leave inside the most the ring can be, as the column
 * measured them inside the old box: where the room caps the ring below what its lines need and they
 * are taller than it (the tasbeeh on a short surface at twice the size, where "100" wraps), the last
 * of them are squeezed and clipped inside the ring as today, not run on below it. Where they fit, as
 * wherever the ring is not capped, that height leaves every line as it is.
 * [room] is the most the caller can give (`Dp.Infinity`: the incoming constraints alone); the
 * incoming constraints cap it as well.
 */
@Composable
internal fun RingBox(
    base: Dp,
    room: Dp,
    modifier: Modifier = Modifier,
    ring: @Composable (diameter: Dp) -> Unit,
    lines: @Composable () -> Unit,
) {
    val fontScale = LocalDensity.current.fontScale
    if (fontScale <= 1f || room <= base) {
        Box(modifier.size(base), contentAlignment = Alignment.Center) {
            ring(base)
            Column(horizontalAlignment = Alignment.CenterHorizontally) { lines() }
        }
        return
    }
    SubcomposeLayout(modifier) { constraints ->
        val basePx = base.roundToPx()
        val roomPx = minOf(
            if (room == Dp.Infinity) Constraints.Infinity else room.roundToPx(),
            constraints.maxWidth,
            constraints.maxHeight,
        )
        val inside = 1f - 2f * RING_STROKE_SHARE
        val lineWidth = if (roomPx == Constraints.Infinity) Constraints.Infinity else maxOf(basePx, (roomPx * inside).toInt())
        // The most the ring can be (ringDiameter's cap). Lines taller than it make the ring that size,
        // so measuring each in what the lines above it leave of it is the old column's measuring. Where
        // the caller's slot is below the base (the tasbeeh sideways at large text on a short pane, where
        // the stack runs out before the ring), the old box was coerced to the slot and its column
        // measured in the slot's height: so are the lines, which then stay in the slot.
        val capPx = if (roomPx == Constraints.Infinity) Constraints.Infinity else minOf(maxOf(basePx, roomPx), constraints.maxHeight)
        var used = 0
        val placeables = subcompose(RingSlot.Lines, lines).map { line ->
            val left = if (capPx == Constraints.Infinity) Constraints.Infinity else (capPx - used).coerceAtLeast(0)
            line.measure(Constraints(maxWidth = lineWidth, maxHeight = left)).also { used += it.height }
        }
        val blockHeight = placeables.sumOf { it.height }
        var y = -blockHeight / 2f
        val boxes = placeables.map { p -> RingLine(p.width.toFloat(), y, y + p.height).also { y += p.height } }
        val d = ceil(ringDiameter(basePx.toFloat(), boxes, fontScale, roomPx.toFloat())).toInt()
        val rings = subcompose(RingSlot.Ring) { ring(d.toDp()) }.map { it.measure(Constraints.fixed(d, d)) }
        // The column the old box held, at the size its constraints allowed it.
        val columnWidth = minOf(placeables.maxOfOrNull { it.width } ?: 0, d)
        val columnHeight = minOf(blockHeight, d)
        layout(d, d) {
            // Placed first, so drawn first: the ring under its text, as the old box drew them.
            rings.forEach { it.place(0, 0) }
            val column = Alignment.Center.align(IntSize(columnWidth, columnHeight), IntSize(d, d), layoutDirection)
            var top = column.y
            placeables.forEach {
                it.place(column.x + Alignment.CenterHorizontally.align(0, columnWidth - it.width, layoutDirection), top)
                top += it.height
            }
        }
    }
}

private enum class RingSlot { Lines, Ring }

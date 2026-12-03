package world.taqwa.app.feature.settings

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.collectLatest

/**
 * Keeps a row where it is on screen while the content above it grows or shrinks (Duha and Iqama
 * spec §4.6): in Settings › Notifications the Iqama switch sits under the five prayers, and turning
 * it on or off adds or removes a line under each of them. Whatever height [above] gains or loses
 * while [armed] is scrolled away in the same frame, so the row stays under the finger through the
 * reveal, and through the jump under reduced motion. Where the scroll range cannot take it (the
 * top, or the end when the content shrinks), the row moves, as it always did. Any other change to
 * [above]'s height while armed, a rotation or a new font size, is followed too.
 *
 * One range the scroll could take is made for it, though: when the lines go on a screen that was
 * not at its end, the cards below the row shrink in their own pixel steps, and for a frame the range
 * can fall a pixel under the offset the row needs, with the lines above still going. [slack] then
 * keeps that pixel at the foot of the content, so the row holds to the pixel whatever the line
 * height and the frame rounding. It holds no more than [MaxSlack]: a screen only a little short of
 * its end, which cannot keep the row once the lines below it have gone, is let go frame by frame as
 * the range shrinks, the row moving with what goes below it as it does at the end, not held still
 * and then dropped by the whole shortfall in one frame. Once no pass has added slack for
 * [SETTLE_FRAMES] frames, [releaseWhenSettled] takes what is left off again, so a settled screen
 * never keeps padding and the row moves by at most [MaxSlack] when it does.
 */
internal class ScrollAnchor(val scroll: ScrollState) {
    /** Set by the control whose row should stay; cleared by whatever else changes [above]. */
    var armed = false
    private var height = -1
    private var pending = 0

    /** The scroller's height, and the scroll offset it started the pass with. */
    private var viewport = Int.MAX_VALUE
    private var before = 0

    /** The content's own range on the pass before, without slack. */
    private var rangeBefore = 0

    /** What [slack] added to the content on the pass before. */
    private var slackBefore = 0

    /** Counts the passes that added slack, for [releaseWhenSettled]; written, never read, in layout. */
    private var slackPasses = 0
    private var slackSeen by mutableIntStateOf(0)

    /** Bumped when the slack is released, so [slack] measures again without it. */
    private var released by mutableIntStateOf(0)

    /** On the content above the row: how far its height moved while armed. */
    val above: Modifier = Modifier.layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        if (armed && height >= 0) pending += placeable.height - height
        height = placeable.height
        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }

    /**
     * On the scroller, outside its verticalScroll. By the time [scroll]'s own measure returns it has
     * taken its new range from the content, and it reads its offset only when it places the content,
     * so a delta dispatched in between lands in this frame and may use the room the content has just
     * gained. Dispatched from inside the content it would meet the old range, and on a screen that
     * fitted, or at the end under reduced motion's single jump, the row would move.
     *
     * A range that shrinks under the offset has already pulled it in by the whole shrink while it
     * measured, the lines above included, so only what is still missing is dispatched: at the end,
     * with the lines going, nothing, and the row moves only by what went below it. Neither read is
     * observed, or every scroll frame would remeasure the scroller.
     */
    val scroller: Modifier = Modifier.layout { measurable, constraints ->
        before = Snapshot.withoutReadObservation { scroll.value }
        viewport = constraints.maxHeight
        val placeable = measurable.measure(constraints)
        if (pending != 0) {
            Snapshot.withoutReadObservation {
                scroll.dispatchRawDelta((before + pending - scroll.value).toFloat())
            }
            pending = 0
        }
        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }

    /**
     * On the content inside the scroll, outermost. Adds to its foot what the hold is short of, up to
     * [MaxSlack]: the offset the row needs (the scroll's offset now plus what [above] moved), less
     * the range the content has without it. It applies only to a hold that began with room to
     * scroll, at a frame where [above] moved or the last frame's slack is still being worked off; a
     * scroll that was at its end when the lines went is the case above that moves, and gets none.
     *
     * The offset is read here, not taken from [scroller]: while the lines animate, the content is
     * remeasured on its own ahead of the scroller, and the offset the scroller started its last pass
     * with is then a frame old, which on a shrink overstates the need by that frame's whole move.
     */
    val slack: Modifier = Modifier.layout { measurable, constraints ->
        @Suppress("UNUSED_VARIABLE") val releasedAt = released
        val placeable = measurable.measure(constraints)
        val offset = Snapshot.withoutReadObservation { scroll.value }
        val range = if (viewport == Constraints.Infinity) 0 else maxOf(0, placeable.height - viewport)
        val holding = armed && viewport != Constraints.Infinity &&
            ((pending != 0 && offset < rangeBefore) || slackBefore > 0)
        val most = MaxSlack.roundToPx().coerceAtLeast(1)
        val extra = if (holding) (offset + pending - range).coerceIn(0, most) else 0
        rangeBefore = range
        slackBefore = extra
        if (extra > 0) slackSeen = ++slackPasses
        layout(placeable.width, placeable.height + extra) { placeable.place(0, 0) }
    }

    /**
     * Takes the slack off once no pass has added any for [SETTLE_FRAMES] frames: the lines above have
     * stopped, so what is still short is real, and the row moves by it. Each new pass restarts the
     * wait, and a frame clock that is not running (nothing animating) costs nothing.
     */
    suspend fun releaseWhenSettled() {
        snapshotFlow { slackSeen }.collectLatest {
            if (slackBefore == 0) return@collectLatest
            repeat(SETTLE_FRAMES) { withFrameNanos { } }
            slackBefore = 0
            released++
        }
    }

    private companion object {
        const val SETTLE_FRAMES = 4

        /** The most [slack] holds: the pixel the range falls short by for a frame, 1 dp in all. */
        val MaxSlack = 1.dp
    }
}

@Composable
internal fun rememberScrollAnchor(): ScrollAnchor {
    val scroll = rememberScrollState()
    val anchor = remember(scroll) { ScrollAnchor(scroll) }
    LaunchedEffect(anchor) { anchor.releaseWhenSettled() }
    return anchor
}

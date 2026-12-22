package world.taqwa.app.design.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import world.taqwa.app.design.LocalTaqwaColors

/**
 * A switch drawn at the end of a [TaqwaRow], spoken as the row itself: the row becomes one switch
 * node carrying its label, its on/off state and a double-tap that flips it, while touch stays on
 * the drawn switch alone (see [TaqwaRow]'s `toggle`).
 *
 * [busy], given, is what the app is doing about the last tap ("Looking for your location…", WP75): until the answer a
 * small ring turns where the switch is, and the row is spoken as busy, neither on nor off, and takes no tap.
 */
class RowToggle(val checked: Boolean, val busy: String?, val onCheckedChange: (Boolean) -> Unit) {
    constructor(checked: Boolean, onCheckedChange: (Boolean) -> Unit) : this(checked, busy = null, onCheckedChange)
}

/**
 * A switch in the app's own palette. Material3's would arrive with its own colour scheme and a
 * different silhouette from everything else on these screens.
 *
 * On its own it is a toggleable with the switch role, so a screen reader at least says "switch,
 * off"; inside a [TaqwaRow] it is hidden and the row speaks for it.
 *
 * While [busy] a ring turns in the switch's place. The target stays, and takes no tap, so the row keeps its height and
 * a keyboard its focus.
 */
@Composable
fun TaqwaToggle(checked: Boolean, onCheckedChange: (Boolean) -> Unit, busy: Boolean = false) {
    val colors = LocalTaqwaColors.current
    val knobStart by animateDpAsState(if (checked) 22.dp else 3.dp, label = "knob")
    // Spec §92: 44 pt minimum. The switch is still drawn 48×28 — the outer box only widens what
    // a finger has to hit, so nothing on the screen moves or changes shape.
    Box(
        Modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 44.dp)
            // The knob sliding is the feedback; a rectangular ripple around a pill looked like a
            // box lighting up behind it.
            .toggleable(
                value = checked,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Switch,
                onValueChange = { if (!busy) onCheckedChange(it) },
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (busy) {
            WaitingRing()
            return@Box
        }
        Box(
            Modifier
                .size(width = 48.dp, height = 28.dp)
                .clip(CircleShape)
                .background(if (checked) colors.accent else colors.hairline),
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                Modifier
                    .padding(start = knobStart)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(if (checked) colors.background else colors.surface),
            )
        }
    }
}

/** One turn of the [WaitingRing]: slow enough to be quiet, quick enough to be seen moving. */
private const val WAITING_TURN_MS = 1_200

/**
 * A wait with no known end: the app's own 2 dp ring (a download's round the reader's button, a voice's round the
 * player's monogram), the size of the switch's knob, with a quarter of it in the accent going round, clockwise in both
 * directions as those fill. Still where the phone asks for reduced motion ([LocalReduceMotion]).
 */
@Composable
private fun WaitingRing() {
    val colors = LocalTaqwaColors.current
    val turn = if (LocalReduceMotion.current) {
        null
    } else {
        rememberInfiniteTransition(label = "waiting").animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(WAITING_TURN_MS, easing = LinearEasing)),
            label = "waitingTurn",
        )
    }
    Canvas(Modifier.size(22.dp)) {
        val stroke = 2.dp.toPx()
        val topLeft = Offset(stroke / 2f, stroke / 2f)
        val arc = Size(size.width - stroke, size.height - stroke)
        val style = Stroke(width = stroke, cap = StrokeCap.Round)
        drawArc(colors.track, 0f, 360f, useCenter = false, topLeft = topLeft, size = arc, style = style)
        drawArc(colors.accent, (turn?.value ?: 0f) - 90f, 90f, useCenter = false, topLeft = topLeft, size = arc, style = style)
    }
}

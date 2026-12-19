package world.taqwa.app.wear.face

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import world.taqwa.app.watch.WatchFeed
import world.taqwa.app.wear.app.LocalRoundScreen
import world.taqwa.app.wear.app.LocalWatchUnits
import world.taqwa.app.wear.app.WatchUnits

/**
 * Whether Today shows its face chip: asked of the process's FacePush each time Today comes to the
 * front ([active]), and published to the phone as it answers, so the phone's row follows Today's
 * chip (the Lead's call 5). False until the first answer, and wherever the face is active, the one
 * activation is spent, or the watch has no Watch Face Push.
 */
@Composable
internal fun rememberFaceChip(active: Boolean): Boolean {
    val context = LocalContext.current
    var wanted by remember { mutableStateOf(false) }
    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        wanted = withContext(Dispatchers.IO) { faceChipWanted(context.applicationContext) }
    }
    return wanted
}

private suspend fun faceChipWanted(app: Context): Boolean {
    val push = FacePushes.of(app)
    val state = withTimeoutOrNull(FACE_BOUND_MS) { push.state() } ?: return false
    FaceCapability.publish(app, state, push.spent)
    return FaceCapability.wanted(state, push.spent)
}

/**
 * Today's chip, at the end of its list (spec 3.1): "Add the Taqwa face", the face screen's own
 * button drawn the same, which opens the face screen ([FaceActivity]). It is never wider than
 * [faceChipWidth] allows, so that on a round screen its ends stay inside the circle: a longer
 * phrase (Bengali's, Indonesian's) wraps onto a second, centred line in a pill that wide.
 */
@Composable
internal fun FaceRow(feed: WatchFeed) {
    val context = LocalContext.current
    val words = faceWords(feed, ownFaceWords())
    val screen = LocalWatchUnits.current.dp * WatchUnits.ACROSS
    val limit = faceChipWidth(screen, LocalRoundScreen.current, LocalDensity.current.fontScale)
    Box(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = FACE_CHIP_BOTTOM.dp), contentAlignment = Alignment.Center) {
        FaceButton(
            words.add,
            enabled = true,
            onClick = { context.startActivity(Intent(context, FaceActivity::class.java)) },
            modifier = Modifier.widthIn(max = limit.dp),
        )
    }
}

/** How far the chip's bottom sits above the screen's, in dp, at the end of Today's list. */
internal const val FACE_CHIP_BOTTOM = 40f

/** The chip's pill on one line at the default size, in dp: a 13 sp line, 18 dp, and 9 dp above and below. */
private const val FACE_PILL_HEIGHT = 36f

/**
 * The widest the face chip may be, in dp, on a screen [screen] dp across.
 *
 * On a round screen, the widest one-line pill whose end caps stay inside the circle, its bottom
 * [FACE_CHIP_BOTTOM] above the screen's: a cap of radius h/2 is centred w/2 - h/2 across from the
 * middle and R - 40 - h/2 below it, and stays inside while that centre lies at most R - h/2 from
 * the middle. 191.4 dp on a 227 dp screen, 172.2 on 192. A phrase that would be wider wraps, and
 * its pill, taller, sits higher and fits wider still; so does a one-line pill at a larger
 * [fontScale]. At a smaller one the pill is shorter, and the limit is taken for it.
 *
 * On a square screen, its width less the 6 units each line keeps from the edge
 * ([WatchUnits.chordUnits]).
 */
internal fun faceChipWidth(screen: Float, round: Boolean, fontScale: Float = 1f): Float {
    if (!round) return WatchUnits.chordUnits(0f, round = false) * screen / WatchUnits.ACROSS
    val radius = screen / 2
    val cap = FACE_PILL_HEIGHT * min(1f, fontScale) / 2
    val below = radius - FACE_CHIP_BOTTOM - cap
    val across = sqrt(max(0f, (radius - cap) * (radius - cap) - below * below))
    return 2 * (cap + across)
}

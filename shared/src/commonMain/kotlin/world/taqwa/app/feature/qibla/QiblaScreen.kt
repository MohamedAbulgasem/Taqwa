package world.taqwa.app.feature.qibla

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import world.taqwa.app.design.LocalTaqwaColors
import world.taqwa.app.design.TaqwaText
import world.taqwa.app.design.contentWidth
import world.taqwa.app.feature.settings.BackChevron
import world.taqwa.app.i18n.DigitGrouping
import world.taqwa.app.i18n.LocalPlatformFormat
import world.taqwa.app.i18n.PlatformFormat
import world.taqwa.app.i18n.separated
import world.taqwa.app.qibla.CompassLowReason
import world.taqwa.app.qibla.Guidance
import world.taqwa.app.qibla.Turn
import world.taqwa.app.resources.Res
import world.taqwa.app.resources.qibla_a11y_turn_left
import world.taqwa.app.resources.qibla_a11y_turn_right
import world.taqwa.app.resources.qibla_bearing
import world.taqwa.app.resources.qibla_best_effort_calibration
import world.taqwa.app.resources.qibla_best_effort_interference
import world.taqwa.app.resources.qibla_best_effort_title
import world.taqwa.app.resources.qibla_calibration_help
import world.taqwa.app.resources.qibla_compass_bearing
import world.taqwa.app.resources.qibla_distance
import world.taqwa.app.resources.qibla_facing_qibla
import world.taqwa.app.resources.qibla_hold_flat
import world.taqwa.app.resources.qibla_interference_help
import world.taqwa.app.resources.qibla_interference_title
import world.taqwa.app.resources.qibla_near_kaaba
import world.taqwa.app.resources.qibla_needs_calibrating
import world.taqwa.app.resources.qibla_no_sensor_body
import world.taqwa.app.resources.qibla_no_sensor_title
import world.taqwa.app.resources.qibla_title

/**
 * The whole kilometres, truncated, grouped by [DigitGrouping] — a point in Turkish and Indonesian,
 * a narrow space in French, the Arabic thousands mark beside Arabic-Indic digits, a comma
 * elsewhere — with digits run through [PlatformFormat] one at a time (the same trick
 * `CountdownFormatter.padTwo` uses) so ar-EG reads Arabic-Indic and ar-LY reads Western, matching
 * how the Prayer screen formats every other number. A city page groups its distance with the same
 * function.
 */
internal fun localizedGroupedKm(km: Double, format: PlatformFormat): String =
    DigitGrouping.group(km.toLong(), format.languageTag(), format::localizedDigits)

@Composable
fun QiblaScreen(state: QiblaUiState, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val colors = LocalTaqwaColors.current
    // The background stays full-bleed; the dial, its readout and the chevron sit in a capped,
    // centred column inside it, so held sideways the compass does not drift to one edge.
    // safeDrawing, not systemBars: sideways the navigation bar and the cutout are on the sides.
    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .background(colors.background)
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        // The chevron, title and subtitle above the dial take about 120 dp, and the readout below
        // it another 90; on a sideways phone that leaves less than the dial's full 312 dp, so the
        // dial shrinks to what is actually there rather than running off the bottom of the screen.
        // [DialOver] shrinks it further where the help under it needs the room (H3-3).
        val dialSize = minOf(DialSize, maxHeight - 210.dp, maxWidth - 32.dp)
        val body: @Composable ColumnScope.() -> Unit = {
            // Pushed from the Prayer screen's Qibla card (iteration 8), so it gets the same chevron
            // every other pushed screen has, in the same place.
            Box(Modifier.fillMaxWidth()) { BackChevron(onBack) }
            Text(stringResource(Res.string.qibla_title), style = TaqwaText.screenTitle, color = colors.textPrimary)
            Spacer(Modifier.height(4.dp))
            // One subtitle for every state, whose words alone change, so that its live region is
            // one node a screen reader hears change (accessibility round 2, spec §2): a node made
            // anew by a state change gets no event on Android (`…DelegateCompat.android.kt:2518`).
            val subtitle = when (state) {
                is QiblaUiState.NoSensor -> SubtitleLook(Res.string.qibla_no_sensor_title, colors.textSecondary)
                is QiblaUiState.Searching -> SubtitleLook(Res.string.qibla_hold_flat, colors.textSecondary)
                is QiblaUiState.Aligned -> SubtitleLook(Res.string.qibla_facing_qibla, colors.accent, FontWeight.SemiBold)
                // Amber, never red: a compass that wants a wiggle is not an error state. Which
                // wiggle depends on the reason — a phone sitting in a 500 µT field cannot be
                // waved back into calibration, and telling it to try is the older bug.
                is QiblaUiState.LowAccuracy -> SubtitleLook(
                    when (state.reason) {
                        CompassLowReason.CALIBRATION -> Res.string.qibla_needs_calibrating
                        CompassLowReason.INTERFERENCE -> Res.string.qibla_interference_title
                    },
                    colors.accent,
                    FontWeight.SemiBold,
                )
                // Not amber: nothing here is going to be fixed by doing something, so this is a
                // statement of fact in the secondary colour rather than a call to action.
                is QiblaUiState.BestEffort -> SubtitleLook(Res.string.qibla_best_effort_title, colors.textSecondary)
                // Near the Kaaba the compass has no state worth a word: the line below says it all.
                QiblaUiState.NearKaaba -> null
            }
            if (subtitle != null) Subtitle(stringResource(subtitle.text), subtitle.color, subtitle.weight)

            // The dial and its readout sit as one block in the middle of what is left, rather than
            // riding at the top of a mostly empty screen.
            Spacer(Modifier.weight(1f))
            // One dial for every state that draws one, so that its node, and the live region on it,
            // survive every change between them (spec §2). It sits above each of those states'
            // blocks, as it did, in a slot of its own in [DialOver], and remembers nothing but a text
            // measurer, so keeping its node draws nothing differently.
            val dial = when (state) {
                is QiblaUiState.NoSensor -> null
                // Nothing that points (H3-1): the place the app holds can be kilometres from the
                // phone, and this close that turns the bearing anywhere.
                QiblaUiState.NearKaaba -> null
                // Before the compass has vouched for a reading (spec §4.3, 19 December 2026): the
                // dial at full strength, but nothing that points, as the watches draw it before
                // their first heading. Not dimmed: nothing is wrong yet, the compass is starting.
                is QiblaUiState.Searching -> if (state.trusted) {
                    DialLook(state.headingDegrees, state.bearingDegrees, aligned = false, dimmed = false)
                } else {
                    DialLook(0.0, state.bearingDegrees, aligned = false, dimmed = false, needle = false)
                }
                is QiblaUiState.Aligned -> DialLook(state.headingDegrees, state.bearingDegrees, aligned = true, dimmed = false)
                // No needle, as in best effort: a heading the gate does not trust is no
                // direction, and a dimmed needle still points somewhere — at the bearing as
                // measured from the top of the phone. The spec's low accuracy "does not point
                // anywhere" (§4.3).
                is QiblaUiState.LowAccuracy -> DialLook(0.0, state.bearingDegrees, aligned = false, dimmed = true, needle = false)
                // Twenty seconds of an unusable compass. The dial stays, so the screen is still
                // the same screen, but with no needle and no marker: there is nothing to point at.
                is QiblaUiState.BestEffort -> DialLook(0.0, state.bearingDegrees, aligned = false, dimmed = true, needle = false)
            }
            // What the state shows under the dial, or in its place where it draws none.
            val under: @Composable () -> Unit = {
                when (state) {
                    is QiblaUiState.NoSensor -> {
                        Text(
                            stringResource(Res.string.qibla_no_sensor_body),
                            style = TaqwaText.caption,
                            color = colors.textSecondary,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 36.dp),
                        )
                        // "The bearing below": both numbers are computed from the location and need
                        // no sensor (spec §10, §12), so a phone without one still gets them.
                        Readout(state.bearingDegrees, state.distanceKm, state.compassBearingDegrees)
                    }

                    is QiblaUiState.Searching -> Readout(state.bearingDegrees, state.distanceKm)

                    // In the dial's place, one line: the owner's words, 18 December 2026. No bearing
                    // and no distance, the two numbers the place gets wrong this close. A polite live
                    // region on the text itself, so a screen reader is told it as it comes; it never
                    // changes, so it is told once.
                    QiblaUiState.NearKaaba -> Help(stringResource(Res.string.qibla_near_kaaba), live = true)

                    is QiblaUiState.Aligned -> Readout(state.bearingDegrees, state.distanceKm)

                    is QiblaUiState.LowAccuracy -> {
                        Spacer(Modifier.height(12.dp))
                        // The figure of eight is drawn only when it is the actual remedy. Under
                        // interference it would be an instruction that cannot work.
                        if (state.reason == CompassLowReason.CALIBRATION) {
                            FigureOfEight()
                            Spacer(Modifier.height(15.dp))
                        }
                        Help(
                            stringResource(
                                when (state.reason) {
                                    CompassLowReason.CALIBRATION -> Res.string.qibla_calibration_help
                                    CompassLowReason.INTERFERENCE -> Res.string.qibla_interference_help
                                },
                            ),
                        )
                    }

                    // The bearing and the distance are arithmetic on the location and are as correct
                    // here as in any other state, so they are shown — under a caveat that does not go
                    // away, saying which of the two problems this device has.
                    is QiblaUiState.BestEffort -> {
                        Readout(state.bearingDegrees, state.distanceKm, state.compassBearingDegrees)
                        Spacer(Modifier.height(15.dp))
                        Help(
                            stringResource(
                                when (state.reason) {
                                    CompassLowReason.CALIBRATION -> Res.string.qibla_best_effort_calibration
                                    CompassLowReason.INTERFERENCE -> Res.string.qibla_best_effort_interference
                                },
                            ),
                        )
                    }
                }
            }
            if (dial != null) {
                DialOver(
                    largest = dialSize,
                    dial = { diameter ->
                        QiblaDial(
                            dial.heading,
                            dial.bearing,
                            aligned = dial.aligned,
                            dimmed = dial.dimmed,
                            needle = dial.needle,
                            diameter = diameter,
                            description = (state as? QiblaUiState.Searching)?.guidance?.let { turnWords(it) },
                        )
                    },
                    under = under,
                )
            } else {
                under()
            }
            Spacer(Modifier.weight(1f))
        }
        if (LocalDensity.current.fontScale <= 1f) {
            Column(
                Modifier.fillMaxSize().contentWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                content = body,
            )
        } else {
            // Above the default text size the title, the subtitle, the readout and the help can be
            // taller than the screen, and the help ran off its foot (accessibility round 2, spec §2),
            // so the column scrolls. It is at least the screen's height, so while its content fits,
            // the two weighted spacers centre it exactly as the plain column does at the same size
            // (a column's weights share its minimum height when its maximum is unbounded), and it has
            // no overscroll, so a drag on a column that fits moves nothing. At the default size the
            // column above has no scroll at all: a scroll whose content fits still takes a drag and
            // hands it to Android's stretch or iOS's rubber band, new touch behaviour (the owner's
            // rules).
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState(), overscrollEffect = null)
                    .heightIn(min = maxHeight)
                    .contentWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                content = body,
            )
        }
    }
}

/**
 * The dial over what its state shows under it (H3-3). What is under it is measured first, and the
 * dial takes what is left of the column's height, up to [largest]. On a 360 × 640 phone, 360 × 568
 * once Android's bars are taken, the dial kept its whole 312 dp, the 210 dp kept for the rest did
 * not count the help, and in low accuracy and best effort the help's last lines ran off the screen.
 *
 * Where both fit, the dial is [largest] and what is under it is a column of the same width and
 * alignment straight below it, so every piece is where the screen's column put it before. Above
 * the default text size that column scrolls, the height is unbounded, and the dial is [largest] as
 * before. The dial never shrinks below [SmallestDial] (nor grows past [largest]): a window too
 * short for that is too short for its help in any case.
 *
 * The dial keeps one slot of its own, so its node, and the live region on it, survive every change
 * between the states that draw it (spec §2).
 */
@Composable
private fun DialOver(largest: Dp, dial: @Composable (diameter: Dp) -> Unit, under: @Composable () -> Unit) {
    SubcomposeLayout(Modifier.fillMaxWidth()) { constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val below = subcompose(DialSlot.Under) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) { under() }
        }.map { it.measure(loose) }
        val belowHeight = below.sumOf { it.height }
        val diameter = if (constraints.hasBoundedHeight) {
            minOf(largest, maxOf(SmallestDial, (constraints.maxHeight - belowHeight).toDp()))
        } else {
            largest
        }
        val drawn = subcompose(DialSlot.Dial) { dial(diameter) }.map { it.measure(loose) }
        val dialHeight = drawn.maxOfOrNull { it.height } ?: 0
        layout(constraints.maxWidth, (dialHeight + belowHeight).coerceAtMost(constraints.maxHeight)) {
            // Centred as the screen's column centres a child (Alignment.CenterHorizontally there too).
            drawn.forEach { it.place(Alignment.CenterHorizontally.align(it.width, constraints.maxWidth, layoutDirection), 0) }
            var y = dialHeight
            below.forEach {
                it.place(0, y)
                y += it.height
            }
        }
    }
}

private enum class DialSlot { Dial, Under }

/**
 * The smallest the dial gets for the help's sake, under two fifths of its 312 dp. No phone held
 * upright comes near it at the default text size: the 360 × 568 phone's longest help leaves the
 * dial over 200 dp.
 */
private val SmallestDial = 120.dp

/** The subtitle's words, colour and weight in one state. */
private class SubtitleLook(val text: StringResource, val color: Color, val weight: FontWeight? = null)

/** How the dial is drawn in one state: [QiblaDial]'s arguments, as each state's branch passed them. */
private class DialLook(
    val heading: Double,
    val bearing: Double,
    val aligned: Boolean,
    val dimmed: Boolean,
    val needle: Boolean = true,
)

/**
 * "Turn right about 30 degrees", the dial's words while the compass searches (spec §2): the turn
 * `QiblaGuidanceTracker` holds, in the interface's digits.
 */
@Composable
private fun turnWords(guidance: Guidance): String = pluralStringResource(
    when (guidance.turn) {
        Turn.RIGHT -> Res.plurals.qibla_a11y_turn_right
        Turn.LEFT -> Res.plurals.qibla_a11y_turn_left
    },
    guidance.degrees,
    LocalPlatformFormat.current.localizedDigits(guidance.degrees),
)

/**
 * The one paragraph of body copy the non-pointing states share, so they stay identical. [live]
 * makes it a polite live region, on the text's own node: CMP 1.12.1's iOS mediator announces a live
 * region only from that node's own label.
 */
@Composable
private fun Help(text: String, live: Boolean = false) {
    Text(
        text,
        style = TaqwaText.caption.copy(fontSize = 15.sp, lineHeight = 24.sp),
        color = LocalTaqwaColors.current.textSecondary,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .padding(horizontal = 36.dp)
            .then(if (live) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier),
    )
}

/**
 * The screen's one subtitle, a live region (spec §2): "Facing qibla" on entering alignment, the
 * accuracy titles as they come, and "Hold your phone flat" again, each heard as it changes. A
 * screen reader that reads the screen hears it once at first, as it hears the rest.
 */
@Composable
private fun Subtitle(text: String, color: Color, weight: FontWeight? = null) {
    Text(
        text,
        style = TaqwaText.caption.let { if (weight != null) it.copy(fontWeight = weight) else it },
        color = color,
        textAlign = TextAlign.Center,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
}

/**
 * The bearing is the one number worth reading across the room; the distance is context. Where the
 * screen sends the reader to a separate compass, [compassDegrees] is what that compass reads, on a
 * line under the bearing (spec §10): drawn whole, as the bearing is, in the same digits.
 */
@Composable
private fun Readout(bearingDegrees: Double, distanceKm: Double, compassDegrees: Double? = null) {
    val colors = LocalTaqwaColors.current
    val format = LocalPlatformFormat.current
    Spacer(Modifier.height(24.dp))
    // The mockup sets the bearing at 27px against the Prayer screen's 29px countdown — the same
    // tier, which in this app's type scale is `countdown` itself.
    Text(
        stringResource(Res.string.qibla_bearing, format.localizedDigits(bearingDegrees.toInt())),
        style = TaqwaText.countdown,
        color = colors.accent,
    )
    if (compassDegrees != null) {
        // Straight under the bearing it qualifies, the bearing's own descent its margin, and the
        // distance straight under it: two captions as one pair. With the 4 dp of both spacers the
        // readout grew by 23 dp, and on a 360 × 568 phone French best effort's dial fell to 195 dp,
        // under the 200 it keeps (QiblaSmallPhoneTest); this way it grows by 15.
        Text(
            stringResource(Res.string.qibla_compass_bearing, format.localizedDigits(compassDegrees.toInt())),
            style = TaqwaText.caption,
            color = colors.textSecondary,
        )
    } else {
        Spacer(Modifier.height(4.dp))
    }
    Text(
        separated(stringResource(Res.string.qibla_distance, localizedGroupedKm(distanceKm, format))),
        style = TaqwaText.caption,
        color = colors.textSecondary,
    )
}

/** Two overlapping ovals — the motion being asked for, drawn rather than described. */
@Composable
private fun FigureOfEight() {
    val accent = LocalTaqwaColors.current.accent
    Canvas(Modifier.size(width = 78.dp, height = 45.dp)) {
        val stroke = Stroke(width = 2.4.dp.toPx())
        val ovalWidth = size.width * (18f / 52f)
        val ovalHeight = size.height * (20f / 30f)
        val top = size.height * (5f / 30f)
        listOf(8f / 52f, 26f / 52f).forEach { left ->
            drawOval(
                color = accent,
                topLeft = Offset(size.width * left, top),
                size = Size(ovalWidth, ovalHeight),
                style = stroke,
            )
        }
    }
}

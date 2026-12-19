package world.taqwa.app.feature.tasbeeh

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CollectionItemInfo
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.collectionItemInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import world.taqwa.app.design.KeepScreenOn
import world.taqwa.app.design.LocalTaqwaColors
import world.taqwa.app.design.TaqwaText
import world.taqwa.app.design.components.CountdownRingSize
import world.taqwa.app.design.components.RingArc
import world.taqwa.app.design.components.RingBox
import world.taqwa.app.design.components.TaqwaBottomSheet
import world.taqwa.app.design.components.TaqwaCard
import world.taqwa.app.design.components.TaqwaPrimaryButton
import world.taqwa.app.design.components.TaqwaRow
import world.taqwa.app.design.components.TaqwaTextLink
import world.taqwa.app.design.components.drawPlus
import world.taqwa.app.design.contentWidth
import world.taqwa.app.design.faced
import world.taqwa.app.design.focusedStateChangesAreSpoken
import world.taqwa.app.design.keepScreenOnUntilIdle
import world.taqwa.app.design.mixed
import world.taqwa.app.design.mixedTyping
import world.taqwa.app.design.screenOnTouches
import world.taqwa.app.feature.settings.BackChevron
import world.taqwa.app.i18n.LocalDigitsTransformation
import world.taqwa.app.i18n.LocalPlatformFormat
import world.taqwa.app.i18n.UiLanguage
import world.taqwa.app.i18n.foldDigits
import world.taqwa.app.i18n.isLatinScriptUi
import world.taqwa.app.i18n.lineSeparator
import world.taqwa.app.i18n.uiLanguage
import world.taqwa.app.i18n.uppercaseIn
import world.taqwa.app.resources.Res
import world.taqwa.app.resources.dhikr_meaning_alhamdulillah
import world.taqwa.app.resources.dhikr_meaning_allahu_akbar
import world.taqwa.app.resources.dhikr_meaning_astaghfirullah
import world.taqwa.app.resources.dhikr_meaning_la_ilaha_illallah
import world.taqwa.app.resources.dhikr_meaning_subhanallah
import world.taqwa.app.resources.dhikr_meaning_subhanallahi_wa_bihamdihi
import world.taqwa.app.resources.tasbeeh_a11y_count
import world.taqwa.app.resources.tasbeeh_a11y_count_action
import world.taqwa.app.resources.tasbeeh_a11y_name_round
import world.taqwa.app.resources.tasbeeh_a11y_next
import world.taqwa.app.resources.tasbeeh_a11y_round
import world.taqwa.app.resources.tasbeeh_a11y_set_complete
import world.taqwa.app.resources.tasbeeh_add_custom
import world.taqwa.app.resources.tasbeeh_custom_add
import world.taqwa.app.resources.tasbeeh_custom_delete
import world.taqwa.app.resources.tasbeeh_custom_edit_title
import world.taqwa.app.resources.tasbeeh_custom_phrase
import world.taqwa.app.resources.tasbeeh_custom_save
import world.taqwa.app.resources.tasbeeh_custom_target
import world.taqwa.app.resources.tasbeeh_custom_title
import world.taqwa.app.resources.tasbeeh_hint
import world.taqwa.app.resources.tasbeeh_of
import world.taqwa.app.resources.tasbeeh_preset_after_prayer
import world.taqwa.app.resources.tasbeeh_preset_alhamdulillah
import world.taqwa.app.resources.tasbeeh_preset_allahu_akbar
import world.taqwa.app.resources.tasbeeh_preset_astaghfirullah
import world.taqwa.app.resources.tasbeeh_preset_la_ilaha_illallah
import world.taqwa.app.resources.tasbeeh_preset_subhanallah
import world.taqwa.app.resources.tasbeeh_preset_subhanallahi_wa_bihamdihi
import world.taqwa.app.resources.tasbeeh_reset
import world.taqwa.app.resources.tasbeeh_reset_confirm
import world.taqwa.app.resources.tasbeeh_round
import world.taqwa.app.resources.tasbeeh_title
import world.taqwa.app.settings.takeCodePoints
import world.taqwa.app.tasbeeh.Dhikr
import world.taqwa.app.tasbeeh.TasbeehEngine
import world.taqwa.app.tasbeeh.TasbeehPreset

/** The counter's ring is the Prayer screen's ring, at the same 196 dp it draws itself at. */
private val RingSize = CountdownRingSize

/** The count's own size inside it — the countdown style at the mockup's 56 sp. */
private val CountSize = 56.sp

/** The target under it: the caption, one step down from its own 14 sp. */
private val CaptionSize = 13.sp

/** 28 sp of the count's 56: how far the ring's three lines may shrink on a short screen. */
private const val MinCountScale = 28f / 56f

/**
 * How much of a sideways screen the chips take, and therefore how much of it does not count.
 *
 * Measured against the longest label there is — "SubhanAllahi wa bihamdihi" — at the chip's own
 * 13 sp: on the 1344x2992 emulator it draws 170 dp of text, which with the pill's own 14 dp a
 * side is 198 dp of chip. 200 dp cut it to "SubhanAllahi wa biha…"; 220 dp with a narrow gutter
 * holds it whole. Everything left over is tap surface.
 */
private val ChipColumnWidth = 220.dp

/** The column's gutter, narrow because every dp of it is a dp the longest chip cannot have. */
private val ChipColumnGutter = 8.dp

/**
 * The top row's height: [BackChevron]'s own 8 dp of padding above its 44 dp target, which is what
 * both buttons and the name between them are laid out inside. Sideways this is height the counting
 * surface does not get, so the ring is sized against what is left rather than against the screen.
 */
private val HeaderRowHeight = 52.dp

/**
 * What the counter stack needs besides its ring: the dhikr block, the reminder row, the hint and
 * the three spacers between them. Sideways the ring is given whatever is left of the pane after
 * this, so a short screen shrinks the ring rather than pushing the hint off the bottom of it.
 *
 * Measured on the 1344x2992 emulator turned sideways, on the tallest stack there is — the
 * post-prayer set at 0, which is the only one showing both the reminder row and the hint: 80 dp of
 * dhikr, 28 + 20 + 12 dp of spacers, 12 dp of reminder and a 28 dp hint come to 180 dp, and the
 * 10 dp on top of that is what keeps a face with taller metrics than this one from cropping. The
 * old 150 dp was measured before the header row took its 52 dp, and left the hint drawn past the
 * bottom edge.
 */
private val StackReserve = 190.dp

/** One tap's bump: 1 → 1.06 → 1, 120 ms end to end (spec §4). */
private const val BumpScale = 1.06f
private const val BumpHalfMillis = 60

/** Which sheet, if any, is up. */
private sealed interface TasbeehSheet {
    /** The plus in the top corner: a new phrase of the reader's own. */
    data object NewCustom : TasbeehSheet

    /** A long-press on a custom chip: the same fields, prefilled, with Save and a Delete row. */
    data class EditCustom(val preset: TasbeehPreset) : TasbeehSheet

    /** Reset, which is the one thing here that ninety more taps cannot undo. */
    data object ResetConfirm : TasbeehSheet
}

/**
 * The tasbeeh (spec Tasbeeh §4): the dhikr, the count inside the app's own ring, the round, a row
 * of presets and a way back to zero.
 *
 * The whole middle of the page counts — dhikr, ring, reminder and hint are one `clickable` with
 * no ripple, so a tap lands wherever the thumb happens to be and the eyes can stay shut. Only the
 * chips, Reset and the two top buttons are outside it.
 *
 * [onLeave] is the view model's flush: the debounced write is 300 ms behind the last tap, and
 * leaving the screen must not lose it.
 */
@Composable
fun TasbeehScreen(
    state: TasbeehUiState,
    onBack: () -> Unit,
    onTap: () -> Unit,
    onSelect: (String) -> Unit,
    onReset: () -> Unit,
    onAddCustom: (String, Int) -> Unit,
    onUpdateCustom: (String, String, Int) -> Unit,
    onRemoveCustom: (String) -> Unit,
    onLeave: () -> Unit,
) {
    // A set counted in the hand is minutes of no touch input at all; the display staying on is
    // the difference between finishing a tasbeeh and unlocking the phone at 67. Until 30 minutes
    // pass without a touch or a count: a phone left on the counter goes dark at its own timeout.
    val awake = keepScreenOnUntilIdle()

    TasbeehContent(
        state = state,
        onBack = onBack,
        onTap = onTap,
        onSelect = onSelect,
        onReset = onReset,
        onAddCustom = onAddCustom,
        onUpdateCustom = onUpdateCustom,
        onRemoveCustom = onRemoveCustom,
        onLeave = onLeave,
        onTouched = awake::touched,
    )
}

/**
 * The screen without [KeepScreenOn], which cannot be composed under the iOS UI tests. [onTouched]
 * is every touch on the screen and every count, a screen reader's included: what TasbeehScreen's
 * hold on the display counts its 30 minutes from.
 */
@Composable
internal fun TasbeehContent(
    state: TasbeehUiState,
    onBack: () -> Unit,
    onTap: () -> Unit,
    onSelect: (String) -> Unit,
    onReset: () -> Unit,
    onAddCustom: (String, Int) -> Unit,
    onUpdateCustom: (String, String, Int) -> Unit,
    onRemoveCustom: (String) -> Unit,
    onLeave: () -> Unit,
    onTouched: () -> Unit = {},
) {
    val colors = LocalTaqwaColors.current
    val scope = rememberCoroutineScope()

    // `rememberUpdatedState` so the effect below never captures the first lambda it was given and
    // then flushes through a stale view model after a language change swaps it.
    val leave by rememberUpdatedState(onLeave)
    DisposableEffect(Unit) { onDispose { leave() } }

    var sheet by remember { mutableStateOf<TasbeehSheet?>(null) }

    // Kicked on every tap, including one that lands mid-animation: `snapTo` restarts it from 1
    // rather than queueing, so a fast burst bumps once per tap and never falls behind.
    val bump = remember { Animatable(1f) }
    val animatedProgress by animateFloatAsState(
        targetValue = state.progress,
        animationSpec = tween(durationMillis = 250),
        label = "tasbeehProgress",
    )

    // What a screen reader hears of the counting surface (spec §1), resolved once for either body. Kept
    // while its words are the same: a tap's bump and the ring's progress recompose this every frame
    // for a quarter second, and a new one each frame would rebuild the surface's semantics each frame.
    val spokenName = tasbeehName(state)
    val spokenState = tasbeehStateText(state)
    val spokenAction = stringResource(Res.string.tasbeeh_a11y_count_action)
    val spoken = remember(spokenName, spokenState, spokenAction) { SpokenCount(spokenName, spokenState, spokenAction) }

    fun count() {
        // A screen reader's double tap counts without a touch on the window.
        onTouched()
        onTap()
        scope.launch {
            bump.snapTo(1f)
            bump.animateTo(BumpScale, tween(BumpHalfMillis))
            bump.animateTo(1f, tween(BumpHalfMillis))
        }
    }

    Box(Modifier.fillMaxSize().background(colors.background).screenOnTouches(onTouched)) {
        // Sideways the upright column has nowhere to go: the dhikr, a 196 dp ring, the reminder
        // and the chips want some 470 dp of height and a landscape phone has about 430 of it, so
        // the column crushed everything it could and dropped what it could not. Two panes, as the
        // Prayer screen already does sideways, give the ring its height back.
        BoxWithConstraints(
            Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing),
        ) {
            if (maxWidth > maxHeight) {
                LandscapeBody(
                    state = state,
                    paneHeight = maxHeight,
                    progress = animatedProgress,
                    scale = bump.value,
                    spoken = spoken,
                    onBack = onBack,
                    onCount = { count() },
                    onSelect = onSelect,
                    onLongPress = { sheet = TasbeehSheet.EditCustom(it) },
                    onAddCustom = { sheet = TasbeehSheet.NewCustom },
                    onReset = { sheet = TasbeehSheet.ResetConfirm },
                )
            } else {
                PortraitBody(
                    state = state,
                    progress = animatedProgress,
                    scale = bump.value,
                    spoken = spoken,
                    onBack = onBack,
                    onCount = { count() },
                    onSelect = onSelect,
                    onLongPress = { sheet = TasbeehSheet.EditCustom(it) },
                    onAddCustom = { sheet = TasbeehSheet.NewCustom },
                    onReset = { sheet = TasbeehSheet.ResetConfirm },
                )
            }
        }
        // iOS only: VoiceOver is told nothing when a focused element's value changes, so the count is
        // announced by a live region of its own (spec §1). 1 dp in the corner, drawing nothing and
        // taking no touch, last in traversal; composed once with the screen, so only its words change
        // and every change is announced (a node that appears is not a live region that changes).
        if (!focusedStateChangesAreSpoken) {
            Box(
                Modifier.align(Alignment.BottomEnd).size(1.dp).semantics {
                    liveRegion = LiveRegionMode.Polite
                    contentDescription = spoken.state
                },
            )
        }
    }

    when (val open = sheet) {
        null -> Unit
        TasbeehSheet.NewCustom -> CustomDhikrSheet(
            existing = null,
            onSubmit = { phrase, target -> onAddCustom(phrase, target); sheet = null },
            onDelete = {},
            onDismiss = { sheet = null },
        )

        is TasbeehSheet.EditCustom -> CustomDhikrSheet(
            existing = open.preset,
            onSubmit = { phrase, target -> onUpdateCustom(open.preset.id, phrase, target); sheet = null },
            onDelete = { onRemoveCustom(open.preset.id); sheet = null },
            onDismiss = { sheet = null },
        )

        TasbeehSheet.ResetConfirm -> ResetSheet(
            onReset = { onReset(); sheet = null },
            onDismiss = { sheet = null },
        )
    }
}

/**
 * What a screen reader hears of the counting surface (spec §1): its [name] when it is focused (the
 * dhikr, with the round from round 2), its [state] after every count (the count sentence), and its
 * [action]'s label, "Count". Equal for equal words, so the surface's semantics ([countingSemantics])
 * are kept until a word changes.
 */
private data class SpokenCount(val name: String, val state: String, val action: String)

/**
 * The counting surface as one node for a screen reader (spec §1): the dhikr and the count as its
 * state, with the hint, the ring's three lines and the part reminder cleared inside it. It goes after
 * the surface's `clickable`, whose action and label ("Count", its onClickLabel) are applied after
 * this one, as a node's chain is built tail to head, so a double-tap runs exactly what a tap runs.
 * No onClick here: the clickable's semantics would overwrite it. The bodies remember it per
 * [SpokenCount]: they recompose with every frame of a tap's bump, and a new one each frame would
 * rebuild the surface's semantics each frame while its words stay the same.
 */
private fun Modifier.countingSemantics(spoken: SpokenCount): Modifier = clearAndSetSemantics {
    contentDescription = spoken.name
    stateDescription = spoken.state
}

/**
 * Upright: the screen as it has always been — a header of two buttons with the screen's own name
 * between them, the whole middle of the page counting, the chips and Reset along the bottom.
 */
@Composable
private fun PortraitBody(
    state: TasbeehUiState,
    progress: Float,
    scale: Float,
    spoken: SpokenCount,
    onBack: () -> Unit,
    onCount: () -> Unit,
    onSelect: (String) -> Unit,
    onLongPress: (TasbeehPreset) -> Unit,
    onAddCustom: () -> Unit,
    onReset: () -> Unit,
) {
    Column(Modifier.fillMaxSize().contentWidth()) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            BackChevron(onBack)
            ScreenName(Modifier.weight(1f))
            GlyphButton(
                description = stringResource(Res.string.tasbeeh_add_custom),
                onClick = onAddCustom,
            )
        }

        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClickLabel = spoken.action,
                    onClick = onCount,
                )
                .then(remember(spoken) { Modifier.countingSemantics(spoken) }),
        ) {
            CounterStack(state, progress, scale, RingSize, Modifier.fillMaxSize())
        }

        ChipRow(state, onSelect = onSelect, onLongPress = onLongPress)
        TaqwaTextLink(
            stringResource(Res.string.tasbeeh_reset),
            onClick = onReset,
            modifier = Modifier.padding(top = 6.dp, bottom = 8.dp),
        )
    }
}

/**
 * Sideways: the thing being counted on the side the eye starts from, the things you choose with
 * on the other — the same split the Prayer screen makes when it is turned.
 *
 * **Everything up to the chips counts.** The two panes were equal once, which meant half a
 * landscape screen did nothing at all: someone counting while walking aims at the middle and
 * lands on a chip, or on the dead air beside one. The tap surface now runs from the start edge to
 * the chips column and from under the header row to the bottom of the screen — the stack is
 * merely centred inside it, so the empty margins above, below and beside it count too. Only the
 * chips column, which is the three things a tap must *not* do, and the header row are outside it.
 *
 * The header row is the one place this differs from the pane that came before it: the chevron used
 * to float over the counting surface, which counted a tap that missed it. Now that the row names
 * the screen as well, it is a row rather than a glyph — a name that counts when it is read is a
 * name you stop reading — so the surface begins beneath it.
 *
 * The column is a fixed [ChipColumnWidth] rather than a share of the screen: it needs the width
 * of its longest label and not one pixel more, and every pixel it does not take is counting
 * surface. The chips run down rather than across because the column's shape is a column, and
 * reading down a list is how a set is chosen from.
 *
 * [paneHeight] is the height the body gets. The ring takes what is left of it after the header
 * row, the dhikr block and the stack's own spacers, and never grows past the 196 dp it draws
 * upright.
 */
@Composable
private fun LandscapeBody(
    state: TasbeehUiState,
    paneHeight: Dp,
    progress: Float,
    scale: Float,
    spoken: SpokenCount,
    onBack: () -> Unit,
    onCount: () -> Unit,
    onSelect: (String) -> Unit,
    onLongPress: (TasbeehPreset) -> Unit,
    onAddCustom: () -> Unit,
    onReset: () -> Unit,
) {
    val diameter = minOf(RingSize, paneHeight - HeaderRowHeight - StackReserve).coerceAtLeast(96.dp)
    Row(Modifier.fillMaxSize()) {
        // Each pane is read as a whole (spec §1): a screen reader finishes the counting side before
        // it starts on the chips, rather than weaving the two together by height.
        Column(Modifier.weight(1f).fillMaxHeight().semantics { isTraversalGroup = true }) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                BackChevron(onBack)
                ScreenName(Modifier.weight(1f))
            }
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClickLabel = spoken.action,
                        onClick = onCount,
                    )
                    .then(remember(spoken) { Modifier.countingSemantics(spoken) }),
            ) {
                // The cap is on the stack's own content, not on the surface under it: the reading
                // stays the width it reads best at while the tap keeps the whole pane.
                CounterStack(state, progress, scale, diameter, Modifier.fillMaxHeight().contentWidth())
            }
        }
        Column(Modifier.width(ChipColumnWidth).fillMaxHeight().semantics { isTraversalGroup = true }) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                GlyphButton(
                    description = stringResource(Res.string.tasbeeh_add_custom),
                    onClick = onAddCustom,
                )
            }
            ChipColumn(state, onSelect, onLongPress, Modifier.weight(1f))
            TaqwaTextLink(
                stringResource(Res.string.tasbeeh_reset),
                onClick = onReset,
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(top = 6.dp, bottom = 8.dp),
            )
        }
    }
}

/**
 * The screen's own name beside the chevron, in the reader header's words and weight: the row used
 * to be a chevron, a hole and a plus, which named nothing — arriving from the Prayer header's
 * misbaha glyph, the only thing that said what had been opened was the dhikr itself.
 *
 * It is [TaqwaText.rowLabel] at extra-bold rather than the app's 24 sp [TaqwaText.screenTitle]:
 * this screen's subject is the ring in the middle of it, and a title big enough to compete with
 * the count would push the ring down the page. The reader makes the same trade for the same
 * reason, and the two headers now read as one family.
 */
@Composable
private fun ScreenName(modifier: Modifier = Modifier) {
    val colors = LocalTaqwaColors.current
    Text(
        stringResource(Res.string.tasbeeh_title),
        style = TaqwaText.rowLabel.copy(fontWeight = FontWeight.ExtraBold),
        color = colors.textPrimary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        // The screen's own name, as a heading: a screen reader can jump to it (spec §1).
        modifier = modifier.padding(horizontal = 4.dp).semantics { heading() },
    )
}

/**
 * The counted thing: the dhikr, the ring, the reminder and the hint, centred as a group rather
 * than pinned at the top with the ring floating in what is left — a dhikr held far from the ring
 * it belongs to read as two unrelated things with a hole between them.
 *
 * The gutter is on the blocks that need it, not on the column: the reminder row is the widest
 * thing on the page — three transliterations in capitals — and on a 402 pt iPhone the last of
 * them wrapped when it had to clear 24 dp a side too.
 */
@Composable
internal fun CounterStack(
    state: TasbeehUiState,
    progress: Float,
    scale: Float,
    diameter: Dp,
    modifier: Modifier,
) {
    val blocks: @Composable () -> Unit = {
        DhikrBlock(
            state.preset.parts[state.currentPart].dhikr,
            custom = state.preset.custom,
            modifier = Modifier.padding(horizontal = 24.dp),
        )
        Spacer(Modifier.height(28.dp))
        Counter(state, progress, scale, diameter)
        Spacer(Modifier.height(20.dp))
        // The row's height is held for a single-part preset too — drawn and then hidden rather
        // than measured into a constant, so the reserved slot is the row's own height whatever
        // the interface's face does to it. Without this the ring jumped by half the row every
        // time a chip swapped a set for a phrase.
        val multi = state.preset.parts.size > 1
        Box(
            if (multi) Modifier else Modifier.alpha(0f).clearAndSetSemantics {},
            contentAlignment = Alignment.Center,
        ) {
            PartReminder(state)
        }
        Spacer(Modifier.height(12.dp))
        TasbeehHint(visible = state.count == 0 && state.state.round == 1)
    }
    if (LocalDensity.current.fontScale <= 1f) {
        Column(
            modifier,
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) { blocks() }
        return
    }
    // Above the default text size (spec §7): the same blocks, each measured with the constraints
    // the column gives it (the height left after the blocks above it) and placed with the column's
    // own arrangement and alignment, so wherever the ring keeps its base this is the column, pixel
    // for pixel, overflow included (the blocks at the foot are squeezed, as the column squeezes
    // them). The one difference: the ring may also grow, for a line of its text that would cross the
    // stroke, into the height the blocks below it leave, and never into theirs, so a grown ring
    // cannot push the dhikr off the top or the hint off the bottom. The blocks below the ring are
    // measured as the column measures them under a ring of its base, which is the most room they
    // ever had. Both bodies give the stack a bounded height (it fills its counting surface).
    Layout(blocks, modifier) { measurables, constraints ->
        val bounded = constraints.hasBoundedHeight
        fun left(used: Int) = if (bounded) (constraints.maxHeight - used).coerceAtLeast(0) else Constraints.Infinity
        fun column(used: Int) = Constraints(maxWidth = constraints.maxWidth, maxHeight = left(used))
        val placeables = arrayOfNulls<Placeable>(measurables.size)
        var used = 0
        for (i in 0 until COUNTER_INDEX) {
            placeables[i] = measurables[i].measure(column(used))
            used += placeables[i]!!.height
        }
        // The old ring's height under the column: its base, or less where the column ran out first.
        val ringBefore = minOf(diameter.roundToPx(), left(used))
        val aboveRing = used
        used += ringBefore
        for (i in COUNTER_INDEX + 1 until measurables.size) {
            placeables[i] = measurables[i].measure(column(used))
            used += placeables[i]!!.height
        }
        val spare = left(used - ringBefore)
        val ring = measurables[COUNTER_INDEX].measure(column(aboveRing).copy(maxHeight = maxOf(ringBefore, spare)))
        placeables[COUNTER_INDEX] = ring
        val stack = placeables.map { it!! }
        val sizes = stack.map { it.height }.toIntArray()
        val width = maxOf(constraints.minWidth, stack.maxOf { it.width })
        val height = maxOf(constraints.minHeight, sizes.sum())
        val tops = IntArray(sizes.size)
        with(Arrangement.Center) { arrange(height, sizes, tops) }
        layout(width, height) {
            stack.forEachIndexed { i, p ->
                p.place(Alignment.CenterHorizontally.align(0, width - p.width, layoutDirection), tops[i])
            }
        }
    }
}

/**
 * "Tap anywhere to count", under the part line until the first count. Its 28 dp are held after it
 * leaves, so the ring does not slide up the screen when it does.
 *
 * Above the default text size the 28 dp are a minimum (accessibility round 2, spec §7): at twice the
 * size one line of it is taller than 28 dp, and on a 320 dp phone in French, Turkish, Indonesian,
 * Urdu and Bengali it takes two, so its foot was cut. There the hint stays composed after it leaves,
 * drawn at alpha 0 and cleared, as [CounterStack] holds the part row for a single phrase: the box
 * keeps the hint's own height, so the stack does not move at the first count or at a reset. At the
 * default size it is today's fixed 28 dp, which holds its one line in every interface, and the hint
 * is composed only while it shows.
 */
@Composable
internal fun TasbeehHint(visible: Boolean) {
    val colors = LocalTaqwaColors.current
    val large = LocalDensity.current.fontScale > 1f
    val height = if (large) Modifier.heightIn(min = 28.dp) else Modifier.height(28.dp)
    val hint: @Composable () -> Unit = {
        Text(
            stringResource(Res.string.tasbeeh_hint),
            style = TaqwaText.caption.copy(fontSize = 12.sp),
            color = colors.textTertiary,
            textAlign = TextAlign.Center,
        )
    }
    Box(height.padding(horizontal = 24.dp), contentAlignment = Alignment.Center) {
        if (large) {
            Box(if (visible) Modifier else Modifier.alpha(0f).clearAndSetSemantics {}) { hint() }
        } else if (visible) {
            hint()
        }
    }
}

/** [Counter]'s place among [CounterStack]'s blocks: the dhikr, its gap, then the ring. */
private const val COUNTER_INDEX = 2

/** The plus in the top corner, drawn and targeted exactly as [BackChevron] is at the other end. */
@Composable
private fun GlyphButton(description: String, onClick: () -> Unit) {
    val colors = LocalTaqwaColors.current
    Box(
        Modifier
            .padding(end = 8.dp, top = 8.dp)
            .size(44.dp)
            .clip(CircleShape)
            // A button (spec §1): the glyph is a Canvas, so the node has no semantics children and
            // Android names the role.
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(22.dp)) { drawPlus(colors.textPrimary) }
    }
}

/**
 * The phrase being said: the Arabic alone under an Arabic interface, with the transliteration and
 * the meaning beneath it under a Latin one (spec §4), and the meaning alone under Hindi. A custom phrase has neither in either
 * interface — it is shown exactly as it was typed.
 *
 * The face: a built-in dhikr is Arabic script in every interface, so it keeps the OS face (Manrope
 * ships no Arabic glyphs). A [custom] phrase can be in any script at all, and follows the interface
 * (spec rule 4): under a Latin-script interface it draws in Manrope, as it does on its preset
 * pill, with the platform filling in any letter Manrope lacks (an Arabic phrase typed under English
 * draws every glyph, which FieldFaceTest holds for the field that takes it). Under an Arabic, Urdu
 * or Bengali interface every phrase, custom or not, keeps the OS face as in 1.7.0 (rule 2).
 */
@Composable
internal fun DhikrBlock(dhikr: Dhikr, custom: Boolean, modifier: Modifier = Modifier) {
    val colors = LocalTaqwaColors.current
    val followsInterface = custom && isLatinScriptUi()
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        if (followsInterface) {
            Text(
                // A phrase of the reader's own may mix scripts: the letters Manrope lacks (an Arabic
                // phrase typed under English) keep the system face, run by run, as in 1.7.0.
                TaqwaText.mixed(dhikr.arabic),
                // face: a custom phrase under a Latin-script interface follows the interface (Manrope,
                // spec rule 4).
                style = TaqwaText.faced(TextStyle(fontSize = 30.sp, lineHeight = 48.sp, letterSpacing = 0.sp)),
                color = colors.textPrimary,
                textAlign = TextAlign.Center,
            )
        } else {
            Text(
                dhikr.arabic,
                // face: a built-in dhikr is Arabic script in every interface, and a phrase under an Arabic,
                // Urdu or Bengali interface keeps the OS face (spec rules 2 and 3).
                style = TextStyle(
                    // face: the OS face, which draws Arabic script (as above).
                    fontFamily = FontFamily.Default,
                    fontSize = 30.sp,
                    lineHeight = 48.sp,
                    // Explicitly none, not merely unset: an unset tracking inherits material3's 0.5sp
                    // from `bodyLarge`, and tracking on a cursive script measures wide and wraps.
                    letterSpacing = 0.sp,
                ),
                color = colors.textPrimary,
                textAlign = TextAlign.Center,
            )
        }
        // Under a Latin-script interface the phrase gets its transliteration and its meaning in
        // the interface's language. Under Hindi it gets its meaning alone (the owner's answer of
        // 5 December 2026: many Hindi readers do not read the Arabic): the Latin transliteration
        // would be a third script on the screen, and the preset label already names the phrase
        // in Devanagari (see dhikrLabel). An Arabic-script or Bengali interface shows the phrase
        // alone, named through the preset label.
        val language = uiLanguage()
        if (language.latinScript) {
            dhikr.transliteration?.let {
                Text(it, style = TaqwaText.caption.copy(fontSize = 13.sp), color = colors.textSecondary)
            }
        }
        if (language.latinScript || language == UiLanguage.HINDI) {
            dhikrMeaning(dhikr)?.let {
                Text(it, style = TaqwaText.caption.copy(fontSize = 12.sp), color = colors.textTertiary)
            }
        }
    }
}

/**
 * The ring and what it holds: the round above the count, the target below it.
 *
 * [diameter] is only ever smaller than [RingSize], when a sideways screen has less height to give
 * it; the three lines inside scale by the same factor, so a shrunken ring is the same ring seen
 * from further away rather than a small ring with upright-sized type spilling over its stroke.
 */
@Composable
internal fun Counter(state: TasbeehUiState, progress: Float, scale: Float, diameter: Dp = RingSize) {
    val colors = LocalTaqwaColors.current
    val format = LocalPlatformFormat.current
    // The floor is the count's: 28 sp is the smallest a number read at arm's length may be, and
    // the label and the caption stop shrinking with it rather than going on down to nothing.
    val k = (diameter / RingSize).coerceAtLeast(MinCountScale)
    val label = TaqwaText.sectionLabel
    // At the default text size the old `size(diameter)` box. Above it the ring grows only where one
    // of its three lines would cross the stroke, into whatever height [CounterStack] offers it
    // (spec §7); its lines keep the sizes they have, so the count is never smaller for the room.
    RingBox(
        base = diameter,
        room = Dp.Infinity,
        ring = { d -> RingArc(progress = progress, diameter = d, ticks = state.partEnds) },
    ) {
        Text(
            stringResource(Res.string.tasbeeh_round, format.localizedDigits(state.state.round)),
            style = label.copy(fontSize = label.fontSize * k),
            color = colors.accent,
            textAlign = TextAlign.Center,
        )
        Text(
            format.localizedDigits(state.count),
            // The countdown's own style, so the two rings show their number in one voice;
            // tabular figures come with it, which is what stops a count from 99 to 100
            // shuffling sideways.
            style = TaqwaText.countdown.copy(fontSize = CountSize * k),
            color = colors.textPrimary,
            modifier = Modifier.graphicsLayer { scaleX = scale; scaleY = scale },
        )
        Text(
            stringResource(Res.string.tasbeeh_of, format.localizedDigits(state.preset.total)),
            style = TaqwaText.caption.copy(fontSize = CaptionSize * k),
            color = colors.textSecondary,
        )
    }
}

/**
 * The three parts of a multi-part set under the ring: a filled dot for what is done and for where
 * you are, a hollow one for what is still to come, the current part in the accent.
 *
 * One row at the default text size, as always. Above it (accessibility round 2, spec §7) the same
 * parts flow onto a second line, centred, where the row would run off the screen: on a 320 dp phone
 * the Bengali row's last word was cut from 130 % and its last part was gone at twice the size, and
 * the Latin-script row, whose words shrink to fit only down to their default size, lost the end of
 * its last part (as it does at the default size, where it stays as it is). Each part keeps its dot,
 * its word and the separator after it together, so a line never ends on a lone dot; while the row
 * fits, its line is the row's to the pixel, every part the same height.
 */
@Composable
internal fun PartReminder(state: TasbeehUiState) {
    val colors = LocalTaqwaColors.current
    // The section label's 0.14 em is display tracking for a lone word; three of them in a row need
    // the mockup's tighter 0.08 em to fit a narrow phone. Arabic keeps none at all, as everywhere.
    val own = TaqwaText.sectionLabel.copy(fontSize = 10.sp).let {
        if (isLatinScriptUi()) it.copy(letterSpacing = 0.08.em) else it
    }
    val labels = state.preset.parts.map { dhikrLabel(it.dhikr) }
    val between = lineSeparator()
    BoxWithConstraints {
        val share = reminderShare(labels, between, LocalTextStyle.current.merge(own), constraints.maxWidth)
        val style = if (share == 1f) own else own.copy(fontSize = own.fontSize * share)
        val separator: @Composable () -> Unit = { Text(between, style = style, color = colors.textTertiary) }
        val part: @Composable (index: Int) -> Unit = { index ->
            val current = index == state.currentPart
            val done = index < state.currentPart
            val tint = if (current) colors.accent else colors.textTertiary
            Canvas(Modifier.size(ReminderDot)) {
                val radius = size.width / 2f
                if (current || done) {
                    drawCircle(tint, radius = radius)
                } else {
                    drawCircle(tint, radius = radius - size.width * 0.1f, style = Stroke(width = size.width * 0.2f))
                }
            }
            Spacer(Modifier.width(ReminderDotGap))
            Text(labels[index], style = style, color = tint, maxLines = 1)
        }
        if (LocalDensity.current.fontScale <= 1f) {
            Row(Modifier.padding(horizontal = ReminderGutter), verticalAlignment = Alignment.CenterVertically) {
                state.preset.parts.forEachIndexed { index, _ ->
                    if (index > 0) separator()
                    part(index)
                }
            }
        } else {
            FlowRow(
                Modifier.padding(horizontal = ReminderGutter),
                horizontalArrangement = Arrangement.Center,
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                state.preset.parts.forEachIndexed { index, _ ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        part(index)
                        if (index < state.preset.parts.lastIndex) separator()
                    }
                }
            }
        }
    }
}

private val ReminderGutter = 8.dp
private val ReminderDot = 6.dp
private val ReminderDotGap = 4.dp

/**
 * The share of its own size the reminder row's words are drawn at. 1 at the default text size,
 * which draws them as their style says, and wherever the row fits the [maxWidth] it has. At a
 * larger size, the largest share at which the whole row (its gutters, dots, separators and
 * [labels], in [style], with [separator] between them) fits on one line, and never less than the default size's, so a larger text
 * size never draws them smaller than the default does: in 1.7.0, at twice the size, "SUBHANALLAH ·
 * ALHAMDULILLAH · ALLAHU AKBAR" ran off the screen's edge. Only a Latin-script interface shrinks
 * them; Arabic, Urdu and Bengali are drawn exactly as 1.7.0 drew them (spec rule 2), as the
 * countdown ring's texts are.
 */
@Composable
private fun reminderShare(labels: List<String>, separator: String, style: TextStyle, maxWidth: Int): Float {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val floor = 1f / density.fontScale
    if (floor >= 1f || !isLatinScriptUi() || maxWidth == Constraints.Infinity) return 1f
    return remember(labels, separator, style, maxWidth, density, measurer) {
        val fixed = with(density) { (ReminderGutter * 2 + (ReminderDot + ReminderDotGap) * labels.size).toPx() }
        fun fits(share: Float): Boolean {
            val sized = style.copy(fontSize = style.fontSize * share)
            fun width(text: String) = measurer.measure(text, sized, softWrap = false, maxLines = 1).size.width
            return fixed + labels.sumOf { width(it) } + width(separator) * (labels.size - 1) <= maxWidth
        }
        fun share(step: Int) = 1f - (1f - floor) * step / ReminderShareSteps
        // The fewest steps down from the size asked for at which the row fits; a larger share only
        // ever needs more room, so the search halves.
        var low = 0
        var high = ReminderShareSteps
        while (low < high) {
            val mid = (low + high) / 2
            if (fits(share(mid))) high = mid else low = mid + 1
        }
        share(low)
    }
}

/** How finely [reminderShare] looks between the default size and the size asked for. */
private const val ReminderShareSteps = 32

/**
 * Every preset in spec §2's order, the selected one filled. A long press on one of the reader's
 * own opens its sheet — there is nowhere else to delete it from, and a chip has no room for a
 * second control.
 */
@Composable
private fun ChipRow(
    state: TasbeehUiState,
    onSelect: (String) -> Unit,
    onLongPress: (TasbeehPreset) -> Unit,
) {
    val listState = rememberLazyListState()
    // A phrase just added sits past the end of the row, and a selection you cannot see is worse
    // than no selection at all — so the row walks to whichever chip is selected. Keyed on the id,
    // not the index, so it moves when the selection changes and not when the list merely does.
    LaunchedEffect(state.preset.id) {
        val index = state.presets.indexOfFirst { it.id == state.preset.id }
        if (index >= 0) listState.animateScrollToItem(index)
    }
    LazyRow(
        // The row says how many chips there are (the lazy list's own collection info, one row of them
        // all) and each chip its own place in it, wherever the row is scrolled ([chipPlace]).
        Modifier.fillMaxWidth(),
        state = listState,
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        itemsIndexed(state.presets, key = { _, preset -> preset.id }) { index, preset ->
            PresetChip(
                preset = preset,
                selected = preset.id == state.preset.id,
                onSelect = onSelect,
                onLongPress = onLongPress,
                place = remember(index) { chipPlace(index, across = true) },
            )
        }
    }
}

/**
 * The same presets down the end column when the phone is turned: one chip a row, each keeping its
 * own width, the column scrolling if a reader has added enough of their own to fill it.
 *
 * The gutter is the narrow [ChipColumnGutter] rather than the usual 16 dp: the column is only as
 * wide as its longest label needs, and a wide gutter would spend that width on air and ellipsise
 * the label instead.
 */
@Composable
private fun ChipColumn(
    state: TasbeehUiState,
    onSelect: (String) -> Unit,
    onLongPress: (TasbeehPreset) -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    LaunchedEffect(state.preset.id) {
        val index = state.presets.indexOfFirst { it.id == state.preset.id }
        if (index >= 0) listState.animateScrollToItem(index)
    }
    LazyColumn(
        // One column of them all, each chip saying its place in it, as the row does.
        modifier.fillMaxWidth(),
        state = listState,
        contentPadding = PaddingValues(horizontal = ChipColumnGutter, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        // Start, not centre: a column of pills of seven different widths centred on one axis
        // reads as a heap. Against the pane's start edge they read as a list — and Start is the
        // right edge under an Arabic interface without a word of arrangement here.
        horizontalAlignment = Alignment.Start,
    ) {
        itemsIndexed(state.presets, key = { _, preset -> preset.id }) { index, preset ->
            PresetChip(
                preset = preset,
                selected = preset.id == state.preset.id,
                onSelect = onSelect,
                onLongPress = onLongPress,
                place = remember(index) { chipPlace(index, across = false) },
            )
        }
    }
}

/**
 * A chip's place among all the presets, the [index]th of them, in the row ([across]) or the column,
 * for a screen reader to say (spec §1). The list's own collection info says how many there are. The
 * row and the column are not a selectable group: under one, Android counts a chip's place among the
 * chips composed in the list as it is scrolled, over the chip's own (ui 1.12.1
 * `CollectionInfo.android.kt`, `setCollectionItemInfo`), and a phrase of the reader's own, the eighth
 * of eight, scrolled into view, was said to be "3 of 8". CMP 1.12.1 maps neither on iOS.
 */
private fun chipPlace(index: Int, across: Boolean): CollectionItemInfo =
    if (across) CollectionItemInfo(rowIndex = 0, rowSpan = 1, columnIndex = index, columnSpan = 1)
    else CollectionItemInfo(rowIndex = index, rowSpan = 1, columnIndex = 0, columnSpan = 1)

/**
 * One preset's pill: the same 44 dp target and the same two faces in either orientation. [place] is
 * its place among the presets ([chipPlace]).
 */
@Composable
internal fun PresetChip(
    preset: TasbeehPreset,
    selected: Boolean,
    onSelect: (String) -> Unit,
    onLongPress: (TasbeehPreset) -> Unit,
    place: CollectionItemInfo? = null,
) {
    val colors = LocalTaqwaColors.current
    val shape = RoundedCornerShape(percent = 50)
    val label = presetLabel(preset)
    val editLabel = stringResource(Res.string.tasbeeh_custom_edit_title)
    Box(
        Modifier
            .height(44.dp)
            .clip(shape)
            .background(if (selected) colors.accent else colors.surface)
            .border(1.dp, if (selected) colors.accent else colors.hairline, shape)
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.RadioButton,
                onClick = { onSelect(preset.id) },
                onLongClick = if (preset.custom) ({ onLongPress(preset) }) else null,
            )
            // The chip as one childless node (spec §1, §5): Android names a role only on a node
            // with no semantics children (…DelegateCompat.android.kt:631), and the label is a Text
            // child, so it is cleared and the words set here. The chosen preset, its place among the
            // presets, and the long press as a named action: VoiceOver offers custom actions but not
            // a long press. Choosing the chosen chip again is a no-op (TasbeehViewModel.select), so
            // the click a selected radio button loses on Android costs nothing. The combinedClickable's
            // role, click and long click are applied after this, as the chain is built tail to head,
            // and survive it.
            .clearAndSetSemantics {
                text = AnnotatedString(label)
                this.selected = selected
                if (place != null) collectionItemInfo = place
                if (preset.custom) {
                    customActions = listOf(CustomAccessibilityAction(editLabel) { onLongPress(preset); true })
                }
            }
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        // The page's own ground on the amber fill — off-white in light, which is the mockup's
        // white, and near-black in dark, where the accent is bright enough that white on it is
        // barely legible. The same pairing the primary button uses for its label.
        val ink = if (selected) colors.background else colors.textPrimary
        // No family of its own: the pill follows the interface (spec rule 1; a phrase of the reader's
        // own is the interface's face too, rule 4), through the LocalTextStyle this Text inherits.
        // Ellipsis is a last resort, not a layout: the sideways column is sized so the longest
        // built-in label fits whole, and upright the row is unbounded. Only a phrase of the reader's
        // own, long enough to outrun the column, is ever cut — and being cut is better than the pill
        // running off the edge of the screen.
        if (preset.custom && isLatinScriptUi()) {
            // The reader's phrase may mix scripts: the letters Manrope lacks keep the system face.
            Text(
                TaqwaText.mixed(label),
                color = ink,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        } else {
            Text(label, color = ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/**
 * Phrase and target for a dhikr of the reader's own — the same two fields whether the phrase is
 * being written or rewritten, prefilled and headed "Edit dhikr" in the second case, with Delete
 * beneath the button.
 *
 * It used to show an existing phrase as a heading and nothing but Delete, which made the sheet a
 * confirmation rather than a way in: a target typed as 33 out of habit and meant as 100 could only
 * be fixed by deleting the phrase and typing it again, count and all. The phrase is in the field
 * now, where it can be corrected, and the heading is the screen's own title.
 *
 * [onSubmit] is Add or Save by the same rule either way, since the store accepts the same two
 * things from both: something left once the phrase is trimmed, and a target inside 1..1000.
 */
@Composable
private fun CustomDhikrSheet(
    existing: TasbeehPreset?,
    onSubmit: (String, Int) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalTaqwaColors.current
    // Keyed on nothing: the sheet is composed afresh for each opening, so an edit begins at what
    // is stored and an add at the blank phrase and the 100 every built-in now counts to. A
    // prefilled target is a target that need not be thought about: the field is already right for
    // a phrase said a hundred times, and typing over it is one gesture for anyone who means 33.
    var phrase by remember { mutableStateOf(existing?.parts?.first()?.dhikr?.arabic.orEmpty()) }
    var target by remember { mutableStateOf(existing?.total?.toString() ?: DEFAULT_TARGET.toString()) }
    val bounded = target.toIntOrNull()?.takeIf { it in 1..MAX_TARGET }
    // Exactly the store's own two conditions, so the button is live only where the store would
    // accept: a phrase with something in it once trimmed, and a target inside 1..1000.
    val trimmed = phrase.trim()
    val valid = trimmed.isNotEmpty() && bounded != null

    TaqwaBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp)
                .windowInsetsPadding(WindowInsets.navigationBars),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                stringResource(
                    if (existing == null) Res.string.tasbeeh_custom_title else Res.string.tasbeeh_custom_edit_title,
                ),
                style = TaqwaText.screenTitle.copy(fontSize = 20.sp),
                color = colors.textPrimary,
            )
            SheetField(
                label = stringResource(Res.string.tasbeeh_custom_phrase),
                value = phrase,
                onValueChange = { phrase = it.takeCodePoints(MAX_PHRASE) },
                numeric = false,
            )
            SheetField(
                label = stringResource(Res.string.tasbeeh_custom_target),
                value = target,
                // Four digits is 1000, the largest target the store keeps; anything longer
                // could only be typed to be clamped away on the way in.
                onValueChange = { typed -> target = foldDigits(typed, 4) },
                numeric = true,
            )
            TaqwaPrimaryButton(
                stringResource(
                    if (existing == null) Res.string.tasbeeh_custom_add else Res.string.tasbeeh_custom_save,
                ),
                onClick = { onSubmit(trimmed, bounded ?: 1) },
                enabled = valid,
            )
            if (existing != null) {
                TaqwaCard {
                    TaqwaRow(
                        label = stringResource(Res.string.tasbeeh_custom_delete),
                        onClick = onDelete,
                        ripple = false,
                    )
                }
            }
        }
    }
}

/** The sheets' one text field: the city search's box, with its label above it. */
@Composable
internal fun SheetField(label: String, value: String, onValueChange: (String) -> Unit, numeric: Boolean) {
    val colors = LocalTaqwaColors.current
    val format = LocalPlatformFormat.current
    // A number is kept as ASCII and drawn in the interface's own digits; a phrase keeps its faces.
    val transformation = if (numeric) remember(format) { LocalDigitsTransformation(format) } else TaqwaText.mixedTyping()
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = TaqwaText.sectionLabel, color = colors.accent)
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(colors.surface)
                .border(1.dp, colors.hairline, RoundedCornerShape(18.dp))
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            // face: the interface's (spec rule 4): the reader's own phrase, and the target's digits, follow the
            // interface. Manrope under a Latin interface, and a phrase in Arabic in it draws in the system face,
            // run by run (TaqwaText.mixedTyping), as the whole field did in 1.7.0.
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                textStyle = TaqwaText.faced(TextStyle(fontSize = 17.sp, color = colors.textPrimary)),
                visualTransformation = transformation,
                singleLine = true,
                cursorBrush = SolidColor(colors.accent),
                keyboardOptions = KeyboardOptions(
                    keyboardType = if (numeric) KeyboardType.Number else KeyboardType.Text,
                    imeAction = ImeAction.Done,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** One line and one row: the only undoable-by-counting action on the screen asks first. */
@Composable
private fun ResetSheet(onReset: () -> Unit, onDismiss: () -> Unit) {
    val colors = LocalTaqwaColors.current
    TaqwaBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp)
                .windowInsetsPadding(WindowInsets.navigationBars),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                stringResource(Res.string.tasbeeh_reset_confirm),
                style = TaqwaText.rowLabel,
                color = colors.textPrimary,
            )
            TaqwaCard {
                TaqwaRow(label = stringResource(Res.string.tasbeeh_reset), onClick = onReset, ripple = false)
            }
        }
    }
}

/** The store's own ceiling, restated here only to grey the Add button out before it is hit. */
private const val MAX_TARGET = 1000
private const val MAX_PHRASE = 60

/** What a new phrase is counted to until someone says otherwise — every built-in's target. */
private const val DEFAULT_TARGET = 100

/** A chip's words: the built-in's resource, or the reader's own phrase exactly as typed. */
@Composable
private fun presetLabel(preset: TasbeehPreset): String =
    presetLabelRes(preset.id)?.let { stringResource(it) } ?: preset.parts.first().dhikr.arabic

/**
 * The reminder row's words: the transliteration in capitals under a Latin interface, and the
 * chip's own Arabic under an Arabic one — the same words the chips use, so the row reads as the
 * set the chip names rather than as three new phrases. Dhikr ids and the built-in preset ids for
 * the single-dhikr presets are the same strings, which is what makes one lookup serve both.
 */
@Composable
private fun dhikrLabel(dhikr: Dhikr): String = if (isLatinScriptUi()) {
    dhikr.transliteration?.uppercaseIn(uiLanguage()) ?: dhikr.arabic
} else {
    presetLabelRes(dhikr.id)?.let { stringResource(it) } ?: dhikr.arabic
}

/**
 * A dhikr as a screen reader says it (spec §1): the transliteration under a Latin-script UI, the
 * Arabic under an Arabic-script one, the chip's own words under Bengali, a phrase of the reader's
 * own as typed. Dhikr is readable by the owner's rule; the meaning is left out to keep it short.
 */
@Composable
internal fun spokenDhikr(dhikr: Dhikr): String = when {
    isLatinScriptUi() -> dhikr.transliteration ?: presetLabelRes(dhikr.id)?.let { stringResource(it) } ?: dhikr.arabic
    uiLanguage().arabicScript -> dhikr.arabic
    else -> presetLabelRes(dhikr.id)?.let { stringResource(it) } ?: dhikr.arabic
}

/**
 * The counting surface's name (spec §1): the dhikr being counted, and from round 2 the round, which
 * the ring shows at every count ("ROUND 3") and the cleared surface would otherwise hide. Spoken on
 * focus only, so the counts stay three words. Round 1 is the start and is not said.
 */
@Composable
internal fun tasbeehName(state: TasbeehUiState): String {
    val name = spokenDhikr(state.preset.parts[state.currentPart].dhikr)
    val round = state.state.round
    return if (round > 1) {
        stringResource(Res.string.tasbeeh_a11y_name_round, name, LocalPlatformFormat.current.localizedDigits(round))
    } else {
        name
    }
}

/** The counting surface's state (spec §1), from [countMoment]. */
@Composable
internal fun tasbeehStateText(state: TasbeehUiState): String {
    val format = LocalPlatformFormat.current
    val count = stringResource(
        Res.string.tasbeeh_a11y_count,
        format.localizedDigits(state.count),
        format.localizedDigits(state.preset.total),
    )
    return when (val moment = countMoment(state.count, state.state.round, TasbeehEngine.partEnds(state.preset))) {
        CountMoment.Plain -> count
        is CountMoment.PartDone ->
            stringResource(Res.string.tasbeeh_a11y_next, count, spokenDhikr(state.preset.parts[moment.nextPart].dhikr))
        CountMoment.SetDone -> stringResource(Res.string.tasbeeh_a11y_set_complete, count)
        CountMoment.NewRound -> stringResource(Res.string.tasbeeh_a11y_round, count, format.localizedDigits(state.state.round))
    }
}

/** A built-in phrase's meaning in the interface language; a phrase of the reader's own has none. */
@Composable
private fun dhikrMeaning(dhikr: Dhikr): String? = when (dhikr.id) {
    "subhanallah" -> stringResource(Res.string.dhikr_meaning_subhanallah)
    "alhamdulillah" -> stringResource(Res.string.dhikr_meaning_alhamdulillah)
    "allahu_akbar" -> stringResource(Res.string.dhikr_meaning_allahu_akbar)
    "astaghfirullah" -> stringResource(Res.string.dhikr_meaning_astaghfirullah)
    "la_ilaha_illallah" -> stringResource(Res.string.dhikr_meaning_la_ilaha_illallah)
    "subhanallahi_wa_bihamdihi" -> stringResource(Res.string.dhikr_meaning_subhanallahi_wa_bihamdihi)
    else -> dhikr.meaning
}

private fun presetLabelRes(id: String): StringResource? = when (id) {
    "after_prayer" -> Res.string.tasbeeh_preset_after_prayer
    "subhanallah" -> Res.string.tasbeeh_preset_subhanallah
    "alhamdulillah" -> Res.string.tasbeeh_preset_alhamdulillah
    "allahu_akbar" -> Res.string.tasbeeh_preset_allahu_akbar
    "astaghfirullah" -> Res.string.tasbeeh_preset_astaghfirullah
    "la_ilaha_illallah" -> Res.string.tasbeeh_preset_la_ilaha_illallah
    "subhanallahi_wa_bihamdihi" -> Res.string.tasbeeh_preset_subhanallahi_wa_bihamdihi
    else -> null
}

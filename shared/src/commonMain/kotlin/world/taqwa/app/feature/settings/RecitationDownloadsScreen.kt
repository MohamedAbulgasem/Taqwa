package world.taqwa.app.feature.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrain
import androidx.compose.ui.unit.max
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jetbrains.compose.resources.stringResource
import world.taqwa.app.design.LocalTaqwaColors
import world.taqwa.app.design.TaqwaText
import world.taqwa.app.design.components.CardDivider
import world.taqwa.app.design.components.TaqwaBottomSheet
import world.taqwa.app.design.components.TaqwaPrimaryButton
import world.taqwa.app.design.components.TaqwaTextLink
import world.taqwa.app.feature.recitation.dataSize
import world.taqwa.app.feature.quran.widestFirst
import world.taqwa.app.i18n.LocalPlatformFormat
import world.taqwa.app.i18n.isRtlLocale
import world.taqwa.app.resources.Res
import world.taqwa.app.resources.recitation_cancel
import world.taqwa.app.resources.recitation_downloads_a11y_delete
import world.taqwa.app.resources.recitation_downloads_confirm
import world.taqwa.app.resources.recitation_downloads_delete
import world.taqwa.app.resources.recitation_downloads_delete_all
import world.taqwa.app.resources.recitation_downloads_empty

/**
 * One downloaded surah, already resolved: the screen holds no database and no manifest, exactly
 * as the player bar and the download sheet do not.
 */
data class DownloadedSurah(val number: Int, val name: String, val bytes: Long)

/**
 * Settings › Recitation › **Downloads**, for one reciter (spec §5.6): what of this voice is on
 * the phone, one row per surah, with a delete on each and one for the lot.
 *
 * **Delete is a text button and a confirm sheet**, not a swipe and not a long-press. The app's two
 * existing deletes are a bookmark (a filled glyph you tap to un-keep, instant and re-doable in one
 * tap) and a dhikr of your own (long-pressed open, because there is nowhere else to edit it from).
 * Neither fits: 58 MB fetched over a phone connection is not undone in one tap, and a list nobody
 * has been taught to long-press would hide the only thing this screen exists to do. So the row
 * says the word, and the sheet says the size — which is the fact the reader is actually deciding on.
 */
@Composable
fun RecitationDownloadsScreen(
    reciterName: String,
    surahs: List<DownloadedSurah>,
    totalBytes: Long,
    onBack: () -> Unit,
    onDelete: (Int) -> Unit,
    onDeleteAll: () -> Unit,
) {
    val colors = LocalTaqwaColors.current
    var confirm by remember { mutableStateOf<Confirm?>(null) }

    SettingsScaffold(reciterName, onBack) {
        if (surahs.isEmpty()) {
            SettingsNote(stringResource(Res.string.recitation_downloads_empty))
            return@SettingsScaffold
        }
        val numberColumn = numberColumnWidth()
        val beside = if (numberColumn > NumberColumn) besideTheNumber(surahs) else 0
        SettingsCard {
            surahs.forEachIndexed { index, surah ->
                if (index > 0) CardDivider()
                SurahRow(surah, numberColumn, beside) { confirm = Confirm.One(surah) }
            }
        }
        Spacer(Modifier.height(14.dp))
        SettingsCard {
            Box(
                Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { confirm = Confirm.All },
                    )
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(
                    stringResource(Res.string.recitation_downloads_delete_all),
                    style = TaqwaText.rowLabel.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.textSecondary,
                )
            }
        }
    }

    // Outside the scaffold, so the sheet is not inside the scroller it is covering.
    val open = confirm
    if (open != null) {
        val bytes = when (open) {
            is Confirm.One -> open.surah.bytes
            Confirm.All -> totalBytes
        }
        DeleteConfirmSheet(
            bytes = bytes,
            onDismiss = { confirm = null },
            onConfirm = {
                when (open) {
                    is Confirm.One -> onDelete(open.surah.number)
                    Confirm.All -> onDeleteAll()
                }
                confirm = null
            },
        )
    }
}

/** Which delete is being confirmed. */
private sealed interface Confirm {
    data class One(val surah: DownloadedSurah) : Confirm
    data object All : Confirm
}

/**
 * "36  Ya-Sin        6.1 MB   Delete" — number, name, size, and the word.
 *
 * Two stops for a screen reader, where it was four and the last said only "Delete" (audit
 * sr-rows): the name says "36, Ya-Sin, 6.1 MB" and Delete says "Delete Ya-Sin, 6.1 MB". Semantics
 * only, on the three texts and the box as they are: a wrapper `Row` around the texts would centre
 * them in two steps, and where both remainders are odd the number and the size would move down a
 * pixel at the default text size. [numberColumn] and [beside] are the list's ([numberColumnWidth],
 * [besideTheNumber]).
 */
@Composable
internal fun SurahRow(surah: DownloadedSurah, numberColumn: Dp = NumberColumn, beside: Int = 0, onDelete: () -> Unit) {
    val colors = LocalTaqwaColors.current
    val format = LocalPlatformFormat.current
    val number = format.localizedDigits(surah.number)
    val size = dataSize(surah.bytes)
    val rowLabel = spokenParts(number, surah.name, size, rtl = isRtlLocale())
    val deleteLabel = stringResource(Res.string.recitation_downloads_a11y_delete, surah.name, size)
    Row(
        Modifier.fillMaxWidth().defaultMinSize(minHeight = 52.dp).padding(start = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            number,
            style = TaqwaText.caption,
            color = colors.textTertiary,
            maxLines = 1,
            textAlign = TextAlign.Start,
            // A fixed column, so 114 names start on one line rather than a ragged edge that
            // moves in and out by a digit — wide enough for three, with a gap after it, or
            // «112» sits against the L of Al-Ikhlas. Wider only at a large text size where three
            // digits no longer fit it ([numberColumnWidth]), and only where the row has the room
            // ([numberColumn]).
            // Said by the name, with the size.
            modifier = Modifier.numberColumn(numberColumn, beside).padding(end = NumberGap).clearAndSetSemantics {},
        )
        Text(
            surah.name,
            style = TaqwaText.rowLabel,
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            // Its own text stays, so the row is still found by its name; the description is what
            // both screen readers say in its place.
            modifier = Modifier.weight(1f).semantics { contentDescription = rowLabel },
        )
        Text(
            size,
            style = TaqwaText.caption,
            color = colors.textSecondary,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = SizePadding).clearAndSetSemantics {},
        )
        Box(
            Modifier
                .defaultMinSize(minWidth = DeleteMinWidth, minHeight = 44.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    role = Role.Button,
                    onClick = onDelete,
                )
                // One childless node: Android names the role only on one, and CMP no longer adds
                // the drawn word to the label ("Delete Ya-Sin, 6.1 MB, Delete").
                .clearAndSetSemantics { contentDescription = deleteLabel }
                .padding(horizontal = DeletePadding),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                stringResource(Res.string.recitation_downloads_delete),
                style = deleteStyle(),
                color = colors.textSecondary,
                maxLines = 1,
            )
        }
    }
}

/** The Delete word's style in a row. */
@Composable
private fun deleteStyle(): TextStyle = TaqwaText.caption.copy(fontWeight = FontWeight.SemiBold, fontSize = 13.sp)

/** The number column's width at the default text size: three digits and [NumberGap]. */
private val NumberColumn = 40.dp

/** The room after a row's number, inside [NumberColumn]. */
private val NumberGap = 6.dp

/** The room on each side of a row's size. */
private val SizePadding = 10.dp

/** The room on each side of a row's Delete, and the least width of its target. */
private val DeletePadding = 12.dp
private val DeleteMinWidth = 44.dp

/**
 * The number's column: [column] wide, or, where [column] is wider than [NumberColumn], that only where
 * the row still has [beside] pixels after it ([besideTheNumber]), and [NumberColumn] where it has not,
 * so the row is laid out as before round 2 (spec §7: in Urdu at 200 % on a 360 dp phone the wider
 * column left the name no width, its node, which carries the row's words, left the tree a screen
 * reader is given, and the Delete was cut). Every row has the same width and the same [beside], so
 * every row makes the same choice and the names still start at one edge. The number is a row's first
 * child, so the most it may be is the row's own width inside its padding.
 */
private fun Modifier.numberColumn(column: Dp, beside: Int): Modifier =
    if (column <= NumberColumn) {
        width(column)
    } else {
        layout { measurable, constraints ->
            val wide = column.roundToPx()
            val px = if (constraints.maxWidth - wide >= beside) wide else NumberColumn.roundToPx()
            val placeable = measurable.measure(constraints.constrain(Constraints(minWidth = px, maxWidth = px)))
            layout(placeable.width, placeable.height) { placeable.place(0, 0) }
        }
    }

/**
 * What a row needs after a widened number column, in whole pixels, as the row lays them out: the
 * widest of [surahs]' sizes with its padding, the Delete with its padding (at least [DeleteMinWidth]),
 * and one pixel for the name, so that its node stays in the tree with the row's words.
 */
@Composable
private fun besideTheNumber(surahs: List<DownloadedSurah>): Int {
    val density = LocalDensity.current
    val sizes = surahs.map { dataSize(it.bytes) }
    val sizeStyle = TaqwaText.caption
    val delete = stringResource(Res.string.recitation_downloads_delete)
    val style = deleteStyle()
    val measurer = rememberTextMeasurer()
    return remember(sizes, sizeStyle, delete, style, density, measurer) {
        fun width(text: String, style: TextStyle) = measurer.measure(text, style, softWrap = false, maxLines = 1).size.width
        val widest = if (sizes.isEmpty()) 0 else width(sizes[measurer.widestFirst(sizes, sizeStyle).first()], sizeStyle)
        with(density) {
            val size = widest + SizePadding.roundToPx() * 2
            val deleteBox = maxOf(DeleteMinWidth.roundToPx(), width(delete, style) + DeletePadding.roundToPx() * 2)
            size + deleteBox + 1
        }
    }
}

/**
 * The number column every row shares. [NumberColumn] at the default text size, as always, and above
 * it for as long as every number fits its 34 dp. Past that (accessibility round 2, spec §7), as wide
 * as the widest number from 1 to 114 in the interface's digits plus [NumberGap], so each stays on its
 * line and every name still starts at one edge: at 150 % "100" wrapped and showed "10". The widest,
 * not "114": the digits are proportional, and "100" and "106" are wider than "114" in Manrope and in
 * the Arabic and Bengali faces. A row takes it only where it leaves the rest of the row its room
 * ([numberColumn]).
 */
@Composable
internal fun numberColumnWidth(): Dp {
    val density = LocalDensity.current
    if (density.fontScale <= 1f) return NumberColumn
    val format = LocalPlatformFormat.current
    val style = TaqwaText.caption
    val measurer = rememberTextMeasurer()
    val widest = remember(format, style, density, measurer) {
        // The widest found from one layout of all 114, a line each (one layout each took some 6 ms on
        // the simulator), then its own width in whole pixels, as each was measured before.
        val numbers = (1..114).map { format.localizedDigits(it) }
        val first = measurer.widestFirst(numbers, style).first()
        measurer.measure(numbers[first], style, softWrap = false, maxLines = 1).size.width
    }
    // The gap added in whole pixels, as the row's padding takes it, so the number is left exactly
    // its own width at every density.
    return max(NumberColumn, with(density) { (widest + NumberGap.roundToPx()).toDp() })
}

/** "Delete 298 MB?" — the size is the whole question, so it is the whole heading. */
@Composable
private fun DeleteConfirmSheet(bytes: Long, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val colors = LocalTaqwaColors.current
    TaqwaBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp)
                .windowInsetsPadding(WindowInsets.navigationBars),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                stringResource(Res.string.recitation_downloads_confirm, dataSize(bytes)),
                style = TaqwaText.screenTitle.copy(fontSize = 20.sp),
                color = colors.textPrimary,
            )
            TaqwaPrimaryButton(stringResource(Res.string.recitation_downloads_delete), onConfirm)
            TaqwaTextLink(stringResource(Res.string.recitation_cancel), onDismiss)
        }
    }
}

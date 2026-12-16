package world.taqwa.app.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jetbrains.compose.resources.stringResource
import world.taqwa.app.design.LocalTaqwaHighContrast
import world.taqwa.app.design.PreviewWallpaper
import world.taqwa.app.design.TaqwaText
import world.taqwa.app.design.mixed
import world.taqwa.app.domain.ObligatoryPrayers
import world.taqwa.app.domain.Prayer
import world.taqwa.app.domain.WidgetBackground
import world.taqwa.app.i18n.LocalPlatformFormat
import world.taqwa.app.i18n.PlatformFormat
import world.taqwa.app.i18n.PrayerNaming
import world.taqwa.app.i18n.clockLine
import world.taqwa.app.i18n.isLatinScriptUi
import world.taqwa.app.i18n.localizedPrayerName
import world.taqwa.app.widget.WidgetContent
import world.taqwa.app.widget.WidgetDigits
import world.taqwa.app.widget.WidgetMirrorWriter
import world.taqwa.app.widget.WidgetPalette
import world.taqwa.app.widget.WidgetPaletteColors
import world.taqwa.app.widget.WidgetPrayerRow
import world.taqwa.app.widget.pictureDrawsSunrise
import world.taqwa.app.widget.usesNativeDigits
import kotlin.math.ceil

/** The preview cards' height. Both cards share it; the wide one is what is left of the row. */
private val CardHeight = 100.dp

/**
 * Both home-screen widgets, small and wide, side by side over a neutral wallpaper swatch, drawn
 * with the same [WidgetPalette] colours the real widgets resolve. Onboarding shows it to say
 * "this exists"; Settings › Widgets shows it to say "this is what your background choice looks
 * like".
 * The cards are Compose stand-ins, not the widgets themselves, so they only need to be faithful
 * in proportion, colour, content and face: each text is drawn in the face the real widget has on
 * this phone ([widgetPictured]), the app's Manrope on the iPhone and the system font on Android,
 * whose prayer widget cannot load the app's font (spec rules 7 to 9).
 *
 * Under a Latin-script interface the cards are drawn at the default text size whatever the
 * reader's: they are a picture of a widget at a fixed size, and their words cannot grow inside it.
 * In 1.7.0 and in Manrope, at a larger text size the names ran into the times, the small card's
 * "Maghrib in" ended in an ellipsis and at twice the size the list was a heap of overlapping words.
 * Arabic, Urdu and Bengali draw the cards as 1.7.0 did (spec rule 2), at the phone's text size, as
 * do Persian and Hindi, except where a text would be cut there: then it is drawn smaller, down to
 * half its size ([smallCardShare], [countdownBlockFor], [fiveRowsShareFor]).
 */
@Composable
fun WidgetPreview(
    background: WidgetBackground,
    systemIsDark: Boolean,
    content: WidgetContent?,
    modifier: Modifier = Modifier,
    /** The swatch's corners: Settings › Widgets sets it inside a card, where it is inset and
     * rounds less than the card around it. */
    corner: Dp = 18.dp,
) {
    // The phone's contrast setting, as the real widgets read it (accessibility round 2, spec §6).
    val colors = WidgetPalette.colorsFor(background, systemIsDark, LocalTaqwaHighContrast.current)
    val shown = content ?: sampleWidgetContent()
    val density = LocalDensity.current
    val pictured = if (density.fontScale != 1f && isLatinScriptUi()) Density(density.density, fontScale = 1f) else density
    CompositionLocalProvider(LocalDensity provides pictured) {
        Row(
            modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(corner))
                .background(PreviewWallpaper)
                .padding(14.dp)
                // Its sample times are not times (audit sr-noise), and every caller says what the
                // picture is: Settings › Widgets by the card's label and title, onboarding's widget
                // step by its headline. Cleared here, inside the component, so every caller gets it.
                .clearAndSetSemantics {},
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SmallCard(clockLines(shown), colors, Modifier.size(CardHeight))
            WideCard(shown, colors, Modifier.weight(1f).height(CardHeight))
        }
    }
}

@Composable
private fun WidgetSurface(colors: WidgetPaletteColors, modifier: Modifier, content: @Composable () -> Unit) {
    Box(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Color(colors.backgroundArgb).copy(alpha = colors.backgroundAlpha)),
        contentAlignment = Alignment.Center,
    ) { content() }
}

/**
 * The small card: the label, the countdown and the time under it, each on one line, stacked in the
 * [CardHeight] box less its [SmallPadding] all round, at one share of their sizes ([smallCardShare]):
 * their own wherever the three fit, as at the default text size in every language, else the largest
 * that does, so the time under the countdown stays whole where the picture follows a larger text
 * size. They are measured in exactly the styles the Texts draw with.
 */
@Composable
private fun SmallCard(content: WidgetContent, colors: WidgetPaletteColors, modifier: Modifier) {
    val labelStyle = widgetPictured(TaqwaText.caption.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold))
    val numberStyle = widgetPictured(TaqwaText.countdown.copy(fontSize = 30.sp, fontWeight = FontWeight.Normal))
    val clockStyle = widgetPictured(TaqwaText.caption.copy(fontSize = 11.sp))
    val countdown = previewCountdown(content.countdownMinutes)
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val share = remember(content.countdownLabel, countdown, content.nextClockTime, labelStyle, numberStyle, clockStyle, density, measurer) {
        val room = with(density) { CardHeight.roundToPx() - 2 * SmallPadding.roundToPx() }
        smallCardShare(room, room) { share ->
            listOf(
                content.countdownLabel to labelStyle, countdown to numberStyle, content.nextClockTime to clockStyle,
            ).map { (text, style) ->
                measurer.measure(text, style.shrunkTo(share), softWrap = false, maxLines = 1).size.let { LineBox(it.width, it.height) }
            }
        }
    }
    WidgetSurface(colors, modifier) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(SmallPadding)) {
            Text(
                content.countdownLabel,
                style = labelStyle.shrunkTo(share),
                color = Color(colors.accentArgb),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                countdown,
                style = numberStyle.shrunkTo(share),
                color = Color(colors.textArgb),
                maxLines = 1,
            )
            Text(
                content.nextClockTime,
                style = clockStyle.shrunkTo(share),
                color = Color(colors.textArgb).copy(alpha = colors.secondaryAlpha(0.62f)),
                maxLines = 1,
            )
        }
    }
}

/** Inside the small card, all round. */
private val SmallPadding = 6.dp

@Composable
private fun WideCard(content: WidgetContent, colors: WidgetPaletteColors, modifier: Modifier) {
    // With Show sunrise on, the list offers Sunrise after Fajr where this platform's own wide widget
    // would draw it in the cell the picture stands for, at the size the picture is drawn at (widget
    // sunrise, D2): the widget's own decision. With the setting off the content carries no sunrise.
    val density = LocalDensity.current
    val format = LocalPlatformFormat.current
    val offersSunrise = content.sunrise != null && remember(content, density, format) {
        pictureDrawsSunrise(content, density.fontScale, format.languageTag(), format.usesNativeDigits()) { sp ->
            with(density) { sp.sp.toDp().value }
        }
    }
    // The times as their lines draw them ([clockLine]); the sunrise decision above is the real
    // widget's, so it reads the content as the widget has it.
    val drawn = clockLines(content)
    val latin = isLatinScriptUi()
    val regular = widgetPictured(TaqwaText.caption.copy(fontSize = RowSize, fontWeight = FontWeight.Normal))
    val bold = widgetPictured(TaqwaText.caption.copy(fontSize = RowSize, fontWeight = FontWeight.Bold))
    val countdown = previewCountdown(drawn.countdownMinutes)
    val labelStyle = widgetPictured(TaqwaText.caption.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold))
    val numberStyle = widgetPictured(TaqwaText.countdown.copy(fontSize = 26.sp, fontWeight = FontWeight.Normal))
    val clockStyle = widgetPictured(TaqwaText.caption.copy(fontSize = 10.sp))
    WidgetSurface(colors, modifier) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = WideVerticalPadding)) {
            val fiveNames = drawn.rows.map { if (latin) TaqwaText.mixed(it.displayName) else AnnotatedString(it.displayName) }
            val block = countdownBlock(
                drawn.countdownLabel, countdown, drawn.nextClockTime, labelStyle, numberStyle, clockStyle,
                drawn.rows, fiveNames, regular, bold, constraints,
            )
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                // The countdown column is sized to its own text rather than to a share of the row:
                // "5:36" is one unbreakable word, so its minimum intrinsic width is exactly what it
                // needs, whatever face the UI language resolves — the system Arabic digits on iOS are
                // wider than Manrope's and a fixed share clipped them to "5:3". The list keeps the
                // rest, which is still the larger share and still shows its bilingual names whole.
                // Where its label's two lines would push the time under the countdown out of the
                // card, the column is drawn as [countdownBlock] says: the label on one line, or the
                // three lines smaller.
                val oneLine = block.labelOnOneLine?.let { with(density) { it.toDp() } }
                Column((if (oneLine != null) Modifier.widthIn(min = oneLine) else Modifier).width(IntrinsicSize.Min)) {
                    Text(
                        drawn.countdownLabel,
                        style = labelStyle.shrunkTo(block.share),
                        color = Color(colors.accentArgb),
                        maxLines = if (oneLine != null) 1 else 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        countdown,
                        style = numberStyle.shrunkTo(block.share),
                        color = Color(colors.textArgb),
                        maxLines = 1,
                    )
                    Text(
                        drawn.nextClockTime,
                        style = clockStyle.shrunkTo(block.share),
                        color = Color(colors.textArgb).copy(alpha = colors.secondaryAlpha(0.62f)),
                        maxLines = 1,
                    )
                }
                Spacer(Modifier.width(ColumnGap))
                BoxWithConstraints(Modifier.weight(1f).fillMaxHeight()) {
                    WideCardList(drawn, colors, offersSunrise, latin, regular, bold, constraints)
                }
            }
        }
    }
}

/** The wide card's list of the day's prayers, in its [constraints] beside the countdown column. */
@Composable
private fun WideCardList(
    content: WidgetContent,
    colors: WidgetPaletteColors,
    offersSunrise: Boolean,
    latin: Boolean,
    regular: TextStyle,
    bold: TextStyle,
    constraints: Constraints,
) {
    // The six rows, where the widget would draw Sunrise and the six fit this picture at
    // one size for all, at least half their own (sixRowsShare); else the five, as with
    // Show sunrise off.
    val six = if (offersSunrise) content.listRows(withSunrise = true) else null
    val sixShare = six?.let { sixRows ->
        val sixNames = sixRows.map { if (latin) TaqwaText.mixed(it.displayName) else AnnotatedString(it.displayName) }
        sixRowsShare(sixRows, sixNames, regular, bold, constraints)
    }
    val rows = if (six != null && sixShare != null) six else content.rows
    // Under a Latin-script interface a name's Arabic ("Fajr · الفجر") is the system
    // face's, as the real iPhone widget draws it (TaqwaWidgetFont.text).
    val names = rows.map { if (latin) TaqwaText.mixed(it.displayName) else AnnotatedString(it.displayName) }
    // Measured in exactly the styles the Texts below draw with: a material3 Text given a
    // style draws that style in place of LocalTextStyle, not merged into it (merged, the
    // rows were measured with bodyLarge's 0.5 sp tracking they are not drawn with).
    val share = sixShare
        ?: if (latin) rowsShare(content.rows, names, regular, bold, constraints.maxWidth) else fiveRowsShare(content.rows, names, regular, bold, constraints)
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceEvenly) {
        rows.forEachIndexed { i, row ->
            val color = Color(if (row.isCurrent) colors.accentArgb else colors.textArgb)
            val style = (if (row.isCurrent) bold else regular).shrunkTo(share)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (latin) {
                    Text(
                        names[i], style = style, color = color, maxLines = 1, softWrap = false,
                        overflow = TextOverflow.Visible, modifier = Modifier.weight(1f),
                    )
                } else {
                    Text(
                        row.displayName, style = style, color = color, maxLines = 1, softWrap = false,
                        overflow = TextOverflow.Visible, modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.width(RowGap))
                Text(row.clockTime, style = style, color = color, maxLines = 1)
            }
        }
    }
}

/** The list's words' own size. */
private val RowSize = 9.sp

/** Between a row's name and its time. */
private val RowGap = 4.dp

/** The wide card's padding above and below its column and its list. */
private val WideVerticalPadding = 8.dp

/** [content] with each time a line draws as [clockLine] writes it: the next prayer's and every row's, Sunrise's too. */
private fun clockLines(content: WidgetContent): WidgetContent = content.copy(
    nextClockTime = clockLine(content.nextClockTime),
    rows = content.rows.map { it.copy(clockTime = clockLine(it.clockTime)) },
    sunrise = content.sunrise?.let { it.copy(clockTime = clockLine(it.clockTime)) },
)

private fun TextStyle.shrunkTo(share: Float): TextStyle = if (share == 1f) this else copy(fontSize = fontSize * share)

/** Between the wide card's countdown column and its list. */
private val ColumnGap = 8.dp

/**
 * The wide card's countdown column in the room [constraints] give its row, as [countdownBlockFor]
 * decides it from the column's texts ([label], [countdown] and [clock]) and the list's [rows]
 * ([names], in [regular], or [bold] for the current prayer), each measured here in exactly the
 * style its Text draws with.
 */
@Composable
private fun countdownBlock(
    label: String,
    countdown: String,
    clock: String,
    labelStyle: TextStyle,
    numberStyle: TextStyle,
    clockStyle: TextStyle,
    rows: List<WidgetPrayerRow>,
    names: List<AnnotatedString>,
    regular: TextStyle,
    bold: TextStyle,
    constraints: Constraints,
): CountdownBlock {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(label, countdown, clock, labelStyle, numberStyle, clockStyle, rows, names, regular, bold, constraints, density, measurer) {
        if (!constraints.hasBoundedHeight) return@remember CountdownBlock.AsDrawn
        fun oneLine(text: AnnotatedString, style: TextStyle) =
            measurer.measure(text, style, softWrap = false, maxLines = 1).size.let { LineBox(it.width, it.height) }
        fun oneLine(text: String, style: TextStyle) = oneLine(AnnotatedString(text), style)

        // The label at [share] of its size as the card lays it out: in the column's width, which is
        // its widest word's (its IntrinsicSize.Min), on two lines at most.
        fun wrapped(share: Float, number: LineBox, time: LineBox): Int {
            val labelAt = labelStyle.shrunkTo(share)
            val words = ceil(measurer.measure(label, labelAt).multiParagraph.intrinsics.minIntrinsicWidth).toInt()
            val width = maxOf(words, number.width, time.width)
            return measurer.measure(
                label, labelAt, overflow = TextOverflow.Ellipsis, maxLines = 2, constraints = Constraints(maxWidth = width),
            ).size.height
        }
        // The column's height at [share] of its sizes.
        fun tall(share: Float): Int {
            val number = oneLine(countdown, numberStyle.shrunkTo(share))
            val time = oneLine(clock, clockStyle.shrunkTo(share))
            return wrapped(share, number, time) + number.height + time.height
        }

        val number = oneLine(countdown, numberStyle)
        val time = oneLine(clock, clockStyle)
        val measures = CountdownMeasures(
            room = constraints.maxHeight,
            rowWidth = constraints.maxWidth,
            columnGap = with(density) { ColumnGap.roundToPx() },
            label = oneLine(label, labelStyle),
            labelWrapped = wrapped(1f, number, time),
            number = number,
            time = time,
            rows = rows.indices.map { i ->
                val style = if (rows[i].isCurrent) bold else regular
                RowWidths(oneLine(names[i], style).width, oneLine(rows[i].clockTime, style).width)
            },
            rowGap = with(density) { RowGap.toPx() },
        )
        // The column's three lines at [share] of their sizes, each on one line: label, countdown, time.
        fun oneLineAt(share: Float) = listOf(
            oneLine(label, labelStyle.shrunkTo(share)),
            oneLine(countdown, numberStyle.shrunkTo(share)),
            oneLine(clock, clockStyle.shrunkTo(share)),
        )
        countdownBlockFor(measures, ::tall, ::oneLineAt)
    }
}

/**
 * The share of [RowSize] the wide card's five rows are drawn at, one for all five as the real
 * widget sets them: 1 wherever every name ([names], in [regular], or [bold] for the current
 * prayer) and its time fit [maxWidth] with [RowGap] between them, as they do on most phones. In
 * onboarding on a 360 dp phone the card is narrower, and "Maghrib · المغرب" ran into its "18:32"
 * even at the default text size, in 1.7.0 too; there they shrink until every row fits, down to
 * half their size. Under Arabic, Urdu and Bengali the caller draws them as 1.7.0 did (spec rule 2)
 * wherever the five fit the card's height ([fiveRowsShare]).
 */
@Composable
private fun rowsShare(
    rows: List<WidgetPrayerRow>,
    names: List<AnnotatedString>,
    regular: TextStyle,
    bold: TextStyle,
    maxWidth: Int,
): Float {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    if (maxWidth == Constraints.Infinity) return 1f
    return remember(rows, names, regular, bold, maxWidth, density, measurer) {
        val gap = with(density) { RowGap.toPx() }
        fun fits(share: Float) = rows.indices.all { i ->
            val style = (if (rows[i].isCurrent) bold else regular).shrunkTo(share)
            fun width(text: AnnotatedString) = measurer.measure(text, style, softWrap = false, maxLines = 1).size.width
            width(names[i]) + gap + width(AnnotatedString(rows[i].clockTime)) <= maxWidth
        }
        if (fits(1f)) return@remember 1f
        // The largest share that fits, to a step of 1/64; a smaller one only ever needs less room.
        var low = 1
        var high = RowShareSteps
        while (low < high) {
            val mid = (low + high) / 2
            if (fits(1f - mid.toFloat() / (2 * RowShareSteps))) high = mid else low = mid + 1
        }
        1f - low.toFloat() / (2 * RowShareSteps)
    }
}

/** Down to half the size, in [RowShareSteps] steps. */
private const val RowShareSteps = 32

/**
 * The share of [RowSize] the wide card's six rows, Sunrise among them, are drawn at in the list's
 * [constraints], as [sixRowsShareFor] decides it from each row's name ([names], in [regular], or
 * [bold] for the current prayer) and its time, measured here in exactly the style its Text draws
 * with; null where even half their size does not fit, when the card draws its five rows.
 */
@Composable
private fun sixRowsShare(
    rows: List<WidgetPrayerRow>,
    names: List<AnnotatedString>,
    regular: TextStyle,
    bold: TextStyle,
    constraints: Constraints,
): Float? {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(rows, names, regular, bold, constraints.maxWidth, constraints.maxHeight, density, measurer) {
        sixRowsShareFor(
            listWidth = constraints.maxWidth.takeIf { it != Constraints.Infinity },
            listHeight = constraints.maxHeight.takeIf { it != Constraints.Infinity },
            rowGap = with(density) { RowGap.toPx() },
        ) { share -> rowBoxes(measurer, rows, names, regular, bold, share) }
    }
}

/**
 * The share of [RowSize] the wide card's five rows are drawn at under a language not written in
 * Latin script, in the list's [constraints], as [fiveRowsShareFor] decides it from each row's name
 * ([names]) and its time, measured here in exactly the style its Text draws with: 1, as 1.7.0 drew
 * them (spec rule 2), wherever the five are drawn whole in the list's height, the last row's time
 * down to its ink and its name into the card's padding below the list, and, above the default text
 * size, each name fits beside its time.
 */
@Composable
private fun fiveRowsShare(
    rows: List<WidgetPrayerRow>,
    names: List<AnnotatedString>,
    regular: TextStyle,
    bold: TextStyle,
    constraints: Constraints,
): Float {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(rows, names, regular, bold, constraints.maxWidth, constraints.maxHeight, density, measurer) {
        fiveRowsShareFor(
            // Above the default text size only: at it a Bengali name in the 296 dp picture sits
            // closer to its time than the row's gap without touching it, and is drawn as 1.7.0 drew it.
            listWidth = constraints.maxWidth.takeIf { it != Constraints.Infinity && density.fontScale > 1f },
            listHeight = constraints.maxHeight.takeIf { it != Constraints.Infinity },
            rowGap = with(density) { RowGap.toPx() },
            spill = with(density) { WideVerticalPadding.roundToPx() },
        ) { share -> rowBoxes(measurer, rows, names, regular, bold, share) }
    }
}

/**
 * Each of [rows]' name ([names]) and time on one line at [share] of its style, [bold] for the current
 * prayer. A time written without a letter, digits and their separator alone, has its ink counted to
 * its baseline and [DigitsUnderBaselineEm] more ([RowBoxes.timeInk]); one with a letter, as «ص» or
 * «AM» in a 12-hour time, whose ink may reach under the baseline, to its whole line.
 */
private fun rowBoxes(
    measurer: TextMeasurer,
    rows: List<WidgetPrayerRow>,
    names: List<AnnotatedString>,
    regular: TextStyle,
    bold: TextStyle,
    share: Float,
): List<RowBoxes> = rows.indices.map { i ->
    val style = (if (rows[i].isCurrent) bold else regular).shrunkTo(share)
    fun box(text: AnnotatedString) = measurer.measure(text, style, softWrap = false, maxLines = 1).size.let { LineBox(it.width, it.height) }
    val clock = rows[i].clockTime
    val time = measurer.measure(AnnotatedString(clock), style, softWrap = false, maxLines = 1)
    val timeBox = LineBox(time.size.width, time.size.height)
    val ink = if (clock.any { it.isLetter() }) {
        timeBox.height
    } else {
        val em = with(time.layoutInput.density) { style.fontSize.toPx() }
        minOf(timeBox.height, ceil(time.firstBaseline + DigitsUnderBaselineEm * em).toInt())
    }
    RowBoxes(box(names[i]), timeBox, ink)
}

/**
 * How far under its baseline a time's digits are counted to reach, in em of their size: a round
 * digit's overshoot and its edge's antialiasing. Noto Naskh Arabic's baseline is 1.069 em under its
 * line's top, and its digits' ink reaches 1.135 em down in the emulator's own font (review of build 7).
 */
private const val DigitsUnderBaselineEm = 0.1f

/**
 * The preview's countdown, in the digits the app itself draws — asked of the platform, not derived
 * from the language tag, which is the rule the real widgets now follow through the mirror's
 * `arabicIndicDigits` (D2, S23 round). A preview showing "5:36" beside a widget showing "٥:٣٦"
 * would be a new disagreement in the place whose whole job is to show what the widget looks like.
 */
@Composable
internal fun previewCountdown(minutes: Long): String = WidgetDigits.localize(
    "${minutes / 60}:${(minutes % 60).toString().padStart(2, '0')}",
    LocalPlatformFormat.current.usesNativeDigits(),
    LocalPlatformFormat.current.languageTag(),
)

/**
 * The sample day as (hour, minute) pairs, not strings: each one is written by the format the
 * reader has chosen, the same `clockTime` the real widgets' mirror goes through, so the preview
 * shows "5:35" or "5:35 AM" and "٥:٣٥" or "٥:٣٥ ص" exactly as the widget will.
 */
private val SampleTimes = mapOf(
    Prayer.FAJR to (5 to 35),
    Prayer.DHUHR to (12 to 46),
    Prayer.ASR to (16 to 3),
    Prayer.MAGHRIB to (18 to 32),
    Prayer.ISHA to (19 to 50),
)

private fun PlatformFormat.sampleTime(prayer: Prayer): String =
    SampleTimes.getValue(prayer).let { (hour, minute) -> clockTime(hour, minute) }

/**
 * A representative afternoon, in the UI's own language, for when the mirror has not been written
 * yet: onboarding runs before the Prayer screen has ever been shown, and Settings › Widgets can be
 * opened on a fresh install before a location exists; its lock-screen preview reads it too. Names
 * go through the same [PrayerNaming] rule as the real widget, so an Arabic UI previews Arabic-alone
 * names and an English one the bilingual pair.
 */
@Composable
internal fun sampleWidgetContent(): WidgetContent {
    val format = LocalPlatformFormat.current
    val languageTag = format.languageTag()
    val rows = ObligatoryPrayers.map { prayer ->
        WidgetPrayerRow(
            prayer = prayer,
            displayName = PrayerNaming.display(prayer, languageTag, localizedPrayerName(prayer)),
            clockTime = format.sampleTime(prayer),
            isCurrent = prayer == Prayer.ASR,
        )
    }
    return WidgetContent(
        nextPrayerDisplayName = PrayerNaming.display(Prayer.MAGHRIB, languageTag, localizedPrayerName(Prayer.MAGHRIB)),
        countdownMinutes = 21,
        nextClockTime = format.sampleTime(Prayer.MAGHRIB),
        rows = rows,
        ringProgress = 0.86f,
        countdownLabel = WidgetMirrorWriter.countdownLabel(Prayer.MAGHRIB, languageTag),
        // The name alone, as the mirror writes it for the Lock Screen ring, so the sample has the
        // mirror's shape; left out, it would be the pair with the Arabic.
        nextPrayerShortName = PrayerNaming.shortName(Prayer.MAGHRIB, languageTag),
    )
}

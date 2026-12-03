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
 * Arabic, Urdu and Bengali draw the cards as 1.7.0 did (spec rule 2).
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
            SmallCard(shown, colors, Modifier.size(CardHeight))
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

@Composable
private fun SmallCard(content: WidgetContent, colors: WidgetPaletteColors, modifier: Modifier) {
    WidgetSurface(colors, modifier) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(6.dp)) {
            Text(
                content.countdownLabel,
                style = widgetPictured(TaqwaText.caption.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold)),
                color = Color(colors.accentArgb),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                previewCountdown(content.countdownMinutes),
                style = widgetPictured(TaqwaText.countdown.copy(fontSize = 30.sp, fontWeight = FontWeight.Normal)),
                color = Color(colors.textArgb),
                maxLines = 1,
            )
            Text(
                content.nextClockTime,
                style = widgetPictured(TaqwaText.caption.copy(fontSize = 11.sp)),
                color = Color(colors.textArgb).copy(alpha = colors.secondaryAlpha(0.62f)),
                maxLines = 1,
            )
        }
    }
}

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
    WidgetSurface(colors, modifier) {
        Row(
            Modifier.fillMaxWidth().fillMaxHeight().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // The countdown column is sized to its own text rather than to a share of the row:
            // "5:36" is one unbreakable word, so its minimum intrinsic width is exactly what it
            // needs, whatever face the UI language resolves — the system Arabic digits on iOS are
            // wider than Manrope's and a fixed share clipped them to "5:3". The list keeps the
            // rest, which is still the larger share and still shows its bilingual names whole.
            Column(Modifier.width(IntrinsicSize.Min)) {
                Text(
                    content.countdownLabel,
                    style = widgetPictured(TaqwaText.caption.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold)),
                    color = Color(colors.accentArgb),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    previewCountdown(content.countdownMinutes),
                    style = widgetPictured(TaqwaText.countdown.copy(fontSize = 26.sp, fontWeight = FontWeight.Normal)),
                    color = Color(colors.textArgb),
                    maxLines = 1,
                )
                Text(
                    content.nextClockTime,
                    style = widgetPictured(TaqwaText.caption.copy(fontSize = 10.sp)),
                    color = Color(colors.textArgb).copy(alpha = colors.secondaryAlpha(0.62f)),
                    maxLines = 1,
                )
            }
            Spacer(Modifier.width(8.dp))
            BoxWithConstraints(Modifier.weight(1f).fillMaxHeight()) {
                val latin = isLatinScriptUi()
                val regular = widgetPictured(TaqwaText.caption.copy(fontSize = RowSize, fontWeight = FontWeight.Normal))
                val bold = widgetPictured(TaqwaText.caption.copy(fontSize = RowSize, fontWeight = FontWeight.Bold))
                // The six rows, where the widget would draw Sunrise and the six fit this picture at
                // one size for all, at least half their own (sixRowsShare); else the five, as with
                // Show sunrise off.
                val six = if (offersSunrise) content.listRows(withSunrise = true) else null
                val sixShare = six?.let { sixRows ->
                    val sixNames = sixRows.map { if (latin) TaqwaText.mixed(it.displayName) else AnnotatedString(it.displayName) }
                    sixRowsShare(sixRows, sixNames, regular, bold, constraints.maxWidth, constraints.maxHeight)
                }
                val rows = if (six != null && sixShare != null) six else content.rows
                // Under a Latin-script interface a name's Arabic ("Fajr · الفجر") is the system
                // face's, as the real iPhone widget draws it (TaqwaWidgetFont.text).
                val names = rows.map { if (latin) TaqwaText.mixed(it.displayName) else AnnotatedString(it.displayName) }
                // Measured in exactly the styles the Texts below draw with: a material3 Text given a
                // style draws that style in place of LocalTextStyle, not merged into it (merged, the
                // rows were measured with bodyLarge's 0.5 sp tracking they are not drawn with).
                val share = sixShare ?: if (latin) rowsShare(content.rows, names, regular, bold, constraints.maxWidth) else 1f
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
        }
    }
}

/** The list's words' own size. */
private val RowSize = 9.sp

/** Between a row's name and its time. */
private val RowGap = 4.dp

private fun TextStyle.shrunkTo(share: Float): TextStyle = if (share == 1f) this else copy(fontSize = fontSize * share)

/**
 * The share of [RowSize] the wide card's five rows are drawn at, one for all five as the real
 * widget sets them: 1 wherever every name ([names], in [regular], or [bold] for the current
 * prayer) and its time fit [maxWidth] with [RowGap] between them, as they do on most phones. In
 * onboarding on a 360 dp phone the card is narrower, and "Maghrib · المغرب" ran into its "18:32"
 * even at the default text size, in 1.7.0 too; there they shrink until every row fits, down to
 * half their size. Under Arabic, Urdu and Bengali the caller draws them as 1.7.0 did (spec rule 2).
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
 * The share of [RowSize] the wide card's six rows, Sunrise among them, are drawn at, one for all six
 * as the real widget sets them (widget sunrise, D2): 1 wherever every name and its time fit [maxWidth]
 * and the six rows' lines fit [maxHeight] between them; else the largest share down to half their
 * size at which they do, in every language, the sixth row being new; and null where even half does
 * not, when the card draws its five rows as with Show sunrise off.
 */
@Composable
private fun sixRowsShare(
    rows: List<WidgetPrayerRow>,
    names: List<AnnotatedString>,
    regular: TextStyle,
    bold: TextStyle,
    maxWidth: Int,
    maxHeight: Int,
): Float? {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(rows, names, regular, bold, maxWidth, maxHeight, density, measurer) {
        val gap = with(density) { RowGap.toPx() }
        fun fits(share: Float): Boolean {
            var height = 0
            for (i in rows.indices) {
                val style = (if (rows[i].isCurrent) bold else regular).shrunkTo(share)
                val name = measurer.measure(names[i], style, softWrap = false, maxLines = 1).size
                val time = measurer.measure(AnnotatedString(rows[i].clockTime), style, softWrap = false, maxLines = 1).size
                if (maxWidth != Constraints.Infinity && name.width + gap + time.width > maxWidth) return false
                height += maxOf(name.height, time.height)
            }
            return maxHeight == Constraints.Infinity || height <= maxHeight
        }
        if (fits(1f)) return@remember 1f
        if (!fits(0.5f)) return@remember null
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

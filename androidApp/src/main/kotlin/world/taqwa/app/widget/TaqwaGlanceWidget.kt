package world.taqwa.app.widget

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import android.icu.util.ULocale
import android.util.TypedValue
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import world.taqwa.app.MainActivity
import world.taqwa.app.R
import world.taqwa.app.crash.AndroidWidgetErrors
import world.taqwa.app.crash.WidgetErrorLog
import world.taqwa.app.design.readPhoneHighContrast
import world.taqwa.app.domain.WidgetBackground

/**
 * One widget, drawn to fit whatever cell it is given.
 *
 * The two receivers differ only in the cell they ask for by default (2x2 and 4x2). Past that the
 * user can drag either to any size from a single cell up, and the layout is chosen from the
 * measured size rather than from which provider was placed: a small widget stretched to four
 * columns becomes the two-column card, a medium one squeezed to one row becomes the strip.
 *
 * [SizeMode.Exact] is what makes this honest. Under `Responsive` Glance reported the *declared*
 * size nearest to the cell rather than the cell itself, so a 4x2 that the launcher actually drew
 * at 267x150 dp laid itself out for 250x110 and left a band of dead space above and below. Every
 * number is derived from the real width and height, by [PrayerWidgetFit] in `:widgetcore`, and
 * above the default text size with the phone's text size as well (accessibility round 2).
 */

/** Everything one draw of the widget needs, resolved at the moment it draws. */
internal class WidgetRender(
    val content: WidgetContent?,
    val remainingMinutes: Long?,
    val colors: WidgetPaletteColors,
    /** The app's own digit set as the mirror records it, rather than one derived from the
     * snapshot's language tag — see [WidgetSnapshot.arabicIndicDigits] (D2). */
    val arabicIndicDigits: Boolean,
    /** The snapshot's language tag, which picks the digit set [arabicIndicDigits] stands for. */
    val languageTag: String,
) {
    /**
     * Whether the times on this card carry a 12-hour day-period marker. The widget is only given
     * the strings the app wrote, so this is read from them; it decides which of the two widths the
     * two-column layout is sized for, and a card of 24-hour times, the default, is sized exactly
     * as it was before the option existed.
     */
    val twelveHour: Boolean = content?.carriesDayPeriodMarker() == true
}

/**
 * [redrawRevision] is deliberately unused: it exists so that reading [WidgetRedraw.prayerRevision]
 * at the call site — inside the content lambda — is what invalidates that lambda when a mirror
 * changes, and so that the read cannot be mistaken for dead code and deleted. See [WidgetRedraw]
 * for why a Glance `updateAll` alone does not re-run this function (D1), and for why the prayer
 * widgets read their own counter rather than the ayah widget's. The support email's widget line
 * reads it too ([placedWidgets]), outside any composition.
 */
internal fun readWidgetRender(
    context: Context,
    @Suppress("UNUSED_PARAMETER") redrawRevision: Int,
): WidgetRender {
    val store = createWidgetKeyValueStore()
    val snapshot = WidgetMirrorWriter.read(store)
    val background = store.getString("widget_background")
        ?.let { raw -> WidgetBackground.entries.firstOrNull { it.name == raw } }
        ?: WidgetBackground.FOLLOW_THEME
    val nightMode = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
    val systemIsDark = nightMode == Configuration.UI_MODE_NIGHT_YES
    // The middle of the current minute rather than the clock's own second: the prayer alarm
    // lands exactly on a whole minute and the rolling refresh often in its first second, where
    // "now" alone reads one minute too many, and goes on doing so until the next draw, up to five
    // minutes later (B36). The same rule the iOS timeline works its entries out by.
    val at = WidgetMinutes.evaluationInstant(System.currentTimeMillis() / 1_000L)
    return WidgetRender(
        // Worked out for *now* from the mirror's two-day schedule (next prayer, current prayer,
        // the rows), not read as it stood when the app last had the Prayer screen open: the render
        // runs on the half-hourly APPWIDGET_UPDATE, the rolling five-minute alarm, the prayer alarm
        // and the unlock receiver, and after Isha it has to say "Fajr in" without the app's help.
        content = snapshot?.let { WidgetContentBuilder.build(it, at) },
        remainingMinutes = snapshot?.let { WidgetCountdown.remainingMinutesAt(it, at) },
        // The phone's contrast setting, read at each redraw as the app reads it (accessibility
        // round 2, spec §6): with it off, today's palette to the bit.
        colors = WidgetPalette.colorsFor(background, systemIsDark, readPhoneHighContrast(context)),
        // The app's answer, written into the mirror beside the clock times this countdown has to
        // agree with — not the CLDR default for the tag, which an `ar-LY` device disagrees with
        // (D2). A mirror from an older build carries `false`, exactly what it used to draw.
        arabicIndicDigits = snapshot?.arabicIndicDigits == true,
        languageTag = snapshot?.languageTag.orEmpty(),
    )
}

// -- Palette-derived colour roles -------------------------------------------------------------

private fun WidgetPaletteColors.cardBackground() = Color(backgroundArgb).copy(alpha = backgroundAlpha)
private fun WidgetPaletteColors.primaryText() = Color(textArgb)
private fun WidgetPaletteColors.secondaryText() = Color(textArgb).copy(alpha = secondaryAlpha(0.62f))
private fun WidgetPaletteColors.accent() = Color(accentArgb)

// -- Layout selection --------------------------------------------------------------------------

/**
 * The phone's text size as the launcher draws the widget's sp: Glance sets every font size in sp,
 * and the launcher draws it at the phone's scale, Android 14's non-linear curve included, which
 * `TypedValue.applyDimension` is the platform's own word for. [PrayerWidgetFit] does not ask it at
 * the default text size or below.
 */
private fun widgetTextScale(context: Context): WidgetTextScale {
    val metrics = context.resources.displayMetrics
    return WidgetTextScale.of(context.resources.configuration.fontScale) { sp ->
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, metrics) / metrics.density
    }
}

/**
 * Two blocks side by side, iOS's medium widget on Android: the countdown block on the start
 * side and the five prayers spread down the full height of the end side, current one in accent.
 * [rows] are the ones its list draws ([PrayerCardChoice.listRows]): the five, and with Show sunrise
 * on Sunrise after Fajr where the six fit, drawn as a row that is not current (widget sunrise, D2).
 */
@Composable
internal fun TwoColumnCard(render: WidgetRender, fit: TwoColumnFit, rows: List<WidgetPrayerRow>?) {
    val colors = render.colors
    val padH = 16.dp
    val padV = fit.padVDp.dp
    val columnGap = 12.dp
    val leftWidth = fit.leftWidthDp.dp
    val label = fit.labelSp.sp
    val countdown = fit.countdownSp.sp
    val clock = fit.clockSp.sp
    val listInset = fit.listInsetDp.dp
    val rowText = fit.rowSp.sp

    Row(
        modifier = GlanceModifier.fillMaxSize().padding(horizontal = padH, vertical = padV),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = GlanceModifier.width(leftWidth).fillMaxHeight(), contentAlignment = Alignment.CenterStart) {
            NextPrayerBlock(
                render, label, countdown, clock, labelGap = 2.dp, clockGap = 2.dp, centered = false, drawsClock = fit.drawsClock,
                numberHeight = fit.numberHeight, clockHeight = fit.clockHeight,
            )
        }
        Spacer(GlanceModifier.width(columnGap))
        Column(modifier = GlanceModifier.defaultWeight().fillMaxHeight().padding(vertical = listInset)) {
            rows?.forEach { row ->
                val rowColor = ColorProvider(if (row.isCurrent) colors.accent() else colors.primaryText())
                val rowWeight = if (row.isCurrent) FontWeight.Bold else FontWeight.Normal
                // Each row takes an equal share of the height, so five of them (six with Sunrise)
                // fill the card however tall the launcher draws it instead of huddling in the middle.
                Row(
                    modifier = GlanceModifier.fillMaxWidth().defaultWeight(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // The name is the part that gives when the two do not fit: the time is the
                    // row's payload and stays whole.
                    Text(
                        text = row.displayName,
                        modifier = GlanceModifier.defaultWeight(),
                        style = TextStyle(color = rowColor, fontWeight = rowWeight, fontSize = rowText),
                        maxLines = 1,
                    )
                    Spacer(GlanceModifier.width(8.dp))
                    Text(
                        text = row.clockTime,
                        style = TextStyle(color = rowColor, fontWeight = rowWeight, fontSize = rowText),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** The 2x2 and everything square-ish: label, countdown, clock time, stacked and centred. */
@Composable
internal fun StackedCard(render: WidgetRender, fit: StackedFit) {
    val pad = 10.dp
    val gap = fit.gapDp.dp
    Box(modifier = GlanceModifier.fillMaxSize().padding(pad), contentAlignment = Alignment.Center) {
        NextPrayerBlock(
            render, fit.labelSp.sp, fit.countdownSp.sp, fit.clockSp.sp,
            labelGap = gap, clockGap = gap * 0.6f, centered = true, drawsClock = fit.drawsClock,
            numberHeight = fit.numberHeight, clockHeight = fit.clockHeight,
        )
    }
}

/** A single launcher row, two or more cells wide: label and clock on the start side, countdown
 * on the end side. */
@Composable
private fun StripCard(render: WidgetRender, fit: StripFit) {
    val colors = render.colors
    val padH = 14.dp
    val countdown = fit.countdownSp.sp
    val small = fit.smallSp.sp
    Row(
        modifier = GlanceModifier.fillMaxSize().padding(horizontal = padH, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = GlanceModifier.defaultWeight(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = labelText(render),
                style = TextStyle(color = ColorProvider(colors.accent()), fontWeight = FontWeight.Bold, fontSize = small),
                maxLines = 2,
            )
            render.content?.let {
                Text(
                    text = it.nextClockTime,
                    style = TextStyle(color = ColorProvider(colors.secondaryText()), fontSize = small),
                    maxLines = 1,
                )
            }
        }
        render.remainingMinutes?.let {
            Spacer(GlanceModifier.width(8.dp))
            Text(
                text = countdownText(it, render.arabicIndicDigits, render.languageTag),
                style = TextStyle(color = ColorProvider(colors.primaryText()), fontWeight = FontWeight.Medium, fontSize = countdown),
                maxLines = 1,
            )
        }
    }
}

/** One cell: the prayer's short name and the countdown, nothing else fits. */
@Composable
private fun TinyCard(render: WidgetRender, fit: TinyFit) {
    val colors = render.colors
    val countdown = fit.countdownSp.sp
    val label = fit.labelSp.sp
    Column(
        modifier = GlanceModifier.fillMaxSize().padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = shortName(render),
            style = TextStyle(color = ColorProvider(colors.accent()), fontWeight = FontWeight.Bold, fontSize = label, textAlign = TextAlign.Center),
            maxLines = 1,
        )
        render.remainingMinutes?.let {
            Text(
                text = countdownText(it, render.arabicIndicDigits, render.languageTag),
                style = TextStyle(color = ColorProvider(colors.primaryText()), fontWeight = FontWeight.Medium, fontSize = countdown),
                maxLines = 1,
            )
        }
    }
}

// -- Shared pieces ------------------------------------------------------------------------------

/** The already-localised "next prayer in" phrase, or the plain name when no honest countdown
 * exists so that "in" never dangles; "Taqwa" before the app has ever written a snapshot. The rule
 * is [WidgetCountdown.headline], shared with the iOS widget. */
private fun labelText(render: WidgetRender): String =
    render.content?.let { WidgetCountdown.headline(it, render.remainingMinutes) } ?: "Taqwa"

/** "Maghrib · المغرب" -> "Maghrib": the bilingual name is two words too many for one cell. */
private fun shortName(render: WidgetRender): String =
    render.content?.nextPrayerDisplayName?.substringBefore(" · ")?.trim() ?: "Taqwa"

/** Built here by interpolation, so it needs its own pass through [WidgetDigits.localize] to match
 * the pre-formatted clock times beside it (I9) — against the mirror's recorded digit choice, so
 * the two cannot disagree on a device whose ICU data differs from CLDR's default (D2). */
private fun countdownText(remainingMinutes: Long, nativeDigits: Boolean, languageTag: String): String {
    val hours = remainingMinutes / 60
    val minutes = remainingMinutes % 60
    return WidgetDigits.localize("$hours:${minutes.toString().padStart(2, '0')}", nativeDigits, languageTag)
}

/**
 * The heading, the countdown and the clock time, stacked. [drawsClock] false leaves the clock line out,
 * which the fit does above the default text size where it would not fit whole ([PrayerWidgetFit.choose]);
 * the card's sentence still says the time. [numberHeight] and [clockHeight], where a box, are the number's
 * and the clock line's heights, shorter than their lines: a TextView draws its text from its top, so the box
 * ends under the digits' ink and the empty foot of a tall line (Noto Naskh Arabic's, 1.70 of its size) no
 * longer pushes the time away from the number ([PrayerWidgetFit.keptWhole]). Each is drawn by [BlockLine], so a
 * box is a view of its own and never a height on a launcher's TextView ([LineHeight]).
 */
@Composable
private fun NextPrayerBlock(
    render: WidgetRender,
    label: TextUnit,
    countdown: TextUnit,
    clock: TextUnit,
    labelGap: Dp,
    clockGap: Dp,
    centered: Boolean,
    drawsClock: Boolean,
    numberHeight: LineHeight = LineHeight.OwnLine,
    clockHeight: LineHeight = LineHeight.OwnLine,
) {
    val colors = render.colors
    val align = if (centered) TextAlign.Center else TextAlign.Start
    Column(horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start) {
        Text(
            text = labelText(render),
            style = TextStyle(color = ColorProvider(colors.accent()), fontWeight = FontWeight.Bold, fontSize = label, textAlign = align),
            maxLines = 2,
        )
        val content = render.content ?: return@Column
        // Omitted entirely when the mirror is too stale to place the next prayer, rather than
        // shown as a number that was true hours ago (I8).
        render.remainingMinutes?.let {
            Spacer(GlanceModifier.height(labelGap))
            BlockLine(
                text = countdownText(it, render.arabicIndicDigits, render.languageTag),
                height = numberHeight,
                style = TextStyle(color = ColorProvider(colors.primaryText()), fontWeight = FontWeight.Medium, fontSize = countdown, textAlign = align),
                centered = centered,
            )
        }
        if (!drawsClock) return@Column
        Spacer(GlanceModifier.height(clockGap))
        BlockLine(
            text = content.nextClockTime,
            height = clockHeight,
            style = TextStyle(color = ColorProvider(colors.secondaryText()), fontWeight = FontWeight.Normal, fontSize = clock, textAlign = align),
            centered = centered,
        )
    }
}

/**
 * The number or the clock line of a countdown block at its [height] ([LineHeight]): a line at its own height is a
 * bare one-line Text, as 1.8.0 drew it, and a boxed line is that Text at its own height inside a Box [height] tall.
 *
 * The box is a view of its own, never a height on the TextView. A launcher applies a widget's new draw onto the
 * views it already has wherever a view's layout is the same, and a view keeps every layout setting the draw does not
 * state. Glance states a wrapped height on Android 13 and later only: on Android 12 and 12L it sends nothing for it,
 * and it inflates a boxed and an unboxed Text from the same layout, so a Latin card drawn after a Persian, Arabic or
 * Urdu one kept that card's boxed TextViews (build 7 on Android 16; Android 12 by Glance 1.1.1's code). A Box in
 * the place of a Text is a different layout, so the launcher inflates the view again on every version, and the
 * Text, never given a height, cannot keep one. Inside the Box the TextView is the box's height where its line is
 * taller, and draws from its top, as the boxed TextView did (BlockLineLauncherTest).
 */
@Composable
private fun BlockLine(text: String, height: LineHeight, style: TextStyle, centered: Boolean) {
    when (height) {
        LineHeight.OwnLine -> Text(text = text, style = style, maxLines = 1)
        is LineHeight.Box -> Box(
            modifier = GlanceModifier.height(height.dp.dp),
            contentAlignment = if (centered) Alignment.TopCenter else Alignment.TopStart,
        ) {
            Text(text = text, style = style, maxLines = 1)
        }
    }
}

/**
 * "Open Taqwa", spelled out.
 *
 * `actionStartActivity<MainActivity>()` was the shorter form, and it builds an explicit intent
 * with `FLAG_ACTIVITY_NEW_TASK` and no action at all. From Android 16 an intent with no action
 * matches no filter, while an explicit intent aimed at a component that *declares* filters has to
 * match one — and `MainActivity` declares two. Naming the launcher's own action and category is
 * what this tap has always meant, and it also makes the intent `filterEquals` the task's root, so
 * a tap on the widget brings the existing task forward exactly as the home-screen icon does.
 */
private fun launchIntent(context: Context) = Intent(context, MainActivity::class.java)
    .setAction(Intent.ACTION_MAIN)
    .addCategory(Intent.CATEGORY_LAUNCHER)
    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

/**
 * Rounded card, no border, shared by every Taqwa widget. The in-app cards carry a hairline, but on a home screen the launcher
 * clips the widget to its own corner radius and the stretched 1dp stroke image showed up as a
 * bright rim around the dark card; iOS never had one, and the card reads as a card without it.
 *
 * [description] is what a screen reader says for the one target (accessibility round 2, spec §6):
 * the prayer cards' sentence. Null leaves the card to its own content, as the ayah widget's image
 * carries its own description.
 */
@Composable
internal fun WidgetCard(
    colors: WidgetPaletteColors,
    // The whole card is one target, and what that target opens is the caller's business: the
    // Prayer screen for the prayer widgets, the ayah itself for the ayah widget (spec §8).
    onClick: Action = actionStartActivity(launchIntent(LocalContext.current)),
    description: String? = null,
    content: @Composable () -> Unit,
) {
    val card = GlanceModifier
        .fillMaxSize()
        .background(ColorProvider(colors.cardBackground()))
        .cornerRadius(19.dp)
        .appWidgetBackground()
        .clickable(onClick)
    Box(
        modifier = if (description == null) card else card.semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

/**
 * The one layout decision, from the measured cell and the phone's text size ([PrayerWidgetFit]): the
 * card, and with Show sunrise on whether its list draws Sunrise as a sixth row, its rows measured as
 * this phone draws them ([WidgetListWidths]). The list and the sentence come from the same answer,
 * so the card says exactly the rows it draws (widget sunrise, D5 and D7). With the setting off the
 * content carries no sunrise, nothing is measured, and the card is the one [PrayerWidgetFit.choose]
 * picks.
 *
 * The countdown block's lines are measured as this phone draws them ([WidgetCountdownFaces.lines]), the
 * heading's width and its two lines too. Above the default text size a clock line that would not fit
 * whole, under a heading on one line or on two, is left out; at the default size and below the card is
 * the one sized by the line model, except where a line taller than the model or a heading on two lines
 * would push the clock line out of the block (Persian's lines, and any heading that wraps, as French,
 * Indonesian, Turkish and Malay ones do in a one-row cell, 4 December 2026): there the number's and the
 * time's boxes end under their digits' ink, so the time sits right under the number as on a Latin card,
 * the number shrinking only where even that would cut the time, or the clock line is left out
 * ([PrayerWidgetFit.keptWhole]); and where a Latin block whose heading keeps its line, laid out by Roboto's own
 * lines, would show its time only in part (a 3x2 of 214 x 167 dp, 5 December 2026), it is kept whole the same
 * way. Every other Latin block
 * whose heading keeps its line is the line model's card. Below Android 10, where Glance draws the countdown bold, its
 * width there sizes it ([WidgetCountdownFaces.widthEm]), so it is never cut to "3:…". On every version a stacked card
 * whose number the TextView would draw ellipsized, measured at its size in this process ([WidgetCountdownFaces.width]),
 * draws it as large as it is whole.
 */
@Composable
internal fun TaqwaWidgetContent(render: WidgetRender) {
    val size = LocalSize.current
    val context = LocalContext.current
    val choice = prayerCardChoice(context, render, size.width.value, size.height.value)
    val fit = choice.fit
    WidgetCard(render.colors, description = prayerSentence(context, render, choice)) {
        when (fit) {
            is TinyFit -> TinyCard(render, fit)
            is StripFit -> StripCard(render, fit)
            is TwoColumnFit -> TwoColumnCard(render, fit, render.content?.let(choice::listRows))
            is StackedFit -> StackedCard(render, fit)
        }
    }
}

/**
 * The card [TaqwaWidgetContent] draws for [render] in a [widthDp] x [heightDp] cell, at the phone's
 * text size now: the one decision, which the support email's widget line asks too ([placedWidgets]),
 * so the line names the card the widget draws rather than one worked out by a second rule.
 */
internal fun prayerCardChoice(context: Context, render: WidgetRender, widthDp: Float, heightDp: Float): PrayerCardChoice {
    val countdown = render.remainingMinutes?.let { countdownText(it, render.arabicIndicDigits, render.languageTag) }
    val lines = WidgetCountdownFaces.lines(labelText(render), countdown, render.content?.nextClockTime.orEmpty())
    val scale = widgetTextScale(context)
    val choice = PrayerWidgetFit.card(
        widthDp, heightDp, render.twelveHour, countdown, scale,
        render.content, lines = lines, countdownWidthEm = countdown?.let(WidgetCountdownFaces::widthEm),
        countdownWidth = countdown?.let { WidgetCountdownFaces.width(it, context.resources.displayMetrics.density) },
        measure = WidgetListWidths::sixRows,
    )
    return PrayerWidgetFit.keptWhole(choice, widthDp, heightDp, countdown, scale, lines)
}

/**
 * What TalkBack says for the prayer card (accessibility round 2, spec §6): one sentence for the one
 * target, "Dhuhr in 1 hour, 5 minutes, at 13:42", built by `:widgetcore`'s [PrayerWidgetSpeech] from
 * the Prayer screen ring's own words, and on the two-column card the rows its list draws after it,
 * Sunrise among them where [choice] draws it ([PrayerCardChoice.spoken]). Before
 * this the card had no description and TalkBack read its fragments: "Dhuhr in", "1:05" as a clock
 * time, "13:42". Null before the app has written a mirror: the card's one word, "Taqwa", is read.
 */
private fun prayerSentence(context: Context, render: WidgetRender, choice: PrayerCardChoice): String? {
    val content = render.content ?: return null
    val sentence = PrayerWidgetSpeech.sentence(
        name = content.nextPrayerShortName,
        clock = content.nextClockTime,
        remainingMinutes = render.remainingMinutes,
        countdownTemplate = context.getString(R.string.widget_prayer_a11y_countdown),
        soonTemplate = context.getString(R.string.widget_prayer_a11y_countdown_soon),
    ) { parts -> spokenDuration(parts, render.languageTag) }
    return choice.spoken(sentence, content, render.languageTag)
}

/**
 * "1 hour, 5 minutes" in the phone's own words, in the mirror's language (ICU's MeasureFormat,
 * WIDE), with a zero part left out: "2 hours", "5 minutes". The owner accepted a comma's difference
 * from the ring's own join (26 November 2026).
 */
private fun spokenDuration(parts: PrayerWidgetSpeech.Parts, languageTag: String): String {
    val measures = buildList {
        if (parts.hours > 0L) add(Measure(parts.hours, MeasureUnit.HOUR))
        if (parts.minutes > 0L) add(Measure(parts.minutes, MeasureUnit.MINUTE))
    }
    val locale = if (languageTag.isBlank()) ULocale.getDefault() else ULocale.forLanguageTag(languageTag)
    return MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.WIDE).formatMeasures(*measures.toTypedArray())
}

/** Both receivers draw this; they differ only in the default cell declared in their XML. */
abstract class TaqwaGlanceWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        // The mirror is read *inside* the content lambda, not before it. Glance keeps a session
        // alive per widget for a while after a draw, and an `update()` that lands on a live
        // session only recomposes this lambda; the code above `provideContent` does not run
        // again. Read out here, a widget drawn once before the app had written anything kept
        // showing the empty card through every refresh that followed, sitting beside a twin of
        // the same provider that had all five times.
        // `WidgetRedraw.prayerRevision` is read *inside* the lambda, which subscribes this
        // lambda's own recompose scope to it: a live session that Glance will not restart is
        // invalidated by the bump every prayer redraw path makes, and only then does the mirror
        // get read again (D1). The ayah widget's own counter would not invalidate this lambda at
        // all — the two are deliberately separate so a daily ayah redraw does not touch this one.
        provideContent { TaqwaWidgetContent(readWidgetRender(context, WidgetRedraw.prayerRevision)) }
    }

    /**
     * An error Glance caught while drawing this widget: noted for the support email's widget line
     * (its moment and class), then Glance's own error card, as before.
     */
    override fun onCompositionError(context: Context, glanceId: GlanceId, appWidgetId: Int, throwable: Throwable) =
        WidgetErrorLog.noteThenShow({ AndroidWidgetErrors.record(context, throwable) }) {
            super.onCompositionError(context, glanceId, appWidgetId, throwable)
        }
}

class TaqwaSmallGlanceWidget : TaqwaGlanceWidget()

class TaqwaMediumGlanceWidget : TaqwaGlanceWidget()

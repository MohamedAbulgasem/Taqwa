package world.taqwa.app.feature.quran

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.modifiers.TextAutoSizeLayoutScope
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateMeasurement
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import org.jetbrains.compose.resources.stringResource
import world.taqwa.app.design.LocalTaqwaColors
import world.taqwa.app.design.TaqwaText
import world.taqwa.app.design.components.Equaliser
import world.taqwa.app.design.components.drawBook
import world.taqwa.app.design.components.drawSpeaker
import world.taqwa.app.design.contentWidth
import world.taqwa.app.design.mushafFamily
import world.taqwa.app.design.quran
import world.taqwa.app.feature.settings.BackChevron
import world.taqwa.app.i18n.LocalPlatformFormat
import world.taqwa.app.i18n.isLatinScriptUi
import world.taqwa.app.i18n.isRtlLocale
import world.taqwa.app.i18n.separated
import world.taqwa.app.resources.Res
import world.taqwa.app.resources.quran_juz_page
import world.taqwa.app.resources.quran_reader_aa
import world.taqwa.app.resources.quran_reader_mushaf
import world.taqwa.app.resources.recitation_a11y_downloading
import world.taqwa.app.resources.recitation_a11y_pause
import world.taqwa.app.resources.recitation_a11y_recitation
import world.taqwa.app.resources.recitation_play
import world.taqwa.app.feature.recitation.HeaderState
import kotlin.math.floor
import kotlin.math.nextUp

/**
 * How the header's title and caption fit the room between the back chevron and the three buttons,
 * which does not grow with the text: a text that does not fit shrinks until it does, so it is never
 * cut. In 1.7.0 and in Manrope both were cut at the side at twice the text size ("Al-Fatih", "Juz 1
 * ·"), and the longest surah names at the default size too ("Al-Muddaththir" broke at its hyphen
 * and showed "Al-"). At a larger text size the shrink goes down to the size the default text size
 * draws them at (Mohamed's accessibility rule: a larger size never draws them smaller than the
 * default does); a name too long even for that, as at the default size itself, goes down to
 * [ShrinkFloor] of it. A text that fits is drawn as its style says.
 *
 * The shrink applies only where [shrinks] is true: to the surah's Latin name wherever the header
 * gives it one line, which is at every size under English, French, Turkish and Indonesian and at the
 * default size under Bengali, and to the caption under a Latin-script interface. The Arabic name, and
 * the caption under Arabic, Urdu and Bengali, draw what 1.7.0 did at the default size (spec rule 2).
 * Above it [headerLines] gives the Bengali title two lines, and it takes their whole-word fit
 * ([twoLinesWhole]) and its held height as those do, so the header does not move from one surah to
 * the next; on Android a name no line of which may end between its words takes one line instead, and
 * where no size down to the default size's fits it there, this shrink as the default size runs it
 * ([latinTitleFit], [ShrunkAsAtDefault]). Until the owner's answer to A53 the Bengali interface's
 * Latin names did not shrink at the default size either, and on a 360 dp phone "Al-Mumtahanah",
 * "Al-Munafiqun", "Al-Muzzammil" and "Al-Muddaththir" showed "Al-".
 */
@Composable
private fun shrinkToFit(size: TextUnit, shrinks: Boolean): TextAutoSize? {
    if (!shrinks) return null
    val atDefaultSize = size.value / LocalDensity.current.fontScale.coerceAtLeast(1f)
    return OwnSizeOrShrunk(least = (atDefaultSize * ShrinkFloor).sp, size = size)
}

/**
 * [size] when the text fits at it, else the largest size from [least] up, in quarter points, at
 * which it does ([TextAutoSize.StepBased]). The first check is not StepBased's own: its sizes are
 * whole steps above [least] in floating point, so a text that fits at [size] could come out a step
 * under it.
 */
private data class OwnSizeOrShrunk(val least: TextUnit, val size: TextUnit) : TextAutoSize {
    override fun TextAutoSizeLayoutScope.getFontSize(constraints: Constraints, text: AnnotatedString): TextUnit {
        val atSize = performLayout(constraints, text, size)
        if (!atSize.didOverflowWidth && !atSize.didOverflowHeight) return size
        return with(TextAutoSize.StepBased(minFontSize = least, maxFontSize = size, stepSize = 0.25.sp)) { getFontSize(constraints, text) }
    }
}

/** The least share of the default size a header text shrinks to, as iOS's own `minimumScaleFactor`s in the widgets go. */
private const val ShrinkFloor = 0.75f

/**
 * The size the default text size draws a one-line text at whose own size there is [size], at any text
 * size: [OwnSizeOrShrunk] as [shrinkToFit] gives it at the default size, from [size] down to
 * [ShrinkFloor] of it in quarter points, cut at that floor where nothing fits. Worked in the default
 * size's own pixels, with StepBased's search and arithmetic as it runs there, so it lands on the very
 * pixels the default size draws the text at in the same room: a point at this text size is not those
 * pixels (Android's curve does not scale every point size alike, and a conversion there and back can
 * fall a hair short of a whole pixel, which the hinted face would then draw a pixel smaller), so each
 * size is asked for as the least point size this text size draws at no fewer pixels ([atLeastSp]).
 */
private data class ShrunkAsAtDefault(val size: Dp) : TextAutoSize {
    override fun TextAutoSizeLayoutScope.getFontSize(constraints: Constraints, text: AnnotatedString): TextUnit {
        // The pixels the default size lays a StepBased size out at: its point there and back.
        fun drawn(px: Float) = px / density * density
        fun overflows(px: Float): Boolean {
            val layout = performLayout(constraints, text, atLeastSp(px))
            return layout.didOverflowWidth || layout.didOverflowHeight
        }
        val own = size.value * density
        if (!overflows(own)) return atLeastSp(own)
        val step = ShrinkStep.toPx()
        val smallest = (size * ShrinkFloor).toPx()
        var min = smallest
        var max = own
        var current = (min + max) / 2
        while (max - min >= step) {
            if (overflows(drawn(current))) max = current else min = current
            current = (min + max) / 2
        }
        current = floor((min - smallest) / step) * step + smallest
        if (current + step <= own && !overflows(drawn(current + step))) current += step
        return atLeastSp(drawn(current))
    }
}

/** [OwnSizeOrShrunk]'s step at the default text size, where a quarter point is a quarter dp. */
private val ShrinkStep = 0.25.dp

/**
 * The least point size this text size draws at no fewer than [px] pixels: [px]'s own, a float step
 * up where the conversion back falls short of it.
 */
private fun Density.atLeastSp(px: Float): TextUnit {
    var sp = px.toSp().value
    while (sp.sp.toPx() < px) sp = sp.nextUp()
    return sp.sp
}

/**
 * How many lines the title and the caption may take. One at the default text size, as always, and
 * in a Latin-script interface at every size, where [shrinkToFit] already holds them on their line.
 * Above the default size, under Arabic, Urdu and Bengali, which have no shrink, two (accessibility
 * round 2, spec §7): there the caption ran off its line from 115 % ("الجزء 28 · صفحة" with no
 * page), a Bengali title from the default size on ("Al-Mumtahanah" showed "Al-"), and an Arabic one
 * at twice the size. A text that fits its one line lays out on that line exactly as before; only one
 * that would be cut takes the second, and the room for it is kept while the reader reads ([held]); on
 * Android a Bengali-interface title no line of which may end between its words keeps one
 * ([latinTitleFit]). At the default size the Bengali title takes the Latin interfaces' shrink on its
 * one line (the owner's answer to A53), and every other text is drawn as before (owner's answer 6 of
 * 26 November: nothing else changes there).
 */
@Composable
private fun headerLines(): Int = if (LocalDensity.current.fontScale > 1f && !isLatinScriptUi()) 2 else 1

/**
 * Where [headerLines] gives a second line, a text that two lines at its own [size] would still cut,
 * or would break inside a word, steps down until it fits them with whole words, never below the size
 * the default text size draws it at (Mohamed's accessibility rule), which holds every surah name in
 * two lines on a 360 dp phone: العنكبوت and المرسلات, one word each and wider than the header at
 * twice the size, and the Bengali interface's "Al-Muddaththir" from 115 %, whose second word alone is
 * wider than it. Null wherever there is no second line, so the text is drawn as before.
 *
 * With [asAtDefault] (on Android the Bengali interface's Latin title where its line breaker cannot end
 * a line between its words, [latinTitleFit]), a text that no size from its own down to the default
 * size's fits whole is drawn at the size the default text size draws it at instead ([ShrunkAsAtDefault]).
 */
@Composable
private fun twoLinesWhole(size: TextUnit, asAtDefault: Boolean = false): TextAutoSize? {
    val fontScale = LocalDensity.current.fontScale
    if (fontScale <= 1f || isLatinScriptUi()) return null
    return OwnSizeOrWholeWords(
        least = (size.value / fontScale).sp,
        size = size,
        // The style's size is the default size's in dp: there a point is a dp.
        asAtDefault = if (asAtDefault) ShrunkAsAtDefault(size.value.dp) else null,
    )
}

/**
 * [size] when the text fits its lines at it with no word broken across two, else the largest size
 * from [least] up, in quarter points, at which it does; where none does, the size [asAtDefault] gives,
 * or [least] without one. A line may end only after a space or a hyphen, or at the text's end: "Al-"
 * and "Mumtahanah" may stand on two lines, "العنكب" and "وت" may not. Read from the laid-out lines,
 * not from the width: a word wider than the line is broken inside itself without overflowing it.
 */
private data class OwnSizeOrWholeWords(val least: TextUnit, val size: TextUnit, val asAtDefault: TextAutoSize? = null) : TextAutoSize {
    override fun TextAutoSizeLayoutScope.getFontSize(constraints: Constraints, text: AnnotatedString): TextUnit {
        fun fits(fontSize: Float): Boolean {
            val layout = performLayout(constraints, text, fontSize.sp)
            if (layout.didOverflowHeight) return false
            return (0 until layout.lineCount).all { line -> endsBetweenWords(text.text, layout.getLineEnd(line)) }
        }
        wholeWordsSize(size.value, least.value, ::fits)?.let { return it.sp }
        return asAtDefault?.let { with(it) { getFontSize(constraints, text) } } ?: least
    }
}

/**
 * How the Bengali interface's Latin title takes the two lines [headerLines] gives it above the default
 * size (OB1, the owner's answer of 29 November 2026). Where titles step down ([stepsDown]: on Android,
 * [titlesStepDownOnOneLine]) and the title's line breaker may not end a line between its words
 * ([wraps], asked only there; on Android only "Ali 'Imran" may, at its space), the title takes one
 * line, at the size from its own down to the default size's at which it fits it, as before; where none
 * does, at the size the default text size draws it at ([ShrunkAsAtDefault]), so it is whole where the
 * default size has it whole and cut at the shrink's floor on its one line where the default size cuts
 * it there, never smaller and never larger than there. Everywhere else, the iPhone included, it takes
 * the two lines with whole words, as every text there does. Android's breaker ends no line after a
 * hyphen (Minikin leaves a hyphen to the hyphenator, which Compose's default Hyphens.None turns off), so
 * there every name but "Ali 'Imran" is one word: on two lines "Al-Mumtahanah" broke inside its word
 * ("Al-Mumtahana" over "h" on a 360 dp phone from 115 %) and took a line more than its neighbours, so a
 * Mushaf page turn into and out of its pages moved the page.
 */
internal data class LatinTitleFit(val maxLines: Int, val asAtDefault: Boolean)

internal fun latinTitleFit(stepsDown: Boolean, wraps: Boolean): LatinTitleFit =
    if (stepsDown && !wraps) LatinTitleFit(maxLines = 1, asAtDefault = true) else LatinTitleFit(maxLines = 2, asAtDefault = false)

/** A test's word on [titlesStepDownOnOneLine]; null in the app, which takes the platform's. */
internal val LocalTitlesStepDownOverride = staticCompositionLocalOf<Boolean?> { null }

/** Whether [text]'s own line breaker may end a line between its words in [style] ([breaksBetweenWords]), measured once. */
@Composable
private fun wrapsBetweenWords(text: String, style: TextStyle): Boolean {
    val measurer = rememberTextMeasurer()
    return remember(text, style, measurer) { measurer.breaksBetweenWords(text, style) }
}

/**
 * Whether [text]'s own line breaker, given less than the text's width in [style], ends its first line
 * after a space or a hyphen rather than inside a word. Asked first a pixel short of that width, as
 * [widestWrapping] asks, and, where the breaker still lays the text on one line there (on the iPhone
 * simulator "Al-Fatihah" at twice the size and four other names on a 320 dp phone), a thirty-second of
 * the width shorter each time, until it breaks it. A text with no space and no hyphen cannot, without
 * a layout.
 */
private fun TextMeasurer.breaksBetweenWords(text: String, style: TextStyle): Boolean {
    if (text.none { it.isWhitespace() || it == '-' }) return false
    val width = measure(text, style, softWrap = false, maxLines = 1).size.width
    var room = width - 1
    while (room > 0) {
        val tight = measure(text, style, maxLines = 2, constraints = Constraints(maxWidth = room))
        if (tight.lineCount > 1) return endsBetweenWords(text, tight.getLineEnd(0))
        room -= (width / 32).coerceAtLeast(1)
    }
    return false
}

/**
 * [OwnSizeOrWholeWords]' search, in points: [size] when [fits] says the text's lines end only between
 * words there, else the first of the sizes a quarter point apart down from it, above [least], and then
 * [least] itself, at which they do; null where none does.
 */
internal fun wholeWordsSize(size: Float, least: Float, fits: (Float) -> Boolean): Float? {
    if (fits(size)) return size
    var step = size - WholeWordsStep
    while (step > least) {
        if (fits(step)) return step
        step -= WholeWordsStep
    }
    return least.takeIf(fits)
}

/** Whether a line of [text] that ends at [end] ends between words: after a space or a hyphen, or at the text's end. */
internal fun endsBetweenWords(text: String, end: Int): Boolean =
    end >= text.length || (end > 0 && (text[end - 1].isWhitespace() || text[end - 1] == '-'))

/** [OwnSizeOrWholeWords]' step, in points: the quarter point the Latin shrink steps by. */
private const val WholeWordsStep = 0.25f

/**
 * The height a header text keeps where [headerLines] gives it a second line, so that the header does
 * not change height while the reader reads (accessibility round 2, the review of Task 7). The caption
 * follows the reading position, the Mushaf's page or the first ayah on screen, and the Mushaf's title
 * the page's surah. A text took its second line only where it was too wide, so at a size where some of
 * them fit their line and others did not, a page turn or a scroll across a page grew or shrank the
 * header, and the page under it moved and, in the Mushaf, was laid out again: 63 dp, then 80, at
 * 115 % in Arabic, where juz 28's caption takes two lines and the first pages' fit one. Now the text
 * keeps the height of the tallest of its texts in its room: [twoLines] where [widestWrapping] does not
 * fit its line, else [oneLine]. A text that does not fit and cannot wrap (العنكبوت, one word) steps
 * down on its one line, and one that wraps takes at most two lines at most its own size, so none is
 * taller. Where every text fits its line, [oneLine] is the tallest one's own height. On Android a
 * Bengali-interface name may wrap only at its space ("Ali 'Imran"), so the others keep one line there
 * ([latinTitleFit]): until they did, "Al-Mumtahanah" broke inside its word onto a second line that one
 * held line did not hold, and a 360 dp Mushaf moved by a line turning into and out of its pages.
 */
private data class HeldHeight(
    /** The widest of the texts that may end a line inside themselves, in whole pixels; 0 if none may. */
    val widestWrapping: Int,
    /** One line, and two, of every character the texts use, so of every font they are drawn in: a
     * Bengali-interface name with an apostrophe is a pixel taller on one line than one without, and
     * two pixels on two. */
    val oneLine: Int,
    val twoLines: Int,
)

/**
 * [texts], every one a header text can show without leaving its screen, measured once: the widest of
 * those that may end a line inside themselves ([widestWrapping]), and one and two lines of every
 * character they use. Null where [headerLines] gives one line (the default size, and a Latin-script
 * interface at every size) and where there are no texts, so the text is laid out as before.
 */
@Composable
private fun heldHeight(texts: List<String>, style: TextStyle): HeldHeight? {
    if (texts.isEmpty() || headerLines() < 2) return null
    val measurer = rememberTextMeasurer()
    return remember(texts, style, measurer) {
        val every = texts.flatMap { it.asIterable() }.distinct().joinToString("")
        HeldHeight(
            widestWrapping = measurer.widestWrapping(texts, style),
            oneLine = measurer.measure(every, style, softWrap = false, maxLines = 1).size.height,
            twoLines = measurer.measure("$every\n$every", style, softWrap = false, maxLines = 2).size.height,
        )
    }
}

/**
 * The width, in whole pixels, of the widest of [texts] that may end a line inside itself: whose own
 * line breaker, a pixel short of its width, ends the first line after a space or a hyphen, as
 * [OwnSizeOrWholeWords] allows. 0 if none may. Asked of the line breaker, not of the characters:
 * "Al-'Ankabut" has a hyphen but no line may end before a quotation mark (its apostrophe), so it
 * breaks inside its word there and steps down on one line instead. Tried from the widest down; a text
 * with no space and no hyphen is passed over without a layout, since no line of it can end after one:
 * in the Arabic and Urdu Mushaf that is every surah name but آل عمران.
 */
private fun TextMeasurer.widestWrapping(texts: List<String>, style: TextStyle): Int {
    for (index in widestFirst(texts, style)) {
        val text = texts[index]
        if (text.none { it.isWhitespace() || it == '-' }) continue
        val width = measure(text, style, softWrap = false, maxLines = 1).size.width
        val tight = measure(text, style, maxLines = 2, constraints = Constraints(maxWidth = (width - 1).coerceAtLeast(0)))
        val end = tight.getLineEnd(0)
        if (tight.lineCount > 1 && end > 0 && (text[end - 1].isWhitespace() || text[end - 1] == '-')) return width
    }
    return 0
}

/**
 * The widest caption the header can show, for [heldHeight]: the juz and page line with the widest juz
 * of the thirty and the widest page of the Mushaf's 604, in the interface's digits. The digits are
 * proportional, so it is not juz 28 and page 549 but, in the system faces, juz 30 and page 444. It uses
 * every font a caption does (the line's words, its dot, the digits), so its lines are as tall as any
 * caption's. Every juz with every page, though juz 30 starts on page 582: at most a pixel wider than
 * the widest caption a page really has (task notes). Null where [heldHeight] is.
 */
@Composable
private fun widestCaption(style: TextStyle): String? {
    if (headerLines() < 2) return null
    val format = LocalPlatformFormat.current
    val measurer = rememberTextMeasurer()
    val (juz, page) = remember(format, style, measurer) {
        val juzs = (1..JUZ_COUNT).map { format.localizedDigits(it) }
        val pages = (1..MUSHAF_PAGES).map { format.localizedDigits(it) }
        juzs[measurer.widestFirst(juzs, style).first()] to pages[measurer.widestFirst(pages, style).first()]
    }
    return separated(stringResource(Res.string.quran_juz_page, juz, page))
}

/** The Quran's thirty juz, the caption's first number. */
private const val JUZ_COUNT = 30

/**
 * [texts]' indices from the widest on one line in [style] down: one layout of them all, a line each,
 * not one layout each (one each, the 604 page numbers took 31 to 39 ms on the simulator; this, 1.5). By each
 * line's own width rather than whole pixels, so that of two texts a fraction of a pixel apart the wider
 * comes first; with it the widest juz with the widest page is the widest of all 18,120 captions in
 * Arabic, Urdu and Bengali at nine sizes to twice the default, and the widest surah name the widest of
 * the 114 (task notes, Taqwa-work/a11y-round-2/task7/fix2/characterize3.txt).
 */
internal fun TextMeasurer.widestFirst(texts: List<String>, style: TextStyle): List<Int> {
    val lines = measure(texts.joinToString("\n"), style, softWrap = false)
    return texts.indices.sortedByDescending { lines.getLineRight(it) - lines.getLineLeft(it) }
}

/** The text's box at least as tall as [held] holds for its room: see [HeldHeight]. Nothing where it is null. */
private fun Modifier.held(held: HeldHeight?): Modifier = if (held == null) this else this then HeldElement(held)

/**
 * [held]'s element: equal for equal heights, so a header that recomposes with the same texts (as a
 * download's ring moves on) leaves its title and caption alone.
 */
private data class HeldElement(val held: HeldHeight) : ModifierNodeElement<HeldNode>() {
    override fun create() = HeldNode(held)

    override fun update(node: HeldNode) {
        node.held = held
        node.invalidateMeasurement()
    }
}

private class HeldNode(var held: HeldHeight) : Modifier.Node(), LayoutModifierNode {
    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val least = if (held.widestWrapping > constraints.maxWidth) held.twoLines else held.oneLine
        val text = measurable.measure(constraints.copy(minHeight = least.coerceIn(constraints.minHeight, constraints.maxHeight)))
        return layout(text.width, text.height) { text.place(0, 0) }
    }
}

/** The 36 dp round icon buttons' size (spec §2.2). */
private val TouchTargetSize = 48.dp
private val IconButtonSize = 36.dp

/**
 * The reader's shared header (spec §2.2): back chevron, title and caption, then the mode-toggle
 * book button and the "Aa" settings button. Used by both [ReaderScreen] (translation mode, this
 * task) and the Mushaf screen (task 8) — [title] and [caption] are already resolved by the
 * caller, since translation mode names the surah while Mushaf mode names the current page's first
 * line's surah, and only the caller knows which.
 *
 * Under an Arabic UI the title is drawn in [mushafFamily] at 20 sp, matching the surah name
 * everywhere else in the app (spec §5.1); otherwise it is [TaqwaText.rowLabel] at extra-bold
 * weight. Callers pick the string to match — [Surah.nameArabic] under Arabic, [Surah.nameLatin]
 * otherwise — since only they know which surah is showing.
 */
@Composable
fun ReaderHeader(
    title: String,
    caption: String,
    mushafSelected: Boolean,
    onBack: () -> Unit,
    onToggleMode: () -> Unit,
    onOpenSheet: () -> Unit,
    /** What recitation is doing for the surah on screen (spec 3a §5.1). */
    recitation: HeaderState = HeaderState.Idle,
    onRecitation: () -> Unit = {},
    /**
     * Every title the header can show without leaving its screen, in the interface's form: the
     * Mushaf's 114 surah names, since it names the surah of the page it is on. Empty where the title
     * stays [title] while the screen is open (translation mode names one surah).
     */
    titles: List<String> = emptyList(),
) {
    val colors = LocalTaqwaColors.current
    val arabic = isRtlLocale()
    Row(
        Modifier
            // Capped with the cards below it (spec: one content-width rule): on a landscape
            // screen an uncapped header would put the back chevron and the "Aa" button a whole
            // hand apart, with the surah name stranded in between.
            .contentWidth()
            .defaultMinSize(minHeight = 56.dp)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        BackChevron(onBack)
        Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
            val lines = headerLines()
            // Above the default size under Arabic, Urdu and Bengali each keeps the height of the tallest
            // it can be while the screen is open ([held]): the caption of any juz and page, the
            // Mushaf's title of any surah. Nothing at the default size.
            if (arabic) {
                val style = TaqwaText.quran(20).copy(fontFamily = mushafFamily())
                Text(
                    title,
                    Modifier.held(heldHeight(titles, style)),
                    style = style,
                    color = colors.textPrimary,
                    maxLines = lines,
                    autoSize = twoLinesWhole(style.fontSize),
                )
            } else {
                val style = TaqwaText.rowLabel.copy(fontWeight = FontWeight.ExtraBold)
                // The surah's Latin name in every interface that comes here, Bengali's included: it
                // shrinks on its one line, at every size under a Latin-script interface and at the
                // default size under Bengali, whose two lines above it take the whole-word fit, or, on
                // Android, one line where no line of the name may end between its words
                // ([latinTitleFit]); the iPhone's line breaker is not asked.
                val stepsDown = LocalTitlesStepDownOverride.current ?: titlesStepDownOnOneLine
                val fit = if (lines > 1) latinTitleFit(stepsDown, wraps = stepsDown && wrapsBetweenWords(title, style)) else null
                Text(
                    title,
                    Modifier.held(heldHeight(titles, style)),
                    style = style,
                    color = colors.textPrimary,
                    maxLines = fit?.maxLines ?: lines,
                    autoSize = shrinkToFit(style.fontSize, shrinks = lines == 1)
                        ?: twoLinesWhole(style.fontSize, asAtDefault = fit?.asAtDefault == true),
                )
            }
            val captionStyle = TaqwaText.caption.copy(fontSize = 12.sp)
            // The caption is the interface's own words, so it shrinks only under a Latin-script one.
            Text(
                caption,
                Modifier.held(widestCaption(captionStyle)?.let { heldHeight(listOf(it), captionStyle) }),
                style = captionStyle,
                color = colors.textSecondary,
                maxLines = lines,
                autoSize = shrinkToFit(captionStyle.fontSize, shrinks = isLatinScriptUi()) ?: twoLinesWhole(captionStyle.fontSize),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            HeaderIconButton(
                selected = mushafSelected,
                description = stringResource(Res.string.quran_reader_mushaf),
                onClick = onToggleMode,
                toggled = mushafSelected,
            ) { tint -> Canvas(Modifier.size(18.dp)) { drawBook(tint) } }
            HeaderIconButton(
                selected = false,
                description = stringResource(Res.string.quran_reader_aa),
                onClick = onOpenSheet,
            ) { tint ->
                Text(
                    "Aa",
                    style = TaqwaText.caption.copy(fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.02).em),
                    color = tint,
                )
            }
            RecitationHeaderButton(recitation, onRecitation)
        }
    }
}

/**
 * The third header button (spec 3a §5.1, §12.7): a speaker at rest, the same speaker inside a
 * 2 dp accent progress ring while the surah is arriving, the three-bar equaliser while the voice
 * is going, and an accent-tinted speaker when it is paused.
 *
 * Four states on one 36 dp disc, and only one of them moves. That is the whole design brief for
 * this button: recitation has to be reachable from every Quran screen without ever being the
 * loudest thing on it, so the button says what it is doing in tint and in a single glyph swap,
 * and nothing else on the page animates at all.
 */
@Composable
private fun RecitationHeaderButton(state: HeaderState, onClick: () -> Unit) {
    val colors = LocalTaqwaColors.current
    // What the button says it will do, not what it is showing: a screen reader announcing
    // "Recitation" over a playing surah would leave the one thing a tap does unsaid.
    val description = stringResource(
        when (state) {
            HeaderState.Idle -> Res.string.recitation_a11y_recitation
            is HeaderState.Downloading -> Res.string.recitation_a11y_downloading
            HeaderState.Playing -> Res.string.recitation_a11y_pause
            HeaderState.Paused -> Res.string.recitation_play
        },
    )
    val live = state is HeaderState.Playing || state is HeaderState.Paused
    // Asked of the resolved strings, not of LocalLayoutDirection: the Mushaf forces its own page
    // to RTL whatever the interface language is, and the glyph follows the interface.
    val mirrored = isRtlLocale()
    HeaderIconButton(
        selected = false,
        description = description,
        onClick = onClick,
        ring = (state as? HeaderState.Downloading)?.fraction,
        tint = if (live) colors.accent else colors.textSecondary,
    ) { tint ->
        if (state is HeaderState.Playing) {
            Equaliser(tint, size = 17.dp)
        } else {
            Canvas(Modifier.size(18.dp)) { drawSpeaker(tint, pointsForward = !mirrored) }
        }
    }
}

/** One 36 dp round header button (spec §2.2): plain for "Aa", accent-haloed when [selected] (the
 * book button in Mushaf mode). No ripple — the halo itself is the selected state's feedback.
 *
 * [ring] draws a 2 dp accent arc around the disc, from the top, clockwise: a download in flight
 * (spec 3a §5.4), so that a reader who dismissed the download sheet and went on reading can still
 * see the surah arriving. It is an arc rather than a filling disc because the glyph inside has to
 * stay legible while it runs.
 *
 * [toggled], given, makes the button a switch for a screen reader, on while it is true: the book
 * button, which switches between the two reading modes (accessibility round 2, spec §5). Null, the
 * button is a button. */
@Composable
private fun HeaderIconButton(
    selected: Boolean,
    description: String,
    onClick: () -> Unit,
    ring: Float? = null,
    tint: Color? = null,
    toggled: Boolean? = null,
    content: @Composable (tint: Color) -> Unit,
) {
    val colors = LocalTaqwaColors.current
    val resolvedTint = tint ?: if (selected) colors.accent else colors.textSecondary
    // The finger gets 44 dp (spec §92); the eye gets the 36 dp disc drawn inside it.
    Box(
        Modifier
            .size(TouchTargetSize)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                // No role for the switch: its own, below, is the one a screen reader hears.
                role = if (toggled == null) Role.Button else null,
                onClick = onClick,
            )
            // Cleared, so the button is one node with no semantics children: Android names a role
            // only then (…DelegateCompat.android.kt:631). Every button has one otherwise: the
            // disc's node below, whose clip(CircleShape) is a graphics layer that sets a Shape on
            // it (ui 1.12.1 Clip.kt, GraphicsLayerModifier.kt), in either mode; the book's halo in
            // Mushaf mode, a background with a shape, sets its Shape on that same node, and the "Aa"
            // glyph, a Text, is a child of its own. Cleared, "Aa" is also not read after the
            // button's name. The clickable's role and click are applied after this, tail to head,
            // and survive it.
            .clearAndSetSemantics {
                contentDescription = description
                // The book button switches between the two modes: "On, Mushaf, Switch", where it
                // used to say "Mushaf" in both (audit sr-mode-button). A switch keeps its click on
                // Android.
                if (toggled != null) {
                    role = Role.Switch
                    toggleableState = ToggleableState(toggled)
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        if (ring != null) {
            Canvas(Modifier.size(IconButtonSize)) {
                val stroke = 2.dp.toPx()
                val inset = stroke / 2f
                drawArc(
                    color = colors.track,
                    startAngle = -90f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = Size(size.width - stroke, size.height - stroke),
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
                drawArc(
                    color = colors.accent,
                    startAngle = -90f,
                    sweepAngle = 360f * ring.coerceIn(0f, 1f),
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = Size(size.width - stroke, size.height - stroke),
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
            }
        }
        Column(
            Modifier
                .size(IconButtonSize)
                .clip(CircleShape)
                .then(if (selected) Modifier.background(colors.accent.copy(alpha = 0.18f), CircleShape) else Modifier),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            content(resolvedTint)
        }
    }
}

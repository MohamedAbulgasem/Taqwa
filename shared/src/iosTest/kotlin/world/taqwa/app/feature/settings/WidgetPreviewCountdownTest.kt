package world.taqwa.app.feature.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import platform.Foundation.NSLocale
import world.taqwa.app.design.TaqwaThemeBody
import world.taqwa.app.domain.Prayer
import world.taqwa.app.domain.WidgetBackground
import world.taqwa.app.feature.prayer.inLanguage
import world.taqwa.app.i18n.ClockFormat
import world.taqwa.app.i18n.IosPlatformFormat
import world.taqwa.app.i18n.LocalPlatformFormat
import world.taqwa.app.i18n.PrayerNaming
import world.taqwa.app.i18n.UiLanguage
import world.taqwa.app.i18n.localizedPrayerName
import world.taqwa.app.widget.MediumWidgetSunriseHook
import world.taqwa.app.widget.WidgetContent
import world.taqwa.app.widget.WidgetPictureBridge
import world.taqwa.app.widget.WidgetPrayerRow
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The picture's wide card keeps the time under its countdown whole (Persian, 4 December 2026). Its
 * countdown column stacks the label, on two lines at most, over the countdown and the time in the
 * card's fixed height. On Android 16 Persian's digits, and Arabic's and Urdu's own, are drawn with
 * the label in Noto Naskh Arabic, whose lines are 1.70 of their size, and a Persian label on two
 * lines pushed the time out of the card: only the tops of its digits showed. The simulator's Arabic
 * face draws its lines shorter, so at the default size every language fits here; the column is
 * pushed past the card the same way where a language not written in Latin script draws the picture
 * at the phone's larger text sizes, which it follows (spec rule 2).
 *
 * Wherever the column fits it is drawn as it always was: the label at 10 sp on two lines at most,
 * the countdown at 26 and the time at 10. Where it would not, the label is drawn on one line, if
 * the column then fits and the list beside it still holds every row whole, or the three lines at
 * one share of their sizes; either way the time and the countdown are whole and inside the card.
 * Each language draws its own phone's digits: Arabic, Urdu, Persian and Bengali their own.
 *
 * With Show sunrise on, where the medium widget draws Sunrise, the list beside the column has six
 * rows; beside a column widened for its label on one line they stay whole too, each name apart from
 * its time and every row inside the card.
 */
@OptIn(ExperimentalTestApi::class)
class WidgetPreviewCountdownTest {

    @AfterTest
    fun clearHook() {
        WidgetPictureBridge.mediumWidget = null
    }

    @Test
    fun atTheDefaultSizeEveryLanguageDrawsTheColumnAsItAlwaysWasAndTheTimeWhole() {
        for ((tag, locale) in PHONES) inLanguage(tag) {
            for (width in listOf(296.dp, 338.dp)) runComposeUiTest {
                val column = picture(tag, locale, width, fontScale = 1f)
                val what = "$tag in $width"
                column.assertWholeInsideTheCard(what)
                assertEquals(Drawn.AS_IT_WAS, column.drawn(), "$what: ${column.sizes()}")
            }
        }
    }

    @Test
    fun aColumnPushedPastTheCardAtALargerTextSizeKeepsItsTimeWhole() {
        var oneLine = 0
        var shrunk = 0
        for ((tag, locale) in PHONES.filter { (tag, _) -> tag in listOf("fa", "ar", "ur", "bn", "hi") }) inLanguage(tag) {
            for (width in listOf(296.dp, 338.dp)) for (fontScale in listOf(1.3f, 1.5f, 2f)) runComposeUiTest {
                val column = picture(tag, locale, width, fontScale)
                val what = "$tag in $width at ${fontScale}x"
                column.assertWholeInsideTheCard(what)
                when (column.drawn()) {
                    Drawn.AS_IT_WAS -> Unit
                    Drawn.ON_ONE_LINE -> {
                        oneLine++
                        column.assertEveryRowWhole(what)
                    }
                    Drawn.SHRUNK -> shrunk++
                    Drawn.SHRUNK_ON_ONE_LINE -> column.assertEveryRowWhole(what)
                    Drawn.OTHERWISE -> error("$what: drawn ${column.sizes()}")
                }
            }
        }
        // The case the fix is for is reached at least once here, in each of its two forms.
        assertTrue(oneLine > 0 && shrunk > 0, "$oneLine on one line, $shrunk shrunk")
    }

    @Test
    fun besideAColumnOnOneLineTheSixRowsWithSunriseStayWhole() {
        // The medium widget says it draws Sunrise, so the picture offers the six rows.
        WidgetPictureBridge.mediumWidget = object : MediumWidgetSunriseHook {
            override fun drawsSunrise(content: WidgetContent, languageTag: String, arabicIndicDigits: Boolean, width: Double, height: Double) = true
        }
        var oneLineWithSix = 0
        for ((tag, locale) in PHONES) inLanguage(tag) {
            val scales = if (tag in listOf("fa", "ar", "ur", "bn", "hi")) listOf(1f, 1.3f, 1.5f, 2f) else listOf(1f)
            for (width in listOf(296.dp, 338.dp)) for (fontScale in scales) runComposeUiTest {
                val column = picture(tag, locale, width, fontScale, sunrise = true)
                val what = "$tag in $width at ${fontScale}x with sunrise"
                column.assertWholeInsideTheCard(what)
                val six = column.drawnRows().size == 6
                if (fontScale == 1f) assertTrue(six, "$what: the five rows drawn at the default size")
                // Where even half their size does not fit, the picture keeps the five rows, as with Show
                // sunrise off (sixRowsShare), and those are not this test's.
                if (six) column.assertEveryRowWhole(what)
                if (six && column.drawn() == Drawn.ON_ONE_LINE) oneLineWithSix++
            }
        }
        // The case asked about is reached: six rows beside a column on one line.
        assertTrue(oneLineWithSix > 0, "no picture drew six rows beside a column on one line")
    }

    /**
     * At the default size the five rows are drawn as they always were, in every language and both
     * widths: under a language not written in Latin script at their own 9 sp (spec rule 2), each
     * name apart from its time and every row inside the card. The picture changes only where it was
     * cut (build 7).
     */
    @Test
    fun atTheDefaultSizeEveryLanguageDrawsItsFiveRowsAsTheyWere() {
        for ((tag, locale) in PHONES) inLanguage(tag) {
            for (width in listOf(296.dp, 338.dp)) runComposeUiTest {
                val column = picture(tag, locale, width, fontScale = 1f)
                val what = "$tag in $width"
                column.assertEveryRowWhole(what)
                if (tag in NOT_LATIN) assertEquals(listOf(9f), column.rowSizes(), "$what: the rows' sizes")
            }
        }
    }

    /**
     * Where a language not written in Latin script draws the picture at a larger text size, its five
     * rows at their own size were taller than the card and the last was cut: on the iPhone in the
     * 296 dp width under Bengali and Hindi from 130 % and Persian and Urdu at 200 %. There they are
     * drawn at the largest share at which they are whole, one for all five: the last row's time down
     * to its digits' ink, its name into the card's padding. At 115 %, one of Android's own steps,
     * Arabic's, Urdu's and Persian's rows only passed the list by the line under the last time's
     * digits, and they keep their own 9 sp (review of build 7).
     */
    @Test
    fun atALargerTextSizeTheFiveRowsStayWholeInsideTheCard() {
        val smaller = mutableListOf<String>()
        for ((tag, locale) in PHONES.filter { (tag, _) -> tag in NOT_LATIN }) inLanguage(tag) {
            for (width in listOf(296.dp, 338.dp)) for (fontScale in listOf(1.15f, 1.3f, 1.5f, 2f)) runComposeUiTest {
                val column = picture(tag, locale, width, fontScale)
                val what = "$tag in $width at ${fontScale}x"
                column.assertEveryRowWhole(what)
                column.assertWholeInsideTheCard(what)
                val sizes = column.rowSizes()
                assertEquals(1, sizes.size, "$what: the rows are drawn at sizes $sizes, not one")
                if (sizes.single() < 9f) smaller += "$tag $width ${fontScale}x"
            }
        }
        // The cut cases are among those drawn smaller, and Arabic, Urdu and Persian at 115 % are not.
        for (case in listOf("bn 296.0.dp 1.3x", "hi 296.0.dp 1.3x", "fa 296.0.dp 2.0x", "ur 296.0.dp 2.0x")) {
            assertTrue(case in smaller, "$case is drawn at its own size; drawn smaller: $smaller")
        }
        assertTrue(smaller.none { it.endsWith(" 1.15x") && it.substringBefore(' ') in listOf("ar", "ur", "fa") }, "drawn smaller at 115 %: $smaller")
    }

    /** How the column's three lines are drawn. */
    private enum class Drawn { AS_IT_WAS, ON_ONE_LINE, SHRUNK, SHRUNK_ON_ONE_LINE, OTHERWISE }

    /** The wide card's countdown column as drawn, and the picture around it. */
    private class Column(
        val test: ComposeUiTest,
        val content: WidgetContent,
        val countdown: String,
        val picture: DpRect,
    ) {
        /** The [index]th drawn text that says [text]: the small card's comes first, then the wide card's. */
        fun layout(text: String, index: Int): TextLayoutResult {
            val layouts = mutableListOf<TextLayoutResult>()
            test.onAllNodesWithText(text, useUnmergedTree = true)[index]
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            return layouts.single()
        }

        fun bounds(text: String, index: Int): DpRect = test.onAllNodesWithText(text, useUnmergedTree = true)[index].getUnclippedBoundsInRoot()

        val label get() = layout(content.countdownLabel, 1)
        val number get() = layout(countdown, 1)
        val time get() = layout(content.nextClockTime, 1)

        fun sizes() = "label ${label.layoutInput.style.fontSize} on ${label.layoutInput.maxLines} lines at most " +
            "(${label.lineCount} drawn, ${label.size} px in ${label.layoutInput.constraints}), countdown " +
            "${number.layoutInput.style.fontSize} (${number.size} px), time ${time.layoutInput.style.fontSize} (${time.size} px)"

        fun drawn(): Drawn {
            val l = label.layoutInput
            val shares = listOf(l.style.fontSize.value / 10f, number.layoutInput.style.fontSize.value / 26f, time.layoutInput.style.fontSize.value / 10f)
            return when {
                shares.all { it == 1f } && l.maxLines == 2 -> Drawn.AS_IT_WAS
                shares.all { it == 1f } && l.maxLines == 1 -> Drawn.ON_ONE_LINE
                shares.all { it == shares[0] && it < 1f } && l.maxLines == 2 -> Drawn.SHRUNK
                shares.all { it == shares[0] && it < 1f } && l.maxLines == 1 -> Drawn.SHRUNK_ON_ONE_LINE
                else -> Drawn.OTHERWISE
            }
        }

        /**
         * The label not cut short, the countdown and the time each drawn at least as tall as its own one
         * line, measured afresh in its own words and style (a text the column ran out of room for is drawn
         * shorter, cut at the bottom; one the column holds exactly is drawn just as tall), and the label
         * and the time inside the wide card, the picture's 14 dp swatch and the card's 8 dp padding inside it.
         */
        fun assertWholeInsideTheCard(what: String) {
            assertFalse((0 until label.lineCount).any { label.isLineEllipsized(it) }, "$what: the label ends in an ellipsis")
            for ((name, text) in listOf("countdown" to number, "time" to time)) {
                val input = text.layoutInput
                val own = TextMeasurer(input.fontFamilyResolver, input.density, input.layoutDirection)
                    .measure(input.text, input.style, softWrap = false, maxLines = 1).size.height
                assertTrue(text.size.height >= own, "$what: the $name is cut at the bottom, drawn ${text.size.height} px of its $own; ${sizes()}")
            }
            val top = picture.top + 14.dp + 8.dp
            val bottom = picture.top + 14.dp + 100.dp - 8.dp
            for ((name, box) in listOf("label" to bounds(content.countdownLabel, 1), "time" to bounds(content.nextClockTime, 1))) {
                assertTrue(box.top >= top - 0.5.dp && box.bottom <= bottom + 0.5.dp, "$what: the $name is at $box, outside the card's $top to $bottom")
            }
        }

        /** The sizes the list's rows are drawn at, in sp before the text size scales them. */
        fun rowSizes(): List<Float> = drawnRows().map { layout(it.displayName, 0).layoutInput.style.fontSize.value }.distinct()

        /** The list's rows as drawn: the five, with Sunrise after Fajr where the picture draws it. */
        fun drawnRows(): List<WidgetPrayerRow> {
            val sunrise = content.sunrise ?: return content.rows
            val drawn = test.onAllNodesWithText(sunrise.displayName, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
            return content.listRows(withSunrise = drawn)
        }

        /**
         * Every row of the list drawn with its name and its time apart, as the list beside a widened
         * column must keep them, each name inside the card below the row before it and drawn at least
         * as tall as its own line; the last row's name, drawn past its box, may run into the card's
         * padding under the list, and its time keeps its digits: drawn at least to its own baseline and
         * a tenth of an em under it.
         */
        fun assertEveryRowWhole(what: String) {
            val top = picture.top + 14.dp + 8.dp
            val bottom = picture.top + 14.dp + 100.dp - 8.dp
            var above = top
            val rows = drawnRows()
            for (row in rows) {
                val name = bounds(row.displayName, 0)
                assertTrue(name.top >= above - 0.5.dp && name.bottom <= bottom + 0.5.dp, "$what: \"${row.displayName}\" is at $name, outside the card's $above to $bottom")
                above = name.bottom
                val nameLayout = layout(row.displayName, 0)
                val inkLeft = name.left + with(test.density) { nameLayout.getLineLeft(0).toDp() }
                val inkRight = name.left + with(test.density) { nameLayout.getLineRight(0).toDp() }
                val times = test.onAllNodesWithText(row.clockTime, useUnmergedTree = true).fetchSemanticsNodes()
                    .map { node -> node.boundsInRoot.let { r -> with(test.density) { DpRect(r.left.toDp(), r.top.toDp(), r.right.toDp(), r.bottom.toDp()) } } }
                val time = times.single { it.top < name.bottom && name.top < it.bottom && it != name }
                assertTrue(inkRight <= time.left + 0.5.dp || inkLeft >= time.right - 0.5.dp, "$what: \"${row.displayName}\" ($inkLeft to $inkRight) runs into its time at $time")
                assertTrue(time.top >= top - 0.5.dp && time.bottom <= bottom + 0.5.dp, "$what: ${row.clockTime} is at $time, outside the card's $top to $bottom")
                val input = nameLayout.layoutInput
                val own = TextMeasurer(input.fontFamilyResolver, input.density, input.layoutDirection)
                    .measure(input.text, input.style, softWrap = false, maxLines = 1).size.height
                if (row != rows.last()) {
                    assertTrue(nameLayout.size.height >= own, "$what: \"${row.displayName}\" is cut at the bottom, drawn ${nameLayout.size.height} px of its $own")
                    continue
                }
                val card = picture.top + 14.dp + 100.dp
                val ownBottom = name.top + with(test.density) { own.toDp() }
                assertTrue(ownBottom <= card + 0.5.dp, "$what: \"${row.displayName}\" runs out of the card at $ownBottom, the card ends at $card")
                val timeLayout = layout(row.clockTime, 0)
                val ink = with(timeLayout.layoutInput.density) { timeLayout.firstBaseline + 0.1f * timeLayout.layoutInput.style.fontSize.toPx() }
                assertTrue(timeLayout.size.height >= ink, "$what: ${row.clockTime} is cut above its digits' ink, drawn ${timeLayout.size.height} px of $ink")
            }
        }
    }

    /**
     * The picture in [tag]'s language with [locale]'s digits, [width] wide at [fontScale] times the text,
     * in the language's direction, over the sample day, with its Sunrise where [sunrise]; the time under
     * the countdown is a minute after Maghrib's in the list, so it is found apart from the row's.
     */
    private fun ComposeUiTest.picture(tag: String, locale: String, width: Dp, fontScale: Float, sunrise: Boolean = false): Column {
        val format = IosPlatformFormat(ClockFormat.TWENTY_FOUR_HOUR, NSLocale(localeIdentifier = locale), tag)
        lateinit var content: WidgetContent
        lateinit var countdown: String
        setContent {
            val density = LocalDensity.current
            TaqwaThemeBody(dark = false) {
                CompositionLocalProvider(
                    LocalPlatformFormat provides format,
                    LocalLayoutDirection provides if (UiLanguage.of(tag).rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
                    LocalDensity provides Density(density.density, fontScale),
                ) {
                    val sunriseRow = if (sunrise) {
                        WidgetPrayerRow(Prayer.SUNRISE, PrayerNaming.display(Prayer.SUNRISE, tag, localizedPrayerName(Prayer.SUNRISE)), format.clockTime(6, 58), isCurrent = false)
                    } else {
                        null
                    }
                    content = sampleWidgetContent().let { it.copy(nextClockTime = format.clockTime(18, 33), sunrise = sunriseRow) }
                    countdown = previewCountdown(content.countdownMinutes)
                    Box(Modifier.testTag(PICTURE).width(width)) {
                        WidgetPreview(WidgetBackground.FOLLOW_THEME, systemIsDark = false, content = content)
                    }
                }
            }
        }
        waitForIdle()
        return Column(this, content, countdown, onNodeWithTag(PICTURE).getUnclippedBoundsInRoot())
    }

    private companion object {
        const val PICTURE = "picture"

        /** The interface languages not written in Latin script, whose picture follows the phone's text size. */
        val NOT_LATIN = listOf("fa", "ar", "ur", "bn", "hi")

        /** Each interface language and a phone locale that writes its digits: Arabic, Urdu, Persian and Bengali their own. */
        val PHONES = listOf(
            "en" to "en_GB", "ar" to "ar_EG", "ur" to "ur_IN", "bn" to "bn_BD", "fr" to "fr_FR",
            "tr" to "tr_TR", "id" to "id_ID", "fa" to "fa_IR", "ms" to "ms_MY", "hi" to "hi_IN",
        )
    }
}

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
import world.taqwa.app.domain.ObligatoryPrayers
import world.taqwa.app.domain.WidgetBackground
import world.taqwa.app.feature.prayer.inLanguage
import world.taqwa.app.i18n.ClockFormat
import world.taqwa.app.i18n.IosPlatformFormat
import world.taqwa.app.i18n.LocalPlatformFormat
import world.taqwa.app.i18n.PrayerNaming
import world.taqwa.app.i18n.UiLanguage
import world.taqwa.app.widget.WidgetContent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The picture's small card keeps the time under its countdown whole (review of build 5). It stacks
 * the label at 10 sp, the countdown at 30 and the time at 11, each on one line, in the 88 dp its
 * 100 dp box leaves inside, and every language not written in Latin script draws the picture at
 * the phone's own text size (spec rule 2), where the three passed the 88 dp: on Android under
 * Persian at 130 %, on the iPhone by about 150 %. Wherever they fit they are drawn at their own
 * sizes, as before; where they would not, at the largest share of them that fits, down to half.
 */
@OptIn(ExperimentalTestApi::class)
class WidgetPreviewSmallCardTest {

    @Test
    fun atEveryTextSizeTheSmallCardsTextsStayWholeInsideIt() {
        var shrunk = 0
        for ((tag, locale) in PHONES.filter { (tag, _) -> tag in listOf("fa", "ar", "ur", "bn", "hi") }) inLanguage(tag) {
            for (width in listOf(296.dp, 338.dp)) for (fontScale in listOf(1f, 1.3f, 1.5f, 2f)) runComposeUiTest {
                val card = picture(tag, locale, width, fontScale)
                val what = "$tag in $width at ${fontScale}x"
                card.assertWholeInsideTheCard(what)
                val share = card.share(what)
                if (fontScale == 1f) assertEquals(1f, share, "$what: ${card.sizes()}")
                if (share < 1f) shrunk++
            }
        }
        // The case the fix is for is reached.
        assertTrue(shrunk > 0, "no small card was drawn smaller")
    }

    @Test
    fun aLatinPictureDrawsTheSmallCardAtItsOwnSizesWhateverTheTextSize() {
        for ((tag, locale) in PHONES.filter { (tag, _) -> UiLanguage.of(tag).let { !it.rtl } && tag !in listOf("bn", "hi") }) inLanguage(tag) {
            for (prayer in ObligatoryPrayers) for (fontScale in listOf(1f, 2f)) runComposeUiTest {
                val card = picture(tag, locale, 296.dp, fontScale, label = PrayerNaming.countdownLabel(prayer, tag))
                val what = "$tag before $prayer at ${fontScale}x"
                assertEquals(1f, card.share(what), "$what: ${card.sizes()}")
                card.assertWholeInsideTheCard(what)
            }
        }
    }

    /** The small card's texts as drawn, and the card around them. */
    private class SmallCard(
        val test: ComposeUiTest,
        val content: WidgetContent,
        val countdown: String,
        val card: DpRect,
    ) {
        /** The small card's drawn text that says [text]: it comes before the wide card's. */
        fun layout(text: String): TextLayoutResult {
            val layouts = mutableListOf<TextLayoutResult>()
            test.onAllNodesWithText(text, useUnmergedTree = true)[0]
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            return layouts.single()
        }

        fun bounds(text: String): DpRect = test.onAllNodesWithText(text, useUnmergedTree = true)[0].getUnclippedBoundsInRoot()

        val label get() = layout(content.countdownLabel)
        val number get() = layout(countdown)
        val time get() = layout(content.nextClockTime)

        fun sizes() = "label ${label.layoutInput.style.fontSize} (${label.size} px), countdown " +
            "${number.layoutInput.style.fontSize} (${number.size} px), time ${time.layoutInput.style.fontSize} (${time.size} px)"

        /** The one share of their own sizes, 10, 30 and 11 sp, the three are drawn at. */
        fun share(what: String): Float {
            val shares = listOf(
                label.layoutInput.style.fontSize.value / 10f,
                number.layoutInput.style.fontSize.value / 30f,
                time.layoutInput.style.fontSize.value / 11f,
            )
            assertTrue(shares.all { kotlin.math.abs(it - shares[0]) < 0.001f }, "$what: drawn at different shares, ${sizes()}")
            assertTrue(shares[0] in 0.5f..1f, "$what: drawn at ${shares[0]}")
            return shares[0]
        }

        /**
         * The label not cut short, the countdown and the time each drawn whole, at least as wide and
         * as tall as its own one line measured afresh in its own words and style, and the three inside
         * the card's 100 dp less its 6 dp padding.
         */
        fun assertWholeInsideTheCard(what: String) {
            assertFalse(label.isLineEllipsized(0), "$what: the label ends in an ellipsis; ${sizes()}")
            for ((name, text) in listOf("label" to label, "countdown" to number, "time" to time)) {
                val input = text.layoutInput
                val own = TextMeasurer(input.fontFamilyResolver, input.density, input.layoutDirection)
                    .measure(input.text, input.style, softWrap = false, maxLines = 1).size
                assertTrue(text.size.height >= own.height && text.size.width >= own.width, "$what: the $name is cut, drawn ${text.size} px of its $own; ${sizes()}")
            }
            val inside = DpRect(card.left + 6.dp, card.top + 6.dp, card.right - 6.dp, card.bottom - 6.dp)
            for ((name, text) in listOf("label" to content.countdownLabel, "countdown" to countdown, "time" to content.nextClockTime)) {
                val box = bounds(text)
                assertTrue(
                    box.top >= inside.top - 0.5.dp && box.bottom <= inside.bottom + 0.5.dp &&
                        box.left >= inside.left - 0.5.dp && box.right <= inside.right + 0.5.dp,
                    "$what: the $name is at $box, outside the card's $inside; ${sizes()}",
                )
            }
        }
    }

    /**
     * The picture in [tag]'s language with [locale]'s digits, [width] wide at [fontScale] times the text,
     * in the language's direction, over the sample day, its label [label] where given; the time under
     * the countdown is a minute after Maghrib's in the list, so it is found apart from the row's.
     */
    private fun ComposeUiTest.picture(tag: String, locale: String, width: Dp, fontScale: Float, label: String? = null): SmallCard {
        val format = IosPlatformFormat(ClockFormat.TWENTY_FOUR_HOUR, NSLocale(localeIdentifier = locale), tag)
        val rtl = UiLanguage.of(tag).rtl
        lateinit var content: WidgetContent
        lateinit var countdown: String
        setContent {
            val density = LocalDensity.current
            TaqwaThemeBody(dark = false) {
                CompositionLocalProvider(
                    LocalPlatformFormat provides format,
                    LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
                    LocalDensity provides Density(density.density, fontScale),
                ) {
                    content = sampleWidgetContent().let {
                        it.copy(nextClockTime = format.clockTime(18, 33), countdownLabel = label ?: it.countdownLabel)
                    }
                    countdown = previewCountdown(content.countdownMinutes)
                    Box(Modifier.testTag(PICTURE).width(width)) {
                        WidgetPreview(WidgetBackground.FOLLOW_THEME, systemIsDark = false, content = content)
                    }
                }
            }
        }
        waitForIdle()
        // The small card is the row's first, 14 dp inside the swatch: at its left, or its right under a
        // language written right to left.
        val picture = onNodeWithTag(PICTURE).getUnclippedBoundsInRoot()
        val left = if (rtl) picture.right - 14.dp - 100.dp else picture.left + 14.dp
        return SmallCard(this, content, countdown, DpRect(left, picture.top + 14.dp, left + 100.dp, picture.top + 114.dp))
    }

    private companion object {
        const val PICTURE = "picture"

        /** Each interface language and a phone locale that writes its digits: Arabic, Urdu, Persian and Bengali their own. */
        val PHONES = listOf(
            "en" to "en_GB", "ar" to "ar_EG", "ur" to "ur_IN", "bn" to "bn_BD", "fr" to "fr_FR",
            "tr" to "tr_TR", "id" to "id_ID", "fa" to "fa_IR", "ms" to "ms_MY", "hi" to "hi_IN",
        )
    }
}

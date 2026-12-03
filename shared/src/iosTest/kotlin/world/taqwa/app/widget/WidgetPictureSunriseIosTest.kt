package world.taqwa.app.widget

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import world.taqwa.app.domain.Prayer

/**
 * The iPhone's picture of the wide prayer widget (widget sunrise, D2 and D6), with a stand-in for the
 * hook `iOSApp.swift` installs. Swift answers whether the medium widget's own card draws the sunrise
 * in a given content size; which size this iPhone's medium widget gives its card is worked out here,
 * where it can be tested.
 */
class WidgetPictureSunriseIosTest {

    @AfterTest
    fun clearHook() {
        WidgetPictureBridge.mediumWidget = null
    }

    private class Asked(val content: WidgetContent, val languageTag: String, val digits: Boolean, val width: Double, val height: Double)

    /** A hook that records what it was asked and answers [answer], or throws when [answer] is null. */
    private fun answering(answer: Boolean?): MutableList<Asked> {
        val asked = mutableListOf<Asked>()
        WidgetPictureBridge.mediumWidget = object : MediumWidgetSunriseHook {
            override fun drawsSunrise(content: WidgetContent, languageTag: String, arabicIndicDigits: Boolean, width: Double, height: Double): Boolean {
                asked += Asked(content, languageTag, arabicIndicDigits, width, height)
                return answer ?: error("the card could not be measured")
            }
        }
        return asked
    }

    private val content = WidgetContent(
        nextPrayerDisplayName = "Isha · العشاء",
        countdownMinutes = 47,
        nextClockTime = "21:14",
        rows = listOf(
            WidgetPrayerRow(Prayer.FAJR, "Fajr · الفجر", "04:02", isCurrent = false),
            WidgetPrayerRow(Prayer.DHUHR, "Dhuhr · الظهر", "12:58", isCurrent = false),
            WidgetPrayerRow(Prayer.ASR, "Asr · العصر", "16:51", isCurrent = false),
            WidgetPrayerRow(Prayer.MAGHRIB, "Maghrib · المغرب", "19:47", isCurrent = true),
            WidgetPrayerRow(Prayer.ISHA, "Isha · العشاء", "21:14", isCurrent = false),
        ),
        ringProgress = 0.6f,
        countdownLabel = "Isha in",
        nextPrayerShortName = "Isha",
        sunrise = WidgetPrayerRow(Prayer.SUNRISE, "Sunrise · الشروق", "05:37", isCurrent = false),
    )

    private fun asks(languageTag: String = "en", digits: Boolean = false) =
        pictureDrawsSunrise(content, 1f, languageTag, digits) { it }

    @Test
    fun `with no hook the picture keeps its five rows`() {
        assertFalse(asks())
    }

    @Test
    fun `the picture draws Sunrise exactly where the widget's card says it does`() {
        answering(true)
        assertTrue(asks())
        answering(false)
        assertFalse(asks())
    }

    @Test
    fun `a card that cannot be measured keeps the picture's five rows`() {
        answering(null)
        assertFalse(asks())
    }

    @Test
    fun `the card is asked for the content in the interface's face and digits in this iPhone's medium widget`() {
        val asked = answering(true)
        asks(languageTag = "ar", digits = true)
        val one = asked.single()
        assertEquals(content, one.content)
        assertEquals("ar", one.languageTag)
        assertTrue(one.digits)
        val size = thisIphonesMediumContent()
        assertEquals(size.width, one.width)
        assertEquals(size.height, one.height)
    }

    @Test
    fun `each published screen gives its own medium widget either way up`() {
        for ((screen, medium) in IphoneMediumWidget.Published) {
            assertEquals(medium, IphoneMediumWidget.widgetSize(screen.width, screen.height), "$screen")
            assertEquals(medium, IphoneMediumWidget.widgetSize(screen.height, screen.width), "$screen sideways")
        }
    }

    @Test
    fun `the smallest medium widget is a zoomed iPhone SE's and the largest the Pro Max's`() {
        assertEquals(IphoneMediumWidget.Size(292.0, 141.0), IphoneMediumWidget.widgetSize(320.0, 568.0))
        assertEquals(IphoneMediumWidget.Size(292.0, 141.0), IphoneMediumWidget.Published.minBy { it.second.height }.second)
        assertEquals(IphoneMediumWidget.Size(364.0, 170.0), IphoneMediumWidget.Published.maxBy { it.second.height }.second)
    }

    @Test
    fun `a screen Apple's table does not list takes the published screen nearest below it`() {
        // 402 x 874 (iPhone 17 Pro) is under 393 x 852's medium widget, 440 x 956 under 430 x 932's,
        // 420 x 912 under 414 x 896's; a screen under every listed one takes the smallest widget.
        assertEquals(IphoneMediumWidget.Size(338.0, 158.0), IphoneMediumWidget.widgetSize(402.0, 874.0))
        assertEquals(IphoneMediumWidget.Size(364.0, 170.0), IphoneMediumWidget.widgetSize(440.0, 956.0))
        assertEquals(IphoneMediumWidget.Size(360.0, 169.0), IphoneMediumWidget.widgetSize(420.0, 912.0))
        assertEquals(IphoneMediumWidget.Size(292.0, 141.0), IphoneMediumWidget.widgetSize(300.0, 500.0))
    }

    @Test
    fun `the card has the whole widget on iOS 16 and the widget inside its margins from iOS 17`() {
        assertEquals(IphoneMediumWidget.Size(292.0, 141.0), IphoneMediumWidget.contentSize(320.0, 568.0, 16))
        assertEquals(IphoneMediumWidget.Size(260.0, 109.0), IphoneMediumWidget.contentSize(320.0, 568.0, 17))
        assertEquals(IphoneMediumWidget.Size(332.0, 138.0), IphoneMediumWidget.contentSize(430.0, 932.0, 27))
    }
}

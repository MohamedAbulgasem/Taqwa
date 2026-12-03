package world.taqwa.app.feature.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import world.taqwa.app.design.TaqwaThemeBody
import world.taqwa.app.domain.Prayer
import world.taqwa.app.domain.WidgetBackground
import world.taqwa.app.feature.prayer.inLanguage
import world.taqwa.app.widget.MediumWidgetSunriseHook
import world.taqwa.app.widget.WidgetContent
import world.taqwa.app.widget.WidgetPictureBridge
import world.taqwa.app.widget.WidgetPrayerRow
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The picture of the wide prayer widget (Settings › Widgets) draws the list the iPhone's medium
 * widget would (widget sunrise, D2): with Show sunrise on, Sunrise after Fajr where that widget's
 * own card says it draws it, asked through the hook the app installs; the five rows where it says
 * not, and always for a content that carries no sunrise (Show sunrise off), which is not even asked.
 */
@OptIn(ExperimentalTestApi::class)
class WidgetPreviewSunriseTest {

    @AfterTest
    fun clearHook() {
        WidgetPictureBridge.mediumWidget = null
    }

    @Test
    fun withSunriseDrawnTheListIsTheSixRowsSunriseSecond() {
        inLanguage("en") {
            val asked = answering(true)
            runComposeUiTest {
                assertEquals(listOf(FAJR, SUNRISE, DHUHR, ASR, MAGHRIB, ISHA), rowsDrawn(content(sunrise = true)))
            }
            assertTrue(asked.isNotEmpty(), "the picture did not ask the medium widget")
        }
    }

    @Test
    fun whereTheMediumWidgetKeepsFiveRowsSoDoesThePicture() {
        inLanguage("en") {
            answering(false)
            runComposeUiTest {
                assertEquals(listOf(FAJR, DHUHR, ASR, MAGHRIB, ISHA), rowsDrawn(content(sunrise = true)))
            }
        }
    }

    @Test
    fun aContentWithNoSunriseKeepsFiveRowsAndAsksNothing() {
        inLanguage("en") {
            val asked = answering(true)
            runComposeUiTest {
                assertEquals(listOf(FAJR, DHUHR, ASR, MAGHRIB, ISHA), rowsDrawn(content(sunrise = false)))
            }
            assertEquals(0, asked.size, "the picture asked the medium widget about a content with no sunrise")
        }
    }

    /** A hook standing in for the app's, answering [answer]; the list of what it was asked. */
    private fun answering(answer: Boolean): MutableList<Pair<Double, Double>> {
        val asked = mutableListOf<Pair<Double, Double>>()
        WidgetPictureBridge.mediumWidget = object : MediumWidgetSunriseHook {
            override fun drawsSunrise(content: WidgetContent, languageTag: String, arabicIndicDigits: Boolean, width: Double, height: Double): Boolean {
                asked += width to height
                return answer
            }
        }
        return asked
    }

    /** The row names the picture draws for [content], top to bottom. */
    private fun ComposeUiTest.rowsDrawn(content: WidgetContent): List<String> {
        setContent {
            TaqwaThemeBody(dark = false) {
                Box(Modifier.width(338.dp)) {
                    WidgetPreview(WidgetBackground.FOLLOW_THEME, systemIsDark = false, content = content)
                }
            }
        }
        waitForIdle()
        return listOf(FAJR, SUNRISE, DHUHR, ASR, MAGHRIB, ISHA)
            .mapNotNull { name ->
                onAllNodesWithText(name, useUnmergedTree = true).fetchSemanticsNodes().singleOrNull()?.let { name to it.boundsInRoot.top }
            }
            .sortedBy { it.second }
            .map { it.first }
    }

    private fun content(sunrise: Boolean) = WidgetContent(
        nextPrayerDisplayName = ISHA,
        countdownMinutes = 47,
        nextClockTime = "21:14",
        rows = listOf(
            WidgetPrayerRow(Prayer.FAJR, FAJR, "04:02", isCurrent = false),
            WidgetPrayerRow(Prayer.DHUHR, DHUHR, "12:58", isCurrent = false),
            WidgetPrayerRow(Prayer.ASR, ASR, "16:51", isCurrent = false),
            WidgetPrayerRow(Prayer.MAGHRIB, MAGHRIB, "19:47", isCurrent = true),
            WidgetPrayerRow(Prayer.ISHA, ISHA, "21:14", isCurrent = false),
        ),
        ringProgress = 0.6f,
        countdownLabel = "Isha in",
        nextPrayerShortName = "Isha",
        sunrise = if (sunrise) WidgetPrayerRow(Prayer.SUNRISE, SUNRISE, "05:37", isCurrent = false) else null,
    )

    private companion object {
        const val FAJR = "Fajr · الفجر"
        const val SUNRISE = "Sunrise · الشروق"
        const val DHUHR = "Dhuhr · الظهر"
        const val ASR = "Asr · العصر"
        const val MAGHRIB = "Maghrib · المغرب"
        const val ISHA = "Isha · العشاء"
    }
}

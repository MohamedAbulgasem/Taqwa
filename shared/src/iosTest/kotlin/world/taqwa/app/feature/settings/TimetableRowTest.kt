package world.taqwa.app.feature.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import world.taqwa.app.design.TaqwaThemeBody
import world.taqwa.app.domain.PrayerSettings
import world.taqwa.app.feature.prayer.assertWhole
import world.taqwa.app.feature.prayer.inLanguage
import world.taqwa.app.i18n.ClockFormat
import world.taqwa.app.resources.Res
import world.taqwa.app.resources.authority_ift
import world.taqwa.app.resources.method_egyptian
import world.taqwa.app.resources.method_turkey
import kotlin.test.Test

/**
 * Settings › Prayer times: the Timetable row names the timetable the times come from, as the
 * Settings root's Prayer times row does, and like it shows the name whole (spec, "Layout holds":
 * "the timetable's name shows whole"). It was cut with an ellipsis at the iPhone's two largest
 * text sizes in 1.7.0 and in Manrope ("Egyptian General Auth…"); a name that cannot sit beside the
 * label now goes under it. On a 360 dp phone at the default text size and the larger ones.
 */
@OptIn(ExperimentalTestApi::class)
class TimetableRowTest {

    private fun ComposeUiTest.screen(timetable: String, fontScale: Float) {
        setContent {
            val density = LocalDensity.current
            TaqwaThemeBody(dark = false) {
                CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                    Box(Modifier.width(360.dp)) {
                        PrayerTimesSettingsScreen(
                            settings = PrayerSettings(timetable = timetable), status = null, adjustmentsPaused = false,
                            placeName = null, today = LocalDate(2026, 11, 20), clockFormat = ClockFormat.TWENTY_FOUR_HOUR,
                            onClockFormat = {}, onSchool = {}, onHijriOffset = {}, onShowSunrise = {}, onShowBothAsr = {},
                            onShowWhereDiffer = {}, onSaudiFajrLater = {}, onBack = {}, onOpenTimetable = {},
                            onOpenHighLatitudePicker = {}, onOpenManualAdjustments = {}, onOpenAboutTimes = {},
                        )
                    }
                }
            }
        }
        waitForIdle()
    }

    @Test
    fun theTimetableRowShowsTheWholeName() {
        for ((language, timetables) in TIMETABLES) inLanguage(language) {
            for ((id, name) in timetables) for (fontScale in listOf(1f, 1.3f, 1.35f, 2f)) runComposeUiTest {
                screen(id, fontScale)
                val shown = getString(name)
                try {
                    assertWhole(shown)
                } catch (e: AssertionError) {
                    throw AssertionError("$language at ${fontScale}x: ${e.message}", e)
                }
            }
        }
    }
}

/** Long timetable names a reader can follow from Other methods, or that their place has, each in its interface. */
private val TIMETABLES: List<Pair<String, List<Pair<String, StringResource>>>> = listOf(
    "en" to listOf("other.egyptian" to Res.string.method_egyptian, "ca.ift" to Res.string.authority_ift),
    "fr" to listOf("other.egyptian" to Res.string.method_egyptian),
    "tr" to listOf("other.turkey" to Res.string.method_turkey),
    "id" to listOf("other.egyptian" to Res.string.method_egyptian),
    // Persian and Hindi show it whole too, as new interfaces with no earlier look to keep: at 130 %
    // under Hindi the row cut its timetable's name with an ellipsis (check of build 7).
    "ms" to listOf("other.egyptian" to Res.string.method_egyptian),
    "fa" to listOf("other.egyptian" to Res.string.method_egyptian, "ca.ift" to Res.string.authority_ift),
    "hi" to listOf("other.egyptian" to Res.string.method_egyptian, "ca.ift" to Res.string.authority_ift),
)

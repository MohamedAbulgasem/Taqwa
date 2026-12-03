package world.taqwa.app.feature.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.getString
import world.taqwa.app.design.TaqwaThemeBody
import world.taqwa.app.domain.NotificationSettings
import world.taqwa.app.feature.prayer.assertWhole
import world.taqwa.app.feature.prayer.inLanguage
import world.taqwa.app.resources.Res
import world.taqwa.app.resources.settings_prayer_times
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * The Settings root's Prayer times row names the timetable the times come from, and that name is
 * the one thing on the row a reader cannot get back without opening the screen behind it, so it is
 * shown whole. Manrope is wider than the system face, and the longer names that fit beside the
 * label in 1.7.0 no longer did ("Cape community calendar" ended in an ellipsis); a name that
 * cannot sit beside the label on one line now goes under it. A name that fits stays beside it,
 * exactly as before. On a 360 dp phone, at the default text size and the two larger ones.
 */
@OptIn(ExperimentalTestApi::class)
class PrayerTimesRowTest {

    private fun ComposeUiTest.root(methodName: String, fontScale: Float) {
        setContent {
            val density = LocalDensity.current
            TaqwaThemeBody(dark = false) {
                CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                    Box(Modifier.width(360.dp)) {
                        SettingsRootScreen(
                            cityName = "Cape Town",
                            methodName = methodName,
                            themeName = "System",
                            notificationSettings = NotificationSettings(),
                            onOpenLocation = {},
                            onOpenPrayerTimes = {},
                            onOpenNotifications = {},
                            onOpenAppearance = {},
                            widgetsValue = null,
                            onOpenWidgets = {},
                            onOpenAbout = {},
                            reciterName = "Alafasy",
                            onOpenRecitation = {},
                        )
                    }
                }
            }
        }
        waitForIdle()
    }

    @Test
    fun prayerTimesRowShowsTheWholeName() {
        for ((language, names) in NAMES) inLanguage(language) {
            for (name in names) for (fontScale in SCALES) {
                runComposeUiTest {
                    root(name, fontScale)
                    try {
                        assertWhole(name)
                    } catch (e: AssertionError) {
                        throw AssertionError("$language at ${fontScale}x: ${e.message}", e)
                    }
                }
            }
        }
    }

    /**
     * A short name is drawn as it always was: on the label's line, at its end. (At twice the text
     * size even a short name no longer fits beside the label on a 360 dp phone, so it goes under.)
     */
    @Test
    fun aNameThatFitsStaysBesideTheLabel() = inLanguage("en") {
        for (fontScale in listOf(1f, 1.3f)) {
            runComposeUiTest {
                root(SHORT, fontScale)
                val label = onNodeWithText(getString(Res.string.settings_prayer_times), useUnmergedTree = true).getUnclippedBoundsInRoot()
                val value = onNodeWithText(SHORT, useUnmergedTree = true).getUnclippedBoundsInRoot()
                val labelMiddle = (label.top + label.bottom) / 2
                val valueMiddle = (value.top + value.bottom) / 2
                assertTrue(abs((labelMiddle - valueMiddle).value) <= 1f, "at ${fontScale}x the value sits at $valueMiddle, the label at $labelMiddle")
                assertTrue(value.left >= label.right, "at ${fontScale}x the value starts at ${value.left}, inside the label ending at ${label.right}")
            }
        }
    }
}

/** The names the spike estimated would be cut, each in the interface whose language it is in. */
private val NAMES = listOf(
    "en" to listOf("Cape community calendar", "Egyptian Survey Authority", "Islamic Foundation Toronto", "Egyptian General Authority"),
    "fr" to listOf("Communauté du Cap", "Muftiat du Tatarstan"),
    "tr" to listOf("Diyanet İşleri Başkanlığı"),
)

private const val SHORT = "Umm al-Qura"

private val SCALES = listOf(1f, 1.3f, 2f)

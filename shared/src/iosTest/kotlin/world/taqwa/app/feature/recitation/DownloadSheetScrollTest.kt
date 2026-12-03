package world.taqwa.app.feature.recitation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.getString
import world.taqwa.app.design.TaqwaThemeBody
import world.taqwa.app.feature.prayer.inLanguage
import world.taqwa.app.recitation.Reciter
import world.taqwa.app.resources.Res
import world.taqwa.app.resources.recitation_auto_download
import world.taqwa.app.resources.recitation_use_mobile_once
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * The download sheet holds more than a phone's screen at twice the text size: the reciter, the
 * priced button, "Over Wi-Fi. Use mobile data this once", the switch for future surahs and "Download
 * the whole Quran". In 1.7.0, and taller in Manrope, the last of them were below the screen's edge
 * with no way to reach them; the sheet now scrolls, so each can be brought into view and tapped.
 * The sheet's content in 360 by 480 dp, about what a sheet has on a 360 dp phone at 2x.
 */
@OptIn(ExperimentalTestApi::class)
class DownloadSheetScrollTest {

    private val reciter = Reciter(
        id = "ar.alafasy", nameEn = "Mishary Rashid Alafasy", nameAr = "مشاري راشد العفاسي", style = "murattal",
        kbps = 64, gapMs = 300, hue = "amber", release = "audio-ar.alafasy-v1", totalBytes = 1_000_000_000L,
    )

    @Test
    fun everyControlCanBeScrolledIntoViewAtTwiceTheTextSize() = inLanguage("en") {
        runComposeUiTest {
            setContent {
                val density = LocalDensity.current
                TaqwaThemeBody(dark = false) {
                    CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                        Box(Modifier.size(360.dp, 480.dp)) {
                            DownloadSheet(
                                sheet = DownloadSheetState(1, reciter, 55_800_000L, SheetPhase.Ready(needsWifiNote = true)),
                                surahName = "Al-Fatiha",
                                wholeQuran = WholeQuran.Offer(bytes = 1_000_000_000L, missing = 113),
                                onConfirm = { _, _ -> }, onWholeQuran = {}, onCancel = {}, onRetry = {}, onChangeReciter = {},
                            )
                        }
                    }
                }
            }
            waitForIdle()
            val last = listOf(
                getString(Res.string.recitation_use_mobile_once),
                getString(Res.string.recitation_auto_download),
                "Download the whole Quran",
            )
            for (text in last) {
                val node = onNodeWithText(text, substring = true, useUnmergedTree = true)
                node.performScrollTo()
                waitForIdle()
                val bounds = node.getUnclippedBoundsInRoot()
                assertTrue(bounds.top >= 0.dp && bounds.bottom <= 480.dp, "\"$text\" is at $bounds, outside the sheet's 480 dp")
            }
        }
    }
}

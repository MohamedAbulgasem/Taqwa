package world.taqwa.app.feature.recitation

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import world.taqwa.app.design.TaqwaThemeBody
import world.taqwa.app.feature.prayer.inLanguage
import world.taqwa.app.recitation.DownloadFailure
import world.taqwa.app.recitation.Reciter
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The sheet's whole-Quran offer after a whole Quran was refused for room (WP54). Once room has
 * been freed, a refused surah's sheet opens on its Download button, and the quiet second button
 * offers the whole Quran again, priced as Settings prices it under its sentence. Without it the
 * sheet had no way back to the whole Quran for as long as the app stayed open.
 */
@OptIn(ExperimentalTestApi::class)
class DownloadSheetWholeQuranTest {

    private val reciter = Reciter(
        id = "ar.alafasy", nameEn = "Mishary Rashid Alafasy", nameAr = "مشاري راشد العفاسي", style = "murattal",
        kbps = 64, gapMs = 300, hue = "amber", release = "audio-ar.alafasy-v1", totalBytes = 1_000_000_000L,
    )

    @Test
    fun theDownloadButtonFaceOffersTheWholeQuranAgainAfterItWasRefused() = inLanguage("en") {
        runComposeUiTest {
            val asked = mutableListOf<Boolean>()
            setContent {
                TaqwaThemeBody(dark = false) {
                    DownloadSheet(
                        sheet = DownloadSheetState(105, reciter, 2_100_000L, SheetPhase.Ready(needsWifiNote = true)),
                        surahName = "Al-Fil",
                        wholeQuran = WholeQuran.Failed(DownloadFailure.NOT_ENOUGH_SPACE, bytes = 859_400_000L),
                        onConfirm = { _, _ -> }, onWholeQuran = { asked += it }, onCancel = {}, onRetry = {}, onChangeReciter = {},
                    )
                }
            }
            waitForIdle()
            val offer = onNode(hasText("Download the whole Quran", substring = true) and hasText("819.6", substring = true))
            offer.assertExists()
            offer.performClick()
            waitForIdle()
            assertEquals(listOf(false), asked)
        }
    }
}

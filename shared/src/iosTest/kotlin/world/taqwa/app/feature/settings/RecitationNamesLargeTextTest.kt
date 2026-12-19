package world.taqwa.app.feature.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import world.taqwa.app.design.TaqwaThemeBody
import world.taqwa.app.feature.prayer.inLanguage
import world.taqwa.app.feature.recitation.DownloadSheet
import world.taqwa.app.feature.recitation.DownloadSheetState
import world.taqwa.app.feature.recitation.SheetPhase
import world.taqwa.app.feature.recitation.WholeQuran
import world.taqwa.app.recitation.Reciter
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * At larger text the one-line limits on a reciter's name and its caption, on the whole Quran's
 * progress line and offer, and on the download sheet's title and reciter row cut the words
 * mid-letter with no ellipsis: "Mohamed Siddiq Al-Minshawi" showed "Mohamed". Those limits now lift
 * once the text is larger than the default, and every one of them stays exactly as it was at the
 * default size.
 */
@OptIn(ExperimentalTestApi::class)
class RecitationNamesLargeTextTest {

    private val reciter = Reciter(
        id = "ar.minshawi", nameEn = "Mohamed Siddiq Al-Minshawi", nameAr = "محمد صديق المنشاوي", style = "murattal",
        kbps = 64, gapMs = 300, hue = "amber", release = "audio-ar.minshawi-v1", totalBytes = 1_000_000_000L,
    )

    private fun ComposeUiTest.show(fontScale: Float, width: Int, height: Int = 900, content: @Composable () -> Unit) {
        setContent {
            val density = LocalDensity.current
            TaqwaThemeBody(dark = false) {
                CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                    Box(Modifier.width(width.dp).height(height.dp)) { content() }
                }
            }
        }
        waitForIdle()
    }

    private fun ComposeUiTest.layoutOf(text: String): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        onAllNodes(
            hasText(text, substring = true) and SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult),
            useUnmergedTree = true,
        ).fetchSemanticsNodes().forEach { it.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts) }
        return layouts.first()
    }

    /**
     * Words are left out of the drawing: the line limit stopped the text before its end. (Not
     * `hasVisualOverflow`, which is also true of a text that fits, by a pixel or two of rounding.)
     */
    private fun TextLayoutResult.isCut(): Boolean =
        didOverflowHeight || getLineEnd(lineCount - 1, visibleEnd = false) < layoutInput.text.length

    private fun storageRow(): @Composable () -> Unit = {
        // In the card the screen draws it in: its gutters take 48 dp from the row's room.
        SettingsCard { ReciterStorageRow(reciter, surahs = 12, bytes = 298_000_000L, onClick = {}) }
    }

    private fun running(): @Composable () -> Unit = { WholeQuranAction(WholeQuran.Running(12, 114), {}, {}) }

    private fun offer(): @Composable () -> Unit = { WholeQuranAction(WholeQuran.Offer(870_000_000L, 102), {}, {}) }

    private fun sheet(): @Composable () -> Unit = {
        DownloadSheet(
            sheet = DownloadSheetState(78, reciter, 55_800_000L, SheetPhase.Ready(needsWifiNote = false)),
            surahName = "Al-Mumtahanah",
            wholeQuran = null,
            onConfirm = { _, _ -> }, onWholeQuran = {}, onCancel = {}, onRetry = {}, onChangeReciter = {},
        )
    }

    /** Each scene with the words it draws that carry a line limit. */
    private val scenes: List<Triple<String, () -> (@Composable () -> Unit), List<String>>> = listOf(
        Triple("storage row", ::storageRow, listOf("Al-Minshawi", "surahs")),
        Triple("batch progress", ::running, listOf("Downloading")),
        Triple("whole Quran offer", ::offer, listOf("Download the whole Quran")),
        Triple("download sheet", ::sheet, listOf("Al-Mumtahanah", "Al-Minshawi", "kbps")),
    )

    @Test
    fun nothingIsCutAtTwiceTheTextSizeOnA360DpPhone() = inLanguage("en") {
        val cut = mutableListOf<String>()
        for ((scene, content, texts) in scenes) {
            runComposeUiTest {
                show(2f, 360, content = content())
                for (text in texts) {
                    val layout = layoutOf(text)
                    if (layout.isCut()) cut += "$scene / $text (${layout.lineCount} lines)"
                }
            }
        }
        assertEquals(emptyList(), cut)
    }

    @Test
    fun theDefaultSizeKeepsEveryLimitItHad() = inLanguage("en") {
        val seen = mutableListOf<String>()
        for ((scene, content, texts) in scenes) {
            runComposeUiTest {
                // Narrow enough that the names would wrap if they were let to.
                show(1f, 200, content = content())
                for (text in texts) {
                    val layout = layoutOf(text)
                    seen += "$scene / $text: lines=${layout.lineCount} height=${layout.size.height} cut=${layout.isCut()}"
                }
            }
        }
        assertEquals(PINS_AT_DEFAULT_SIZE, seen)
    }

    private companion object {
        /** Read before the change, at 200 dp and the default text size. */
        val PINS_AT_DEFAULT_SIZE = listOf(
            "storage row / Al-Minshawi: lines=1 height=23 cut=true",
            "storage row / surahs: lines=1 height=19 cut=true",
            "batch progress / Downloading: lines=1 height=23 cut=true",
            "whole Quran offer / Download the whole Quran: lines=2 height=46 cut=true",
            "download sheet / Al-Mumtahanah: lines=1 height=33 cut=true",
            "download sheet / Al-Minshawi: lines=1 height=23 cut=true",
            "download sheet / kbps: lines=1 height=19 cut=true",
        )
    }
}

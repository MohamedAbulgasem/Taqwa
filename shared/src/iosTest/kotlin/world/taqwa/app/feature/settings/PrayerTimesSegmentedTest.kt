package world.taqwa.app.feature.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import world.taqwa.app.design.TaqwaThemeBody
import world.taqwa.app.feature.prayer.inLanguage
import world.taqwa.app.i18n.schoolDisplayName
import world.taqwa.app.resources.Res
import world.taqwa.app.resources.asr_automatic
import world.taqwa.app.resources.hijri_day_after
import world.taqwa.app.resources.hijri_day_before
import world.taqwa.app.resources.hijri_tabular
import world.taqwa.app.resources.madhab_hanafi
import world.taqwa.app.resources.madhab_standard
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Settings › Prayer times' two switches, Asr (Automatic · Standard · Hanafi) and Hijri (A day
 * earlier · Tabular · A day later), as the screen draws them on a 360 dp phone, under the app's
 * theme. At twice the text size the Asr switch broke "Autom|atic" and "Standar|d" (1.7.0 drew
 * "Automa|tic"), as the Quran tab's switch broke "Bookm|arks" (TaqwaSegmentedTest).
 */
@OptIn(ExperimentalTestApi::class)
class PrayerTimesSegmentedTest {

    /** Each switch's selected option is [selected] of its three: the selected label is ExtraBold, the widest. */
    @Composable
    private fun Switches(fontScale: Float, selected: Int, width: Dp = 360.dp) {
        val density = LocalDensity.current
        TaqwaThemeBody(dark = false) {
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                Column(Modifier.width(width)) {
                    SegmentedControl(SCHOOLS.map { it to schoolDisplayName(it) }, SCHOOLS[selected], onSelect = {})
                    SegmentedControl(
                        listOf(
                            -1 to stringResource(Res.string.hijri_day_before),
                            0 to stringResource(Res.string.hijri_tabular),
                            1 to stringResource(Res.string.hijri_day_after),
                        ),
                        selected - 1,
                        onSelect = {},
                    )
                }
            }
        }
    }

    private suspend fun labels() = listOf(
        getString(Res.string.asr_automatic),
        getString(Res.string.madhab_standard),
        getString(Res.string.madhab_hanafi),
        getString(Res.string.hijri_day_before),
        getString(Res.string.hijri_tabular),
        getString(Res.string.hijri_day_after),
    )

    private fun ComposeUiTest.layoutOf(label: String): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        onNodeWithText(label, useUnmergedTree = true).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        return layouts.single()
    }

    /**
     * In English, French, Turkish, Indonesian and Malay, and in Persian and Hindi, which are new and have
     * no earlier look to keep (Hindi's selected «ऑटोमैटिक» broke inside the word at twice the size), a
     * line of a label ends only at a space or at the label's end, at 1x, 1.3x and 2x, selected or not; at
     * the default size the labels are the caption's 14 sp, as before, and at a larger one never smaller
     * than the default size draws them.
     */
    @Test
    fun noLabelBreaksInsideAWordInALatinScriptInterface() {
        val faults = mutableListOf<String>()
        for (tag in listOf("en", "fr", "tr", "id", "ms", "fa", "hi")) inLanguage(tag) {
            for (fontScale in listOf(1f, 1.3f, 2f)) for (selected in 0..2) {
                runComposeUiTest {
                    setContent { Switches(fontScale, selected) }
                    waitForIdle()
                    for (label in labels()) {
                        val layout = layoutOf(label)
                        val size = layout.layoutInput.style.fontSize
                        if (fontScale == 1f && size != 14.sp) faults += "$tag at 1x: \"$label\" is $size, not 14 sp"
                        if (size.value * fontScale < 14f - 0.01f) faults += "$tag at ${fontScale}x: \"$label\" is $size, under the default size on screen"
                        for (line in 0 until layout.lineCount) {
                            val end = layout.getLineEnd(line)
                            if (end < label.length && !label[end - 1].isWhitespace()) {
                                faults += "$tag at ${fontScale}x, option $selected selected: \"$label\" breaks after \"${label.substring(0, end)}\""
                            }
                        }
                    }
                }
            }
        }
        assertTrue(faults.isEmpty(), faults.joinToString("\n"))
    }

    /**
     * Arabic, Urdu and Bengali keep the labels at 14 sp at every text size, as 1.7.0 drew them (spec
     * rule 2: identical to the pixel), even on a switch narrow enough that the Latin sizing would
     * shrink them.
     */
    @Test
    fun anInterfaceOutsideTheLatinScriptKeepsTheLabelsAtFourteenSp() {
        val resized = mutableListOf<String>()
        for (tag in listOf("ar", "ur", "bn")) inLanguage(tag) {
            for (width in listOf(360.dp, 240.dp)) for (fontScale in listOf(1f, 1.3f, 2f)) {
                runComposeUiTest {
                    setContent { Switches(fontScale, selected = 0, width = width) }
                    waitForIdle()
                    for (label in labels()) {
                        val size = layoutOf(label).layoutInput.style.fontSize
                        if (size != 14.sp) resized += "$tag $width at ${fontScale}x: \"$label\" is $size"
                    }
                }
            }
        }
        assertTrue(resized.isEmpty(), resized.joinToString("\n"))
    }

    /** At the default text size nothing is measured: the label is the caption's own size. */
    @Test
    fun theDefaultSizeIsTheCaptionsOwn() = inLanguage("en") {
        runComposeUiTest {
            setContent { Switches(1f, selected = 0, width = 200.dp) }
            waitForIdle()
            assertEquals(14.sp, layoutOf(getString(Res.string.asr_automatic)).layoutInput.style.fontSize)
        }
    }
}

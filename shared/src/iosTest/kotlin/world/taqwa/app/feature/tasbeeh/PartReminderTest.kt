package world.taqwa.app.feature.tasbeeh

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import world.taqwa.app.design.TaqwaThemeBody
import world.taqwa.app.feature.prayer.assertWhole
import world.taqwa.app.feature.prayer.inLanguage
import world.taqwa.app.feature.prayer.layoutOf
import world.taqwa.app.i18n.uiLanguage
import world.taqwa.app.i18n.uppercaseIn
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The row under the Tasbeeh ring names the three parts of "After prayer", "SUBHANALLAH ·
 * ALHAMDULILLAH · ALLAHU AKBAR". At twice the text size it ran off the screen's edge in 1.7.0 and in
 * Manrope ("ALHAMDULIL", the third part not at all); now its words shrink together to the width
 * the screen has, never below the size the default text size draws them at, and at the default
 * size they are drawn at their own 10 sp. On a 360 dp phone, in every Latin-script interface.
 */
@OptIn(ExperimentalTestApi::class)
class PartReminderTest {

    @Test
    fun everyPartIsWholeAndOnTheScreen() {
        for (tag in listOf("en", "fr", "tr", "id", "ms")) inLanguage(tag) {
            for (fontScale in listOf(1f, 1.3f, 2f)) runComposeUiTest {
                val state = TasbeehUiState()
                lateinit var labels: List<String>
                setContent {
                    val density = LocalDensity.current
                    TaqwaThemeBody(dark = false) {
                        labels = state.preset.parts.map { it.dhikr.transliteration!!.uppercaseIn(uiLanguage()) }
                        CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                            Box(Modifier.width(360.dp), contentAlignment = Alignment.Center) { PartReminder(state) }
                        }
                    }
                }
                waitForIdle()
                for (label in labels) {
                    try {
                        assertWhole(label)
                    } catch (e: AssertionError) {
                        throw AssertionError("$tag at ${fontScale}x: ${e.message}", e)
                    }
                    val bounds = onNodeWithText(label, useUnmergedTree = true).getUnclippedBoundsInRoot()
                    assertTrue(bounds.left >= 0.dp && bounds.right <= 360.dp, "$tag at ${fontScale}x: \"$label\" is at $bounds, off the 360 dp screen")
                    if (fontScale == 1f) assertEquals(10.sp, layoutOf(label).layoutInput.style.fontSize, "$tag: the row's own size at 1x")
                }
            }
        }
    }
}

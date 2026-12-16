package world.taqwa.app.feature.onboarding

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jetbrains.compose.resources.getString
import world.taqwa.app.design.TaqwaThemeBody
import world.taqwa.app.feature.prayer.inLanguage
import world.taqwa.app.resources.Res
import world.taqwa.app.resources.onboarding_notifications_title
import world.taqwa.app.resources.onboarding_welcome_title
import world.taqwa.app.resources.onboarding_widget_title
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Onboarding's page titles at larger text sizes (check of build 7): at the iPhone's largest size
 * Malay's «Pemberitahuan solat» broke inside its first word, «Pemberitahu» over «an solat». In a
 * page as wide as a 402 pt iPhone's (the page keeps 32 dp each side), under a Latin-script
 * interface, Persian and Hindi, a title's lines end only between words; at the default size it is
 * the 30 sp it always was.
 */
@OptIn(ExperimentalTestApi::class)
class OnboardingHeadlineTest {

    private fun ComposeUiTest.layoutOf(text: String): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        onNodeWithText(text, useUnmergedTree = true).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        return layouts.single()
    }

    @Test
    fun aTitleNeverBreaksInsideAWord() {
        val faults = mutableListOf<String>()
        for (tag in listOf("en", "fr", "tr", "id", "ms", "fa", "hi")) inLanguage(tag) {
            for (fontScale in listOf(1f, 1.5f, 2f, 2.5f)) {
                runComposeUiTest {
                    val titles = listOf(
                        getString(Res.string.onboarding_welcome_title),
                        getString(Res.string.onboarding_notifications_title),
                        getString(Res.string.onboarding_widget_title),
                    )
                    setContent {
                        val density = LocalDensity.current
                        TaqwaThemeBody(dark = false) {
                            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                                Box(Modifier.width(402.dp).padding(horizontal = 32.dp)) {
                                    androidx.compose.foundation.layout.Column {
                                        titles.forEach { Headline(it) }
                                    }
                                }
                            }
                        }
                    }
                    waitForIdle()
                    for (title in titles) {
                        val layout = layoutOf(title)
                        val size = layout.layoutInput.style.fontSize
                        if (fontScale == 1f && size != 30.sp) faults += "$tag at 1x: \"$title\" is $size, not 30 sp"
                        for (line in 0 until layout.lineCount) {
                            val end = layout.getLineEnd(line)
                            if (end < title.length && !title[end - 1].isWhitespace() && title[end - 1] != '-') {
                                faults += "$tag at ${fontScale}x: \"$title\" breaks after \"${title.substring(0, end)}\""
                            }
                        }
                    }
                }
            }
        }
        assertTrue(faults.isEmpty(), faults.joinToString("\n"))
    }

    @Test
    fun malaysNotificationsTitleKeepsItsFirstWordWholeAtTheLargestSizes() = inLanguage("ms") {
        runComposeUiTest {
            val title = getString(Res.string.onboarding_notifications_title)
            assertEquals("Pemberitahuan solat", title)
            setContent {
                val density = LocalDensity.current
                TaqwaThemeBody(dark = false) {
                    CompositionLocalProvider(LocalDensity provides Density(density.density, 2.5f)) {
                        Box(Modifier.width(402.dp).padding(horizontal = 32.dp)) { Headline(title) }
                    }
                }
            }
            waitForIdle()
            val layout = layoutOf(title)
            assertEquals("Pemberitahuan ", title.substring(0, layout.getLineEnd(0)), "the first line")
            assertEquals(2, layout.lineCount, "the title's lines")
        }
    }
}

package world.taqwa.app.design

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontFamily
import world.taqwa.app.feature.prayer.inLanguage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * The face rule as the interface's language reaches it: a `Text` given a `TaqwaText` style as its
 * `style =` replaces `LocalTextStyle`, so it has to carry the family itself, and it has to follow
 * the language the resources are in (spec rules 1 and 2). The language is swapped with
 * [inLanguage]; the family is read from the text's own layout, which is what is drawn.
 */
@OptIn(ExperimentalTestApi::class)
class TypeFaceTest {

    private fun ComposeUiTest.familyOf(text: String): FontFamily? {
        val layouts = mutableListOf<TextLayoutResult>()
        onNodeWithText(text, useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        return layouts.single().layoutInput.style.fontFamily
    }

    @Composable
    private fun Row() = Text("Fajr", style = TaqwaText.rowLabel)

    private fun familyUnderTheme(tag: String): FontFamily? {
        var family: FontFamily? = null
        inLanguage(tag) {
            runComposeUiTest {
                // Not TaqwaTheme itself: its system-bar effect crashes the simulator test process.
                setContent { TaqwaThemeBody(dark = false) { Row() } }
                waitForIdle()
                family = familyOf("Fajr")
            }
        }
        return family
    }

    @Test
    fun anEnglishRowLabelIsDrawnInManrope() {
        assertNotNull(familyUnderTheme("en"))
    }

    @Test
    fun everyLatinInterfaceDrawsManrope() {
        listOf("fr", "tr", "id", "ms").forEach { assertNotNull(familyUnderTheme(it), it) }
    }

    @Test
    fun anArabicScriptBengaliOrHindiRowLabelKeepsTheSystemFace() {
        listOf("ar", "ur", "fa", "bn", "hi").forEach { assertNull(familyUnderTheme(it), it) }
    }

    /** The face follows the language of the moment: nothing built under English survives into Arabic. */
    @Test
    fun theFaceFollowsTheLanguageOfTheMoment() {
        val english = familyUnderTheme("en")
        val arabic = familyUnderTheme("ar")
        val englishAgain = familyUnderTheme("en")
        assertNotNull(english)
        assertNull(arabic)
        assertEquals(english, englishAgain)
    }

    /** A preview or a test with no theme above still draws Manrope in English. */
    @Test
    fun withNoThemeAboveEnglishIsStillManrope() = inLanguage("en") {
        runComposeUiTest {
            setContent { Row() }
            waitForIdle()
            assertNotNull(familyOf("Fajr"))
        }
    }

    @Test
    fun withNoThemeAboveArabicIsStillTheSystemFace() = inLanguage("ar") {
        runComposeUiTest {
            setContent { Row() }
            waitForIdle()
            assertNull(familyOf("Fajr"))
        }
    }
}

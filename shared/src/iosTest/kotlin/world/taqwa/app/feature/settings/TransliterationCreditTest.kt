package world.taqwa.app.feature.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import org.jetbrains.compose.resources.getString
import world.taqwa.app.design.LightColors
import world.taqwa.app.design.LocalTaqwaColors
import world.taqwa.app.quran.TextKind
import world.taqwa.app.quran.TranslationInfo
import world.taqwa.app.resources.Res
import world.taqwa.app.resources.quran_sheet_transliteration
import kotlin.test.Test

/**
 * Settings › About Taqwa › Attribution & licences under the Malaysia rule
 * ([world.taqwa.app.quran.QuranTransliteration]): where the reader offers the transliteration its
 * credit row is there, and where it does not the row is not drawn while the translations' rows stay.
 * The words are the resources', in whatever language the simulator runs.
 */
@OptIn(ExperimentalTestApi::class)
class TransliterationCreditTest {

    private val texts = listOf(
        TranslationInfo("en.sahih", "en", "Saheeh International", "Umm Muhammad and others", "licence", "url", TextKind.TRANSLATION),
        TranslationInfo("en.transliteration", "en", "Transliteration", "Tanzil Project", "licence", "url", TextKind.TRANSLITERATION),
    )

    /** Not TaqwaTheme: its system-bar and keep-screen-on effects crash the simulator test process. */
    @Composable
    private fun Credits(offered: Boolean) {
        CompositionLocalProvider(LocalTaqwaColors provides LightColors) {
            AttributionScreen(translations = texts, reciters = emptyList(), transliterationOffered = offered, onBack = {})
        }
    }

    @Test
    fun whereTheTransliterationIsOfferedItIsCredited() = runComposeUiTest {
        setContent { Credits(offered = true) }
        onNodeWithText(getString(Res.string.quran_sheet_transliteration)).performScrollTo().assertIsDisplayed()
        onNodeWithText("Tanzil Project").performScrollTo().assertIsDisplayed()
        onNodeWithText("Saheeh International").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun whereItIsNotOfferedItsCreditRowIsNotDrawn() = runComposeUiTest {
        setContent { Credits(offered = false) }
        onAllNodesWithText(getString(Res.string.quran_sheet_transliteration)).assertCountEquals(0)
        onAllNodesWithText("Tanzil Project").assertCountEquals(0)
        onNodeWithText("Saheeh International").performScrollTo().assertIsDisplayed()
        onNodeWithText("Umm Muhammad and others").performScrollTo().assertIsDisplayed()
    }
}

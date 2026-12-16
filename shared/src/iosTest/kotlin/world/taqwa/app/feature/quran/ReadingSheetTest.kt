package world.taqwa.app.feature.quran

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.v2.runComposeUiTest
import org.jetbrains.compose.resources.getString
import world.taqwa.app.design.LightColors
import world.taqwa.app.design.LocalTaqwaColors
import world.taqwa.app.i18n.EnglishPlatformFormat
import world.taqwa.app.i18n.LocalPlatformFormat
import world.taqwa.app.quran.ReadingMode
import world.taqwa.app.quran.ReadingSettings
import world.taqwa.app.resources.Res
import world.taqwa.app.resources.quran_sheet_transliteration
import world.taqwa.app.resources.quran_size_mushaf_note
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The reader's sheet around its size slider, which the adhkar's sheet shares
 * ([ReadingSizeSlider]): a commit writes the size and keeps every other setting, under the Mushaf
 * the slider is still and the note says why, and the Arabic preview is drawn but never spoken.
 * And the transliteration's row, there only where the Malaysia rule offers the line
 * ([world.taqwa.app.quran.QuranTransliteration]). Words come from the resources; digits from the
 * English format the scene is given.
 */
@OptIn(ExperimentalTestApi::class)
class ReadingSheetTest {

    private val settings = ReadingSettings(
        mode = ReadingMode.TRANSLATION,
        arabicSizeSp = 28,
        transliteration = true,
        translationId = "fr.hamidullah",
    )

    private val slider = SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress)

    /** Not TaqwaTheme: its system-bar and keep-screen-on effects crash the simulator test process. */
    @Composable
    private fun Sheet(mushafMode: Boolean, changes: MutableList<ReadingSettings>, transliterationOffered: Boolean = true) {
        CompositionLocalProvider(
            LocalTaqwaColors provides LightColors,
            LocalPlatformFormat provides EnglishPlatformFormat,
        ) {
            ReadingSheet(
                settings = settings,
                translations = emptyList(),
                previewAyah = "بِسْمِ ٱللَّهِ",
                previewFollowedBy = null,
                mushafMode = mushafMode,
                transliterationOffered = transliterationOffered,
                onChange = { changes += it },
                onDismiss = {},
            )
        }
    }

    @Test
    fun theSizeCommitsOnceWithEveryOtherSettingKept() = runComposeUiTest {
        val changes = mutableListOf<ReadingSettings>()
        setContent { Sheet(mushafMode = false, changes = changes) }
        onNode(slider).assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "28"))
        onNode(slider).assertIsEnabled().performSemanticsAction(SemanticsActions.SetProgress) { it(32f) }
        assertEquals(listOf(settings.copy(arabicSizeSp = 32)), changes)
        // The size the slider says follows the slider before the store does, as the row's number does.
        onNode(slider).assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "32"))
    }

    /** The size preview is Quran text, and the Quran is for the reciters alone (design §5). */
    @Test
    fun thePreviewAyahIsNotGivenToAScreenReader() = runComposeUiTest {
        setContent { Sheet(mushafMode = false, changes = mutableListOf()) }
        onAllNodesWithText("ٱللَّهِ", substring = true).assertCountEquals(0)
    }

    @Test
    fun underTheMushafTheSliderIsStillAndSaysWhy() = runComposeUiTest {
        setContent { Sheet(mushafMode = true, changes = mutableListOf()) }
        onNode(slider).assertIsNotEnabled()
        onNodeWithText(getString(Res.string.quran_size_mushaf_note)).assertIsDisplayed()
    }

    /** Where the line is offered, its row is the reader's own switch, and writes the rest as it was. */
    @Test
    fun theOfferedRowSwitchesTheReadersOwnSetting() = runComposeUiTest {
        val changes = mutableListOf<ReadingSettings>()
        setContent { Sheet(mushafMode = false, changes = changes) }
        // Activated as a screen reader's double-tap does: only the drawn switch at its end takes a touch.
        onNode(isToggleable() and hasText(getString(Res.string.quran_sheet_transliteration)))
            .assertIsOn()
            .performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(listOf(settings.copy(transliteration = false)), changes)
    }

    /** Under the Malay interface or at a place in Malaysia the sheet has no switch for the line. */
    @Test
    fun withoutTheOfferTheSheetHasNoTransliterationRow() = runComposeUiTest {
        setContent { Sheet(mushafMode = false, changes = mutableListOf(), transliterationOffered = false) }
        onAllNodesWithText(getString(Res.string.quran_sheet_transliteration)).assertCountEquals(0)
        // The rest of the sheet is as it always is.
        onNode(slider).assertIsEnabled()
    }

    /** The Mushaf hosts the same sheet, and the same rule holds there. */
    @Test
    fun underTheMushafWithoutTheOfferTheSheetHasNoTransliterationRow() = runComposeUiTest {
        setContent { Sheet(mushafMode = true, changes = mutableListOf(), transliterationOffered = false) }
        onAllNodesWithText(getString(Res.string.quran_sheet_transliteration)).assertCountEquals(0)
        onNodeWithText(getString(Res.string.quran_size_mushaf_note)).assertIsDisplayed()
    }
}

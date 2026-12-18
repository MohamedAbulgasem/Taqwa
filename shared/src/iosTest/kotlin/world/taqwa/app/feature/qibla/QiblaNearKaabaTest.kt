package world.taqwa.app.feature.qibla

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import world.taqwa.app.design.TaqwaThemeBody
import world.taqwa.app.feature.prayer.assertWhole
import world.taqwa.app.feature.prayer.inLanguage
import world.taqwa.app.i18n.LocalPlatformFormat
import world.taqwa.app.i18n.createPlatformFormat
import world.taqwa.app.resources.Res
import world.taqwa.app.resources.qibla_near_kaaba
import world.taqwa.app.resources.qibla_title
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Near the Kaaba (H3-1) the Qibla screen points nowhere: no dial, no needle, no bearing or
 * distance, never "Facing qibla", and no turn to say. One line, the owner's, says to face the Kaaba
 * itself, and it is a polite live region, so a screen reader is told it when it comes.
 *
 * Sizes are what the screen is given, inside the test window (1024 × 768 at density 1).
 */
@OptIn(ExperimentalTestApi::class)
class QiblaNearKaabaTest {

    private val format = createPlatformFormat()

    private fun ComposeUiTest.scene(width: Float = 400f, height: Float = 768f, fontScale: Float = 1f) {
        setContent {
            val window = LocalDensity.current
            // Not TaqwaTheme: its system bars' effect does not survive the simulator's test process.
            TaqwaThemeBody(dark = false) {
                CompositionLocalProvider(
                    LocalPlatformFormat provides format,
                    LocalDensity provides Density(window.density, fontScale),
                ) {
                    Box(Modifier.size(width.dp, height.dp)) { QiblaScreen(QiblaUiState.NearKaaba, onBack = {}) }
                }
            }
        }
        waitForIdle()
    }

    private fun words(resource: StringResource) = runBlocking { getString(resource) }

    private val live = SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite)

    /** The line as it is drawn: the node with its words and a text layout. */
    private fun line() = hasText(words(Res.string.qibla_near_kaaba)) and SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult)

    /** Every text on the screen, as its nodes hold it, in the tree's order. */
    private fun ComposeUiTest.texts(): List<String> =
        onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true)
            .fetchSemanticsNodes().flatMap { node -> node.config[SemanticsProperties.Text].map { it.text } }

    @Test
    fun nearTheKaabaTheScreenSaysToFaceItAndShowsNothingThatPoints() = runComposeUiTest {
        scene()
        onNode(line(), useUnmergedTree = true).assertIsDisplayed()
        // The title and the line, and nothing else: no subtitle, no bearing, no distance, so never
        // "Facing qibla" either.
        assertEquals(listOf(words(Res.string.qibla_title), words(Res.string.qibla_near_kaaba)), texts())
        // No dial: the live node with no text of its own, which every pointing state draws.
        val dials = onAllNodes(
            SemanticsMatcher("the dial") {
                it.config.getOrNull(SemanticsProperties.LiveRegion) != null &&
                    it.config.getOrNull(SemanticsProperties.Text) == null
            },
            useUnmergedTree = true,
        ).fetchSemanticsNodes()
        assertEquals(0, dials.size, "a dial is drawn")
    }

    /** The line is the one live region, and nothing on the screen says a turn. */
    @Test
    fun theLineIsTheOnePoliteLiveRegionAndNothingSaysATurn() = runComposeUiTest {
        scene()
        val liveNodes = onAllNodes(live, useUnmergedTree = true).fetchSemanticsNodes()
        assertEquals(listOf(onNode(line(), useUnmergedTree = true).fetchSemanticsNode().id), liveNodes.map { it.id })
        val said = onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ContentDescription), useUnmergedTree = true)
            .fetchSemanticsNodes().flatMap { it.config[SemanticsProperties.ContentDescription] }
        // Only the back chevron's own word.
        assertEquals(1, said.size, "said: $said")
    }

    /**
     * On a 360 × 640 phone, 360 × 568 once Android's bars are taken, the line is whole and on the
     * screen at the default text size and at 1.3, in every language. Whole as [assertWhole] judges
     * it: not drawn exactly as tall as it was allowed (the layout a plain text's semantics answer
     * with is laid out again, and reads a cut in Arabic-script lines where there is none).
     */
    @Test
    fun onAShortPhoneTheLineIsWholeAtTheDefaultSizeAndAtOnePointThree() {
        val failures = mutableListOf<String>()
        for (tag in listOf("en", "ar", "fr", "tr", "id", "ur", "bn", "fa", "ms", "hi")) for (scale in listOf(1f, 1.3f)) inLanguage(tag) {
            runComposeUiTest {
                scene(width = 360f, height = 568f, fontScale = scale)
                val what = "$tag at ${scale}x"
                val box = onNode(line(), useUnmergedTree = true).getUnclippedBoundsInRoot()
                try {
                    assertWhole(words(Res.string.qibla_near_kaaba))
                } catch (e: AssertionError) {
                    failures += "$what: ${e.message}"
                }
                if (box.top.value < 0f || box.bottom.value > 568.5f) failures += "$what: the line is at ${box.top}..${box.bottom}"
            }
        }
        assertTrue(failures.isEmpty(), failures.joinToString("\n"))
    }
}

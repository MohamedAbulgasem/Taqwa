package world.taqwa.app.feature.quran

import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * On Android the Bengali interface's Latin titles take OB1's step-down: its line breaker ends no line
 * after a hyphen, so a long name has no whole-word layout on two lines (ReaderTitleBreaksTest). The
 * host model there takes the step-down as given; this holds that Android gives it.
 */
class ReaderTitlePlatformTest {

    @Test
    fun androidTitlesStepDownOnOneLine() {
        assertTrue(titlesStepDownOnOneLine)
    }
}

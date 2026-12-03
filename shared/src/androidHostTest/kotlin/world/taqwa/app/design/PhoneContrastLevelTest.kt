package world.taqwa.app.design

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Which of Android's contrast levels choose the high-contrast palette (spec §4, the owner's answer
 * 2 of 26 November): High only, not Medium. `UiModeManager.getContrast` reports a float in -1..1,
 * and Settings offers three levels, Standard 0, Medium 0.5 and High 1; the system reads a value as
 * the nearest of them (`UiModeManager.ContrastUtils.toContrastLevel`, a tie going to the lower).
 */
class PhoneContrastLevelTest {

    @Test
    fun standardAndMediumKeepTheThemesOwnPalette() {
        assertFalse(isHighContrastLevel(0f))
        assertFalse(isHighContrastLevel(0.5f))
    }

    @Test
    fun highChoosesTheHighContrastPalette() {
        assertTrue(isHighContrastLevel(1f))
    }

    @Test
    fun aValueBetweenTheLevelsIsReadAsTheNearestAsTheSystemReadsIt() {
        assertFalse(isHighContrastLevel(0.75f))
        assertTrue(isHighContrastLevel(0.76f))
    }

    @Test
    fun aContrastBelowStandardIsNotHigh() {
        assertFalse(isHighContrastLevel(-1f))
    }
}

package world.taqwa.app.design

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class TypeTest {
    @Test
    fun countdownUsesLightWeightForTheBigNumeral() {
        assertEquals(FontWeight.Light, TaqwaText.Latin.countdown.fontWeight)
    }

    @Test
    fun rowLabelAndRowTimeShareASize() {
        assertEquals(TaqwaText.Latin.rowLabel.fontSize, TaqwaText.Latin.rowTime.fontSize)
    }

    /**
     * Not a style preference. Android does not support letter spacing for complex scripts, and
     * leaving the spec's Latin tracking on an Arabic run makes Compose measure it several times
     * too wide — which wrapped "تقوى" in the middle of the word until this rule existed.
     */
    @Test
    fun arabicDropsTheLatinTracking() {
        listOf(TaqwaText.Latin.countdown, TaqwaText.Latin.screenTitle, TaqwaText.Latin.sectionLabel)
            .forEach { tracked ->
                assertNotEquals(TextUnit.Unspecified, tracked.letterSpacing)
                assertEquals(
                    TextUnit.Unspecified,
                    TaqwaText.forScript(tracked, arabic = true).letterSpacing,
                )
            }
    }

    @Test
    fun latinKeepsEveryOtherPropertyExactlyAsTheSpecSetsIt() {
        val title = TaqwaText.Latin.screenTitle
        assertEquals(title, TaqwaText.forScript(title, arabic = false))
        assertEquals(title.fontSize, TaqwaText.forScript(title, arabic = true).fontSize)
        assertEquals(title.fontWeight, TaqwaText.forScript(title, arabic = true).fontWeight)
    }

    // Two distinct families stand in for Manrope (F) and for a style's own choice (G): the rule
    // is pure and never loads a font file.
    private val f = FontFamily.Serif
    private val g = FontFamily.Monospace

    private val latinStyles = with(TaqwaText.Latin) {
        listOf(countdown, screenTitle, rowLabel, rowTime, sectionLabel, caption)
    }

    private fun slots(t: Typography) = mapOf(
        "displayLarge" to t.displayLarge, "displayMedium" to t.displayMedium, "displaySmall" to t.displaySmall,
        "headlineLarge" to t.headlineLarge, "headlineMedium" to t.headlineMedium, "headlineSmall" to t.headlineSmall,
        "titleLarge" to t.titleLarge, "titleMedium" to t.titleMedium, "titleSmall" to t.titleSmall,
        "bodyLarge" to t.bodyLarge, "bodyMedium" to t.bodyMedium, "bodySmall" to t.bodySmall,
        "labelLarge" to t.labelLarge, "labelMedium" to t.labelMedium, "labelSmall" to t.labelSmall,
    )

    @Test
    fun manropeShipsFiveWeights() {
        assertEquals(
            listOf(FontWeight.Light, FontWeight.Normal, FontWeight.SemiBold, FontWeight.Bold, FontWeight.ExtraBold),
            ManropeWeights.map { it.second },
        )
    }

    @Test
    fun latinStylesTakeTheLatinFamily() {
        latinStyles.forEach {
            assertEquals(f, TaqwaText.inScript(it, latin = true, latinFamily = f).fontFamily)
            assertEquals(it, TaqwaText.inScript(it, true, f).copy(fontFamily = null))
        }
    }

    @Test
    fun anExplicitFamilyWins() {
        assertEquals(g, TaqwaText.inScript(TextStyle(fontFamily = g), true, f).fontFamily)
    }

    @Test
    fun otherScriptsKeepTheSystemFaceAndNoTracking() {
        val arabic = TaqwaText.inScript(TaqwaText.Latin.screenTitle, false, f)
        assertEquals(null, arabic.fontFamily)
        assertEquals(TextUnit.Unspecified, arabic.letterSpacing)
    }

    @Test
    fun everyMaterialSlotTakesTheFace() {
        val latin = slots(taqwaTypography(Typography(), latin = true, latinFamily = f))
        assertEquals(15, latin.size)
        latin.forEach { (name, style) -> assertEquals(f, style.fontFamily, name) }
        slots(taqwaTypography(Typography(), latin = false, latinFamily = f))
            .forEach { (name, style) -> assertNotEquals(f, style.fontFamily, name) }
    }

    @Test
    fun mediumBecomesSemiBoldUnderManrope() {
        val base = slots(Typography())
        val latin = slots(taqwaTypography(Typography(), latin = true, latinFamily = f))
        val other = slots(taqwaTypography(Typography(), latin = false, latinFamily = f))
        val mediums = listOf("labelLarge", "labelMedium", "labelSmall", "titleMedium", "titleSmall")
        mediums.forEach { name ->
            assertEquals(FontWeight.Medium, base.getValue(name).fontWeight, "$name is Medium in Material")
            assertEquals(FontWeight.SemiBold, latin.getValue(name).fontWeight, name)
            assertEquals(FontWeight.Medium, other.getValue(name).fontWeight, name)
        }
        // Only Medium moves: every other slot keeps the weight Material gives it.
        (base.keys - mediums.toSet()).forEach { name ->
            assertEquals(base.getValue(name).fontWeight, latin.getValue(name).fontWeight, name)
        }
        assertTrue(latin.values.none { it.fontWeight == FontWeight.Medium })
    }
}

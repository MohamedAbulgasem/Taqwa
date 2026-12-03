package world.taqwa.app.widget

import world.taqwa.app.domain.WidgetBackground
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class WidgetPaletteTest {

    @Test
    fun followThemeTracksTheSystemSetting() {
        val light = WidgetPalette.colorsFor(WidgetBackground.FOLLOW_THEME, systemIsDark = false)
        val dark = WidgetPalette.colorsFor(WidgetBackground.FOLLOW_THEME, systemIsDark = true)
        assertNotEquals(light.backgroundArgb, dark.backgroundArgb)
    }

    @Test
    fun lightIsAlwaysLightRegardlessOfSystemSetting() {
        val a = WidgetPalette.colorsFor(WidgetBackground.LIGHT, systemIsDark = false)
        val b = WidgetPalette.colorsFor(WidgetBackground.LIGHT, systemIsDark = true)
        assertEquals(a.backgroundArgb, b.backgroundArgb)
    }

    @Test
    fun darkIsAlwaysDarkRegardlessOfSystemSetting() {
        val a = WidgetPalette.colorsFor(WidgetBackground.DARK, systemIsDark = false)
        val b = WidgetPalette.colorsFor(WidgetBackground.DARK, systemIsDark = true)
        assertEquals(a.backgroundArgb, b.backgroundArgb)
    }

    @Test
    fun onlyTranslucentOrFrostedHasReducedAlpha() {
        assertEquals(1.0f, WidgetPalette.colorsFor(WidgetBackground.LIGHT, false).backgroundAlpha)
        assertEquals(1.0f, WidgetPalette.colorsFor(WidgetBackground.DARK, false).backgroundAlpha)
        val translucent = WidgetPalette.colorsFor(WidgetBackground.TRANSLUCENT_OR_FROSTED, false).backgroundAlpha
        kotlin.test.assertTrue(translucent < 1.0f)
    }

    /**
     * Today's palettes, byte for byte (accessibility round 2, spec §6): every background in either
     * system theme, so a high-contrast variant can only ever be chosen by the phone's setting.
     */
    @Test
    fun todaysPalettesAreKeptByteForByte() {
        val light = listOf(0xFFFBFAF7L, 0xFF16160FL, 0xFFB5820BL)
        val dark = listOf(0xFF131614L, 0xFFF1F3F1L, 0xFFF0B429L)
        fun check(background: WidgetBackground, systemIsDark: Boolean, argb: List<Long>, alpha: Float) {
            val colors = WidgetPalette.colorsFor(background, systemIsDark)
            assertEquals(argb, listOf(colors.backgroundArgb, colors.textArgb, colors.accentArgb), "$background, dark $systemIsDark")
            assertEquals(alpha, colors.backgroundAlpha, "$background, dark $systemIsDark")
        }
        check(WidgetBackground.FOLLOW_THEME, false, light, 1.0f)
        check(WidgetBackground.FOLLOW_THEME, true, dark, 1.0f)
        check(WidgetBackground.LIGHT, false, light, 1.0f)
        check(WidgetBackground.LIGHT, true, light, 1.0f)
        check(WidgetBackground.DARK, false, dark, 1.0f)
        check(WidgetBackground.DARK, true, dark, 1.0f)
        check(WidgetBackground.TRANSLUCENT_OR_FROSTED, false, light, 0.55f)
        check(WidgetBackground.TRANSLUCENT_OR_FROSTED, true, dark, 0.55f)
    }

    @Test
    fun withTheSettingOffThePaletteIsTodaysAndSecondaryTextKeepsEachPlatformsAlpha() {
        for (background in WidgetBackground.entries) for (systemIsDark in listOf(false, true)) {
            val today = WidgetPalette.colorsFor(background, systemIsDark)
            assertEquals(today, WidgetPalette.colorsFor(background, systemIsDark, highContrast = false))
            assertEquals(0f, today.secondaryAlphaFloor)
            // Android's (and the in-app preview's) 0.62 and the iPhone's 0.7, each as it is.
            assertEquals(0.62f, today.secondaryAlpha(0.62f))
            assertEquals(0.7f, today.secondaryAlpha(0.7f))
        }
    }

    @Test
    fun highContrastChangesOnlyTheLightAccentTheTranslucentAlphaAndTheSecondaryText() {
        for (background in WidgetBackground.entries) for (systemIsDark in listOf(false, true)) {
            val today = WidgetPalette.colorsFor(background, systemIsDark)
            val high = WidgetPalette.colorsFor(background, systemIsDark, highContrast = true)
            val where = "$background, dark $systemIsDark"
            assertEquals(today.backgroundArgb, high.backgroundArgb, where)
            assertEquals(today.textArgb, high.textArgb, where)
            val lightCard = today.backgroundArgb == 0xFFFBFAF7L
            assertEquals(if (lightCard) 0xFF8A6100L else 0xFFF0B429L, high.accentArgb, where)
            val translucent = background == WidgetBackground.TRANSLUCENT_OR_FROSTED
            assertEquals(if (translucent) 0.95f else 1.0f, high.backgroundAlpha, where)
            assertEquals(0.75f, high.secondaryAlpha(0.62f), where)
            assertEquals(0.75f, high.secondaryAlpha(0.7f), where)
        }
    }

    /**
     * Spec §6: 4.5 : 1 for text against each widget background. Each text the cards draw (the
     * primary, the accent, the secondary at each platform's alpha) against the opaque card, and the
     * translucent card over the wallpaper worst for it: black under the light card, white under the
     * dark one. The widgets draw no edge (no border, no track), so there is no 3 : 1 edge to hold.
     */
    @Test
    fun underHighContrastEveryTextReadsAtFourAndAHalfToOneOnEveryBackground() {
        for (background in WidgetBackground.entries) for (systemIsDark in listOf(false, true)) {
            val colors = WidgetPalette.colorsFor(background, systemIsDark, highContrast = true)
            val lightCard = colors.backgroundArgb == 0xFFFBFAF7L
            val wallpaper = if (lightCard) Rgb(0.0, 0.0, 0.0) else Rgb(255.0, 255.0, 255.0)
            val card = Rgb.of(colors.backgroundArgb).over(wallpaper, colors.backgroundAlpha.toDouble())
            val text = Rgb.of(colors.textArgb)
            val where = "$background, dark $systemIsDark"
            assertAtLeast(4.5, contrast(text, card), "$where: text")
            assertAtLeast(4.5, contrast(Rgb.of(colors.accentArgb), card), "$where: accent")
            for (platform in listOf(0.62f, 0.7f)) {
                val secondary = text.over(card, colors.secondaryAlpha(platform).toDouble())
                assertAtLeast(4.5, contrast(secondary, card), "$where: secondary at $platform")
            }
        }
    }

    @Test
    fun theDefaultLightAccentIsTheOneThatFailsWhichIsWhyItChanges() {
        val light = WidgetPalette.colorsFor(WidgetBackground.LIGHT, systemIsDark = false)
        val card = Rgb.of(light.backgroundArgb)
        assertNear(3.26, contrast(Rgb.of(light.accentArgb), card))
        assertNear(5.31, contrast(Rgb.of(0xFF8A6100L), card))
        // The audit's starting floor for the translucent card, 0.85, is not enough over black.
        assertNear(3.76, contrast(Rgb.of(0xFF8A6100L), card.over(Rgb(0.0, 0.0, 0.0), 0.85)))
    }

    private data class Rgb(val r: Double, val g: Double, val b: Double) {
        fun over(below: Rgb, alpha: Double) =
            Rgb(alpha * r + (1 - alpha) * below.r, alpha * g + (1 - alpha) * below.g, alpha * b + (1 - alpha) * below.b)

        fun luminance(): Double {
            fun channel(c: Double): Double {
                val s = c / 255.0
                return if (s <= 0.04045) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)
            }
            return 0.2126 * channel(r) + 0.7152 * channel(g) + 0.0722 * channel(b)
        }

        companion object {
            fun of(argb: Long) = Rgb(
                ((argb shr 16) and 0xFFL).toDouble(),
                ((argb shr 8) and 0xFFL).toDouble(),
                (argb and 0xFFL).toDouble(),
            )
        }
    }

    /** WCAG 2's contrast ratio. */
    private fun contrast(a: Rgb, b: Rgb): Double {
        val (lighter, darker) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (lighter + 0.05) / (darker + 0.05)
    }

    private fun assertAtLeast(least: Double, actual: Double, message: String) =
        assertTrue(actual >= least, "$message: ${(actual * 100).roundToInt() / 100.0} : 1, under $least")

    private fun assertNear(expected: Double, actual: Double) =
        assertTrue(abs(expected - actual) < 0.01, "expected $expected, was $actual")
}

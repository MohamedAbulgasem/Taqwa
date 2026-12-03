package world.taqwa.app.design

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * The palettes (accessibility round 2, spec §4). The two the app has always drawn are pinned colour
 * by colour, because "nothing changes at default settings" is a claim about these values; the
 * two high-contrast ones, shown only under the phone's own setting, are held to WCAG 2: 4.5 : 1
 * for text, 3 : 1 for edges and rings, on the page and on a card.
 */
class PaletteContrastTest {

    private fun ratio(a: Color, b: Color): Double {
        val (hi, lo) = listOf(a.luminance().toDouble(), b.luminance().toDouble()).sortedDescending()
        return (hi + 0.05) / (lo + 0.05)
    }

    private fun argb(c: TaqwaColors) = listOf(
        c.background, c.surface, c.hairline, c.textPrimary, c.textSecondary, c.textTertiary, c.accent, c.accentText, c.ring,
        c.track,
    ).map { it.toArgb().toUInt().toString(16) }

    @Test
    fun theTwoPalettesTheAppHasAlwaysDrawnAreUnchanged() {
        // The last value is the track, which is the hairline itself in both: the track reads that
        // moved from hairline to track draw the same colour at default settings.
        assertEquals(
            listOf("fffbfaf7", "ffffffff", "ffe7e5dd", "ff16160f", "ff6f6e62", "ffa5a498", "ffb5820b", "ff946a0a", "ffe3a21c", "ffe7e5dd"),
            argb(LightColors),
        )
        assertEquals(
            listOf("ff0b0d0c", "ff131614", "ff232825", "fff1f3f1", "ff8c948f", "ff5a625d", "fff0b429", "fff0b429", "fff0b429", "ff232825"),
            argb(DarkColors),
        )
        assertEquals(0.44f, LightColors.passedAlpha)
        assertEquals(0.44f, DarkColors.passedAlpha)
    }

    @Test
    fun theHighContrastPalettesChangeOnlyTheTokensThatFail() {
        assertEquals(
            listOf("fffbfaf7", "ffffffff", "ff8e8d82", "ff16160f", "ff5c5b50", "ff6f6e62", "ff936909", "ff946a0a", "ffa87808", "ffe7e5dd"),
            argb(HighContrastLightColors),
        )
        assertEquals(
            listOf("ff0b0d0c", "ff131614", "ff6b746e", "fff1f3f1", "ffa9b0ab", "ff8c948f", "fff0b429", "fff0b429", "fff0b429", "ff232825"),
            argb(HighContrastDarkColors),
        )
        assertEquals(0.85f, HighContrastLightColors.passedAlpha)
        assertEquals(0.85f, HighContrastDarkColors.passedAlpha)
    }

    @Test
    fun underHighContrastAProgressFillStillReadsAgainstItsTrack() {
        // The ring's arc and the bars' and slider's accent fill against the track they run over
        // (spec §4): a darker hairline as the track would have taken the light ring from 1.76 to
        // 1.17, which is why the track keeps today's hairline in the high-contrast palettes.
        for (p in listOf(HighContrastLightColors, HighContrastDarkColors)) {
            assertTrue(ratio(p.ring, p.track) >= 3.0, "ring on track ${ratio(p.ring, p.track)}")
            assertTrue(ratio(p.accent, p.track) >= 3.0, "accent on track ${ratio(p.accent, p.track)}")
        }
        assertEquals(LightColors.hairline, HighContrastLightColors.track)
        assertEquals(DarkColors.hairline, HighContrastDarkColors.track)
    }

    @Test
    fun withThePhonesContrastOffThePaletteIsTheThemesOwn() {
        assertSame(LightColors, taqwaColors(dark = false, highContrast = false))
        assertSame(DarkColors, taqwaColors(dark = true, highContrast = false))
    }

    @Test
    fun withItOnThePaletteIsTheHighContrastOne() {
        assertSame(HighContrastLightColors, taqwaColors(dark = false, highContrast = true))
        assertSame(HighContrastDarkColors, taqwaColors(dark = true, highContrast = true))
    }

    @Test
    fun everyHighContrastTextTokenReadsAtFourAndAHalfToOne() {
        for (p in listOf(HighContrastLightColors, HighContrastDarkColors)) {
            for (ground in listOf(p.background, p.surface)) {
                for (text in listOf(p.textPrimary, p.textSecondary, p.textTertiary, p.accent, p.accentText)) {
                    assertTrue(ratio(text, ground) >= 4.5, "$text on $ground is ${ratio(text, ground)}")
                }
            }
            // A selected chip's or segment's label is the page colour on the accent.
            assertTrue(ratio(p.background, p.accent) >= 4.5, "page on accent ${ratio(p.background, p.accent)}")
        }
    }

    @Test
    fun everyHighContrastEdgeAndRingReadsAtThreeToOne() {
        for (p in listOf(HighContrastLightColors, HighContrastDarkColors)) {
            for (ground in listOf(p.background, p.surface)) {
                assertTrue(ratio(p.hairline, ground) >= 3.0, "hairline ${ratio(p.hairline, ground)}")
                assertTrue(ratio(p.ring, ground) >= 3.0, "ring ${ratio(p.ring, ground)}")
            }
        }
    }

    @Test
    fun aPassedPrayerStillReadsUnderHighContrast() {
        // On the page and on the card: the Prayer screen draws its timeline inside a TaqwaCard.
        for (p in listOf(HighContrastLightColors, HighContrastDarkColors)) {
            for (ground in listOf(p.background, p.surface)) {
                for (text in listOf(p.textPrimary, p.textSecondary)) {
                    val drawn = text.copy(alpha = p.passedAlpha).compositeOver(ground)
                    assertTrue(ratio(drawn, ground) >= 4.5, "passed $text on $ground is ${ratio(drawn, ground)}")
                }
            }
        }
    }
}

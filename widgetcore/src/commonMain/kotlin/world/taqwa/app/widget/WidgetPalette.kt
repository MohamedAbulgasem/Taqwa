package world.taqwa.app.widget

import world.taqwa.app.domain.WidgetBackground

/**
 * background -> colour and alpha, decided once here so the live preview in Settings and both
 * real widgets can never disagree about what a choice looks like. Plain ARGB longs rather than
 * a UI-framework colour type, so this stays usable from Glance and from a value bridged into
 * Swift without either platform's widget target needing a Compose dependency.
 */
data class WidgetPaletteColors(
    val backgroundArgb: Long,
    val textArgb: Long,
    val accentArgb: Long,
    val backgroundAlpha: Float,
    /**
     * The least alpha secondary text (a card's clock time) is drawn at. Each platform has its own,
     * 0.62 on Android and in the in-app preview, 0.7 on the iPhone, and keeps it: 0 in the default
     * palettes, so the platform's own stands; the high-contrast palettes lift both to
     * [WidgetPalette.HIGH_CONTRAST_SECONDARY_ALPHA]. Read it through [secondaryAlpha].
     */
    val secondaryAlphaFloor: Float = 0f,
) {
    /** The alpha a platform whose own secondary text alpha is [platformAlpha] draws it at. */
    fun secondaryAlpha(platformAlpha: Float): Float = maxOf(platformAlpha, secondaryAlphaFloor)
}

object WidgetPalette {

    /**
     * The light card's accent under the phone's contrast setting: #8A6100, the audit's accent text,
     * 5.31 : 1 on the light card where today's #B5820B makes 3.26.
     */
    private const val HIGH_CONTRAST_LIGHT_ACCENT = 0xFF8A6100L

    /**
     * The translucent card's least alpha under the phone's contrast setting. Measured over the
     * wallpaper that is worst for it (black under the light card, white under the dark one), the
     * light accent reaches 4.5 : 1 from 0.93 (4.75 at 0.95), where today's 0.55 leaves it at 1.59;
     * 0.95 is the next step up. The audit's starting value, 0.85, holds it at 3.76.
     */
    private const val HIGH_CONTRAST_TRANSLUCENT_ALPHA = 0.95f

    /**
     * Secondary text under the phone's contrast setting. Today's 0.62 already makes 5.01 : 1 on the
     * opaque light card but only 4.81 on the translucent one over black; 0.75 makes at least 7.42
     * everywhere it is measured, and is still a step below the primary text.
     */
    const val HIGH_CONTRAST_SECONDARY_ALPHA = 0.75f

    /** Today's palette, whatever the phone's contrast setting: [colorsFor] with `highContrast` false. */
    fun colorsFor(background: WidgetBackground, systemIsDark: Boolean): WidgetPaletteColors =
        colorsFor(background, systemIsDark, highContrast = false)

    /**
     * [highContrast] is the phone's own setting (accessibility round 2, spec §6: Android's High
     * contrast level or high-contrast text, iOS's Increase Contrast). Off, the palette is today's to
     * the bit. On, only what fails 4.5 : 1 changes: the light accent, the translucent card's alpha
     * and the secondary text's alpha; the cards, the primary text and the dark accent (9.77 : 1)
     * keep their values. The widgets draw no edges (no border, no track), so there is no 3 : 1 edge
     * to lift.
     */
    fun colorsFor(background: WidgetBackground, systemIsDark: Boolean, highContrast: Boolean): WidgetPaletteColors {
        val dark = when (background) {
            WidgetBackground.FOLLOW_THEME, WidgetBackground.TRANSLUCENT_OR_FROSTED -> systemIsDark
            WidgetBackground.LIGHT -> false
            WidgetBackground.DARK -> true
        }
        val alpha = when {
            background != WidgetBackground.TRANSLUCENT_OR_FROSTED -> 1.0f
            highContrast -> HIGH_CONTRAST_TRANSLUCENT_ALPHA
            else -> 0.55f
        }
        val secondaryFloor = if (highContrast) HIGH_CONTRAST_SECONDARY_ALPHA else 0f
        // Dark widgets sit on the dark theme's *card* colour, not its page colour: on a home
        // screen the near-black page tone read as a hole in the wallpaper, and the card tone is
        // what the in-app ayah card and prayer rows are drawn on (Mohamed, 10 September 2026).
        return if (dark) {
            WidgetPaletteColors(0xFF131614L, 0xFFF1F3F1L, 0xFFF0B429L, alpha, secondaryFloor)
        } else {
            val accent = if (highContrast) HIGH_CONTRAST_LIGHT_ACCENT else 0xFFB5820BL
            WidgetPaletteColors(0xFFFBFAF7L, 0xFF16160FL, accent, alpha, secondaryFloor)
        }
    }
}

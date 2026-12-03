package world.taqwa.app.design

import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import org.jetbrains.compose.resources.Font
import org.jetbrains.compose.resources.FontResource
import world.taqwa.app.i18n.isLatinScriptUi
import world.taqwa.app.resources.Manrope_Bold
import world.taqwa.app.resources.Manrope_ExtraBold
import world.taqwa.app.resources.Manrope_Light
import world.taqwa.app.resources.Manrope_Regular
import world.taqwa.app.resources.Manrope_SemiBold
import world.taqwa.app.resources.Res

/**
 * The Manrope files the app ships, with the weight each is drawn at. There is no Medium file:
 * nothing of Taqwa's own asks for Medium, and the Material slots whose default is Medium draw
 * SemiBold ([taqwaTypography]).
 */
internal val ManropeWeights: List<Pair<FontResource, FontWeight>> = listOf(
    Res.font.Manrope_Light to FontWeight.Light,
    Res.font.Manrope_Regular to FontWeight.Normal,
    Res.font.Manrope_SemiBold to FontWeight.SemiBold,
    Res.font.Manrope_Bold to FontWeight.Bold,
    Res.font.Manrope_ExtraBold to FontWeight.ExtraBold,
)

@Composable
fun manropeFamily(): FontFamily = FontFamily(ManropeWeights.map { (file, weight) -> Font(file, weight) })

/**
 * The family a Latin-script interface draws in, provided once by [TaqwaTheme] (and `null` for
 * Arabic, Urdu and Bengali, which keep the OS face). [TaqwaText.faced] reads it, so the five font
 * files are not rebuilt by every style that is read.
 */
val LocalLatinFamily: ProvidableCompositionLocal<FontFamily?> = staticCompositionLocalOf { null }

object TaqwaText {

    /**
     * The styles as the spec specifies them, tracked for Manrope. Read these directly only where
     * there is no composition to ask about the language — the properties below are what screens
     * use, and they are these run through [forScript].
     */
    object Latin {
        /**
         * Manrope's default figures are proportional (its "1" is 40% narrower than its "0"), so a
         * ticking countdown would shift sideways every second. The font ships tabular figures under
         * `tnum`; every style that shows a time asks for them.
         */
        const val TABULAR = "tnum"

        val countdown = TextStyle(fontWeight = FontWeight.Light, fontSize = 44.sp, letterSpacing = (-0.02).em, fontFeatureSettings = TABULAR)
        val screenTitle = TextStyle(fontWeight = FontWeight.ExtraBold, fontSize = 24.sp, letterSpacing = (-0.02).em)
        val rowLabel = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
        val rowTime = TextStyle(fontWeight = FontWeight.Normal, fontSize = 17.sp, fontFeatureSettings = TABULAR)
        val sectionLabel = TextStyle(fontWeight = FontWeight.ExtraBold, fontSize = 11.sp, letterSpacing = 0.14.em)
        val caption = TextStyle(fontWeight = FontWeight.Normal, fontSize = 14.sp)
    }

    /**
     * Arabic gets no tracking. Letter spacing is a Latin display refinement; Arabic is cursive,
     * and the platforms say as much — Android does not support letter spacing for complex
     * scripts. Leaving the spec's −0.02em on an Arabic string does not merely look wrong: it
     * makes Compose measure the run several times its real width, so "تقوى" wrapped in the
     * middle of the word on the welcome screen and "اختر مدينة" broke across two lines in a
     * title with 350dp to spare. Dropping the tracking is both the right typography and the fix.
     */
    fun forScript(style: TextStyle, arabic: Boolean): TextStyle =
        if (arabic && style.letterSpacing != TextUnit.Unspecified) {
            style.copy(letterSpacing = TextUnit.Unspecified)
        } else {
            style
        }

    val countdown: TextStyle @Composable get() = faced(Latin.countdown)
    val screenTitle: TextStyle @Composable get() = faced(Latin.screenTitle)
    val rowLabel: TextStyle @Composable get() = faced(Latin.rowLabel)
    val rowTime: TextStyle @Composable get() = faced(Latin.rowTime)
    val sectionLabel: TextStyle @Composable get() = faced(Latin.sectionLabel)
    val caption: TextStyle @Composable get() = faced(Latin.caption)
}

/**
 * The face rule, pure: Manrope for Latin script, the OS face for the rest (spec rules 1 and 2).
 *
 * A Latin interface gets [latinFamily] on a style that names no family of its own (a style that
 * does keeps it: the Quran's Hafs, a Tasbeeh phrase's OS face). Any other script gets [forScript]
 * (no tracking) and the family the style has, which for a `TaqwaText` style is none, so the
 * platform's own face draws it exactly as in 1.7.0. [latinFamily] is `null` where there is none to
 * give; a Latin interface then leaves the style as it is.
 */
fun TaqwaText.inScript(style: TextStyle, latin: Boolean, latinFamily: FontFamily?): TextStyle =
    if (latin) {
        if (style.fontFamily == null && latinFamily != null) style.copy(fontFamily = latinFamily) else style
    } else {
        forScript(style, arabic = true)
    }

/**
 * [style] drawn for the interface's language ([inScript]). A style passed as `style =` replaces
 * the `LocalTextStyle` where [TaqwaTypography] puts Manrope, so a screen's own style has to ask
 * for the face itself; this is how. The family comes from [LocalLatinFamily], which [TaqwaTheme]
 * provides once, and is built on the spot when no theme is above (a preview, a test).
 */
@Composable
fun TaqwaText.faced(style: TextStyle): TextStyle {
    val latin = isLatinScriptUi()
    return inScript(style, latin, if (latin) LocalLatinFamily.current ?: manropeFamily() else null)
}

/**
 * Material's fifteen type slots in the interface's face. Pure so a test can hold it.
 *
 * Latin: every slot takes [latinFamily] through [inScript] (Material's own `SansSerif` on a slot
 * is its default, not a choice of ours, so it does not count as a family the style names), and a
 * slot whose weight is Medium (Material's default for the title, label and small-label slots;
 * there is no Medium file) draws SemiBold, the nearest weight the app ships.
 *
 * Any other script: exactly what 1.7.0 drew — the six slots it set (the OS face, no tracking),
 * and the other nine as Material has them — so Arabic, Urdu and Bengali screens do not move
 * (spec rule 2).
 */
fun taqwaTypography(base: Typography, latin: Boolean, latinFamily: FontFamily?): Typography {
    fun face(style: TextStyle): TextStyle {
        val faced = TaqwaText.inScript(style.copy(fontFamily = null), latin, latinFamily)
        return if (faced.fontWeight == FontWeight.Medium) faced.copy(fontWeight = FontWeight.SemiBold) else faced
    }
    if (!latin) {
        fun osFace(style: TextStyle) = TaqwaText.forScript(style.copy(fontFamily = FontFamily.Default), arabic = true)
        return base.copy(
            displayLarge = osFace(base.displayLarge),
            headlineMedium = osFace(base.headlineMedium),
            titleMedium = osFace(base.titleMedium),
            bodyLarge = osFace(base.bodyLarge),
            bodyMedium = osFace(base.bodyMedium),
            labelSmall = osFace(base.labelSmall),
        )
    }
    return base.copy(
        displayLarge = face(base.displayLarge),
        displayMedium = face(base.displayMedium),
        displaySmall = face(base.displaySmall),
        headlineLarge = face(base.headlineLarge),
        headlineMedium = face(base.headlineMedium),
        headlineSmall = face(base.headlineSmall),
        titleLarge = face(base.titleLarge),
        titleMedium = face(base.titleMedium),
        titleSmall = face(base.titleSmall),
        bodyLarge = face(base.bodyLarge),
        bodyMedium = face(base.bodyMedium),
        bodySmall = face(base.bodySmall),
        labelLarge = face(base.labelLarge),
        labelMedium = face(base.labelMedium),
        labelSmall = face(base.labelSmall),
    )
}

/**
 * Manrope for Latin; the OS face for Arabic, Urdu and Bengali, which Manrope has no glyphs for
 * (spec §3). Material3 hands `bodyLarge` down as `LocalTextStyle`, so a `Text` with no `style =`
 * inherits the face; one with a style of its own asks through [TaqwaText.faced]. Every non-Latin
 * script, not only Arabic, loses Material's tracking here: Material's own `bodyLarge` carries
 * 0.5sp, which an Arabic run would inherit ([TaqwaText.forScript] says why that is wrong).
 */
@Composable
fun TaqwaTypography(): Typography {
    val latin = isLatinScriptUi()
    return taqwaTypography(Typography(), latin, if (latin) LocalLatinFamily.current ?: manropeFamily() else null)
}

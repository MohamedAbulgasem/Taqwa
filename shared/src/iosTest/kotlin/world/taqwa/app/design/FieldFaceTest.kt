package world.taqwa.app.design

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontListFontFamily
import androidx.compose.ui.text.input.TextFieldValue
import world.taqwa.app.city.CityRepository
import world.taqwa.app.feature.prayer.inLanguage
import world.taqwa.app.feature.quran.QuranSearchField
import world.taqwa.app.feature.settings.CitySearchScreen
import world.taqwa.app.feature.tasbeeh.DhikrBlock
import world.taqwa.app.feature.tasbeeh.SheetField
import world.taqwa.app.tasbeeh.Dhikr
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Arabic typed into a Latin interface's text fields draws Arabic letters, never empty boxes (spec
 * rule 4). Under English the three fields that take what the reader types, the city search, the
 * Quran search and the Tasbeeh phrase, draw in Manrope, which has no Arabic: the platform fills in
 * each letter it lacks from the system face. The fields are the screens' own (the city search is
 * the whole screen, with an empty list of cities), the text is typed into them, and what is read
 * is the layout the field drew:
 *  - every character has a box with a width (a glyph the line could not draw would have none),
 *  - the line is as wide as the same text measured in the system face, within a quarter (a row of
 *    boxes, or of letters drawn at the wrong size, would not be),
 *  - the family the field names is Manrope's (so the test does not pass by the field keeping the OS
 *    face), and under Arabic the field keeps the OS face as in 1.7.0 (rule 2).
 */
@OptIn(ExperimentalTestApi::class)
class FieldFaceTest {

    private fun ComposeUiTest.fieldLayout(): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        onNode(hasSetTextAction()).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        return layouts.single()
    }

    /** Manrope's own five files, not the system face (which is `null` or [FontFamily.Default], as the field names it). */
    private fun assertManrope(layout: TextLayoutResult, what: String) =
        assertTrue(layout.layoutInput.style.fontFamily is FontListFontFamily, "$what: ${layout.layoutInput.style.fontFamily} is not Manrope")

    private fun assertSystemFace(layout: TextLayoutResult, what: String) {
        val family = layout.layoutInput.style.fontFamily
        assertTrue(family == null || family == FontFamily.Default, "$what: $family is not the system face")
    }

    /** The width of the one line [layout] drew its text in. */
    private fun width(layout: TextLayoutResult) = layout.getLineRight(0) - layout.getLineLeft(0)

    private fun assertNoGlyphMissing(layout: TextLayoutResult, typed: String) {
        assertEquals(typed, layout.layoutInput.text.text, "the field holds what was typed")
        for (i in typed.indices) {
            val box = layout.getBoundingBox(i)
            assertTrue(box.width > 0f, "'${typed[i]}' (index $i) has no width in ${layout.layoutInput.style.fontFamily}")
        }
        val input = layout.layoutInput
        val inSystemFace = TextMeasurer(input.fontFamilyResolver, input.density, input.layoutDirection)
            .measure(typed, input.style.copy(fontFamily = FontFamily.Default), softWrap = false, maxLines = 1)
        val expected = width(inSystemFace)
        val drawn = width(layout)
        assertTrue(abs(drawn - expected) <= expected * 0.25f, "\"$typed\" is $drawn px wide, $expected px in the system face")
    }

    /** One field, composed under [tag]'s interface with [typed] typed into it, and the layout it drew. */
    private fun layoutUnder(
        tag: String,
        typed: String,
        field: @Composable (String, (String) -> Unit) -> Unit,
    ): TextLayoutResult {
        var layout: TextLayoutResult? = null
        inLanguage(tag) {
            runComposeUiTest {
                var text by mutableStateOf("")
                // Not TaqwaTheme itself: its system-bar effect crashes the simulator test process.
                setContent { TaqwaThemeBody(dark = false) { field(text) { text = it } } }
                waitForIdle()
                onNode(hasSetTextAction()).performTextInput(typed)
                waitForIdle()
                layout = fieldLayout()
            }
        }
        return layout!!
    }

    private val cityField: @Composable (String, (String) -> Unit) -> Unit =
        { _, _ -> CitySearchScreen(CityRepository(loadCsv = { "id,name,region,country,code,lat,lon,tz\n" }), onPick = {}, onBack = {}) }
    private val quranField: @Composable (String, (String) -> Unit) -> Unit =
        { typed, onTyped -> QuranSearchField(TextFieldValue(typed)) { onTyped(it.text) } }
    private val phraseField: @Composable (String, (String) -> Unit) -> Unit =
        { typed, onTyped -> SheetField("Phrase", typed, onTyped, numeric = false) }

    @Test
    fun anArabicCityInTheCitySearchDrawsArabicLettersInEnglish() {
        val layout = layoutUnder("en", "القاهرة", cityField)
        assertManrope(layout, "the field")
        assertNoGlyphMissing(layout, "القاهرة")
    }

    @Test
    fun anArabicWordInTheQuranSearchDrawsArabicLettersInEnglish() {
        val layout = layoutUnder("en", "الرحمن", quranField)
        assertManrope(layout, "the field")
        assertNoGlyphMissing(layout, "الرحمن")
    }

    @Test
    fun anArabicPhraseInTheTasbeehFieldDrawsArabicLettersInEnglish() {
        val layout = layoutUnder("en", "سبحان الله", phraseField)
        assertManrope(layout, "the field")
        assertNoGlyphMissing(layout, "سبحان الله")
    }

    @Test
    fun theFieldsKeepTheSystemFaceInAnArabicInterface() {
        assertSystemFace(layoutUnder("ar", "القاهرة", cityField), "city search")
        assertSystemFace(layoutUnder("ar", "الرحمن", quranField), "Quran search")
        assertSystemFace(layoutUnder("ar", "سبحان الله", phraseField), "Tasbeeh phrase")
    }

    @Test
    fun theFieldsDrawLatinTextInManropeInEveryLatinInterface() {
        listOf("en", "fr", "tr", "id", "ms").forEach { tag ->
            assertManrope(layoutUnder(tag, "Cairo", cityField), "city search, $tag")
            assertManrope(layoutUnder(tag, "Rahman", quranField), "Quran search, $tag")
            assertManrope(layoutUnder(tag, "Subhan", phraseField), "Tasbeeh phrase, $tag")
        }
    }

    /** The layout of the one text on screen that reads [typed], composed as the Tasbeeh screen's phrase. */
    private fun dhikrLayoutUnder(tag: String, typed: String, custom: Boolean): TextLayoutResult {
        var layout: TextLayoutResult? = null
        inLanguage(tag) {
            runComposeUiTest {
                setContent { TaqwaThemeBody(dark = false) { DhikrBlock(Dhikr("phrase", typed), custom = custom) } }
                waitForIdle()
                val layouts = mutableListOf<TextLayoutResult>()
                onNode(hasText(typed)).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
                layout = layouts.single()
            }
        }
        return layout!!
    }

    @Test
    fun aCustomPhraseOnTheCounterFollowsALatinInterfaceAndDrawsArabicLettersInEnglish() {
        val layout = dhikrLayoutUnder("en", "سبحان الله", custom = true)
        assertManrope(layout, "the custom phrase")
        assertNoGlyphMissing(layout, "سبحان الله")
        listOf("fr", "tr", "id", "ms").forEach { assertManrope(dhikrLayoutUnder(it, "Subhan", custom = true), "custom phrase, $it") }
    }

    @Test
    fun aBuiltInDhikrAndAnyPhraseUnderAnArabicInterfaceKeepTheSystemFace() {
        assertSystemFace(dhikrLayoutUnder("en", "سبحان الله", custom = false), "built-in dhikr, en")
        assertSystemFace(dhikrLayoutUnder("ar", "سبحان الله", custom = true), "custom phrase, ar")
        assertSystemFace(dhikrLayoutUnder("ar", "سبحان الله", custom = false), "built-in dhikr, ar")
    }
}

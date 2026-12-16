package world.taqwa.app.design

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.TextFieldValue
import org.jetbrains.compose.resources.getString
import world.taqwa.app.city.CityRepository
import world.taqwa.app.feature.prayer.inLanguage
import world.taqwa.app.feature.quran.QuranSearchField
import world.taqwa.app.feature.settings.CitySearchScreen
import world.taqwa.app.feature.settings.LockScreenAccessory
import world.taqwa.app.feature.settings.WidgetPreview
import world.taqwa.app.feature.settings.sampleWidgetContent
import world.taqwa.app.feature.tasbeeh.DhikrBlock
import world.taqwa.app.feature.tasbeeh.PresetChip
import world.taqwa.app.feature.tasbeeh.SheetField
import world.taqwa.app.resources.Res
import world.taqwa.app.resources.city_search_no_results
import world.taqwa.app.resources.widgets_lock_then
import world.taqwa.app.tasbeeh.Dhikr
import world.taqwa.app.tasbeeh.DhikrPart
import world.taqwa.app.tasbeeh.TasbeehPreset
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import world.taqwa.app.domain.WidgetBackground
import world.taqwa.app.feature.quran.AyahTranslationText
import world.taqwa.app.feature.quran.JuzArabicBadge
import world.taqwa.app.feature.quran.mushafNumeral
import androidx.compose.material3.Text
import androidx.compose.ui.unit.sp
import world.taqwa.app.feature.quran.ReadingSheet
import world.taqwa.app.feature.settings.AttributionScreen
import world.taqwa.app.feature.settings.AyahCardSurface
import world.taqwa.app.feature.settings.AyahPreviewContent
import world.taqwa.app.feature.settings.SampleEntry
import world.taqwa.app.quran.ReadingSettings
import world.taqwa.app.quran.TextKind
import world.taqwa.app.quran.TranslationInfo
import world.taqwa.app.widget.WidgetPalette
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Arabic inside a text that draws in Manrope under a Latin-script interface draws in the system
 * face, exactly as the whole text did in 1.7.0 (spec rules 3 and 4), on the iPhone too: there
 * CoreText falls back from a custom font to its default cascade, whose Arabic is a lighter face
 * with other glyph forms, so the platform's own fill-in drew a different Arabic from 1.7.0's (and
 * from the real iPhone widgets', which draw it in the system font since Task 4).
 *
 * Each place is the screen's own composable under English, and what is read is the layout it drew:
 * the Arabic in it is exactly as wide as the same Arabic drawn alone in the system face at the same
 * style (within a pixel; another face's letters are not), and it carries the system face.
 */
@OptIn(ExperimentalTestApi::class)
class MixedScriptFaceTest {

    /**
     * The layout of the drawn text [matcher] finds. Only a drawn Text has a layout: the tasbeeh's
     * pill also carries its words in its own semantics, so a screen reader's node and the Text
     * inside it both say them.
     */
    private fun ComposeUiTest.layoutOf(matcher: SemanticsMatcher): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        onNode(matcher and SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        return layouts.single()
    }

    private fun ComposeUiTest.layoutsOf(text: String): List<TextLayoutResult> {
        val layouts = mutableListOf<TextLayoutResult>()
        onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().forEach { node ->
            node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
        }
        return layouts
    }

    /**
     * [arabic], which [layout] draws, is in the system face: its span names it, and its letters span
     * exactly the width the same text has alone in that face.
     */
    private fun assertSystemArabic(layout: TextLayoutResult, arabic: String, what: String) {
        val input = layout.layoutInput
        val text = input.text
        val start = text.text.indexOf(arabic)
        assertTrue(start >= 0, "$what: \"$arabic\" is not in \"${text.text}\"")
        val end = start + arabic.length
        val boxes = (start until end).map { layout.getBoundingBox(it) }
        val drawn = boxes.maxOf { it.right } - boxes.minOf { it.left }
        val alone = TextMeasurer(input.fontFamilyResolver, input.density, input.layoutDirection)
            .measure(arabic, input.style.copy(fontFamily = FontFamily.Default), softWrap = false, maxLines = 1)
        val expected = alone.getLineRight(0) - alone.getLineLeft(0)
        assertTrue(abs(drawn - expected) <= 1f, "$what: \"$arabic\" is $drawn px wide, $expected px in the system face")
        val family = text.spanStyles.filter { it.start <= start && it.end >= end }.mapNotNull { it.item.fontFamily }.lastOrNull()
            ?: input.style.fontFamily
        assertTrue(family == FontFamily.Default, "$what: \"$arabic\" is drawn in ${family?.let { it::class.simpleName }}, not the system face")
    }

    private fun typedInto(tag: String, typed: String, field: @Composable (String, (String) -> Unit) -> Unit, check: suspend ComposeUiTest.() -> Unit) =
        inLanguage(tag) {
            runComposeUiTest {
                var text by mutableStateOf("")
                // Not TaqwaTheme itself: its system-bar effect crashes the simulator test process.
                setContent { TaqwaThemeBody(dark = false) { field(text) { text = it } } }
                waitForIdle()
                onNode(hasSetTextAction()).performTextInput(typed)
                waitForIdle()
                check()
            }
        }

    private fun drawn(tag: String, content: @Composable () -> Unit, check: suspend ComposeUiTest.() -> Unit) =
        inLanguage(tag) {
            runComposeUiTest {
                setContent { TaqwaThemeBody(dark = false) { content() } }
                waitForIdle()
                check()
            }
        }

    private val emptyCities = CityRepository(loadCsv = { "id,name,region,country,code,lat,lon,tz\n" })

    @Test
    fun anArabicCityTypedUnderEnglishDrawsInTheSystemFaceAndSoDoesTheNoMatchLine() =
        typedInto("en", "طرابلس", { _, _ -> CitySearchScreen(emptyCities, onPick = {}, onBack = {}) }) {
            // The pause before the search, as the screen waits for the typing to stop.
            mainClock.advanceTimeBy(500)
            waitForIdle()
            assertSystemArabic(layoutOf(hasSetTextAction()), "طرابلس", "the city field")
            val line = getString(Res.string.city_search_no_results, "طرابلس")
            assertSystemArabic(layoutOf(hasText(line)), "طرابلس", "the no-match line")
        }

    @Test
    fun anArabicQuranSearchTypedUnderEnglishDrawsInTheSystemFace() =
        typedInto("en", "الرحمن", { typed, onTyped -> QuranSearchField(TextFieldValue(typed)) { onTyped(it.text) } }) {
            assertSystemArabic(layoutOf(hasSetTextAction()), "الرحمن", "the Quran search field")
        }

    @Test
    fun anArabicPhraseTypedUnderEnglishDrawsInTheSystemFace() =
        typedInto("en", "Astaghfirullah أستغفر الله", { typed, onTyped -> SheetField("Phrase", typed, onTyped, numeric = false) }) {
            assertSystemArabic(layoutOf(hasSetTextAction()), "أستغفر الله", "the Tasbeeh phrase field")
        }

    private val phrase = "Astaghfirullah أستغفر الله"
    private val custom = TasbeehPreset("custom-1", listOf(DhikrPart(Dhikr("custom-1", phrase), 33)), custom = true)

    @Test
    fun aCustomPhrasesArabicDrawsInTheSystemFaceOnTheCounterAndItsPill() {
        drawn("en", { DhikrBlock(custom.parts.first().dhikr, custom = true) }) {
            assertSystemArabic(layoutOf(hasText(phrase)), "أستغفر الله", "the counter's phrase")
        }
        drawn("en", { PresetChip(custom, selected = true, onSelect = {}, onLongPress = {}) }) {
            assertSystemArabic(layoutOf(hasText(phrase)), "أستغفر الله", "the phrase's pill")
        }
    }

    /** The real iPhone widgets draw these names' Arabic in the system font (TaqwaWidgetFont.text); so do their pictures. */
    @Test
    fun theWidgetPicturesDrawTheArabicNamesInTheSystemFace() {
        drawn("en", {
            WidgetPreview(WidgetBackground.FOLLOW_THEME, systemIsDark = false, content = sampleWidgetContent())
        }) {
            assertSystemArabic(layoutOf(hasText("Fajr · الفجر")), "الفجر", "the home-screen picture's Fajr")
            assertSystemArabic(layoutOf(hasText("Maghrib · المغرب")), "المغرب", "the home-screen picture's Maghrib")
        }
        drawn("en", { LockScreenAccessory(sampleWidgetContent()) }) {
            assertSystemArabic(layoutOf(hasText("Maghrib · المغرب")), "المغرب", "the Lock Screen picture's first line")
            val then = getString(Res.string.widgets_lock_then, "Isha · العشاء")
            assertSystemArabic(layoutOf(hasText(then)), "العشاء", "the Lock Screen picture's second line")
        }
    }

    /** The Latin around the Arabic stays Manrope: only the letters Manrope lacks change face. */
    @Test
    fun theLatinBesideItStaysManrope() = drawn("en", { DhikrBlock(custom.parts.first().dhikr, custom = true) }) {
        val layout = layoutOf(hasText(phrase))
        assertTrue(layout.layoutInput.style.fontFamily is androidx.compose.ui.text.font.FontListFontFamily, "the phrase's own face is not Manrope")
        val spans = layout.layoutInput.text.spanStyles
        assertEquals(listOf("أستغفر الله"), spans.map { phrase.substring(it.start, it.end) })
    }

    /** Under Arabic nothing is cut into runs: the whole text is the system face's, as in 1.7.0 (spec rule 2). */
    @Test
    fun anArabicInterfaceCutsNothing() {
        drawn("ar", { DhikrBlock(custom.parts.first().dhikr, custom = true) }) {
            assertTrue(layoutOf(hasText(phrase)).layoutInput.text.spanStyles.isEmpty())
        }
        typedInto("ar", "الرحمن", { typed, onTyped -> QuranSearchField(TextFieldValue(typed)) { onTyped(it.text) } }) {
            assertTrue(layoutOf(hasSetTextAction()).layoutInput.text.spanStyles.isEmpty())
        }
    }

    // The bundled quran.db's own texts (112:1, and 13:28 for the widget), and its names and
    // translators, which the reader can pick under any interface.
    private val urdu = "آپ کہہ دیجئے کہ وه اللہ تعالیٰ ایک (ہی) ہے"
    private val tafsir = "قل -أيها الرسول-: هو الله المتفرد بالألوهية والربوبية والأسماء والصفات، لا يشاركه أحد فيها."
    private val bengali = "বলুন, তিনি আল্লাহ, এক,"
    private val sahih = "Say, \"He is Allah, [who is] One,"
    private val urduWidget = "جو لوگ ایمان ﻻئے ان کے دل اللہ کے ذکر سے اطمینان حاصل کرتے ہیں۔ یاد رکھو اللہ کے ذکر سے ہی دلوں کو تسلی حاصل ہوتی ہے"

    private fun info(id: String, language: String, name: String, translator: String, kind: TextKind = TextKind.TRANSLATION) =
        TranslationInfo(id, language, name, translator, licence = "", sourceUrl = "", kind = kind)

    private val bundled = listOf(
        info("en.sahih", "en", "Saheeh International", "Saheeh International"),
        info("ar.muyassar", "ar", "التفسير الميسر", "مجمع الملك فهد لطباعة المصحف الشريف", TextKind.TAFSIR),
        info("ur.junagarhi", "ur", "ترجمہ محمد جوناگڑھی", "محمد جوناگڑھی"),
        info("bn.bengali", "bn", "মুহিউদ্দীন খান", "মুহিউদ্দীন খান"),
    )

    /** Wide enough that each paragraph is one line, so a stretch of it is one stretch of glyphs. */
    @Composable
    private fun Wide(content: @Composable () -> Unit) = Box(Modifier.requiredWidth(1400.dp)) { content() }

    /**
     * The reader's translation card under English, with the Urdu, the Arabic tafsir and the
     * Bengali the reader can pick: their letters are the system face's, as 1.7.0 drew the whole
     * paragraph, where the iPhone's own fill-in from Manrope drew another face (review finding 1).
     * The Adhkar Quran page, the recitation detail and the credits draw through the same
     * [MixedScriptText].
     */
    @Test
    fun theReadersTranslationInAnotherScriptDrawsInTheSystemFaceUnderEnglish() {
        drawn("en", { Wide { AyahTranslationText(urdu) } }) {
            assertSystemArabic(layoutOf(hasText(urdu)), "آپ کہہ دیجئے", "the Urdu translation")
        }
        drawn("en", { Wide { AyahTranslationText(tafsir) } }) {
            assertSystemArabic(layoutOf(hasText(tafsir)), "المتفرد بالألوهية", "the Arabic tafsir")
        }
        drawn("en", { Wide { AyahTranslationText(bengali) } }) {
            assertSystemArabic(layoutOf(hasText(bengali)), "তিনি আল্লাহ", "the Bengali translation")
        }
    }

    /** A Latin-script translation is a plain Manrope text, as before the fix. */
    @Test
    fun aLatinTranslationUnderEnglishIsAPlainManropeText() = drawn("en", { Wide { AyahTranslationText(sahih) } }) {
        val input = layoutOf(hasText(sahih)).layoutInput
        assertTrue(input.text.spanStyles.isEmpty(), "Saheeh International was cut into runs")
        assertTrue(input.style.fontFamily is androidx.compose.ui.text.font.FontListFontFamily, "Saheeh International is not Manrope")
    }

    /**
     * Under Arabic (and Urdu, Bengali) the translation is the String it was in 1.7.0, uncut.
     * Drawn under Arabic, not Urdu: an Urdu paragraph laid out under the Urdu locale leaves the
     * test process's shared font fallback on a taller Urdu face, and AdhkarButtonTest's Arabic
     * header, run later in the same process, then measures its city line in it.
     */
    @Test
    fun underArabicTheTafsirIsNotCut() = drawn("ar", { Wide { AyahTranslationText(tafsir) } }) {
        val input = layoutOf(hasText(tafsir)).layoutInput
        assertTrue(input.text.spanStyles.isEmpty(), "the tafsir was cut into runs under Arabic")
        assertTrue(input.style.fontFamily !is androidx.compose.ui.text.font.FontListFontFamily, "Manrope under Arabic")
    }

    /**
     * The reading sheet under English with the Urdu translation chosen: the Translation row's value,
     * and, opened, every name and translator in the picker ("التفسير الميسر" first).
     */
    @Test
    fun theReadingSheetsTranslationNamesDrawInTheSystemFaceUnderEnglish() = drawn("en", {
        ReadingSheet(
            settings = ReadingSettings(translationId = "ur.junagarhi"),
            translations = bundled,
            previewAyah = "بِسْمِ ٱللَّهِ",
            previewFollowedBy = null,
            mushafMode = false,
            transliterationOffered = true,
            onChange = {},
            onDismiss = {},
        )
    }) {
        assertSystemArabic(layoutOf(hasText("ترجمہ محمد جوناگڑھی")), "ترجمہ محمد", "the Translation row's value")
        // The row by its value: "Translation" is also the mode switch's label.
        onNodeWithText("ترجمہ محمد جوناگڑھی").performClick()
        waitForIdle()
        assertSystemArabic(layoutOf(hasText("التفسير الميسر")), "التفسير الميسر", "the tafsir's name in the picker")
        assertSystemArabic(
            layoutOf(hasText("مجمع الملك فهد لطباعة المصحف الشريف")), "مجمع الملك فهد", "the tafsir's translator in the picker",
        )
        assertSystemArabic(layoutOf(hasText("محمد جوناگڑھی")), "محمد جوناگڑھی", "the Urdu translator in the picker")
        val bengaliRows = layoutsOf("মুহিউদ্দীন খান")
        assertEquals(2, bengaliRows.size, "the Bengali name and translator")
        bengaliRows.forEach { assertSystemArabic(it, "মুহিউদ্দীন খান", "the Bengali name or translator in the picker") }
    }

    /** The Widgets screen's Ayah picture with the Urdu translation, right to left, as the mirror carries it. */
    @Test
    fun theAyahWidgetPicturesUrduTranslationDrawsInTheSystemFaceUnderEnglish() = drawn("en", {
        AyahCardSurface(
            AyahPreviewContent(
                SampleEntry.copy(translation = urduWidget),
                showsTranslation = true,
                translationRtl = true,
                languageTag = "en",
                arabicIndicDigits = false,
            ),
            WidgetPalette.colorsFor(WidgetBackground.FOLLOW_THEME, false),
        )
    }) {
        assertSystemArabic(layoutOf(hasText(urduWidget)), "جو لوگ ایمان", "the Ayah picture's Urdu translation")
    }

    /** Settings › Credits names every bundled translation and translator in its own script. */
    @Test
    fun theCreditsTranslationNamesDrawInTheSystemFaceUnderEnglish() = drawn("en", {
        AttributionScreen(translations = bundled, reciters = emptyList(), transliterationOffered = true, onBack = {})
    }) {
        assertSystemArabic(layoutOf(hasText("التفسير الميسر")), "التفسير الميسر", "the tafsir's credit")
        assertSystemArabic(layoutOf(hasText("ترجمہ محمد جوناگڑھی")), "ترجمہ محمد", "the Urdu translation's credit")
        assertSystemArabic(layoutOf(hasText("محمد جوناگڑھی")), "محمد جوناگڑھی", "the Urdu translator's credit")
    }

    /**
     * The Mushaf's own numbers under English, in Arabic-Indic digits, which Manrope lacks: the page
     * number under the page (caption) and the surah band's ayah count (caption at 11 sp). On the
     * iPhone the platform's fill-in drew them in another face, spaced apart and with another two
     * (re-shoot review, App Store shot 4). Both texts hide what they draw from a screen reader
     * (it hears "Page 262", "4 ayahs"), which also hides their layout from a test, so the numeral
     * the two screens draw is laid out here in their own styles.
     */
    @Test
    fun theMushafsArabicIndicNumbersDrawInTheSystemFaceUnderEnglish() {
        drawn("en", { Wide { Text(mushafNumeral(262), style = TaqwaText.caption) } }) {
            assertSystemArabic(layoutOf(hasText("٢٦٢")), "٢٦٢", "the page number")
        }
        drawn("en", { Wide { Text(mushafNumeral(4), style = TaqwaText.caption.copy(fontSize = 11.sp)) } }) {
            assertSystemArabic(layoutOf(hasText("٤")), "٤", "the surah band's ayah count")
        }
    }

    /** The Quran tab's Juz list under English: the "الجزء N" badge beside each row's title. */
    @Test
    fun theJuzListsArabicBadgeDrawsInTheSystemFaceUnderEnglish() = drawn("en", { JuzArabicBadge(30) }) {
        assertSystemArabic(layoutOf(hasText("الجزء ٣٠")), "الجزء ٣٠", "the Juz badge")
    }

    /** Under Arabic the Mushaf's numbers are the plain text they were in 1.7.0, uncut. */
    @Test
    fun underArabicTheMushafsNumbersAreNotCut() = drawn("ar", { Wide { Text(mushafNumeral(262), style = TaqwaText.caption) } }) {
        assertTrue(layoutOf(hasText("٢٦٢")).layoutInput.text.spanStyles.isEmpty(), "the page number was cut into runs under Arabic")
    }
}

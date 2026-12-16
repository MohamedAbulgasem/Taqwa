package world.taqwa.app.feature.settings

import world.taqwa.app.quran.TextKind
import world.taqwa.app.quran.TranslationInfo
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The credits' texts under the Malaysia rule (QuranTransliteration): where the reader does not offer
 * the transliteration, its credit row is not drawn; every translation's and the tafsir's stay.
 */
class AttributionTransliterationTest {

    private val tafsir = TranslationInfo("ar.muyassar", "ar", "Tafsir al-Muyassar", "King Fahd Complex", "licence", "url", TextKind.TAFSIR)
    private val sahih = TranslationInfo("en.sahih", "en", "Saheeh International", "Saheeh International", "licence", "url", TextKind.TRANSLATION)
    private val transliteration = TranslationInfo("en.transliteration", "en", "Transliteration", "Tanzil Project", "licence", "url", TextKind.TRANSLITERATION)
    private val bundled = listOf(tafsir, sahih, transliteration)

    @Test fun `where the transliteration is offered every text is credited`() {
        assertEquals(bundled, creditedTexts(bundled, transliterationOffered = true))
    }

    @Test fun `where it is not offered its credit alone is dropped`() {
        assertEquals(listOf(tafsir, sahih), creditedTexts(bundled, transliterationOffered = false))
    }
}

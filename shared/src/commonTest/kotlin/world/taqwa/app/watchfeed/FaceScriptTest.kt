package world.taqwa.app.watchfeed

import world.taqwa.app.i18n.UiLanguage
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The face's words in each interface language ([FaceScript]): every one of the ten writes its own,
 * Hindi too since its Devanagari is measured (the owner's call for 1.9.0). The face gate's Hijri
 * and Moon fits read the same list (`tools/watchface/hijri-fit.py`, `moon-fit.py`), so a change
 * here is a change to what they measure.
 */
class FaceScriptTest {

    @Test
    fun everyLanguageSendsTheFaceItsOwnWords() {
        assertEquals(emptySet(), FaceScript.IN_ENGLISH)
        for (language in UiLanguage.entries) {
            assertEquals(language, FaceScript.wordsLanguage(language), language.code)
        }
    }
}

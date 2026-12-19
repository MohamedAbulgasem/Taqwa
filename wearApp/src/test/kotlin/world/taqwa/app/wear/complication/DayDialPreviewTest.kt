package world.taqwa.app.wear.complication

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The day dial's preview (board card rtl-preview-moon-weekday). In the face picker and the face
 * editor the Taqwa face reads its settings from slot 7's preview, [DayDialSource]'s, as it reads
 * them live from the feed: the first letter of the title says which way its lines read
 * (tools/face-centre.py `RTL`). The preview's words are the app's own resources in the watch's
 * language (slot 3's weekday, `preview_weekday`), so the settings follow the same language
 * ([previewRightToLeft]): on an Arabic, Urdu or Persian watch the preview takes the face's
 * right-to-left forms, as the live face does, and draws the Moon's weekday at its size, where the
 * left-to-right forms measured it at Latin widths and drew it at about half.
 */
class DayDialPreviewTest {

    @Test
    fun theFaceReadsThePreviewRightToLeftWhereItsWordsAre() {
        for (language in listOf("ar", "ur", "fa")) {
            assertTrue(previewSettings(language).title.startsWith("R"), "$language: ${previewSettings(language).title}")
        }
        for (language in listOf("en", "fr", "tr", "in", "id", "bn", "ms", "hi")) {
            assertTrue(previewSettings(language).title.startsWith("L"), "$language: ${previewSettings(language).title}")
        }
    }

    @Test
    fun thePreviewsClockIsTheMockupsInEveryLanguage() {
        // Twenty-four hours, Western digits, AM and PM, as every preview string writes the time
        // (preview_prayer_time, preview_day_times): only the direction changes.
        for (language in listOf("ar", "ur", "fa", "en", "fr", "tr", "in", "id", "bn", "ms", "hi")) {
            val settings = previewSettings(language)
            assertEquals("2LAM", settings.title.substring(1), language)
            assertEquals("0123456789PM", settings.text, language)
        }
    }
}

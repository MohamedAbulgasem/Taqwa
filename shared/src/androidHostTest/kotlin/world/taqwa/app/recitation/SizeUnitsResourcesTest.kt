package world.taqwa.app.recitation

import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * A size, a bitrate or a count of surahs never wraps away from its unit: every language's string
 * joins the number to its unit, or to the word for what it counts, with a no-break space (U+00A0),
 * where a line cannot break. With a plain space, Android under Malay wrapped "Muat turun seluruh
 * al-Quran · 764.9 MB" with the "MB" alone on the next line. The sizes on screen are these strings'
 * (`dataSize`, `megabytes`); the download notification's words are `DownloadCopy`'s, which
 * `DownloadCopyTest` holds the same way.
 *
 * The space is written as an escape because a literal U+00A0 in source is invisible.
 */
class SizeUnitsResourcesTest {

    private fun resources(): File {
        val moduleRelative = File("src/commonMain/composeResources")
        return if (moduleRelative.exists()) moduleRelative else File("shared/src/commonMain/composeResources")
    }

    private fun string(folder: String, name: String): String {
        val file = File(resources(), "$folder/strings.xml")
        assertTrue(file.exists(), "no $file")
        val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).documentElement.getElementsByTagName("string")
        val value = (0 until nodes.length).map { nodes.item(it) as Element }.firstOrNull { it.getAttribute("name") == name }?.textContent
        return assertNotNull(value, "$folder has no $name")
    }

    @Test
    fun aSizeOrABitrateHoldsNoPlainSpace() {
        for (folder in FOLDERS) {
            for (key in listOf("recitation_megabytes", "recitation_gigabytes", "recitation_kbps")) {
                val value = string(folder, key)
                assertTrue(value.startsWith("%1\$s$NBSP"), "$folder $key: $value")
                // Urdu's units are two words each, ایم بی and جی بی, and their halves stay together too.
                assertFalse(' ' in value, "$folder $key keeps a plain space: $value")
            }
        }
    }

    @Test
    fun aReciterRowsCountOfSurahsHoldsNoPlainSpace() {
        // "12 surahs · 298 MB": the count with its word before the dot, the size after it.
        for (folder in FOLDERS) {
            for (key in listOf("recitation_settings_surahs_one", "recitation_settings_surahs")) {
                val value = string(folder, key)
                val count = value.substringBefore(" · ")
                assertTrue(count != value && NBSP in count, "$folder $key: $value")
                assertFalse(' ' in count, "$folder $key keeps a plain space in its count: $value")
            }
        }
    }

    @Test
    fun thePickersCountOfSurahsKeepsItsWord() {
        // "Murattal · 12 of 114 surahs on this phone": the count the word for the surahs follows is
        // joined to it; the rest of the sentence wraps where it likes.
        for ((folder, word) in SURAH_WORDS) {
            val value = string(folder, "recitation_on_phone")
            assertTrue("\$s$NBSP$word" in value, "$folder: $value")
            assertFalse(" $word" in value, "$folder keeps a plain space before $word: $value")
        }
    }

    @Test
    fun aPageKeepsItsNumber() {
        // At twice the size under Persian the reader's header left «۴۲» alone under «جزء ۳ · صفحهٔ».
        // The three new languages only: the system Arabic face draws a no-break space narrower than
        // a space, and Arabic, Urdu and Bengali keep the header 1.7.0 drew (spec rule 2).
        for (folder in listOf("values-fa", "values-ms", "values-hi")) {
            val page = string(folder, "quran_juz_page")
            val parts = page.split(" · ")
            assertTrue(parts.size == 2 && parts.none { ' ' in it } && parts.all { NBSP in it }, "$folder quran_juz_page: $page")
        }
    }

    private companion object {
        const val NBSP = '\u00A0'

        val FOLDERS = listOf(
            "values", "values-ar", "values-fr", "values-tr", "values-id", "values-in", "values-ur", "values-bn",
            "values-fa", "values-ms", "values-hi",
        )

        /** Each language's word for the surahs in recitation_on_phone, as the string writes it. */
        val SURAH_WORDS = mapOf(
            "values" to "surahs", "values-ar" to "سورة", "values-fr" to "sourates", "values-tr" to "sureden",
            "values-id" to "surah", "values-in" to "surah", "values-ur" to "سورتیں", "values-bn" to "সূরার",
            "values-fa" to "سوره", "values-ms" to "surah", "values-hi" to "सूरतों",
        )
    }
}

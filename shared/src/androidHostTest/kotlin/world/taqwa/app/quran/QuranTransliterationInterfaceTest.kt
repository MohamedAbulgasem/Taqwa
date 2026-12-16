package world.taqwa.app.quran

import org.w3c.dom.Element
import world.taqwa.app.domain.GeoLocation
import world.taqwa.app.i18n.UiLanguage
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * The Malay half of the Malaysia rule (QuranTransliteration) along the path the app takes, read
 * straight from the Compose resources: the strings folder a phone's language picks, its
 * `ui_language`, `UiLanguage.of` on that as `uiLanguage()` reads it, and the rule on that language's
 * `code` as the routes give it. `UiLanguage.of` reads a language it has no entry for as English, so
 * Malay strings without Malay's entry would show the Malay interface and still offer the
 * transliteration: that fails here, as any language's folder without its entry does. `values-ms`
 * is the one folder not offered it; every other, Persian's and Hindi's among them, is. Here because
 * it reads the resources from the file system, like `WatchWordsResourcesTest`.
 */
class QuranTransliterationInterfaceTest {

    private val london = GeoLocation(51.507, -0.128, "Europe/London", "London", "GB")

    /** `values` and `values-<language>`: a folder for a language alone, as a phone's language picks one. */
    private val languageFolder = Regex("values(-[a-z]{2,3})?")

    private fun resources(): File {
        val moduleRelative = File("src/commonMain/composeResources")
        return if (moduleRelative.exists()) moduleRelative else File("shared/src/commonMain/composeResources")
    }

    private val folders: List<File> by lazy {
        resources().listFiles().orEmpty()
            .filter { it.isDirectory && languageFolder.matches(it.name) }
            .sortedBy { it.name }
    }

    /** The `ui_language` [folder]'s strings declare; null when they declare none. */
    private fun declaredLanguage(folder: File): String? {
        val file = File(folder, "strings.xml")
        assertTrue(file.exists(), "no $file")
        val strings = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
            .documentElement.getElementsByTagName("string")
        return (0 until strings.length).map { strings.item(it) as Element }
            .firstOrNull { it.getAttribute("name") == "ui_language" }?.textContent
    }

    @Test
    fun `every interface reaches the rule as its strings name it`() {
        // The ten interfaces, with Indonesian's twin: a wrong path cannot pass by reading none.
        val names = folders.map { it.name }
        val today = listOf(
            "values", "values-ar", "values-fr", "values-tr", "values-id", "values-in", "values-ur", "values-bn",
            "values-fa", "values-ms", "values-hi",
        )
        assertTrue(names.containsAll(today), "$names")
        for (folder in folders) {
            // A folder without it would fall back to English's `ui_language`, and read as English.
            val declared = assertNotNull(declaredLanguage(folder), "${folder.name} declares no ui_language")
            val ui = UiLanguage.of(declared)
            assertEquals(
                declared, ui.code,
                "${folder.name}: UiLanguage has no entry for \"$declared\", so this interface reaches the rule as \"${ui.code}\"",
            )
            val malay = folder.name == "values-ms"
            assertEquals(!malay, QuranTransliteration.offered(ui.code, london, "Europe/London"), "${folder.name} as ${ui.code}")
        }
    }
}

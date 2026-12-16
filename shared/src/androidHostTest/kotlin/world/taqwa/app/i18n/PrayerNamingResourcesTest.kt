package world.taqwa.app.i18n

import org.w3c.dom.Element
import world.taqwa.app.domain.Prayer
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * `PrayerNaming` is the widgets' and the receivers' copy of the app's `prayer_*` strings, kept in
 * step by hand. Sunrise is drawn on the list widgets by it (the widget sunrise design, D2), so its
 * name, like the five prayers', must be the app's own in every language: no new translation.
 */
class PrayerNamingResourcesTest {

    private fun resources(): File {
        val moduleRelative = File("src/commonMain/composeResources")
        return if (moduleRelative.exists()) moduleRelative else File("shared/src/commonMain/composeResources")
    }

    private fun string(directory: String, name: String): String? {
        val file = File(resources(), "$directory/strings.xml")
        assertTrue(file.exists(), "no $file")
        val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).documentElement.getElementsByTagName("string")
        for (i in 0 until nodes.length) {
            val e = nodes.item(i) as Element
            if (e.getAttribute("name") == name) return e.textContent
        }
        return null
    }

    @Test
    fun everyNameIsTheAppsOwnStringInEveryLanguage() {
        val directories = listOf(
            "" to "en", "-ar" to "ar", "-fr" to "fr", "-tr" to "tr", "-id" to "id", "-in" to "id", "-ur" to "ur", "-bn" to "bn",
            "-fa" to "fa", "-ms" to "ms", "-hi" to "hi",
        )
        for ((suffix, tag) in directories) {
            for (prayer in Prayer.entries) {
                val key = "prayer_${prayer.name.lowercase()}"
                assertEquals(string("values$suffix", key), PrayerNaming.name(prayer, tag), "values$suffix $key")
            }
        }
    }
}

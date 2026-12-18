package world.taqwa.app.tasbeeh

import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Under Malay a phrase's chip reads as the line under its Arabic, the preset's own transliteration
 * (the owner's answer of 18 December 2026). The chip read «Subhanallah» over a line that read
 * «SubhanAllah», the two apart by one capital, which looked like a typo. Malay alone: French, Turkish
 * and Indonesian keep their own spellings of the chips.
 */
class MalayTasbeehChipsTest {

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
    fun malayTasbeehChipsMatchTheTransliterationLine() {
        // Every built-in single phrase: the post-prayer set's chip names the set, not a phrase.
        val singles = TasbeehPresets.builtIn.filter { it.parts.size == 1 }
        assertEquals(6, singles.size)
        val misses = singles.mapNotNull { preset ->
            val line = assertNotNull(preset.parts.single().dhikr.transliteration, preset.id)
            val chip = string("values-ms", "tasbeeh_preset_${preset.id}")
            if (chip == line) null else "${preset.id}: chip \"$chip\", line \"$line\""
        }
        assertEquals(emptyList(), misses, "Malay chips that read otherwise than the line under the Arabic")
    }
}

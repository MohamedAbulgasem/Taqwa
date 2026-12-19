package world.taqwa.app.recitation

import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/**
 * The takbir's length (6 seconds by default, 5 to 16 on the sheet) reads in Arabic with no noun to
 * agree with: «ث» after the number. A spelled-out «ثانية» is singular and wrong for 5, 6 and 7,
 * and a fixed plural «ثوانٍ» is wrong for 16. The test reads the word after the number in values-ar
 * and fails on either full word. It stands apart from ArabicCountAgreementTest so each can be dropped alone.
 */
class ArabicTakbirLengthTest {
    private fun arabic(name: String): String {
        val moduleRelative = File("src/commonMain/composeResources")
        val resources = if (moduleRelative.exists()) moduleRelative else File("shared/src/commonMain/composeResources")
        val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File(resources, "values-ar/strings.xml")).documentElement.getElementsByTagName("string")
        val value = (0 until nodes.length).map { nodes.item(it) as Element }.firstOrNull { it.getAttribute("name") == name }?.textContent
        return assertNotNull(value, "values-ar has no $name")
    }

    private fun wordAfterTheNumber(template: String): String {
        val at = template.indexOf("%1\$s")
        assertEquals(true, at >= 0, "no count in $template")
        return template.substring(at + 4).trimStart { it == ' ' || it == ' ' }.takeWhile { it != ' ' && it != ' ' }
    }

    @Test
    fun aTakbirLengthHasNoFullNounToAgreeWithItsNumber() {
        val template = arabic("sound_takbir_detail")
        assertEquals("ث", wordAfterTheNumber(template), template)
    }

    @Test
    fun theCheckSeesAFullNoun() {
        assertEquals("ثانية", wordAfterTheNumber("نحو %1\$s ثانية"))
    }
}

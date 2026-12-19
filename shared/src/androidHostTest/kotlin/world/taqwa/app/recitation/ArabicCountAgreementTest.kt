package world.taqwa.app.recitation

import org.w3c.dom.Element
import world.taqwa.app.quran.QuranRepositoryDbTest
import java.io.File
import java.sql.DriverManager
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * An Arabic count agrees with the noun after it: a dual after 2, a plural after 3 to 10, a singular
 * after 11 or more. One fixed noun cannot serve all of them, so a string that counts something must
 * either leave out the noun after the number or hold only the numbers its noun suits. The test
 * fills in every number the app can show in each string and fails where the noun that follows
 * does not agree. A wording whose number is followed by something that is not one of these nouns
 * passes. The words are read from values-ar, the numbers from the bundled quran.db and the app's own limits.
 */
class ArabicCountAgreementTest {

    private enum class Agreement { SINGULAR, DUAL, PLURAL }

    private fun needed(count: Int): Agreement = when {
        count == 2 -> Agreement.DUAL
        count in 3..10 -> Agreement.PLURAL
        else -> Agreement.SINGULAR
    }

    private fun resources(): File {
        val moduleRelative = File("src/commonMain/composeResources")
        return if (moduleRelative.exists()) moduleRelative else File("shared/src/commonMain/composeResources")
    }

    private fun arabic(name: String): String {
        val file = File(resources(), "values-ar/strings.xml")
        val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).documentElement.getElementsByTagName("string")
        val value = (0 until nodes.length).map { nodes.item(it) as Element }.firstOrNull { it.getAttribute("name") == name }?.textContent
        return assertNotNull(value, "values-ar has no $name")
    }

    private fun ayahCounts(): Set<Int> {
        val connection = DriverManager.getConnection("jdbc:sqlite:" + QuranRepositoryDbTest.dbFile().absolutePath)
        connection.use {
            it.createStatement().use { statement ->
                val rows = statement.executeQuery("SELECT DISTINCT ayah_count FROM surah")
                val counts = mutableSetOf<Int>()
                while (rows.next()) counts += rows.getInt(1)
                return counts
            }
        }
    }

    /** The word right after the number in [template], or null where something else follows it. */
    private fun nounAfterCount(template: String): String? {
        val at = template.indexOf("%1\$s")
        assertTrue(at >= 0, "no count in $template")
        val rest = template.substring(at + 4).trimStart { it == ' ' || it == '\u00A0' }
        return rest.takeWhile { it != ' ' && it != '\u00A0' }
    }

    private fun agree(key: String, counts: Iterable<Int>) {
        val template = arabic(key)
        val noun = nounAfterCount(template)
        val number = WORDS[noun] ?: return
        for (count in counts) {
            assertEquals(needed(count), number, "$key with $count: the noun after the number is $number, but $count needs ${needed(count)}: $template")
        }
    }

    @Test
    fun anAyahCountAgreesWithItsNoun() = agree("quran_surah_subtitle_arabic_ui", ayahCounts())

    @Test
    fun aCountOfAdjustedPrayersAgreesWithItsNoun() = agree("adjustments_many", 2..6)

    @Test
    fun aReciterRowsCountOfSurahsAgreesWithItsNoun() = agree("recitation_settings_surahs", 2..114)

    @Test
    fun theChimesFourSecondsStayRight() = agree("sound_notification_detail", listOf(4))

    @Test
    fun theAgreementCheckSeesAWrongNoun() {
        assertEquals(Agreement.PLURAL, needed(7))
        assertEquals(Agreement.DUAL, needed(2))
        assertEquals(Agreement.SINGULAR, needed(16))
        assertEquals(Agreement.SINGULAR, WORDS[nounAfterCount("%1\$s\u00A0" + AYAH + " \u00B7 %2\$s")])
    }

    private companion object {
        const val AYAH = "آية"
        val WORDS = mapOf(
            "آية" to Agreement.SINGULAR,
            "آيات" to Agreement.PLURAL,
            "سورة" to Agreement.SINGULAR,
            "سور" to Agreement.PLURAL,
            "سورتان" to Agreement.DUAL,
            "صلاة" to Agreement.SINGULAR,
            "صلوات" to Agreement.PLURAL,
            "صلاتان" to Agreement.DUAL,
            "ثانية" to Agreement.SINGULAR,
            "ثوانٍ" to Agreement.PLURAL,
            "ثانيتان" to Agreement.DUAL,
        )
    }
}

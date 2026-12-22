package world.taqwa.app.adhkar

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import world.taqwa.app.quran.QuranRepository
import world.taqwa.app.quran.QuranRepositoryDbTest
import world.taqwa.app.quran.QuranText
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Every Quran item of the bundled adhkar must point at something the bundled `quran.db` has: the
 * catalogue carries no Quranic text of its own (the page reads the verse from the database), so a
 * mistyped surah or ayah would otherwise show up as an empty page on a phone.
 *
 * Lives in `androidHostTest` because it needs the JDBC SQLite driver, and reads both bundled
 * files from the file system as [QuranRepositoryDbTest] and the city-names test do.
 */
class AdhkarQuranReferencesTest {

    private val repo = QuranRepository(
        driverFactory = { JdbcSqliteDriver("jdbc:sqlite:" + QuranRepositoryDbTest.dbFile().absolutePath) },
        io = Dispatchers.Unconfined,
    )

    private fun items(): List<AdhkarItem> {
        val moduleRelative = File("src/commonMain/composeResources/files/adhkar/items.json")
        val file = listOf(moduleRelative, File("shared").resolve(moduleRelative)).firstOrNull { it.exists() }
            ?: error("adhkar/items.json not found at ${moduleRelative.absolutePath}")
        return AdhkarCatalogue.parse(file.readText())
    }

    @Test fun `every quran item resolves to text in the bundled database`() = runTest {
        val quranItems = items().filter { it.kind == AdhkarKind.QURAN }
        assertEquals(listOf("hisn-075", "hisn-076a", "hisn-076b", "hisn-076c"), quranItems.map { it.id })
        for (item in quranItems) {
            val ref = assertNotNull(item.quran, "${item.id} has no quran reference")
            val ayah = ref.ayah
            if (ayah != null) {
                assertTrue(!repo.ayahText(ref.surah, ayah).isNullOrBlank(), "${item.id}: ${ref.surah}:$ayah has no text")
            } else {
                assertTrue(repo.ayahs(ref.surah).isNotEmpty(), "${item.id}: surah ${ref.surah} has no ayahs")
            }
        }
    }

    @Test fun `the three quls are the whole surahs of four five and six ayahs`() = runTest {
        // A wrong number would still resolve, so pin that these are the surahs the Hisn means:
        // Al-Ikhlas, Al-Falaq and An-Nas have four, five and six ayahs.
        val quls = items().filter { it.id in setOf("hisn-076a", "hisn-076b", "hisn-076c") }
        assertEquals(listOf(112, 113, 114), quls.map { it.quran!!.surah })
        assertEquals(listOf(4, 5, 6), quls.map { repo.ayahs(it.quran!!.surah).size })
    }

    // ── The mark itself: a phone voice reads a du'a and never the Quran, and the mark decides which ──

    @Test fun `an item is marked as the quran exactly when it cites the quran and points at it`() {
        for (item in items()) {
            val ref = item.quran
            val cited = item.sources.filter { it.collection == "quran" }.map { it.number }
            assertEquals(item.kind == AdhkarKind.QURAN, ref != null, "${item.id}: marked ${item.kind}, points at $ref")
            assertEquals(listOfNotNull(ref?.let { r -> r.ayah?.let { "${r.surah}:$it" } ?: "${r.surah}" }), cited, "${item.id}: cites the Quran")
        }
    }

    /** Every ayah in the spelling people type (Tanzil's Simple Clean), folded as the search folds it, by reference. */
    private fun ayahWords(): Map<String, List<String>> =
        JdbcSqliteDriver("jdbc:sqlite:" + QuranRepositoryDbTest.dbFile().absolutePath)
            .executeQuery(null, "SELECT surah, number, text_search FROM ayah ORDER BY surah, number", { cursor ->
                val ayahs = LinkedHashMap<String, List<String>>()
                while (cursor.next().value) ayahs["${cursor.getLong(0)}:${cursor.getLong(1)}"] = words(cursor.getString(2)!!)
                QueryResult.Value(ayahs)
            }, 0).value

    private fun words(text: String): List<String> =
        QuranText.normaliseForSearch(text).split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }

    /** The ayahs [text] holds whole, word for word, and the ones that hold the whole of [text]. */
    private fun ayahsIn(text: String, ayahs: Map<String, List<String>>): List<String> {
        val said = " " + words(text).joinToString(" ") + " "
        return ayahs.filterValues { ayah ->
            val written = " " + ayah.joinToString(" ") + " "
            written in said || said in written
        }.keys.toList()
    }

    @Test fun `no item marked as a du'a is the quran's words`() {
        val ayahs = ayahWords()
        assertEquals(6236, ayahs.size)
        val holding = items().filter { it.kind == AdhkarKind.DUA }
            .associate { item -> item.id to item.arabic.values.flatMap { ayahsIn(it, ayahs) }.distinct() }
            .filterValues { it.isNotEmpty() }
        // Hisn 97 is a hadith's own sentence, a refuge in Allah's words from the evil of what He
        // created: its last four words are 113:2's. It is a du'a and is read as one. Anything else
        // here is a passage of the Quran a phone voice would read out: mark it `quran` instead.
        assertEquals(mapOf("hisn-097" to listOf("113:2")), holding)
        // The measure finds an ayah where there is one: Ayat al-Kursi, which opens with the words of 3:2,
        // and the du'a inside 2:201, from its fourth word on.
        assertEquals(listOf("2:255", "3:2"), ayahsIn(ayahs.getValue("2:255").joinToString(" "), ayahs))
        assertEquals(listOf("2:201"), ayahsIn(ayahs.getValue("2:201").drop(3).joinToString(" "), ayahs))
    }
}

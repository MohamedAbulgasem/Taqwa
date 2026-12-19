package world.taqwa.app.quran

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import java.io.File
import java.io.IOException
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * Android's half of the stand-in (hunt-storage-offline-1): on a phone too full to copy a newer
 * bundled quran.db after an update, the older file there is opened at its own version instead of
 * every Quran read closing the app, and the next launch tries the copy again.
 */
class QuranFileStandInTest {

    private val dir = createTempDirectory("quran-stand-in").toFile()

    @AfterTest fun cleanUp() {
        dir.deleteRecursively()
    }

    /** A file whose header carries [version] at bytes 60..63, as SQLite's does; nothing here opens it. */
    private fun fileOf(version: Int) = ByteArray(4096) { (it % 251).toByte() }.also { bytes ->
        for (i in 0..3) bytes[60 + i] = (version shr (24 - 8 * i)).toByte()
    }

    private val bundled = fileOf(QuranDb.VERSION)
    private val older = fileOf(QuranDb.VERSION - 1)
    private val quranDb get() = File(dir, "quran.db")

    /** A full phone: the write stops after half the bytes, as Android's does when the disk runs out. */
    private val fullPhone: (File, ByteArray) -> Unit = { target, bytes ->
        target.outputStream().use { it.write(bytes, 0, bytes.size / 2) }
        throw IOException("write failed: ENOSPC (No space left on device)")
    }

    private fun prepareOnAFullPhone() = prepareQuranFile(dir, bytes = { bundled }, install = { installQuranFile(dir, it, fullPhone) })

    @Test fun anOlderFileStandsInAtItsOwnVersionWhenTheCopyFails() {
        quranDb.writeBytes(older)
        assertEquals(QuranDb.VERSION - 1, prepareOnAFullPhone())
        assertContentEquals(older, quranDb.readBytes())
        assertEquals(listOf("quran.db"), dir.list()!!.sorted())
    }

    @Test fun aFileOlderThanTheOldestStandInFailsAsBefore() {
        quranDb.writeBytes(fileOf(QuranDb.OLDEST_STAND_IN - 1))
        val failure = assertFailsWith<IOException> { prepareOnAFullPhone() }
        assertTrue("No space left on device" in failure.message.orEmpty(), failure.message)
    }

    @Test fun noFileAtAllFailsAsBefore() {
        assertFailsWith<IOException> { prepareOnAFullPhone() }
        assertEquals(emptyList(), dir.list()!!.sorted())
    }

    @Test fun theBundledFileReplacesAnOlderOneWhenThereIsRoom() {
        quranDb.writeBytes(older)
        assertEquals(QuranDb.VERSION, prepareQuranFile(dir, bytes = { bundled }))
        assertContentEquals(bundled, quranDb.readBytes())
    }

    @Test fun aCurrentFileIsOpenedWithoutReadingTheBundledOne() {
        quranDb.writeBytes(bundled)
        assertEquals(QuranDb.VERSION, prepareQuranFile(dir, bytes = { error("the bundled file was read") }))
    }

    // An older file stands in only because it shares the bundled file's schema: every file since
    // QuranDb.OLDEST_STAND_IN has exactly these tables and columns, so today's queries read it the
    // same way. A schema change must raise OLDEST_STAND_IN to the version that brings it, in the
    // same commit, and then update this listing.
    @Test fun theBundledSchemaIsTheOneEveryStandInShares() {
        val schema = JdbcSqliteDriver("jdbc:sqlite:" + QuranRepositoryDbTest.dbFile().absolutePath).use { driver ->
            val tables = driver.executeQuery(null, "SELECT name FROM sqlite_master WHERE type = 'table' ORDER BY name", { cursor ->
                val out = mutableListOf<String>()
                while (cursor.next().value) out += cursor.getString(0)!!
                QueryResult.Value(out)
            }, 0).value
            tables.map { table ->
                val columns = driver.executeQuery(null, "PRAGMA table_info($table)", { cursor ->
                    val out = mutableListOf<String>()
                    while (cursor.next().value) {
                        val notNull = if (cursor.getLong(3) == 1L) " NOT NULL" else ""
                        val key = cursor.getLong(5)?.takeIf { it > 0 }?.let { " PK$it" }.orEmpty()
                        out += cursor.getString(1) + " " + cursor.getString(2) + notNull + key
                    }
                    QueryResult.Value(out)
                }, 0).value
                "$table(${columns.joinToString(", ")})"
            }
        }
        assertEquals(
            listOf(
                "ayah(surah INTEGER NOT NULL PK1, number INTEGER NOT NULL PK2, text_uthmani TEXT NOT NULL, text_search TEXT NOT NULL, page INTEGER NOT NULL, juz INTEGER NOT NULL, hizb_quarter INTEGER NOT NULL, sajdah INTEGER NOT NULL)",
                "ayah_translation(translation_id TEXT NOT NULL PK1, surah INTEGER NOT NULL PK2, number INTEGER NOT NULL PK3, text TEXT NOT NULL)",
                "juz(number INTEGER PK1, start_surah INTEGER NOT NULL, start_ayah INTEGER NOT NULL)",
                "line_word(page INTEGER NOT NULL PK1, line INTEGER NOT NULL PK2, position INTEGER NOT NULL PK3, surah INTEGER NOT NULL, ayah INTEGER NOT NULL, word INTEGER NOT NULL, text TEXT NOT NULL)",
                "notice(source TEXT PK1, licence_url TEXT NOT NULL, text TEXT NOT NULL)",
                "page(number INTEGER PK1, first_surah INTEGER NOT NULL, first_ayah INTEGER NOT NULL)",
                "page_line(page INTEGER NOT NULL PK1, line INTEGER NOT NULL PK2, type TEXT NOT NULL, surah INTEGER, text TEXT, first_surah INTEGER, first_ayah INTEGER, last_surah INTEGER, last_ayah INTEGER, ends_surah INTEGER NOT NULL)",
                "surah(number INTEGER PK1, name_ar TEXT NOT NULL, name_en TEXT NOT NULL, aliases_en TEXT NOT NULL, meaning_en TEXT NOT NULL, revelation TEXT NOT NULL, ayah_count INTEGER NOT NULL, start_page INTEGER NOT NULL, start_juz INTEGER NOT NULL)",
                "translation(id TEXT PK1, language TEXT NOT NULL, name TEXT NOT NULL, translator TEXT NOT NULL, licence TEXT NOT NULL, source_url TEXT NOT NULL, kind TEXT NOT NULL)",
            ),
            schema,
            "quran.db's schema changed: raise QuranDb.OLDEST_STAND_IN to the version that brings the change, then update this listing",
        )
    }

    // A file stands in only if it stores the marks as the bundled one does: since version 6 the
    // silent letter's sign is Tanzil's own U+06DF, which the drawing code (HafsSpelling) turns
    // into the ring. A version 5 file stored U+0652 there and would draw every silent letter as
    // sounded. A change in how marks are stored must raise QuranDb.OLDEST_STAND_IN in the same
    // commit, as a schema change must.
    @Test fun theBundledFileStoresTheSilentLetterSignAsTanzilDoes() {
        val (signs, ayahs, sukuns, firstBaqarah) = JdbcSqliteDriver("jdbc:sqlite:" + QuranRepositoryDbTest.dbFile().absolutePath).use { driver ->
            fun count(sql: String) = driver.executeQuery(null, sql, { c ->
                c.next()
                QueryResult.Value(c.getLong(0)!!)
            }, 0).value
            val sign = "\u06DF"
            val sukun = "\u0652"
            fun occurrences(mark: String) = count("SELECT SUM((LENGTH(text_uthmani) - LENGTH(REPLACE(text_uthmani, '$mark', ''))) / LENGTH('$mark')) FROM ayah")
            val hasSign = driver.executeQuery(null, "SELECT text_uthmani LIKE '%$sign%' FROM ayah WHERE surah = 2 AND number = 5", { c ->
                c.next()
                QueryResult.Value(c.getLong(0)!!)
            }, 0).value
            listOf(
                occurrences(sign),
                count("SELECT COUNT(*) FROM ayah WHERE text_uthmani LIKE '%$sign%'"),
                occurrences(sukun),
                hasSign,
            )
        }
        assertEquals(
            listOf(3988L, 2240L, 37148L, 1L),
            listOf(signs, ayahs, sukuns, firstBaqarah),
            "quran.db stores its marks another way: raise QuranDb.OLDEST_STAND_IN to the version that brings the change, then update these counts",
        )
    }
}

package world.taqwa.app.quran

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import world.taqwa.app.feature.quran.computeJuzRows
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Exercises [QuranRepository] against the real bundled `quran.db` (Task 1's pipeline output)
 * rather than a fake, so a schema or data mistake in either the pipeline or the queries above
 * shows up here instead of only at run time on a device.
 *
 * This lives in `androidHostTest` (the module's JVM unit test source set, run by
 * `:shared:testAndroidHostTest`) because it needs the JDBC SQLite driver, which is JVM-only.
 */
class QuranRepositoryDbTest {

    private val repo = QuranRepository(driverFactory = { JdbcSqliteDriver("jdbc:sqlite:" + dbFile().absolutePath) }, io = Dispatchers.Unconfined)

    // The bundled file's own user_version must equal QuranDb.VERSION: both platform drivers open
    // the file at that version with no-op create/upgrade, so if the two ever drifted a stale file
    // would be stamped with the new version and never replaced. The pipeline asserts the pairing
    // only when the database is regenerated; this pins it on every test run.
    @Test fun bundledDatabaseCarriesTheVersionTheDriversOpenAt() {
        val driver = JdbcSqliteDriver("jdbc:sqlite:" + dbFile().absolutePath)
        val version = driver.executeQuery(null, "PRAGMA user_version", { cursor ->
            cursor.next()
            app.cash.sqldelight.db.QueryResult.Value(cursor.getLong(0))
        }, 0).value
        assertEquals(QuranDb.VERSION.toLong(), version)
    }

    // Tanzil's terms want its copyright notice in every file that carries a substantial part of its
    // text, and CC BY 3.0 wants the licence URI with every copy (docs/ATTRIBUTION.md). The file
    // carries two Tanzil texts, so it carries two notices, each exactly as its source file ends it:
    // the notice forbids changing it, and that includes the trailing spaces on some of its lines.
    @Test fun bundledDatabaseCarriesTanzilsNoticeForEachText() {
        val driver = JdbcSqliteDriver("jdbc:sqlite:" + dbFile().absolutePath)
        val tables = driver.executeQuery(null, "SELECT count(*) FROM sqlite_master WHERE type = 'table' AND name = 'notice'", { cursor ->
            cursor.next()
            app.cash.sqldelight.db.QueryResult.Value(cursor.getLong(0))
        }, 0).value
        assertEquals(1L, tables, "quran.db has no notice table")
        val rows = driver.executeQuery(null, "SELECT source, licence_url, text FROM notice ORDER BY source", { cursor ->
            val out = mutableListOf<Triple<String, String, String>>()
            while (cursor.next().value) out += Triple(cursor.getString(0)!!, cursor.getString(1)!!, cursor.getString(2)!!)
            app.cash.sqldelight.db.QueryResult.Value(out)
        }, 0).value
        assertEquals(listOf("tanzil-simple-clean", "tanzil-uthmani"), rows.map { it.first })
        val titles = mapOf(
            "tanzil-simple-clean" to "\n#  Tanzil Quran Text (Simple Clean, Version 1.1)\n",
            "tanzil-uthmani" to "\n#  Tanzil Quran Text (Uthmani, Version 1.1)\n",
        )
        for ((source, licenceUrl, text) in rows) {
            assertEquals("https://creativecommons.org/licenses/by/3.0/", licenceUrl, source)
            assertTrue(text.startsWith("# PLEASE DO NOT REMOVE OR CHANGE THIS COPYRIGHT BLOCK\n"), source)
            assertTrue(titles.getValue(source) in text, "$source carries another text's notice")
            assertTrue("\n#  License: Creative Commons Attribution 3.0\n" in text, source)
            assertTrue("\n#  - This copyright notice shall be included in all verbatim copies \n" in text, "$source lost its trailing spaces")
            assertTrue(text.endsWith("\n#  Please check updates at: http://tanzil.net/updates/\n#\n#====================================================================\n"), "$source is cut short")
        }
    }

    @Test fun hasEverySurahInOrder() = runTest {
        val s = repo.surahs()
        assertEquals(114, s.size)
        assertEquals("Al-Fatihah", s.first().nameLatin)
        assertTrue("Al-Faatiha" in s.first().aliases)
        assertEquals("Al-Mursalat", s[76].nameLatin)
        assertEquals(6, s.last().ayahCount)
    }

    @Test fun alBaqarahHas286AyahsAndKursiIsOnPage42() = runTest {
        val a = repo.ayahs(2)
        assertEquals(286, a.size)
        assertEquals(42, a.first { it.number == 255 }.page)
    }

    // Tanzil's own bytes since 1.5.1's marks hotfix: the silent-letter sign stays U+06DF, so the
    // drawing can tell it from a sounded sukun (HafsSpelling R1). 2:16's ٱشْتَرَوُا۟ carries one.
    @Test fun theSilentLetterSignIsKeptAsTanzilWritesIt() = runTest {
        val ayahs = repo.ayahs(2)
        assertTrue(ayahs.single { it.number == 16 }.text.split(' ')[2].endsWith("\u06DF"))
        assertEquals(396, ayahs.sumOf { a -> a.text.count { it == '\u06DF' } })
    }

    // What is read after each ayah, which the drawing of its last tanwin needs (HafsSpelling R4):
    // the next ayah within a surah, the next basmala's ب at a surah's end and before At-Tawbah,
    // nothing after An-Nas.
    @Test fun everyAyahKnowsWhatIsReadAfterIt() = runTest {
        for (surah in 1..114) {
            val ayahs = repo.ayahs(surah)
            ayahs.zipWithNext().forEach { (a, b) -> assertEquals(b.text, a.followedBy, "${a.surah}:${a.number}") }
            assertEquals(if (surah == 114) null else "\u0628", ayahs.last().followedBy, "end of surah $surah")
        }
        assertTrue(repo.ayahs(9).first().text.startsWith("\u0628"), "9:1 begins with the ب that stands in for it")
    }

    @Test fun searchHitsKnowWhatIsReadAfterThem() = runTest {
        val arabic = repo.searchArabic("الله", limit = 400)
        assertTrue(arabic.size > 100)
        for (hit in arabic) {
            val ayahs = repo.ayahs(hit.surah)
            assertEquals(ayahs.single { it.number == hit.ayah }.followedBy, hit.followedBy, "${hit.surah}:${hit.ayah}")
        }
        val translated = repo.searchTranslation("en.sahih", "Allah", limit = 400)
        assertTrue(translated.size > 100)
        for (hit in translated) {
            assertEquals(repo.ayahs(hit.surah).single { it.number == hit.ayah }.followedBy, hit.followedBy, "${hit.surah}:${hit.ayah}")
        }
        assertEquals("\u0628", repo.textAfter(1, 7))
        assertEquals(repo.ayahText(2, 256), repo.textAfter(2, 255))
        assertEquals(null, repo.textAfter(114, 6))
    }

    // What is read after a page: the next page's first basmala or text line, nothing after 604.
    @Test fun everyPageKnowsWhatIsReadAfterIt() = runTest {
        val basmala = repo.ayahText(1, 1)
        for (number in 1..603) {
            val next = repo.page(number + 1).lines.first { it.type != LineType.SURAH }
            val expected = if (next.type == LineType.BASMALA) basmala else next.text
            assertEquals(expected, repo.page(number).followedBy, "page $number")
        }
        assertEquals(null, repo.page(604).followedBy)
    }

    @Test fun elevenBundledTextsWithLicences() = runTest {
        val t = repo.translations()
        assertEquals(11, t.size)
        assertTrue(t.all { it.licence.isNotBlank() })
        assertEquals(TextKind.TRANSLITERATION, t.first { it.id == "en.transliteration" }.kind)
    }

    // Persian, Malay and Hindi each carry one whole translation, under the language code the reader
    // takes its direction and its voice from.
    @Test fun persianMalayAndHindiEachCarryAWholeTranslation() = runTest {
        val byId = repo.translations().associateBy { it.id }
        for ((id, language) in listOf("fa.khorramdel" to "fa", "ms.basmeih" to "ms", "hi.farooq" to "hi")) {
            val text = byId.getValue(id)
            assertEquals(language, text.language, id)
            assertEquals(TextKind.TRANSLATION, text.kind, id)
            assertEquals("https://tanzil.net/trans/$id", text.sourceUrl, id)
            assertEquals(6236, (1..114).sumOf { repo.translationTexts(id, it).size }, id)
        }
    }

    /** The one text the Malaysia rule hides and the stored-id guard refuses is the database's one transliteration. */
    @Test fun theOneTransliterationIsTheOneTheRuleNames() = runTest {
        assertEquals(listOf(QuranTransliteration.ID), repo.translations().filter { it.kind == TextKind.TRANSLITERATION }.map { it.id })
    }

    @Test fun saheehFatihaHasSevenLines() = runTest {
        assertEquals(7, repo.translationTexts("en.sahih", 1).size)
    }

    @Test fun pageOneIsFatihaWithHeaderAndSevenTextLines() = runTest {
        val p = repo.page(1)
        assertEquals(LineType.SURAH, p.lines.first().type)
        assertEquals(8, p.lines.size)
        assertEquals(7, p.lines.count { it.type == LineType.TEXT })
        assertEquals(1, p.firstSurah)
        assertEquals(1, p.juz)
    }

    @Test fun pageThreeHasFifteenLinesStartingAtBaqarah6() = runTest {
        val p = repo.page(3)
        assertEquals(15, p.lines.size)
        assertEquals(2 to 6, p.firstSurah to p.firstAyah)
        assertTrue(p.lines.all { it.type != LineType.TEXT || it.words.isNotEmpty() })
    }

    @Test fun lastPageEndsAnNas() = runTest {
        val p = repo.page(604)
        assertTrue(p.lines.last { it.type == LineType.TEXT }.endsSurah)
    }

    @Test fun pageOfMapsBothWays() = runTest {
        assertEquals(2, repo.pageOf(2, 1))
        assertEquals(604, repo.pageOf(114, 6))
    }

    @Test fun everyPageHasLinesAndEveryTextLineHasWords() = runTest {
        for (n in 1..604) {
            val page = repo.page(n)
            assertTrue(page.lines.isNotEmpty(), "page $n has no lines")
            for (line in page.lines) {
                if (line.type == LineType.TEXT) {
                    assertTrue(line.words.isNotEmpty(), "page $n line ${line.line} is TEXT with no words")
                }
            }
        }
    }

    @Test fun everySurahsAyahCountMatchesItsOwnAyahRows() = runTest {
        for (s in 1..114) {
            val surah = repo.surah(s)
            assertEquals(surah.ayahCount, repo.ayahs(s).size, "surah $s ayah count mismatch")
        }
    }

    @Test fun computedJuzRowsCoverAllThirtyJuzsEndingAtTheirKnownBoundaries() = runTest {
        val rows = computeJuzRows(repo.juzs(), repo.surahs())
        assertEquals(30, rows.size)
        val first = rows.first()
        assertEquals(2, first.endSurah.number)
        assertEquals(141, first.endAyah)
        val last = rows.last()
        assertEquals(114, last.endSurah.number)
        assertEquals(6, last.endAyah)
    }

    @Test fun arabicSearchFindsPrefixesAcrossHarakat() = runTest {
        val hits = repo.searchArabic("الرحمن", limit = 100)
        assertTrue(hits.any { it.surah == 1 && it.ayah == 1 }, "1:1 should be a hit")
        assertTrue(hits.any { it.surah == 1 && it.ayah == 3 })
        assertTrue(hits.all { it.translation == null })
        assertEquals(hits, hits.sortedWith(compareBy({ it.surah }, { it.ayah })))
    }

    @Test fun arabicSearchMatchesInsideAWordNotOnlyAtItsStart() = runTest {
        // Substring, not FTS prefix: the definite article in front of the word must not hide it.
        val hits = repo.searchArabic("رحمن", limit = 100)
        assertTrue(hits.any { it.surah == 1 && it.ayah == 1 }, "1:1 should be a hit")
    }

    @Test fun arabicSearchWithTwoTokensNeedsBoth() = runTest {
        val hits = repo.searchArabic("رب العالمين", limit = 100)
        assertTrue(hits.any { it.surah == 1 && it.ayah == 2 })
        assertTrue(hits.none { it.surah == 1 && it.ayah == 1 })
    }

    @Test fun arabicSearchNonsenseFindsNothingAndTheCapHolds() = runTest {
        assertEquals(emptyList(), repo.searchArabic("ذذذذ", limit = 100))
        assertEquals(5, repo.searchArabic("الله", limit = 5).size)
    }

    @Test fun translationSearchIsCaseInsensitiveAndCarriesBothTexts() = runTest {
        val hits = repo.searchTranslation("en.sahih", "MERCIFUL", limit = 100)
        assertTrue(hits.any { it.surah == 1 && it.ayah == 1 })
        val first = hits.first()
        assertTrue(first.translation!!.contains("Merciful"))
        assertTrue(first.arabic.isNotBlank())
    }

    @Test fun translationSearchFoldsNonAsciiCase() = runTest {
        // Turkish "İ" lower-cases to "i̇" in Kotlin; a plain lower-case query must still match.
        val upper = repo.searchTranslation("tr.diyanet", "ALLAH", limit = 100)
        val lower = repo.searchTranslation("tr.diyanet", "allah", limit = 100)
        assertEquals(upper.map { it.surah to it.ayah }, lower.map { it.surah to it.ayah })
        assertTrue(upper.isNotEmpty())
    }

    companion object {
        /**
         * The Gradle test working directory is the module directory (`shared/`), so the resource
         * lives at `src/commonMain/composeResources/files/quran.db` from there. Also tries the
         * project root in case the working directory is ever set differently, and fails with a
         * message naming both candidates rather than a bare "file not found" from JDBC.
         */
        fun dbFile(): File {
            val moduleRelative = File("src/commonMain/composeResources/files/quran.db")
            if (moduleRelative.exists()) return moduleRelative
            val rootRelative = File("shared/src/commonMain/composeResources/files/quran.db")
            if (rootRelative.exists()) return rootRelative
            error(
                "quran.db not found at either ${moduleRelative.absolutePath} or " +
                    "${rootRelative.absolutePath}. Run Task 1's pipeline to generate it.",
            )
        }
    }
}

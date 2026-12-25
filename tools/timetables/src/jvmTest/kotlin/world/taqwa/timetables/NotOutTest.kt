package world.taqwa.timetables

import kotlinx.datetime.LocalDate
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * `site/not-out.tsv` (ruling R341): what an authority's website did not have yet on the day somebody looked, kept by
 * hand. A waiting page says a line only where it is about a timetable the city waits for and the month it waits for, and
 * for 35 days; the run says when a line has had its day.
 */
class NotOutTest {
    private val official = TestPaths.repoRoot.resolve("tools/timetables/official")

    private fun file(vararg rows: String): File = File.createTempFile("not-out", ".tsv").apply {
        writeText("# entry\tperiod\tlooked\twhere\n\n" + rows.joinToString("\n") + "\n")
    }

    private fun line(period: String = "2027", looked: String = "2026-12-25", entry: String = "be.emb") =
        NotOut.load(file("$entry\t$period\t$looked\tseen")).single()

    private val jan1 = LocalDate(2027, 1, 1)
    private val to2026 = Checked.parse(listOf("2026-01-01..2026-12-31"))

    /** A gap from 1 January 2027 that [entry] leaves, checked at the place on [checked]. */
    private fun gap(entry: String = "be.emb", checked: Checked = to2026) =
        Gap(listOf(Lacking("tr.diyanet.europe", to2026), Lacking(entry, checked)), jan1, LocalDate(2026, 12, 31), LocalDate(2026, 12, 31))

    @Test fun aLineIsATimetableAPeriodAndTheDaySomebodyLooked() {
        val lines = NotOut.load(file("be.emb\t2027\t2026-12-25\tits page links 2025 and 2026", "jo.awqaf\t2027-02\t2027-01-20\t"))
        assertEquals(listOf("be.emb", "jo.awqaf"), lines.map { it.entry })
        assertEquals(listOf(LocalDate(2026, 12, 25), LocalDate(2027, 1, 20)), lines.map { it.looked })
        assertEquals(LocalDate(2027, 1, 1)..LocalDate(2027, 12, 31), lines[0].days)
        assertEquals(LocalDate(2027, 2, 1)..LocalDate(2027, 2, 28), lines[1].days)
        assertEquals(listOf(null, 2), lines.map { it.month })
    }

    @Test fun aFileThatIsNotThereSaysNothing() {
        assertEquals(emptyList(), NotOut.load(File("/nowhere/not-out.tsv")))
    }

    @Test fun everyProblemIsReportedAtOnce() {
        val error = assertFailsWith<NotOutError> {
            NotOut.load(
                file(
                    "be.nobody\t2027\t2026-12-25\t", // line 3
                    "be.cautious\t2027\t2026-12-25\t",
                    "be.emb\tnext year\t2026-12-25\t",
                    "be.emb\t2027-13\t2026-12-25\t",
                    "be.emb\t2027\tyesterday\t",
                ),
            )
        }
        val message = error.message!!
        for (problem in listOf(
            "line 3: unknown timetable be.nobody",
            "line 4: be.cautious combines several timetables; name the one that was not out",
            "line 5: period 'next year' is not a year (2027) or a month (2027-02)",
            "line 6: period '2027-13' is not a year (2027) or a month (2027-02)",
            "line 7: looked 'yesterday' is not a date (YYYY-MM-DD)",
        )) assertTrue(problem in message, "$problem\n$message")
    }

    @Test fun aLineIsShownForThirtyFiveDays() {
        assertTrue(line().shownOn(gap(), jan1, LocalDate(2026, 12, 25)))
        assertTrue(line().shownOn(gap(), jan1, LocalDate(2027, 1, 29)))
        assertFalse(line().shownOn(gap(), jan1, LocalDate(2027, 1, 30)))
        assertFalse(line().shownOn(gap(), jan1, LocalDate(2026, 12, 24)), "looked after today")
    }

    @Test fun aLineIsShownOnlyForATimetableTheCityWaitsForInTheMonthItWaitsFor() {
        val today = LocalDate(2027, 1, 5)
        assertFalse(line().shownOn(gap("no.irn"), jan1, today))
        assertTrue(line("2027-01").shownOn(gap(), jan1, today))
        assertFalse(line("2027-02").shownOn(gap(), jan1, today))
        assertFalse(line("2026").shownOn(gap(), jan1, today))
    }

    @Test fun aLineTheStampContradictsIsNotShown() {
        // The table is out after all: a day of 2027 is checked at the place, though not the whole of January.
        val read = Checked.parse(listOf("2026-01-01..2026-12-31", "2027-01-10..2027-12-31"))
        assertFalse(line().shownOn(gap(checked = read), jan1, LocalDate(2027, 1, 12)))
    }

    @Test fun aLineThatHasHadItsDayGetsOneNoticeWhetherOrNotACityWaits() {
        val none = emptyMap<String, Stamp>()
        fun stale(line: NotOut, today: LocalDate, stamps: Map<String, Stamp> = none) = NotOut.stale(listOf(line), stamps, today)
        val notice = "::notice::site/not-out.tsv: be.emb 2027 was last looked at on 25 Dec 2026: look again, or take the line out"
        assertEquals(emptyList(), stale(line(), LocalDate(2027, 1, 29)))
        assertEquals(listOf(notice), stale(line(), LocalDate(2027, 1, 30)))
        // Its period is over.
        assertEquals(1, stale(line("2027-01", "2027-01-20"), LocalDate(2027, 2, 1)).size)
        // Its table is read in somewhere: a stamp of its own, or a cautious place's rows of it.
        val lupt = Stamp.load(official.resolve("stamps")).getValue("gb.london.lupt")
        val london = line("2026", "2026-12-25", "gb.london.lupt")
        assertEquals(1, stale(london, LocalDate(2026, 12, 26), mapOf(lupt.entry to lupt)).size)
        val cautious = Stamp(
            linkedMapOf(
                "entry" to "be.cautious", "class" to "C", "broken" to 0L, "places" to 1L, "placeDays" to 1L, "first" to "2027-01-01", "last" to "2027-01-31",
                "events" to emptyMap<String, Any?>(),
                "members" to mapOf("be.emb" to mapOf("points" to mapOf("50.85,4.35" to listOf("2027-01-01..2027-01-31")))),
            ),
        )
        assertEquals(1, stale(line(), LocalDate(2026, 12, 26), mapOf("be.cautious" to cautious)).size)
    }

    @Test fun theRepositorysOwnLinesLoad() {
        val lines = NotOut.load(TestPaths.repoRoot.resolve("site/not-out.tsv"))
        // Habous publishes month by month and December 2026 is out: never a line (the trap of ruling R341).
        assertTrue(lines.none { it.entry == "ma.habous" && LocalDate(2026, 12, 1) in it.days })
    }
}

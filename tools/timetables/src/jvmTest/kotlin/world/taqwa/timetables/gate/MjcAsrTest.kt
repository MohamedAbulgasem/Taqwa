package world.taqwa.timetables.gate

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import world.taqwa.app.prayer.engine.DayPipeline
import world.taqwa.app.prayer.engine.day.Ends
import world.taqwa.app.prayer.engine.method.onDay
import world.taqwa.timetables.TestPaths
import java.io.File
import kotlin.math.ceil
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Rulings R161 and R331: the MJC's months as they were read, from the archive (`-Pofficial`) like the gate's own rows.
 * za.mjc's Standard Asr is never before the MJC's printed Asr on any day of the pinned November 2026, nor of either
 * read of its December 2026: the cloud monitor's evening read of 1 Dec 2026, pinned at the landing, and the Lead's
 * hand read at the month's turn (the night of 30 November), kept as a manual capture. The MJC's page computes its month
 * when it is read, and the two Decembers differ in Asr alone. And from 1 January 2027 its Asr margin covers what the
 * MJC's October to December 2026 ask, carried forward on their line (R161's method): each day's need is the Fitter's
 * bound (`O − 60 − x`), December's the larger of its two reads' on each date, the line is fitted on every day of the
 * three months that the probe answers, as the Fitter fits, and the margin a January day asks is the line's need that
 * day, plus R161's ±35 s of rounding scatter about it, plus the Fitter's 1 s and the Conventions' 5 s. Without the
 * archive (CI) nothing is read and the tests pass; with it, a file not held fails. Failures name dates and seconds
 * only, never a printed time (R69).
 */
class MjcAsrTest {

    private val roots: OfficialRoots by lazy {
        val official = File(System.getProperty("taqwa.official") ?: error("taqwa.official not set"))
        OfficialRoots(official, TestPaths.repoRoot.resolve("tools/timetables/official"))
    }

    private fun setUp(path: String, note: String): Pair<GateRow, Gate.Setup> {
        val row = GateManifest.parse("MjcAsrTest", rowFor(path, note)).rows.single()
        val problems = mutableListOf<String>()
        val setup = Gate.setUp(row, roots, null, problems) ?: fail(problems.joinToString("\n"))
        return row to setup
    }

    /** The dates of [path]'s days on which za.mjc's Standard Asr is before the MJC's printed one, or null without the archive. */
    private fun earlyDays(path: String, note: String, days: Int): List<LocalDate>? {
        val (row, setup) = setUp(path, note)
        val table = setup.table ?: return null
        val asr = row.columns.indexOfFirst { Event.ASR_STANDARD in it }
        assertTrue(table.days.size >= days, "$note holds ${table.days.size} days")
        return table.days.filter { official ->
            val minutes = official.minutes[asr] ?: fail("${official.date}: no printed Asr")
            val printed = Gate.officialInstant(official.date, minutes, Event.ASR_STANDARD, setup.clock, setup.zone)
            val day = Ends.withNextDay(
                DayPipeline.unended(setup.resolution, official.date, setup.zone),
                DayPipeline.unended(setup.resolution, official.date.plus(1, DateTimeUnit.DAY), setup.zone),
            )
            val shown = Gate.shown(day, Event.ASR_STANDARD, setup.entry.school) ?: fail("${official.date}: no Asr shown")
            shown < printed
        }.map { it.date }
    }

    /**
     * Each day's bound `O − 60 − x` of [path] (the Fitter's, x the model's own Asr to the second), by date, with the
     * setup it was read with; null without the archive. A day the probe gives no answer for is skipped, as the Fitter
     * skips it.
     */
    private fun bounds(path: String, note: String): Pair<Map<LocalDate, Long>, Gate.Setup>? {
        val (row, setup) = setUp(path, note)
        val table = setup.table ?: return null
        val asr = row.columns.indexOfFirst { Event.ASR_STANDARD in it }
        val probe = Fitter.Probe(setup, setup.resolution.method ?: fail("za.mjc has no method"))
        val bounds = mutableMapOf<LocalDate, Long>()
        for (official in table.days) {
            val at = probe.x(official.date, Event.ASR_STANDARD) as? Fitter.Probe.Answer.At ?: continue
            val minutes = official.minutes[asr] ?: fail("${official.date}: no printed Asr")
            val printed = Gate.officialInstant(official.date, minutes, Event.ASR_STANDARD, setup.clock, setup.zone)
            bounds[official.date] = printed.epochSeconds - 60 - at.seconds
        }
        return bounds to setup
    }

    @Test
    fun `za mjc's standard asr is never before the MJC's printed asr on any day of its November 2026`() {
        val early = earlyDays(NOVEMBER, "MJC November 2026", 30) ?: return
        if (early.isNotEmpty()) fail("za.mjc's Standard Asr is before the MJC's printed Asr on ${early.joinToString()}")
    }

    @Test
    fun `za mjc's standard asr is never before the MJC's printed asr on any day of either read of its December 2026`() {
        for ((path, note) in listOf(DECEMBER to "MJC December 2026 cloud read", DECEMBER_HAND to "MJC December 2026 hand read")) {
            val early = earlyDays(path, note, 31) ?: return
            if (early.isNotEmpty()) fail("$note: za.mjc's Standard Asr is before the MJC's printed Asr on ${early.joinToString()}")
        }
    }

    @Test
    fun `from 1 January 2027 za mjc's asr margin covers the MJC's October to December 2026 line`() {
        val (october, setup) = bounds(OCTOBER, "MJC October 2026") ?: return
        val (november, _) = bounds(NOVEMBER, "MJC November 2026") ?: return
        val (cloud, _) = bounds(DECEMBER, "MJC December 2026 cloud read") ?: return
        val (hand, _) = bounds(DECEMBER_HAND, "MJC December 2026 hand read") ?: return
        // December's bound on each date is the larger of its two reads'.
        val december = (cloud.keys + hand.keys).associateWith { date -> maxOf(cloud[date] ?: Long.MIN_VALUE, hand[date] ?: Long.MIN_VALUE) }
        val bounds = (october + november + december).map { (date, bound) -> date.toEpochDays() to bound }
        assertTrue(bounds.size >= 80, "October to December 2026 give ${bounds.size} days a bound")
        val mx = bounds.sumOf { it.first.toDouble() } / bounds.size
        val my = bounds.sumOf { it.second.toDouble() } / bounds.size
        val slope = bounds.sumOf { (x, y) -> (x - mx) * (y - my) } / bounds.sumOf { (x, _) -> (x - mx) * (x - mx) }
        val method = setup.resolution.method ?: fail("za.mjc has no method")
        val short = mutableListOf<String>()
        var date = LocalDate(2027, 1, 1)
        while (date <= LocalDate(2027, 1, 31)) {
            val line = my + slope * (date.toEpochDays().toDouble() - mx)
            val asks = ceil(line).toInt() + SCATTER + 1 + Fitter.SAFETY
            val margin = method.onDay(setup.resolution.point, date, setup.zone).margins.asr
            if (margin < asks) short += "$date (margin $margin s, asks $asks s)"
            date = date.plus(1, DateTimeUnit.DAY)
        }
        if (short.isNotEmpty()) fail("za.mjc's Asr margin is short of the MJC's October to December 2026 line on ${short.joinToString()}")
    }

    private companion object {
        /** R161's rounding scatter about the line of the MJC's daily needs, in seconds. */
        const val SCATTER = 35
        const val OCTOBER = "archive/tables/monitor/za-mjc/cape-town-2026-10.txt"
        const val NOVEMBER = "archive/tables/pinned/za-mjc/2026-11-01/cape-town-2026-11.txt"
        /** The cloud monitor's evening read of 1 Dec 2026, pinned at the landing (`prove --date 2026-12-01 --only za-mjc`). */
        const val DECEMBER = "archive/tables/pinned/za-mjc/2026-12-01/cape-town-2026-12.txt"
        /** The Lead's hand read at the month's turn (the night of 30 November), kept as a manual capture. */
        const val DECEMBER_HAND = "archive/tables/manual/za-mjc/2026-11-30/cape-town-2026-12.txt"

        /** The row `prove` adds for a capture: za.mjc at its own unit, the MJC's columns as its other months. */
        fun rowFor(path: String, note: String) = listOf(
            "path\tentry\tlat\tlon\tzone\tcolumns\tformat\tschool\tsplit\tnote\tmember",
            "$path\tza.mjc/za.mjc\t\t\tAfrica/Johannesburg\tF+E S D A M I\tdaily\tstandard\ttest\t$note",
        ).joinToString("\n")
    }
}

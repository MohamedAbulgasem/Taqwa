package world.taqwa.timetables

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import world.taqwa.app.prayer.engine.registry.Registry
import java.io.File

class NotOutError(problems: List<String>) :
    IllegalStateException("The list of timetables not out yet has ${problems.size} problem(s):\n" + problems.joinToString("\n") { "  - $it" })

/**
 * One line of `site/not-out.tsv` (ruling R341): on [looked], somebody saw that [entry]'s timetable for [period] was not
 * on the authority's own website. [days] are the period's, and [month] its month, null for a year. The page of a city
 * waiting for that timetable says it, with the date; nothing else is ever read from it, and no page waits for a line.
 */
data class NotOut(val entry: String, val period: String, val looked: LocalDate, val days: ClosedRange<LocalDate>, val month: Int?) {

    /**
     * Whether a city with [gap] says this on [today], its current month beginning on [month]: the timetable is one the
     * month waits for, the month is in the period, the look is no older than [FRESH_DAYS], and no day of the period is
     * checked at the place (the table is out then, whatever the line says).
     */
    fun shownOn(gap: Gap, month: LocalDate, today: LocalDate): Boolean {
        val lacking = gap.timetables.firstOrNull { it.timetable == entry } ?: return false
        return month in days && looked.daysUntil(today) in 0..FRESH_DAYS && lacking.checked.daysIn(days.start, days.endInclusive) == 0
    }

    companion object {
        /** For how many days after the look the page says it. */
        const val FRESH_DAYS = 35

        private val PERIOD = Regex("""(\d{4})(?:-(0[1-9]|1[0-2]))?""")

        /** Every line of [file], or none where it is absent; every problem is reported together. */
        fun load(file: File): List<NotOut> {
            if (!file.isFile) return emptyList()
            val problems = mutableListOf<String>()
            val lines = file.readLines().withIndex().filter { (_, line) -> line.isNotBlank() && !line.startsWith("#") }.mapNotNull { (index, line) ->
                val where = "line ${index + 1}"
                val (entry, period, lookedText) = line.split('\t').map { it.trim() } + List(3) { "" }
                val known = Registry.byId(entry)
                if (known == null) problems += "$where: unknown timetable $entry"
                else if (known.method == null) problems += "$where: $entry combines several timetables; name the one that was not out"
                val dates = PERIOD.matchEntire(period)?.destructured
                if (dates == null) problems += "$where: period '$period' is not a year (2027) or a month (2027-02)"
                val looked = LocalDate.Formats.ISO.parseOrNull(lookedText)
                if (looked == null) problems += "$where: looked '$lookedText' is not a date (YYYY-MM-DD)"
                if (dates == null || looked == null) return@mapNotNull null
                val (year, month) = dates
                val first = LocalDate(year.toInt(), month.toIntOrNull() ?: 1, 1)
                val next = first.plus(1, if (month.isEmpty()) DateTimeUnit.YEAR else DateTimeUnit.MONTH)
                NotOut(entry, period, looked, first..next.minus(1, DateTimeUnit.DAY), month.toIntOrNull())
            }
            if (problems.isNotEmpty()) throw NotOutError(problems)
            return lines
        }

        /**
         * A notice for each line that has had its day, whether or not a city waits: the look is older than [FRESH_DAYS],
         * the period is over, or a day of it is checked somewhere, so the table is out.
         */
        fun stale(lines: List<NotOut>, stamps: Map<String, Stamp>, today: LocalDate): List<String> = lines.filter { line ->
            fun Checked.reads() = daysIn(line.days.start, line.days.endInclusive) > 0
            line.looked.daysUntil(today) > FRESH_DAYS || line.days.endInclusive < today ||
                stamps[line.entry]?.checked?.reads() == true || stamps.values.any { stamp -> stamp.memberPoints(line.entry).values.any { it.reads() } }
        }.map {
            "::notice::site/not-out.tsv: ${it.entry} ${it.period} was last looked at on ${Proven.day(it.looked)}: look again, or take the line out"
        }
    }
}

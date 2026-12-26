package world.taqwa.timetables

import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import java.io.File
import java.util.Locale
import kotlin.math.abs

class FirstDayError(problems: List<String>) :
    IllegalStateException("The list of Ramadan's first days has ${problems.size} problem(s):\n" + problems.joinToString("\n") { "  - $it" })

/**
 * One line of `site/ramadan-first-day.tsv`: [country]'s Ramadan began, or begins, on [first], written down on [noted].
 * Its cities' Ramadan pages count their days from there as soon as the line is in the list, and so do the Hijri dates on the
 * cities' own pages ([HijriDates]), also where a city has no Ramadan page: a line that no Ramadan page counts from is still in
 * use, and stays. [noted] is only what the Ramadan pages say of it. [eid] is the first of Shawwal there, once it is known: the
 * cities' own pages count no thirtieth of Ramadan then, and the Ramadan pages stay as they are. No time is read from here and
 * none moves.
 */
data class FirstDay(val country: String, val first: LocalDate, val noted: LocalDate, val eid: LocalDate? = null) {

    /** The Hijri year of that Ramadan: the one expected to begin nearest to [first]. */
    val year: Int get() = nearest(first)

    companion object {
        /** How far from the expected day a first day may be: a new moon is seen a day or two apart, and a slip of the pen is weeks off. */
        const val MOST_DAYS = 2

        /** How many days after the first day Eid may be: the days a month has. */
        private val MONTH = 29..RamadanPages.DAYS

        private val COUNTRIES = Locale.getISOCountries().toSet()

        private fun nearest(date: LocalDate): Int =
            (RamadanPages.FIRST_YEAR..RamadanPages.FIRST_YEAR + 60).minBy { abs(RamadanPages.expectedFirst(it).daysUntil(date)) }

        /** Every line of [file], or none where it is absent; every problem is reported together. */
        fun load(file: File): List<FirstDay> {
            if (!file.isFile) return emptyList()
            val problems = mutableListOf<String>()
            val seen = mutableSetOf<Pair<String, Int>>()
            val lines = file.readLines().withIndex().filter { (_, line) -> line.isNotBlank() && !line.startsWith("#") }.mapNotNull { (index, line) ->
                val where = "line ${index + 1}"
                val (country, firstText, notedText, who, eidText) = line.split('\t').map { it.trim() } + List(5) { "" }
                if (country !in COUNTRIES) problems += "$where: '$country' is not a country's two letters (GB)"
                val first = LocalDate.Formats.ISO.parseOrNull(firstText)
                if (first == null) problems += "$where: first day '$firstText' is not a date (YYYY-MM-DD)"
                val noted = LocalDate.Formats.ISO.parseOrNull(notedText)
                if (noted == null) problems += "$where: noted '$notedText' is not a date (YYYY-MM-DD)"
                // A field too early it would be taken for a name, and Eid would not count.
                if (LocalDate.Formats.ISO.parseOrNull(who) != null) problems += "$where: '$who' stands where the line says who announced it: Eid is the field after that"
                val eid = LocalDate.Formats.ISO.parseOrNull(eidText)
                if (eid == null && eidText.isNotEmpty()) problems += "$where: Eid '$eidText' is not a date (YYYY-MM-DD)"
                if (first == null || noted == null) return@mapNotNull null
                if (eid != null && first.daysUntil(eid) !in MONTH) {
                    problems += "$where: Eid on $eid is ${first.daysUntil(eid)} days after the first day $first, and the month has ${MONTH.first} or ${MONTH.last}"
                }
                val day = FirstDay(country, first, noted, eid)
                if (abs(RamadanPages.expectedFirst(day.year).daysUntil(first)) > MOST_DAYS) {
                    problems += "$where: $first is more than $MOST_DAYS days from the day any Ramadan is expected to begin"
                } else if (!seen.add(country to day.year)) {
                    problems += "$where: $country has two first days for Ramadan ${day.year}"
                }
                day
            }
            if (problems.isNotEmpty()) throw FirstDayError(problems)
            return lines
        }
    }
}

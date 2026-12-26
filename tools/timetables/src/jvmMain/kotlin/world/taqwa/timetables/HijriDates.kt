package world.taqwa.timetables

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus
import world.taqwa.app.hijri.HijriDate
import world.taqwa.app.hijri.TabularHijriCalendar

/**
 * The Hijri date a city's own page gives a day (spec §13.3): the calendar's, the one the app counts by, but around a Ramadan
 * whose first day was noted for the city's country (`site/ramadan-first-day.tsv`) it is counted from that day, as the
 * city's Ramadan page counts it. It is a label alone: no time is worked out from it.
 */
class HijriDates(private val firstDays: List<FirstDay>) {

    fun on(country: String, date: LocalDate): HijriDate {
        val note = firstDays.filter { it.country == country && date >= from(it) }.maxByOrNull { it.first }
        return if (note == null) TabularHijriCalendar.fromGregorian(date) else counted(note, date)
    }

    private fun expected(note: FirstDay) = RamadanPages.expectedFirst(note.year)

    /** The first day a note reaches: the earliest any first day may be. */
    private fun from(note: FirstDay) = expected(note).plus(-FirstDay.MOST_DAYS, DateTimeUnit.DAY)

    /**
     * [date] counted from [note]'s first day. The eve is the 29th of Sha'ban, or the 30th where the month began later than
     * expected; with the calendar's own first day it is the calendar's. Ramadan ends on the eve of the Eid noted, and has the
     * thirty days its page has where none is. Each month after it begins with the calendar's own as soon as the one before has
     * 29 or 30 days, and from then on the date is the calendar's again. A day late, that is Eid itself after 29 days; after
     * thirty, Dhu al-Qi'dah has 29 days for the calendar's 30 and it is 1 Dhu al-Hijjah. A day early, Shawwal has a thirtieth
     * day and it is 1 Dhu al-Qi'dah. So no date is left out or stands twice, and no month has 28 days.
     */
    private fun counted(note: FirstDay, date: LocalDate): HijriDate {
        val expected = expected(note)
        if (date < note.first) {
            if (note.first == expected) return TabularHijriCalendar.fromGregorian(date)
            val eve = if (note.first > expected) 30 else 29
            return HijriDate(note.year, SHABAN, eve + 1 - date.daysUntil(note.first))
        }
        var month = expected
        var first = note.first
        var next = note.eid ?: first.plus(RamadanPages.DAYS, DateTimeUnit.DAY)
        while (date >= next) {
            month = monthAfter(month)
            first = next
            if (first == month) return TabularHijriCalendar.fromGregorian(date)
            next = monthAfter(month).coerceIn(first.plus(29, DateTimeUnit.DAY), first.plus(30, DateTimeUnit.DAY))
        }
        return TabularHijriCalendar.fromGregorian(month).copy(day = first.daysUntil(date) + 1)
    }

    /** The first day of the calendar's month after the one that begins on [first]. */
    private fun monthAfter(first: LocalDate): LocalDate =
        listOf(29, 30).map { first.plus(it, DateTimeUnit.DAY) }.first { TabularHijriCalendar.fromGregorian(it).day == 1 }

    private companion object {
        const val SHABAN = 8
    }
}

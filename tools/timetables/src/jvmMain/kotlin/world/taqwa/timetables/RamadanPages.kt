package world.taqwa.timetables

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import world.taqwa.app.domain.Prayer
import world.taqwa.app.hijri.TabularHijriCalendar
import world.taqwa.app.prayer.PrayerTimesEngine
import world.taqwa.app.prayer.engine.EngineDay
import world.taqwa.app.prayer.engine.day.DayComputer
import world.taqwa.app.prayer.engine.method.IshaRule
import world.taqwa.app.prayer.engine.registry.EntryClass
import world.taqwa.app.prayer.engine.registry.Registry
import world.taqwa.app.prayer.engine.registry.Resolution
import world.taqwa.app.prayer.engine.registry.TimedEvent
import world.taqwa.app.ramadan.sheet.CrescentSheet
import world.taqwa.app.ramadan.sheet.GetTaqwaCode
import kotlin.time.Instant

/**
 * The Ramadan part of the document (spec §13): a page for every city whose thirty days, from the first of the month as
 * its country counts it, are all checked days of its timetable; a page that says it waits, for a city that had one and
 * whose next Ramadan is not checked yet; and the drawing the pages share, with the code in the printed sheet's foot, from
 * the app's one home for each ([CrescentSheet], [GetTaqwaCode]).
 *
 * The times are [Timetable.day]'s, as on the city's own page, but where the engine's calendar has a day of it outside Ramadan
 * ([evening]). A day's number is only its place in the month: another first day changes the numbers and takes a day off one end
 * and puts one on the other.
 */
class RamadanPages(
    private val strings: AppStrings,
    private val stamps: Map<String, Stamp>,
    private val timetable: Timetable,
    private val ruled: Map<String, Map<TimedEvent, Int>>,
    private val firstDays: List<FirstDay> = emptyList(),
) {
    /** The day the fast ends: the imsak its authority prints, or the end of eating. */
    data class Stop(val at: Instant, val printed: Boolean)

    /** One year's month at one city: the day its country begins on, and the note that says so where there is one. */
    private data class Month(val year: Int, val first: LocalDate, val announced: FirstDay?) {
        val dates: List<LocalDate> = (0 until DAYS).map { first.plus(it, DateTimeUnit.DAY) }
        val range: ClosedRange<LocalDate> get() = dates.first()..dates.last()

        /** Whether its thirtieth day is past on [today], the city's own: nothing of it is still to come (spec §13.7). */
        fun over(today: LocalDate): Boolean = today > dates.last()
    }

    /** [cities] are those with a page of their own, with times or waiting for them: a Ramadan page stands under it. */
    fun build(cities: List<City>, now: Instant): Map<String, Any?> {
        val shown = mutableListOf<Map<String, Any?>>()
        val after = mutableListOf<Map<String, Any?>>()
        val without = mutableListOf<Map<String, Any?>>()
        for (city in cities) {
            val today = timetable.localToday(city, now)
            val month = current(city.countryCode, today)
            val missing = missing(city, month)
            when {
                missing == null -> shown += shown(city, month, today)
                // It had its page: its thirty days of the Ramadan before this one were checked, and still are.
                month.year > FIRST_YEAR && missing(city, month(city.countryCode, month.year - 1)) == null -> after += after(city, month, today)
                else -> without += linkedMapOf("slug" to city.slug, "year" to month.year, "over" to month.over(today), "reason" to missing)
            }
        }
        return linkedMapOf("sheet" to SHEET, "cities" to shown, "after" to after, "without" to without)
    }

    /** A note counts as soon as it is in the list: on the evening it is written, the day may not have come at the city yet. */
    private fun month(country: String, year: Int): Month {
        val announced = firstDays.firstOrNull { it.country == country && it.year == year }
        return Month(year, announced?.first ?: expectedFirst(year), announced)
    }

    /** The Ramadan a page shows on [today]: the first whose Eid, at its latest, is less than [AFTER_EID] days ago. */
    private fun current(country: String, today: LocalDate): Month =
        generateSequence(FIRST_YEAR) { it + 1 }.map { month(country, it) }
            .first { today < it.first.plus(DAYS + AFTER_EID, DateTimeUnit.DAY) }

    /**
     * What keeps [month] from being shown, or null where every one of its days is checked: the proven rule, asked for those
     * days; and an imsak its authority prints in Ramadan, where the engine does not have it yet ([IMSAK_IN_RAMADAN]).
     */
    private fun missing(city: City, month: Month): String? {
        val place = PrayerTimesEngine.placeOf(timetable.location(city))
        val source = source(city, month)
        return when (val verdict = Proven.verdict(source, place, stamps, listOf(month.range), ruled)) {
            is Verdict.Published -> source.entry.id.takeIf { it in IMSAK_IN_RAMADAN && source.method?.imsakMinutesBeforeFajr == null }
                ?.let { "the imsak $it prints in Ramadan is not in this engine (ruling R332)" }
            is Verdict.Held -> verdict.gap?.let { "${it.timetables.joinToString { lacking -> lacking.timetable }}, first unchecked day ${Proven.day(it.first)}" }
                ?: verdict.reason
        }
    }

    private fun source(city: City, month: Month): Resolution = timetable.source(city, month.first).effective

    private fun shown(city: City, month: Month, today: LocalDate): Map<String, Any?> {
        val source = timetable.source(city, month.first)
        val effective = source.effective
        val days = month.dates.map { evening(timetable, city, it) }
        val stops = days.map { stop(it.imsak, it.endOfEating) }
        return linkedMapOf(
            "slug" to city.slug,
            "country" to city.countryCode,
            "timeZone" to city.timeZone,
            "languages" to city.languages,
            "method" to source.effectiveEntry.id,
            "entryClass" to (effective.checkedClass ?: effective.entryClass).name,
            "republisher" to effective.entry.republisher,
            "partlyRepublisher" to effective.partlyRepublisher,
            "year" to month.year,
            "first" to month.first.toString(),
            "announced" to month.announced?.let { linkedMapOf("first" to it.first.toString(), "noted" to it.noted.toString()) },
            "today" to today.toString(),
            // Only where every day of the month has a printed imsak may a page call its column by that name.
            "printedImsak" to stops.all { it.printed },
            "days" to days.zip(stops) { day, stop ->
                linkedMapOf(
                    "date" to day.date.toString(),
                    "friday" to day.friday,
                    "offset" to day.utcOffsetSeconds,
                    "epochs" to Prayer.entries.map { day.times.getValue(it).epochSeconds },
                    "asrOther" to day.asrOther.epochSeconds,
                    "endOfEating" to day.endOfEating.epochSeconds,
                    "imsak" to day.imsak?.epochSeconds,
                    "stop" to if (stop.printed) "imsak" else "endOfEating",
                    "setByRule" to day.setByRule.map { it.ordinal }.sorted(),
                )
            },
            "pages" to city.languages.associateWith { page(city, month, today, it, days, source) },
        )
    }

    private fun page(city: City, month: Month, today: LocalDate, language: String, days: List<TimetableDay>, source: EngineDay): Map<String, Any?> {
        val effective = source.effective
        val f = Formats(language, city.countryCode)
        val zone = TimeZone.of(city.timeZone)
        val authority = strings.timetable(language, effective.entry).orEmpty()
        val cautious = effective.entryClass == EntryClass.C
        fun clock(instant: Instant) = instant.toLocalDateTime(zone).let { f.clock(it.hour, it.minute) }
        return heading(city, month, language) + linkedMapOf(
            "range" to f.dateRange(month.dates.first(), month.dates.last()),
            "firstDay" to f.longDate(month.first),
            "noted" to month.announced?.let { f.longDate(it.noted) },
            "today" to f.longDate(today),
            "method" to strings.timetable(language, source.effectiveEntry),
            // The school of the Asr shown, where the engine does not know which one the place follows: a page made to be passed on
            // says which it has, as the app's sheet does.
            "asrSchool" to if (source.effectiveEntry.schoolKnown) null else strings.school(language, source.school),
            "members" to effective.members.map { strings.get(language, it.nameKey) },
            "prayers" to Prayer.entries.map { strings.prayer(language, it) },
            "strings" to linkedMapOf(
                "whoseTitle" to if (cautious) strings.get(language, "timetable_cautious") else strings.format(language, "prayer_whose_checked_title", authority),
                "notAffiliated" to if (cautious) "" else strings.format(language, "about_not_affiliated", authority),
                "setByRule" to strings.get(language, "prayer_set_by_rule"),
            ),
            "days" to days.mapIndexed { i, day ->
                linkedMapOf(
                    "n" to f.digits(i + 1),
                    "short" to f.shortDay(day.date),
                    "date" to f.longDate(day.date),
                    "times" to Prayer.entries.map { clock(day.times.getValue(it)) },
                    "asrOther" to clock(day.asrOther),
                    "endOfEating" to clock(day.endOfEating),
                    "imsak" to day.imsak?.let(::clock),
                )
            },
        )
    }

    /** The page of a city between two Ramadans: its name and the year it waits for, and no day. */
    private fun after(city: City, month: Month, today: LocalDate): Map<String, Any?> = linkedMapOf(
        "slug" to city.slug,
        "country" to city.countryCode,
        "languages" to city.languages,
        "year" to month.year,
        "over" to month.over(today),
        "entryClass" to source(city, month).let { it.checkedClass ?: it.entryClass }.name,
        "pages" to city.languages.associateWith { heading(city, month, it) },
    )

    private fun heading(city: City, month: Month, language: String): Map<String, Any?> {
        val f = Formats(language, city.countryCode)
        return linkedMapOf(
            "locale" to f.locale.toLanguageTag(),
            "digits" to f.digitSet(),
            "city" to city.name(language),
            "country" to f.countryName(city.countryCode),
            "ramadan" to f.hijriMonth(RAMADAN),
            "year" to f.digits(month.year),
        )
    }

    companion object {
        /** The first Ramadan the site has a page for: no address stood before it. */
        const val FIRST_YEAR = 1448

        /** The most days the month has. The thirtieth is shown and says that it may not come. */
        const val DAYS = 30

        /** From this many days after Eid the page is the next Ramadan's. */
        const val AFTER_EID = 4

        /**
         * The timetables whose authority prints an imsak in its Ramadan table alone, and which an engine from before ruling
         * R332 has none for. Such an engine's page would show the end of eating under the plain phrase, some twenty minutes
         * after the imsak on the authority's own sheet, be printed so, and change its time and its word once the engine has
         * it. Its cities have no page until then, and get it by themselves with that engine.
         */
        val IMSAK_IN_RAMADAN = setOf("eg.esa")

        private const val RAMADAN = 9

        private val expected = mutableMapOf<Int, LocalDate>()

        /** The day Ramadan of [year] is expected to begin: 1 Ramadan of the Hijri calendar the app and the pages count by. */
        fun expectedFirst(year: Int): LocalDate = expected.getOrPut(year) {
            // No Hijri year is longer than 355 days or shorter than 354, so the day lies near this one.
            val near = LocalDate(622, 7, 16).plus((year - 1) * 10631L / 30 + 236, DateTimeUnit.DAY)
            (-40..40).map { near.plus(it, DateTimeUnit.DAY) }.first { TabularHijriCalendar.fromGregorian(it).let { h -> h.year == year && h.month == RAMADAN && h.day == 1 } }
        }

        /** The end of suhoor: the printed imsak where there is one that is not after the end of eating, else the end of eating. */
        fun stop(imsak: Instant?, endOfEating: Instant): Stop =
            if (imsak != null && imsak <= endOfEating) Stop(imsak, printed = true) else Stop(endOfEating, printed = false)

        /**
         * [city]'s day on [date] as a row of the month: that day if it is Ramadan. The engine's calendar gives Umm al-Qura's
         * Ramadan 1448 29 days, and every other authority's a day more on either side, so it has the thirtieth in Saudi Arabia,
         * and the last day another first day brings in anywhere, outside the month. The row has there what the authority's
         * Ramadan rules give: Umm al-Qura's Isha 120 minutes after Maghrib, the seconds MUIS and Qatar add to Maghrib, an imsak
         * printed in Ramadan alone. They come from the engine's own reading of the method with every date a Ramadan date. They
         * only ever make a start later or add an end, so a day inside the engine's Ramadan is as it was, and a date keeps its
         * times whatever number it has. (A cautious place's members have none of these rules in any city with the month.)
         */
        fun evening(timetable: Timetable, city: City, date: LocalDate): TimetableDay {
            val day = timetable.day(city, date)
            val source = timetable.source(city, date)
            val method = source.effective.method ?: return day
            val ramadan = DayComputer.compute(
                method, source.effective.point, date, TimeZone.of(city.timeZone), source.school,
                ramadan = { true }, lagDates = Registry.lagDates,
            )
            val isha = method.isha as? IshaRule.AfterMaghrib
            return day.copy(
                times = day.times + mapOf(
                    Prayer.MAGHRIB to maxOf(day.times.getValue(Prayer.MAGHRIB), ramadan.maghrib),
                    Prayer.ISHA to maxOf(day.times.getValue(Prayer.ISHA), ramadan.isha),
                ),
                imsak = day.imsak ?: ramadan.imsak,
                ramadanIsha = isha != null && isha.ramadanMinutes != isha.minutes,
            )
        }

        /** What the site draws the head and prints the sheet from: every path and every number of [CrescentSheet] it uses. */
        private val SHEET: Map<String, Any?> = linkedMapOf(
            "moon" to CrescentSheet.MOON,
            "thirty" to CrescentSheet.THIRTY,
            "markArch" to CrescentSheet.MARK_ARCH,
            "markCrescent" to CrescentSheet.MARK_CRESCENT,
            "getCode" to GetTaqwaCode.CODE,
            "getAddress" to GetTaqwaCode.ADDRESS,
            "colours" to linkedMapOf("moon" to colour(CrescentSheet.MOON_COLOUR), "thirty" to colour(CrescentSheet.THIRTY_COLOUR)),
            "tens" to CrescentSheet.TENS,
            "lines" to SITE_LANGUAGES.associateWith { CrescentSheet.lines(it).let { l -> listOf(l.title, l.place, l.range) } },
            "numbers" to linkedMapOf(
                "moon-radius" to CrescentSheet.MOON_RADIUS,
                "moon-middle" to CrescentSheet.MOON_MIDDLE,
                "moon-left" to CrescentSheet.MOON_LEFT,
                "moon-top" to CrescentSheet.MOON_TOP,
                "moon-right" to CrescentSheet.MOON_RIGHT,
                "moon-foot" to CrescentSheet.MOON_FOOT,
                "moon-air" to CrescentSheet.MOON_AIR,
                "mark-space" to CrescentSheet.MARK_SPACE,
                "mark-stroke" to CrescentSheet.MARK_STROKE,
                "mark-size" to CrescentSheet.MARK_SIZE,
                "title-size" to CrescentSheet.TITLE_SIZE,
                "place-size" to CrescentSheet.PLACE_SIZE,
                "place-weight" to CrescentSheet.PLACE_WEIGHT,
                "range-size" to CrescentSheet.RANGE_SIZE,
                "heads-top-a4" to CrescentSheet.HEADS_TOP_A4,
                "heads-top-letter" to CrescentSheet.HEADS_TOP_LETTER,
                "foot-edge" to CrescentSheet.FOOT_EDGE,
                "width" to CrescentSheet.WIDTH,
                "body-size" to CrescentSheet.BODY_SIZE,
                "strong-size" to CrescentSheet.STRONG_SIZE,
                "tens-gap" to CrescentSheet.TENS_GAP,
                "tens-rule" to CrescentSheet.TENS_RULE,
                "foot-leading" to CrescentSheet.FOOT_LEADING,
                "code-modules" to GetTaqwaCode.MODULES,
                "code-size" to GetTaqwaCode.SIZE,
                "code-under-rule" to GetTaqwaCode.UNDER_RULE,
                "code-words-under" to GetTaqwaCode.WORDS_UNDER,
                "code-words-size" to GetTaqwaCode.WORDS_SIZE,
                "code-words-weight" to GetTaqwaCode.WORDS_WEIGHT,
                "code-clear" to GetTaqwaCode.CLEAR,
            ),
        )

        private fun colour(argb: Long): String = "#%06X".format(argb and 0xFFFFFF)
    }
}

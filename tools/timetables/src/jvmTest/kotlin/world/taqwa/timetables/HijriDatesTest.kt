package world.taqwa.timetables

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus
import world.taqwa.app.hijri.HijriDate
import world.taqwa.app.hijri.TabularHijriCalendar
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * The Hijri dates of a city's own page where its country's first day of Ramadan was noted by hand (spec §13.3): they say
 * what its Ramadan page says, and only they move. Every note here is invented.
 */
@Suppress("UNCHECKED_CAST")
class HijriDatesTest {
    private val expected = RamadanPages.expectedFirst(1448) // 8 February 2027

    private fun LocalDate.days(n: Int) = plus(n, DateTimeUnit.DAY)
    private fun note(country: String, move: Int, year: Int = 1448, fasted: Int? = null) =
        RamadanPages.expectedFirst(year).days(move).let { first -> FirstDay(country, first, noted = first.days(-1), eid = fasted?.let { first.days(it) }) }
    private fun calendar(date: LocalDate) = TabularHijriCalendar.fromGregorian(date)

    /**
     * "month/day" of each date from [from] to [to] in the United Kingdom, its first day noted [move] days off the calendar's,
     * and its Eid after [fasted] days where that is noted too.
     */
    private fun run(move: Int, from: LocalDate, to: LocalDate, fasted: Int? = null): List<String> {
        val dates = HijriDates(listOf(note("GB", move, fasted = fasted)))
        return (0..from.daysUntil(to)).map { dates.on("GB", from.days(it)) }.map { "${it.month}/${it.day}" }
    }

    @Test fun aDayLaterTheExpectedDayIsTheThirtiethOfShaban() {
        assertEquals(listOf("8/27", "8/28", "8/29", "8/30", "9/1", "9/2"), run(1, LocalDate(2027, 2, 5), LocalDate(2027, 2, 10)))
        assertEquals(HijriDate(1448, 9, 7), HijriDates(listOf(note("GB", 1))).on("GB", LocalDate(2027, 2, 15)))
    }

    @Test fun aDayEarlierTheEveIsTheTwentyNinthOfShaban() {
        assertEquals(listOf("8/27", "8/29", "9/1", "9/2"), run(-1, LocalDate(2027, 2, 5), LocalDate(2027, 2, 8)))
    }

    @Test fun twoDaysLaterNoShabanHasThirtyOneDays() {
        assertEquals(listOf("8/27", "8/27", "8/28", "8/29", "8/30", "9/1"), run(2, LocalDate(2027, 2, 5), LocalDate(2027, 2, 10)))
    }

    /** After a later first day Shawwal has its twenty-nine days and Dhu al-Qi'dah gives the day back, twenty-nine for the calendar's thirty. */
    @Test fun aDayLaterTheCalendarsOwnDateIsBackWithDhuAlHijjah() {
        assertEquals(listOf("9/29", "9/30", "10/1", "10/2"), run(1, LocalDate(2027, 3, 9), LocalDate(2027, 3, 12)))
        assertEquals(listOf("10/28", "10/29", "11/1", "11/2"), run(1, LocalDate(2027, 4, 7), LocalDate(2027, 4, 10)))
        assertEquals(listOf("11/28", "11/29", "12/1", "12/2"), run(1, LocalDate(2027, 5, 6), LocalDate(2027, 5, 9)))
        assertEquals(HijriDate(1448, 12, 1), calendar(LocalDate(2027, 5, 8)))
    }

    /** After an earlier one Shawwal has a thirtieth day, and the calendar's own date is back with Dhu al-Qi'dah. */
    @Test fun aDayEarlierItIsBackWithDhuAlQidah() {
        assertEquals(listOf("9/30", "10/1", "10/2"), run(-1, LocalDate(2027, 3, 8), LocalDate(2027, 3, 10)))
        assertEquals(listOf("10/29", "10/30", "11/1", "11/2"), run(-1, LocalDate(2027, 4, 6), LocalDate(2027, 4, 9)))
        assertEquals(HijriDate(1448, 11, 1), calendar(LocalDate(2027, 4, 8)))
    }

    /** The late start this list is likeliest to be used for: a month of 29 days that ends with the calendar's own. */
    @Test fun aDayLaterWithEidNotedAfterTwentyNineDaysTheCalendarIsRightFromEidOn() {
        val eid = LocalDate(2027, 3, 10)
        assertEquals(HijriDate(1448, 10, 1), calendar(eid))
        assertEquals(eid, note("GB", 1, fasted = 29).eid)
        assertEquals(listOf("9/28", "9/29", "10/1", "10/2"), run(1, LocalDate(2027, 3, 8), LocalDate(2027, 3, 11), fasted = 29))
        val dates = HijriDates(listOf(note("GB", 1, fasted = 29)))
        for (i in 0..300) assertEquals(calendar(eid.days(i)), dates.on("GB", eid.days(i)), "${eid.days(i)}")
        // Up to Eid the count is the one the line gave before it said so.
        val before = HijriDates(listOf(note("GB", 1)))
        for (i in -400..29) assertEquals(before.on("GB", expected.days(i)), dates.on("GB", expected.days(i)), "${expected.days(i)}")
    }

    @Test fun eidNotedAfterThirtyDaysChangesNothing() {
        for (move in -2..2) {
            val (without, with) = listOf(null, 30).map { HijriDates(listOf(note("GB", move, fasted = it))) }
            for (i in -40..400) assertEquals(without.on("GB", expected.days(i)), with.on("GB", expected.days(i)), "$move ${expected.days(i)}")
        }
    }

    /** A month that began with the calendar's and had 29 days for its 30: the day before the calendar's Eid is Eid. */
    @Test fun eidCountsWhereTheFirstDayIsTheCalendarsOwn() {
        assertEquals(listOf("9/28", "9/29", "10/1", "10/2"), run(0, LocalDate(2027, 3, 7), LocalDate(2027, 3, 10), fasted = 29))
        assertEquals(listOf("10/29", "10/30", "11/1"), run(0, LocalDate(2027, 4, 6), LocalDate(2027, 4, 8), fasted = 29))
        val dates = HijriDates(listOf(note("GB", 0, fasted = 29)))
        for (i in (-400..28) + (59..400)) assertEquals(calendar(expected.days(i)), dates.on("GB", expected.days(i)), "${expected.days(i)}")
    }

    /** Every note the list takes, over thirteen years: thirty rows, no day of a month twice or left out, and the calendar again. */
    @Test fun fromTheFirstDayOnNoDateIsRepeatedOrJumpedOver() {
        for (year in 1448..1460) for (move in -2..2) for (fasted in listOf(null, 29, 30)) {
            val note = note("GB", move, year, fasted)
            val dates = HijriDates(listOf(note))
            val run = (0..400).map { dates.on("GB", note.first.days(it)) }
            val which = "$year $move $fasted"
            assertEquals((1..(fasted ?: 30)).map { HijriDate(year, 9, it) } + HijriDate(year, 10, 1), run.take((fasted ?: 30) + 1), which)
            for ((a, b) in run.zipWithNext()) {
                val next = if (a.month == 12) HijriDate(a.year + 1, 1, 1) else HijriDate(a.year, a.month + 1, 1)
                assertTrue(b == a.copy(day = a.day + 1) && b.day <= 30 || b == next && a.day in 29..30, "$which: $a, then $b")
            }
            // How far Eid is from the calendar's: a day early is given back by one month, a day late by two; more days need
            // more, and the calendar has a month of the right length every other time (but not where a year ends on a 30th).
            val off = move + (fasted ?: 30) - 30
            val back = RamadanPages.expectedFirst(year).days(when (off) { 0 -> 30; -1 -> 59; 1 -> 89; -3 -> 240; else -> 180 })
            for (i in 0..120) assertEquals(calendar(back.days(i)), dates.on("GB", back.days(i)), "$which ${back.days(i)}")
            for (i in 3..200) assertEquals(calendar(expectedBefore(year, i)), dates.on("GB", expectedBefore(year, i)), which)
        }
    }

    private fun expectedBefore(year: Int, days: Int) = RamadanPages.expectedFirst(year).days(-days)

    @Test fun withoutANoteOrWithTheCalendarsOwnDayEveryDateIsTheCalendars() {
        val dates = HijriDates(listOf(note("GB", 0), note("DZ", 1)))
        for (i in -400..800) {
            assertEquals(calendar(expected.days(i)), dates.on("GB", expected.days(i)))
            assertEquals(calendar(expected.days(i)), dates.on("FR", expected.days(i)))
        }
    }

    @Test fun eachYearCountsFromItsOwnNote() {
        val dates = HijriDates(listOf(note("GB", 1, 1449), note("GB", -1, 1448)))
        assertEquals(HijriDate(1448, 9, 1), dates.on("GB", expected.days(-1)))
        assertEquals(HijriDate(1449, 8, 30), dates.on("GB", RamadanPages.expectedFirst(1449)))
        assertEquals(HijriDate(1449, 9, 1), dates.on("GB", RamadanPages.expectedFirst(1449).days(1)))
    }

    // ── The document ──

    private fun city(slug: String, cc: String, lat: Double, lon: Double, zone: String, admin1: String? = null) = City(
        slug = slug, id = 1, countryCode = cc, region = "europe", latitude = lat, longitude = lon, timeZone = zone,
        languages = listOf("en", "ar"), featured = emptySet(), names = mapOf("en" to slug, "ar" to slug), admin1 = admin1, stood = LocalDate(2026, 11, 28),
    )

    private val london = city("london-uk", "GB", 51.50853, -0.12574, "Europe/London", "England")
    private val algiers = city("algiers-algeria", "DZ", 36.73225, 3.08746, "Africa/Algiers")
    private val makkah = city("makkah-saudi-arabia", "SA", 21.42664, 39.82563, "Asia/Riyadh")
    private val official = TestPaths.repoRoot.resolve("tools/timetables/official")
    private val stamps = Stamp.load(official.resolve("stamps"))
    private val strings = AppStrings(TestPaths.appResources)

    private fun document(vararg notes: FirstDay) = Document(strings, stamps, official, ruled = AcceptedReach.ALL, firstDays = notes.toList())
    private fun Any?.map() = this as Map<String, Any?>
    private fun Any?.list() = this as List<Map<String, Any?>>
    private fun page(city: Map<String, Any?>, language: String = "en") = city["pages"].map()[language].map()

    /** [value] with every Hijri date taken out: all that a note may change on a city's page. */
    private fun withoutHijri(value: Any?): Any? = when (value) {
        is Map<*, *> -> value.filterKeys { it != "hijri" && it != "hijriLong" }.mapValues { withoutHijri(it.value) }
        is List<*> -> value.map(::withoutHijri)
        else -> value
    }

    private val february = Instant.parse("2027-02-15T12:00:00Z")

    @Test fun theCitysPageAndItsRamadanPageSayTheSameDay() {
        for (move in listOf(-1, 1)) {
            val built = document(note("GB", move)).build(listOf(london, algiers), february)
            val (here, there) = built["cities"].list()
            assertEquals("${8 - move} Ramadan 1448", page(here)["today"].map()["hijri"], "London, noted")
            assertEquals("8 Ramadan 1448", page(there)["today"].map()["hijri"], "Algiers, beside it, without a note")
            for (language in listOf("en", "ar")) {
                val f = Formats(language, "GB")
                val labels = here["days"].list().map { it["date"] }.zip(page(here, language)["days"].list()).toMap()
                val rows = built["ramadan"].map()["cities"].list().first().let { it["days"].list().map { day -> day["date"] }.zip(page(it, language)["days"].list()) }
                assertEquals(30, rows.size)
                for ((date, row) in rows) {
                    assertEquals("${row["n"]} ${f.hijriMonth(9)}", labels.getValue(date)["hijri"], "$date")
                    assertEquals("${row["n"]} ${f.hijriMonth(9)} ${f.digits(1448)}", labels.getValue(date)["hijriLong"], "$date")
                }
            }
        }
    }

    @Test fun aNoteMovesTheHijriDatesOfItsCountrysPagesAndNothingElse() {
        val cities = listOf(london, algiers, makkah)
        for (now in listOf("2027-02-15T12:00:00Z", "2027-03-20T12:00:00Z").map(Instant::parse)) {
            val plain = document()
            for (noted in listOf(document(note("GB", 1), note("SA", 1)), document(note("GB", 1, fasted = 29), note("SA", 0, fasted = 29)))) for (city in cities) {
                val before = plain.city(city, now)
                val after = noted.city(city, now)
                assertEquals(city.countryCode == "DZ", before == after, city.slug)
                // Among the rest every time, and the evenings in Saudi Arabia whose Isha is Ramadan's by Umm al-Qura's calendar.
                assertEquals(withoutHijri(before), withoutHijri(after), city.slug)
            }
        }
    }

    @Test fun onEidTheCitysPageSaysTheFirstOfShawwal() {
        // A first day a day late and twenty-nine days: on Wednesday 10 March the head, the row and the script's label are Eid's.
        val now = Instant.parse("2027-03-10T09:00:00Z")
        val eid = document(note("GB", 1, fasted = 29)).city(london, now)
        assertEquals("1 Shawwal 1448", page(eid)["today"].map()["hijri"])
        val labels = eid["days"].list().map { it["date"] }.zip(page(eid)["days"].list().map { it["hijriLong"] }).toMap()
        assertEquals(listOf("29 Ramadan 1448", "1 Shawwal 1448", "2 Shawwal 1448"), listOf("2027-03-09", "2027-03-10", "2027-03-11").map(labels::get))
        // From Eid on every label is the one the page has without a line.
        val plain = document().city(london, now).let { c -> c["days"].list().map { it["date"] }.zip(page(c)["days"].list()).toMap() }
        for ((date, label) in labels) if (date.toString() >= "2027-03-10") assertEquals(plain.getValue(date)["hijriLong"], label, "$date")
    }

    @Test fun eidMovesNothingOnTheRamadanPage() {
        for (now in listOf("2027-02-15T12:00:00Z", "2027-03-10T09:00:00Z", "2027-03-12T09:00:00Z").map(Instant::parse)) {
            val (without, with) = listOf(null, 29).map { document(note("GB", 1, fasted = it)).build(listOf(london), now)["ramadan"] }
            assertEquals(Json.write(without), Json.write(with), "$now")
        }
    }

    @Test fun aNoteOfTheCalendarsOwnDayChangesNoCitysPage() {
        for (now in listOf("2026-12-26T09:00:00Z", "2027-02-15T12:00:00Z", "2027-03-20T12:00:00Z").map(Instant::parse)) {
            assertEquals(Json.write(document().city(london, now)), Json.write(document(note("GB", 0)).city(london, now)))
        }
    }

    @Test fun theMonthsHeadIsOfTheDatesInItsTable() {
        // Noted a day later, 8 May 2027 is the calendar's 1 Dhu al-Hijjah again, and April ends inside Dhu al-Qi'dah.
        val heads = page(document(note("GB", 1)).city(london, Instant.parse("2027-04-10T12:00:00Z")))["months"].list().map { it["hijri"] }
        assertEquals(listOf("Shawwal – Dhu al-Qi’dah 1448", "Dhu al-Qi’dah – Dhu al-Hijjah 1448"), heads)
        val april = page(document(note("GB", 1)).city(london, Instant.parse("2027-04-10T12:00:00Z")))
        assertEquals("2 Dhu al-Qi’dah 1448", april["today"].map()["hijri"])
    }
}

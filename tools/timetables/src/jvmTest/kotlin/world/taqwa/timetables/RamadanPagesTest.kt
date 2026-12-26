package world.taqwa.timetables

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import world.taqwa.app.domain.Prayer
import world.taqwa.app.domain.PrayerSettings
import world.taqwa.app.hijri.TabularHijriCalendar
import world.taqwa.app.prayer.engine.registry.Registry
import world.taqwa.app.ramadan.sheet.CrescentSheet
import world.taqwa.app.ramadan.sheet.GetTaqwaCode
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/**
 * The Ramadan page of a city (spec §13): which cities have one, what it holds, how a day's number moves when a country
 * begins on another day, and what stands at its address between two Ramadans. No case names an authority's time: every
 * clock here is the engine's own, read at test time, or plainly made up.
 */
@Suppress("UNCHECKED_CAST")
class RamadanPagesTest {
    private fun city(slug: String, cc: String, lat: Double, lon: Double, zone: String, vararg names: Pair<String, String>, admin1: String? = null) = City(
        slug = slug, id = 1, countryCode = cc, region = "europe", latitude = lat, longitude = lon, timeZone = zone,
        languages = names.map { it.first }, featured = emptySet(), names = names.toMap(), admin1 = admin1, stood = LocalDate(2026, 11, 28),
    )

    private val london = city("london-uk", "GB", 51.50853, -0.12574, "Europe/London", "en" to "London", "ar" to "لندن", admin1 = "England")
    private val cairo = city("cairo-egypt", "EG", 30.06263, 31.24967, "Africa/Cairo", "en" to "Cairo", "ar" to "القاهرة")
    private val makkah = city("makkah-saudi-arabia", "SA", 21.42664, 39.82563, "Asia/Riyadh", "en" to "Makkah", "ar" to "مكة المكرمة")
    private val jakarta = city("jakarta-indonesia", "ID", -6.21462, 106.84513, "Asia/Jakarta", "en" to "Jakarta", "id" to "Jakarta")
    private val singapore = city("singapore", "SG", 1.28967, 103.85007, "Asia/Singapore", "en" to "Singapore", "ms" to "Singapura")
    private val doha = city("doha-qatar", "QA", 25.28545, 51.53096, "Asia/Qatar", "en" to "Doha", "ar" to "الدوحة")
    private val algiers = city("algiers-algeria", "DZ", 36.73225, 3.08746, "Africa/Algiers", "en" to "Algiers", "ar" to "الجزائر")
    private val nairobi = city("nairobi-kenya", "KE", -1.28333, 36.81667, "Africa/Nairobi", "en" to "Nairobi")

    private val official = TestPaths.repoRoot.resolve("tools/timetables/official")
    private val stamps = Stamp.load(official.resolve("stamps"))
    private val strings = AppStrings(TestPaths.appResources)
    private val day1 = LocalDate(2027, 2, 8)
    private val day30 = LocalDate(2027, 3, 9)
    private val december = Instant.parse("2026-12-26T09:00:00Z")

    private fun document(stamps: Map<String, Stamp> = this.stamps, firstDays: List<FirstDay> = emptyList()) =
        Document(strings, stamps, official, ruled = AcceptedReach.ALL, firstDays = firstDays)

    private fun ramadan(cities: List<City>, now: Instant = december, stamps: Map<String, Stamp> = this.stamps, firstDays: List<FirstDay> = emptyList()) =
        document(stamps, firstDays).build(cities, now)["ramadan"] as Map<String, Any?>

    private fun Map<String, Any?>.list(key: String) = getValue(key) as List<Map<String, Any?>>
    private fun Map<String, Any?>.map(key: String) = getValue(key) as Map<String, Any?>
    private fun Map<String, Any?>.page(language: String) = map("pages").map(language)
    private fun slugs(ramadan: Map<String, Any?>, key: String = "cities") = ramadan.list(key).map { it["slug"] }
    private fun londonThrough(last: String) = stamps + ("gb.london.lupt" to StampsAsOf.checkedOn(official, "gb.london.lupt", "2026-01-01..$last"))

    // ── The month ──

    @Test fun theExpectedFirstDayIsTheHijriCalendarsAndUmmAlQurasAlike() {
        assertEquals(day1, RamadanPages.expectedFirst(1448))
        for (year in 1448..1470) {
            val first = RamadanPages.expectedFirst(year)
            assertEquals(Triple(year, 9, 1), TabularHijriCalendar.fromGregorian(first).let { Triple(it.year, it.month, it.day) })
        }
        // Umm al-Qura's calendar gives the same day until 1450; in 1451 it is a day earlier.
        for (year in 1448..1450) {
            val first = RamadanPages.expectedFirst(year)
            assertTrue(Registry.ramadanCalendar().isRamadan(first), "$year $first")
            assertTrue(!Registry.ramadanCalendar().isRamadan(first.minus(1, DateTimeUnit.DAY)), "$year $first")
        }
    }

    // ── 1. Which cities ──

    @Test fun aCityHasItsPageExactlyWhileEveryOneOfTheThirtyDaysIsChecked() {
        assertEquals(listOf("london-uk"), slugs(ramadan(listOf(london), stamps = londonThrough("2027-03-09"))))
        val short = ramadan(listOf(london), stamps = londonThrough("2027-03-08"))
        assertEquals(emptyList(), slugs(short))
        assertEquals(emptyList(), slugs(short, "after"))
        assertEquals(
            listOf(mapOf("slug" to "london-uk", "year" to 1448, "over" to false, "reason" to "gb.london.lupt, first unchecked day 9 Mar 2027")),
            short.list("without"),
        )
    }

    @Test fun aHoleInsideTheThirtyDaysKeepsThePageAway() {
        val holed = stamps + ("gb.london.lupt" to StampsAsOf.checkedOn(official, "gb.london.lupt", "2026-01-01..2027-02-19", "2027-02-21..2027-12-31"))
        assertEquals("gb.london.lupt, first unchecked day 20 Feb 2027", ramadan(listOf(london), stamps = holed).list("without").single()["reason"])
    }

    @Test fun daysCountAndNotWholeMonths() {
        // Checked days that end on 10 March 2027, as Egypt's do: no March page, and every one of the thirty days.
        val built = ramadan(listOf(london), stamps = londonThrough("2027-03-10"))
        assertEquals(listOf("london-uk"), slugs(built))
        val days = built.list("cities").single().list("days")
        assertEquals((0 until 30).map { day1.plus(it, DateTimeUnit.DAY).toString() }, days.map { it["date"] })
    }

    @Test fun egyptsPagesWaitForTheImsakItsAuthorityPrints() {
        // ESA prints an imsak in its Ramadan table (ruling R332). An engine without it would give the page another time and
        // another word than ESA's sheet, so its cities have no page until the engine has it; with it they have theirs.
        val engineHasIt = Timetable().source(cairo, day1).effective.method!!.imsakMinutesBeforeFajr != null
        val built = ramadan(listOf(london, cairo))
        assertEquals(listOfNotNull("london-uk", "cairo-egypt".takeIf { engineHasIt }), slugs(built))
        if (engineHasIt) {
            assertEquals(true, built.list("cities").last()["printedImsak"])
        } else {
            val without = built.list("without").single()
            assertEquals("cairo-egypt", without["slug"])
            assertEquals("the imsak eg.esa prints in Ramadan is not in this engine (ruling R332)", without["reason"])
        }
        // The page between two Ramadans says that its times wait for the days to be checked, which would not be all they wait
        // for here: so with an engine that lacks the imsak Cairo has no page then either.
        val between = ramadan(listOf(cairo), Instant.parse("2027-03-20T09:00:00Z"))
        if (!engineHasIt) assertEquals(listOf("cairo-egypt"), between.list("without").map { it["slug"] })
    }

    @Test fun aCityWaitingForItsMonthHasItsRamadanPageAndAHeldOneHasNone() {
        // January unchecked, the thirty days checked: the city's own page waits, and this one stands.
        val gap = stamps + ("gb.london.lupt" to StampsAsOf.checkedOn(official, "gb.london.lupt", "2026-01-01..2026-12-31", "2027-02-01..2027-03-31"))
        val built = document(gap).build(listOf(london, nairobi), Instant.parse("2027-01-10T09:00:00Z"))
        assertEquals(listOf("london-uk"), built.list("waiting").map { it["slug"] })
        assertEquals(listOf("london-uk"), slugs(built.map("ramadan")))
        // Nairobi has no page of its own for a Ramadan page to stand under.
        assertEquals(emptyList(), built.map("ramadan").list("without").filter { it["slug"] == "nairobi-kenya" })
    }

    // ── 2. What it shows ──

    @Test fun everyClockIsTheCityPagesOwnButTheSaudiThirtiethsIsha() {
        val now = Instant.parse("2027-02-10T09:00:00Z")
        val cities = listOf(london, algiers, makkah, jakarta, singapore, doha)
        val built = document().build(cities, now)
        val differ = mutableListOf<String>()
        var compared = 0
        for (city in cities) {
            val own = built.list("cities").single { it["slug"] == city.slug }
            val month = built.map("ramadan").list("cities").single { it["slug"] == city.slug }
            for (language in city.languages) {
                val theirs = own.page(language).list("days").zip(own.list("days")).associate { (text, facts) -> facts["date"] to text }
                month.page(language).list("days").zip(month.list("days")).forEach { (day, facts) ->
                    val there = theirs[facts["date"]] ?: return@forEach
                    compared++
                    for (key in listOf("endOfEating", "imsak", "asrOther")) assertEquals(there[key], day[key], "${city.slug} $language ${facts["date"]} $key")
                    (there["times"] as List<*>).zip(day["times"] as List<*>).forEachIndexed { p, (a, b) ->
                        if (a != b) differ += "${city.slug} $language ${facts["date"]} ${Prayer.entries[p]}"
                    }
                }
            }
        }
        assertTrue(compared > 200, "$compared days compared")
        assertEquals(listOf("makkah-saudi-arabia en 2027-03-09 ISHA", "makkah-saudi-arabia ar 2027-03-09 ISHA"), differ)
    }

    @Test fun everyEveningOfTheMonthInSaudiArabiaHasRamadansIsha() {
        val month = ramadan(listOf(makkah)).list("cities").single()
        month.list("days").forEach { day ->
            val at = day["epochs"] as List<Long>
            assertEquals(120.minutes.inWholeSeconds, at[Prayer.ISHA.ordinal] - at[Prayer.MAGHRIB.ordinal], "${day["date"]}")
        }
        // The city's own page keeps the table's evening on that date.
        val own = Timetable().day(makkah, day30)
        assertEquals(90.minutes, own.times.getValue(Prayer.ISHA) - own.times.getValue(Prayer.MAGHRIB))
    }

    @Test fun ummAlQuraChosenElsewhereHasItToo() {
        val chosen = Timetable(settings = PrayerSettings(timetable = "other.ummalqura", timetableConfirmed = true))
        assertEquals("other.ummalqura", chosen.source(cairo, day30).effectiveEntry.id)
        val row = RamadanPages.evening(chosen, cairo, day30)
        assertEquals(120.minutes, row.times.getValue(Prayer.ISHA) - row.times.getValue(Prayer.MAGHRIB))
    }

    @Test fun anEveningOfAnyOtherTimetableIsLeftAsItIs() {
        for (city in listOf(london, cairo, jakarta)) assertEquals(Timetable().day(city, day30), RamadanPages.evening(Timetable(), city, day30))
    }

    @Test fun anotherFirstDayBringsInDatesWithRamadansOwnTimes() {
        // Begun on 9 or 10 February the month reaches 10 or 11 March, which the engine's calendar has outside Ramadan. The row
        // is that day if it is Ramadan: its Maghrib has the seconds an authority adds in Ramadan, so iftar is never early,
        // and it has the imsak the other rows have.
        val dates = (0 until 32).map { day1.plus(it, DateTimeUnit.DAY) }
        val beyond = dates.filterNot { Registry.ramadanCalendarFor(Registry.byId("sg.muis")!!).isRamadan(it) }
        assertEquals(listOf(LocalDate(2027, 3, 10), LocalDate(2027, 3, 11)), beyond)
        for (date in beyond) {
            fun later(city: City) = RamadanPages.evening(Timetable(), city, date).times.getValue(Prayer.MAGHRIB) - Timetable().day(city, date).times.getValue(Prayer.MAGHRIB)
            assertEquals(1.minutes, later(singapore), "MUIS adds a minute to Maghrib in Ramadan: $date")
            assertTrue(later(doha) in 0.minutes..1.minutes, "eight seconds, rounded up: $date")
            assertEquals(0.minutes, later(cairo), "$date")
        }
        for (city in listOf(singapore, cairo)) {
            val gaps = dates.map { date -> RamadanPages.evening(Timetable(), city, date).let { day -> day.imsak?.let { day.times.getValue(Prayer.FAJR) - it } } }
            assertEquals(gaps.first() != null, gaps.all { it != null }, "${city.slug}: an imsak on some rows and not on others: $gaps")
            assertTrue(gaps.first() != null || gaps.all { it == null }, "${city.slug}: $gaps")
            val minutes = gaps.filterNotNull()
            if (minutes.isNotEmpty()) assertTrue(minutes.max() - minutes.min() <= 1.minutes, "${city.slug}: $minutes")
        }
    }

    @Test fun theEndOfSuhoorIsThePrintedImsakUnlessItComesAfterTheEndOfEating() {
        val noon = Instant.parse("2027-02-08T12:00:00Z")
        assertEquals(RamadanPages.Stop(noon - 1.hours, printed = true), RamadanPages.stop(imsak = noon - 1.hours, endOfEating = noon))
        assertEquals(RamadanPages.Stop(noon, printed = true), RamadanPages.stop(imsak = noon, endOfEating = noon))
        assertEquals(RamadanPages.Stop(noon, printed = false), RamadanPages.stop(imsak = noon + 1.minutes, endOfEating = noon))
        assertEquals(RamadanPages.Stop(noon, printed = false), RamadanPages.stop(imsak = null, endOfEating = noon))
    }

    @Test fun theDocumentSaysWhichEndOfSuhoorEachDayHas() {
        val built = ramadan(listOf(london, jakarta))
        val (inLondon, inJakarta) = built.list("cities")
        assertEquals(false, inLondon["printedImsak"])
        assertEquals(true, inJakarta["printedImsak"])
        inLondon.list("days").forEach { assertEquals("endOfEating", it["stop"], "${it["date"]}") }
        inJakarta.list("days").forEach { day ->
            assertEquals("imsak", day["stop"], "${day["date"]}")
            assertTrue((day["imsak"] as Long) <= (day["endOfEating"] as Long), "${day["date"]}")
        }
    }

    // ── 3. The first day ──

    @Test fun aCountrysFirstDayRenumbersItsDaysAndMovesNoTime() {
        val later = FirstDay("GB", LocalDate(2027, 2, 9), LocalDate(2027, 2, 8))
        val evening = Instant.parse("2027-02-08T20:00:00Z")
        val expected = ramadan(listOf(london, algiers), evening)
        val renumbered = ramadan(listOf(london, algiers), evening, firstDays = listOf(later))
        val before = expected.list("cities").first()
        val after = renumbered.list("cities").first()
        assertEquals("2027-02-08", before["first"])
        assertNull(before["announced"])
        assertEquals("2027-02-09", after["first"])
        assertEquals(mapOf("first" to "2027-02-09", "noted" to "2027-02-08"), after["announced"])
        // Another country's pages are as they were.
        assertEquals(expected.list("cities")[1], renumbered.list("cities")[1])

        assertEquals(before.list("days").drop(1), after.list("days").dropLast(1))
        assertEquals("2027-03-10", after.list("days").last()["date"])
        for (language in london.languages) {
            val was = before.page(language).list("days")
            val now = after.page(language).list("days")
            assertEquals((1..30).map { Formats(language, "GB").digits(it) }, now.map { it["n"] })
            assertEquals(was.drop(1).map { it - "n" }, now.dropLast(1).map { it - "n" })
        }
    }

    @Test fun noTimeMovesInSaudiArabiaEither() {
        // On 9 March, the 30th by one count and the 29th by the other, Isha is Ramadan's in both.
        for (first in listOf(LocalDate(2027, 2, 7), LocalDate(2027, 2, 9))) {
            val now = Instant.parse("2027-02-08T20:00:00Z")
            val before = ramadan(listOf(makkah), now).list("cities").single().list("days").associateBy { it["date"] }
            val after = ramadan(listOf(makkah), now, firstDays = listOf(FirstDay("SA", first, LocalDate(2027, 2, 7)))).list("cities").single().list("days")
            assertEquals(29, after.count { it["date"] in before })
            after.filter { it["date"] in before }.forEach { assertEquals(before[it["date"]], it) }
        }
    }

    @Test fun aDayLaterTheEndOfSuhoorKeepsItsOneTimeAndItsOneWord() {
        // With 9 February the thirtieth row is 10 March, outside the engine's Ramadan: Singapore's column stays its printed
        // imsak in all thirty, Egypt's too where the engine has ESA's, and no date's time is another for the new number.
        val now = Instant.parse("2027-02-08T20:00:00Z")
        val notes = listOf("SG", "EG").map { FirstDay(it, LocalDate(2027, 2, 9), LocalDate(2027, 2, 8)) }
        val expected = ramadan(listOf(singapore, cairo), now).list("cities")
        val later = ramadan(listOf(singapore, cairo), now, firstDays = notes).list("cities")
        assertEquals(expected.map { it["slug"] }, later.map { it["slug"] })
        assertEquals("singapore", later.first()["slug"])
        for ((before, after) in expected.zip(later)) {
            assertEquals("2027-03-10", after.list("days").last()["date"])
            assertEquals(true, before["printedImsak"], "${before["slug"]}")
            assertEquals(true, after["printedImsak"], "${after["slug"]}")
            assertEquals(List(30) { "imsak" }, after.list("days").map { it["stop"] }, "${after["slug"]}")
            assertEquals(before.list("days").drop(1), after.list("days").dropLast(1), "${after["slug"]}")
        }
    }

    @Test fun aNoteCountsAsSoonAsItIsInTheListWhateverTheCitysOwnDate() {
        // Written after midnight on the 8th in Tripoli or Cape Town, it is still the 7th in London and in New York: the evening
        // the list is for. The build that his push starts numbers the days anew.
        val note = FirstDay("GB", LocalDate(2027, 2, 9), LocalDate(2027, 2, 8))
        val month = ramadan(listOf(london), Instant.parse("2027-02-07T22:30:00Z"), firstDays = listOf(note)).list("cities").single()
        assertEquals("2027-02-07", month["today"])
        assertEquals("2027-02-09", month["first"])
        assertEquals(mapOf("first" to "2027-02-09", "noted" to "2027-02-08"), month["announced"])
    }

    @Test fun aRunNamesEveryLineNoRamadanPageWasNumberedBy() {
        val now = Instant.parse("2027-02-07T22:30:00Z")
        fun told(vararg lines: FirstDay): List<String> = firstDayNotices(lines.toList(), document(firstDays = lines.toList()).build(listOf(london, algiers), now), now)
        fun line(country: String, first: LocalDate = LocalDate(2027, 2, 9), noted: LocalDate = LocalDate(2027, 2, 8)) = FirstDay(country, first, noted)
        assertEquals(emptyList(), told(line("GB"), line("DZ", day1)))
        assertEquals(
            listOf("::warning::site/ramadan-first-day.tsv: FR's line (2027-02-09) counts for nothing: no city of FR has a page"),
            told(line("GB"), line("FR")),
        )
        // Next year's line, before any page is about next year, and a year that is over: the first is named, the second is history.
        assertEquals(
            listOf("::notice::site/ramadan-first-day.tsv: no Ramadan 1449 page counts from GB's line (2028-01-29), but the Hijri dates on its cities' own pages do: leave it in the list"),
            told(line("GB", LocalDate(2028, 1, 29))),
        )
        val spring = Instant.parse("2027-04-01T09:00:00Z")
        val over = listOf(line("GB"))
        assertEquals(emptyList(), firstDayNotices(over, document(londonThrough("2027-12-31"), over).build(listOf(london), spring), spring))
        // A day that has come nowhere on earth yet is a slip of the pen: the line counts, and the run says so.
        assertEquals(emptyList(), told(line("GB", noted = LocalDate(2027, 2, 8))))
        assertEquals(
            listOf("::warning::site/ramadan-first-day.tsv: GB's line is noted on 2027-02-09, a day that has not come anywhere yet"),
            told(line("GB", noted = LocalDate(2027, 2, 9))),
        )
    }

    @Test fun aLineThatMovesTheCitiesOwnPagesAloneIsNeverCalledUseless() {
        // Whoever took it out would put the calendar's day of Ramadan back on every city page of the country.
        val line = FirstDay("GB", LocalDate(2027, 2, 9), LocalDate(2027, 2, 8))
        val stays = listOf(
            "::notice::site/ramadan-first-day.tsv: no Ramadan 1448 page counts from GB's line (2027-02-09), but the Hijri dates on its cities' own pages do: leave it in the list",
        )
        // Checked to the end of February: the city's page stands, the thirty days are not all there. To the 20th: its page waits.
        for ((through, key) in listOf("2027-02-28" to "cities", "2027-02-20" to "waiting")) {
            for (now in listOf("2027-02-08T20:00:00Z", "2027-02-15T09:00:00Z").map(Instant::parse)) {
                val built = document(londonThrough(through), listOf(line)).build(listOf(london, algiers), now)
                assertEquals(listOf("london-uk"), built.list(key).map { it["slug"] }.filter { it == "london-uk" }, "$through $now")
                assertEquals(listOf("london-uk"), slugs(built.map("ramadan"), "without"), "$through $now")
                assertEquals(stays, firstDayNotices(listOf(line), built, now), "$through $now")
                if (key == "cities" && now > Instant.parse("2027-02-09T00:00:00Z")) {
                    assertEquals("7 Ramadan 1448", built.list("cities").single { it["slug"] == "london-uk" }.page("en").map("today")["hijri"])
                }
            }
        }
        // A city that is held has no page for the line to move.
        val kenya = line.copy(country = "KE")
        val now = Instant.parse("2027-02-08T20:00:00Z")
        assertEquals(
            listOf("::warning::site/ramadan-first-day.tsv: KE's line (2027-02-09) counts for nothing: no city of KE has a page"),
            firstDayNotices(listOf(kenya), document(firstDays = listOf(kenya)).build(listOf(london, nairobi), now), now),
        )
    }

    private fun file(vararg rows: String): File = File.createTempFile("ramadan-first-day", ".tsv").apply {
        writeText("# country\tfirst day\tnoted\twhere\n\n" + rows.joinToString("\n") + "\n")
    }

    @Test fun aLineIsACountryItsFirstDayAndTheDayOfTheNote() {
        assertEquals(
            listOf(FirstDay("GB", LocalDate(2027, 2, 9), LocalDate(2027, 2, 8)), FirstDay("SA", day1, LocalDate(2027, 2, 7))),
            FirstDay.load(file("GB\t2027-02-09\t2027-02-08\tthe mosque's page", "SA\t2027-02-08\t2027-02-07")),
        )
        assertEquals(1448, FirstDay("GB", LocalDate(2027, 2, 9), LocalDate(2027, 2, 8)).year)
        assertEquals(emptyList(), FirstDay.load(File("/nowhere/ramadan-first-day.tsv")))
    }

    @Test fun aLineMaySayWhenTheMonthEnded() {
        val eid = LocalDate(2027, 3, 10)
        val gb = FirstDay("GB", LocalDate(2027, 2, 9), LocalDate(2027, 2, 8))
        assertEquals(
            listOf(gb.copy(eid = eid), FirstDay("SA", day1, LocalDate(2027, 2, 7), eid), gb.copy(country = "FR")),
            FirstDay.load(file("GB\t2027-02-09\t2027-02-08\tthe mosque's page\t2027-03-10", "SA\t2027-02-08\t2027-02-07\t\t2027-03-10", "FR\t2027-02-09\t2027-02-08\twho\t")),
        )
    }

    @Test fun everyProblemOfTheListIsReportedAtOnce() {
        val message = assertFailsWith<FirstDayError> {
            FirstDay.load(
                file(
                    "England\t2027-02-08\t2027-02-07", // line 3
                    "GB\t9 February\t2027-02-08",
                    "GB\t2027-02-09\tyesterday",
                    "GB\t2027-03-09\t2027-02-08",
                    "FR\t2027-02-08\t2027-02-07",
                    "FR\t2027-02-09\t2027-02-08",
                    "DZ\t2027-02-09\t2027-02-08\twho\t10 March",
                    "MA\t2027-02-09\t2027-02-08\twho\t2027-03-09",
                    "TN\t2027-02-09\t2027-02-08\twho\t2027-03-12",
                    "LY\t2027-02-09\t2027-02-08\t2027-03-10",
                ),
            )
        }.message!!
        for (problem in listOf(
            "line 3: 'England' is not a country's two letters (GB)",
            "line 4: first day '9 February' is not a date (YYYY-MM-DD)",
            "line 5: noted 'yesterday' is not a date (YYYY-MM-DD)",
            "line 6: 2027-03-09 is more than 2 days from the day any Ramadan is expected to begin",
            "line 8: FR has two first days for Ramadan 1448",
            "line 9: Eid '10 March' is not a date (YYYY-MM-DD)",
            "line 10: Eid on 2027-03-09 is 28 days after the first day 2027-02-09, and the month has 29 or 30",
            "line 11: Eid on 2027-03-12 is 31 days after the first day 2027-02-09, and the month has 29 or 30",
            "line 12: '2027-03-10' stands where the line says who announced it: Eid is the field after that",
        )) assertTrue(problem in message, "$problem\n$message")
    }

    @Test fun theSitesOwnListReads() {
        FirstDay.load(TestPaths.repoRoot.resolve("site/ramadan-first-day.tsv"))
    }

    // ── 4. Between two Ramadans ──

    @Test fun fromFourDaysAfterEidThePageSaysItWaitsForTheNextYears() {
        val through = londonThrough("2027-12-31")
        // The month at its longest ends on 9 March: Eid at the latest on the 10th, and four days after it the 14th.
        val last = ramadan(listOf(london), Instant.parse("2027-03-13T22:00:00Z"), through)
        assertEquals(listOf("london-uk"), slugs(last))
        val waits = ramadan(listOf(london), Instant.parse("2027-03-14T01:00:00Z"), through)
        assertEquals(emptyList(), slugs(waits))
        assertEquals(listOf("london-uk"), slugs(waits, "after"))
        val page = waits.list("after").single()
        assertEquals(1449, page["year"])
        assertEquals(london.languages, page["languages"])
        assertTrue("days" !in page && "days" !in page.page("en"), "no time where none is checked")
        assertEquals("1449", page.page("en")["year"])
    }

    @Test fun theNextYearsTakesThePageOnceItsThirtyDaysAreChecked() {
        val both = londonThrough("2028-02-26")
        val built = ramadan(listOf(london), Instant.parse("2027-03-14T01:00:00Z"), both).list("cities").single()
        assertEquals(1449, built["year"])
        assertEquals("2028-01-28", built["first"])
        assertEquals("2028-02-26", built.list("days").last()["date"])
    }

    @Test fun aCityThatNeverHadThePageHasNothingAtItsAddress() {
        // Neither before its first Ramadan here, whatever was checked of the one before this list began, nor after it.
        val early = ramadan(listOf(london), december, londonThrough("2026-12-31"))
        assertEquals(emptyList(), slugs(early, "after"))
        val late = ramadan(listOf(london), Instant.parse("2027-04-01T09:00:00Z"), londonThrough("2027-02-20"))
        assertEquals(emptyList(), slugs(late) + slugs(late, "after"))
    }

    @Test fun aMonthIsOverFromTheDayAfterItsThirtiethAtTheCity() {
        // Jakarta's midnight is seven hours before London's: the site's list says "still to come" to each city's own last day.
        fun checked(through: String) = londonThrough(through) + ("id.kemenag" to StampsAsOf.checkedOn(official, "id.kemenag", "2026-01-01..2027-02-20"))
        fun over(now: String, key: String = "without", through: String = "2027-02-20", firstDays: List<FirstDay> = emptyList()) =
            ramadan(listOf(london, jakarta), Instant.parse(now), checked(through), firstDays).list(key)
                .associate { it["slug"] as String to (it["year"] as Int to it["over"] as Boolean) }
        assertEquals(mapOf("london-uk" to (1448 to false), "jakarta-indonesia" to (1448 to false)), over("2027-03-09T16:59:00Z"))
        assertEquals(mapOf("london-uk" to (1448 to false), "jakarta-indonesia" to (1448 to true)), over("2027-03-09T17:01:00Z"))
        assertEquals(mapOf("london-uk" to (1448 to true), "jakarta-indonesia" to (1448 to true)), over("2027-03-10T00:01:00Z"))
        // The next year's, once the pages have turned, is still to come.
        assertEquals(mapOf("london-uk" to (1449 to false), "jakarta-indonesia" to (1449 to false)), over("2027-03-15T09:00:00Z"))
        // A first day noted a day later moves the end with it.
        val noted = listOf(FirstDay("GB", LocalDate(2027, 2, 9), LocalDate(2027, 2, 7)))
        assertEquals(1448 to false, over("2027-03-10T09:00:00Z", firstDays = noted)["london-uk"])
        assertEquals(1448 to true, over("2027-03-11T09:00:00Z", firstDays = noted)["london-uk"])
        // A city that had its page and waits for the next one: the same of the month it waits for.
        assertEquals(1449 to false, over("2028-02-26T09:00:00Z", "after", "2027-03-31")["london-uk"])
        assertEquals(1449 to true, over("2028-02-27T09:00:00Z", "after", "2027-03-31")["london-uk"])
    }

    // ── The words and the drawing ──

    @Test fun aPageNamesTheSchoolOfItsAsrOnlyWhereTheEngineDoesNotKnowWhichOneThePlaceFollows() {
        val (inLondon, inAlgiers) = ramadan(listOf(london, algiers)).list("cities")
        assertEquals(strings.get("en", "madhab_hanafi"), inLondon.page("en")["asrSchool"])
        assertEquals(strings.get("ar", "madhab_hanafi"), inLondon.page("ar")["asrSchool"])
        val known = inAlgiers.page("en")
        assertTrue("asrSchool" in known)
        assertEquals(null, known["asrSchool"])
    }

    @Test fun aPageHasItsNumbersDatesAndRangeInItsOwnDigits() {
        val month = ramadan(listOf(london, makkah))
        val en = month.list("cities")[0].page("en")
        assertEquals("Ramadan", en["ramadan"])
        assertEquals("1448", en["year"])
        assertEquals("8 Feb – 9 Mar 2027", en["range"])
        assertEquals("Mon 8 Feb", en.list("days")[0]["short"])
        assertEquals("8 February 2027", en["firstDay"])
        val ar = month.list("cities")[1].page("ar")
        assertEquals("رمضان", ar["ramadan"])
        assertEquals("١٤٤٨", ar["year"])
        assertEquals("٣٠", ar.list("days")[29]["n"])
        assertEquals("٨ فبراير – ٩ مارس ٢٠٢٧", ar["range"])
    }

    @Test fun theDrawingAndItsNumbersComeFromTheirOneHome() {
        val sheet = ramadan(listOf(london)).map("sheet")
        assertEquals(CrescentSheet.MOON, sheet["moon"])
        assertEquals(CrescentSheet.THIRTY, sheet["thirty"])
        assertEquals(listOf(CrescentSheet.MARK_ARCH, CrescentSheet.MARK_CRESCENT), listOf(sheet["markArch"], sheet["markCrescent"]))
        val numbers = sheet.map("numbers")
        assertEquals(CrescentSheet.BODY_SIZE, numbers["body-size"])
        assertEquals(CrescentSheet.MOON_LEFT, numbers["moon-left"])
        assertEquals(CrescentSheet.HEADS_TOP_LETTER, numbers["heads-top-letter"])
        assertEquals(CrescentSheet.TENS, sheet["tens"])
        val ur = CrescentSheet.lines("ur")
        assertEquals(listOf(ur.title, ur.place, ur.range), sheet.map("lines")["ur"])
    }

    @Test fun theCodeOnThePrintedSheetComesFromItsOneHome() {
        val sheet = ramadan(listOf(london)).map("sheet")
        assertEquals(GetTaqwaCode.CODE, sheet["getCode"])
        assertEquals(GetTaqwaCode.ADDRESS, sheet["getAddress"])
        val numbers = sheet.map("numbers")
        assertEquals(
            listOf<Any?>(
                GetTaqwaCode.MODULES, GetTaqwaCode.SIZE, GetTaqwaCode.UNDER_RULE, GetTaqwaCode.WORDS_UNDER, GetTaqwaCode.WORDS_SIZE,
                GetTaqwaCode.WORDS_WEIGHT, GetTaqwaCode.CLEAR,
            ),
            listOf("modules", "size", "under-rule", "words-under", "words-size", "words-weight", "clear").map { numbers["code-$it"] },
        )
    }

    @Test fun theRunNamesEveryCityWithoutThePageAndWhy() {
        val built = document(londonThrough("2027-03-08")).build(listOf(london, makkah), december)
        assertEquals(
            listOf("::notice::london-uk: no Ramadan 1448 page — gb.london.lupt, first unchecked day 9 Mar 2027"),
            ramadanNotices(built),
        )
        assertEquals("Ramadan 1448: 2 pages for 1 cities", ramadanSummary(built))
    }
}

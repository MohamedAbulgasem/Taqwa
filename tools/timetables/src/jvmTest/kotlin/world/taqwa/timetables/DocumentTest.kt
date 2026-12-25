package world.taqwa.timetables

import kotlinx.datetime.LocalDate
import world.taqwa.app.domain.Prayer
import world.taqwa.app.prayer.engine.registry.EntryClass
import world.taqwa.app.prayer.engine.registry.Registry
import world.taqwa.timetables.units.ReachRows
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class DocumentTest {

    private fun city(
        slug: String,
        country: String,
        lat: Double,
        lon: Double,
        zone: String,
        names: Map<String, String>,
        featured: Set<String> = emptySet(),
        admin1: String? = null,
        id: Int = 1,
    ) = City(
        slug = slug, id = id, countryCode = country, region = "north-africa", latitude = lat, longitude = lon,
        timeZone = zone, languages = names.keys.toList(), featured = featured,
        names = names, admin1 = admin1,
    )

    private val tripoli = city(
        "tripoli-libya", "LY", 32.88743, 13.18733, "Africa/Tripoli",
        linkedMapOf("en" to "Tripoli", "ar" to "طرابلس"), featured = setOf("ar", "en"),
    )
    private val cairo = city("cairo-egypt", "EG", 30.06263, 31.24967, "Africa/Cairo", linkedMapOf("en" to "Cairo", "ar" to "القاهرة"))
    private val london = city("london-uk", "GB", 51.50853, -0.12574, "Europe/London", linkedMapOf("en" to "London", "ar" to "لندن"), admin1 = "England")
    private val toronto = city("toronto-canada", "CA", 43.70643, -79.39864, "America/Toronto", linkedMapOf("en" to "Toronto", "ur" to "ٹورانٹو"), admin1 = "Ontario")
    private val istanbul = city("istanbul-turkiye", "TR", 41.01384, 28.94966, "Europe/Istanbul", linkedMapOf("en" to "Istanbul", "tr" to "İstanbul"), admin1 = "Istanbul")
    private val newYork = city("new-york-usa", "US", 40.71427, -74.00597, "America/New_York", linkedMapOf("en" to "New York"))

    private val official = TestPaths.repoRoot.resolve("tools/timetables/official")

    // London's and Toronto's proof through 2026 (StampsAsOf), so the dates these cases pin stand however far the
    // monitor has proven LUPT and the Toronto mosques since; every figure is the committed stamps' own, read below.
    private val stamps = StampsAsOf.londonAndTorontoThrough2026(official, Stamp.load(official.resolve("stamps")))
    private val lupt = stamps.getValue("gb.london.lupt")
    private val luptAtMost = lupt.worstStarts(lupt.unitEvents("gb.london.lupt")!!)
    private val strings = AppStrings(TestPaths.appResources)
    private val document = Document(strings, stamps, official, ruled = AcceptedReach.ALL)
    private val friday = Instant.parse("2026-09-25T00:07:00Z")

    @Suppress("UNCHECKED_CAST")
    private fun Map<String, Any?>.map(key: String) = getValue(key) as Map<String, Any?>

    @Suppress("UNCHECKED_CAST")
    private fun Map<String, Any?>.list(key: String) = getValue(key) as List<Map<String, Any?>>

    private fun page(city: City, language: String, now: Instant = friday) =
        document.city(city, now).map("pages").map(language)

    private fun dayIndex(date: LocalDate) = date.day - 1

    private val clock = Regex("[0-9]{1,2}:[0-9]{2}")

    @Test
    fun aLibyanArabicPageReadsTheAppsTimesInLatinDigits() {
        val page = page(tripoli, "ar")
        assertEquals("0123456789", page["digits"])
        val times = page.list("days")[dayIndex(LocalDate(2026, 9, 13))]["times"] as List<*>
        assertEquals(listOf("5:25", "13:08", "16:36", "19:21", "20:42"), listOf(0, 2, 3, 4, 5).map { times[it] })
    }

    @Test
    fun anEgyptianArabicPageReadsArabicIndicDigits() {
        val page = page(cairo, "ar")
        assertEquals("٠١٢٣٤٥٦٧٨٩", page["digits"])
        val dhuhr = (page.list("days")[0]["times"] as List<*>)[2] as String
        assertTrue(dhuhr.matches(Regex("[٠-٩]{1,2}:[٠-٩]{2}")), dhuhr)
    }

    @Test
    fun theEpochsAreTheInstantsTheTimesWereFormattedFrom() {
        val day = document.city(tripoli, friday).list("days")[dayIndex(LocalDate(2026, 9, 13))]
        val expected = Timetable().day(tripoli, LocalDate(2026, 9, 13))
        assertEquals(Prayer.entries.map { expected.times.getValue(it).epochSeconds }, day["epochs"])
        assertEquals("2026-09-13", day["date"])
    }

    @Test
    fun namesAndSentencesComeFromTheApp() {
        val page = page(tripoli, "en")
        assertEquals(listOf("Fajr", "Sunrise", "Dhuhr", "Asr", "Maghrib", "Isha"), page["prayers"])
        assertEquals("Asr in", (page["nextIn"] as List<*>)[3])
        // Libya's Awqaf, by the short name the app shows beside its ⓘ (Task 10).
        assertEquals("Libyan Awqaf", page["method"])
        assertEquals("Standard", page["madhab"])
        assertEquals("ly.awqaf", document.city(tripoli, friday)["method"])
        assertEquals("STANDARD", document.city(tripoli, friday)["madhab"])
        assertEquals("109° · 2,916 km to Makkah", page["qiblaDetail"])
        assertEquals("Tripoli", page["city"])
        assertEquals("Libya", page["country"])
        assertEquals("طرابلس", page(tripoli, "ar")["city"])
        assertEquals("ليبيا", page(tripoli, "ar")["country"])
    }

    @Test
    fun theTodayBlockIsTheCitysOwnDay() {
        val today = page(tripoli, "en").map("today")
        assertEquals("Friday", today["weekday"])
        assertEquals("25 September 2026", today["date"])
        assertEquals("12 Rabi’ al-Thani 1448", today["hijri"])
        val full = today["full"] as String
        assertTrue(full.startsWith("Friday") && full.endsWith("25 September 2026"), full)
        assertEquals("25 Eylül 2026 Cuma", page(city("istanbul", "TR", 41.01384, 28.94966, "Europe/Istanbul", linkedMapOf("en" to "Istanbul", "tr" to "İstanbul")), "tr").map("today")["full"])

        val november = Instant.parse("2026-11-01T00:07:00Z")
        assertEquals("2026-10-31", document.city(newYork, november)["today"])
        assertEquals("October 31, 2026", page(newYork, "en", november).map("today")["date"])
    }

    @Test
    fun theMonthsCarryTheirGregorianAndHijriTitles() {
        val months = page(tripoli, "en").list("months")
        assertEquals("September 2026", months[0]["title"])
        assertEquals("Rabi’ al-Awwal – Rabi’ al-Thani 1448", months[0]["hijri"])
        assertEquals("October 2026", months[1]["title"])
        val facts = document.city(tripoli, friday).list("months")
        assertEquals(listOf(30, 31), facts.map { it["days"] })
    }

    @Test
    fun aClockChangeIsReportedOnTheFirstDayOnTheNewClock() {
        val changes = page(london, "en", Instant.parse("2026-10-02T00:07:00Z")).list("clockChanges")
        assertEquals(1, changes.size)
        assertEquals(24, changes[0]["index"])
        assertEquals("25 October 2026", changes[0]["date"])
        assertEquals("UTC", changes[0]["offset"])
    }

    @Test
    fun aClockChangeOnTheFirstDayShownIsReportedToo() {
        // Built just after New York's clocks went back on 1 November, the page starts on that day.
        val changes = page(newYork, "en", Instant.parse("2026-11-01T06:07:00Z")).list("clockChanges")
        assertEquals(0, changes[0]["index"])
        assertEquals("UTC−5", changes[0]["offset"])
    }

    @Test
    fun theCountdownIsInTheDigitsTheAppCountsDownIn() {
        // The app falls back to Western digits for the countdown in Egyptian and Saudi Arabic and
        // in Bengali (CountdownDigits); everywhere else it keeps the page's own.
        assertEquals("0123456789", page(cairo, "ar")["countdownDigits"])
        val newYorkArabic = city("new-york-usa", "US", 40.71427, -74.00597, "America/New_York", linkedMapOf("en" to "New York", "ar" to "نيويورك"))
        assertEquals("٠١٢٣٤٥٦٧٨٩", page(newYorkArabic, "ar")["countdownDigits"])
        assertEquals(page(newYorkArabic, "ar")["digits"], page(newYorkArabic, "ar")["countdownDigits"])
    }

    @Test
    fun theDocumentCarriesTheRegionOrderAndEachDaysLongDate() {
        assertEquals(Regions.ORDER, document.build(emptyList(), friday)["regions"])
        val city = document.city(tripoli, friday)
        assertEquals("25 September 2026", city.map("pages").map("en").list("days")[dayIndex(LocalDate(2026, 9, 25))]["date"])
        assertEquals(false, city.list("days")[0]["ramadanIsha"])
        assertEquals(false, city.list("days")[0]["highLatitude"])
        assertEquals(emptyList<String>(), city.map("pages").map("en")["highLatitude"])
    }

    @Test
    fun aCityWhoseTimetableTheAppCanNameIsBuilt() {
        // Every registry entry has a short name since Task 10, so no city is refused for want of one.
        val built = document.build(listOf(london), friday)
        assertTrue((built["cities"] as List<*>).isNotEmpty(), built.toString())
    }

    @Test
    fun theFeaturedLanguagesFollowThePageOrder() {
        assertEquals(listOf("en", "ar"), document.city(tripoli, friday)["featured"])
    }

    @Test
    fun fridaysAreMarkedInTheFacts() {
        val days = document.city(tripoli, friday).list("days")
        assertEquals(true, days[dayIndex(LocalDate(2026, 9, 25))]["friday"])
        assertEquals(false, days[dayIndex(LocalDate(2026, 9, 24))]["friday"])
    }

    // ── Spec §9.1: the stamps' figures, the detail fields, the cautious members, the proven rule ──

    @Test
    fun aPublishedCityCarriesItsClassItsUnitAndItsStampsFigures() {
        val city = document.city(london, friday)
        assertEquals("B", city["entryClass"])
        assertEquals(true, city["measured"])
        assertEquals("gb.london.lupt", city["unitId"])
        assertEquals("London (M25)", city["unitName"])
        val proof = city.map("proof")
        // The entry's figures and its unit's "at most", read from the stamp: 4,015 days at 11 places, 330 in Ramadan,
        // from 1 January 2026, at most 5 minutes on 12 October 2026, the counts growing as prove holds LUPT's next months.
        assertEquals(lupt.placeDays, proof["placeDays"])
        assertEquals(lupt.places, proof["places"])
        assertEquals(lupt.ramadanDays, proof["ramadanDays"])
        assertEquals(lupt.first.toString(), proof["first"])
        assertEquals("2026-12-31", proof["through"])
        assertEquals(luptAtMost, proof["atMost"])
        assertEquals(false, proof["cautious"])
        val shares = proof.map("fajrShares")
        assertEquals(listOf("0", "1", "2", "3+"), shares.keys.toList())
        assertEquals(1.0, shares.values.sumOf { it as Double }, 0.001)
    }

    @Test
    fun theChecksTablesAtMostIsThePublishedCitiesOwnFigure() {
        // A city's own unit's figure (its own point and its reach, ruling R270), never the entry-wide worst, which another
        // place's reach holds and no page shows (final review I1). Algiers' seat, since Kazan's page is held while its
        // reach's figure awaits the owner (below).
        val algiers = city(
            "algiers-algeria", "DZ", 36.73225, 3.08746, "Africa/Algiers", linkedMapOf("en" to "Algiers"), admin1 = "Algiers", id = 2507480,
        )
        val built = document.build(listOf(algiers), friday)
        val row = built.map("proof").list("published").single()
        val stamp = stamps.getValue("dz.marw")
        val own = stamp.worstStarts(stamp.unitEvents("16")!!)!!
        assertEquals("dz.marw", row["entry"])
        assertEquals(own, row["atMost"])
        assertEquals(own, built.list("cities").single().map("proof")["atMost"])
        assertTrue(stamp.worstStarts(stamp.events)!! > own)
    }

    @Test
    fun aCityWhoseUnitReadsOverTheCeilingHasItsPageOnceTheOwnerRuled() {
        // Ruling R270: a unit whose reach was measured over ReachRows.CEILING has no page until the owner rules on it, as a
        // release has none. Kazan's reach meets a white-night onset (DUM RT, Fajr about 135 min); ruling R291 (16 Nov 2026)
        // accepted its figures, so its page is back. ProvenTest holds the rule both ways, by the map it is given.
        val kazan = city("kazan-russia", "RU", 55.78874, 49.12214, "Europe/Moscow", linkedMapOf("en" to "Kazan"), admin1 = "Tatarstan Republic")
        val built = document.build(listOf(kazan), friday)
        assertTrue(ReachRows.unruled("ru.dumrt", "kazan").isEmpty(), ReachRows.unruled("ru.dumrt", "kazan").toString())
        assertEquals(1, built.list("cities").size)
        assertTrue(built.list("held").isEmpty(), built.list("held").toString())
    }

    @Test
    fun theProofSaysThroughWhenTheCheckedRunHoldingTheDaysShownEnds() {
        // Ruling R115: "through" is the end of the checked run the shown days sit in, not the stamp's
        // last date beyond a hole.
        @Suppress("UNCHECKED_CAST")
        val root = LinkedHashMap(Json.parse(official.resolve("stamps/gb.london.lupt.json").readText()) as Map<String, Any?>)
        @Suppress("UNCHECKED_CAST")
        val units = LinkedHashMap(root["units"] as Map<String, Any?>)
        @Suppress("UNCHECKED_CAST")
        val unit = LinkedHashMap(units["gb.london.lupt"] as Map<String, Any?>)
        unit["checked"] = listOf("2026-01-01..2026-10-31", "2027-01-01..2027-12-31")
        units["gb.london.lupt"] = unit
        root["units"] = units
        val holed = Document(strings, mapOf("gb.london.lupt" to Stamp(root)), official, ruled = AcceptedReach.ALL)
        val city = holed.city(london, friday)
        assertEquals("2026-10-31", city.map("proof")["through"])
        assertEquals(
            "Checked against London Unified’s published timetable through 31 October 2026.",
            city.map("pages").map("en").map("strings")["checkedThrough"],
        )
        val row = holed.build(listOf(london), friday).map("proof").list("published").single()
        assertEquals("2026-10-31", row["through"])
        assertEquals("31 October 2026", row.map("throughText")["en"])
    }

    // ── Ruling R116: the document carries only the months the page shows ──

    @Test
    fun aCityWhoseNextMonthIsUncheckedCarriesItsCurrentMonthAlone() {
        // Built at the first run of 1 October: Diyanet's captures reach 1 November, so İstanbul's page
        // is October alone — the months, the facts' days and every page's days — and the document
        // says why. Türkiye keeps one clock all year, so no page mentions a change. The stamps are that
        // morning's (StampsAsOf), so the case stands however far the monitor has proven Diyanet since.
        val october = Instant.parse("2026-10-01T06:07:00Z")
        val built = Document(strings, StampsAsOf.firstOctober(official, stamps), official, ruled = AcceptedReach.ALL).build(listOf(istanbul, london), october)
        assertEquals(emptyList<Map<String, Any?>>(), built.list("held"))
        val city = built.list("cities").first { it["slug"] == "istanbul-turkiye" }
        assertEquals(listOf(linkedMapOf<String, Any?>("year" to 2026, "month" to 10, "days" to 31)), city.list("months"))
        assertEquals((1..31).map { LocalDate(2026, 10, it).toString() }, city.list("days").map { it["date"] })
        assertEquals(mapOf("timetable" to "tr.diyanet", "day" to "2026-11-02"), city["nextUnchecked"])
        assertEquals("2026-11-01", city.map("proof")["through"])
        assertNull(city["excused"])
        for (language in listOf("en", "tr")) {
            val page = city.map("pages").map(language)
            assertEquals(1, page.list("months").size, language)
            assertEquals(31, page.list("days").size, language)
            assertEquals(emptyList<Map<String, Any?>>(), page.list("clockChanges"), language)
        }
        assertEquals("October 2026", city.map("pages").map("en").list("months").single()["title"])
        // London is checked through December (its 2026 proof): October and November, and nothing to say.
        val london = built.list("cities").first { it["slug"] == "london-uk" }
        assertEquals(listOf(10, 11), london.list("months").map { it["month"] })
        assertEquals(61, london.list("days").size)
        assertNull(london["nextUnchecked"])
    }

    @Test
    fun aCautiousCityShowsAMonthWithAMembersFaultDaysExcusedAndSaysSo() {
        // Ruling R117: IFT's table is wrong on nine November days (recorded in ca-toronto.tsv); on them
        // IIT's and MAC's tables are checked, so from 1 October Toronto shows October and November, and
        // the document names the excused days for the build's notice.
        val city = document.city(toronto, Instant.parse("2026-10-01T06:07:00Z"))
        assertEquals(listOf(10, 11), city.list("months").map { it["month"] })
        assertNull(city["nextUnchecked"])
        assertEquals(
            listOf(mapOf("timetable" to "ca.ift (a member of ca.toronto)", "why" to "recorded faults", "days" to 9)),
            city["excused"],
        )
    }

    @Test
    fun aCityShownWithBothMonthsSaysNothingIsUnchecked() {
        val city = document.city(toronto, friday) // September and October, both checked
        assertEquals(listOf(9, 10), city.list("months").map { it["month"] })
        assertNull(city["nextUnchecked"])
    }

    @Test
    fun everyDayCarriesItsLongWeekdayForTheCalendarLeaf() {
        // The Today card shows the page's last day as a calendar leaf on its last evening (the next
        // prayer is on no day the page carries), so each day has the leaf's weekday as `today` does.
        val page = page(london, "en")
        assertEquals("Tuesday", page.list("days")[0]["weekdayLong"])
        assertEquals("Tue", page.list("days")[0]["weekday"])
        assertEquals(page.map("today")["weekday"], page.list("days")[dayIndex(LocalDate(2026, 9, 25))]["weekdayLong"])
        assertEquals("الجمعة", page(london, "ar").list("days")[dayIndex(LocalDate(2026, 9, 25))]["weekdayLong"])
    }

    @Test
    fun aHeldCityIsListedWithItsReasonAndNotBuilt() {
        val built = document.build(listOf(tripoli, london), friday)
        assertEquals(listOf("london-uk"), built.list("cities").map { it["slug"] })
        assertEquals(listOf(mapOf("slug" to "tripoli-libya", "reason" to "class D_AUTHORITY is not proven")), built.list("held"))
        // A held city still builds on its own (for these tests), with no proof to show.
        assertNull(document.city(tripoli, friday)["proof"])
        assertEquals("D_AUTHORITY", document.city(tripoli, friday)["entryClass"])
    }

    // ── Ruling R341: a city that has had its page and whose current month is not wholly checked ──

    private val stood = LocalDate(2026, 11, 28)
    private val january = Instant.parse("2027-01-01T12:07:00Z")

    /** [cities] built at [now] with [entries] checked no further than [last]. */
    private fun waitingFor(
        entries: List<String>, last: LocalDate, now: Instant, vararg cities: City, notOut: List<NotOut> = emptyList(),
    ): Map<String, Any?> = Document(
        strings, StampsAsOf.endingOn(official, stamps, entries, last), official, ruled = AcceptedReach.ALL, notOut = notOut,
    ).build(cities.toList(), now)

    private val clockInAnyDigits = Regex("[0-9\u0660-\u0669\u06F0-\u06F9\u09E6-\u09EF]{1,2}:[0-9\u0660-\u0669\u06F0-\u06F9\u09E6-\u09EF]{2}")

    @Test
    fun aCityWhosePageStoodAndWhoseCheckedDaysEndedWaits() {
        val built = document.build(listOf(london.copy(stood = stood)), january)
        assertEquals(emptyList<Map<String, Any?>>(), built.list("cities"))
        assertEquals(emptyList<Map<String, Any?>>(), built.list("held"))
        val city = built.list("waiting").single()
        assertEquals("london-uk", city["slug"])
        assertEquals("gb.london.lupt", city["method"])
        assertEquals(mapOf("timetables" to listOf("gb.london.lupt"), "last" to "2026-12-31", "first" to "2027-01-01"), city["gap"])
        // Its page has no time, no day and no figure of the proof: the keys are held, so none can come in unseen.
        assertEquals(
            setOf(
                "slug", "id", "country", "region", "latitude", "longitude", "languages", "method", "entryClass", "republisher",
                "partlyRepublisher", "qibla", "gap", "labels", "pages",
            ),
            city.keys,
        )
        for (language in listOf("en", "ar")) {
            assertEquals(
                setOf(
                    "locale", "digits", "city", "country", "method", "members", "qibla", "qiblaDetail", "bearing", "distance", "month", "through",
                    "partly", "strings", "notOut",
                ),
                city.map("pages").map(language).keys, language,
            )
        }
        assertNull(clockInAnyDigits.find(Json.write(built["waiting"])))
        val page = city.map("pages").map("en")
        assertEquals("January 2027", page["month"])
        assertEquals("31 December 2026", page["through"])
        assertEquals(false, page["partly"])
        assertEquals("London Unified", page["method"])
        assertEquals(document.city(london, friday).map("pages").map("en")["qiblaDetail"], page["qiblaDetail"])
        assertEquals(document.city(london, friday)["labels"], city["labels"])
        assertEquals(
            mapOf(
                "appSays" to "Taqwa calculates the times for London by the London Unified method, with a safety margin.",
                "notAffiliated" to "Taqwa is not affiliated with London Unified.",
            ),
            page["strings"],
        )
    }

    @Test
    fun aCityWithNoDayOnRecordIsHeldAsBefore() {
        val built = document.build(listOf(london), january)
        assertEquals(emptyList<Map<String, Any?>>(), built.list("waiting"))
        assertEquals(listOf(setOf("slug", "reason")), built.list("held").map { it.keys })
        assertTrue((built.list("held").single()["reason"] as String).startsWith("gb.london.lupt: no checked table day"))
    }

    @Test
    fun aCityHeldForAnotherReasonWaitsForNothingThoughItsPageStood() {
        val built = document.build(listOf(tripoli.copy(stood = stood)), january)
        assertEquals(emptyList<Map<String, Any?>>(), built.list("waiting"))
        assertEquals(
            listOf(mapOf("slug" to "tripoli-libya", "reason" to "class D_AUTHORITY is not proven", "stood" to "2026-11-28")),
            built.list("held"),
        )
    }

    @Test
    fun aCityWaitsThoughNoDayWasCheckedBefore() {
        // A unit of its own whose rows begin inside the month: the day on record decides, not the stamps.
        val late = stamps + ("gb.london.lupt" to StampsAsOf.checkedOn(official, "gb.london.lupt", "2027-01-10..2027-12-31"))
        val city = Document(strings, late, official, ruled = AcceptedReach.ALL).build(listOf(london.copy(stood = stood)), january).list("waiting").single()
        assertEquals(mapOf("timetables" to listOf("gb.london.lupt"), "last" to null, "first" to "2027-01-01"), city["gap"])
        assertNull(city.map("pages").map("en")["through"])
    }

    @Test
    fun theClassIsTheTimetablesOwnWhateverTheAppSaysOfTheDay() {
        // On a day nothing was compared on, the engine calls Egypt's table its published method (ruling R275); on a day
        // that was, a checked timetable. The page's words are the same on both.
        val egypt = listOf("eg.esa")
        val far = Instant.parse("2035-06-15T12:07:00Z")
        assertEquals(EntryClass.D_AUTHORITY, Timetable().source(cairo, LocalDate(2035, 6, 15)).effective.entryClass)
        val march = LocalDate(2027, 3, 10)
        assertEquals("B", waitingFor(egypt, march, far, cairo.copy(stood = stood)).list("waiting").single()["entryClass"])
        assertEquals("B", waitingFor(egypt, march, Instant.parse("2027-03-01T12:07:00Z"), cairo.copy(stood = stood)).list("waiting").single()["entryClass"])
        assertEquals("C", document.build(listOf(toronto.copy(stood = stood)), january).list("waiting").single()["entryClass"])
    }

    @Test
    fun theLastDayCheckedIsInEachPagesOwnCalendarFormAndDigits() {
        val amman = city("amman-jordan", "JO", 31.95522, 35.94503, "Asia/Amman", linkedMapOf("en" to "Amman", "ar" to "عمان"))
        val end = LocalDate(2026, 12, 31)
        val jordan = waitingFor(listOf("jo.awqaf"), end, january, amman.copy(stood = stood)).list("waiting").single().map("pages")
        assertEquals("٣١ كانون الأول ٢٠٢٦", jordan.map("ar")["through"])
        assertEquals("كانون الثاني ٢٠٢٧", jordan.map("ar")["month"])
        val canada = document.build(listOf(toronto.copy(stood = stood)), january).list("waiting").single().map("pages")
        assertEquals("December 31, 2026", canada.map("en")["through"])
    }

    @Test
    fun aMonthCheckedInPartSaysSoWithItsLastDay() {
        val march = waitingFor(listOf("eg.esa"), LocalDate(2027, 3, 10), Instant.parse("2027-03-01T12:07:00Z"), cairo.copy(stood = stood))
            .list("waiting").single()
        assertEquals(mapOf("timetables" to listOf("eg.esa"), "last" to "2027-03-10", "first" to "2027-03-11"), march["gap"])
        assertEquals("١٠ مارس ٢٠٢٧", march.map("pages").map("ar")["through"])
        assertEquals(true, march.map("pages").map("ar")["partly"])
    }

    @Test
    fun aCautiousCityNamesItsTimetablesAndLeavesTheReasonToThePage() {
        val page = document.build(listOf(toronto.copy(stood = stood)), january).list("waiting").single().map("pages").map("en")
        assertEquals(document.city(toronto, friday).map("pages").map("en")["members"], page["members"])
        // The app's own sentence, "shows each prayer once they have all begun it", is a fact only of days that were checked:
        // the page has its own, of the method (`waiting_app_cautious`).
        assertEquals(mapOf("appSays" to "", "notAffiliated" to ""), page["strings"])
    }

    @Test
    fun aLineKeptByHandIsSaidInEachLanguage() {
        val file = java.io.File.createTempFile("not-out", ".tsv").apply { writeText("ca.ift\t2027\t2026-12-25\tseen\nca.mac\t2027-02\t2026-12-25\tseen\n") }
        val lines = NotOut.load(file)
        val ends = LocalDate(2026, 12, 31)
        val members = listOf("ca.toronto", "ca.ift", "ca.iit", "ca.mac")
        val pages = waitingFor(members, ends, january, toronto.copy(stood = stood), notOut = lines).list("waiting").single().map("pages")
        assertEquals(
            listOf(mapOf("authority" to "Islamic Foundation Toronto", "period" to "2027", "looked" to "December 25, 2026")),
            pages.map("en")["notOut"],
        )
        val urdu = pages.map("ur").list("notOut").single()
        assertEquals("اسلامک فاؤنڈیشن ٹورانٹو", urdu["authority"])
        // A month is written as the page writes its months; a line 36 days old says nothing.
        val february = waitingFor(members, ends, Instant.parse("2027-02-01T18:07:00Z"), toronto.copy(stood = stood), notOut = NotOut.load(file.apply { writeText("ca.mac\t2027-02\t2027-01-25\tseen\nca.ift\t2027\t2026-12-25\tseen\n") }))
        assertEquals(listOf("February 2027"), february.list("waiting").single().map("pages").map("en").list("notOut").map { it["period"] })
    }

    @Test
    fun thePageIsBackAtTheFirstBuildWhoseStampsCoverTheMonth() {
        val city = london.copy(stood = stood)
        val gone = document.build(listOf(city), january)
        assertEquals(listOf("london-uk"), gone.list("waiting").map { it["slug"] })
        val covered = stamps + ("gb.london.lupt" to StampsAsOf.checkedOn(official, "gb.london.lupt", "2026-01-01..2027-01-31"))
        val back = Document(strings, covered, official, ruled = AcceptedReach.ALL).build(listOf(city), january)
        assertEquals(listOf("london-uk"), back.list("cities").map { it["slug"] })
        assertEquals(emptyList<Map<String, Any?>>(), back.list("waiting"))
        assertEquals(gone.list("waiting").single()["languages"], back.list("cities").single()["languages"])
    }

    @Test
    fun aWaitingCityChangesNothingOfAnother() {
        val alone = document.build(listOf(istanbul.copy(stood = stood)), january)
        val beside = document.build(listOf(london.copy(stood = stood), istanbul.copy(stood = stood)), january)
        assertEquals(listOf("istanbul-turkiye"), beside.list("cities").map { it["slug"] })
        assertEquals(Json.write(alone["cities"]), Json.write(beside["cities"]))
        assertEquals(Json.write(alone["proof"]), Json.write(beside["proof"]))
    }

    @Test
    fun aPublishedCityWithNoDayOnRecordIsNamed() {
        val built = document.build(listOf(london, istanbul.copy(stood = stood)), Instant.parse("2026-11-20T12:07:00Z"))
        assertEquals(listOf("london-uk"), built["unrecorded"])
    }

    @Test
    fun aPageInsideAnotherCitysUnitNamesTheCityWhoseTableItFollowsAsTheAppDoes() {
        // The app's Balykshi takes QMDB's Atyrau (its unit's city, GeoNames 610529): the app's About names Atyrau, in
        // the reader's language, and so does the page; Atyrau's own page names itself.
        val balykshi = city("balykshi-kazakhstan", "KZ", 47.06667, 51.86667, "Asia/Atyrau", linkedMapOf("en" to "Balykshi", "ar" to "بالىقشى"), id = 610445)
        assertEquals("Kazakh Muftiate publishes the prayer times used in Atyrau.", page(balykshi, "en").map("strings")["whoPublishesBody"])
        val arabic = page(balykshi, "ar").map("strings")["whoPublishesBody"] as String
        assertTrue("أتيراو" in arabic && "بالىقشى" !in arabic, arabic)
        val atyrau = city("atyrau-kazakhstan", "KZ", 47.1048, 51.88427, "Asia/Atyrau", linkedMapOf("en" to "Atyrau City"), id = 610529)
        assertEquals("Kazakh Muftiate publishes the prayer times used in Atyrau City.", page(atyrau, "en").map("strings")["whoPublishesBody"])
    }

    @Test
    fun aTimetableReadFromARepublishersCopySaysWhoseCopyItWasCheckedAgainst() {
        // Finding F26 of the audit of 12 Nov 2026: Kemenag's kab/kota tables were read from the myQuran API, not from
        // Kemenag's own pages, and the page says so in the app's own sentence; a timetable read at its source does not.
        val jakarta = city("jakarta-indonesia", "ID", -6.21462, 106.84513, "Asia/Jakarta", linkedMapOf("en" to "Jakarta", "id" to "Jakarta"), id = 1642911)
        val pages = Document(strings, Stamp.load(official.resolve("stamps")), official).city(jakarta, friday).map("pages")
        for (language in listOf("en", "id")) {
            val sentence = pages.map(language).map("strings")["checkedThrough"] as String
            val through = sentence.substringAfterLast(if (language == "en") "through " else "hingga ").removeSuffix(".")
            assertEquals(strings.format(language, "about_checked_through_copy", "Kemenag", through, "myQuran"), sentence)
            assertTrue("myQuran" in sentence, sentence)
        }
        assertFalse("myQuran" in page(london, "en").map("strings")["checkedThrough"] as String)
    }

    @Test
    fun everySentenceOfARepublishedTimetablesPageThatNamesTheComparisonSaysWhoseCopy() {
        // The tile under the nought ("starts before Kemenag's") names the same comparison as the sentence above, and
        // the document carries the republisher for the site's own sentences (the description, "replays", the checks page).
        val jakarta = city("jakarta-indonesia", "ID", -6.21462, 106.84513, "Asia/Jakarta", linkedMapOf("en" to "Jakarta", "id" to "Jakarta"), id = 1642911)
        val document = Document(strings, Stamp.load(official.resolve("stamps")), official, ruled = AcceptedReach.ALL)
        val city = document.city(jakarta, friday)
        assertEquals("myQuran", city["republisher"])
        for (language in listOf("en", "id")) {
            val never = city.map("pages").map(language).map("strings")["statNever"] as String
            assertEquals(strings.format(language, "about_stat_never_before_copy", "Kemenag", "myQuran"), never)
            assertTrue("myQuran" in never, never)
        }
        val elsewhere = document.city(london, friday)
        assertNull(elsewhere["republisher"])
        assertFalse("myQuran" in elsewhere.map("pages").map("en").map("strings")["statNever"] as String)
        for (language in SITE_LANGUAGES) {
            for (key in listOf("about_stat_never_before_copy", "about_checked_so_far_with_data_copy", "about_checked_through_copy")) {
                val filled = strings.format(language, key, "A", "B", "C", "myQuran")
                assertTrue("myQuran" in filled || key != "about_checked_so_far_with_data_copy", "$language $key: $filled")
            }
            assertTrue("myQuran" in strings.format(language, "about_stat_never_before_copy", "Kemenag", "myQuran"), language)
            assertTrue("myQuran" in strings.format(language, "about_checked_so_far_with_data_copy", "1", "Kemenag", "2", "myQuran"), language)
        }
    }

    @Test
    fun thePageStringsAreTheAppsSentencesFilledForTheCity() {
        val page = page(london, "en")
        assertEquals("Standard", page["otherSchool"])
        assertEquals(emptyList<String>(), page["members"])
        val s = page.map("strings")
        assertEquals("London Unified timetable", s["whoseTitle"])
        assertEquals("Taqwa is not affiliated with London Unified.", s["notAffiliated"])
        assertEquals("Checked against London Unified’s published timetable through 31 December 2026.", s["checkedThrough"])
        assertEquals("Who publishes them", s["whoPublishes"])
        assertEquals("London Unified publishes the prayer times used in London (M25).", s["whoPublishesBody"])
        assertEquals("How Taqwa reproduces them", s["howReproduces"])
        val intro = s["methodIntro"] as String
        assertTrue(intro.startsWith("The way London Unified calculates: dawn (Fajr) at a twilight angle") && intro.endsWith("down)."), intro)
        assertEquals("How it was checked", s["howChecked"])
        assertEquals(lupt.placeDays.toString(), s["statDaysValue"]) // the app's localizedDigits: no thousands grouping ("4015")
        // "one place" where the stamp holds one (the second audit's G11), as the app's tile says it.
        assertEquals(if (lupt.places == 1) "days at one place" else "days at ${lupt.places} places", s["statDays"])
        assertEquals("starts before London Unified’s", s["statNever"])
        assertEquals("$luptAtMost min", s["statMinutes"])
        assertEquals("at most after", s["statAtMost"])
        assertEquals("", s["cautiousBody"])
        assertEquals("", s["maghribGuard"])
        assertEquals("", s["maghribGuardTemplate"])
        assertEquals("", s["maghribNoSunsetTemplate"])
        assertEquals("Which timetable decides each time today", s["whichDecides"])
        assertEquals("Match my mosque", s["matchMosque"])
        assertEquals("Set by rule", s["setByRule"])
        assertTrue((s["polarLine"] as String).startsWith("The sun does not rise or set here today"))
        assertEquals("Stop eating by {time} today.", s["stopEating"])
        // The Arabic page says the same in the app's Arabic.
        val ar = page(london, "ar").map("strings")
        assertEquals(strings.format("ar", "prayer_whose_checked_title", strings.get("ar", "authority_london_unified")), ar["whoseTitle"])
    }

    @Test
    fun aCautiousPageNamesItsMembersAndClaimsNoAtMostFigure() {
        val city = document.city(toronto, friday)
        assertEquals("C", city["entryClass"])
        assertNull(city["unitId"])
        assertNull(city["unitName"])
        val proof = city.map("proof")
        assertEquals(true, proof["cautious"])
        assertNull(proof["atMost"]) // ruling R105
        val stamp = stamps.getValue("ca.toronto") // 1,400 days at 6 places on 12 October 2026
        assertEquals(stamp.placeDays, proof["placeDays"])
        val page = city.map("pages").map("en")
        val members = listOf("Islamic Foundation Toronto", "Islamic Institute", "MAC Masjid")
        assertEquals(members, page["members"])
        assertEquals("Standard", page["otherSchool"]) // Toronto's school is not known: the later (Hanafi) Asr leads
        val s = page.map("strings")
        assertEquals("Cautious times", s["whoseTitle"])
        assertEquals("", s["methodIntro"])
        assertEquals("", s["statMinutes"])
        assertEquals("", s["statAtMost"])
        assertEquals("", s["statNever"])
        assertEquals(if (stamp.places == 1) "days at one place" else "days at ${stamp.places} places", s["statDays"])
        assertEquals(stamp.placeDays.toString(), s["statDaysValue"])
        assertEquals(
            "Mosques in Toronto follow different timetables in good faith, and none is followed by most. " +
                "Taqwa combines Islamic Foundation Toronto, Islamic Institute, MAC Masjid: each prayer once all have begun it.",
            s["cautiousBody"],
        )
        // The app's cautious About screen's proof sentence and second tile (rulings R111 and R112):
        // no date, and the tile names the timetable that decides each start.
        assertEquals("Checked against the timetables followed here.", s["checkedThrough"])
        assertEquals("starts before the timetable that decides it", s["statNeverAny"])
        assertEquals(strings.get("ur", "about_cautious_checked"), page(toronto, "ur").map("strings")["checkedThrough"])
        assertEquals(strings.get("ur", "about_stat_never_before_decider"), page(toronto, "ur").map("strings")["statNeverAny"])
        // The built day's members, seven epochs and seven clocks each, each one's Maghrib from the sun, and the far-north
        // guard's sentence only on a day a member's Maghrib is after the one shown (ruling R155: never at Toronto).
        val todayIndex = dayIndex(LocalDate(2026, 9, 25))
        val dayMembers = city.list("days")[todayIndex]["members"] as List<*>
        assertEquals(3, dayMembers.size)
        assertTrue(dayMembers.all { (it as List<*>).size == 7 && it.all { e -> e is Long } }, dayMembers.toString())
        val pageMembers = page.list("days")[todayIndex]["members"] as List<*>
        assertTrue(pageMembers.all { (it as List<*>).size == 7 && it.all { c -> clock.matches(c as String) } }, pageMembers.toString())
        val bySun = city.list("days")[todayIndex]["maghribBySun"] as List<*>
        assertEquals(dayMembers.map { (it as List<*>)[4] }, bySun)
        val guard = city.list("days")[todayIndex]["guard"] as Boolean
        val sentence = s["maghribGuard"] as String
        assertEquals(guard, sentence.isNotEmpty(), sentence)
        assertFalse(guard, sentence)
        assertEquals(true, city.list("days")[todayIndex]["sunSets"])
        assertEquals(strings.get("en", "about_cautious_maghrib_guard"), s["maghribGuardTemplate"])
        assertEquals(strings.get("en", "about_cautious_maghrib_no_sunset"), s["maghribNoSunsetTemplate"])
    }

    @Test
    fun aFarNorthGuardDaySaysTheGuardsSentenceAndCarriesEachMembersMaghribFromTheSun() {
        // Ruling R155 at Trondheim in December: Diyanet's five-hour winter day holds its own Maghrib later than the sun
        // gives it, and Diyanet is not the most followed (IRN is), so the Maghrib shown is the latest from the sun and
        // Diyanet's own is later. No page city is this far north; the generator says it as the app does all the same.
        val trondheim = city("trondheim-norway", "NO", 63.43049, 10.39506, "Europe/Oslo", linkedMapOf("en" to "Trondheim"))
        val city = document.city(trondheim, Instant.parse("2026-12-17T00:07:00Z"))
        val day = city.list("days")[dayIndex(LocalDate(2026, 12, 17))]
        assertEquals(true, day["guard"])
        val members = day["members"] as List<*>
        val bySun = day["maghribBySun"] as List<*>
        val shown = (day["epochs"] as List<*>)[Prayer.MAGHRIB.ordinal]
        assertTrue(members.any { ((it as List<*>)[4] as Long) > (shown as Long) }, "a member's own Maghrib after the one shown")
        assertTrue(shown in bySun, "the Maghrib shown is a member's from the sun: $shown in $bySun")
        val page = city.map("pages").map("en")
        val sentence = page.map("strings")["maghribGuard"] as String
        assertTrue(sentence.startsWith("Maghrib is the exception today: it follows the sun, as "), sentence)
        assertTrue(sentence.endsWith(", set by a high-latitude rule."), sentence)
        assertEquals(true, day["sunSets"])
    }

    @Test
    fun aGuardDayWithoutASunsetSaysSoAndCountsNoMembersMaghribFromTheSun() {
        // Ruling R155 at Bodø under the midnight sun: the real sun does not set, so no member's Maghrib counts as from
        // the sun and only the most-followed member's own stands; About's second sentence says so, never "it follows
        // the sun" (the app's maghribGuardToday), and the page's script picks the same template from `sunSets`.
        val bodo = city("bodo-norway", "NO", 67.28, 14.405, "Europe/Oslo", linkedMapOf("en" to "Bodø"))
        val city = document.city(bodo, Instant.parse("2027-06-04T00:07:00Z"))
        val day = city.list("days")[dayIndex(LocalDate(2027, 6, 4))]
        assertEquals(false, day["sunSets"])
        assertEquals(true, day["guard"])
        assertTrue((day["maghribBySun"] as List<*>).all { it == null }, day["maghribBySun"].toString())
        val sentence = city.map("pages").map("en").map("strings")["maghribGuard"] as String
        assertTrue(sentence.startsWith("Maghrib is the exception today, as there is no sunset here: it follows "), sentence)
    }

    @Test
    fun everyDayCarriesTheDetailFieldsAsEpochsAndAsClocks() {
        val city = document.city(london, friday)
        val day = city.list("days")[0]
        val epochs = day["epochs"] as List<*>
        assertTrue((day["asrOther"] as Long) < (epochs[3] as Long))
        assertTrue((day["endOfEating"] as Long) <= (epochs[0] as Long))
        assertTrue((day["sunset"] as Long) <= (epochs[4] as Long))
        assertTrue(day["imsak"] == null || day["imsak"] is Long)
        assertEquals(emptyList<Int>(), day["setByRule"])
        assertEquals(false, day["polar"])
        assertEquals(false, day.containsKey("members"))
        val pageDay = city.map("pages").map("en").list("days")[0]
        assertTrue(clock.matches(pageDay["asrOther"] as String))
        assertTrue(clock.matches(pageDay["endOfEating"] as String))
        assertTrue(pageDay["imsak"] == null || clock.matches(pageDay["imsak"] as String))
        assertEquals(emptyList<String>(), pageDay["setByRule"])
    }

    @Test
    fun theDocumentsProofComesFromTheStampsAndTheGateFiles() {
        val built = document.build(listOf(toronto, tripoli, london), friday)
        val proof = built.map("proof")
        assertEquals(stamps.size, proof["entries"])
        // Each printed day once across the entries, each published table at one entry (the review round of 14 Nov 2026).
        assertEquals(stamps.values.sumOf { it.placeDays - it.sharedDays }, proof["placeDays"])
        assertEquals(stamps.values.sumOf { it.heldOutDays }, proof["heldOutDays"])
        assertEquals(stamps.values.sumOf { it.ramadanDays }, proof["ramadanDays"])
        assertEquals(stamps.values.sumOf { it.early() }, proof["earlyStarts"])
        assertEquals(stamps.values.sumOf { it.lateEnds() }, proof["lateEnds"])
        assertEquals(stamps.values.count { it.broken != 0 }, proof["brokenStamps"])
        assertEquals(stamps.values.sumOf { it.tables }, proof["tables"])
        assertTrue((proof["tables"] as Int) <= ProofTotals.gateTables(official), "never more than the publications the gate reads")
        assertEquals(ProofTotals.surveyCalendars(official), proof["surveyCalendars"])
        val published = proof.list("published")
        assertEquals(listOf("ca.toronto", "gb.london.lupt"), published.map { it["entry"] })
        val london = published[1]
        assertEquals("B", london["class"])
        assertEquals(lupt.placeDays, london["placeDays"])
        assertEquals(lupt.places, london["places"])
        assertEquals(lupt.first.toString(), london["first"])
        assertEquals("2026-12-31", london["through"])
        assertEquals(luptAtMost, london["atMost"])
        assertEquals("London Unified", london.map("names")["en"])
        assertEquals(SITE_LANGUAGES.toSet(), london.map("names").keys)
        assertEquals("31 December 2026", london.map("throughText")["en"])
        val toronto = published[0]
        assertEquals("C", toronto["class"])
        assertNull(toronto["atMost"]) // a cautious entry claims no "at most" (ruling R105); the page renders "—"
        assertEquals("Cautious times", toronto.map("names")["en"])
        // Ruling R115: the row says through the end of the days covered at Toronto. Ruling R117: IFT's
        // fault days in November are covered (IIT's and MAC's tables are checked on them), so through
        // the members' December. Ruling R114: the checks page has no country, so the date reads in the
        // language's own form — British order, not en-CA's "December 31, 2026".
        assertEquals("2026-12-31", toronto["through"])
        assertEquals("31 December 2026", toronto.map("throughText")["en"])
        assertEquals(Formats.forLanguage("ar").longDate(LocalDate(2026, 12, 31)), toronto.map("throughText")["ar"])
        assertEquals(1, built.list("held").size)
        // The checks page counts every timetable in the gate's figures, so it says which of them were read from a
        // republisher's copy, with or without a page; a row on the page carries its republisher too (finding F26).
        val republished = Registry.entries.filter { it.republisher != null && it.id in stamps }
        assertEquals(republished.map { it.id }, proof.list("republished").map { it["entry"] })
        assertEquals(republished.map { it.republisher }, proof.list("republished").map { it["republisher"] })
        for (row in proof.list("republished")) assertEquals(SITE_LANGUAGES.toSet(), row.map("names").keys)
        assertTrue(published.all { it["republisher"] == Registry.byId(it["entry"] as String)?.republisher })
        val jakarta = city("jakarta-indonesia", "ID", -6.21462, 106.84513, "Asia/Jakarta", linkedMapOf("en" to "Jakarta", "id" to "Jakarta"), id = 1642911)
        val row = document.build(listOf(jakarta), friday).map("proof").list("published").single()
        assertEquals("id.kemenag", row["entry"])
        assertEquals(Registry.byId("id.kemenag")?.republisher, row["republisher"])
    }
}

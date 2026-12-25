package world.taqwa.timetables

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import world.taqwa.app.prayer.engine.registry.Place
import world.taqwa.app.prayer.engine.registry.TimedEvent
import world.taqwa.app.prayer.engine.registry.data.ReachLimits
import world.taqwa.timetables.gate.GateManifest
import world.taqwa.timetables.units.ReachRows
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The proven rule (spec §2, rulings R101, R115 and R116), clause by clause, against the committed
 * stamps, and which of its two months a page shows.
 * Only entries no other track rewrites tonight are pinned by figure (gb.london.lupt, ca.toronto,
 * ly.awqaf, eg.esa, tr.diyanet); the totals are computed from the files, never typed. What the
 * weekly monitor's prove grows (place-days, places, how far a table is checked) is pinned as a
 * floor, never exactly: prove only adds rows (docs/MONITOR.md). The dates pinned here are the
 * tables' own coverage — dates only, never a time (ruling R69).
 */
class ProvenTest {
    private val official = TestPaths.repoRoot.resolve("tools/timetables/official")
    private val stamps = Stamp.load(official.resolve("stamps"))
    private val timetable = Timetable()

    private fun city(slug: String, cc: String, lat: Double, lon: Double, zone: String, admin1: String? = null) = City(
        slug = slug, id = 1, countryCode = cc, region = "europe", latitude = lat, longitude = lon, timeZone = zone,
        languages = listOf("en"), featured = emptySet(), names = mapOf("en" to slug), admin1 = admin1,
    )

    private val london = city("london-uk", "GB", 51.50853, -0.12574, "Europe/London", "England")
    private val toronto = city("toronto-canada", "CA", 43.70643, -79.39864, "America/Toronto", "Ontario")
    private val istanbul = city("istanbul-turkiye", "TR", 41.01384, 28.94966, "Europe/Istanbul", "Istanbul")
    private val sep1 = LocalDate(2026, 9, 1)
    private val sep30 = LocalDate(2026, 9, 30)
    private val oct1 = LocalDate(2026, 10, 1)
    private val oct31 = LocalDate(2026, 10, 31)
    private val nov1 = LocalDate(2026, 11, 1)

    private fun place(city: City) = Place(city.latitude, city.longitude, city.timeZone, city.countryCode, city.admin1)

    /** The month of [first] and the next, whole: the two a page may show when built in [first]'s month. */
    private fun months(first: LocalDate): List<ClosedRange<LocalDate>> {
        val start = LocalDate(first.year, first.month, 1)
        val next = start.plus(1, DateTimeUnit.MONTH)
        return listOf(start..next.minus(1, DateTimeUnit.DAY), next..next.plus(1, DateTimeUnit.MONTH).minus(1, DateTimeUnit.DAY))
    }

    /** A city's verdict, every measured reach figure accepted ([AcceptedReach]): the R270 hold has its own cases below. */
    private fun verdict(city: City, first: LocalDate = sep1, with: Map<String, Stamp> = stamps) =
        Proven.verdict(timetable.source(city, first).effective, place(city), with, months(first), AcceptedReach.ALL)

    /** The committed stamp of [entry] with [edit] applied to its parsed JSON (numbers are Longs). */
    @Suppress("UNCHECKED_CAST")
    private fun stamp(entry: String, edit: (MutableMap<String, Any?>) -> Unit): Stamp {
        val root = LinkedHashMap(Json.parse(official.resolve("stamps/$entry.json").readText()) as Map<String, Any?>)
        edit(root)
        return Stamp(root)
    }

    /** London's stamp with its unit's checked runs replaced. */
    @Suppress("UNCHECKED_CAST")
    private fun londonChecked(vararg runs: String) = stamp("gb.london.lupt") { root ->
        val units = LinkedHashMap(root["units"] as Map<String, Any?>)
        val unit = LinkedHashMap(units["gb.london.lupt"] as Map<String, Any?>)
        unit["checked"] = runs.toList()
        units["gb.london.lupt"] = unit
        root["units"] = units
    }

    /**
     * Toronto's stamp with its members' checked runs by point replaced, and [excused] — by member,
     * by point, the runs a gate file excuses as faults there (ruling R117).
     */
    private fun torontoMembers(
        vararg members: Pair<String, Map<String, List<String>>>,
        excused: Map<String, Map<String, List<String>>> = emptyMap(),
    ) = stamp("ca.toronto") { root ->
        root["members"] = members.associate { (id, points) ->
            id to (
                mapOf("checked" to points.values.flatten(), "points" to points) +
                    excused[id]?.let { mapOf("excused" to it.mapValues { (_, runs) -> mapOf("fault" to runs) }) }.orEmpty()
                )
        }
    }

    /** A Toronto member's year without 1–6 November, and those days, as a gate file would excuse them. */
    private val yearWithoutNov1to6 = listOf("2026-01-01..2026-10-31", "2026-11-07..2026-12-31")
    private val nov1to6 = listOf("2026-11-01..2026-11-06")

    private val mosque = "43.798,-79.2417" // a Toronto mosque's point, as the gate file gives it
    private val trondheim = "63.43049,10.39506"
    private val year = listOf("2026-01-01..2026-12-31")

    // ── The committed stamps ──

    @Test fun londonIsPublishedWithItsUnitsFigures() {
        val v = verdict(london)
        assertIs<Verdict.Published>(v)
        // The M25 unit's worst over the starts (Fajr and Isha), at their limit: prove keeps no row over it.
        assertEquals(5, v.atMost)
        // LUPT's year, counted once where the table is first read (ruling R214: the ten points of the M25's reach
        // replay it and add no day; 4,015 days at 11 places before that), checked through 31 December 2026; more as
        // prove holds LUPT's next year.
        assertTrue(v.stamp.placeDays >= 365, v.stamp.placeDays.toString())
        assertTrue(v.stamp.places >= 1, v.stamp.places.toString())
        assertTrue(v.through >= LocalDate(2026, 12, 31), v.through.toString())
        assertEquals(false, v.stamp.cautious)
        assertEquals(months(sep1), v.months) // September and October, both checked
        assertNull(v.nextUnchecked)
    }

    @Test fun aTimetableOrUnitTheMonitorDemotedHasNoPage() {
        // Ruling R185: the stamp carries prove's @demoted line; the page waits for the failing days to be proven.
        fun london(vararg lines: Map<String, String>) = stamps + ("gb.london.lupt" to stamp("gb.london.lupt") { it["demoted"] = lines.toList() })
        val whole = verdict(london, with = london(mapOf("since" to "2027-01-12", "reason" to "fajr early on 3 place-days")))
        assertIs<Verdict.Held>(whole)
        assertEquals("gb.london.lupt was demoted by the monitor on 2027-01-12", whole.reason)
        // The place's own unit (London's M25 unit carries the entry's id).
        val unit = verdict(london, with = london(mapOf("unit" to "gb.london.lupt", "since" to "2027-01-19", "reason" to "r")))
        assertIs<Verdict.Held>(unit)
        assertEquals("gb.london.lupt's unit gb.london.lupt was demoted by the monitor on 2027-01-19", unit.reason)
        // Another unit's demotion holds no page here.
        assertIs<Verdict.Published>(verdict(london, with = london(mapOf("unit" to "elsewhere", "since" to "2027-01-19", "reason" to "r"))))
    }

    @Test fun aUnitReadOverTheCeilingHasAPageOnlyAsFarAsTheOwnerRuled() {
        // Ruling R270: a unit whose reach was measured over ReachRows.CEILING has no page until the owner rules on its
        // figures; ruling R291 accepted Kazan's (DUM RT's white-night onset), event by event. The rule, by the map given.
        val kazan = city("kazan-russia", "RU", 55.78874, 49.12214, "Europe/Moscow", "Tatarstan Republic")
        val resolution = timetable.source(kazan, sep1).effective
        fun at(ruled: Map<String, Map<TimedEvent, Int>>) = Proven.verdict(resolution, place(kazan), stamps, months(sep1), ruled)
        val over = ReachLimits.MINUTES.getValue("ru.dumrt").getValue("kazan").filterValues { it > ReachRows.CEILING }
        assertTrue(TimedEvent.FAJR in over && TimedEvent.ISHA in over, over.toString())
        val (fajr, isha) = over.getValue(TimedEvent.FAJR) to over.getValue(TimedEvent.ISHA)
        for (ruled in listOf(
            emptyMap(),
            // one event ruled a minute under its figure
            mapOf("ru.dumrt/kazan" to over + (TimedEvent.FAJR to fajr - 1)),
            // every event ruled but Isha, even at a value past Isha's figure (a ruling is per event, not per unit)
            mapOf("ru.dumrt/kazan" to over - TimedEvent.ISHA + (TimedEvent.FAJR to maxOf(fajr, isha))),
            // another unit's ruling
            mapOf("ru.dumrt/elsewhere" to over),
        )) {
            val held = at(ruled)
            assertIs<Verdict.Held>(held, ruled.toString())
            assertTrue(held.reason.startsWith("ru.dumrt's unit kazan reads ") && held.reason.endsWith("until the owner rules (R270)"), held.reason)
        }
        assertTrue("isha $isha min" in (at(mapOf("ru.dumrt/kazan" to over - TimedEvent.ISHA)) as Verdict.Held).reason)
        // Each event accepted at its figure, the unit's reach holds no page back (whatever else the page waits for).
        val accepted = at(mapOf("ru.dumrt/kazan" to over))
        assertTrue(accepted !is Verdict.Held || "R270" !in accepted.reason, accepted.toString())
        // And the standing rulings name its unit (R291); DocumentTest holds the committed page.
        assertTrue("ru.dumrt/kazan" in ReachRows.RULED, ReachRows.RULED.keys.toString())
    }

    @Test fun anEntryWithNoUnitsReadOverTheCeilingHasNoPageUntilTheOwnerRules() {
        // Ruling R298: MUIS has no units, and its area's measured worst is keyed by its own id. A figure made up here past
        // the ceiling holds Singapore's page, the notice naming the entry, until a ruling accepts it event by event.
        val singapore = city("singapore", "SG", 1.28967, 103.85007, "Asia/Singapore")
        val resolution = timetable.source(singapore, sep1).effective
        assertNull(resolution.unitId)
        val over = mapOf(TimedEvent.FAJR to ReachRows.CEILING + 1)
        val minutes = ReachLimits.MINUTES + ("sg.muis" to mapOf("sg.muis" to over))
        fun at(ruled: Map<String, Map<TimedEvent, Int>>) = Proven.verdict(resolution, place(singapore), stamps, months(sep1), ruled, minutes)
        val held = at(emptyMap())
        assertIs<Verdict.Held>(held)
        assertEquals(
            "sg.muis (no units) reads fajr ${ReachRows.CEILING + 1} min across its reach, over the ${ReachRows.CEILING}-min ceiling, " +
                "until the owner rules (R270)",
            held.reason,
        )
        val accepted = at(mapOf("sg.muis/sg.muis" to over))
        assertTrue(accepted !is Verdict.Held || "R270" !in accepted.reason, accepted.toString())
    }

    @Test fun tripoliIsHeldForItsClass() {
        val v = verdict(city("tripoli-libya", "LY", 32.88743, 13.18733, "Africa/Tripoli"))
        assertIs<Verdict.Held>(v)
        assertTrue(v.reason.startsWith("class D_AUTHORITY"), v.reason)
    }

    @Test fun cairoShowsSeptemberAndOctoberThenOctoberAloneBecauseItsTablesEndInOctober() {
        // Ruling R116: the monitor's captures of 28 Sep and 2 Oct 2026 hold September and October, so a
        // page built in September shows both; from 1 October it shows October alone and names November.
        val cairo = city("cairo-egypt", "EG", 30.06263, 31.24967, "Africa/Cairo")
        val september = verdict(cairo)
        assertIs<Verdict.Published>(september)
        assertEquals(months(sep1), september.months)
        assertNull(september.nextUnchecked)
        val october = verdict(cairo, oct1)
        assertIs<Verdict.Published>(october)
        laterProofOnly(october, "eg.esa", nov1)
    }

    /**
     * A page built on 1 October from the committed stamps, which on 2 October 2026 held October whole and
     * November not from [firstUnchecked]: October alone, [firstUnchecked] named. The weekly monitor's prove
     * (docs/MONITOR.md) only adds checked days, so from then on the page may also show November (ruling
     * R116: whole months only) or name a later first unchecked day, never an earlier one.
     */
    private fun laterProofOnly(october: Verdict.Published, timetable: String, firstUnchecked: LocalDate) {
        assertEquals(oct1..oct31, october.months.first())
        assertTrue(october.months.size in 1..2, october.months.toString())
        assertTrue(october.through >= oct31, october.through.toString())
        val next = october.nextUnchecked
        if (october.months.size == 1) {
            assertTrue(next != null && next.timetable == timetable && next.day >= firstUnchecked, next.toString())
        } else {
            assertEquals(nov1..LocalDate(2026, 11, 30), october.months[1])
            assertTrue(next == null || next.day > LocalDate(2026, 11, 30), next.toString())
        }
    }

    @Test fun istanbulIsHeldInSeptemberAndShowsOctoberAloneUntilNovemberIsChecked() {
        // Diyanet's captures held 25 Sep – 1 Nov 2026 (the research's to 25 Oct, the weekly monitor's of
        // 28 Sep to 29 Oct and of 2 Oct to 1 Nov) and 2027: September's first days were never checked
        // (review C1, ruling R115), so a September page is held; October is checked whole, so from
        // 1 October the page shows it alone (ruling R116) and names 2 November, the first day unchecked.
        // The case is the rule, so it is held as at that morning (StampsAsOf.firstOctober): the monitor's
        // later captures hold the whole of 2026, and the committed proof grows with them.
        val asOf = StampsAsOf.firstOctober(official, stamps)
        val september = verdict(istanbul, with = asOf)
        assertIs<Verdict.Held>(september)
        assertEquals("tr.diyanet: no checked table day 1 Sep 2026 – 24 Sep 2026", september.reason)
        val october = verdict(istanbul, oct1, with = asOf)
        assertIs<Verdict.Published>(october)
        laterProofOnly(october, "tr.diyanet", LocalDate(2026, 11, 2))
    }

    @Test fun istanbulAndAnkaraDoNotGoDarkOnTheFirstOfDecember() {
        // The live floor of the frozen case above: the monitor's capture of 9 Nov 2026 holds Diyanet's
        // whole 2026 and 2027, gated, so a page built on 1 December shows December, and the proof names
        // no unchecked day before 2028. The weekly prove only adds checked days (docs/MONITOR.md), so this
        // can only get further, never nearer.
        val dec1 = LocalDate(2026, 12, 1)
        val ankara = city("ankara-turkiye", "TR", 39.91987, 32.85427, "Europe/Istanbul", "Ankara")
        for (c in listOf(istanbul, ankara)) {
            val v = verdict(c, dec1)
            assertIs<Verdict.Published>(v, c.slug)
            assertEquals(dec1..LocalDate(2026, 12, 31), v.months.first(), c.slug)
            assertTrue(v.through >= LocalDate(2027, 1, 31), "${c.slug}: ${v.through}")
            val next = v.nextUnchecked
            assertTrue(next == null || next.day >= LocalDate(2028, 1, 1), "${c.slug}: $next")
        }
    }

    @Test fun birminghamIsHeldAsNotMeasured() {
        val v = verdict(city("birmingham-uk", "GB", 52.48142, -1.89983, "Europe/London", "England"))
        assertIs<Verdict.Held>(v)
        assertEquals("not measured at this place", v.reason)
    }

    @Test fun torontoIsPublishedAsCautiousWithoutAnAtMostFigure() {
        // Ruling R105: a cautious place claims no "at most N minutes after the earliest" figure —
        // the entry-wide worst would be another place's spread — and its verdict never needs one.
        val v = verdict(toronto)
        assertIs<Verdict.Published>(v)
        assertTrue(v.stamp.cautious)
        assertNull(v.atMost)
        // The members' year at the first mosque's point, counted once (ruling R214; 1,400 with the same tables replayed
        // at the other mosques' points); the weekly monitor's prove only adds rows (docs/MONITOR.md).
        assertTrue(v.stamp.placeDays >= 350, v.stamp.placeDays.toString())
    }

    @Test fun torontoShowsOctoberAndNovemberWithIftsFaultDaysExcused() {
        // IFT's table keeps daylight time on 1–6 November and prints Isha 5 min after its neighbours on
        // 28–30 November; ca-toronto.tsv records both as IFT's faults, and IIT's and MAC's member rows
        // leave the same days out. Ruling R117: those days do not hold the page — on them IIT's and
        // MAC's own tables are checked at their units — so from 1 October the page shows October and
        // November, the nine days named as excused for IFT.
        val v = verdict(toronto, oct1)
        assertIs<Verdict.Published>(v)
        assertEquals(months(oct1), v.months)
        assertNull(v.nextUnchecked)
        // 31 December on 2 October 2026; later once the weekly monitor's prove holds IFT's next year.
        assertTrue(v.through >= LocalDate(2026, 12, 31), v.through.toString())
        assertNull(v.atMost)
        assertEquals(listOf(Excused("ca.ift (a member of ca.toronto)", "recorded faults", 9)), v.excused)
        // Without IIT's and MAC's own stamps no member is checked on those days: a hole, as before.
        val alone = verdict(toronto, oct1, with = stamps - "ca.iit" - "ca.mac")
        assertIs<Verdict.Published>(alone)
        assertEquals(listOf(oct1..oct31), alone.months)
        assertEquals(Unchecked("ca.toronto (every member's table excused)", nov1), alone.nextUnchecked)
        assertEquals(oct31, alone.through)
        assertEquals(emptyList(), alone.excused)
    }

    // ── Each clause on a synthetic stamp (built from a committed one; never a time) ──

    @Test fun aRedStampHoldsTheCity() {
        val red = stamp("gb.london.lupt") { it["broken"] = 1L }
        val v = verdict(london, with = mapOf(red.entry to red))
        assertIs<Verdict.Held>(v)
        assertEquals("gb.london.lupt's stamp is red", v.reason)
    }

    @Test fun aStampWithoutThePlacesUnitHoldsTheCity() {
        val elsewhere = stamp("gb.london.lupt") { it["units"] = Json.parse("""{"gb.elsewhere": {"broken": 0, "events": {}}}""") }
        val v = verdict(london, with = mapOf(elsewhere.entry to elsewhere))
        assertIs<Verdict.Held>(v)
        assertEquals("unit gb.london.lupt is not in gb.london.lupt's stamp", v.reason)
    }

    @Test fun aRedUnitHoldsTheCity() {
        val redUnit = stamp("gb.london.lupt") { it["units"] = Json.parse("""{"gb.london.lupt": {"broken": 2, "events": {}}}""") }
        val v = verdict(london, with = mapOf(redUnit.entry to redUnit))
        assertIs<Verdict.Held>(v)
        assertEquals("unit gb.london.lupt is red", v.reason)
    }

    @Test fun aUnitRowMissingAStartHoldsTheCity() {
        // Eastern Libya's rows lack Fajr and Maghrib (ruling R73): no figure for the whole day.
        val partial = stamp("gb.london.lupt") {
            it["units"] = Json.parse(
                """{"gb.london.lupt": {"broken": 0, "checked": ["2026-01-01..2026-12-31"], "events": {"dhuhr": {"worstLate": 1, "late": {"0": 1}}}}}""",
            )
        }
        val v = verdict(london, with = mapOf(partial.entry to partial))
        assertIs<Verdict.Held>(v)
        assertEquals("no start is measured at this unit", v.reason)
    }

    @Test fun aMissingStampHoldsTheCity() {
        val v = verdict(london, with = emptyMap())
        assertIs<Verdict.Held>(v)
        assertEquals("no stamp for gb.london.lupt", v.reason)
    }

    @Test fun aHoleInTheCurrentMonthHoldsTheCityAndIsNamed() {
        val holed = londonChecked("2026-01-01..2026-10-25", "2027-01-01..2027-12-31")
        val v = verdict(london, oct1, with = mapOf(holed.entry to holed))
        assertIs<Verdict.Held>(v)
        assertEquals("gb.london.lupt: no checked table day 26 Oct 2026 – 31 Dec 2026", v.reason)
    }

    // ── Ruling R116: whole months — the current one or no page, the next only when checked too ──

    @Test fun theCurrentMonthAndTheNextBothCheckedShowTwoMonths() {
        val whole = londonChecked("2026-09-01..2026-10-31")
        val v = verdict(london, with = mapOf(whole.entry to whole))
        assertIs<Verdict.Published>(v)
        assertEquals(listOf(sep1..sep30, oct1..oct31), v.months)
        assertNull(v.nextUnchecked)
        assertEquals(oct31, v.through)
    }

    @Test fun theCurrentMonthAloneCheckedShowsItAlone() {
        // The table ends with the current month: September is shown, October waits for its table.
        val september = londonChecked("2026-01-01..2026-09-30")
        val v = verdict(london, with = mapOf(september.entry to september))
        assertIs<Verdict.Published>(v)
        assertEquals(listOf(sep1..sep30), v.months)
        assertEquals(Unchecked("gb.london.lupt", oct1), v.nextUnchecked)
        assertEquals(sep30, v.through)
        assertEquals(5, v.atMost) // the figures are the unit's, whatever the months shown
    }

    @Test fun aCurrentMonthNotCheckedWholeHoldsTheCityWhateverTheNext() {
        // One unchecked day of September holds the page, though October is checked whole.
        val late = londonChecked("2026-09-02..2026-12-31")
        val v = verdict(london, with = mapOf(late.entry to late))
        assertIs<Verdict.Held>(v)
        assertEquals("gb.london.lupt: no checked table day 1 Sep 2026 – 1 Sep 2026", v.reason)
    }

    @Test fun aHoleInTheNextMonthShowsTheCurrentMonthAlone() {
        // One unchecked day of October: a partly checked month is never shown, so September stands
        // alone and the notice names the day. Through is still the end of the run September sits in.
        val holed = londonChecked("2026-01-01..2026-10-14", "2026-10-16..2026-12-31")
        val v = verdict(london, with = mapOf(holed.entry to holed))
        assertIs<Verdict.Published>(v)
        assertEquals(listOf(sep1..sep30), v.months)
        assertEquals(Unchecked("gb.london.lupt", LocalDate(2026, 10, 15)), v.nextUnchecked)
        assertEquals(LocalDate(2026, 10, 14), v.through)
    }

    @Test fun aHoleOutsideTheDaysShownDoesNotHoldTheCity() {
        val holed = londonChecked("2026-01-01..2026-06-30", "2026-08-01..2026-12-31")
        val v = verdict(london, with = mapOf(holed.entry to holed))
        assertIs<Verdict.Published>(v)
        assertEquals(LocalDate(2026, 12, 31), v.through)
    }

    @Test fun throughIsTheEndOfTheRunHoldingTheDaysShownNotTheStampsLast() {
        val holed = londonChecked("2026-01-01..2026-10-31", "2027-01-01..2027-12-31")
        val v = verdict(london, with = mapOf(holed.entry to holed))
        assertIs<Verdict.Published>(v)
        assertEquals(LocalDate(2026, 10, 31), v.through)
        assertTrue(v.stamp.last > v.through, v.stamp.last.toString()) // 31 December 2026 on 12 October 2026, later as LUPT is proven further
    }

    @Test fun aStampWithoutCheckedRunsHoldsTheCity() {
        // An envelope alone (a stamp from before ruling R115) proves no day: the safe side.
        val old = stamp("gb.london.lupt") { root ->
            root.remove("checked")
            @Suppress("UNCHECKED_CAST")
            val units = LinkedHashMap(root["units"] as Map<String, Any?>)
            @Suppress("UNCHECKED_CAST")
            units["gb.london.lupt"] = LinkedHashMap(units["gb.london.lupt"] as Map<String, Any?>).also { it.remove("checked") }
            root["units"] = units
        }
        val v = verdict(london, with = mapOf(old.entry to old))
        assertIs<Verdict.Held>(v)
        assertEquals("gb.london.lupt: no checked table day from 1 Sep 2026", v.reason)
    }

    @Test fun aCautiousMembersHoleHoldsTheCityAndNamesTheMember() {
        val holed = torontoMembers(
            "ca.ift" to mapOf(mosque to listOf("2026-01-01..2026-10-31", "2026-11-07..2026-11-27", "2026-12-01..2026-12-31")),
            "ca.iit" to mapOf(mosque to year),
            "ca.mac" to mapOf(mosque to year),
        )
        val with = mapOf(holed.entry to holed)
        // In November the member's hole is in the current month: no page.
        val v = verdict(toronto, nov1, with = with)
        assertIs<Verdict.Held>(v)
        assertEquals("ca.ift (a member of ca.toronto): no checked table day 1 Nov 2026 – 6 Nov 2026", v.reason)
        // In October it is in the next: October alone, the member named.
        val october = verdict(toronto, oct1, with = with)
        assertIs<Verdict.Published>(october)
        assertEquals(listOf(oct1..oct31), october.months)
        assertEquals(Unchecked("ca.ift (a member of ca.toronto)", nov1), october.nextUnchecked)
        // The same members over September and October: every day checked, through the run's end.
        val autumn = verdict(toronto, with = with)
        assertIs<Verdict.Published>(autumn)
        assertEquals(listOf(sep1..sep30, oct1..oct31), autumn.months)
        assertEquals(oct31, autumn.through)
    }

    @Test fun aMemberCheckedOnlyFarAwayCountsForNothingHere() {
        // Rows at Trondheim prove nothing at Oslo; at Toronto a member with rows only that far, and
        // no unit of its own covering the city in the stamps given, has no checked day here.
        val far = torontoMembers(
            "ca.ift" to mapOf(mosque to year),
            "ca.iit" to mapOf(trondheim to year),
            "ca.mac" to mapOf(mosque to year),
        )
        val v = verdict(toronto, with = mapOf(far.entry to far))
        assertIs<Verdict.Held>(v)
        assertEquals("ca.iit (a member of ca.toronto): no checked table at this place", v.reason)
    }

    @Test fun aMembersOwnUnitCoveringThePlaceProvesItsDays() {
        // The cautious file holds no rows for ca.iit near Toronto, but ca.iit is its own entry whose
        // unit covers the city: that unit's green checked days stand in.
        val cautious = torontoMembers("ca.ift" to mapOf(mosque to year), "ca.mac" to mapOf(mosque to year))
        val iit = stamps.getValue("ca.iit")
        val v = verdict(toronto, with = mapOf(cautious.entry to cautious, iit.entry to iit))
        assertIs<Verdict.Published>(v)
    }

    // ── Ruling R117: a member's day excused for a recorded reason ──

    @Test fun aMembersExcusedDayIsCoveredWhereAnotherMemberIsChecked() {
        val excused = torontoMembers(
            "ca.ift" to mapOf(mosque to yearWithoutNov1to6),
            "ca.iit" to mapOf(mosque to year),
            "ca.mac" to mapOf(mosque to year),
            excused = mapOf("ca.ift" to mapOf(mosque to nov1to6)),
        )
        val v = verdict(toronto, nov1, with = mapOf(excused.entry to excused))
        assertIs<Verdict.Published>(v)
        assertEquals(months(nov1), v.months)
        assertNull(v.nextUnchecked)
        assertEquals(LocalDate(2026, 12, 31), v.through)
        assertEquals(listOf(Excused("ca.ift (a member of ca.toronto)", "recorded faults", 6)), v.excused)
    }

    @Test fun aDayEveryMemberIsExcusedOnIsAHole() {
        // Every shown day needs one member actually checked: excused by all three, 1–6 November holds.
        val all = torontoMembers(
            "ca.ift" to mapOf(mosque to yearWithoutNov1to6),
            "ca.iit" to mapOf(mosque to yearWithoutNov1to6),
            "ca.mac" to mapOf(mosque to yearWithoutNov1to6),
            excused = listOf("ca.ift", "ca.iit", "ca.mac").associateWith { mapOf(mosque to nov1to6) },
        )
        val with = mapOf(all.entry to all)
        val v = verdict(toronto, nov1, with = with)
        assertIs<Verdict.Held>(v)
        assertEquals("ca.toronto: no member's table checked day 1 Nov 2026 – 6 Nov 2026 (every member's excused)", v.reason)
        val october = verdict(toronto, oct1, with = with)
        assertIs<Verdict.Published>(october)
        assertEquals(listOf(oct1..oct31), october.months)
        assertEquals(Unchecked("ca.toronto (every member's table excused)", nov1), october.nextUnchecked)
        // Where a member's own unit was checked on those days (IIT's table, whole at its mosque), it is checked there.
        val unit = verdict(toronto, nov1, with = with + ("ca.iit" to stamps.getValue("ca.iit")))
        assertIs<Verdict.Published>(unit)
        assertEquals(months(nov1), unit.months)
        assertEquals(
            listOf("ca.ift", "ca.mac").map { Excused("$it (a member of ca.toronto)", "recorded faults", 6) },
            unit.excused,
        )
    }

    @Test fun anUnrecordedGapStillHoldsTheCity() {
        // Only 1–3 November are excused; 4–6 are simply missing: the member is named from 4 November.
        val part = torontoMembers(
            "ca.ift" to mapOf(mosque to yearWithoutNov1to6),
            "ca.iit" to mapOf(mosque to year),
            "ca.mac" to mapOf(mosque to year),
            excused = mapOf("ca.ift" to mapOf(mosque to listOf("2026-11-01..2026-11-03"))),
        )
        val v = verdict(toronto, nov1, with = mapOf(part.entry to part))
        assertIs<Verdict.Held>(v)
        assertEquals("ca.ift (a member of ca.toronto): no checked table day 4 Nov 2026 – 6 Nov 2026", v.reason)
    }

    @Test fun anExcuseFarAwayExcusesNothingHere() {
        // The excuse is the member's at the point its rows were read at: Trondheim's prove nothing at Toronto.
        val far = torontoMembers(
            "ca.ift" to mapOf(mosque to yearWithoutNov1to6),
            "ca.iit" to mapOf(mosque to year),
            "ca.mac" to mapOf(mosque to year),
            excused = mapOf("ca.ift" to mapOf(trondheim to nov1to6)),
        )
        val v = verdict(toronto, nov1, with = mapOf(far.entry to far))
        assertIs<Verdict.Held>(v)
        assertEquals("ca.ift (a member of ca.toronto): no checked table day 1 Nov 2026 – 6 Nov 2026", v.reason)
    }

    @Test fun aClassAOrBPageIsUnchangedByExcuses() {
        // Ruling R117 is a cautious place's: an A or B page needs its own unit checked on every day it shows,
        // whatever a stamp says of members.
        val holed = stamp("gb.london.lupt") { root ->
            @Suppress("UNCHECKED_CAST")
            val units = LinkedHashMap(root["units"] as Map<String, Any?>)
            @Suppress("UNCHECKED_CAST")
            units["gb.london.lupt"] = LinkedHashMap(units["gb.london.lupt"] as Map<String, Any?>).also {
                it["checked"] = listOf("2026-01-01..2026-09-14", "2026-09-16..2026-12-31")
            }
            root["units"] = units
            root["members"] = mapOf(
                "gb.london.lupt" to mapOf("points" to mapOf("51.5,-0.12" to year), "excused" to mapOf("51.5,-0.12" to mapOf("fault" to listOf("2026-09-15")))),
            )
        }
        val v = verdict(london, with = mapOf(holed.entry to holed))
        assertIs<Verdict.Held>(v)
        assertEquals("gb.london.lupt: no checked table day 15 Sep 2026 – 15 Sep 2026", v.reason)
        val whole = verdict(london)
        assertIs<Verdict.Published>(whole)
        assertEquals(emptyList(), whole.excused)
    }

    @Test fun checkedRunsIntersectAndSubtract() {
        val a = Checked.parse(listOf("2026-11-01..2026-11-30"))
        val b = Checked.parse(listOf("2026-11-05..2026-11-07", "2026-11-20..2026-12-10"))
        assertEquals(listOf(LocalDate(2026, 11, 5)..LocalDate(2026, 11, 7), LocalDate(2026, 11, 20)..LocalDate(2026, 11, 30)), a.intersect(b).runs)
        assertEquals(
            listOf(LocalDate(2026, 11, 1)..LocalDate(2026, 11, 4), LocalDate(2026, 11, 8)..LocalDate(2026, 11, 19)),
            a.minus(b).runs,
        )
        assertEquals(6, b.daysIn(LocalDate(2026, 11, 1), LocalDate(2026, 11, 22)))
        assertEquals(0, Checked.NONE.daysIn(LocalDate(2026, 11, 1), LocalDate(2026, 11, 22)))
    }

    // ── Ruling R341: why the month is not whole, for a city that keeps its page's address ──

    /** The gap of a city held by clause 4 alone, its timetables by id. */
    private fun gap(v: Verdict): Gap {
        assertIs<Verdict.Held>(v)
        return assertNotNull(v.gap, v.reason)
    }

    private fun Gap.ids() = timetables.map { it.timetable }

    @Test fun aHoleInTheCurrentMonthSaysWhoLeavesItAndTheLastDayChecked() {
        val holed = londonChecked("2026-01-01..2026-10-25", "2027-01-01..2027-12-31")
        val gap = gap(verdict(london, oct1, with = mapOf(holed.entry to holed)))
        assertEquals(listOf("gb.london.lupt"), gap.ids())
        assertEquals(LocalDate(2026, 10, 26), gap.first)
        assertEquals(LocalDate(2026, 10, 25), gap.last)
        assertEquals(LocalDate(2026, 10, 25), gap.through)
        // The days its table is checked on here go with it.
        assertEquals(holed.unitChecked("gb.london.lupt").runs, gap.timetables.single().checked.runs)
    }

    @Test fun aCautiousHoleNamesEveryMemberThatLacksTheDay() {
        val toOctober = listOf("2026-01-01..2026-10-31")
        val holed = torontoMembers(
            "ca.ift" to mapOf(mosque to toOctober),
            "ca.iit" to mapOf(mosque to year),
            "ca.mac" to mapOf(mosque to toOctober),
        )
        val gap = gap(verdict(toronto, nov1, with = mapOf(holed.entry to holed)))
        assertEquals(listOf("ca.ift", "ca.mac"), gap.ids())
        assertEquals(nov1, gap.first)
        assertEquals(oct31, gap.last)
        assertEquals(oct31, gap.through)
        assertEquals(Checked.parse(toOctober).runs, gap.timetables.first().checked.runs)
    }

    @Test fun aDayEveryMemberIsExcusedOnNamesTheEntry() {
        val all = torontoMembers(
            "ca.ift" to mapOf(mosque to yearWithoutNov1to6),
            "ca.iit" to mapOf(mosque to yearWithoutNov1to6),
            "ca.mac" to mapOf(mosque to yearWithoutNov1to6),
            excused = listOf("ca.ift", "ca.iit", "ca.mac").associateWith { mapOf(mosque to nov1to6) },
        )
        val gap = gap(verdict(toronto, nov1, with = mapOf(all.entry to all)))
        assertEquals(listOf("ca.toronto"), gap.ids())
        assertEquals(nov1, gap.first)
        assertEquals(oct31, gap.last)
        // From the 7th the month is checked, so no "through 31 October" beside it.
        assertNull(gap.through)
    }

    @Test fun aMonthCheckedFromItsFourthDayHasALastDayButNoThrough() {
        // Jordan's table lists the new year from the day it is read: the first three days may never be checked.
        val holed = londonChecked("2026-01-01..2026-09-30", "2026-10-04..2026-12-31")
        val gap = gap(verdict(london, oct1, with = mapOf(holed.entry to holed)))
        assertEquals(oct1, gap.first)
        assertEquals(sep30, gap.last)
        assertNull(gap.through)
    }

    @Test fun aMonthCheckedToItsTenthDayGivesTheTenth() {
        // Egypt's March 2027: read to the 10th, the rest by hand later.
        val part = londonChecked("2026-01-01..2026-10-10")
        val gap = gap(verdict(london, oct1, with = mapOf(part.entry to part)))
        assertEquals(LocalDate(2026, 10, 11), gap.first)
        assertEquals(LocalDate(2026, 10, 10), gap.last)
        assertEquals(LocalDate(2026, 10, 10), gap.through)
    }

    @Test fun aDayCheckedFarAheadLeavesTheLastDayStanding() {
        // Oman's stamp holds single days of 2029 and months of 2031: the year before them ends all the same.
        val samples = londonChecked("2026-01-01..2026-09-30", "2026-11-05", "2029-01-15", "2031-03-01..2031-03-31")
        val gap = gap(verdict(london, oct1, with = mapOf(samples.entry to samples)))
        assertEquals(sep30, gap.last)
        assertEquals(sep30, gap.through)
    }

    @Test fun rowsThatBeginInsideTheMonthAreAGapWithNoDayBeforeIt() {
        val late = londonChecked("2026-10-10..2026-12-31")
        val unit = gap(verdict(london, oct1, with = mapOf(late.entry to late)))
        assertEquals(oct1, unit.first)
        assertNull(unit.last)
        assertNull(unit.through)
        // A mosque's table that joins a cautious place in the middle of the month: the others' years stand behind it.
        val joined = torontoMembers(
            "ca.ift" to mapOf(mosque to year),
            "ca.iit" to mapOf(mosque to listOf("2026-10-05..2026-12-31")),
            "ca.mac" to mapOf(mosque to year),
        )
        val member = gap(verdict(toronto, oct1, with = mapOf(joined.entry to joined)))
        assertEquals(listOf("ca.iit"), member.ids())
        assertEquals(oct1, member.first)
        assertNull(member.last)
        assertNull(member.through)
    }

    @Test fun aMemberWithNoTableAtThePlaceIsAGapFromTheMonthsFirstDay() {
        val without = torontoMembers("ca.ift" to mapOf(mosque to year), "ca.iit" to mapOf(trondheim to year), "ca.mac" to mapOf(mosque to year))
        val held = verdict(toronto, oct1, with = mapOf(without.entry to without))
        assertEquals("ca.iit (a member of ca.toronto): no checked table at this place", (held as Verdict.Held).reason)
        val gap = gap(held)
        assertEquals(listOf("ca.iit"), gap.ids())
        assertEquals(oct1, gap.first)
        assertNull(gap.last)
        assertNull(gap.through)
        assertEquals(emptyList(), gap.timetables.single().checked.runs)
    }

    @Test fun everyOtherReasonHasNoGap() {
        val committed = "gb.london.lupt"
        val red = stamp(committed) { it["broken"] = 1L }
        val demoted = stamp(committed) { it["demoted"] = listOf(mapOf("since" to "2027-01-12", "reason" to "r")) }
        val redUnit = stamp(committed) { it["units"] = Json.parse("""{"gb.london.lupt": {"broken": 2, "events": {}}}""") }
        val elsewhere = stamp(committed) { it["units"] = Json.parse("""{"gb.elsewhere": {"broken": 0, "events": {}}}""") }
        val held = listOf(
            verdict(city("tripoli-libya", "LY", 32.88743, 13.18733, "Africa/Tripoli")), // its class
            verdict(city("birmingham-uk", "GB", 52.48142, -1.89983, "Europe/London", "England")), // not measured
            verdict(london, with = emptyMap()), // no stamp
        ) + listOf(red, demoted, redUnit, elsewhere).map { verdict(london, with = mapOf(it.entry to it)) }
        for (v in held) {
            assertIs<Verdict.Held>(v)
            assertNull(v.gap, v.reason)
        }
        val kazan = city("kazan-russia", "RU", 55.78874, 49.12214, "Europe/Moscow", "Tatarstan Republic")
        val unruled = Proven.verdict(timetable.source(kazan, sep1).effective, place(kazan), stamps, months(sep1), emptyMap())
        assertIs<Verdict.Held>(unruled)
        assertNull(unruled.gap, unruled.reason)
    }

    @Suppress("UNCHECKED_CAST")
    @Test fun aMemberWhoseOwnUnitIsRedIsNoGap() {
        // Diyanet stands at Paris through its own entry's unit alone. Red there, it reads as no table at the place, but a
        // table that broke a promise is no check still to be finished: the city has no page, as before.
        val paris = city("paris-france", "FR", 48.85341, 2.3488, "Europe/Paris", "Île-de-France")
        val red = stamp("tr.diyanet.europe") { root ->
            root["units"] = (root["units"] as Map<String, Any?>).mapValues { (_, unit) -> LinkedHashMap(unit as Map<String, Any?>).also { it["broken"] = 1L } }
        }
        val held = verdict(paris, with = stamps + (red.entry to red))
        assertIs<Verdict.Held>(held)
        assertEquals("tr.diyanet.europe (a member of fr.cautious): no checked table at this place", held.reason)
        assertNull(held.gap)
        // Nor where another member, named before it, has no table there at all.
        val without = stamp("fr.cautious") { root -> root["members"] = (root["members"] as Map<String, Any?>) - "fr.twelve" }
        val both = verdict(paris, with = stamps + (red.entry to red) + (without.entry to without))
        assertIs<Verdict.Held>(both)
        assertEquals("fr.twelve (a member of fr.cautious): no checked table at this place", both.reason)
        assertNull(both.gap)
        // With Diyanet's own units green, that member's missing table is a gap (whatever days the others are checked on).
        assertEquals("fr.twelve", gap(verdict(paris, with = stamps + (without.entry to without))).ids().first())
    }

    @Test fun theLastCheckedDayBeforeADateIsReadFromTheRuns() {
        val runs = Checked.parse(listOf("2026-02-14..2026-02-18", "2026-02-25..2026-03-10"))
        assertEquals(LocalDate(2026, 2, 16), runs.lastBefore(LocalDate(2026, 2, 17)))
        assertEquals(LocalDate(2026, 2, 18), runs.lastBefore(LocalDate(2026, 2, 19)))
        assertEquals(LocalDate(2026, 2, 18), runs.lastBefore(LocalDate(2026, 2, 25)))
        assertEquals(LocalDate(2026, 3, 10), runs.lastBefore(LocalDate(2027, 1, 1)))
        assertNull(runs.lastBefore(LocalDate(2026, 2, 14)))
    }

    // ── The figures ──

    @Test fun fajrSharesAreTheLateHistogramOverItsOwnCheckedCount() {
        val london = stamps.getValue("gb.london.lupt")
        val shares = london.shares(london.unitEvents("gb.london.lupt")!!, "fajr")
        assertEquals(listOf("0", "1", "2", "3+"), shares.keys.toList())
        assertEquals(1.0, shares.values.sum(), 0.001)
        // The "same minute" share is the stamp's own exactShare, to the four decimals it keeps (0.3077 on
        // 12 October 2026; each new row moves it).
        @Suppress("UNCHECKED_CAST")
        val fajr = london.unitEvents("gb.london.lupt")!!.getValue("fajr") as Map<String, Any?>
        assertEquals((fajr.getValue("exactShare") as Number).toDouble(), shares.getValue("0"), 0.00001)
    }

    @Test fun theEntryWideWorstIsOverTheStartsOnly() {
        // Each at its limit, which prove never loosens and no row it keeps exceeds.
        val toronto = stamps.getValue("ca.toronto")
        assertEquals(7, toronto.worstStarts(toronto.events)) // Isha 7, not the end of eating's 4
        val london = stamps.getValue("gb.london.lupt")
        assertEquals(5, london.worstStarts(london.events))
    }

    @Test fun aGreenStampHasNoEarlyStartAndNoLateEnd() {
        val london = stamps.getValue("gb.london.lupt")
        assertEquals(0, london.early())
        assertEquals(0, london.lateEnds())
    }

    @Test fun checkedRunsAreReadBackAsDates() {
        val runs = Checked.parse(listOf("2026-02-14..2026-02-18", "2026-02-20"))
        assertEquals(true, runs.covers(LocalDate(2026, 2, 18)))
        assertEquals(false, runs.covers(LocalDate(2026, 2, 19)))
        assertEquals(LocalDate(2026, 2, 19), runs.firstUncovered(LocalDate(2026, 2, 14), LocalDate(2026, 2, 20)))
        assertNull(runs.firstUncovered(LocalDate(2026, 2, 15), LocalDate(2026, 2, 17)))
        assertEquals(LocalDate(2026, 2, 18), runs.endOf(LocalDate(2026, 2, 16)))
        assertEquals(LocalDate(2026, 2, 20), runs.nextStartAfter(LocalDate(2026, 2, 19)))
        // A union merges touching and overlapping runs.
        val union = Checked.union(listOf(runs, Checked.parse(listOf("2026-02-19", "2026-02-21..2026-02-25"))))
        assertEquals(LocalDate(2026, 2, 25), union.endOf(LocalDate(2026, 2, 14)))
    }

    @Test fun theGateRowsAreCountedAsTheGateReadsThem() {
        val expected = GateManifest.load(official.resolve("gate")).rows.size
        assertTrue(expected > 0)
        assertEquals(expected, ProofTotals.gateRows(official))
    }

    /**
     * "Published tables" counts publications, not gate rows and not files (rulings R214 and R247, finding F32): a
     * table replayed at other points of its unit's reach, or by an envelope row, is still one table; so is a table
     * captured again on a later date, or cut in two halves for the fit; a table's imsak side file is none, and a
     * hand-kept promise file's calculator table is no published table. The rule, held on the gate as it stands: as
     * many tables as the distinct publications the ordinary rows read, never more than their distinct files, and
     * Egypt's reach rows add none (each replays a table eg-esa.tsv already reads at the town's own point).
     */
    @Test fun thePublishedTablesAreTheDistinctPublicationsTheGateReadsNotItsRowsOrFiles() {
        val rows = GateManifest.load(official.resolve("gate")).rows
        val ordinary = rows.filter { !it.promiseOnly }
        val tables = ProofTotals.gateTables(official)
        assertEquals(ordinary.mapNotNull { ProofTotals.tableKey(it.path) }.toSet().size, tables)
        val files = ordinary.map { it.path }.toSet()
        assertTrue(tables in 1..files.size, "$tables tables of ${files.size} files")
        // The files only promise-only rows read (the Moonsighting Committee's calculator tables, R247) add no table.
        val promised = rows.filter { it.promiseOnly }.map { it.path }.toSet() - files
        assertEquals(tables, ProofTotals.gateTables(GateManifest(ordinary)), "${promised.size} promise-only files")
        val replays = rows.filter { it.source.endsWith("-reach.tsv") }
        assertTrue(replays.isNotEmpty())
        // Egypt's reach rows read no table its own-point rows do not.
        val own = rows.filter { it.source == "eg-esa.tsv" }.map { it.path }.toSet()
        val reach = rows.filter { it.source == "eg-esa-reach.tsv" }.map { it.path }.toSet()
        assertTrue(own.isNotEmpty() && own.containsAll(reach), "eg-esa-reach.tsv replays only eg-esa.tsv's tables")
    }

    /** One publication, one key: a later capture, a half and an imsak side file add no table; another town's file does. */
    @Test fun aLaterCaptureAHalfAndAnImsakSideFileAreNoTablesOfTheirOwn() {
        val key = ProofTotals::tableKey
        assertEquals(key("archive/tables/pinned/tr-diyanet/2026-10-05/ankara.txt"), key("archive/tables/pinned/tr-diyanet/2026-11-02/ankara.txt"))
        assertEquals(key("archive/tables/held/tr-diyanet/adiyaman-2026-11-12.txt"), key("archive/tables/held/tr-diyanet/adiyaman-2026-11-19.txt"))
        assertEquals(key("archive/tables/split/ift-2026-h1.txt"), key("archive/tables/split/ift-2026-h2.txt"))
        assertEquals(null, key("archive/tables/imsak/my-jakim/2026-09-28/SGR01-2026.txt"))
        // Another town, another year and another authority are tables of their own.
        val distinct = listOf(
            "archive/tables/pinned/tr-diyanet/2026-10-05/ankara.txt",
            "archive/tables/pinned/tr-diyanet/2026-10-05/konya.txt",
            "archive/tables/pinned/my-jakim/2026-11-01/JHR01-2026.txt",
            "archive/tables/pinned/my-jakim/2026-11-01/JHR01-2027.txt",
            "archive/tables/pinned/tr-diyanet-europe/2026-10-05/ankara.txt",
            "open/RU-DUMRT/dumrt-2026-kazan.txt",
        )
        assertEquals(distinct.size, distinct.map { key(it) }.toSet().size)
        // A year in a name is no capture date, and a name is kept whole where nothing closes it.
        assertEquals("open/RU-DUMRT/dumrt-2026-kazan.txt", key("open/RU-DUMRT/dumrt-2026-kazan.txt"))
    }

    @Test fun theSurveyCalendarsAreCountedFromEveryCalendarsFile() {
        val dirs = official.resolve("survey").listFiles { f -> f.isDirectory }!!.toList()
        val expected = dirs.sumOf { dir ->
            dir.resolve("calendars.tsv").readLines().filter { it.isNotBlank() && !it.startsWith("#") }.size - 1
        }
        assertTrue(dirs.isNotEmpty() && expected > 0)
        assertEquals(expected, ProofTotals.surveyCalendars(official))
    }
}

package world.taqwa.timetables

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * The run summary's lines (spec §2, rulings R116, R117): one notice per held city, one per city
 * shown with its current month alone, naming the timetable and the first day that keep the next
 * month off, and one per member table excused on days a page shows.
 */
class MainTest {
    private fun city(slug: String, cc: String, lat: Double, lon: Double, zone: String, admin1: String? = null) = City(
        slug = slug, id = 1, countryCode = cc, region = "europe", latitude = lat, longitude = lon, timeZone = zone,
        languages = listOf("en"), featured = emptySet(), names = mapOf("en" to slug), admin1 = admin1,
    )

    // A day each published city's page stood, as every row of the site's list has (ruling R341).
    private val stood = LocalDate(2026, 11, 28)
    private val london = city("london-uk", "GB", 51.50853, -0.12574, "Europe/London", "England").copy(stood = stood)
    private val tripoli = city("tripoli-libya", "LY", 32.88743, 13.18733, "Africa/Tripoli")
    private val toronto = city("toronto-canada", "CA", 43.70643, -79.39864, "America/Toronto", "Ontario").copy(stood = stood)
    private val istanbul = city("istanbul-turkiye", "TR", 41.01384, 28.94966, "Europe/Istanbul", "Istanbul").copy(stood = stood)
    private val official = TestPaths.repoRoot.resolve("tools/timetables/official")

    // London's and Toronto's proof through 2026 (StampsAsOf), however far the monitor has proven them since.
    private val stamps = StampsAsOf.londonAndTorontoThrough2026(official, Stamp.load(official.resolve("stamps")))
    private val document = Document(AppStrings(TestPaths.appResources), stamps, official, ruled = AcceptedReach.ALL)

    @Test fun aHeldCityGetsANoticeWithItsReason() {
        val built = document.build(listOf(tripoli, london), Instant.parse("2026-09-25T00:07:00Z"))
        // London shows September and October, both checked: nothing to say about it.
        assertEquals(listOf("::notice::tripoli-libya: held — class D_AUTHORITY is not proven"), notices(built))
        assertEquals("Wrote 1 cities (1 held) and 1 pages", summary(built))
    }

    @Test fun aCityShownWithItsCurrentMonthAloneGetsANotice() {
        // The first run of 1 October: Diyanet's captures reach 1 November (ruling R116), with that
        // morning's stamps (StampsAsOf), however far the monitor has proven Diyanet since.
        val asOf = Document(AppStrings(TestPaths.appResources), StampsAsOf.firstOctober(official, stamps), official, ruled = AcceptedReach.ALL)
        val built = asOf.build(listOf(istanbul), Instant.parse("2026-10-01T06:07:00Z"))
        assertEquals(
            listOf("::notice::istanbul-turkiye: showing October alone — the next month is not yet checked: tr.diyanet, first unchecked day 2 Nov 2026"),
            notices(built),
        )
        assertEquals("Wrote 1 cities (0 held) and 1 pages", summary(built))
    }

    @Test fun aCityShownWithAMembersExcusedDaysGetsANotice() {
        // Ruling R117: Toronto shows October and November from 1 October; IFT's nine fault days in
        // November are excused (IIT's and MAC's tables are checked on them), and the run says so.
        val built = document.build(listOf(toronto), Instant.parse("2026-10-01T06:07:00Z"))
        assertEquals(
            listOf("::notice::toronto-canada: 9 days excused: ca.ift (a member of ca.toronto) recorded faults"),
            notices(built),
        )
    }

    @Test fun aStampEndingWithTheNextMonthSaysNothingUntilThatMonthIsShownAlone() {
        // Built in November, the page shows November and December, both checked: no notice (the
        // warning a month ahead of a hold is gone — a month shown alone is that notice now).
        assertEquals(emptyList<String>(), notices(document.build(listOf(london), Instant.parse("2026-11-01T12:00:00Z"))))
        // Built in December, January 2027 is not in London's 2026 proof: December alone, a month before the hold.
        assertEquals(
            listOf("::notice::london-uk: showing December alone — the next month is not yet checked: gb.london.lupt, first unchecked day 1 Jan 2027"),
            notices(document.build(listOf(london), Instant.parse("2026-12-01T12:00:00Z"))),
        )
    }

    // ── Ruling R341: a city that has had its page and waits for its month's check ──

    private val january = Instant.parse("2027-01-01T12:07:00Z")

    @Test fun aWaitingCityGetsANoticeWithItsTimetablesAndTheFirstDayNotChecked() {
        val built = document.build(listOf(london, toronto), january)
        assertEquals(
            listOf(
                "::notice::london-uk: waiting — gb.london.lupt: last day checked 31 Dec 2026, this month's first day not checked 1 Jan 2027",
                "::notice::toronto-canada: waiting — ca.ift, ca.iit, ca.mac (members of ca.toronto): last day checked 31 Dec 2026, " +
                    "this month's first day not checked 1 Jan 2027",
            ),
            notices(built),
        )
        assertEquals("Wrote 0 cities (0 held) and 0 pages, and 2 pages for 2 cities waiting for their check", summary(built))
    }

    @Test fun aWaitingCityWithNoCheckedDayBeforeSaysTheFirstDayAlone() {
        val none = stamps + ("gb.london.lupt" to StampsAsOf.checkedOn(official, "gb.london.lupt", "2027-01-10..2027-12-31"))
        val built = Document(AppStrings(TestPaths.appResources), none, official, ruled = AcceptedReach.ALL).build(listOf(london), january)
        assertEquals(listOf("::notice::london-uk: waiting — gb.london.lupt: this month's first day not checked 1 Jan 2027"), notices(built))
    }

    @Test fun aCityWhosePageStoodAndIsHeldForAnotherReasonIsAWarning() {
        val built = document.build(listOf(tripoli.copy(stood = stood)), january)
        assertEquals(listOf("::warning::tripoli-libya: held — class D_AUTHORITY is not proven; its address now answers not found"), notices(built))
    }

    @Test fun aPublishedCityWithNoDayRecordedIsTheFirstLineAndStopsAPush() {
        val built = document.build(listOf(tripoli, london.copy(stood = null), toronto), Instant.parse("2026-09-25T00:07:00Z"))
        val line = "::warning::london-uk: its page stands and site/cities.tsv has no day for it: put today's date in its last column, " +
            "or its address goes when its checked days end"
        assertEquals(listOf(line, "::notice::tripoli-libya: held — class D_AUTHORITY is not proven"), notices(built))
        assertTrue("london-uk" in assertNotNull(refusal(built, "push")))
        // The six-hourly run publishes all the same: the line is bookkeeping, and nobody may be there to write it.
        assertNull(refusal(built, "schedule"))
        assertNull(refusal(built, null))
        assertNull(refusal(document.build(listOf(london), Instant.parse("2026-09-25T00:07:00Z")), "push"))
    }
}

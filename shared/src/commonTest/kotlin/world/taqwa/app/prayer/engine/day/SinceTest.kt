package world.taqwa.app.prayer.engine.day

import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import world.taqwa.app.domain.Prayer
import world.taqwa.app.prayer.engine.DayPipeline
import world.taqwa.app.prayer.engine.astro.AsrModel
import world.taqwa.app.prayer.engine.astro.SunModel
import world.taqwa.app.prayer.engine.method.AsrSchool
import world.taqwa.app.prayer.engine.method.DayRule
import world.taqwa.app.prayer.engine.method.EndOfEating
import world.taqwa.app.prayer.engine.method.GeoPoint
import world.taqwa.app.prayer.engine.method.HighLatRule
import world.taqwa.app.prayer.engine.method.IshaRule
import world.taqwa.app.prayer.engine.method.Since
import world.taqwa.app.prayer.engine.method.TimetableMethod
import world.taqwa.app.prayer.engine.method.changedOn
import world.taqwa.app.prayer.engine.method.on
import world.taqwa.app.prayer.engine.method.onDay
import world.taqwa.app.prayer.engine.registry.Place
import world.taqwa.app.prayer.engine.registry.Registry
import world.taqwa.app.prayer.engine.registry.SAFE_END
import world.taqwa.app.prayer.engine.registry.Units
import world.taqwa.app.prayer.engine.registry.atEdge
import world.taqwa.app.prayer.engine.registry.authorities.Europe
import world.taqwa.app.prayer.engine.registry.authorities.IrnArctic
import world.taqwa.app.prayer.engine.registry.authorities.SouthAfrica
import world.taqwa.app.prayer.engine.registry.data.LondonUnifiedCurve
import world.taqwa.app.prayer.engine.registry.margins
import world.taqwa.app.prayer.engine.registry.widened
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

/**
 * An authority's own change of method on a date ([Since], ruling R330): before the date the day is the method's own,
 * exactly; from it, the change's margins, end-of-eating margin and twilight dip, every other field the method's. A day
 * is on one side or the other by its own solar day, the date of its transit in the zone the authority dates its tables
 * in (the review of 27 Nov 2026), whatever zone labels it: under that zone, and any within about twelve hours of the
 * place's solar time, the change begins at the place's own midnight. A change may also carry its own sun model, Asr
 * model, curves and end of eating (ruling R335), each the method's own where it carries none. The figures here are
 * invented: the rule, not a table.
 */
class SinceTest {
    private val noRamadan = RamadanCalendar { false }
    private val point = GeoPoint(35.0, 9.0)
    private val zone = TimeZone.of("Africa/Tunis")
    private val from = LocalDate(2031, 1, 1)
    private val own = TimetableMethod(
        id = "test.since",
        fajrAngle = 18.0,
        isha = IshaRule.Angle(18.0),
        horizonDeg = -1.3333,
        twilightDipDeg = 0.5,
        margins = margins(start = 0, sunrise = -30, fajr = -50, dhuhr = -15, asr = 15, maghrib = 25, isha = 45),
        endOfEatingMarginSeconds = -40,
    )
    private val change = Since(
        from = from,
        zone = zone,
        margins = margins(start = 0, sunrise = -30, fajr = -20, dhuhr = -15, asr = 15, maghrib = 25, isha = -20),
        endOfEatingMarginSeconds = 20,
        twilightDipDeg = 0.0,
    )
    private val changing = own.copy(since = change)

    /** The change written into the method by hand: what the day from [from] on must be. */
    private val changed = own.copy(margins = change.margins, endOfEatingMarginSeconds = 20, twilightDipDeg = 0.0)

    private fun day(method: TimetableMethod, date: LocalDate, at: GeoPoint = point, tz: TimeZone = zone): PrayerDay =
        DayComputer.compute(method, at, date, tz, AsrSchool.STANDARD, noRamadan)

    private fun days(first: LocalDate, count: Int): List<LocalDate> = (0 until count).map { first.plus(DatePeriod(days = it)) }

    private fun LocalDate.moved(days: Int): LocalDate = plus(DatePeriod(days = days))

    /** A whole-hour zone [hours] from UTC, by its tz database name (whose sign is the other way round). */
    private fun hoursFromUtc(hours: Int): TimeZone =
        TimeZone.of(if (hours == 0) "UTC" else "Etc/GMT${if (hours > 0) "-" else "+"}${abs(hours)}")

    @Test
    fun `before its date a method that changes is its own day by day`() {
        for (date in days(from.minus(DatePeriod(years = 1)), 365)) {
            assertEquals(day(own, date), day(changing, date), "$date")
        }
    }

    @Test
    fun `from its date the day is the change's and nothing else moves`() {
        for (date in days(from, 365)) {
            val shown = day(changing, date)
            assertEquals(day(changed, date), shown, "$date")
        }
        // The change moves what it names: Fajr later and Isha earlier here, its twilight undipped; sunrise, Dhuhr, Asr
        // and Maghrib are the method's own (its horizon too).
        val a = day(own, from)
        val b = day(changing, from)
        assertTrue(b.fajr > a.fajr, "Fajr")
        assertTrue(b.isha < a.isha, "Isha")
        assertTrue(b.endOfEating > a.endOfEating, "the end of eating")
        assertEquals(a.sunrise, b.sunrise, "sunrise")
        assertEquals(a.dhuhr, b.dhuhr, "Dhuhr")
        assertEquals(a.asr, b.asr, "Asr")
        assertEquals(a.maghrib, b.maghrib, "Maghrib")
    }

    @Test
    fun `the method as it stands on a date carries no change`() {
        val eve = from.moved(-1)
        val before = changing.on(eve)
        assertEquals(own, before)
        assertNull(before.since)
        val after = changing.on(from)
        assertEquals(changed, after)
        assertNull(after.since)
        assertEquals(own, own.on(from), "a method with no change is itself")
        // Read on a day's own solar day: under the authority's zone the label's date; under Pacific/Auckland's summer
        // time, whose label here is the solar day before, a day later.
        val auckland = TimeZone.of("Pacific/Auckland")
        assertEquals(own, changing.onDay(point, eve, zone))
        assertEquals(changed, changing.onDay(point, from, zone))
        assertEquals(own, changing.onDay(point, from, auckland))
        assertEquals(changed, changing.onDay(point, from.moved(1), auckland))
        assertFalse(changing.changedOn(point, from, auckland))
        assertTrue(changing.changedOn(point, from.moved(1), auckland))
        assertEquals(own, own.onDay(point, from, auckland), "a method with no change is itself")
        assertFalse(own.changedOn(point, from, zone))
    }

    /**
     * The review of 27 Nov 2026: a day is computed for a civil date of the zone the place carries, and a GPS fix
     * carries the phone's own. Pacific/Kiritimati keeps UTC+14 and Pacific/Auckland UTC+13 in January, so at this point
     * the day either labels a date is the authority's solar day of the date before; Etc/GMT+12 is twelve hours behind
     * UTC, so its label carries the solar day of the date after; Asia/Tokyo and America/Los_Angeles are within twelve
     * hours of the point's solar time and label it as the authority does. Each label's day is the authority's own day
     * of the same solar day, the method's own or the change's as that solar day's date has it.
     */
    @Test
    fun `under any zone the change comes with the authority's own solar day`() {
        val labelled = listOf(
            "Pacific/Kiritimati" to -1, "Pacific/Auckland" to -1, "Asia/Tokyo" to 0, "Africa/Tunis" to 0,
            "America/Los_Angeles" to 0, "Etc/GMT+12" to 1,
        )
        for ((id, shift) in labelled) {
            val civil = TimeZone.of(id)
            for (label in days(from.moved(-3), 7)) {
                val shown = day(changing, label, tz = civil)
                val solar = change.dayOf(point, label, civil, SunModel.EXACT)
                assertEquals(label.moved(shift), solar, "$id $label: the solar day it carries")
                assertEquals(solar, shown.dhuhr.toLocalDateTime(zone).date, "$id $label: its Dhuhr's date in the authority's zone")
                assertEquals(day(changing, solar).copy(date = label), shown, "$id $label: the authority's own day of $solar")
                assertEquals(day(if (solar < from) own else changed, label, tz = civil), shown, "$id $label")
            }
        }
    }

    /**
     * At this point, about 36 min of solar time ahead of UTC, every zone from eleven hours behind UTC to twelve ahead
     * labels each day by its own solar day's date, all year: the transit stays on the label's date by seven minutes at
     * the least (eleven hours behind, in early November). A zone thirteen or fourteen hours ahead labels the solar day
     * of the date before, one twelve behind that of the date after.
     */
    @Test
    fun `the solar day's date is the label's under every zone within twelve hours of the point's solar time`() {
        val year = days(from.minus(DatePeriod(years = 1)), 730)
        for (hours in -11..12) {
            val civil = hoursFromUtc(hours)
            for (date in year) assertEquals(date, change.dayOf(point, date, civil, SunModel.EXACT), "UTC$hours $date")
        }
        for ((hours, shift) in listOf(13 to -1, 14 to -1, -12 to 1)) {
            val civil = hoursFromUtc(hours)
            for (date in year) assertEquals(date.moved(shift), change.dayOf(point, date, civil, SunModel.EXACT), "UTC$hours $date")
        }
    }

    /**
     * A day reads every other date it needs with the method as it stands on its own (DayComputer's `Place`), so a change
     * is refused on a method whose own rules read another date: a day rule, a fixed table year and a phase year (another
     * date's sky), a clock rule (ruling R292's short night reads the next day) and DUM RT's summer rule (the evening before
     * a white morning reads that morning's dawn, ruling R61's close call with it, and ruling R65's band). Each is refused
     * for the change alone: the same rule with no change is a method. The MJC's (ruling R331: its Asr margin from 1
     * January 2027, later, nothing else), London Unified's and ESA's are not refused, and they are the only
     * methods carrying a change today: INM's, the first (ruling R330), was taken back before its day came (ruling R349).
     */
    @Test
    fun `a change is refused on a method whose own rules read another date and none of the MJC's or London Unified's or ESA's is`() {
        val reading: List<Pair<String, (TimetableMethod) -> TimetableMethod>> = listOf(
            "MUIS's neighbours" to { it.copy(dayRule = DayRule.NEIGHBOURS_MUIS) },
            "Umm al-Qura's lag dates" to { it.copy(dayRule = DayRule.LAG_DATES_UQ) },
            "Kemenag's equinox" to { it.copy(dayRule = DayRule.LAG_EQUINOX_KEMENAG) },
            "a fixed table year" to { it.copy(fixedTableYear = 2030) },
            "a phase year" to { it.copy(phaseYear = 2030) },
            "a clock rule" to { it.copy(clockRule = IrnArctic()) },
            "DUM RT's summer rule" to { it.copy(highLatitude = HighLatRule.DumRtSummer()) },
        )
        for ((what, rule) in reading) {
            val refused = assertFailsWith<IllegalArgumentException>(what) { rule(changing) }
            assertTrue("(since)" in refused.message.orEmpty(), "$what: ${refused.message}")
            assertNull(rule(own).since, "$what: the same rule with no change is a method")
        }
        // The MJC's change (ruling R331) moves its Asr margin alone, on 1 January 2027 in its own zone.
        val mjc = SouthAfrica.mjc.method!!
        val change = mjc.since!!
        assertEquals(LocalDate(2027, 1, 1), change.from)
        assertEquals(TimeZone.of("Africa/Johannesburg"), change.zone)
        assertEquals(mjc.margins.copy(asr = change.margins.asr), change.margins)
        assertEquals(mjc.endOfEatingMarginSeconds, change.endOfEatingMarginSeconds)
        assertEquals(mjc.twilightDipDeg, change.twilightDipDeg)
        assertTrue(change.margins.asr > mjc.margins.asr, "the change moves za.mjc's Asr later, never earlier")
        // London Unified's change (ruling R335): on 1 January 2027 in London's own zone, LUPT's 2027 construction, the sun
        // read at its transit, the shadow at 12:00 UTC and the 2027 curves; at the M25's unit, beyond it and at its edge.
        val london = Europe.londonMethod
        val luptChange = london.since!!
        assertEquals(LocalDate(2027, 1, 1), luptChange.from)
        assertEquals(TimeZone.of("Europe/London"), luptChange.zone)
        assertEquals(SunModel.CLASSIC_NOON, luptChange.sunModel)
        assertEquals(AsrModel.UTC12_ONE_SHOT, luptChange.asrModel)
        assertTrue(luptChange.fajrAngleByDayOfYear === LondonUnifiedCurve.fajr2027, "the 2027 Fajr curve")
        assertTrue(luptChange.ishaAngleByDayOfYear === LondonUnifiedCurve.isha2027, "the 2027 Isha curve")
        assertTrue((luptChange.endOfEating as EndOfEating.DawnAngle).bySlot === LondonUnifiedCurve.endOfEating2027, "the 2027 end of eating")
        assertEquals(SunModel.EXACT, london.sunModel, "2026 keeps the sun at each moment")
        assertTrue(london.fajrAngleByDayOfYear === LondonUnifiedCurve.fajr, "2026 keeps its own Fajr curve")
        val m25 = Units.of("gb.london.lupt")!!
        val beyond = listOf(GeoPoint(51.75, -0.34), GeoPoint(52.4, -1.5)).map { m25.outside(it) }
        for (method in m25.units.mapNotNull { it.method } + beyond) {
            assertEquals(LocalDate(2027, 1, 1), method.since?.from, method.id)
            assertEquals(SunModel.CLASSIC_NOON, method.since?.sunModel, method.id)
        }
        // ESA's change (ruling R337): on 1 January 2027 in Egypt's own zone, margins alone, at Taba and at Berenice.
        val esa = Units.of("eg.esa")!!
        for (method in listOf("taba", "berenice").map { esa.unit(it).method!! }) {
            assertEquals(LocalDate(2027, 1, 1), method.since?.from, method.id)
            assertEquals(TimeZone.of("Africa/Cairo"), method.since?.zone, method.id)
            assertEquals(method.twilightDipDeg, method.since?.twilightDipDeg, method.id)
            assertNull(method.since?.sunModel, method.id)
        }
        // No other method in the registry carries a change today.
        for (entry in Registry.entries) {
            val units = Units.of(entry.id)?.units?.mapNotNull { it.method }.orEmpty()
            val all = listOfNotNull(entry.method) + entry.members.map { it.method } + units
            for (method in all.filter { it.since != null }) {
                assertTrue(
                    method.id == "za.mjc" || method.id.startsWith("gb.london.lupt") ||
                        method.id in setOf("eg.esa.taba", "eg.esa.berenice"),
                    "${entry.id}: ${method.id}",
                )
            }
        }
    }

    @Test
    fun `a change carries its own sun model and asr model and curves from its date and never before`() {
        val fajrCurve = DoubleArray(366) { 16.0 + it / 366.0 }
        val ishaCurve = DoubleArray(366) { 15.0 + it / 366.0 }
        val eatingCurve = DoubleArray(366) { 16.5 + it / 366.0 }
        val built = change.copy(
            sunModel = SunModel.CLASSIC_NOON, asrModel = AsrModel.UTC12_ONE_SHOT,
            fajrAngleByDayOfYear = fajrCurve, ishaAngleByDayOfYear = ishaCurve,
            endOfEating = EndOfEating.DawnAngle(eatingCurve.max(), eatingCurve),
        )
        val method = own.copy(since = built)
        val asItWouldBe = changed.copy(
            sunModel = SunModel.CLASSIC_NOON, asrModel = AsrModel.UTC12_ONE_SHOT,
            fajrAngleByDayOfYear = fajrCurve, ishaAngleByDayOfYear = ishaCurve, endOfEating = built.endOfEating!!,
        )
        assertEquals(own, method.on(from.moved(-1)))
        assertEquals(asItWouldBe, method.on(from))
        for (date in days(from.moved(-40), 40)) assertEquals(day(own, date), day(method, date), "$date")
        for (date in days(from, 40)) assertEquals(day(asItWouldBe, date), day(method, date), "$date")
        // Each is the method's own where the change carries none: the changes above carry none.
        assertEquals(changed, changing.on(from))
        // At the edge the change keeps what it carries, its margins widened as the method's own are.
        val edge = method.atEdge("test.since.edge", method.margins.widened(60)).since!!
        assertEquals(SunModel.CLASSIC_NOON, edge.sunModel)
        assertEquals(AsrModel.UTC12_ONE_SHOT, edge.asrModel)
        assertTrue(edge.fajrAngleByDayOfYear === fajrCurve && edge.ishaAngleByDayOfYear === ishaCurve)
        assertEquals(built.margins.widened(60), edge.margins)
        // A change's curve is a year's 366 slots, and an Isha curve replaces an angle's Isha.
        assertFailsWith<IllegalArgumentException> { own.copy(since = change.copy(fajrAngleByDayOfYear = DoubleArray(365))) }
        assertFailsWith<IllegalArgumentException> { own.copy(since = change.copy(ishaAngleByDayOfYear = DoubleArray(365))) }
        assertFailsWith<IllegalArgumentException> {
            own.copy(isha = IshaRule.AfterMaghrib(90), since = change.copy(ishaAngleByDayOfYear = ishaCurve))
        }
    }

    /**
     * Isha ends where the next day's eating does, so on the eve of a change it ends by the change's own rule: the day and
     * the day after it are read each on its own side. The eve is the solar day's and not a label's: a phone in a far zone
     * says the same of the same night, under another date.
     */
    @Test
    fun `isha on the eve of a change ends at the new method's end of eating under any phone zone`() {
        val resolution = Registry.resolveEntry(Registry.byId("tn.inm")!!, Place(point.lat, point.lon, zone.id, "TN")).copy(method = changing)
        val old = day(own, from).endOfEating
        val new = day(changed, from).endOfEating
        assertTrue(new - old >= 2.minutes, "the two rules stand ${new - old} apart that morning")
        for (tz in listOf(zone, TimeZone.of("Pacific/Auckland"), hoursFromUtc(-12))) {
            val label = day(changing, from).dhuhr.toLocalDateTime(tz).date
            assertEquals(new, DayPipeline.day(resolution, label.moved(-1), tz).ends[Prayer.ISHA], "the eve, ${tz.id}")
            assertEquals(
                day(own, from.moved(-1)).endOfEating, DayPipeline.day(resolution, label.moved(-2), tz).ends[Prayer.ISHA],
                "the night before the eve, ${tz.id}",
            )
        }
    }

    @Test
    fun `at the edge the change is widened as the method's own margins are`() {
        val edge = changing.atEdge("test.since.edge", changing.margins.widened(60))
        val widened = edge.since!!
        assertEquals(from, widened.from)
        assertEquals(zone, widened.zone)
        assertEquals(change.margins.widened(60), widened.margins)
        // The end of eating moves with the sunrise, as the method's own does at the edge, never later than the safe end.
        assertEquals(minOf(change.endOfEatingMarginSeconds - 60, SAFE_END), widened.endOfEatingMarginSeconds)
        assertEquals(minOf(own.endOfEatingMarginSeconds - 60, SAFE_END), edge.endOfEatingMarginSeconds)
        assertEquals(change.twilightDipDeg, widened.twilightDipDeg)
        // And a method with no change has none at the edge.
        assertNull(own.atEdge("test.own.edge", own.margins.widened(60)).since)
    }
}

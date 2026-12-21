package world.taqwa.app.prayer

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.plus
import world.taqwa.app.domain.GeoLocation
import world.taqwa.app.domain.NotificationSettings
import world.taqwa.app.domain.ObligatoryPrayers
import world.taqwa.app.domain.Prayer
import world.taqwa.app.domain.PrayerSettings
import world.taqwa.app.notifications.NotificationKind
import world.taqwa.app.notifications.NotificationPlanner
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/**
 * The iqamas the watch counts to, held to the reminders the phone rings
 * ([NotificationPlanner.plan]). [IqamaTimes] restates the planner's rules, so a rule changed there
 * and not here would put an iqama on the wrist that the phone never rings: it fails this test first.
 */
class IqamaTimesTest {

    private val engine = PrayerTimesEngine()

    /** [DAYS] days in a row at one place, from [first]. */
    private class Stretch(
        val name: String,
        val place: GeoLocation,
        val first: LocalDate,
        val settings: PrayerSettings = PrayerSettings(),
    ) {
        val dates = List(DAYS) { first.plus(it, DateTimeUnit.DAY) }
    }

    private val tripoli = GeoLocation(32.8872, 13.1913, "Africa/Tripoli", "Tripoli", "LY")
    private val london = GeoLocation(51.5074, -0.1278, "Europe/London", "London", "GB")
    private val oslo = GeoLocation(59.9139, 10.7522, "Europe/Oslo", "Oslo", "NO")
    private val tromso = GeoLocation(69.6492, 18.9553, "Europe/Oslo", "Tromsø", "NO")
    private val reykjavik = GeoLocation(64.1466, -21.9426, "Atlantic/Reykjavik", "Reykjavík", "IS")

    /** NotificationPlannerTest's invented point on the Arctic Circle (R83). */
    private val arctic = GeoLocation(66.5, 15.0, "Europe/Oslo", null, null)

    private val stretches = listOf(
        Stretch("Tripoli in December", tripoli, LocalDate(2026, 12, 18)),
        Stretch("London in June", london, LocalDate(2026, 6, 14)),
        Stretch("London in December", london, LocalDate(2026, 12, 14)),
        Stretch("Oslo in June", oslo, LocalDate(2026, 6, 14)),
        Stretch("Tromsø in May", tromso, LocalDate(2026, 5, 10)),
        Stretch("Tromsø in the polar night", tromso, LocalDate(2026, 12, 14)),
        Stretch("Reykjavík in June", reykjavik, LocalDate(2026, 6, 14)),
        Stretch("66.5° N in December", arctic, LocalDate(2026, 12, 14)),
        // Two more, for the reasons no stretch above meets: an Isha past the next day's Fajr, which
        // the planner skips whole, and a Maghrib whose iqama reaches Isha.
        Stretch("66.5° N in June by Umm al-Qura", arctic, LocalDate(2026, 6, 1), PrayerSettings(timetable = "other.ummalqura")),
        Stretch("London in September with Maghrib and Isha drawn together by hand", london, LocalDate(2026, 9, 6), drawnTogether()),
    )

    /** DuhaIqamaPlanTest's own, the earlier Isha confirmed so that the engine does not pause it. */
    private fun drawnTogether(): PrayerSettings {
        val entry = engine.dayFor(london, LocalDate(2026, 9, 6), PrayerSettings()).effectiveEntry.id
        return PrayerSettings(
            minuteAdjustments = mapOf(Prayer.MAGHRIB to 35, Prayer.ISHA to -35),
            confirmedAdjustments = mapOf(Prayer.ISHA to entry),
        )
    }

    private val on = NotificationSettings(iqama = true)

    private val gaps = mapOf(
        "the default gaps" to on,
        "every gap 30" to on.copy(iqamaMinutes = ObligatoryPrayers.associateWith { 30 }),
        "Asr's gap Off" to on.copy(iqamaMinutes = NotificationSettings.IqamaDefaults + (Prayer.ASR to 0)),
    )

    private data class Iqama(val date: LocalDate, val prayer: Prayer, val at: Instant)

    /**
     * The iqamas the phone would ring on the stretch's days, with room for every one. The planner
     * starts a day early (its `firstDate`), so what it plans for the eve is left out.
     */
    private fun planned(stretch: Stretch, notifications: NotificationSettings): List<Iqama> =
        NotificationPlanner.plan(
            location = stretch.place,
            settings = stretch.settings,
            notifications = notifications,
            engine = engine,
            from = stretch.first.atStartOfDayIn(TimeZone.of(stretch.place.timeZoneId)),
            windowDays = DAYS,
            capacity = Int.MAX_VALUE,
        )
            .filter { it.kind == NotificationKind.IQAMA }
            .map { Iqama(LocalDate.parse(it.id.substringAfter("-IQAMA-")), it.prayer, it.instant) }
            .filter { it.date >= stretch.first }

    private fun nextFajr(stretch: Stretch, date: LocalDate): Instant =
        engine.timesFor(stretch.place, date.plus(1, DateTimeUnit.DAY), stretch.settings).time(Prayer.FAJR)

    /** The same days asked of [IqamaTimes], a day at a time as the feed asks. */
    private fun asked(stretch: Stretch, notifications: NotificationSettings): List<Iqama> =
        stretch.dates.flatMap { date ->
            val times = engine.timesFor(stretch.place, date, stretch.settings)
            IqamaTimes.of(times, date, nextFajr(stretch, date), notifications).map { (prayer, at) -> Iqama(date, prayer, at) }
        }

    @Test
    fun theIqamasAreThePlannersOwn() {
        val order = compareBy<Iqama>({ it.date }, { it.prayer })
        for (stretch in stretches) {
            for ((which, notifications) in gaps) {
                val planned = planned(stretch, notifications).sortedWith(order)
                assertTrue(planned.size > DAYS, "${stretch.name}, $which: the phone rings ${planned.size}")
                assertEquals(planned, asked(stretch, notifications).sortedWith(order), "${stretch.name}, $which")
            }
        }
    }

    /**
     * What keeps the test above from passing for nothing: each of the planner's reasons to ring no
     * iqama happens somewhere in the stretches, with a gap of 30 minutes at the most.
     */
    @Test
    fun theStretchesMeetEveryReasonForNoIqama() {
        val met = mutableSetOf<String>()
        for (stretch in stretches) {
            for (date in stretch.dates) {
                val times = engine.timesFor(stretch.place, date, stretch.settings)
                val nextFajr = nextFajr(stretch, date)
                val (maghrib, isha) = times.time(Prayer.MAGHRIB) to times.time(Prayer.ISHA)
                if (date.dayOfWeek == DayOfWeek.FRIDAY) met += "a Friday's Dhuhr"
                if (times.time(Prayer.FAJR) + 15.minutes >= times.time(Prayer.SUNRISE)) met += "Fajr's reaches sunrise"
                if (isha < nextFajr && maghrib + 30.minutes >= isha) met += "Maghrib's reaches Isha"
                if (maghrib < nextFajr && nextFajr < isha && maghrib + 30.minutes >= nextFajr) met += "Maghrib's reaches the next Fajr"
                if (isha < nextFajr && isha + 30.minutes >= nextFajr) met += "Isha's reaches the next Fajr"
                if (isha >= nextFajr) met += "an Isha past the next Fajr"
            }
        }
        assertEquals(
            setOf(
                "a Friday's Dhuhr",
                "Fajr's reaches sunrise",
                "Maghrib's reaches Isha",
                "Maghrib's reaches the next Fajr",
                "Isha's reaches the next Fajr",
                "an Isha past the next Fajr",
            ),
            met,
        )
    }

    /**
     * The next Fajr drawn into the evening by hand: over 2026 the engine gives no Maghrib at or after
     * it (NotificationPlannerTest's Longyearbyen year), and the planner's rule for one stands all the same.
     */
    @Test
    fun noIqamaReachesTheNextFajr() {
        val sunday = LocalDate(2026, 12, 20)
        val times = engine.timesFor(tripoli, sunday, PrayerSettings())
        val maghrib = times.time(Prayer.MAGHRIB)
        fun evening(nextFajr: Instant) = IqamaTimes.of(times, sunday, nextFajr, on).filterKeys { it == Prayer.MAGHRIB || it == Prayer.ISHA }

        // Maghrib's gap is 5 minutes.
        assertEquals(emptyMap(), evening(nextFajr = maghrib - 10.minutes))
        assertEquals(emptyMap(), evening(nextFajr = maghrib))
        assertEquals(emptyMap(), evening(nextFajr = maghrib + 5.minutes), "at the next Fajr itself is not before it")
        assertEquals(mapOf(Prayer.MAGHRIB to maghrib + 5.minutes), evening(nextFajr = maghrib + 6.minutes))
    }

    @Test
    fun iqamasStopWithTheReminderAndWithPrayerNotifications() {
        val sunday = LocalDate(2026, 12, 20)
        val stretch = Stretch("Tripoli", tripoli, sunday)
        val times = engine.timesFor(tripoli, sunday, PrayerSettings())
        fun iqamas(notifications: NotificationSettings) = IqamaTimes.of(times, sunday, nextFajr(stretch, sunday), notifications)

        assertEquals(ObligatoryPrayers.toSet(), iqamas(on).keys, "the reminder on, and no Friday")
        // Off by default, whatever gaps are kept; and nothing rings while Prayer notifications are off.
        assertEquals(emptyMap(), iqamas(NotificationSettings()))
        assertEquals(emptyMap(), iqamas(on.copy(iqama = false, iqamaMinutes = ObligatoryPrayers.associateWith { 30 })))
        assertEquals(emptyMap(), iqamas(on.copy(enabled = false)))
    }

    private companion object {
        const val DAYS = 14
    }
}

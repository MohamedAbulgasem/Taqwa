package world.taqwa.app.widget

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import world.taqwa.app.domain.DayPrayerTimes
import world.taqwa.app.domain.GeoLocation
import world.taqwa.app.domain.ObligatoryPrayers
import world.taqwa.app.domain.Prayer
import world.taqwa.app.domain.PrayerSettings
import world.taqwa.app.i18n.PlatformFormat
import world.taqwa.app.i18n.PrayerNaming
import world.taqwa.app.prayer.PrayerTimesEngine
import world.taqwa.app.prayer.TimelineBuilder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/**
 * Show sunrise on (the widget sunrise design, D3 and D4): the mirror carries the two list days'
 * sunrises, and at every minute a widget draws the content is what it is with the setting off, the
 * row day's sunrise beside it in a field of its own. Sunrise is never next, current, the countdown's
 * target or an end of the ring.
 */
class WidgetMirrorSunriseTest {

    private fun clock(format: PlatformFormat, zone: TimeZone, instant: Instant): String {
        val t = instant.toLocalDateTime(zone)
        return format.clockTime(t.hour, t.minute)
    }

    private fun mirrorOn(s: SunriseSamples.Sample, at: Instant, format: PlatformFormat, today: DayPrayerTimes = s.today, tomorrow: DayPrayerTimes = s.tomorrow) =
        WidgetMirrorWriter.serializedSnapshot(
            TimelineBuilder.buildForWidgets(s.yesterday, today, tomorrow, at, true, s.zone),
            s.zone.id, format, listOf(today, tomorrow), s.yesterday, showSunrise = true,
        )

    private fun sunriseRow(format: PlatformFormat, zone: TimeZone, day: DayPrayerTimes) = WidgetPrayerRow(
        Prayer.SUNRISE,
        PrayerNaming.display(Prayer.SUNRISE, format.languageTag(), PrayerNaming.name(Prayer.SUNRISE, format.languageTag())),
        clock(format, zone, day.time(Prayer.SUNRISE)),
        isCurrent = false,
    )

    @Test
    fun withShowSunriseOnEveryMinuteDrawsWhatOffDrawsWithTheRowDaysSunriseBeside() {
        for (s in SunriseSamples.all) {
            for (f in SunriseSamples.formats) {
                val step = if (f === SunriseSamples.english) 1 else 7
                val minutes = SunriseSamples.drawMinutes(s).filterIndexed { i, _ -> i % step == 0 }
                val tomorrowsFajr = clock(f, s.zone, s.tomorrow.time(Prayer.FAJR))
                for (written in SunriseSamples.writeMoments(s)) {
                    val on = WidgetInputsMirror.deserialize(mirrorOn(s, written, f))!!
                    val off = WidgetInputsMirror.deserialize(SunriseSamples.mirrorOff(s, written, f))!!
                    assertEquals(off.schedule, on.schedule)
                    for (minute in minutes) {
                        val at = "${s.name} ${f.name} written $written drawn $minute"
                        val withSunrise = WidgetContentBuilder.build(on, minute.epochSeconds)
                        val without = WidgetContentBuilder.build(off, minute.epochSeconds)
                        assertEquals(without, withSunrise.copy(sunrise = null), at)
                        assertEquals(ObligatoryPrayers, withSunrise.rows.map { it.prayer }, at)
                        // The rows' own day, told by their Fajr: the sunrise is that day's.
                        val rowsDay = if (withSunrise.rows.first().clockTime == tomorrowsFajr) s.tomorrow else s.today
                        assertEquals(sunriseRow(f, s.zone, rowsDay), withSunrise.sunrise, at)
                    }
                }
            }
        }
    }

    @Test
    fun theMirrorCarriesEachListDaysSunriseOnlyWhileShowSunriseIsOn() {
        val s = SunriseSamples.ordinary
        val f = SunriseSamples.english
        val at = s.start + 10.hours
        val timeline = SunriseSamples.timeline(s, at, true)
        val on = WidgetMirrorWriter.snapshotOf(timeline, s.zone.id, f, listOf(s.today, s.tomorrow), s.yesterday, showSunrise = true)
        val off = WidgetMirrorWriter.snapshotOf(timeline, s.zone.id, f, listOf(s.today, s.tomorrow), s.yesterday, showSunrise = false)
        assertEquals(mapOf(0 to "06:31", 1 to "06:32"), on.sunriseClockTimes)
        assertTrue(off.sunriseClockTimes.isEmpty())
        assertEquals(off, on.copy(sunriseClockTimes = emptyMap()))
        // The schedule, which every count reads, never holds it.
        assertTrue(on.schedule.none { it.prayer == Prayer.SUNRISE })
        assertEquals(
            WidgetMirrorWriter.serializedSnapshot(timeline, s.zone.id, f, listOf(s.today, s.tomorrow), s.yesterday) + "|0=06:31;1=06:32",
            WidgetMirrorWriter.serializedSnapshot(timeline, s.zone.id, f, listOf(s.today, s.tomorrow), s.yesterday, showSunrise = true),
        )
    }

    @Test
    fun theSunrisesAreWrittenByTheRowsOwnFormat() {
        val s = SunriseSamples.ordinary
        val at = s.start + 10.hours
        for (f in SunriseSamples.formats) {
            val on = WidgetInputsMirror.deserialize(mirrorOn(s, at, f))!!
            assertEquals(
                mapOf(0 to clock(f, s.zone, s.today.time(Prayer.SUNRISE)), 1 to clock(f, s.zone, s.tomorrow.time(Prayer.SUNRISE))),
                on.sunriseClockTimes,
                f.name,
            )
        }
        val twelve = WidgetInputsMirror.deserialize(mirrorOn(s, at, SunriseSamples.englishTwelveHour))!!
        assertEquals("6:31${Char(0x00A0)}AM", twelve.sunriseClockTimes[0])
        val indic = WidgetInputsMirror.deserialize(mirrorOn(s, at, SunriseSamples.arabic))!!
        assertEquals(listOf(0x0660, 0x0666, ':'.code, 0x0663, 0x0661).map { Char(it) }.joinToString(""), indic.sunriseClockTimes[0])
    }

    @Test
    fun aDayWithoutASunriseFromTheEngineHasNoRow() {
        val s = SunriseSamples.ordinary
        val f = SunriseSamples.english
        fun DayPrayerTimes.withoutSunrise() = copy(times = times.filter { it.prayer != Prayer.SUNRISE })
        val at = s.start + 10.hours

        val noTomorrow = WidgetInputsMirror.deserialize(mirrorOn(s, at, f, tomorrow = s.tomorrow.withoutSunrise()))!!
        assertEquals(mapOf(0 to "06:31"), noTomorrow.sunriseClockTimes)
        assertEquals("06:31", WidgetContentBuilder.build(noTomorrow, (s.start + 14.hours).epochSeconds).sunrise?.clockTime)
        val afterTomorrowsFajr = (s.tomorrow.time(Prayer.FAJR) + 1.minutes).epochSeconds
        assertNull(WidgetContentBuilder.build(noTomorrow, afterTomorrowsFajr).sunrise)
        assertEquals(ObligatoryPrayers, WidgetContentBuilder.build(noTomorrow, afterTomorrowsFajr).rows.map { it.prayer })

        val noToday = WidgetInputsMirror.deserialize(mirrorOn(s, at, f, today = s.today.withoutSunrise()))!!
        assertEquals(mapOf(1 to "06:32"), noToday.sunriseClockTimes)
        assertNull(WidgetContentBuilder.build(noToday, (s.start + 14.hours).epochSeconds).sunrise)
        assertNull(WidgetContentBuilder.build(noToday).sunrise)
        assertEquals("06:32", WidgetContentBuilder.build(noToday, afterTomorrowsFajr).sunrise?.clockTime)
    }

    // -- Real places, through the engine: no golden, only on against off -------------------------

    private val engine = PrayerTimesEngine()

    /**
     * The day [content] lists by the builder's own rule, read off [snapshot]'s schedule: the day of
     * the latest start at or before [epoch], else of the next, never before the day of writing; the
     * day of writing once the schedule has run out.
     */
    private fun listDay(snapshot: WidgetSnapshot, epoch: Long): Int {
        val schedule = snapshot.schedule.sortedBy { it.epochSeconds }
        val next = schedule.firstOrNull { it.epochSeconds > epoch } ?: return 0
        return maxOf(0, (schedule.lastOrNull { it.epochSeconds <= epoch } ?: next).dayIndex)
    }

    @Test
    fun atRealPlacesSunriseChangesNothingButItsOwnField() {
        val places = listOf(
            GeoLocation(51.5074, -0.1278, "Europe/London", "London", "GB") to LocalDate(2026, 9, 6),
            // An Isha after midnight, the night before.
            GeoLocation(60.1699, 24.9384, "Europe/Helsinki", "Helsinki", "FI") to LocalDate(2026, 6, 22),
            GeoLocation(53.5461, -113.4938, "America/Edmonton", "Edmonton", "CA") to LocalDate(2026, 6, 28),
            // Far north in May, and in the polar night.
            GeoLocation(69.6492, 18.9553, "Europe/Oslo", "Tromsø", "NO") to LocalDate(2026, 5, 18),
            GeoLocation(78.2232, 15.6267, "Europe/Oslo", "Longyearbyen", "SJ") to LocalDate(2026, 12, 15),
        )
        val f = SunriseSamples.english
        for ((place, date) in places) {
            val zone = TimeZone.of(place.timeZoneId)
            val yesterday = engine.timesFor(place, date.plus(-1, DateTimeUnit.DAY), PrayerSettings())
            val today = engine.timesFor(place, date, PrayerSettings())
            val tomorrow = engine.timesFor(place, date.plus(1, DateTimeUnit.DAY), PrayerSettings())
            val start = date.atStartOfDayIn(zone)
            val sunrises = listOf(today, tomorrow).map { clock(f, zone, it.time(Prayer.SUNRISE)) }
            for (written in listOf(start + 30.seconds, start + 10.hours, start + 23.hours)) {
                fun mirror(show: Boolean) = WidgetInputsMirror.deserialize(
                    WidgetMirrorWriter.serializedSnapshot(
                        TimelineBuilder.buildForWidgets(yesterday, today, tomorrow, written, show, zone),
                        place.timeZoneId, f, listOf(today, tomorrow), yesterday, showSunrise = show,
                    ),
                )!!
                val on = mirror(true)
                val off = mirror(false)
                assertEquals(mapOf(0 to sunrises[0], 1 to sunrises[1]), on.sunriseClockTimes, place.cityName)
                assertEquals(off.schedule, on.schedule)
                var minute = start
                while (minute < start + 49.hours) {
                    val at = "${place.cityName} written $written drawn $minute"
                    val epoch = minute.epochSeconds
                    val withSunrise = WidgetContentBuilder.build(on, epoch)
                    assertEquals(WidgetContentBuilder.build(off, epoch), withSunrise.copy(sunrise = null), at)
                    assertEquals(sunrises[listDay(on, epoch)], withSunrise.sunrise?.clockTime, at)
                    assertEquals(WidgetCountdown.remainingMinutesAt(off, epoch), WidgetCountdown.remainingMinutesAt(on, epoch), at)
                    minute += 1.minutes
                }
            }
        }
    }
}
